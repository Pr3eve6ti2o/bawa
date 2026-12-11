// receive.tsx — ReceiveScreen: three-step Receive (chain -> token -> QR).
//
// Step 1 is a searchable chain picker; picking a chain advances to the
// token step, picking the native token advances to the QR — there is no
// Continue button on step 1, by design (selectChain calls
// setStep('token'), receive.tsx:751). A fresh visit opens straight on
// the last-used chain's QR. The QR is QRCodeSVG (an SVG, not a canvas);
// devnet Bitcoin derives a tb1q address with the testnet-only notice.
// QR card styles (incl. the Poster / template D card) live in qr-card.tsx.

import { useLayoutEffect, useRef, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router';
import {
  humanReasonMessage,
  useWallet,
} from '../state/wallet-context';
import { availableFor, canRotateReceiveAddress, chainConfig, type ChainId } from '../wallet/chains';
import { filterAllowedChains } from '../wallet/template';
import { devnetChainConfigOrUndefined } from '../wallet/devnet-endpoints';
import {
  buildOnrampAddresses,
  coinbaseOnrampAppId,
  onrampDestinations,
  openCoinbaseOnramp,
  type OnrampDestination,
} from '../wallet/onramp';
import {
  MOONPAY_CURRENCY_BY_CHAIN,
  RAMP_ASSET_BY_CHAIN,
  banxaDestinations,
  banxaPartnerRef,
  buildBanxaUrl,
  buildMercuryoUrl,
  buildMoonpayUrl,
  buildOnramperUrl,
  buildRampUrl,
  buyDestinationsFor,
  anyBuyProviderUsable,
  buyProviders,
  mercuryoWidgetId,
  moonpayPublishableKey,
  onramperApiKey,
  openBuyProviderUrl,
  preferredBuyDestination,
  rampEnabledAssetsFor,
  rampHostApiKey,
  type BuyProviderId,
  type BuyProviderInfo,
} from '../wallet/buy-providers';
import { CHAIN_DECIMALS, decimalToBaseUnits } from '../wallet/chain-amount-format';
import { buildBawaSendLink, buildPaymentUri, DEFAULT_QR_CARD_TEMPLATE, QR_CARD_TEMPLATES, STARKNET_RECEIVE_ONLY_WARNING, qrCardToPngFile, type QrCardTemplate } from '../wallet/payment-links';
import {
  DEFAULT_TOKENS,
  isDefaultToken,
  orderAssetsByBalance,
  resolveTokenByTickerOrName,
  shortContract,
  tokenKeyOf,
  tokenSlug,
  type TokenRecord,
} from '../wallet/tokens';
import { AddTokenDialog } from './add-token';
import {
  ChainSearchSelect,
  readLastUsedChain,
  RECEIVE_RECENT_CHAINS_KEY,
} from './chain-search-select';
import { QrCard, QrCardPageFooter, QrCardPageHeader, qrCardSubtitle, qrCardTitle, qrCardTokenLabel, qrCardTokenSubline } from './qr-card';
import { ChainLogo, TokenLogo, chainLogoFor, qrCardHeaderLogoFor, tokenLogoFor } from './token-logo';
import { TokenPickerRow } from './token-picker-row';
import { Alert, AlertDescription } from '../ui/components/alert';
import { Button } from '../ui/components/button';
import { Card } from '../ui/components/card';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';

// Item 20: the three QR templates — plain address, payment request,
// Bawa web link.
type QrTemplate = 'address' | 'payment' | 'link';

// Lane D (usable-install): the Buy panel's wallet states. Each
// impossible state gets its own explanation and the next step, never
// a dead Buy button. (The "not set up yet" state is no longer
// panel-level: Lane B shows the provider picker instead, and each
// unconfigured provider row says so itself.)
type BuyStatus = 'idle' | 'opening' | 'opened' | 'load-failed' | 'blocked';

type BuyUnavailable = {
  title: string;
  body: string;
  to: string;
  action: string;
  variant: 'primary' | 'secondary';
  size: 'lg' | 'md';
};

function buyUnavailableState(
  vaultState: string,
  hasDestination: boolean,
): BuyUnavailable | null {
  if (vaultState === 'no-vault') {
    return {
      title: 'Create a wallet first',
      body: 'You need a wallet first.',
      to: '/create-wallet',
      action: 'Create a wallet',
      variant: 'primary',
      size: 'lg',
    };
  }
  if (vaultState === 'locked') {
    return {
      title: 'Unlock your wallet to buy',
      body: 'Unlock to see where a purchase would be delivered.',
      to: '/lock',
      action: 'Unlock',
      variant: 'primary',
      size: 'md',
    };
  }
  if (!hasDestination) {
    return {
      title: 'No address to deliver to',
      body: 'This wallet has no address on a network any Buy provider delivers to.',
      to: '/import-wallet',
      action: 'Import a wallet',
      variant: 'secondary',
      size: 'md',
    };
  }
  return null;
}

// Lane B (providers Phase 2): Ramp's regional restrictions
// (RESEARCH.md §2.1). Bawa cannot detect the buyer's region, so
// they are stated on the Ramp row rather than silently enforced;
// the pure gating helpers live in wallet/buy-providers.ts.
const RAMP_RESTRICTIONS =
  'Not available in Louisiana, Minnesota, Nevada, New Jersey, New York, Pennsylvania, Vermont, Washington or Puerto Rico. No USDT, USDT0, DAI or AUSD in the EU/EEA. No stablecoins in Texas.';

// Lane B: Banxa Referral is a plain redirect — what it cannot do.
const BANXA_LIMITS =
  'A plain redirect — no quote in Bawa, no webhooks and no order lookup.';

// Lane B (providers Phase 2): one row per Buy provider, in rank
// order. Each row states its keys, its indicative fee and its honest
// state — never a fake "Buy". A row has a button only when its
// provider is configured (and, for Ramp and Coinbase, when this
// wallet has an address on a network it delivers to).
function BuyProviderRow({
  provider,
  destination,
  destinations,
  buttonLabel,
  note,
  onBuy,
  buyDisabled,
  isActive,
  buyStatus,
}: {
  provider: BuyProviderInfo;
  destination: string | null;
  // Every delivery address, grouped by address with its networks
  // (null for providers that pre-fill a single address or none).
  // When present the row lists them instead of presenting the first
  // one as THE delivery address — the widget lets the buyer switch
  // network, and the purchase lands on that network's address.
  destinations?: Array<{ address: string; networks: string }> | null;
  buttonLabel: string | null;
  note: string | null;
  onBuy: () => void;
  buyDisabled: boolean;
  isActive: boolean;
  buyStatus: BuyStatus;
}) {
  // Lane C (C-11): the rank tag only shows on a usable row. A row
  // with no button is not configured, and a "Recommended" on it reads
  // as an endorsement of an option that does not work yet.
  const tag =
    buttonLabel === null
      ? null
      : provider.id === 'ramp'
        ? 'Recommended'
        : provider.id === 'banxa'
          ? 'Link only'
          : provider.id === 'transak'
            ? 'Needs a backend'
            : null;
  return (
    <Card>
      <div className="flex flex-col items-start gap-2 p-4">
        <p className="text-base font-semibold text-ink">
          {provider.rank}. {provider.name}
          {tag !== null ? ` — ${tag}` : ''}
        </p>
        <p className="text-base text-ink">{provider.keyCopy}</p>
        <p className="text-base text-ink">{provider.feeCopy}</p>
        {buttonLabel === null ? (
          <>
            {provider.readiness === 'needs-backend' ? (
              <p className="text-base text-ink">
                Needs a backend — {provider.setupCopy}
              </p>
            ) : provider.readiness === 'ready' ||
              provider.readiness === 'ready-no-prefill' ? (
              <p className="text-base text-ink">
                No address on a network {provider.name} delivers to.
              </p>
            ) : provider.id === 'coinbase' ? (
              <p className="text-base text-ink">{provider.setupCopy}</p>
            ) : (
              <p className="text-base text-ink">
                Not set up yet — {provider.setupCopy}
              </p>
            )}
            {note !== null && <p className="text-base text-ink">{note}</p>}
          </>
        ) : (
          <>
            {destinations !== null && destinations !== undefined ? (
              <>
                <p className="text-base font-semibold text-ink">
                  Deliver to
                </p>
                <ul className="w-full space-y-1">
                  {destinations.map((entry) => (
                    <li
                      key={entry.address}
                      className="w-full break-all font-mono text-xs text-ink"
                    >
                      {entry.address} — {entry.networks}
                    </li>
                  ))}
                </ul>
              </>
            ) : destination !== null ? (
              <>
                <p className="text-base font-semibold text-ink">
                  Deliver to
                </p>
                <p className="w-full break-all font-mono text-xs text-ink">
                  {destination}
                </p>
              </>
            ) : null}
            {note !== null && <p className="text-base text-ink">{note}</p>}
            <Button
              type="button"
              size="sm"
              disabled={buyDisabled}
              onClick={onBuy}
            >
              {buttonLabel}
            </Button>
          </>
        )}
        {isActive && buyStatus === 'opened' && (
          <p role="status" className="text-base text-ink">
            Pop-up opened — complete your purchase in the {provider.name}{' '}
            window.
          </p>
        )}
        {isActive && buyStatus === 'load-failed' && (
          <p role="alert" className="text-base text-ink">
            {provider.name} couldn&apos;t be opened — the purchase link
            couldn&apos;t be built.
          </p>
        )}
        {isActive && buyStatus === 'blocked' && (
          <p role="alert" className="text-base text-ink">
            Pop-up blocked. Allow pop-ups and try again.
          </p>
        )}
      </div>
    </Card>
  );
}

export function ReceiveScreen() {
  const {
    addresses,
    balances,
    tokenBalances,
    vaultAddresses,
    vaultState,
    selectedChain,
    setSelectedChain,
    customTokens,
    devnetEnabled,
    receiveAddresses: receiveAddressesRaw,
    receiveIndices: receiveIndicesRaw,
    nextReceiveAddress,
    // W-03 (receive discovery): the owned addresses at index 1 and up
    // for each chain, and the on-demand gap-limit scan that finds
    // addresses the wallet never showed.
    discoveredReceiveAddresses: discoveredReceiveAddressesRaw,
    discoverReceiveAddresses,
  } = useWallet();
  // Older mocked contexts may not provide the new fields; default them
  // so the screen still renders on the account address.
  const receiveAddresses = receiveAddressesRaw ?? {};
  const receiveIndices = receiveIndicesRaw ?? {};
  const discoveredReceiveAddresses = discoveredReceiveAddressesRaw ?? {};
  const [copyStatus, setCopyStatus] = useState('');
  const [amount, setAmount] = useState('');
  // Full token list (token gaps, item 2): the defaults plus user-added
  // tokens, on the networks this screen can receive on. Moved up: the
  // asset shortcut below resolves its token against this list before
  // the entry chain is picked.
  const allTokens = [...DEFAULT_TOKENS, ...(customTokens ?? [])];
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const entryReceiveChains = availableFor('receive');
  // Lane P2-C (F7): the asset-detail shortcut — /receive?chain=&token=
  // — pre-selects the asset and lands on its QR (details). The token
  // is the detail route's slug (tokenSlug, or a contract address); an
  // unknown slug is ignored, never an error — the chain still
  // pre-selects and the native coin is the fallback.
  const assetChainParam = searchParams.get('chain');
  const assetChain: ChainId | null =
    assetChainParam !== null &&
    (entryReceiveChains as readonly string[]).includes(assetChainParam)
      ? (assetChainParam as ChainId)
      : null;
  const assetTokenParam = searchParams.get('token');
  const assetToken: TokenRecord | null =
    assetChain === null || assetTokenParam === null
      ? null
      : (allTokens.find(
          (token) =>
            token.chain === assetChain &&
            (tokenSlug(token) === assetTokenParam.toLowerCase() ||
              token.contract.toLowerCase() === assetTokenParam.toLowerCase()),
        ) ?? null);
  // The asset prefill came from this screen's own URL. A manual
  // chain/token change abandons it: the params leave the URL, or a
  // later mount would resurrect the prefilled asset (Send's pattern).
  const assetPrefillRef = useRef(assetChain !== null);
  const [selectedToken, setSelectedToken] = useState<TokenRecord | null>(assetToken);
  const [tokenFilter, setTokenFilter] = useState('');
  const [addTokenOpen, setAddTokenOpen] = useState(false);
  // Item 20: stepped flow — network, then token, then amount + QR.
  // P1 (Lane S4, item 11): Receive opens on the QR for the last-used
  // chain when this wallet has an address on it — the common case
  // needs no chain step at all. Otherwise it opens on the chain step,
  // as before. The entry chain is the shared last-used pick the
  // picker records on every selection (Send's pattern). The asset
  // shortcut's chain leads them all: the user tapped Receive on that
  // asset's detail, so that asset's QR is the starting point.
  const lastUsedReceiveChain = readLastUsedChain(entryReceiveChains);
  // Deep Audit 2 (U-RECV-BTC): "has an address" is any entry, not
  // only a derivation-index-0 one — watch-only addresses live in
  // the same map but never satisfied the index === 0 check, so
  // Receive always fell back to Bitcoin (entryReceiveChains[0])
  // for an EVM-only watched wallet.
  const hasAddressOn = (chain: ChainId): boolean =>
    (vaultAddresses[chain] ?? []).length > 0 ||
    (addresses[chain] ?? []).length > 0;
  // The chains this wallet can actually receive on, in registry
  // order — the default entry chain comes from here, never from the
  // bare list head.
  const chainsWithAddress = entryReceiveChains.filter(hasAddressOn);
  const entryChain: ChainId | undefined = (() => {
    if (assetChain !== null) return assetChain;
    if (lastUsedReceiveChain !== null && hasAddressOn(lastUsedReceiveChain)) {
      return lastUsedReceiveChain;
    }
    // Deep Audit 2 follow-up (B-F3): a fresh wallet's headline address
    // is Ethereum — the entry chain leads with Ethereum when the wallet
    // has one, not the registry head (Bitcoin). Last-used and the asset
    // shortcut still lead; devnet keeps the registry order.
    if (!devnetEnabled && chainsWithAddress.includes('eth')) return 'eth';
    // First chain the wallet has an address on — an EVM-only
    // watched wallet opens on Ethereum, not Bitcoin.
    if (chainsWithAddress.length > 0) return chainsWithAddress[0];
    if (entryReceiveChains.includes(selectedChain)) return selectedChain;
    return entryReceiveChains[0];
  })();
  const entryChainHasAddress =
    entryChain !== undefined && hasAddressOn(entryChain);
  const initialStep: 'chain' | 'token' | 'details' =
    entryChain !== undefined &&
    entryChainHasAddress &&
    (assetChain !== null ||
      (lastUsedReceiveChain !== null && entryChain === lastUsedReceiveChain))
      ? 'details'
      : 'chain';
  const [step, setStep] = useState<'chain' | 'token' | 'details'>(initialStep);
  // The step the flow entered on (Send's pattern): the shared
  // selection is synced to the entry chain before paint, so the QR
  // the screen opens on is the chain the picker shows — never a
  // flash of another chain's QR first. A layout effect, not an
  // effect, for exactly that reason; it is a no-op unless the entry
  // chain differs from the context selection.
  const [entryStep] = useState(initialStep);
  // Deep Audit 2 (U-RECV-BTC): the shared selection is synced to
  // the entry chain once, before paint — on the details step so the
  // QR the screen opens on is the chain the picker shows, and on
  // the chain step so the picker itself opens on the chain the
  // wallet actually has an address on (an EVM-only watched wallet
  // opened on Bitcoin before this, because the context selection
  // defaults to it). Once-only by ref: a later manual pick must
  // never be yanked back to the entry chain.
  const entrySyncedRef = useRef(false);
  useLayoutEffect(() => {
    if (
      !entrySyncedRef.current &&
      entryChain !== undefined &&
      entryChainHasAddress &&
      entryChain !== selectedChain &&
      typeof setSelectedChain === 'function'
    ) {
      entrySyncedRef.current = true;
      setSelectedChain(entryChain);
    }
  }, [entryStep, entryChain, entryChainHasAddress, selectedChain, setSelectedChain]);
  const [template, setTemplate] = useState<QrTemplate | null>(null);
  // QR-cards programme, Lane E: which of the seven card templates
  // the card renders in — and which one Share/Download draw to PNG.
  // Default B (Paper), Bawa's own system.
  const [cardTemplate, setCardTemplate] = useState<QrCardTemplate>(DEFAULT_QR_CARD_TEMPLATE);
  // Deep Audit 4 (F2, §5.1 rebuild — the owner's correction): the
  // details step is two panels behind a Share / Manage tab. The
  // primary Share panel fits the viewport; customisation, the share
  // link, address rotation and the warnings are one deliberate tap
  // away in Manage, not a long scroll below. The Manage panel stays
  // mounted (hidden), so every control in it keeps working exactly
  // as before.
  const [detailsTab, setDetailsTab] = useState<'share' | 'manage'>('share');
  const [isRotating, setIsRotating] = useState(false);
  // W-03 (receive discovery): the on-demand gap-limit scan for this
  // chain — "Check for payments to older addresses". The message
  // reports what the scan found (or why it stopped).
  const [isScanning, setIsScanning] = useState(false);
  const [scanMessage, setScanMessage] = useState<string | null>(null);
  const qrRef = useRef<HTMLDivElement | null>(null);

  // Lane D (usable-install) + Lane B (providers Phase 2): the Buy
  // panel (?buy=1) — a provider picker, not one provider. Its state
  // lives here with the rest of the screen's state so the panel can
  // early-return below.
  const buyMode = searchParams.get('buy') === '1';
  const [buyStatus, setBuyStatus] = useState<BuyStatus>('idle');
  const [buyProvider, setBuyProvider] = useState<BuyProviderId | null>(null);
  // Lane X (Lane D #70): the Buy provider picker is one select bar.
  // The 7 provider rows were all "Not set up yet" with owner-facing
  // setup copy; the selected provider's row carries its setup copy.
  const [selectedBuyProvider, setSelectedBuyProvider] =
    useState<BuyProviderId>('ramp');
  const buyAppId = coinbaseOnrampAppId();
  // The destinations are cheap to recompute (ten entries at most),
  // so no memo: each provider row shows the destinations on the
  // networks it delivers to, and the widget itself is the picker
  // for the rest.
  const buyDestinations = onrampDestinations({
    receiveAddresses,
    vaultAddresses,
    watchAddresses: addresses,
  });
  // The panel's default address: the destination for the chain
  // being viewed when Coinbase covers it, else the first in map
  // order; it is also the widget's default network. The Coinbase
  // row lists every destination — the panel never presents the
  // default as the only delivery address — and every destination
  // goes in the URL.
  const buyDestination: OnrampDestination | null =
    preferredBuyDestination(buyDestinations, selectedChain) ?? null;
  // Lane B: the same address resolution, per provider map. Ramp and
  // MoonPay need a destination to pre-fill; Onramper and Mercuryo
  // carry no pre-fill (their addresses need a server signature), so
  // they need none; Banxa pre-fills when it can and opens bare when
  // it cannot.
  const rampDestinations = buyDestinationsFor(RAMP_ASSET_BY_CHAIN, {
    receiveAddresses,
    vaultAddresses,
    watchAddresses: addresses,
  });
  const moonpayDestinations = buyDestinationsFor(
    MOONPAY_CURRENCY_BY_CHAIN,
    {
      receiveAddresses,
      vaultAddresses,
      watchAddresses: addresses,
    },
  );
  const banxaDestinationList = banxaDestinations({
    receiveAddresses,
    vaultAddresses,
    watchAddresses: addresses,
  });
  const hasAnyBuyDestination =
    buyDestinations.length > 0 ||
    rampDestinations.length > 0 ||
    moonpayDestinations.length > 0 ||
    banxaDestinationList.length > 0;
  const buyUnavailable = buyUnavailableState(
    vaultState,
    hasAnyBuyDestination,
  );

  function handleBuy(): void {
    const onrampAddresses =
      buyDestination === null
        ? null
        : buildOnrampAddresses(buyDestinations);
    if (
      buyAppId === null ||
      buyDestination === null ||
      onrampAddresses === null
    ) {
      return;
    }
    setBuyStatus('opening');
    const outcome = openCoinbaseOnramp({
      appId: buyAppId,
      addresses: onrampAddresses,
      defaultNetwork: buyDestination.network,
    });
    if (outcome === 'load-failed') setBuyStatus('load-failed');
    else if (outcome === 'blocked') setBuyStatus('blocked');
    else setBuyStatus('opened');
  }

  // Lane B: open one provider row's widget. Coinbase keeps its own
  // opener (handleBuy above); the rest share openBuyProviderUrl.
  // The URL is built first so a build failure closes nothing — the
  // pop-up only opens once the URL exists.
  function handleBuyProvider(id: BuyProviderId): void {
    if (devnetEnabled === true) return;
    setBuyProvider(id);
    if (id === 'coinbase') {
      handleBuy();
      return;
    }
    let url: string;
    try {
      switch (id) {
        case 'ramp': {
          const dest = preferredBuyDestination(rampDestinations, selectedChain);
          const key = rampHostApiKey();
          if (key === null || dest === undefined) return;
          url = buildRampUrl({
            hostApiKey: key,
            userAddress: dest.address,
            enabledCryptoAssets: rampEnabledAssetsFor(dest.chain),
          });
          break;
        }
        case 'moonpay': {
          const key = moonpayPublishableKey();
          if (key === null) return;
          url = buildMoonpayUrl({
            apiKey: key,
            defaultCurrencyCode: preferredBuyDestination(
              moonpayDestinations,
              selectedChain,
            )?.asset,
          });
          break;
        }
        case 'onramper': {
          const key = onramperApiKey();
          if (key === null) return;
          url = buildOnramperUrl({ apiKey: key });
          break;
        }
        case 'banxa': {
          const ref = banxaPartnerRef();
          if (ref === null) return;
          const dest = preferredBuyDestination(
            banxaDestinationList,
            selectedChain,
          );
          url = buildBanxaUrl({
            partnerRef: ref,
            walletAddress: dest?.address,
            coinType: dest?.coinType,
            blockchain: dest?.blockchain,
          });
          break;
        }
        case 'mercuryo': {
          const widgetId = mercuryoWidgetId();
          if (widgetId === null) return;
          url = buildMercuryoUrl({ widgetId });
          break;
        }
        case 'transak':
          return;
      }
    } catch {
      setBuyStatus('load-failed');
      return;
    }
    setBuyStatus('opening');
    const outcome = openBuyProviderUrl(url);
    if (outcome === 'blocked') setBuyStatus('blocked');
    else setBuyStatus('opened');
  }

  // Lane B: what one provider row shows. destination is the address
  // the purchase is delivered to (null when the row pre-fills
  // nothing); destinations lists every delivery address grouped by
  // address with its networks (Coinbase only — the other rows
  // pre-fill one address or none); buttonLabel null means no
  // button — the row states why.
  function buyRowFor(provider: BuyProviderInfo): {
    destination: string | null;
    destinations: Array<{ address: string; networks: string }> | null;
    buttonLabel: string | null;
    note: string | null;
  } {
    switch (provider.id) {
      case 'ramp': {
        if (provider.readiness !== 'ready') {
          return {
            destination: null,
            destinations: null,
            buttonLabel: null,
            note: RAMP_RESTRICTIONS,
          };
        }
        const dest = preferredBuyDestination(rampDestinations, selectedChain);
        if (dest === undefined) {
          return {
            destination: null,
            destinations: null,
            buttonLabel: null,
            note: RAMP_RESTRICTIONS,
          };
        }
        return {
          destination: dest.address,
          destinations: null,
          buttonLabel: 'Buy with Ramp',
          note: RAMP_RESTRICTIONS,
        };
      }
      case 'moonpay': {
        if (provider.readiness !== 'ready-no-prefill') {
          return {
            destination: null,
            destinations: null,
            buttonLabel: null,
            note: null,
          };
        }
        return {
          destination: null,
          destinations: null,
          buttonLabel: 'Buy with MoonPay',
          note: 'Your address can’t be pre-filled yet — address pre-fill needs a signing backend. You’ll paste your own address inside MoonPay.',
        };
      }
      case 'onramper': {
        if (provider.readiness !== 'ready-no-prefill') {
          return {
            destination: null,
            destinations: null,
            buttonLabel: null,
            note: null,
          };
        }
        return {
          destination: null,
          destinations: null,
          buttonLabel: 'Buy with Onramper',
          note: 'Your address can’t be pre-filled yet — passing wallet addresses needs a server-signed URL. You’ll paste your own address inside Onramper.',
        };
      }
      case 'banxa': {
        if (provider.readiness !== 'ready') {
          return {
            destination: null,
            destinations: null,
            buttonLabel: null,
            note: BANXA_LIMITS,
          };
        }
        const dest = preferredBuyDestination(
          banxaDestinationList,
          selectedChain,
        );
        return {
          destination: dest?.address ?? null,
          destinations: null,
          buttonLabel: 'Buy with Banxa',
          note: BANXA_LIMITS,
        };
      }
      case 'transak':
        return {
          destination: null,
          destinations: null,
          buttonLabel: null,
          note: null,
        };
      case 'mercuryo': {
        if (provider.readiness !== 'ready-no-prefill') {
          return {
            destination: null,
            destinations: null,
            buttonLabel: null,
            note: null,
          };
        }
        return {
          destination: null,
          destinations: null,
          buttonLabel: 'Buy with Mercuryo',
          note: 'Your address can’t be pre-filled yet — you’ll paste your own address inside Mercuryo.',
        };
      }
      case 'coinbase': {
        if (provider.readiness !== 'ready') {
          return {
            destination: null,
            destinations: null,
            buttonLabel: null,
            note: null,
          };
        }
        if (buyDestination === null) {
          return {
            destination: null,
            destinations: null,
            buttonLabel: null,
            note: null,
          };
        }
        // The row lists every destination, grouped by address:
        // EVM chains share one address, so the list is short (one
        // line per address, with its networks). The first address
        // stays the default the widget opens on.
        const grouped = new Map<string, string[]>();
        for (const dest of buyDestinations) {
          const names = grouped.get(dest.address) ?? [];
          names.push(chainConfig(dest.chain).displayName);
          grouped.set(dest.address, names);
        }
        return {
          destination: buyDestination.address,
          destinations: [...grouped.entries()].map(
            ([address, names]) => ({
              address,
              networks: names.join(', '),
            }),
          ),
          buttonLabel: 'Buy with Coinbase',
          note: 'Change the network and asset in Coinbase — the purchase lands on the address for the network you pick.',
        };
      }
    }
  }

  // Phase 8: the receive chains (and the token list below, which is
  // filtered on the same list) are the template's allowlist, not every
  // chain that can receive. The picker itself filters again.
  const chains = filterAllowedChains(availableFor('receive'));
  const chain = chains.includes(selectedChain) ? selectedChain : chains[0];

  // The tokens on the networks this screen can receive on (allTokens
  // is declared above, with the asset shortcut). Native coins are the
  // network list above; this list is the tokens.
  const visibleTokens = allTokens.filter((token) => chains.includes(token.chain));
  // Item 20: the token step lists only the selected network's tokens.
  const chainTokens = visibleTokens.filter((token) => token.chain === chain);
  const filter = tokenFilter.trim();
  const matchedKeys = new Set(
    filter === ''
      ? []
      : resolveTokenByTickerOrName(filter, chainTokens).map(
          (token) => `${token.chain}:${token.contract.toLowerCase()}`,
        ),
  );
  const filteredTokens =
    filter === ''
      ? chainTokens
      : chainTokens.filter((token) =>
          matchedKeys.has(`${token.chain}:${token.contract.toLowerCase()}`),
        );

  // The selected asset: a token, or the selected network's native coin.
  const effectiveToken =
    selectedToken !== null && chains.includes(selectedToken.chain) ? selectedToken : null;
  const assetSymbol = effectiveToken?.symbol ?? (chain ? chainConfig(chain).symbol : '');
  const assetDecimals = effectiveToken?.decimals ?? (chain ? CHAIN_DECIMALS[chain] : 18);

  function selectChain(next: ChainId): void {
    setCopyStatus('');
    setAmount('');
    setSelectedToken(null);
    setSelectedChain(next);
    setTemplate(null);
    setDetailsTab('share');
    setStep('token');
    // A manual chain change abandons the asset shortcut, when one
    // brought the user here: its params leave the URL, or a later
    // mount would resurrect the prefilled asset (Send's pattern).
    if (assetPrefillRef.current) {
      assetPrefillRef.current = false;
      navigate('/receive', { replace: true });
    }
  }

  // A null token is the selected network's native coin.
  function selectToken(token: TokenRecord | null): void {
    setCopyStatus('');
    setAmount('');
    setSelectedToken(token);
    if (token !== null) setSelectedChain(token.chain);
    setTemplate(null);
    setDetailsTab('share');
    setStep('details');
    // A manual token change abandons the asset shortcut, same as a
    // chain change above.
    if (assetPrefillRef.current) {
      assetPrefillRef.current = false;
      navigate('/receive', { replace: true });
    }
  }

  const vaultAddress = chain ? vaultAddresses[chain][0] : undefined;
  const watchAddress = chain
    ? addresses[chain].find((entry) => entry.index === 0)?.address
    : undefined;
  // Lane C, item 8 — the HD wallet: the QR card shows the receiving
  // address for this account, derived from the next unused index, while
  // the list above keeps the multichain view (one address per network).
  // While the rotation is still loading, fall back to the account address.
  const hdAddress = chain ? receiveAddresses[chain] ?? null : null;
  const address = hdAddress ?? vaultAddress ?? watchAddress;
  const isWatchOnly = address !== undefined && vaultAddress === undefined;
  const receiveIndex = chain ? receiveIndices[chain] ?? 0 : 0;
  // Rotation only applies to the vault's own addresses: a watch-only
  // address has no phrase to derive from. Lane A: every chain rotates,
  // SOL and TON included.
  const canRotate =
    chain !== undefined &&
    vaultAddress !== undefined &&
    !isWatchOnly &&
    canRotateReceiveAddress(chain);

  async function newReceiveAddress(): Promise<void> {
    if (!chain || !nextReceiveAddress || isRotating) return;
    setIsRotating(true);
    setCopyStatus('');
    try {
      await nextReceiveAddress(chain);
      setCopyStatus('New receiving address ready.');
    } catch (cause) {
      setCopyStatus(
        cause instanceof Error
          ? humanReasonMessage(cause.message, 'general')
          : 'Unable to make a new address.',
      );
    } finally {
      setIsRotating(false);
    }
  }

  // W-03 (receive discovery): scan this chain's receive indices past
  // the highest known one, up to 20 consecutive unused addresses, and
  // record every used address found. Found addresses join the
  // dashboard total and history at once (the context refreshes after
  // the scan). A probe error still keeps the addresses found before
  // it, and says so.
  async function scanForOlderPayments(): Promise<void> {
    if (!chain || !discoverReceiveAddresses || isScanning) return;
    setIsScanning(true);
    setScanMessage(null);
    try {
      const result = await discoverReceiveAddresses(chain);
      if (result.found.length > 0) {
        setScanMessage(
          result.stopped === 'error'
            ? `Found ${result.found.length} older address${result.found.length === 1 ? '' : 'es'} before the check stopped: ${result.error === undefined ? 'unknown error' : humanReasonMessage(result.error, 'general')}. Try again to look further.`
            : `Found ${result.found.length} older address${result.found.length === 1 ? '' : 'es'}. Their balances are now in the dashboard total.`,
        );
      } else if (result.stopped === 'error') {
        setScanMessage(
          `The check stopped early: ${result.error === undefined ? 'unknown error' : humanReasonMessage(result.error, 'general')}. No older addresses were found before it — try again.`,
        );
      } else {
        setScanMessage('No payments to older addresses found.');
      }
    } catch (cause) {
      setScanMessage(
        cause instanceof Error ? cause.message : 'Could not check for older payments.',
      );
    } finally {
      setIsScanning(false);
    }
  }

  const amountError =
    amount.trim() === ''
      ? null
      : decimalToBaseUnits(amount, assetDecimals) === null
        ? 'Enter a valid amount.'
        : null;

  // Payment-request URI (token gaps, item 3 — payment-links.ts): BIP-21
  // for BTC/LTC/DOGE, EIP-681 for EVM natives and ERC-20 transfers,
  // Solana Pay for SOL, ton://transfer for TON. TRON has no standard
  // payment URI, so its QR stays the plain address and the amount is
  // shown as text — the share link below still carries amount + address.
  const paymentUri = (() => {
    if (!address || !chain || amountError) return null;
    const trimmed = amount.trim();
    const result = buildPaymentUri({
      chain,
      address,
      amount: trimmed === '' ? undefined : trimmed,
      tokenContract: effectiveToken?.contract,
      tokenDecimals: effectiveToken?.decimals,
    });
    return result.ok ? result.uri : null;
  })();
  const paymentUriUnavailable =
    address !== undefined &&
    chain !== undefined &&
    amount.trim() !== '' &&
    !amountError &&
    paymentUri === null;

  // Bawa web deep link: opens this app's Send screen with chain,
  // address, amount and token prefilled. Works on desktop wallets too,
  // and covers chains with no payment-URI standard (TRON).
  const shareLink =
    address && chain
      ? buildBawaSendLink(window.location.origin, {
          chain,
          to: address,
          amount: amount.trim() === '' || amountError ? undefined : amount.trim(),
          token: effectiveToken?.contract,
        })
      : '';

  // Item 20: three QR templates — the plain address, the payment
  // request (when the chain has a payment-URI standard and, for tokens,
  // an amount), and the Bawa web link. The main QR is the selected
  // template; the other two sit below it, small, and tapping one swaps
  // it into the main slot. The default keeps the old behaviour: the
  // payment request when one exists, else the plain address.
  const qrTemplates: Array<{ id: QrTemplate; label: string; value: string | null }> = [
    { id: 'address', label: 'Address', value: address ?? null },
    { id: 'payment', label: 'Payment', value: paymentUri },
    { id: 'link', label: 'Share link', value: shareLink === '' ? null : shareLink },
  ];
  // Lane 7: a selected template that has no value (a token payment
  // with no amount yet, or TRON, which has no payment-URI standard)
  // falls back to the plain address — the main QR never silently
  // shows one template while the screen names another.
  const requestedTemplate: QrTemplate =
    template ?? (paymentUri !== null ? 'payment' : 'address');
  const effectiveTemplate: QrTemplate =
    qrTemplates.find((candidate) => candidate.id === requestedTemplate)
      ?.value != null
      ? requestedTemplate
      : 'address';
  // Why the payment template is unavailable, when it is: a token
  // payment needs an amount first; TRON has no payment-request
  // standard at all (its QR stays the plain address and the share
  // link still carries the amount).
  const paymentNeedsAmount =
    effectiveToken !== null && amount.trim() === '' && paymentUri === null;
  const paymentHint =
    paymentNeedsAmount
      ? 'Payment request needs an amount — enter one below.'
      : chain === 'trx' && amount.trim() === ''
        ? 'TRON has no payment-request standard — the share link still carries the amount.'
        : null;
  const mainQr =
    qrTemplates.find((candidate) => candidate.id === effectiveTemplate)?.value ??
    address ??
    '';

  async function copyText(value: string, okMessage: string): Promise<void> {
    setCopyStatus('');
    try {
      await navigator.clipboard.writeText(value);
      setCopyStatus(okMessage);
    } catch {
      setCopyStatus('Unable to copy. Please copy it manually.');
    }
  }

  async function copyAddress() {
    if (!address) return;
    await copyText(address, 'Address copied.');
  }

  async function copyLink() {
    if (!shareLink) return;
    await copyText(shareLink, 'Payment link copied.');
  }

  async function sharePayment() {
    if (!address || !shareLink) return;
    setCopyStatus('');
    // Sharing attaches the QR card as a PNG image (UI/UX Round 2,
    // item 1): the file is the card — QR, amount, address, token +
    // chain with both logos — the same card the screen shows. The
    // payment URI stays in the text and the Bawa link in the URL.
    // When the platform cannot share files, the PNG downloads
    // instead — the link is only copied as a last resort.
    const file = await qrPngFile();
    if (
      file !== null &&
      typeof navigator.canShare === 'function' &&
      navigator.canShare({ files: [file] })
    ) {
      try {
        await navigator.share({
          files: [file],
          title: `Receive ${assetSymbol}`,
          text: paymentUri ?? address,
          url: shareLink,
        });
        setCopyStatus('Card shared.');
        return;
      } catch (error: unknown) {
        // A cancelled share sheet is not an error; fall through to download.
        if ((error as Error | undefined)?.name === 'AbortError') return;
      }
    }
    if (file !== null) {
      try {
        downloadBlob(file, file.name);
        setCopyStatus(
          'Sharing is not available here. The QR code was downloaded instead.',
        );
        return;
      } catch {
        // Fall through to copying the link.
      }
    }
    await copyText(shareLink, 'Payment link copied.');
  }

  function qrFileName(): string {
    return `bawa-receive-${chain}${effectiveToken ? `-${effectiveToken.symbol.toLowerCase()}` : ''}.png`;
  }

  // The amount as the card shows it — null when no amount is set.
  const amountText =
    amount.trim() === '' || amountError
      ? null
      : `${amount.trim()} ${assetSymbol}`;

  async function qrPngFile(): Promise<File | null> {
    const svg = qrRef.current?.querySelector('#qr-card-qr svg');
    if (!svg || !address || !chain) return null;
    // The PNG is the same card the screen shows, in the picked
    // template — PNG parity first, template variants second. The
    // export is 1080 px wide (the DESIGN.md target); the 640 px
    // floor is the exporter's default for its other callers.
    const networkName =
      devnetEnabled
        ? (devnetChainConfigOrUndefined(chain)?.devnetName ?? config.displayName)
        : config.displayName;
    try {
      return await qrCardToPngFile(
        new XMLSerializer().serializeToString(svg),
        {
          amountText: amountText ?? 'Any amount',
          address,
          tokenLabel: qrCardTokenLabel(effectiveToken, chain),
          title: qrCardTitle(effectiveToken, chain),
          subtitle: qrCardSubtitle(
            chain,
            devnetEnabled
              ? (devnetChainConfigOrUndefined(chain)?.devnetName ??
                config.displayName)
              : undefined,
          ),
          networkName,
          subline:
            effectiveToken === null
              ? undefined
              : qrCardTokenSubline(effectiveToken, chain),
          // The Starknet receive-only warning rides on the exported
          // PNG too — same text, same place (after the subtitle,
          // before the QR tile), so the shared card warns wherever
          // it is seen.
          warning:
            chain === 'starknet'
              ? STARKNET_RECEIVE_ONLY_WARNING
              : undefined,
          template: cardTemplate,
          width: 1080,
          // Lane 4 (honest remains, 2026-11-28): the exported PNG
          // shares the on-screen header logo - a native coin's chain
          // mark, a token's own resolved icon - so the file never
          // shows the link mark where the screen shows the real logo.
          tokenLogoSrc: qrCardHeaderLogoFor(effectiveToken, chain),
          chainLogoSrc: chainLogoFor(chain) ?? tokenLogoFor(chain),
        },
        qrFileName(),
      );
    } catch {
      return null;
    }
  }

  function downloadBlob(blob: Blob, fileName: string): void {
    const url = URL.createObjectURL(blob);
    const anchor = document.createElement('a');
    anchor.href = url;
    anchor.download = fileName;
    document.body.appendChild(anchor);
    anchor.click();
    anchor.remove();
    URL.revokeObjectURL(url);
  }

  async function downloadQr() {
    const file = await qrPngFile();
    if (!file) {
      setCopyStatus('Unable to download the card.');
      return;
    }
    try {
      downloadBlob(file, file.name);
      setCopyStatus('Card downloaded.');
    } catch {
      setCopyStatus('Unable to download the card.');
    }
  }

  if (!chain) {
    return (
      <div className="space-y-6">
        <h1 className="font-bold text-ink">Receive</h1>
        <p className="text-base text-ink">
          Receive isn't available for this network yet.
        </p>
      </div>
    );
  }

  const config = chainConfig(chain);

  // Item 20: the token step lists the native coin and the chain's
  // tokens balance-first (non-zero balances at the top, in the order
  // top wallets use). Receive loads no price feed, so the order is
  // hasBalance, then registry order.
  const nativeMatchesFilter =
    filter === '' ||
    config.displayName.toLowerCase().includes(filter.toLowerCase()) ||
    config.symbol.toLowerCase().includes(filter.toLowerCase());
  const orderedAssets = orderAssetsByBalance([
    ...(nativeMatchesFilter
      ? [
          {
            token: null as TokenRecord | null,
            hasBalance: balances?.[chain]?.status === 'available',
            fiatMinorUnits: null as number | null,
          },
        ]
      : []),
    ...filteredTokens.map((token) => ({
      token,
      hasBalance:
        tokenBalances?.[tokenKeyOf(token)]?.status === 'available',
      fiatMinorUnits: null as number | null,
    })),
  ]);

  // Lane D (usable-install) + Lane B (providers Phase 2): ?buy=1
  // renders the Buy provider picker instead of the stepped flow —
  // the dashboard Buy tile links here (/receive?buy=1, the
  // /send?scan=1 precedent). A separate /buy route cannot fit the
  // bundle budget (see onramp.ts): the panel reuses this screen's
  // Card/Button. There is no network picker here on purpose: each
  // widget itself is the picker — the addresses handed to it cover
  // every deliverable network.
  if (buyMode) {
    return (
      <div className="space-y-3">
        <h1 className="font-bold text-ink">Buy crypto</h1>
        <p className="text-base text-ink">
          <Link
            to="/receive"
            className="inline-flex min-h-11 items-center font-medium text-link underline underline-offset-4"
          >
            Back to Receive
          </Link>
        </p>
        {buyUnavailable !== null ? (
          <Card>
            <div className="flex flex-col items-start gap-2 p-4">
              <p className="text-base font-semibold text-ink">
                {buyUnavailable.title}
              </p>
              <p className="text-base text-ink">{buyUnavailable.body}</p>
              <Button asChild variant={buyUnavailable.variant} size={buyUnavailable.size}>
                <Link to={buyUnavailable.to}>{buyUnavailable.action}</Link>
              </Button>
            </div>
          </Card>
        ) : (
          <>
            {devnetEnabled === true && (
              <p className="text-base text-ink">
                Buying is off in devnet.
              </p>
            )}
            {(() => {
              const providers = buyProviders();
              // One predicate with the Home Buy tile (DECISIONS
              // section 86): configured provider, picker; none, the
              // honest panel below.
              const anyUsable = anyBuyProviderUsable();
              const selected =
                providers.find((provider) => provider.id === selectedBuyProvider) ??
                providers[0];
              if (selected === undefined) return null;
              const row = buyRowFor(selected);
              // Lane G: with no provider configured, the picker and
              // per-provider setup internals are owner-facing noise.
              // One honest panel instead; the picker returns as soon
              // as any provider is usable.
              if (!anyUsable) {
                return (
                  <Card>
                    <div className="flex flex-col items-start gap-2 p-4">
                      <p className="text-base font-semibold text-ink">
                        Buy isn&apos;t set up yet
                      </p>
                      <p className="text-base text-ink">
                        No buy provider is configured in this wallet yet,
                        so there is nothing to buy with here. You can
                        still receive crypto to your address.
                      </p>
                      <Button asChild variant="secondary" size="md">
                        <Link to="/receive">Receive instead</Link>
                      </Button>
                    </div>
                  </Card>
                );
              }
              return (
                <>
                  <div className="space-y-2">
                    <Label htmlFor="buy-provider">Provider</Label>
                    <select
                      id="buy-provider"
                      aria-label="Buy provider"
                      className="h-12 w-full rounded-flat-sm border border-ink bg-paper px-4 text-base text-ink"
                      value={selected.id}
                      onChange={(event) =>
                        setSelectedBuyProvider(event.target.value as BuyProviderId)
                      }
                    >
                      {providers.map((provider) => (
                        <option key={provider.id} value={provider.id}>
                          {provider.rank}. {provider.name}
                        </option>
                      ))}
                    </select>
                  </div>
                  <BuyProviderRow
                    provider={selected}
                    destination={row.destination}
                    destinations={row.destinations}
                    buttonLabel={row.buttonLabel}
                    note={row.note}
                    onBuy={() => handleBuyProvider(selected.id)}
                    buyDisabled={
                      // Disabled while a pop-up is opening or already
                      // open — a second click would open a duplicate
                      // pop-up for the same purchase.
                      devnetEnabled === true ||
                      buyStatus === 'opening' ||
                      buyStatus === 'opened'
                    }
                    isActive={buyProvider === selected.id}
                    buyStatus={buyStatus}
                  />
                </>
              );
            })()}
          </>
        )}
      </div>
    );
  }

  // S1 (single-column stacked): the heading, the chain/token pickers
  // and, on the details step, the summary line + QR card stack
  // full-width, one below another, at every width - no right column,
  // no sticky preview column.
  return (
    <div className="space-y-3">
      {/* Deep Audit 4 (F2, §5.1 rebuild): the heading and the step
          label share one row — two stacked lines cost a viewport
          line the QR needs. */}
      <div className="flex items-baseline justify-between gap-3">
        <h1 className="font-bold text-ink">Receive</h1>
        {/* C-8: every step is labelled, including the details (QR)
            step — the screen used to never say where the user was in
            the flow. */}
        <p className="text-sm font-medium text-panel-text-muted">
          {step === 'chain'
            ? 'Step 1 of 3: Network'
            : step === 'token'
              ? 'Step 2 of 3: Token'
              : 'Step 3 of 3: Share'}
        </p>
      </div>

      {step === 'chain' && (
      <section aria-labelledby="receive-addresses-heading" className="space-y-3">
        {/* Round 2, item 8: the step label above ("Step 1 of 3: Network")
            is the visible title; the heading stays for screen readers. */}
        <h2 id="receive-addresses-heading" className="sr-only">
          Choose a network
        </h2>
        {/* P1 (Lane S4, item 11): the network picker is the one shared
            searchable chain picker — search, family grouping, logos,
            Recent + last-used first — not a second picker. Picking a
            network records it as last-used, so the next visit opens
            straight on its QR.
            Detail+proportion programme: capped at desktop width — the
            full-width 992 px select for one control read stretched
            and empty. The step-1 flow is unchanged by design: the
            displayed chain is a default, not a selection, and the
            address appears only once a network is picked. */}
        <div className="desktop:max-w-md">
          <ChainSearchSelect
            chains={chains}
            value={chain}
            onChange={selectChain}
            id="receive-chain"
            recentKey={RECEIVE_RECENT_CHAINS_KEY}
          />
        </div>
        {/* Deep Audit 2 (E-F18): step 1 used to open on Bitcoin for
            an EVM-only wallet with an empty page below and nothing
            telling the user to pick a network. */}
        <p className="text-sm text-muted-foreground">
          Choose a network to see your address.
        </p>
      </section>
      )}

      {step === 'token' && (
      <section aria-labelledby="receive-tokens-heading" className="space-y-3">
        {/* Round 2, item 8: the heading, network and Back share one row
            and the explainer is gone — the native coin first, then every
            token, with a tick for verified, reads without it. */}
        <div className="flex items-center justify-between gap-3">
          <h2 id="receive-tokens-heading" className="font-semibold text-ink">
            {`Token · ${config.displayName}`}
          </h2>
          <Button type="button" variant="secondary" size="sm" onClick={() => setStep('chain')}>
            Back
          </Button>
        </div>
        <div className="space-y-1">
          <Label htmlFor="receive-token-filter" className="sr-only">
            Find a token by ticker or name
          </Label>
          <Input
            id="receive-token-filter"
            type="text"
            value={tokenFilter}
            onChange={(event) => setTokenFilter(event.target.value)}
            placeholder="Find a token — e.g. USDC"
            height="md"
          />
        </div>
        {orderedAssets.length === 0 ? (
          <p className="text-base text-ink">
            {filter === ''
              ? `No tokens yet on ${config.displayName}.`
              : `No token found for “${filter}”. Try Add token — it searches CoinGecko by ticker or name.`}
          </p>
        ) : (
          <ul className="space-y-2">
            {orderedAssets.map(({ token }) => {
              if (token === null) {
                return (
                  <li
                    key={`native:${chain}`}
                    className={`flex items-center gap-2 rounded-flat-sm border border-ink p-1.5 ${
                      selectedToken === null ? 'bg-sun' : 'bg-paper'
                    }`}
                  >
                    <button
                      type="button"
                      aria-pressed={selectedToken === null}
                      onClick={() => selectToken(null)}
                      // V-5: 44 px target, like every TokenPickerRow
                      // below (min-h-14) — the native row used to be
                      // 36 px, the smallest tap target on the screen.
                      className="flex min-h-11 min-w-0 flex-1 items-center gap-2 rounded-flat-sm text-left text-ink"
                    >
                      {/* Lane G: the real chain mark (see above). */}
                      <ChainLogo chain={chain} size={24} />
                      <span className="min-w-0 flex-1 truncate text-base font-semibold">
                        {config.displayName} · {config.symbol} · Native coin
                      </span>
                    </button>
                  </li>
                );
              }
              const tokenConfig = chainConfig(token.chain);
              const selected =
                effectiveToken !== null &&
                effectiveToken.chain === token.chain &&
                effectiveToken.contract.toLowerCase() === token.contract.toLowerCase();
              return (
                <TokenPickerRow
                  key={`${token.chain}:${token.contract.toLowerCase()}`}
                  selected={selected}
                  onSelect={() => selectToken(token)}
                  logo={
                    <>
                      {/* Lane G: the real token mark (see above) —
                          WETH and the USDT variants resolve to real
                          logos now instead of the yellow ticker badge. */}
                      <TokenLogo
                        symbol={token.symbol}
                        size={24}
                        iconUrl={token.iconUrl ?? null}
                        allowSymbolLogo={isDefaultToken(token)}
                      />
                    </>
                  }
                >
                  {/* Deep Audit 2 (E-F14): the row used to join its
                      parts with literal "·" separators, so a wrap
                      stranded one at a line end. Each part is a nowrap unit now,
                      and the row wraps between units, never inside
                      one. */}
                  <span className="flex flex-wrap items-center gap-x-2">
                    <span className="flex min-w-0 items-baseline gap-1">
                      <span className="min-w-0 truncate">{token.name}</span>
                      <span className="shrink-0 whitespace-nowrap">{` · ${token.symbol}`}</span>
                    </span>
                    <span className="shrink-0 whitespace-nowrap font-normal text-ink">
                      {`${tokenConfig.displayName} · ${shortContract(token.contract)}`}
                    </span>
                  </span>
                </TokenPickerRow>
              );
            })}
          </ul>
        )}
        <Button type="button" variant="secondary" size="sm" onClick={() => setAddTokenOpen(true)}>
          Add token
        </Button>
        <AddTokenDialog open={addTokenOpen} onOpenChange={setAddTokenOpen} />
      </section>
      )}

      {step === 'details' && (
        <>
        {/* S1: on the details step the summary line sits above the QR
            card in the single column - the card keeps its centred
            448px width. */}
        <div className="space-y-2">
      <p className="flex items-center justify-between gap-3 text-base text-ink">
        <span>
          {`${config.displayName} · ${assetSymbol}`}
        </span>
        <Button type="button" variant="secondary" onClick={() => setStep('token')}>
          Back
        </Button>
      </p>

      </div>
      <div className="space-y-2 lg:mx-auto lg:w-full lg:max-w-3xl">
      {/* Deep Audit 4 (F2, §5.1 rebuild — the owner's correction):
          the details step is two panels, not one long stack. Share
          is the primary panel — QR, amount, Share — and fits the
          viewport; Manage holds everything else (Download, Copy
          link, Customise, the share link, address rotation, the
          payment-page link, the tagline and the network warnings)
          one deliberate tap away. The inactive panel stays mounted
          behind `hidden`, so its controls keep working exactly as
          before — only its height leaves the page. */}
      <div
        role="tablist"
        aria-label="Receive details"
        className="flex gap-1 rounded-flat-sm border border-ink bg-paper p-0.5"
      >
        {(['share', 'manage'] as const).map((tab) => (
          <button
            key={tab}
            type="button"
            role="tab"
            id={`receive-tab-${tab}`}
            aria-selected={detailsTab === tab}
            aria-controls={`receive-panel-${tab}`}
            onClick={() => setDetailsTab(tab)}
            onKeyDown={(event) => {
              if (event.key !== 'ArrowLeft' && event.key !== 'ArrowRight') return;
              event.preventDefault();
              const next = tab === 'share' ? 'manage' : 'share';
              setDetailsTab(next);
              document.getElementById(`receive-tab-${next}`)?.focus();
            }}
            className={`flex min-h-11 flex-1 cursor-pointer items-center justify-center rounded-flat-sm px-3 text-sm font-semibold text-ink ${detailsTab === tab ? 'bg-sun' : 'hover:bg-sun'}`}
          >
            {tab === 'share' ? 'QR code' : 'Manage'}
          </button>
        ))}
      </div>
      <div
        role="tabpanel"
        id="receive-panel-share"
        aria-labelledby="receive-tab-share"
        hidden={detailsTab !== 'share'}
      >
      <Card tone="card" borderTone="border">
        {address ? (
          <div className="flex flex-col items-center gap-1.5 lg:grid lg:grid-cols-2 lg:items-start lg:gap-6">
            {/* Deep Audit 2 (B-F16): desktop gets two columns — the
                QR card left, amount + actions right — so
                Share/Download are visible without scrolling. Mobile
                stays one column. */}
            <div className="flex w-full flex-col items-center gap-1.5">
            {/* The QR card (UI/UX Round 2, item 1): QR, amount,
                address, token + chain with both logos — the same
                card the Share and Download buttons send out. */}
            {/* QR-colour deep re-fix, Lane B (2026-11-29): Dark Teal
                is the only template whose header, title, subtitle
                and footer live on the page instead of inside
                the card (the PNG export's composition) — the header
                sits here, above the card, and the footer below it,
                so the card itself fits on one phone screen. Every
                other template keeps its header and footer in-card. */}
            {cardTemplate === 'a' && (
              <QrCardPageHeader
                token={effectiveToken}
                chain={chain}
                networkDisplayName={
                  devnetEnabled
                    ? (devnetChainConfigOrUndefined(chain)?.devnetName ??
                      config.displayName)
                    : undefined
                }
              />
            )}
            <div id="receive-qr" ref={qrRef} className="w-full max-w-md">
              <QrCard
                qrValue={mainQr}
                amountText={amountText}
                address={address}
                token={effectiveToken}
                chain={chain}
                onCopyAddress={() => void copyAddress()}
                networkDisplayName={
                  devnetEnabled
                    ? (devnetChainConfigOrUndefined(chain)?.devnetName ??
                      config.displayName)
                    : undefined
                }
                template={cardTemplate}
                compact
              />
            </div>
            {/* Receive-fit (Lane F): the details step renders its
                cards compact, so template A's page footer takes the
                compact treatment too — screen-reader-only here, while
                the visible tagline lives in the Manage panel. */}
            {cardTemplate === 'a' && <QrCardPageFooter compact />}
            </div>
            <div className="flex w-full flex-col items-center gap-1.5">
            {/* Lane 4 (redesign): the amount sits directly under the card —
                it is displayed on the card and encoded in its QR, so its
                control belongs beside the card, not a screen below the
                actions. The full address stays on the card above. */}
            <div className="w-full space-y-1">
              <Label htmlFor="receive-amount" className="text-base font-medium">
                Amount (optional) — {assetSymbol}
              </Label>
              <Input
                id="receive-amount"
                type="text"
                inputMode="decimal"
                value={amount}
                onChange={(event) => setAmount(event.target.value)}
                placeholder={`0.0 ${assetSymbol}`}
               
              />
              {amountError ? (
                <p role="alert" className="text-base text-error">{amountError}</p>
              ) : null}
            </div>
{/* Deep Audit 4 (F2, §5.1 rebuild): Share is the one action in
                this panel — the coral primary, full-width at thumb
                height. Download card, Copy link and the payment-page
                link live in the Manage panel, one tap away. The
                status line moved below the panels, so it reports for
                both tabs. The old row's "Copy address" is gone (the
                card's own Copy button does that job, in context
                beside the address). */}
            <div className="flex w-full flex-col gap-2">
              <Button type="button" size="md" onClick={() => void sharePayment()}>
                Share
              </Button>
            </div>
            {paymentUriUnavailable && (
              <p className="text-base text-ink">
                Requested amount: {amount.trim()} {assetSymbol} (shown as text — this chain has no
                standard payment-request link, so the QR encodes the address only. The share
                link in Manage still carries the amount.)
              </p>
            )}
            </div>
          </div>
        ) : vaultState === 'locked' ? (
          <div className="space-y-2">
            {/* QR-colour deep re-fix (D6, Lane E diagnosis, 2026-11-29):
                a locked vault HAS an address — it is hidden by design
                (a locked boot never rehydrates persisted addresses,
                and the lock screen says so) — so the locked empty
                state must offer Unlock, not Import. Mirrors the Buy
                panel's locked variant (buyUnavailableState) and the
                dashboard. This branch only runs when address is
                undefined, so watch-only Receive while locked (address
                from the watched entry) still shows its card. Do NOT
                rehydrate addresses here; that would reverse the
                locked posture. */}
            <p className="text-foreground">Unlock your wallet to see your receiving address.</p>
            <Button asChild variant="primary" size="md">
              <Link to="/lock">Unlock</Link>
            </Button>
          </div>
        ) : (
          <div className="space-y-2">
            <p className="text-foreground">No address for this chain.</p>
            <Button asChild variant="secondary" size="md">
              <Link to="/import-wallet">Import a wallet</Link>
            </Button>
          </div>
        )}
      </Card>
      </div>
      <div
        role="tabpanel"
        id="receive-panel-manage"
        aria-labelledby="receive-tab-manage"
        hidden={detailsTab !== 'manage'}
      >
      <Card tone="card" borderTone="border">
        <div className="flex flex-col items-center gap-2">
          {/* Deep Audit 4 (F2, §5.1 rebuild): the secondary share
              actions — Download card and Copy link share one row,
              as they did beside Share. They live here, one tap
              away in Manage, so the Share panel fits. */}
          <div className="flex w-full gap-2">
            <Button
              type="button"
              variant="secondary"
              size="md"
              className="flex-1"
              onClick={() => void downloadQr()}
            >
              Download card
            </Button>
            <Button
              type="button"
              variant="secondary"
              size="md"
              className="flex-1"
              onClick={() => void copyLink()}
            >
              Copy link
            </Button>
          </div>
          {/* S6 (UI/UX next-phase): the payment-page entry point —
              same asset, prefilled on the create form, with a fresh
              address per payment instead of this screen's address. */}
          <p className="w-full text-center">
            <Link
              to={`/pay/create?chain=${chain}${effectiveToken === null ? '' : `&token=${effectiveToken.contract}`}`}
              className="inline-flex min-h-11 items-center text-base font-semibold text-link underline"
            >
              Create a payment page
            </Link>
          </p>
          {/* P1 (Lane S4, item 11): the template picker lives behind
              Share now — the 7 card styles and the 3 QR types sit in
              one "Customise card" disclosure, so the QR + Copy sit
              above the fold and customisation costs one tap. The
              templates themselves are untouched (QR-cards
              programme). */}
          <details className="w-full">
            <summary className="min-h-11 cursor-pointer py-2.5 text-center text-base font-semibold text-ink">
              Customise card
            </summary>
                      {/* Lane 4 (redesign): the card-style picker is a 2-row grid
              of label-only buttons — seven templates cannot fit the old
              4-segment row with a hint each (hints wrapped to 3 lines).
              All seven are visible at once, no scrolling; the active
              template's hint shows as one line under the grid. Same
              contract: role group, aria-pressed, active = sun,
              accessible names "Show {label} card style". */}
          <p className="mt-2 w-full text-center text-base font-semibold text-ink">
            Card style
          </p>
          <div
            role="group"
            aria-label="Card style"
            className="grid w-full grid-cols-4 gap-1 rounded-flat-sm border border-ink bg-paper p-1"
          >
            {QR_CARD_TEMPLATES.map((candidate) => {
              const active = candidate.id === cardTemplate;
              return (
                <button
                  key={candidate.id}
                  type="button"
                  aria-pressed={active}
                  aria-label={`Show ${candidate.label} card style`}
                  title={candidate.hint}
                  onClick={() => setCardTemplate(candidate.id)}
                  className={`flex min-h-11 cursor-pointer flex-col items-center justify-center rounded-flat-sm p-1.5 text-xs text-ink ${active ? 'bg-sun' : 'hover:bg-sun'}`}
                >
                  <span className="font-semibold">{candidate.label}</span>
                </button>
              );
            })}
          </div>
          <p className="w-full text-center text-xs text-ink">
            {QR_CARD_TEMPLATES.find((candidate) => candidate.id === cardTemplate)?.hint}
          </p>
                      {/* Lane 4 (redesign): the three QR templates stay one control
              with three segments (Lane H's idiom) — but the 64 px mini
              QR thumbnails are gone: all three looked identical at that
              size and no 64 px code is scannable, so they cost ~70 px of
              height for zero information. Compact labelled segments
              (12 px, 44 px hit area); the unavailable segment still
              stays disabled with its reason, never a dead box. */}
          <p className="w-full text-center text-base font-semibold text-ink">
            QR type
          </p>
          <div
            role="group"
            aria-label="QR type"
            className="flex w-full gap-1 rounded-flat-sm border border-ink bg-paper p-1"
          >
            {qrTemplates.map((candidate) => {
              const active = candidate.id === effectiveTemplate;
              const reason =
                candidate.value === null
                  ? candidate.id === 'payment' && paymentNeedsAmount
                    ? 'Needs amount'
                    : 'Not available'
                  : null;
              return (
                <button
                  key={candidate.id}
                  type="button"
                  disabled={candidate.value === null}
                  aria-pressed={active}
                  aria-label={`Show ${candidate.label.toLowerCase()} QR`}
                  onClick={() => setTemplate(candidate.id)}
                  className={`flex min-h-11 flex-1 cursor-pointer flex-col items-center justify-center gap-0.5 rounded-flat-sm p-1.5 text-xs text-ink disabled:cursor-not-allowed disabled:opacity-50 ${active ? 'bg-sun' : 'hover:bg-sun'}`}
                >
                  {/* Q1 (S2-16, 2026-11-29): the label must not wrap
                      to two lines at 390/412 — the segment is only
                      ~102 px wide there, and "Payment request"
                      wrapped at 13 px (32 px tall). 1B-F32: the
                      12 px floor, so the label is shortened to
                      "Payment" to fit one line at 12 px, never
                      wrapped. */}
                  <span className="whitespace-nowrap text-xs font-semibold">{candidate.label}</span>
                  {reason !== null && (
                    <span className="text-xs leading-tight">{reason}</span>
                  )}
                </button>
              );
            })}
          </div>
          {paymentHint !== null && (
            <p className="w-full text-center text-xs text-ink">{paymentHint}</p>
          )}
          </details>
                      
          {/* Deep Audit 2 (B-F12): the share link used to render as
              one truncated, unselectable line — the full URL was
              only reachable through the Copy button. It now wraps
              in full and stays selectable. */}
          <p data-testid="receive-share-link" title={shareLink} className="w-full break-all text-center font-mono text-xs text-ink select-text">
            {shareLink}
          </p>
          {/* Lane 4 (redesign): address rotation lives here, with the
              line it explains — not in the share row. "New address" is
              address management, not sharing. */}
          {vaultAddress !== undefined && !isWatchOnly && (
            <p className="w-full text-center text-xs text-ink">
              {/* Q1 (S2-17, 2026-11-29): "Address 1." said nothing
                  about whose address or why there are several —
                  "Receiving address 1." names it, and the line
                  below already explains old addresses still work. */}
              {`Receiving address ${receiveIndex + 1}.`}
            </p>
          )}
          {canRotate && (
            <div className="flex w-full flex-col items-center gap-2">
              <Button
                type="button"
                variant="secondary"
                onClick={() => void newReceiveAddress()}
                disabled={isRotating || !nextReceiveAddress}
              >
                {isRotating ? 'Making address…' : 'New address'}
              </Button>
              <p className="w-full text-center text-xs leading-4 text-muted-foreground">
                {/* W-03: the old line ("The dashboard shows your main
                    one") was wrong — rotated addresses were invisible.
                    The dashboard total and history now include every
                    receiving address found here. */}
                Old addresses still work. The dashboard total and history include every address found here.
              </p>
              {/* W-03 (receive discovery): the on-demand gap-limit
                  scan — payments sent to an address this wallet never
                  showed (used by other tooling from the same phrase)
                  are found here, up to 20 unused addresses past the
                  highest known one. Addresses already found are
                  listed, so the user can see what the total covers. */}
              <Button
                type="button"
                variant="secondary"
                onClick={() => void scanForOlderPayments()}
                disabled={isScanning || !discoverReceiveAddresses}
              >
                {isScanning ? 'Checking…' : 'Check for payments to older addresses'}
              </Button>
              {scanMessage !== null && (
                <p data-testid="receive-scan-message" role="status" className="w-full text-center text-xs leading-4 text-muted-foreground">
                  {scanMessage}
                </p>
              )}
              {(discoveredReceiveAddresses[chain] ?? []).length > 0 && (
                <ul className="w-full space-y-1 text-left">
                  {(discoveredReceiveAddresses[chain] ?? []).map((entry) => (
                    <li key={entry.index} className="w-full truncate text-center font-mono text-xs text-ink" title={entry.address}>
                      {`Receiving address ${entry.index + 1} — ${entry.address}`}
                    </li>
                  ))}
                </ul>
              )}
            </div>
          )}
        </div>
      </Card>

      {/* Fix-all Lane H, item 5: the Receive tagline, restored on the
          details step, where the address it names is shown. P1 (Lane
          S4, item 11): it sits below the card now, so the QR is first
          and its Copy sits above the fold. */}
      <p className="font-display text-xl text-ink">This is your address — share the card, keep the keys.</p>
      {isWatchOnly && (
        <Alert>
          <AlertDescription>
            Watch-only: can receive, can&apos;t send.
          </AlertDescription>
        </Alert>
      )}

      {/* P1 (Lane S4, item 11): the network warning is said once —
          this paragraph, below the card. The alert that said it above
          the card is gone (it pushed the QR down); the card subtitle
          still names the network on the card itself. */}
      <p className="text-base text-ink">
        {(() => {
          const devnetConfig = devnetEnabled
            ? devnetChainConfigOrUndefined(chain)
            : undefined;
          return devnetConfig
            ? `Devnet — ${devnetConfig.devnetName} test network only. Funds on another network can't be recovered.`
            : `Mainnet only. Funds on another network can't be recovered.`;
        })()}
      </p>

      {chain === 'ton' && (
        <p className="text-base text-ink">
          Receives TON only. Send from another wallet.
        </p>
      )}
      {chain === 'starknet' && (
        <p className="text-base text-ink">
          {STARKNET_RECEIVE_ONLY_WARNING}
        </p>
      )}
      </div>
      {/* P8 (desktop-layout-v2 follow-up, kept per owner decision
          2026-11-23): the status line renders only when a copy/share
          action has something to report — an always-rendered empty
          <p> leaves ~40 px of dead space under the buttons. Deep
          Audit 4 (F2): it sits below the panels now, so it reports
          for both tabs. */}
      {copyStatus !== '' && (
        <p role="status" className="w-full text-center text-base text-ink">
          {copyStatus}
        </p>
      )}
      </div>
      </>
      )}
    </div>
  );
}

// buy.tsx — BuyScreen: buy crypto through a configured provider.
//
// Buy is its own route (/buy), separated from Receive in the UI
// upgrade (Batch 3). The provider shell logic is unchanged from the
// old Receive panel: a provider row has a button only when it is
// configured (and, where it pre-fills, when this wallet has an
// address on a network it delivers to); the destination prefers the
// selected chain; pop-ups open blank synchronously and are then
// navigated, so a blocked pop-up is reported blocked. With no
// provider configured the screen is one honest panel — the tile and
// nav entry stay hidden (anyBuyProviderUsable), this route stays
// for deep links. Amount and currency are chosen inside each
// provider's widget; Bawa never quotes or holds the purchase.

import { useState } from 'react';
import { Link } from 'react-router';
import { useWallet } from '../state/wallet-context';
import { chainConfig } from '../wallet/chains';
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
  anyBuyProviderUsable,
  banxaDestinations,
  banxaPartnerRef,
  buildBanxaUrl,
  buildMercuryoUrl,
  buildMoonpayUrl,
  buildOnramperUrl,
  buildRampUrl,
  buyDestinationsFor,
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
import { Button } from '../ui/components/button';
import { Card } from '../ui/components/card';
import { EmptyState, PageHeader, StatusChip } from '../ui/components/patterns';

type BuyStatus = 'idle' | 'opening' | 'opened' | 'load-failed' | 'blocked';

const RAMP_RESTRICTIONS =
  'Not available in Louisiana, Minnesota, Nevada, New Jersey, New York, Pennsylvania, Vermont, Washington or Puerto Rico. No USDT, USDT0, DAI or AUSD in the EU/EEA. No stablecoins in Texas.';

const BANXA_LIMITS =
  'A plain redirect — no quote in Bawa, no webhooks and no order lookup.';

function readinessChip(provider: BuyProviderInfo): {
  label: string;
  tone: 'neutral' | 'success' | 'warning';
} {
  switch (provider.readiness) {
    case 'ready':
      return { label: 'Ready', tone: 'success' };
    case 'ready-no-prefill':
      return { label: 'Paste address', tone: 'warning' };
    case 'needs-backend':
      return { label: 'Needs a backend', tone: 'neutral' };
    case 'not-configured':
      return { label: 'Not set up', tone: 'neutral' };
  }
}

function BuyProviderDetail({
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
  destinations?: Array<{ address: string; networks: string }> | null;
  buttonLabel: string | null;
  note: string | null;
  onBuy: () => void;
  buyDisabled: boolean;
  isActive: boolean;
  buyStatus: BuyStatus;
}) {
  const tag =
    buttonLabel === null
      ? null
      : provider.id === 'ramp'
        ? 'Recommended'
        : provider.id === 'banxa'
          ? 'Link only'
          : null;
  return (
    <Card>
      <div className="flex flex-col items-start gap-2 p-4">
        <p className="text-base font-semibold text-ink">
          {provider.rank}. {provider.name}
          {tag !== null ? ` — ${tag}` : ''}
        </p>
        <p className="text-sm text-muted-foreground">{provider.keyCopy}</p>
        <p className="text-sm text-muted-foreground">{provider.feeCopy}</p>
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
            {note !== null && <p className="text-sm text-muted-foreground">{note}</p>}
          </>
        ) : (
          <>
            {destinations !== null && destinations !== undefined ? (
              <>
                <p className="text-base font-semibold text-ink">Deliver to</p>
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
                <p className="text-base font-semibold text-ink">Deliver to</p>
                <p className="w-full break-all font-mono text-xs text-ink">
                  {destination}
                </p>
              </>
            ) : null}
            {note !== null && <p className="text-sm text-muted-foreground">{note}</p>}
            <Button type="button" size="sm" disabled={buyDisabled} onClick={onBuy}>
              {buttonLabel}
            </Button>
          </>
        )}
        {isActive && buyStatus === 'opened' && (
          <p role="status" className="text-base text-ink">
            Pop-up opened — complete your purchase in the {provider.name} window.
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

export function BuyScreen() {
  const {
    addresses,
    vaultAddresses,
    vaultState,
    selectedChain,
    devnetEnabled,
    receiveAddresses: receiveAddressesRaw,
  } = useWallet();
  const receiveAddresses = receiveAddressesRaw ?? {};
  const [buyStatus, setBuyStatus] = useState<BuyStatus>('idle');
  const [buyProvider, setBuyProvider] = useState<BuyProviderId | null>(null);
  const [selectedBuyProvider, setSelectedBuyProvider] =
    useState<BuyProviderId>('ramp');
  const buyAppId = coinbaseOnrampAppId();

  const buyDestinations = onrampDestinations({
    receiveAddresses,
    vaultAddresses,
    watchAddresses: addresses,
  });
  const buyDestination: OnrampDestination | null =
    preferredBuyDestination(buyDestinations, selectedChain) ?? null;
  const rampDestinations = buyDestinationsFor(RAMP_ASSET_BY_CHAIN, {
    receiveAddresses,
    vaultAddresses,
    watchAddresses: addresses,
  });
  const moonpayDestinations = buyDestinationsFor(MOONPAY_CURRENCY_BY_CHAIN, {
    receiveAddresses,
    vaultAddresses,
    watchAddresses: addresses,
  });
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

  function handleBuy(): void {
    const onrampAddresses =
      buyDestination === null ? null : buildOnrampAddresses(buyDestinations);
    if (buyAppId === null || buyDestination === null || onrampAddresses === null) {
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
          const dest = preferredBuyDestination(banxaDestinationList, selectedChain);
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

  function buyRowFor(provider: BuyProviderInfo): {
    destination: string | null;
    destinations: Array<{ address: string; networks: string }> | null;
    buttonLabel: string | null;
    note: string | null;
  } {
    switch (provider.id) {
      case 'ramp': {
        if (provider.readiness !== 'ready') {
          return { destination: null, destinations: null, buttonLabel: null, note: RAMP_RESTRICTIONS };
        }
        const dest = preferredBuyDestination(rampDestinations, selectedChain);
        if (dest === undefined) {
          return { destination: null, destinations: null, buttonLabel: null, note: RAMP_RESTRICTIONS };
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
          return { destination: null, destinations: null, buttonLabel: null, note: null };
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
          return { destination: null, destinations: null, buttonLabel: null, note: null };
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
          return { destination: null, destinations: null, buttonLabel: null, note: BANXA_LIMITS };
        }
        const dest = preferredBuyDestination(banxaDestinationList, selectedChain);
        return {
          destination: dest?.address ?? null,
          destinations: null,
          buttonLabel: 'Buy with Banxa',
          note: BANXA_LIMITS,
        };
      }
      case 'transak':
        return { destination: null, destinations: null, buttonLabel: null, note: null };
      case 'mercuryo': {
        if (provider.readiness !== 'ready-no-prefill') {
          return { destination: null, destinations: null, buttonLabel: null, note: null };
        }
        return {
          destination: null,
          destinations: null,
          buttonLabel: 'Buy with Mercuryo',
          note: 'Your address can’t be pre-filled yet — you’ll paste your own address inside Mercuryo.',
        };
      }
      case 'coinbase': {
        if (provider.readiness !== 'ready' || buyDestination === null) {
          return { destination: null, destinations: null, buttonLabel: null, note: null };
        }
        const grouped = new Map<string, string[]>();
        for (const dest of buyDestinations) {
          const names = grouped.get(dest.address) ?? [];
          names.push(chainConfig(dest.chain).displayName);
          grouped.set(dest.address, names);
        }
        return {
          destination: buyDestination.address,
          destinations: [...grouped.entries()].map(([address, names]) => ({
            address,
            networks: names.join(', '),
          })),
          buttonLabel: 'Buy with Coinbase',
          note: 'Change the network and asset in Coinbase — the purchase lands on the address for the network you pick.',
        };
      }
    }
  }

  const header = (
    <PageHeader
      title="Buy crypto"
      action={
        <Link
          to="/receive"
          className="inline-flex min-h-11 items-center font-medium text-link underline underline-offset-4"
        >
          Back to Receive
        </Link>
      }
    />
  );

  if (vaultState === 'no-vault') {
    return (
      <div className="space-y-3">
        {header}
        <EmptyState
          title="Create a wallet first"
          description="You need a wallet first."
          action={
            <Button asChild size="lg">
              <Link to="/create-wallet">Create a wallet</Link>
            </Button>
          }
        />
      </div>
    );
  }
  if (vaultState === 'locked') {
    return (
      <div className="space-y-3">
        {header}
        <EmptyState
          title="Unlock your wallet to buy"
          description="Unlock to see where a purchase would be delivered."
          action={
            <Button asChild size="md">
              <Link to="/lock">Unlock</Link>
            </Button>
          }
        />
      </div>
    );
  }
  if (!hasAnyBuyDestination) {
    return (
      <div className="space-y-3">
        {header}
        <EmptyState
          title="No address to deliver to"
          description="This wallet has no address on a network any Buy provider delivers to."
          action={
            <Button asChild variant="secondary" size="md">
              <Link to="/import-wallet">Import a wallet</Link>
            </Button>
          }
        />
      </div>
    );
  }

  const providers = buyProviders();
  const anyUsable = anyBuyProviderUsable();
  const selected =
    providers.find((provider) => provider.id === selectedBuyProvider) ??
    providers[0];

  return (
    <div className="space-y-3">
      {header}
      {devnetEnabled === true && (
        <p className="text-base text-ink">Buying is off in devnet.</p>
      )}
      {!anyUsable || selected === undefined ? (
        <EmptyState
          title="Buy isn't set up yet"
          description="No buy provider is configured in this wallet yet, so there is nothing to buy with here. You can still receive crypto to your address."
          action={
            <Button asChild variant="secondary" size="md">
              <Link to="/receive">Receive instead</Link>
            </Button>
          }
        />
      ) : (
        <>
          <ul aria-label="Buy providers" className="space-y-2">
            {providers.map((provider) => {
              const chip = readinessChip(provider);
              const isSelected = provider.id === selected.id;
              return (
                <li key={provider.id}>
                  <button
                    type="button"
                    data-provider={provider.id}
                    aria-pressed={isSelected}
                    onClick={() => setSelectedBuyProvider(provider.id)}
                    className={`flex min-h-11 w-full items-center justify-between gap-3 rounded-flat-sm border border-ink px-4 py-2 text-left text-base font-semibold text-ink ${isSelected ? 'bg-sun' : 'bg-paper'}`}
                  >
                    <span>
                      {provider.rank}. {provider.name}
                    </span>
                    <StatusChip tone={chip.tone}>{chip.label}</StatusChip>
                  </button>
                </li>
              );
            })}
          </ul>
          {(() => {
            const row = buyRowFor(selected);
            return (
              <BuyProviderDetail
                provider={selected}
                destination={row.destination}
                destinations={row.destinations}
                buttonLabel={row.buttonLabel}
                note={row.note}
                onBuy={() => handleBuyProvider(selected.id)}
                buyDisabled={
                  devnetEnabled === true ||
                  buyStatus === 'opening' ||
                  buyStatus === 'opened'
                }
                isActive={buyProvider === selected.id}
                buyStatus={buyStatus}
              />
            );
          })()}
        </>
      )}
    </div>
  );
}

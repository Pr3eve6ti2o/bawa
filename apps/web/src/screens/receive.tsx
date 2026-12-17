// receive.tsx — ReceiveScreen: network first, one plain QR card.
//
// UI upgrade Batch 3 remake: the old three-step wizard (Network ->
// Token -> Share), QR code/Manage tabs, seven card styles and
// tagline stack are gone. The screen opens on the last-used (or
// asset-shortcut, or Ethereum) network's QR with the searchable
// network picker at the top; the token list and the payment
// request (amount, QR type, share link, rotation, scan) sit behind
// two disclosures. Buy is its own route now (/buy); the old
// ?buy=1 link redirects there. Address derivation, watch-only and
// devnet rules, QR payloads and copy/share fallbacks are unchanged.

import { useLayoutEffect, useRef, useState } from 'react';
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router';
import { QRCodeSVG } from 'qrcode.react';
import { amountPasteHandler } from './amount-paste';
import { copyTextToClipboard } from '../ui/components/copy-text';
import { humanReasonMessage, useWallet } from '../state/wallet-context';
import {
  availableFor,
  canRotateReceiveAddress,
  chainConfig,
  type ChainId,
} from '../wallet/chains';
import { filterAllowedChains } from '../wallet/template';
import { devnetChainConfigOrUndefined } from '../wallet/devnet-endpoints';
import { anyBuyProviderUsable } from '../wallet/buy-providers';
import {
  CHAIN_DECIMALS,
  decimalToBaseUnits,
  normaliseDecimalAmountText,
} from '../wallet/chain-amount-format';
import {
  buildBawaSendLink,
  buildPaymentUri,
  DEFAULT_QR_CARD_TEMPLATE,
  QR_CARD_TEMPLATE_QR,
  STARKNET_RECEIVE_ONLY_WARNING,
  qrCardToPngFile,
} from '../wallet/payment-links';
import {
  DEFAULT_TOKENS,
  isVerifiedToken,
  orderAssetsByBalance,
  resolveTokenByTickerOrName,
  shortContract,
  tokenKeyOf,
  tokenSlug,
  type TokenRecord,
} from '../wallet/tokens';
import { sameContract } from '../wallet/identity';
import { searchTextMatches } from '../wallet/search';
import { AddTokenDialog } from './add-token';
import {
  ChainSearchSelect,
  readLastUsedChain,
  RECEIVE_RECENT_CHAINS_KEY,
} from './chain-search-select';
import {
  qrCardSubtitle,
  qrCardTitle,
  qrCardTokenLabel,
  qrCardTokenSubline,
} from './qr-card';
import { ChainLogo, TokenLogo, chainLogoFor, qrCardHeaderLogoFor, tokenLogoFor } from './token-logo';
import { QrFrame } from './qr-frame';
import { TokenPickerRow } from './token-picker-row';
import { AddressIdenticon } from '../ui/components/address-identicon';
import { Alert, AlertDescription } from '../ui/components/alert';
import { Button } from '../ui/components/button';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';
import {
  EmptyState,
  PageHeader,
  SegmentedControl,
  copyFullValue,
  middleTruncate,
} from '../ui/components/patterns';

type QrTemplate = 'address' | 'payment';

export function ReceiveScreen() {
  const {
    addresses,
    balances,
    tokenBalances,
    vaultAddresses,
    vaultState,
    selectedChain,
    setSelectedChain,
    setChainEnabled,
    enabledChains,
    customTokens,
    devnetEnabled,
    receiveAddresses: receiveAddressesRaw,
    nextReceiveAddress,
    discoveredReceiveAddresses: discoveredReceiveAddressesRaw,
    discoverReceiveAddresses,
  } = useWallet();
  const receiveAddresses = receiveAddressesRaw ?? {};
  const discoveredReceiveAddresses = discoveredReceiveAddressesRaw ?? {};
  const [copyStatus, setCopyStatus] = useState('');
  const [amount, setAmount] = useState('');
  const allTokens = [...DEFAULT_TOKENS, ...(customTokens ?? [])];
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const entryReceiveChains = availableFor('receive');
  const assetChainParam = searchParams.get('chain');
  const assetChain: ChainId | null =
    assetChainParam !== null &&
    assetChainParam.length <= 32 &&
    (entryReceiveChains as readonly string[]).includes(assetChainParam)
      ? (assetChainParam as ChainId)
      : null;
  const assetTokenParam = searchParams.get('token');
  // Iter48: bound URL parameters before scans/case folds.
  const assetTokenNeedle =
    assetTokenParam !== null && assetTokenParam.length <= 256
      ? assetTokenParam
      : null;
  const assetToken: TokenRecord | null =
    assetChain === null || assetTokenNeedle === null
      ? null
      : (allTokens.find(
          (token) =>
            token.chain === assetChain &&
            (tokenSlug(token) === assetTokenNeedle.toLowerCase() ||
              sameContract(token.chain, token.contract, assetTokenNeedle)),
        ) ?? null);
  const assetPrefillRef = useRef(assetChain !== null);
  const [selectedToken, setSelectedToken] = useState<TokenRecord | null>(assetToken);
  const [tokenFilter, setTokenFilter] = useState('');
  const [addTokenOpen, setAddTokenOpen] = useState(false);
  const [tokenPickerOpen, setTokenPickerOpen] = useState(false);
  const [template, setTemplate] = useState<QrTemplate | null>(null);
  const [isRotating, setIsRotating] = useState(false);
  const [isScanning, setIsScanning] = useState(false);
  const [scanMessage, setScanMessage] = useState<string | null>(null);
  const qrRef = useRef<HTMLDivElement | null>(null);

  const chains = filterAllowedChains(availableFor('receive'));
  const lastUsedReceiveChain = readLastUsedChain(entryReceiveChains);
  const hasAddressOn = (chain: ChainId): boolean =>
    (vaultAddresses[chain] ?? []).length > 0 ||
    (addresses[chain] ?? []).length > 0;
  const chainsWithAddress = entryReceiveChains.filter(hasAddressOn);
  const entryChain: ChainId | undefined = (() => {
    if (assetChain !== null) return assetChain;
    if (lastUsedReceiveChain !== null && hasAddressOn(lastUsedReceiveChain)) {
      return lastUsedReceiveChain;
    }
    if (!devnetEnabled && chainsWithAddress.includes('eth')) return 'eth';
    if (chainsWithAddress.length > 0) return chainsWithAddress[0];
    if (entryReceiveChains.includes(selectedChain)) return selectedChain;
    return entryReceiveChains[0];
  })();
  const initialChain: ChainId | undefined =
    entryChain !== undefined && chains.includes(entryChain)
      ? entryChain
      : chains[0];
  const [pickedChain, setPickedChain] = useState<ChainId | null>(null);
  const chain: ChainId | undefined =
    pickedChain !== null && chains.includes(pickedChain)
      ? pickedChain
      : initialChain;

  // Sync the shared selection to the entry chain once, before paint,
  // so other screens (Buy's destination, Send) agree with the QR
  // shown here. Once-only: a manual pick is never yanked back.
  const entrySyncedRef = useRef(false);
  useLayoutEffect(() => {
    if (
      !entrySyncedRef.current &&
      chain !== undefined &&
      hasAddressOn(chain) &&
      chain !== selectedChain &&
      typeof setSelectedChain === 'function'
    ) {
      entrySyncedRef.current = true;
      setSelectedChain(chain);
    }
  }, [chain, selectedChain, setSelectedChain]);

  const visibleTokens = allTokens.filter((token) => chains.includes(token.chain));
  const chainTokens = visibleTokens.filter((token) => token.chain === chain);
  const filter = tokenFilter.trim();
  const matchedKeys = new Set(
    filter === ''
      ? []
        : resolveTokenByTickerOrName(filter, chainTokens).map((token) =>
            tokenKeyOf(token),
          ),
  );
  const filteredTokens =
    filter === ''
      ? chainTokens
      : chainTokens.filter((token) =>
          matchedKeys.has(tokenKeyOf(token)),
        );

  const effectiveToken =
    selectedToken !== null &&
    chains.includes(selectedToken.chain) &&
    selectedToken.chain === chain
      ? selectedToken
      : null;
  const assetSymbol = effectiveToken?.symbol ?? (chain ? chainConfig(chain).symbol : '');
  const assetDecimals = effectiveToken?.decimals ?? (chain ? CHAIN_DECIMALS[chain] : 18);

  function abandonAssetPrefill(): void {
    if (assetPrefillRef.current) {
      assetPrefillRef.current = false;
      navigate('/receive', { replace: true });
    }
  }

  function selectChain(next: ChainId): void {
    // A receive address must never hide its own funds: picking a
    // chain turns it on, so the balance shows on Home and Assets.
    setChainEnabled?.(next, true);
    setCopyStatus('');
    setAmount('');
    setSelectedToken(null);
    setPickedChain(next);
    setSelectedChain(next);
    setTemplate(null);
    abandonAssetPrefill();
  }

  function selectToken(token: TokenRecord | null): void {
    setTokenPickerOpen(false);
    setCopyStatus('');
    setAmount('');
    setSelectedToken(token);
    if (token !== null) {
      setChainEnabled?.(token.chain, true);
      setPickedChain(token.chain);
      setSelectedChain(token.chain);
    }
    setTemplate(null);
    abandonAssetPrefill();
  }

  const vaultAddress = chain ? vaultAddresses[chain]?.[0] : undefined;
  const watchAddress = chain
    ? addresses[chain]?.find((entry) => entry.index === 0)?.address
    : undefined;
  const hdAddress = chain ? receiveAddresses[chain] ?? null : null;
  const address = hdAddress ?? vaultAddress ?? watchAddress;
  const isWatchOnly = address !== undefined && vaultAddress === undefined;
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

  // Iter37: zero is not a request — payment-create, Send, Swap and
  // alerts all reject it, and a share link carrying amount=0 is
  // refused whole by parseBawaSendLink, losing the recipient.
  const receiveBaseUnits =
    amount.trim() === '' ? null : decimalToBaseUnits(amount, assetDecimals);
  const amountError =
    amount.trim() === ''
      ? null
      : receiveBaseUnits === null
        ? 'Enter a valid amount.'
        : receiveBaseUnits === '0'
          ? 'The amount must be more than zero.'
          : null;

  const paymentUri = (() => {
    if (!address || !chain || amountError) return null;
    const trimmed = amount.trim();
    const result = buildPaymentUri({
      chain,
      address,
      amount:
        trimmed === '' ? undefined : normaliseDecimalAmountText(trimmed),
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

  const shareLink =
    address && chain
      ? buildBawaSendLink(window.location.origin, {
          chain,
          to: address,
          amount:
            amount.trim() === '' || amountError
              ? undefined
              : normaliseDecimalAmountText(amount),
          token: effectiveToken?.contract,
        })
      : '';

  // The QR encodes the payment request when one exists (amount set,
  // or a native coin on a chain with a payment-URI standard), else
  // the plain address. The segmented control in Advanced only
  // appears when both payloads exist and differ.
  const effectiveTemplate: QrTemplate =
    template === 'address'
      ? 'address'
      : paymentUri !== null
        ? 'payment'
        : 'address';
  const mainQr =
    effectiveTemplate === 'payment' && paymentUri !== null
      ? paymentUri
      : (address ?? '');

  async function copyText(value: string, okMessage: string): Promise<void> {
    setCopyStatus('');
    // Iter70: shared helper with an execCommand fallback.
    if (await copyTextToClipboard(value)) {
      setCopyStatus(okMessage);
    } else {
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
          text: mainQr,
          url: shareLink,
        });
        setCopyStatus('Card shared.');
        return;
      } catch (error: unknown) {
        if ((error as Error | undefined)?.name === 'AbortError') return;
      }
    }
    // Iter77: file sharing is unsupported in some browsers
    // that still offer a share sheet for a link - tapping
    // Share there used to download a PNG instead of opening
    // the sheet. Try the link before the download.
    if (typeof navigator.share === 'function') {
      try {
        await navigator.share({
          title: `Receive ${assetSymbol}`,
          text: mainQr,
          url: shareLink,
        });
        setCopyStatus('Link shared.');
        return;
      } catch (error: unknown) {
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
    // Iter24: a devnet card must not share the mainnet filename —
    // saved files would be indistinguishable.
    // Iter57: a custom symbol may carry slashes or colons
    // (printable, no whitespace) — the filename segment is
    // reduced to a safe charset, or dropped when nothing safe
    // remains, so a download/share name never carries separators.
    const symbolSegment = effectiveToken
      ? effectiveToken.symbol
          .toLowerCase()
          .replace(/[^a-z0-9]+/g, '-')
          .replace(/^-+|-+$/g, '')
      : '';
    return `bawa-receive-${chain}${devnetEnabled ? '-testnet' : ''}${symbolSegment ? `-${symbolSegment}` : ''}.png`;
  }

  const amountText =
    amount.trim() === '' || amountError
      ? null
      : `${normaliseDecimalAmountText(amount)} ${assetSymbol}`;

  async function qrPngFile(): Promise<File | null> {
    const svg = qrRef.current?.querySelector('#qr-card-qr svg');
    if (!svg || !address || !chain) return null;
    const config = chainConfig(chain);
    const networkName = devnetEnabled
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
          warning:
            chain === 'starknet' ? STARKNET_RECEIVE_ONLY_WARNING : undefined,
          template: DEFAULT_QR_CARD_TEMPLATE,
          width: 1080,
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
    // Iter58: revoking in the same tick can cancel the
    // download before it starts (notably iOS Safari);
    // keep the object URL alive briefly, then release it.
    window.setTimeout(() => URL.revokeObjectURL(url), 60_000);
  }

  async function downloadQr() {
    const file = await qrPngFile();
    if (!file) {
      setCopyStatus('Download failed.');
      return;
    }
    try {
      downloadBlob(file, file.name);
      setCopyStatus('Card downloaded.');
    } catch {
      setCopyStatus('Download failed.');
    }
  }

  // Old Buy deep link: Buy lives at /buy now.
  if (searchParams.get('buy') === '1') {
    return <Navigate to="/buy" replace />;
  }

  const header = (
    <PageHeader
      title="Receive"
      action={
        anyBuyProviderUsable() ? (
          <Link
            to="/buy"
            aria-label="Buy crypto"
            className="inline-flex min-h-11 items-center font-medium text-link underline underline-offset-4"
          >
            Buy
          </Link>
        ) : undefined
      }
    />
  );

  const isLockedVault = vaultState === 'locked';
  // Batch 5 recheck flaw: with no wallet (or a locked vault) there is
  // no address to receive to, so the network/token selectors must not
  // render above the empty state — they imply a choice that cannot
  // produce an address. Watch-only addresses still count as a wallet.
  if (vaultState === 'no-vault' && chainsWithAddress.length === 0) {
    return (
      <div className="mx-auto w-full max-w-md space-y-3">
        {header}
        <EmptyState
          title="No wallet yet"
          action={
            <span className="flex gap-2">
              <Button asChild size="md">
                <Link to="/create-wallet">Create a wallet</Link>
              </Button>
              <Button asChild variant="secondary" size="md">
                <Link to="/import-wallet">Import a wallet</Link>
              </Button>
            </span>
          }
        />
      </div>
    );
  }
  if (!chain) {
    return (
      <div className="space-y-3">
        {header}
        <EmptyState title="Receive isn't available for this network yet." />
      </div>
    );
  }

  const config = chainConfig(chain);
  const networkName = devnetEnabled
    ? (devnetChainConfigOrUndefined(chain)?.devnetName ?? config.displayName)
    : config.displayName;

  const nativeMatchesFilter =
    filter === '' ||
    searchTextMatches(config.displayName, filter) ||
    searchTextMatches(config.symbol, filter);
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
      hasBalance: tokenBalances?.[tokenKeyOf(token)]?.status === 'available',
      fiatMinorUnits: null as number | null,
    })),
  ]);

  return (
    <div className="mx-auto w-full max-w-md space-y-3">
      {header}

      <ChainSearchSelect
        chains={chains}
        value={chain}
        onChange={selectChain}
        id="receive-chain"
        disabled={isLockedVault && chainsWithAddress.length === 0}
        recentKey={RECEIVE_RECENT_CHAINS_KEY}
        ariaLabel="Network"
        hideLabel
      />

      <details
        open={tokenPickerOpen}
        onToggle={(event) => setTokenPickerOpen(event.currentTarget.open)}
        className="rounded-flat-sm border border-border bg-paper px-4"
      >
        <summary
          aria-label={`Token ${assetSymbol}`}
          className="flex min-h-11 cursor-pointer list-none items-center justify-between gap-3 text-base font-semibold text-ink [&::-webkit-details-marker]:hidden"
        >
          <span>{assetSymbol}</span>
          <span aria-hidden="true" className={(tokenPickerOpen ? 'rotate-180 transition-transform' : 'transition-transform') + ' print:hidden'}>{'\u25be'}</span>
        </summary>
        <div hidden={!tokenPickerOpen} inert={!tokenPickerOpen} className="space-y-2 pb-4">
          <div className="space-y-1">
            <Label htmlFor="receive-token-filter" className="sr-only">
              Find a token by ticker or name
            </Label>
            <Input
              id="receive-token-filter"
              type="search"
              enterKeyHint="search"
              value={tokenFilter}
              onChange={(event) => setTokenFilter(event.target.value)}
              placeholder="Search"
              height="md"
            />
          </div>
          {orderedAssets.length === 0 ? (
            <p className="text-base text-ink">
              {filter === ''
                ? `No tokens yet on ${config.displayName}.`
                : `No token found for “${filter}”.`}
            </p>
          ) : (
            <ul className="space-y-2">
              {orderedAssets.map(({ token }) => {
                if (token === null) {
                  return (
                    <li
                      key={`native:${chain}`}
                      className={`flex items-center gap-2 rounded-flat-sm border border-ink p-1.5 ${
                        effectiveToken === null ? 'bg-sun' : 'bg-paper'
                      }`}
                    >
                      <button
                        type="button"
                        aria-label={`Receive ${config.symbol} on ${config.displayName}`}
                        aria-pressed={effectiveToken === null}
                        onClick={() => selectToken(null)}
                        className="flex min-h-11 min-w-0 flex-1 items-center gap-2 rounded-flat-sm text-left text-ink"
                      >
                        <ChainLogo chain={chain} size={24} />
                        <span className="min-w-0 flex-1 truncate text-base font-semibold">
                          {config.displayName} · {config.symbol}
                        </span>
                      </button>
                    </li>
                  );
                }
                const selected =
                  effectiveToken !== null &&
                  effectiveToken.chain === token.chain &&
                  sameContract(
                    token.chain,
                    effectiveToken.contract,
                    token.contract,
                  );
                return (
                  <TokenPickerRow
                    key={tokenKeyOf(token)}
                    selected={selected}
                    ariaLabel={`Receive ${token.symbol} (${token.name})`}
                    onSelect={() => selectToken(token)}
                    logo={
                      <TokenLogo
                        symbol={token.symbol}
                        size={24}
                        iconUrl={token.iconUrl ?? null}
                        allowSymbolLogo={isVerifiedToken(token)}
                      />
                    }
                  >
                    <span className="flex flex-wrap items-center gap-x-2">
                      <span className="flex min-w-0 items-baseline gap-1">
                        <span className="min-w-0 truncate">{token.name}</span>
                        <span className="shrink-0 whitespace-nowrap">{` · ${token.symbol}`}</span>
                      </span>
                      <span className="shrink-0 whitespace-nowrap font-normal text-ink">
                        {shortContract(token.contract)}
                      </span>
                    </span>
                  </TokenPickerRow>
                );
              })}
            </ul>
          )}
          <Button
            type="button"
            variant="secondary"
            size="sm"
            onClick={() => setAddTokenOpen(true)}
          >
            Add token
          </Button>
          <AddTokenDialog open={addTokenOpen} onOpenChange={setAddTokenOpen} />
        </div>
      </details>

      {address ? (
        <>
          <div
            data-testid="qr-card"
            className="flex flex-col items-center gap-3 rounded-flat-lg border border-border bg-white px-4 py-5 text-ink"
          >
            <p className="flex items-center gap-2 text-base font-semibold">
              <ChainLogo chain={chain} size={24} />
              {`${networkName} · ${assetSymbol}`}
            </p>
            <div id="receive-qr" ref={qrRef} className="w-full max-w-[240px]">
              <div id="qr-card-qr" className="bg-white p-2">
                <QrFrame className="w-full">
                <QRCodeSVG
                  value={mainQr}
                  size={216}
                  className="h-auto w-full"
                  marginSize={4}
                  level="H"
                  fgColor={QR_CARD_TEMPLATE_QR.c.fg}
                  bgColor={QR_CARD_TEMPLATE_QR.c.bg}
                  title={mainQr}
                  aria-label={`QR code for receiving ${assetSymbol} on ${networkName}`}
                />
                </QrFrame>
              </div>
            </div>
            {amountText !== null && (
              <p className="text-base font-semibold">{amountText}</p>
            )}
            <p
              className="flex max-w-full items-center gap-2 font-mono text-sm"
              title={address}
              aria-label={`Receiving address: ${address}`}
              onCopy={copyFullValue(address)}
            >
              <AddressIdenticon address={address} size={24} />
              <span className="truncate print:hidden">{middleTruncate(address, 12, 10)}</span>
            </p>
            <p className="sr-only bawa-print-full font-mono text-sm">{address}</p>
          </div>

          <div className="flex gap-2">
            <Button
              type="button"
              variant="secondary"
              size="md"
              className="flex-1"
              aria-label="Copy receiving address"
              onClick={() => void copyAddress()}
            >
              Copy
            </Button>
            <Button
              type="button"
              size="md"
              className="flex-1"
              onClick={() => void sharePayment()}
            >
              Share
            </Button>
          </div>

          <p className="text-sm font-medium text-ink">
            {devnetEnabled
              ? `Devnet only — ${networkName}. Other networks can't be recovered.`
              : `${networkName} only. Other networks can't be recovered.`}
          </p>
          {copyStatus !== '' && (
            <p role="status" className="w-full text-center text-base text-ink">
              {copyStatus}
            </p>
          )}
          {!devnetEnabled && enabledChains !== undefined && !enabledChains.includes(selectedChain) && (
            <p role="note" className="text-sm text-ink">
              {networkName} is off in Networks, so its balance stays
              hidden on Home and Assets.{' '}
              <button
                type="button"
                className="font-medium text-link underline underline-offset-4"
                onClick={() => setChainEnabled(selectedChain, true)}
              >
                Turn {networkName} on
              </button>
            </p>
          )}
          {isWatchOnly && (
            <Alert>
              <AlertDescription>
                Watch-only address — Bawa cannot spend from it. Only
                send funds here if you control this address elsewhere.
              </AlertDescription>
            </Alert>
          )}
          {chain === 'starknet' && (
            <p className="text-sm text-ink">{STARKNET_RECEIVE_ONLY_WARNING}</p>
          )}
          {paymentUriUnavailable && (
            <p className="text-sm text-ink">
              Requested {normaliseDecimalAmountText(amount)} {assetSymbol} — QR has the address only.
            </p>
          )}

          <details className="rounded-flat-sm border border-border bg-paper px-4">
            <summary className="flex min-h-11 cursor-pointer list-none items-center justify-between gap-3 text-base font-semibold text-ink [&::-webkit-details-marker]:hidden">
              <span>Advanced</span>
              <span aria-hidden="true" className="print:hidden">{'\u25be'}</span>
            </summary>
            <div className="space-y-3 pb-4">
              <div className="space-y-1">
                <Label htmlFor="receive-amount" className="text-base font-medium">
                  Amount ({assetSymbol})
                  <span className="sr-only"> (optional)</span>
                </Label>
                <Input
                  id="receive-amount"
                  type="text"
                  inputMode="decimal"
                  value={amount}
                  onChange={(event) => setAmount(event.target.value)}
                  onPaste={amountPasteHandler(setAmount)}
                  placeholder={`0.0 ${assetSymbol}`}
                />
                {amountError ? (
                  <p role="alert" className="text-base text-error">
                    {amountError}
                  </p>
                ) : null}
              </div>
              {paymentUri !== null && paymentUri !== address && (
                <div className="space-y-1">
                  <SegmentedControl
                    ariaLabel="QR type"
                    value={effectiveTemplate}
                    onChange={(value) => setTemplate(value)}
                    options={[
                      { value: 'address', label: 'Address' },
                      { value: 'payment', label: 'Payment' },
                    ]}
                  />
                </div>
              )}
              {/* Iter16: wrap at 200% text instead of overflowing. */}
              <div className="flex flex-wrap gap-2">
                <Button
                  type="button"
                  variant="secondary"
                  size="md"
                  className="min-w-0 flex-1 basis-40"
                  onClick={() => void downloadQr()}
                >
                  Download card
                </Button>
                <Button
                  type="button"
                  variant="secondary"
                  size="md"
                  className="min-w-0 flex-1 basis-40"
                  onClick={() => void copyLink()}
                >
                  Copy link
                </Button>
              </div>
              <p>
                <Link
                  to={`/pay/create?chain=${chain}${effectiveToken === null ? '' : `&token=${effectiveToken.contract}`}`}
                  className="inline-flex min-h-11 items-center text-base font-semibold text-link underline"
                >
                  Create payment page
                </Link>
              </p>
              {canRotate && (
                <div className="space-y-2">
                  <Button
                    type="button"
                    variant="secondary"
                    onClick={() => void newReceiveAddress()}
                    disabled={isRotating || !nextReceiveAddress}
                  >
                    {isRotating ? 'Making address…' : 'New address'}
                  </Button>
                  <p className="text-sm text-muted-foreground">
                    Old addresses still work.
                  </p>
                  <Button
                    type="button"
                    variant="secondary"
                    onClick={() => void scanForOlderPayments()}
                    disabled={isScanning || !discoverReceiveAddresses}
                  >
                    {isScanning
                      ? 'Checking…'
                      : 'Check older addresses'}
                  </Button>
                  {scanMessage !== null && (
                    <p
                      data-testid="receive-scan-message"
                      role="status"
                      className="text-sm text-muted-foreground"
                    >
                      {scanMessage}
                    </p>
                  )}
                  {(discoveredReceiveAddresses[chain] ?? []).length > 0 && (
                    <ul className="space-y-1">
                      {(discoveredReceiveAddresses[chain] ?? []).map((entry) => (
                        <li
                          key={entry.index}
                          className="w-full truncate font-mono text-sm text-ink"
                          title={entry.address}
                        >
                          {`Receiving address ${entry.index + 1} — ${entry.address}`}
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              )}
            </div>
          </details>
        </>
      ) : isLockedVault ? (
        <EmptyState
          title="Locked."
          action={
            <Button asChild size="md">
              <Link to="/lock">Unlock</Link>
            </Button>
          }
        />
      ) : (
        <EmptyState
          title="No address for this chain."
          action={
            <span className="flex gap-2">
              <Button asChild size="md">
                <Link to="/create-wallet">Create a wallet</Link>
              </Button>
              <Button asChild variant="secondary" size="md">
                <Link to="/import-wallet">Import a wallet</Link>
              </Button>
            </span>
          }
        />
      )}

    </div>
  );
}

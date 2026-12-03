// S6 (UI/UX next-phase): create a payment page — route /pay/create.
//
// The merchant picks the asset (chain + token), types the amount and
// a short label, picks an expiry (default 30 minutes), and creates the
// page. Creation derives a FRESH address for this payment
// (createFreshReceiveAddress: the next unused xpub-derived address,
// recorded as discovered at once so a payment to it is picked up by
// the next balance/history refresh) and builds the shareable link —
// the link carries only that payment's details, never the seed, the
// xpub, or the API key. The phrase's key is shown masked alongside
// (deriveApiKeyForVault), so the merchant knows which key the page
// belongs to; the key itself never enters the link.
//
// Mainnet only: in devnet test mode creation is refused — a devnet
// address must never be shared as a payment page.
//
// The created page is stored (payment details only) so the merchant
// can find a shared link again; the live payment status lives on the
// payer page, which the recent list links to.
import { useEffect, useMemo, useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import { QRCodeSVG } from 'qrcode.react';
import { useWallet } from '../state/wallet-context';
import { availableFor, chainConfig, type ChainId } from '../wallet/chains';
import { filterAllowedChains } from '../wallet/template';
import { CHAIN_DECIMALS, decimalToBaseUnits } from '../wallet/chain-amount-format';
import { fiatMinorUnits, formatFiatUSD } from '../wallet/money';
import {
  isFreshQuote,
  usePrices,
  usdPriceToMinorUnitsPerWhole,
  type PriceEntry,
} from '../wallet/prices';
import { useTokenPrices } from '../wallet/token-prices';
import {
  DEFAULT_TOKENS,
  isDefaultToken,
  isVerifiedToken,
  resolveTokenByTickerOrName,
  shortContract,
  tokenKeyOf,
  tokenSlug,
  type TokenRecord,
} from '../wallet/tokens';
import { deriveApiKeyForVault, maskApiKey } from '../wallet/api-key';
import {
  DEFAULT_PAYMENT_EXPIRY_MINUTES,
  PAYMENT_EXPIRY_OPTIONS,
  PAYMENT_LABEL_MAX_LENGTH,
  buildPaymentPageLink,
  newPaymentId,
  paymentPageExpiryState,
  readPaymentPageRecords,
  savePaymentPageRecord,
  type PaymentPageParams,
  type PaymentPageRecord,
} from '../wallet/payment-pages';
import {
  ChainSearchSelect,
  readLastUsedChain,
} from './chain-search-select';
import { TokenPickerRow } from './token-picker-row';
import { ChainLogo, TokenLogo } from './token-logo';
import { Alert, AlertDescription } from '../ui/components/alert';
import { Badge } from '../ui/components/badge';
import { Button } from '../ui/components/button';
import { CopyButton } from '../ui/components/copy-button';
import { BawaIcon } from '../ui/components/icons';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';

/** Recent-chains key for this picker's Recent row (Send has its own; the lists never mix). */
const PAYMENT_RECENT_CHAINS_KEY = 'bawa-payment-recent-chains';

function expiryLabel(minutes: number): string {
  if (minutes < 60) return `${minutes} minutes`;
  if (minutes === 60) return '1 hour';
  return `${minutes / 60} hours`;
}

export function PaymentCreateScreen() {
  const {
    vaultState,
    devnetEnabled,
    customTokens,
    createFreshReceiveAddress,
  } = useWallet();
  const [searchParams] = useSearchParams();

  const chains = useMemo(
    () => filterAllowedChains(availableFor('receive')),
    [],
  );
  const allTokens = useMemo(
    () => [...DEFAULT_TOKENS, ...(customTokens ?? [])],
    [customTokens],
  );

  // Prefill from ?chain=&token= (asset detail's entry point); a manual
  // chain change abandons it, like Receive's asset shortcut.
  const prefill = useMemo(() => {
    const chainParam = searchParams.get('chain');
    const tokenParam = searchParams.get('token');
    if (chainParam === null || !(chains as readonly string[]).includes(chainParam)) {
      return null;
    }
    const chain = chainParam as ChainId;
    if (tokenParam === null) return { chain, token: null as TokenRecord | null };
    // The token is the detail route's slug (tokenSlug, or a contract
    // address) — Receive's prefill rule, so the same link prefills
    // both screens. An unknown slug is ignored, never an error.
    const token = allTokens.find(
      (candidate) =>
        candidate.chain === chain &&
        (tokenSlug(candidate) === tokenParam.toLowerCase() ||
          candidate.contract.toLowerCase() === tokenParam.toLowerCase()),
    );
    return token === undefined ? null : { chain, token };
  }, [searchParams, chains, allTokens]);

  const [chain, setChain] = useState<ChainId>(() => {
    if (prefill !== null) return prefill.chain;
    return readLastUsedChain(chains) ?? chains[0] ?? 'eth';
  });
  const [token, setToken] = useState<TokenRecord | null>(() => prefill?.token ?? null);
  const [tokenFilter, setTokenFilter] = useState('');
  const [amount, setAmount] = useState('');
  const [label, setLabel] = useState('');
  const [expiryMinutes, setExpiryMinutes] = useState(DEFAULT_PAYMENT_EXPIRY_MINUTES);
  const [keyMasked, setKeyMasked] = useState<string | null>(null);
  const [keyLast4, setKeyLast4] = useState<string | null>(null);
  const [isCreating, setIsCreating] = useState(false);
  const [createError, setCreateError] = useState<string | null>(null);
  const [created, setCreated] = useState<{ params: PaymentPageParams; link: string } | null>(null);
  const [records, setRecords] = useState<PaymentPageRecord[]>(() => readPaymentPageRecords());

  const effectiveChain = chains.includes(chain) ? chain : chains[0] ?? 'eth';
  const config = chainConfig(effectiveChain);
  const chainTokens = allTokens.filter((candidate) => candidate.chain === effectiveChain);
  const filter = tokenFilter.trim();
  const matchedKeys = new Set(
    filter === ''
      ? []
      : resolveTokenByTickerOrName(filter, chainTokens).map(
          (candidate) => `${candidate.chain}:${candidate.contract.toLowerCase()}`,
        ),
  );
  const filteredTokens =
    filter === ''
      ? chainTokens
      : chainTokens.filter((candidate) =>
          matchedKeys.has(`${candidate.chain}:${candidate.contract.toLowerCase()}`),
        );
  const decimals = token?.decimals ?? CHAIN_DECIMALS[effectiveChain];
  const symbol = token?.symbol ?? config.symbol;

  // The phrase's key, masked: which key this page belongs to. A
  // failure hides the line — it never blocks creation.
  useEffect(() => {
    if (vaultState !== 'unlocked') {
      setKeyMasked(null);
      setKeyLast4(null);
      return;
    }
    let cancelled = false;
    void (async () => {
      try {
        const issued = await deriveApiKeyForVault();
        if (cancelled) return;
        setKeyMasked(maskApiKey(issued.key));
        setKeyLast4(issued.key.slice(-4));
      } catch {
        if (cancelled) return;
        setKeyMasked(null);
        setKeyLast4(null);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [vaultState]);

  // Fiat equivalent of the typed amount (live feed; same pattern as Send).
  const { state: pricesState, refresh: refreshPrices } = usePrices();
  const { state: tokenPricesState, refresh: refreshTokenPrices } = useTokenPrices(
    token === null ? [] : [token],
  );
  useEffect(() => {
    if (pricesState.status === 'idle') refreshPrices();
  }, [pricesState.status, refreshPrices]);
  useEffect(() => {
    if (tokenPricesState.status === 'idle') refreshTokenPrices();
  }, [tokenPricesState.status, refreshTokenPrices]);
  const priceEntry: PriceEntry | undefined =
    token !== null
      ? tokenPricesState.entries[tokenKeyOf(token)]
      : pricesState.entries[effectiveChain];
  const amountBaseUnits =
    amount.trim() === '' ? null : decimalToBaseUnits(amount, decimals);
  const amountFiatText = useMemo(() => {
    if (amountBaseUnits === null || devnetEnabled) return null;
    if (priceEntry === undefined || priceEntry.status !== 'fresh') return null;
    if (!isFreshQuote(priceEntry.quote, Date.now())) return null;
    // L-28: fiatMinorUnits returns null for an unpriceable (too large)
    // value instead of throwing — no try/catch needed here any more.
    const minorUnits = fiatMinorUnits(
      amountBaseUnits,
      decimals,
      usdPriceToMinorUnitsPerWhole(priceEntry.quote.usdPrice),
    );
    if (minorUnits === null) return null;
    return `≈ ${formatFiatUSD(minorUnits)}`;
  }, [amountBaseUnits, decimals, priceEntry, devnetEnabled]);

  // After creating, the form sits scrolled (the Create button is
  // below the fold at 860px height) — bring the new heading into
  // view, the track-transaction idiom, so the merchant lands on
  // "Payment page ready" instead of mid-page.
  useEffect(() => {
    if (created !== null) {
      document.getElementById('payment-ready-heading')?.scrollIntoView?.();
    }
  }, [created]);

  const amountError =
    amount.trim() === ''
      ? null
      : amountBaseUnits === null
        ? 'Enter a valid amount.'
        : amountBaseUnits === '0'
          ? 'The amount must be more than zero.'
          : null;
  const labelError =
    label.trim() === ''
      ? null
      : label.length > PAYMENT_LABEL_MAX_LENGTH
        ? `Keep the label under ${PAYMENT_LABEL_MAX_LENGTH} characters.`
        : null;
  const canCreate =
    vaultState === 'unlocked' &&
    !devnetEnabled &&
    amountError === null &&
    amount.trim() !== '' &&
    label.trim() !== '' &&
    labelError === null &&
    !isCreating;

  function selectChain(next: ChainId): void {
    setChain(next);
    setToken(null);
    setTokenFilter('');
  }

  async function handleCreate(): Promise<void> {
    if (!canCreate) return;
    setCreateError(null);
    setIsCreating(true);
    try {
      // A fresh address per payment: the next unused xpub-derived
      // address for this chain. Never reused, never the account address.
      const address = await createFreshReceiveAddress(effectiveChain);
      if (address === null || address === '') {
        setCreateError('Could not make a new address. Try again.');
        return;
      }
      const now = Date.now();
      const params: PaymentPageParams = {
        id: newPaymentId(),
        chain: effectiveChain,
        address,
        amount: amount.trim(),
        tokenContract: token?.contract,
        tokenDecimals: token?.decimals,
        tokenSymbol: token?.symbol,
        label: label.trim(),
        expiresAtMs: now + expiryMinutes * 60_000,
        createdAtMs: now,
      };
      const link = buildPaymentPageLink(window.location.origin, params);
      savePaymentPageRecord({ ...params, keyLast4 });
      setRecords(readPaymentPageRecords());
      setCreated({ params, link });
    } catch (cause) {
      setCreateError(
        cause instanceof Error ? cause.message : 'Could not create the payment page.',
      );
    } finally {
      setIsCreating(false);
    }
  }

  function handleCreateAnother(): void {
    setCreated(null);
    setAmount('');
    setLabel('');
    setCreateError(null);
  }

  if (vaultState === 'no-vault') {
    return (
      <div className="space-y-4">
        <h1 className="text-2xl font-semibold text-ink">Create a payment page</h1>
        <p className="text-base leading-6 text-ink">Create a wallet first.</p>
        <p>
          <Link to="/create-wallet" className="py-3.5 -my-3.5 text-base font-semibold text-link underline">
            Create a wallet
          </Link>
        </p>
      </div>
    );
  }

  if (vaultState === 'locked') {
    return (
      <div className="space-y-4">
        <h1 className="text-2xl font-semibold text-ink">Create a payment page</h1>
        <p className="text-base leading-6 text-ink">
          Unlock your wallet to create a payment page.
        </p>
        <p>
          <Link to="/lock" className="py-3.5 -my-3.5 text-base font-semibold text-link underline">
            Unlock
          </Link>
        </p>
      </div>
    );
  }

  if (created !== null) {
    const { params, link } = created;
    return (
      <div className="space-y-6">
        <h1 id="payment-ready-heading" className="text-2xl font-semibold text-ink">Payment page ready</h1>
        <p className="text-base leading-6 text-ink">
          Share this link with the payer. The payment goes straight to your wallet —
          Bawa never holds funds.
        </p>
        <section aria-label="Payment link" className="space-y-3">
          <Label htmlFor="payment-page-link">Payment link</Label>
          <div className="flex items-center gap-2">
            <Input
              id="payment-page-link"
              readOnly
              value={link}
              className="min-w-0 flex-1 font-mono text-sm"
            />
            <CopyButton value={link} label="Copy payment link" />
          </div>
          <div className="flex justify-center bg-[#FFFDF7] py-4">
            <QRCodeSVG
              value={link}
              size={200}
              marginSize={2}
              level="M"
              fgColor="#2B2B2B"
              bgColor="#FFFDF7"
              title="Scan to open the payment page"
            />
          </div>
          <p className="text-center text-sm text-muted-foreground">Scan to open</p>
          <p>
            <a
              href={link}
              target="_blank"
              rel="noreferrer"
              className="inline-flex min-h-11 items-center text-base font-semibold text-link underline"
            >
              Open payment page
            </a>
          </p>
        </section>
        <section aria-label="Payment details" className="space-y-1 text-base">
          <p className="text-ink">
            {params.label} — {params.amount}{' '}
            {params.tokenSymbol ?? chainConfig(params.chain).symbol}
          </p>
          <p className="text-muted-foreground">
            {chainConfig(params.chain).displayName} · Expires{' '}
            {new Date(params.expiresAtMs).toLocaleString('en-GB')}
          </p>
          <p className="break-all font-mono text-sm text-muted-foreground">
            {params.address}
          </p>
        </section>
        <div>
          <Button type="button" variant="secondary" onClick={handleCreateAnother}>
            Create another
          </Button>
        </div>
        <RecentPaymentPages records={records} />
      </div>
    );
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold text-ink">Create a payment page</h1>
        <p className="mt-1 text-base leading-6 text-muted-foreground">
          Set the asset, amount and label. The payer gets a page with a fresh address,
          a QR code and a live payment status.
        </p>
      </div>

      {devnetEnabled && (
        <Alert>
          <AlertDescription>
            Payment pages are for mainnet. Switch off devnet test mode to create one —
            a devnet address must never be shared as a payment page.
          </AlertDescription>
        </Alert>
      )}

      <section aria-labelledby="pay-create-network-heading" className="space-y-3">
        <h2 id="pay-create-network-heading" className="font-semibold text-ink">
          Network
        </h2>
        <ChainSearchSelect
          chains={chains}
          value={effectiveChain}
          onChange={selectChain}
          id="payment-chain"
          recentKey={PAYMENT_RECENT_CHAINS_KEY}
        />
      </section>

      <section aria-labelledby="pay-create-token-heading" className="space-y-3">
        <h2 id="pay-create-token-heading" className="font-semibold text-ink">
          Asset · {config.displayName}
        </h2>
        <div className="space-y-1">
          <Label htmlFor="payment-token-filter" className="sr-only">
            Find a token by ticker or name
          </Label>
          <Input
            id="payment-token-filter"
            type="text"
            value={tokenFilter}
            onChange={(event) => setTokenFilter(event.target.value)}
            placeholder="Find a token — e.g. USDC"
            height="md"
          />
        </div>
        {filteredTokens.length === 0 && (
          <p className="text-base text-ink">
            {filter === ''
              ? `No tokens yet on ${config.displayName}.`
              : `No token found for “${filter}”.`}
          </p>
        )}
        <ul className="space-y-2">
          <li
            className={`flex items-center gap-2 rounded-flat-sm border border-ink p-1.5 ${
              token === null ? 'bg-sun' : 'bg-paper'
            }`}
          >
            <button
              type="button"
              aria-pressed={token === null}
              onClick={() => setToken(null)}
              className="flex min-h-11 min-w-0 flex-1 items-center gap-2 rounded-flat-sm text-left text-ink"
            >
              <ChainLogo chain={effectiveChain} size={24} />
              <span className="min-w-0 flex-1 truncate text-base font-semibold">
                {config.displayName} · {config.symbol} · Native coin
              </span>
            </button>
          </li>
          {filteredTokens.map((candidate) => {
            const selected =
              token !== null &&
              token.chain === candidate.chain &&
              token.contract.toLowerCase() === candidate.contract.toLowerCase();
            return (
              <TokenPickerRow
                key={`${candidate.chain}:${candidate.contract.toLowerCase()}`}
                selected={selected}
                onSelect={() => setToken(candidate)}
                logo={
                  <TokenLogo
                    symbol={candidate.symbol}
                    size={24}
                    iconUrl={candidate.iconUrl ?? null}
                    allowSymbolLogo={isDefaultToken(candidate)}
                  />
                }
              >
                {candidate.name} · {candidate.symbol}
                {isVerifiedToken(candidate) ? (
                  <Badge
                    size="sm"
                    className="ml-2 whitespace-nowrap"
                    icon={<BawaIcon name="check" aria-hidden="true" />}
                  >
                    Verified
                  </Badge>
                ) : (
                  <span className="ml-2">
                    Unverified
                  </span>
                )}
                <span className="font-normal text-ink">
                  {` · ${chainConfig(candidate.chain).displayName} · ${shortContract(candidate.contract)}`}
                </span>
              </TokenPickerRow>
            );
          })}
        </ul>
      </section>

      <section aria-labelledby="pay-create-amount-heading" className="space-y-3">
        <h2 id="pay-create-amount-heading" className="font-semibold text-ink">
          Amount
        </h2>
        <div className="space-y-1">
          <Label htmlFor="payment-amount">Amount ({symbol})</Label>
          <Input
            id="payment-amount"
            inputMode="decimal"
            value={amount}
            onChange={(event) => setAmount(event.target.value)}
            placeholder="0.00"
            height="md"
          />
          {amountFiatText !== null && (
            <p className="text-sm text-muted-foreground">{amountFiatText}</p>
          )}
          {amountError !== null && (
            <p role="alert" className="text-base text-destructive">
              {amountError}
            </p>
          )}
        </div>
        <div className="space-y-1">
          <Label htmlFor="payment-label">Label</Label>
          <Input
            id="payment-label"
            type="text"
            value={label}
            maxLength={PAYMENT_LABEL_MAX_LENGTH}
            onChange={(event) => setLabel(event.target.value)}
            placeholder="What the payer sees — e.g. Invoice 42"
            height="md"
          />
          {labelError !== null && (
            <p role="alert" className="text-base text-destructive">
              {labelError}
            </p>
          )}
        </div>
      </section>

      <fieldset className="space-y-3">
        <legend className="font-semibold text-ink">Expires after</legend>
        <div className="flex flex-wrap gap-2" role="group" aria-label="Expires after">
          {PAYMENT_EXPIRY_OPTIONS.map((option) => (
            <button
              key={option.minutes}
              type="button"
              aria-pressed={expiryMinutes === option.minutes}
              onClick={() => setExpiryMinutes(option.minutes)}
              className={`flex min-h-11 items-center rounded-flat-sm border border-ink px-3 text-base text-ink ${
                expiryMinutes === option.minutes ? 'bg-sun font-semibold' : 'bg-paper'
              }`}
            >
              {option.label}
            </button>
          ))}
        </div>
        <p className="text-sm text-muted-foreground">
          The payer must pay within {expiryLabel(expiryMinutes)}. A payment that lands
          after expiry still counts.
        </p>
      </fieldset>

      {keyMasked !== null && (
        <p className="text-sm text-muted-foreground">
          Created for this phrase&apos;s API key: <code className="font-mono">{keyMasked}</code>{' '}
          (<Link to="/security" className="font-semibold text-link underline py-3.5 -my-3.5">
            Manage key
          </Link>
          )
        </p>
      )}

      {createError !== null && (
        <p role="alert" className="text-base text-destructive">
          {createError}
        </p>
      )}

      <div>
        <Button
          type="button"
          variant="primary"
          disabled={!canCreate}
          onClick={() => void handleCreate()}
        >
          {isCreating ? 'Creating…' : 'Create payment page'}
        </Button>
      </div>

      <p className="text-sm leading-5 text-muted-foreground">
        Payments go directly to your wallet. Bawa never holds funds.
      </p>

      <RecentPaymentPages records={records} />
    </div>
  );
}

function RecentPaymentPages({ records }: { records: PaymentPageRecord[] }) {
  const recent = records.slice(0, 5);
  if (recent.length === 0) return null;
  const now = Date.now();
  return (
    <section aria-labelledby="pay-recent-heading" className="space-y-3">
      <h2 id="pay-recent-heading" className="font-semibold text-ink">
        Recent payment pages
      </h2>
      {records.length > recent.length && (
        <p className="text-sm text-muted-foreground">
          {/* 1B-F37: the list caps at five — state the cap and the
              total instead of cutting older pages off silently.
              There is no all-pages screen to link to, so the note
              names the cap rather than promising one. */}
          Showing the {recent.length} most recent of {records.length} payment pages.
        </p>
      )}
      <ul className="space-y-2">
        {recent.map((record) => {
          const link = buildPaymentPageLink(window.location.origin, record);
          const state = paymentPageExpiryState(record, now);
          const recordConfig = chainConfig(record.chain);
          return (
            <li
              key={record.id}
              className="space-y-1 rounded-flat-sm border border-ink bg-paper p-3"
            >
              <p className="text-base font-semibold text-ink">{record.label}</p>
              <p className="text-sm text-muted-foreground">
                {record.amount} {record.tokenSymbol ?? recordConfig.symbol} ·{' '}
                {recordConfig.displayName} ·{' '}
                {state === 'active'
                  ? `Active until ${new Date(record.expiresAtMs).toLocaleString('en-GB')}`
                  : 'Expired'}
              </p>
              <div className="flex items-center gap-2">
                <a
                  href={link}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex min-h-11 items-center text-base font-semibold text-link underline"
                >
                  Open
                </a>
                <CopyButton value={link} label={`Copy link for ${record.label}`} />
              </div>
            </li>
          );
        })}
      </ul>
      <p className="text-sm text-muted-foreground">
        Live payment status is on the payment page itself — open it to check.
      </p>
    </section>
  );
}

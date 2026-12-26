// S6 (UI/UX REDO 2): create a payment page — route /pay/create.
//
// A 3-step wizard (form-cro: labelled progress, back preserves
// data, one column on mobile, max 5 field-groups per step where the
// checklist allows it):
//   1. Your key — the phrase's payment API key (HKDF-derived, S5),
//      masked with an eye reveal + copy. Creation never depends on
//      the key: a derive failure is shown honestly with a retry, and
//      Continue still works.
//   2. Chains & tokens — "All payable tokens" or a chosen set.
//      ETH is listed PER CHAIN (a distinct ETH entry per chain),
//      never one ambiguous ETH. Only chains the watcher can check
//      are listed (payment-chains.ts); networks without payment
//      detection are named in the note, never listed. Aptos and
//      Starknet joined the payable set 2026-12-04 (allowlist
//      expansion): Aptos native APT only (no Aptos tokens are
//      registered); Starknet's STRK native + ETH token are listed
//      like any other payable chain's.
//      BSC and Base joined the payable set 2026-12-04
//      (allowlist expansion): BSC via NodeReal MegaNode,
//      Base via the Ankr Advanced API.
//      The merchant then sets ONE price (amount + pricing token,
//      picked from the selection) — the payer page converts it live
//      for every other allowed token. Label + expiry as before.
//   3. Embed & share — the link + QR + website and bot snippets +
//      the masked key, so the merchant can put the page anywhere.
//
// Creation derives a FRESH address per chain in the page (one
// batched createFreshReceiveAddresses call — the fresh index is per
// chain, so each chain's index advances and the address is recorded
// as discovered for that chain), then groups agreeing EVM
// addresses under one 'evm' key (groupPaymentAddresses). The link
// carries only the page's details — never the seed, the xpub, or
// the API key. The created page is stored (payment details + the
// full link) so the merchant can find a shared link again; the live
// payment status lives on the payer page.
//
// Devnet: creation is ALLOWED in devnet test mode (the old mainnet
// refusal is gone) — restricted to the four devnet chains, the link
// carries net=devnet, and the page is labelled a test page. In
// devnet only native coins are listed, plus any Sepolia token
// contracts the merchant added themselves: the default tokens are
// mainnet contracts that do not exist on Sepolia, so listing them
// would offer a page that can never be paid.
import { useEffect, useMemo, useRef, useState } from 'react';
import { amountPasteHandler } from './amount-paste';
import { isDoubleTap } from '../ui/components/double-tap';
import { useArmedDisarm } from '../ui/components/use-armed-disarm';
import { useHideOnLeave } from '../ui/components/use-hide-on-leave';
import { cleanDisplayText } from '../ui/components/display-text';
import { isSafeHttpsUrl } from '../wallet/guards';
import { Link, useSearchParams } from 'react-router';
import {
  SafeQrCode,
  QR_PAYLOAD_MAX_BYTES,
  fitsQrPayload,
} from './qr-frame';
import { useWallet } from '../state/wallet-context';
import { chainConfig, type ChainId } from '../wallet/chains';
import { filterAllowedChains } from '../wallet/template';
import {
  CHAIN_DECIMALS,
  decimalToBaseUnits,
  normaliseDecimalAmountText,
  formatNativeAmountCapped,
} from '../wallet/chain-amount-format';
import { fiatMinorUnitsForUsdPrice, formatFiatUSD } from '../wallet/money';
import {
  isFreshQuote,
  usePrices,
  type PriceEntry,
} from '../wallet/prices';
import { useTokenPrices } from '../wallet/token-prices';
import {
  DEFAULT_TOKENS,
  isDefaultToken,
  isVerifiedToken,
  shortContract,
  tokenKeyOf,
  tokenSlug,
  type TokenRecord,
} from '../wallet/tokens';
import { contractIdentity, sameContract } from '../wallet/identity';
import {
  identifierSearchPrefixMatches,
  normalizeSearchText,
  searchTextMatches,
} from '../wallet/search';
import { deriveApiKeyForVault, maskApiKey } from '../wallet/api-key';
import { signPaymentLinkForVault } from '../wallet/payment-link-signing';
import {
  PAYMENT_AMOUNT_MAX_LENGTH,
  PAYMENT_LABEL_MAX_LENGTH,
  PAYMENT_MERCHANT_NAME_MAX_LENGTH,
  PAYMENT_REDIRECT_MAX_LENGTH,
  PAYMENT_REFERENCE_MAX_LENGTH,
  PAYMENT_SUPPORT_MAX_LENGTH,
  PAYMENT_TOLERANCE_OPTIONS_BPS,
  addressForMultiOption,
  buildPaymentInvoice,
  buildMultiPaymentPageLink,
  buildPaymentPageLink,
  convertPriceToBaseUnits,
  groupPaymentAddresses,
  isSupportContact,
  multiPriceSymbol,
  newPaymentId,
  parsePurchasePrefill,
  paymentPageExpiryState,
  paymentSymbol,
  clearPaymentPageRecords,
  PAYMENT_PAGE_RECORDS_KEY,
  readPaymentPageRecords,
  removePaymentPageRecord,
  savePaymentPageRecord,
  type PaymentPageMultiOption,
  type PaymentPageMultiParams,
  type PaymentPageRecord,
} from '../wallet/payment-pages';
import {
  DEVNET_PAYMENT_CHAINS,
  payablePaymentChains,
  payableSpendability,
} from '../wallet/payment-chains';
import { isPaymentAmountTooLarge } from '../wallet/payment-links';
import { ChainLogo, TokenLogo } from './token-logo';
import { Alert, AlertDescription } from '../ui/components/alert';
import { Button } from '../ui/components/button';
import { CopyButton } from '../ui/components/copy-button';
import { BawaIcon } from '../ui/components/icons';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';
import { SegmentedControl } from '../ui/components/patterns';
import { InvoiceCard } from './payment-invoice';
import { formatDateTime } from './tx-row';
import { draftStampMatches } from './draft-stamp';

/** Selection key for one allowed token: chain + contract, or chain + 'native'. */
function tokenOptionKey(chain: ChainId, contract?: string): string {
  return `${chain}:${contract === undefined ? 'native' : contractIdentity(chain, contract)}`;
}

/**
 * A QR code stays scannable only while the link is short enough:
 * QRCodeSVG throws a RangeError ("Data too long") on overflow, and
 * that throw used to take the whole screen to the error boundary —
 * an all-payable link (33 chains, per-chain EVM addresses because
 * Ronin's ronin: form differs from the shared 0x form) runs well
 * past 1,000 chars, so manual all-payable creation crashed with no
 * link shown (live, 2026-12-14). Past 1,000 bytes the QR would be
 * too dense to scan at display size anyway, so the link + copy UI
 * is shown with an honest too-long note instead. PaymentQr also
 * wraps the QR in an error boundary, so an over-capacity payload
 * can never crash the screen whatever the link contains.
 */
export const PAYMENT_QR_MAX_BYTES = QR_PAYLOAD_MAX_BYTES;

export function shouldRenderPaymentQr(link: string): boolean {
  return fitsQrPayload(link);
}

/** The payment-link QR, or the honest too-long state. Never throws. */
export function PaymentQr({ link }: { link: string }) {
  const tooLong = (
    <p className="text-base text-ink">
      This link is too long for a QR code — share the link instead.
    </p>
  );
  if (!shouldRenderPaymentQr(link)) return tooLong;
  return (
    <div className="space-y-2 py-4">
      <div className="flex justify-center">
      <div className="rounded-2xl border border-ink/10 bg-white p-3">
        <SafeQrCode
          value={link}
          size={200}
          level="M"
          fgColor="#2B2B2B"
          bgColor="#FFFFFF"
          title="Scan to open the payment page"
          fallback={tooLong}
        />
      </div>
      </div>
      <p className="text-center text-sm text-muted-foreground">
        Scan to open the payment page.
      </p>
    </div>
  );
}

const STEPS = [
  { number: 1, label: 'Your key' },
  { number: 2, label: 'Chains & tokens' },
  { number: 3, label: 'Embed & share' },
] as const;

export function PaymentCreateScreen() {
  const {
    vaultState,
    vaultAccount,
    devnetEnabled,
    customTokens,
    createFreshReceiveAddresses,
    setChainEnabled,
  } = useWallet();
  const [searchParams] = useSearchParams();

  // Only chains the watcher can check (history-verified mainnet
  // chains; the four devnet chains in devnet mode), within the
  // template allowlist.
  const payableChains = useMemo(
    () =>
      filterAllowedChains(
        devnetEnabled ? DEVNET_PAYMENT_CHAINS : payablePaymentChains(false),
      ),
    [devnetEnabled],
  );
  const allTokens = useMemo(
    () => [...DEFAULT_TOKENS, ...(customTokens ?? [])],
    [customTokens],
  );
  const tokenByKey = useMemo(() => {
    const map = new Map<string, TokenRecord>();
    for (const token of allTokens) map.set(tokenOptionKey(token.chain, token.contract), token);
    return map;
  }, [allTokens]);

  // Prefill from ?chain=&token= (asset detail's entry point); a manual
  // change abandons it, like Receive's asset shortcut. An unknown
  // chain or slug is ignored, never an error.
  const prefill = useMemo(() => {
    const chainParam = searchParams.get('chain');
    const tokenParam = searchParams.get('token');
    // Iter48: bound URL parameters before scans/case folds.
    if (
      chainParam === null ||
      chainParam.length > 32 ||
      !(payableChains as readonly string[]).includes(chainParam)
    ) {
      return null;
    }
    const chain = chainParam as ChainId;
    if (tokenParam === null) return { chain, token: null as TokenRecord | null };
    if (tokenParam.length > 256) return null;
    const tokenNeedle = tokenParam;
    const token = allTokens.find(
      (candidate) =>
        candidate.chain === chain &&
        (tokenSlug(candidate) === tokenNeedle.toLowerCase() ||
          sameContract(candidate.chain, candidate.contract, tokenNeedle)),
    );
    return token === undefined ? null : { chain, token };
  }, [searchParams, payableChains, allTokens]);

  // Batch 4: purchase auto-detect — a merchant system links here with
  // the purchase in the URL (?item=&price=&qty=&ref=, ?items=, or
  // ?amount=&label=&ref=) and Amount, Label and Reference fill
  // themselves. auto=1 generates the invoice + payment page at once.
  const purchase = useMemo(
    () => parsePurchasePrefill(searchParams.toString()),
    [searchParams],
  );
  const purchaseFilled =
    purchase.amount !== null || purchase.label !== null || purchase.reference !== null;
  const [step, setStep] = useState<1 | 2 | 3>(() => (purchaseFilled ? 2 : 1));
  // Iter56: a step change kept the old scroll — Continue at
  // the foot of step 1 landed on step 2 with the heading
  // clipped (scrollY 92 at 412). A new step starts at its top.
  const stepFirstRender = useRef(true);
  useEffect(() => {
    if (stepFirstRender.current) {
      stepFirstRender.current = false;
      return;
    }
    window.scrollTo(0, 0);
  }, [step]);
  const [mode, setMode] = useState<'all' | 'specific'>(
    () => (prefill !== null ? 'specific' : 'all'),
  );
  const [selected, setSelected] = useState<string[]>(() => {
    if (prefill === null) return [];
    return [
      tokenOptionKey(
        prefill.chain,
        prefill.token === null ? undefined : prefill.token.contract,
      ),
    ];
  });
  const [tokenFilter, setTokenFilter] = useState('');
  // Deep Audit 2 (D U4): each chain group collapses behind its header
  // — all 30 chains fully expanded ran to ~5,000px. A group opens
  // when it holds a selection, when the filter matches inside it, or
  // when the merchant opened it; everything else starts collapsed.
  const [expandedChains, setExpandedChains] = useState<ReadonlySet<ChainId>>(new Set());
  const [collapsedChains, setCollapsedChains] = useState<ReadonlySet<ChainId>>(new Set());
  const [priceChain, setPriceChain] = useState<ChainId>(
    () => prefill?.chain ?? (payableChains.includes('eth') ? 'eth' : payableChains[0] ?? 'eth'),
  );
  const [priceToken, setPriceToken] = useState<TokenRecord | null>(() => prefill?.token ?? null);
  // Launch-loop-again iter10: typed amount/label/reference survive
  // in-app navigation (sessionStorage, cleared while locked); a
  // purchase prefill still wins over the draft.
  const [payDraft] = useState(() => {
    // Iter48: bound the raw draft before parsing it.
    try {
      const raw = sessionStorage.getItem('bawa:pay-draft') ?? '{}';
      return raw.length <= 8_192 ? JSON.parse(raw) : {};
    } catch { return {}; }
  });
  // A19: a purchase link must never inherit draft options — a
  // stale redirect/tolerance/merchant name (possibly typed under
  // another account or mode) used to merge into the purchase and
  // auto-create before any merchant click. Any purchase field
  // present ignores the whole draft. A stamp mismatch likewise
  // clears EVERY draft field, not only the amount: the surviving
  // fields were re-stamped to the current account/mode by the
  // draft effect below, laundering another context's options.
  const purchasePresent =
    purchaseFilled ||
    purchase.merchantName !== null ||
    purchase.redirectUrl !== null ||
    purchase.supportContact !== null ||
    purchase.toleranceBps !== null;
  const draftHasFields =
    ['amount', 'label', 'reference', 'merchantName', 'redirectUrl', 'supportContact'].some(
      (field) =>
        typeof payDraft[field] === 'string' && payDraft[field].trim() !== '',
    ) ||
    (typeof payDraft.toleranceBps === 'number' && payDraft.toleranceBps !== 0);
  const payDraftCleared =
    !purchasePresent &&
    draftHasFields &&
    !draftStampMatches(payDraft, devnetEnabled, vaultAccount?.account ?? null);
  const draftIgnored = purchasePresent || payDraftCleared;
  // Iter43: draft fields are untrusted session storage — a
  // non-string or over-long value starts empty instead of
  // breaking trim or input rendering downstream.
  const draftString = (value: unknown, max: number): string =>
    typeof value === 'string' && value.length <= max ? value : '';
  const [amount, setAmount] = useState(
    () => purchase.amount ?? (draftIgnored ? '' : draftString(payDraft.amount, 100)),
  );
  const [label, setLabel] = useState(
    () =>
      purchase.label ??
      (draftIgnored ? '' : draftString(payDraft.label, PAYMENT_LABEL_MAX_LENGTH)),
  );
  const [reference, setReference] = useState(
    () =>
      purchase.reference ??
      (draftIgnored ? '' : draftString(payDraft.reference, PAYMENT_REFERENCE_MAX_LENGTH)),
  );
  // Launch-loop-again iter13: merchant/return/support/tolerance
  // draft with amount/label/reference; they used to vanish on
  // navigation while the other typed fields survived.
  const [merchantName, setMerchantName] = useState(
    () =>
      purchase.merchantName ??
      (draftIgnored ? '' : draftString(payDraft.merchantName, PAYMENT_MERCHANT_NAME_MAX_LENGTH)),
  );
  const [redirectUrl, setRedirectUrl] = useState(
    () => purchase.redirectUrl ?? (draftIgnored ? '' : draftString(payDraft.redirectUrl, 2_048)),
  );
  const [supportContact, setSupportContact] = useState(
    () => purchase.supportContact ?? (draftIgnored ? '' : draftString(payDraft.supportContact, 256)),
  );
  const [toleranceBps, setToleranceBps] = useState(
    () =>
      purchase.toleranceBps ??
      (!draftIgnored &&
      typeof payDraft.toleranceBps === 'number' &&
      Number.isSafeInteger(payDraft.toleranceBps) &&
      payDraft.toleranceBps >= 0 &&
      payDraft.toleranceBps <= 500
        ? payDraft.toleranceBps
        : 0),
  );
  useEffect(() => {
    try {
      if (amount === '' && label === '' && reference === '' && merchantName === '' && redirectUrl === '' && supportContact === '' && toleranceBps === 0) {
        sessionStorage.removeItem('bawa:pay-draft');
      } else {
        sessionStorage.setItem('bawa:pay-draft', JSON.stringify({ amount, label, reference, merchantName, redirectUrl, supportContact, toleranceBps, devnet: devnetEnabled, account: vaultAccount?.account ?? null }));
      }
    } catch { /* storage unavailable */ }
  }, [amount, label, reference, merchantName, redirectUrl, supportContact, toleranceBps, devnetEnabled, vaultAccount?.account]);
  const [modeChangeNote, setModeChangeNote] = useState(
    payDraftCleared
      ? 'Network mode or account changed while you were away. The saved draft was cleared — fill the form again before creating a payment page.'
      : '',
  );
  // Iter15: open when ANY optional field arrives prefilled —
  // a purchase tol= (or a restored draft) used to apply
  // invisibly behind the collapsed disclosure, so the page
  // was created with options the merchant never saw.
  const [optionsOpen, setOptionsOpen] = useState(
    () =>
      reference !== '' ||
      merchantName !== '' ||
      redirectUrl !== '' ||
      supportContact !== '' ||
      toleranceBps !== 0,
  );
  const [demoPending, setDemoPending] = useState(false);
  const autoCreateTriedRef = useRef(false);
  const [keyFull, setKeyFull] = useState<string | null>(null);
  const [, setKeyCreatedAt] = useState<string | null>(null);
  const [keyError, setKeyError] = useState(false);
  const [keyLoading, setKeyLoading] = useState(false);
  const [revealed, setRevealed] = useState(false);
  // Iter79: leaving re-masks the key (see use-hide-on-leave).
  useHideOnLeave(revealed, () => setRevealed(false));
  const [isCreating, setIsCreating] = useState(false);
  // A20: synchronous in-flight guard — isCreating state settles
  // a render later, so a double-click (or auto-create racing a
  // click) ran two creations. The ref closes that window.
  const creatingRef = useRef(false);
  // A20: the account/mode a creation started under, tracked live
  // so a switch during address derivation is caught on return.
  const createContextRef = useRef({
    account: vaultAccount?.account ?? null,
    devnet: devnetEnabled,
  });
  useEffect(() => {
    createContextRef.current = {
      account: vaultAccount?.account ?? null,
      devnet: devnetEnabled,
    };
  }, [vaultAccount?.account, devnetEnabled]);
  const [createError, setCreateError] = useState<string | null>(null);
  const [created, setCreated] = useState<{ params: PaymentPageMultiParams; link: string } | null>(
    null,
  );
  // Iter25/27: a network-mode flip must never silently promote a
  // devnet draft into a real mainnet payment page (or the reverse).
  // Clear the amount and say so, both directions; the label stays
  // for re-checking. Over a created page the note says the page is
  // unchanged — it keeps the network it was created for.
  const lastDevnetEnabled = useRef(devnetEnabled);
  useEffect(() => {
    if (lastDevnetEnabled.current === devnetEnabled) return;
    lastDevnetEnabled.current = devnetEnabled;
    if (amount.trim() === '' && created === null) return;
    setAmount('');
    setModeChangeNote(
      created !== null
        ? created.params.net === 'devnet'
          ? 'Network mode changed. The page above is unchanged — it still asks for devnet test funds only. Amount cleared for the next page.'
          : 'Network mode changed. The page above is unchanged — it still asks for real funds. Amount cleared for the next page.'
        : devnetEnabled
          ? 'Network mode changed to devnet test. Amount cleared — this page would ask for test funds only.'
          : 'Network mode changed to mainnet. Amount cleared — check the label before creating a real payment page.',
    );
  }, [devnetEnabled, amount, created]);
  // Iter26: an account switch (another tab, or the header picker)
  // must never silently re-target a filled draft — creating would
  // issue fresh addresses for the other account. Clear the amount
  // and say so; a page already created keeps paying the account it
  // was created for, and the note says that too.
  const accountIndex = vaultAccount?.account ?? null;
  const lastAccountIndex = useRef(accountIndex);
  useEffect(() => {
    if (lastAccountIndex.current === accountIndex) return;
    lastAccountIndex.current = accountIndex;
    if (amount.trim() === '' && created === null) return;
    setAmount('');
    setModeChangeNote(
      created !== null
        ? 'Account changed. This page still pays the account it was created for. Amount cleared for the next page.'
        : 'Account changed. Amount cleared — check the label before creating a payment page for this account.',
    );
  }, [accountIndex, amount, created]);
  // Deep Audit 5 (F3, D-N6): step 3's secondary sections — Embed,
  // Share with a bot, API key — start collapsed behind disclosures,
  // so the link + QR + Copy fit the first viewport. The merchant
  // opens the one they need; the content stays mounted inside
  // (the F2 Send fee-toggle pattern).
  const [embedOpen, setEmbedOpen] = useState(false);
  const [botOpen, setBotOpen] = useState(false);
  const [step3KeyOpen, setStep3KeyOpen] = useState(false);
  const [records, setRecords] = useState<PaymentPageRecord[]>(() => readPaymentPageRecords());
  // Iter24: a record created or removed in another tab shows here
  // without a remount; a session-only record (storage full) is
  // labelled as such instead of claiming the device keeps it.
  const [recordsSessionOnly, setRecordsSessionOnly] = useState(false);
  useEffect(() => {
    const onStorage = (event: StorageEvent) => {
      if (event.key === PAYMENT_PAGE_RECORDS_KEY) {
        setRecords(readPaymentPageRecords());
      }
    };
    window.addEventListener('storage', onStorage);
    return () => window.removeEventListener('storage', onStorage);
  }, []);
  // Launch-loop-again iter10: Escape closes the button disclosures
  // (Optional details, Embed, bot, key), like Swap/Send.
  useEffect(() => {
    if (!optionsOpen && !embedOpen && !botOpen && !step3KeyOpen) return undefined;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return;
      setOptionsOpen(false);
      setEmbedOpen(false);
      setBotOpen(false);
      setStep3KeyOpen(false);
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [optionsOpen, embedOpen, botOpen, step3KeyOpen]);
  const stepHeadingRef = useRef<HTMLHeadingElement>(null);

  // The step title takes focus on change (S5's step pattern), so a
  // keyboard user lands on the new step instead of the old one.
  useEffect(() => {
    stepHeadingRef.current?.focus();
  }, [step]);

  // The phrase's key, masked: which key this page belongs to. A
  // failure shows honestly with a retry — it never blocks creation.
  useEffect(() => {
    if (vaultState !== 'unlocked') {
      setKeyFull(null);
      setKeyCreatedAt(null);
      setKeyError(false);
      // Iter57: revealed used to survive the lock, so the full
      // key rendered revealed after unlock with no tap. The
      // security section already resets it; match it.
      setRevealed(false);
      return;
    }
    let cancelled = false;
    setKeyLoading(true);
    setKeyError(false);
    void (async () => {
      // First open can race seed/WASM readiness; retry a few
      // times before showing the error + manual Retry.
      for (let attempt = 0; attempt < 6; attempt += 1) {
        try {
          const issued = await deriveApiKeyForVault();
          if (cancelled) return;
          setKeyFull(issued.key);
          setKeyCreatedAt(issued.createdAt);
          setKeyError(false);
          setKeyLoading(false);
          return;
        } catch {
          if (cancelled) return;
          if (attempt < 5) {
            await new Promise((resolve) => setTimeout(resolve, 1500));
            if (cancelled) return;
          }
        }
      }
      if (cancelled) return;
      setKeyFull(null);
      setKeyCreatedAt(null);
      setKeyError(true);
      setKeyLoading(false);
    })();
    return () => {
      cancelled = true;
    };
  }, [vaultState]);

  const keyMasked = keyFull === null ? null : maskApiKey(keyFull);
  const keyLast4 = keyFull === null ? null : keyFull.slice(-4);

  // Tokens listable on a chain. In devnet, default tokens are
  // mainnet contracts that do not exist on Sepolia — only the
  // merchant's own added contracts (presumably Sepolia ones) are
  // offered, on eth; other devnet chains are native-only because
  // the token balance watch reads mainnet RPCs.
  function tokensForChain(chain: ChainId): TokenRecord[] {
    const onChain = allTokens.filter((candidate) => candidate.chain === chain);
    if (!devnetEnabled) return onChain;
    if (chain !== 'eth') return [];
    return onChain.filter((candidate) => !isDefaultToken(candidate));
  }

  const filter = normalizeSearchText(tokenFilter);
  function chainMatchesFilter(chain: ChainId): boolean {
    if (filter === '') return true;
    const config = chainConfig(chain);
    return (
      searchTextMatches(config.displayName, tokenFilter) ||
      searchTextMatches(config.symbol, tokenFilter)
    );
  }
  function tokenMatchesFilter(token: TokenRecord): boolean {
    if (filter === '') return true;
    return (
      searchTextMatches(token.symbol, tokenFilter) ||
      searchTextMatches(token.name, tokenFilter) ||
      // Iter15: the row shows the short contract so same-symbol
      // tokens can be told apart — searching that contract (or
      // a pasted full one) must find the row it identifies.
      // Identifier spelling rules (base58 stays case-exact),
      // prefix form so a ticker cannot match inside a contract.
      identifierSearchPrefixMatches(token.contract, tokenFilter.trim())
    );
  }

  // The allowed tokens, resolved from the selection. In 'all' mode
  // the list is rebuilt at pay time from the defaults; the wizard
  // only needs the chains + the pricing token.
  const selectedOptions: PaymentPageMultiOption[] = useMemo(() => {
    if (mode === 'all') return [];
    const options: PaymentPageMultiOption[] = [];
    for (const key of selected) {
      const [chain, contract] = key.split(':') as [ChainId, string];
      if (contract === 'native') {
        options.push({ chain, tokenSymbol: chainConfig(chain).symbol });
      } else {
        const token = tokenByKey.get(key);
        if (token !== undefined) {
          options.push({
            chain,
            tokenContract: token.contract,
            tokenDecimals: token.decimals,
            tokenSymbol: token.symbol,
          });
        }
      }
    }
    return options;
  }, [mode, selected, tokenByKey]);
  const selectedChains: ChainId[] = useMemo(
    () => [...new Set(selectedOptions.map((option) => option.chain))],
    [selectedOptions],
  );
  const pageChains: ChainId[] = mode === 'all' ? payableChains : selectedChains;
  // Iter80 (preview): payable is not the same as usable. A page can
  // take payment on every history-verified chain, but Bawa can only
  // sign on SIGNING_CHAINS and only broadcast on EVM chains (non-EVM
  // broadcast stays disabled). Name the gap before creation, while
  // the merchant can still choose different networks.
  // Single source: payableSpendability (pinned 23/4/6 lists).
  const noSignChains = pageChains.filter(
    (chain) => payableSpendability(chain) === 'no-signing',
  );
  const signOnlyChains = pageChains.filter(
    (chain) => payableSpendability(chain) === 'sign-only',
  );
  const chainNames = (chains: ChainId[]) =>
    chains
      .map((chain) => chainConfig(chain).displayName)
      .sort((a, b) => a.localeCompare(b, 'en-GB'))
      .join(', ');
  const selectedSummary =
    mode === 'all'
      ? `All payable tokens on ${payableChains.length} network${payableChains.length === 1 ? '' : 's'}`
      : selected.length === 0
        ? 'No tokens selected yet'
        : `${selected.length} token${selected.length === 1 ? '' : 's'} on ${selectedChains.length} network${selectedChains.length === 1 ? '' : 's'}`;

  // Pricing: the chain + token the one price is set in. The
  // effective values fall back when the selection moves away from
  // the picked chain/token, like the old screen's effectiveChain.
  const pricingChains: ChainId[] = mode === 'all' ? payableChains : selectedChains;
  const effectivePriceChain: ChainId = pricingChains.includes(priceChain)
    ? priceChain
    : pricingChains[0] ?? 'eth';
  const effectivePriceToken: TokenRecord | null =
    priceToken !== null && priceToken.chain === effectivePriceChain ? priceToken : null;
  const priceDecimals = effectivePriceToken?.decimals ?? CHAIN_DECIMALS[effectivePriceChain];
  const priceSymbol = effectivePriceToken?.symbol ?? chainConfig(effectivePriceChain).symbol;
  const pricingTokens = tokensForChain(effectivePriceChain);

  // Live prices: natives for every chain (preview + fiat), tokens
  // for the selected + pricing tokens only.
  const { state: pricesState, refresh: refreshPrices } = usePrices();
  const previewTokens = useMemo(() => {
    const tokens = new Map<string, TokenRecord>();
    for (const option of selectedOptions) {
      if (option.tokenContract !== undefined) {
        const token = tokenByKey.get(
          tokenOptionKey(option.chain, option.tokenContract),
        );
        if (token !== undefined) tokens.set(tokenKeyOf(token), token);
      }
    }
    if (effectivePriceToken !== null) tokens.set(tokenKeyOf(effectivePriceToken), effectivePriceToken);
    return [...tokens.values()];
  }, [selectedOptions, tokenByKey, effectivePriceToken]);
  const { state: tokenPricesState, refresh: refreshTokenPrices } =
    useTokenPrices(previewTokens);
  useEffect(() => {
    if (pricesState.status === 'idle') refreshPrices();
  }, [pricesState.status, refreshPrices]);
  useEffect(() => {
    if (tokenPricesState.status === 'idle') refreshTokenPrices();
  }, [tokenPricesState.status, refreshTokenPrices]);

  function usdPriceOf(
    chain: ChainId,
    contract: string | undefined,
  ): string | null {
    let entry: PriceEntry | undefined;
    if (contract === undefined) {
      entry = pricesState.entries[chain];
    } else {
      const token = tokenByKey.get(tokenOptionKey(chain, contract));
      entry = token === undefined ? undefined : tokenPricesState.entries[tokenKeyOf(token)];
    }
    if (entry === undefined || entry.status !== 'fresh') return null;
    if (!isFreshQuote(entry.quote, Date.now())) return null;
    return entry.quote.usdPrice;
  }
  const priceUsd = usdPriceOf(
    effectivePriceChain,
    effectivePriceToken?.contract,
  );
  const amountBaseUnits =
    amount.trim() === '' ? null : decimalToBaseUnits(amount.trim(), priceDecimals);
  const amountFiatText = useMemo(() => {
    if (amountBaseUnits === null || devnetEnabled) return null;
    if (priceUsd === null) return null;
    const minorUnits = fiatMinorUnitsForUsdPrice(
      amountBaseUnits,
      priceDecimals,
      priceUsd,
    );
    if (minorUnits === null) return null;
    return `≈ ${formatFiatUSD(minorUnits)}`;
  }, [amountBaseUnits, priceDecimals, priceUsd, devnetEnabled]);

  // What the payer sees, per allowed token: the exact amount for
  // the pricing token, a live conversion for the rest (floored, so
  // the payer never overpays on rounding), "Unavailable"
  // where no fresh quote exists. Shown for the first five options;
  // the count names the rest.
  const previewOptions: PaymentPageMultiOption[] = useMemo(() => {
    if (mode === 'specific') return selectedOptions;
    const natives: PaymentPageMultiOption[] = [];
    for (const chain of payableChains) {
      natives.push({ chain, tokenSymbol: chainConfig(chain).symbol });
      if (natives.length >= 5) break;
    }
    return natives;
  }, [mode, selectedOptions, payableChains]);
  function previewTextFor(option: PaymentPageMultiOption): string {
    const isPricing =
      option.chain === effectivePriceChain &&
      (option.tokenContract ?? undefined) ===
        (effectivePriceToken?.contract ?? undefined);
    if (isPricing) return `${normaliseDecimalAmountText(amount)} ${option.tokenSymbol ?? priceSymbol}`;
    const optionUsd = usdPriceOf(option.chain, option.tokenContract);
    if (priceUsd === null || optionUsd === null) return 'Unavailable';
    const decimals = option.tokenDecimals ?? CHAIN_DECIMALS[option.chain];
    const base = convertPriceToBaseUnits({
      priceAmount: amount.trim(),
      priceDecimals,
      priceUsdPerWhole: priceUsd,
      optionUsdPerWhole: optionUsd,
      optionDecimals: decimals,
    });
    if (base === null) return 'Unavailable';
    return `≈ ${formatNativeAmountCapped(base, decimals, 6)} ${option.tokenSymbol ?? chainConfig(option.chain).symbol}`;
  }

  // After creating, the form sits scrolled (the Create button is
  // below the fold at 860px height) — bring the new heading into
  // view, the track-transaction idiom, so the merchant lands on
  // "Payment page ready" instead of mid-page.
  useEffect(() => {
    if (created !== null) {
      document.getElementById('payment-ready-heading')?.scrollIntoView?.();
    }
  }, [created]);

  // A30: an over-long amount (typed, or a purchase prefill of
  // ~1,000 digits) used to pass here, burn a fresh-address set
  // on every chain, then throw in the link builder. Name it
  // up front; canCreate stays false, so nothing derives and
  // auto-create is not marked tried on an unfixable form.
  const amountError =
    amount.trim() === ''
      ? null
      : amount.trim().length > PAYMENT_AMOUNT_MAX_LENGTH
        ? `Keep the amount under ${PAYMENT_AMOUNT_MAX_LENGTH} characters.`
        : amountBaseUnits === null
          ? 'Enter a valid amount.'
          : amountBaseUnits === '0'
            ? 'The amount must be more than zero.'
            : // Iter15: past the chain bound (A12) used to pass
              // here, burn a fresh-address set, then fail in
              // the builder. Name it on the field up front.
              isPaymentAmountTooLarge(
                  effectivePriceChain,
                  amountBaseUnits,
                  effectivePriceToken?.contract,
                )
              ? 'That amount is too large for this network.'
              : null;
  // Iter76: a label of only zero-width characters passed the
  // required check, then cleaned to empty in the payment link.
  // Judge the cleaned label, the one the payer will see.
  const cleanedLabel = cleanDisplayText(label, PAYMENT_LABEL_MAX_LENGTH);
  // Optional display fields judge the cleaned form too: a
  // bidi-only reference or merchant name cleans to empty in the
  // link, so it counts as not supplied (auto reference / no
  // merchant) instead of failing creation after addresses derive.
  const cleanedReference = cleanDisplayText(
    reference,
    PAYMENT_REFERENCE_MAX_LENGTH,
  );
  const cleanedMerchantName = cleanDisplayText(
    merchantName,
    PAYMENT_MERCHANT_NAME_MAX_LENGTH,
  );
  const labelError =
    cleanedLabel === ''
      ? // The label is required (it names the invoice) — once an
        // amount is in, say so instead of leaving Create silently
        // disabled beside an optional-looking field.
        amount.trim() !== '' && amountError === null
        ? 'Add a label — it names the invoice, for example Invoice 42.'
        : null
      : label.length > PAYMENT_LABEL_MAX_LENGTH
        ? `Keep the label under ${PAYMENT_LABEL_MAX_LENGTH} characters.`
        : null;
  // Iter64: an over-long return URL or support contact
  // showed no error and left Create enabled; the builder
  // then threw a generic invalid-options error after fresh
  // addresses were derived. Name the length up front.
  // Same validators the link builder uses: a credential URL or a
  // mailto-header email must fail here with a named error, not
  // after fresh addresses are derived.
  const redirectError =
    redirectUrl.trim().length > PAYMENT_REDIRECT_MAX_LENGTH
      ? `Keep the return URL under ${PAYMENT_REDIRECT_MAX_LENGTH} characters.`
      : redirectUrl.trim() === '' ||
          isSafeHttpsUrl(redirectUrl.trim(), PAYMENT_REDIRECT_MAX_LENGTH)
        ? null
        : 'Return URL must be an https:// link with no sign-in details.';
  const supportError =
    supportContact.trim().length > PAYMENT_SUPPORT_MAX_LENGTH
      ? `Keep the support contact under ${PAYMENT_SUPPORT_MAX_LENGTH} characters.`
      : supportContact.trim() === '' ||
          isSupportContact(supportContact.trim())
        ? null
        : 'Support must be an https:// link or an email.';
  // In specific mode the pricing token must be one of the
  // allowed tokens (the builder's rule); the price selects list
  // every token on the chain, so name it here instead of
  // failing after fresh addresses are derived.
  const pricingAllowed =
    mode === 'all' ||
    selectedOptions.some(
      (option) =>
        option.chain === effectivePriceChain &&
        (option.tokenContract ?? undefined) ===
          (effectivePriceToken?.contract ?? undefined),
    );
  const pricingError = pricingAllowed
    ? null
    : 'The price token must be one of the allowed tokens. Select it below, or price in a token you selected.';
  // Iter35 P0: a disabled Create must name what is missing.
  const createBlockedReason =
    vaultState !== 'unlocked'
      ? 'Unlock your wallet to create the page.'
      : mode === 'specific' && selected.length === 0
        ? 'Select a token to continue.'
        : !pricingAllowed
          ? 'Select the price token, or price in a token you selected.'
          : amount.trim() === ''
            ? 'Enter an amount to continue.'
            : amountError !== null
              ? amountError
              : cleanedLabel === ''
                ? 'Add a label to continue.'
                : (labelError ?? redirectError ?? supportError);
  const canCreate =
    vaultState === 'unlocked' &&
    pricingAllowed &&
    (mode === 'all' || selected.length > 0) &&
    amountError === null &&
    amount.trim() !== '' &&
    cleanedLabel !== '' &&
    labelError === null &&
    redirectError === null &&
    supportError === null &&
    !isCreating;

  function toggleSelected(chain: ChainId, contract?: string): void {
    const key = tokenOptionKey(chain, contract);
    setSelected((current) =>
      current.includes(key)
        ? current.filter((entry) => entry !== key)
        : [...current, key],
    );
  }

  async function handleCreate(): Promise<void> {
    if (!canCreate || creatingRef.current) return;
    creatingRef.current = true;
    const startedAccount = vaultAccount?.account ?? null;
    const startedDevnet = devnetEnabled;
    setCreateError(null);
    setIsCreating(true);
    try {
      // One fresh address per chain in the page (the fresh index is
      // per chain), then grouped: agreeing EVM addresses share one
      // 'evm' key, differing ones keep their own.
      // Batched (L-02), NOT one call per chain and NOT Promise.all:
      // every fresh-address call runs the shared receive-derivation
      // refresh, which carries a generation counter — a second
      // concurrent refresh discards the first one's result, so the
      // losing chain reads back null and creation fails with "Could
      // not make a new address" (S6-07, b8b681b8: eth-only and
      // sol-only both create fine, the pair in parallel does not).
      // The sequential per-chain loop fixed the race but cost one
      // full refresh per chain, and all-mode creation (26 chains)
      // never reached the ready state in live preview (SG-QA L-02).
      // One batched call bumps every page chain's index and runs a
      // single refresh — the same work as a single-chain creation.
      // Iter40: All-mode creation failed once with "Invalid
      // payment address." (iter39 gaps) and succeeded on every
      // later attempt — one fresh address in the batch was
      // missing or in a form the validator refuses, most likely
      // a derivation refresh that had not settled for every
      // chain. Derive once more before giving up: the retry
      // bumps every index again, so it can only issue newer
      // addresses, never reuse one. A second failure surfaces
      // with the network named (groupPaymentAddresses).
      let addresses: Record<string, string> | null = null;
      let lastDeriveError: Error | null = null;
      for (let attempt = 0; attempt < 2 && addresses === null; attempt++) {
        const fresh = await createFreshReceiveAddresses(pageChains);
        // A20: account or network mode switched while deriving —
        // the fresh addresses belong to the old context. Present
        // nothing and save no record under the new one.
        if (
          createContextRef.current.account !== startedAccount ||
          createContextRef.current.devnet !== startedDevnet
        ) {
          setCreateError(
            'Account or network mode changed while creating — nothing was created. Check the form and create again.',
          );
          return;
        }
        const entries: Array<{ chain: ChainId; address: string | null }> =
          pageChains.map((chain) => ({
            chain,
            address: fresh[chain] ?? null,
          }));
        if (entries.some((entry) => entry.address === null || entry.address === '')) {
          lastDeriveError = new Error('Could not make a new address. Retry.');
          continue;
        }
        try {
          addresses = groupPaymentAddresses(
            entries as Array<{ chain: ChainId; address: string }>,
            devnetEnabled,
          );
        } catch (cause) {
          lastDeriveError =
            cause instanceof Error ? cause : new Error('Invalid payment address.');
        }
      }
      if (addresses === null) {
        throw lastDeriveError ?? new Error('Could not make a new address. Retry.');
      }
      const now = Date.now();
      const paymentId = newPaymentId();
      const params: PaymentPageMultiParams = {
        id: paymentId,
        label: cleanedLabel,
        // Automatic order id: the merchant never has to invent a
        // reference. A supplied reference wins; otherwise one is
        // generated from the payment id itself.
        reference:
          cleanedReference === ''
            ? `ORD-${paymentId.replace(/[^A-Za-z0-9]/g, '').slice(0, 8).toUpperCase()}`
            : cleanedReference,
        merchantName: cleanedMerchantName === '' ? undefined : cleanedMerchantName,
        redirectUrl: redirectUrl.trim() === '' ? undefined : redirectUrl.trim(),
        supportContact:
          supportContact.trim() === '' ? undefined : supportContact.trim(),
        toleranceBps: toleranceBps > 0 ? toleranceBps : undefined,
        // Batch 1 (owner order): payment pages do not expire.
        expiresAtMs: null,
        createdAtMs: now,
        net: devnetEnabled ? 'devnet' : 'mainnet',
        priceAmount: normaliseDecimalAmountText(amount),
        priceChain: effectivePriceChain,
        priceTokenContract: effectivePriceToken?.contract,
        priceTokenDecimals: effectivePriceToken?.decimals,
        priceTokenSymbol: effectivePriceToken?.symbol,
        mode,
        chains: pageChains,
        options: mode === 'specific' ? selectedOptions : [],
        addresses,
      };
      // Signed link: payer page can prove params were not altered
      // after creation. Signing failure fails creation loudly —
      // never a silent unsigned fallback.
      const link = await signPaymentLinkForVault(
        buildMultiPaymentPageLink(window.location.origin, params),
      );
      const persisted = savePaymentPageRecord({
        id: params.id,
        chain: effectivePriceChain,
        address: addressForMultiOption(params, { chain: effectivePriceChain }) ?? '',
        amount: normaliseDecimalAmountText(amount),
        tokenContract: effectivePriceToken?.contract,
        tokenDecimals: effectivePriceToken?.decimals,
        tokenSymbol: effectivePriceToken?.symbol,
        label: params.label,
        reference: params.reference,
        merchantName: params.merchantName,
        redirectUrl: params.redirectUrl,
        supportContact: params.supportContact,
        toleranceBps: params.toleranceBps,
        expiresAtMs: params.expiresAtMs,
        createdAtMs: now,
        keyLast4,
        link,
      });
      setRecordsSessionOnly(!persisted);
      // Funds paid through this page must be visible: every chain
      // on the page is turned on when the page is created.
      pageChains.forEach((chain) => setChainEnabled?.(chain, true));
      setRecords(readPaymentPageRecords());
      setCreated({ params, link });
      setStep(3);
    } catch (cause) {
      setCreateError(
        cause instanceof Error ? cause.message : 'Could not create the payment page.',
      );
    } finally {
      creatingRef.current = false;
      setIsCreating(false);
    }
  }

  function handleCreateAnother(): void {
    setCreated(null);
    setAmount('');
    setLabel('');
    setReference('');
    // No invisible carry-over into the next order.
    setRedirectUrl('');
    setSupportContact('');
    setToleranceBps(0);
    setCreateError(null);
    setStep(2);
  }

  // Batch 4 demo purchase: one click fills the purchase exactly as a
  // merchant link would (item, price, reference auto-detected) and
  // generates the invoice + payment page end to end. Test amounts on
  // the pricing chain; nothing is sent anywhere.
  function handleDemoPurchase(): void {
    const demoChain = payableChains.includes('eth') ? 'eth' : payableChains[0];
    if (demoChain === undefined) return;
    setMode('specific');
    setSelected([tokenOptionKey(demoChain)]);
    setPriceChain(demoChain);
    setPriceToken(null);
    setAmount('0.01');
    setLabel('Demo purchase — sample item');
    setReference('DEMO-001');
    setMerchantName('Demo shop');
    setOptionsOpen(true);
    autoCreateTriedRef.current = false;
    setDemoPending(true);
  }

  // Auto-generate only when the merchant's own system asked for
  // it (auto=1, owner order 2026-12-14: automatic generation) or
  // the demo purchase was clicked. A19: a purchase link WITHOUT
  // auto=1 used to auto-create too, so any third-party link to
  // /pay/create?amount=…&redir=https://… issued a page with
  // attacker-chosen options before the merchant saw the form.
  // It now lands on the filled form ("Check them, then create");
  // the merchant's system adds auto=1 for hands-free creation.
  useEffect(() => {
    if (!demoPending && !purchase.autoCreate) return;
    if (autoCreateTriedRef.current || created !== null) return;
    if (!canCreate) {
      // Iter15: auto=1 with a missing/invalid field stayed
      // armed while the merchant fixed the form, then created
      // on the first keystroke that made it valid — a
      // one-character label, a half-typed return URL. Once
      // unlocked with an invalid form, auto disarms and the
      // merchant creates by hand. Locked still waits: auto
      // generates once the wallet is unlocked, as documented.
      if (!demoPending && vaultState === 'unlocked') {
        autoCreateTriedRef.current = true;
      }
      return;
    }
    autoCreateTriedRef.current = true;
    setDemoPending(false);
    void handleCreate();
    // handleCreate reads the settled form state; canCreate is the gate.
  }, [demoPending, purchase.autoCreate, canCreate, created, vaultState]);

  function retryKey(): void {
    // Re-run the derive effect by toggling through the vault state
    // guard: the effect only runs on vaultState, so force it with a
    // fresh derive here instead.
    if (vaultState !== 'unlocked') return;
    setRevealed(false);
    setKeyLoading(true);
    setKeyError(false);
    void (async () => {
      try {
        const issued = await deriveApiKeyForVault();
        setKeyFull(issued.key);
        setKeyCreatedAt(issued.createdAt);
        setKeyError(false);
      } catch {
        setKeyFull(null);
        setKeyCreatedAt(null);
        setKeyError(true);
      } finally {
        setKeyLoading(false);
      }
    })();
  }

  if (vaultState === 'no-vault') {
    return (
      <div className="pay-wizard space-y-4">
        <h1 className="text-2xl font-semibold text-ink">Create a payment page</h1>
        <p className="text-base leading-6 text-ink">Create a wallet first.</p>
        <div>
          {/* Deep Audit 2 (E-F16): the no-wallet state used to offer
              only an underlined text link, while every other
              no-wallet screen offers the coral Button. */}
          <Button type="button" variant="primary" asChild>
            <Link to="/create-wallet">Create wallet</Link>
          </Button>
        </div>
      </div>
    );
  }

  if (vaultState === 'locked') {
    return (
      <div className="pay-wizard space-y-4">
        <h1 className="text-2xl font-semibold text-ink">Create a payment page</h1>
        <p className="text-base leading-6 text-ink">
          Unlock to create a payment page.
        </p>
        <div>
          <Button type="button" variant="primary" asChild>
            <Link to="/lock">Unlock</Link>
          </Button>
        </div>
      </div>
    );
  }

  // Iter15: escape & in the href — raw, the snippet is invalid
  // HTML and a parameter sequence an HTML parser reads as a
  // character reference would change the link a visitor gets.
  // &amp; decodes back to the exact created link.
  const websiteSnippet =
    created === null
      ? ''
      : `<a href="${created.link.replace(/&/g, '&amp;')}">Pay with crypto</a>`;

  return (
    <div className="pay-wizard mx-auto w-full max-w-[560px] space-y-4 pb-28">
      <div>
        <h1 className="text-xl font-semibold text-ink desktop:text-2xl">
          {created !== null ? 'Payment page ready' : 'Create a payment page'}
        </h1>
      </div>

      {/* Stepper (S5's pattern): numbered circles + labels, visited
          steps clickable back. Step 3 opens only after creation. */}
      <nav aria-label="Create a payment page steps">
        <ol className="flex flex-wrap gap-1.5">
          {STEPS.map((item) => {
            const reached = item.number <= step || (item.number === 3 && created !== null);
            const current = item.number === step;
            return (
              <li key={item.number}>
                <button
                  type="button"
                  disabled={!reached}
                  aria-label={
                    reached
                      ? undefined
                      : `${item.label} — complete the earlier step first`
                  }
                  aria-current={current ? 'step' : undefined}
                  onClick={() => {
                    // Iter15: step 3 was an enabled dead button
                    // once reached — going back to check step
                    // 1/2 trapped the merchant off the ready
                    // page, and only creating a second page
                    // (new addresses) got back to a link.
                    if (item.number === 3 && created === null) return;
                    setStep(item.number as 1 | 2 | 3);
                  }}
                  className={`flex min-h-11 items-center gap-1.5 rounded-full border px-2.5 text-sm ${
                    current
                      ? 'border-ink bg-ink text-white font-semibold'
                      : 'border-ink/15 bg-white'
                  } ${reached ? 'text-ink' : 'text-muted-foreground'}`}
                >
                  <span
                    aria-hidden="true"
                    className={`flex size-5 items-center justify-center rounded-full text-xs font-bold ${
                      current ? 'bg-white text-ink' : 'bg-ink/10 text-ink'
                    }`}
                  >
                    {item.number}
                  </span>
                  <span className={current ? undefined : 'max-[480px]:sr-only'}>{item.label}</span>
                  <span className="sr-only">
                    {current ? '(current step)' : `Step ${item.number} of 3`}
                  </span>
                </button>
              </li>
            );
          })}
        </ol>
      </nav>

      {step === 1 && (
        // Deep Audit 5 (F3, D-N6): the step container tightens to
        // space-y-4 below desktop — the same mobile compaction F1
        // used on Dashboard/Assets — so step 1's Continue sits
        // closer to the fold.
        <div className="flex min-h-[calc(100dvh-300px)] flex-col space-y-6 max-desktop:space-y-4">
          {/* Deep Audit 2 (D-F5): the heading takes programmatic focus
              on step change, and on first load the browser paints the
              :focus-visible ring as a full-width box around it. The
              outline is suppressed — focus still lands here for
              screen readers and keyboard users. */}
          <h2 ref={stepHeadingRef} tabIndex={-1} className="sr-only focus:outline-none">
            Your key
          </h2>
          {/* Iter45: balanced wrap — "it private." orphaned on
              line two at 412. Wording unchanged. */}
          <p className="text-base leading-6 text-ink [text-wrap:balance]">
Identifies your pages. It cannot move funds. Keep it private.
          </p>
          {keyLoading && (
            <p className="pay-card-soft p-4 text-base text-muted-foreground">Loading…</p>
          )}
          {keyError && (
            <Alert>
              <AlertDescription>
Couldn't load your API key. You can still continue.
              </AlertDescription>
            </Alert>
          )}
          {keyError && (
            <div>
              <Button type="button" variant="secondary" onClick={retryKey}>
                Retry
              </Button>
            </div>
          )}
          {keyFull !== null && (
            <section aria-label="Your payment API key" className="pay-card-soft space-y-3 p-4" data-print-hide>
              <Label htmlFor="payment-api-key">API key</Label>
              <div className="flex items-center gap-2">
                <Input
                  id="payment-api-key"
                  readOnly
                  value={revealed ? keyFull : (keyMasked ?? '')}
                  className="min-w-0 flex-1 font-mono text-base"
                />
                <button
                  type="button"
                  aria-pressed={revealed}
                  aria-label={revealed ? 'Hide API key' : 'Show API key'}
                  title={revealed ? 'Hide API key' : 'Show API key'}
                  onClick={() => setRevealed((current) => !current)}
                  className="flex h-12 min-w-11 items-center justify-center rounded-xl border border-ink/20 bg-paper text-ink"
                >
                  {revealed ? (
                    <BawaIcon name="eye-off" className="size-5" aria-hidden="true" />
                  ) : (
                    <BawaIcon name="eye" className="size-5" aria-hidden="true" />
                  )}
                </button>
                <CopyButton value={keyFull} label="Copy API key" sensitive className="h-12" />
              </div>
              <p>
                {/* Iter40: soft pill like the wizard's other
                    secondary actions, and it says where it goes
                    — a bare underlined "Manage key" left the
                    wizard without warning. */}
                <Link to="/security" className="inline-flex min-h-11 items-center gap-1 rounded-full bg-ink/5 px-4 text-base font-semibold text-ink">
                  Manage key in Security
                  <span aria-hidden="true">›</span>
                </Link>
              </p>
            </section>
          )}
          {/* Iter35 P2-9: step 1 ended mid-viewport with dead white
              below; Continue sits at the foot of the step instead. */}
          {/* Iter40: Continue pins to the foot of the step
              (thumb reach); the old centred layout left the
              void below the button instead. */}
          <div className="mt-auto pt-2">
            <Button type="button" variant="primary" className="w-full sm:w-auto" onClick={() => setStep(2)}>
              Continue
            </Button>
          </div>
        </div>
      )}

      {step === 2 && (
        // Deep Audit 5 (F3, D-N6): same mobile compaction as step 1.
        // Fix loop 2 (2026-12-14): step 2 compacts at every width
        // (paired price fields, capped preview, tighter spacing)
        // and the Create action sticks above the mobile nav, so
        // Create is visible in an 800px viewport at 412 and 1280 —
        // it sat at 996/1100px before.
        <div className="space-y-3 pb-8">
          <h2 ref={stepHeadingRef} tabIndex={-1} className="sr-only focus:outline-none">
            Chains &amp; tokens
          </h2>
          {devnetEnabled && (
            <Alert>
              <AlertDescription>
                Devnet test funds only — never share as a real payment.
              </AlertDescription>
            </Alert>
          )}
          {modeChangeNote !== '' && (
            <Alert>
              <AlertDescription>{modeChangeNote}</AlertDescription>
            </Alert>
          )}
          {purchaseFilled && (
            <Alert>
              <AlertDescription>
                Filled from your purchase link — amount, label and reference
                auto-detected. Check them, then create.
              </AlertDescription>
            </Alert>
          )}
          <fieldset className="space-y-2">
            <legend className="font-semibold text-ink">Allowed tokens</legend>
            <div className="pay-segmented">
            <SegmentedControl
              ariaLabel="Allowed tokens"
              value={mode}
              onChange={setMode}
              options={[
                { value: 'all', label: 'All payable tokens' },
                { value: 'specific', label: 'Choose tokens' },
              ]}
            />
            </div>
            {mode === 'specific' && (
              <p className="text-sm text-muted-foreground">{selectedSummary}</p>
            )}
          </fieldset>

          {/* Deep Audit 2 (D-F16): the Price fields sit directly under the selection summary now - they used to sit below the whole 30-chain token list, ~5,000px down. */}
          {(mode === 'all' || selected.length > 0) && (
            <section aria-labelledby="pay-create-price-heading" className="space-y-2">
              <div className="flex flex-wrap items-baseline gap-x-2">
                <h3 id="pay-create-price-heading" className="font-semibold text-ink">
                  Price
                </h3>
                <p className="text-sm leading-5 text-muted-foreground">
                  Converted per token, never rounded up.
                </p>
              </div>
              <div className="grid grid-cols-2 gap-2">
              <div className="min-w-0 space-y-1">
                <Label htmlFor="payment-price-chain">Network</Label>
                <select
                  id="payment-price-chain"
                  value={effectivePriceChain}
                  onChange={(event) => {
                    setPriceChain(event.target.value as ChainId);
                    setPriceToken(null);
                  }}
                  className="h-11 w-full rounded-flat-sm border border-ink bg-paper px-3 text-base text-ink"
                >
                  {[...pricingChains]
                    .sort((a, b) =>
                      chainConfig(a).displayName.localeCompare(
                        chainConfig(b).displayName,
                        'en-GB',
                      ),
                    )
                    .map((chain) => (
                    <option key={chain} value={chain}>
                      {chainConfig(chain).displayName}
                      </option>
                    ))}
                </select>
              </div>
              <div className="min-w-0 space-y-1">
                <Label htmlFor="payment-price-token">Token</Label>
                <select
                  id="payment-price-token"
                  value={effectivePriceToken === null || effectivePriceToken === undefined ? '' : contractIdentity(effectivePriceToken.chain, effectivePriceToken.contract)}
                  onChange={(event) => {
                    const value = event.target.value;
                    if (value === '') {
                      setPriceToken(null);
                      return;
                    }
                    const token = pricingTokens.find((candidate) =>
                      sameContract(candidate.chain, candidate.contract, value),
                    );
                    setPriceToken(token ?? null);
                  }}
                  className="h-11 w-full rounded-flat-sm border border-ink bg-paper px-3 text-base text-ink"
                >
                  <option value="">
{chainConfig(effectivePriceChain).symbol} (native)
                  </option>
                  {pricingTokens.map((candidate) => (
                    <option key={contractIdentity(candidate.chain, candidate.contract)} value={contractIdentity(candidate.chain, candidate.contract)}>
                      {candidate.symbol} · {candidate.name}
                    </option>
                  ))}
                </select>
              </div>
              </div>
              <div className="grid grid-cols-2 gap-2">
              <div className="min-w-0 space-y-1">
                <Label htmlFor="payment-amount">Amount ({priceSymbol})</Label>
                <Input
                  id="payment-amount"
                  inputMode="decimal"
                  value={amount}
                  onChange={(event) => { setAmount(event.target.value); setCreateError(null); }}
                  onPaste={amountPasteHandler((value) => { setAmount(value); setCreateError(null); })}
                  placeholder="0.00"
                  height="md"
                  aria-invalid={amountError !== null}
                  aria-describedby={
                    amountError !== null
                      ? 'payment-amount-error'
                      : amountFiatText !== null
                        ? 'payment-amount-fiat'
                        : undefined
                  }
                />
                {amountFiatText !== null && (
                  <p id="payment-amount-fiat" className="text-sm text-muted-foreground">{amountFiatText}</p>
                )}
                {amountError !== null && (
                  <p id="payment-amount-error" role="alert" className="text-base text-error-text">
                    {amountError}
                  </p>
                )}
              </div>
              <div className="min-w-0 space-y-1">
                <Label htmlFor="payment-label">Label</Label>
                <Input
                  id="payment-label"
                  type="text"
                  aria-required="true"
                  value={label}
                  maxLength={PAYMENT_LABEL_MAX_LENGTH}
                  onChange={(event) => { setLabel(event.target.value); setCreateError(null); }}
                  placeholder="e.g. Invoice 42"
                  height="md"
                  aria-invalid={labelError !== null}
                  aria-describedby={labelError !== null ? 'payment-label-error' : undefined}
                />
                {labelError !== null && (
                  <p id="payment-label-error" role="alert" className="text-base text-error-text">
                    {labelError}
                  </p>
                )}
                {label.length >= PAYMENT_LABEL_MAX_LENGTH && (
                  <p className="text-sm text-muted-foreground">
                    {`Label is at the ${PAYMENT_LABEL_MAX_LENGTH}-character limit.`}
                  </p>
                )}
              </div>
              </div>
              {pricingError !== null && (
                <p role="alert" className="text-base text-error-text">
                  {pricingError}
                </p>
              )}
              {amountBaseUnits !== null && amountBaseUnits !== '0' && (
                <div className="space-y-0.5">
                  <ul className="space-y-0.5 text-sm leading-5 text-ink">
                    {previewOptions.slice(0, 3).map((option) => (
                      <li key={tokenOptionKey(option.chain, option.tokenContract)}>
                        {previewTextFor(option)} · {chainConfig(option.chain).displayName}
                      </li>
                    ))}
                  </ul>
                  {previewOptions.length > 3 && (
                    <p className="text-sm text-muted-foreground">
+{previewOptions.length - 3} more
                    </p>
                  )}
                </div>
              )}
            </section>
          )}

          {mode === 'specific' && (
            <section aria-labelledby="pay-token-list-heading" className="space-y-3">
              <h3 id="pay-token-list-heading" className="sr-only">
                Tokens
              </h3>
              <div className="space-y-1">
                <Label htmlFor="payment-token-filter" className="sr-only">
                  Find a token by ticker or name
                </Label>
                <Input
                  id="payment-token-filter"
                  type="search"
                  enterKeyHint="search"
                  value={tokenFilter}
                  onChange={(event) => setTokenFilter(event.target.value)}
                  placeholder="Find a token — e.g. USDC"
                  height="md"
                />
              </div>
              {devnetEnabled && (
                <p className="text-sm text-muted-foreground">
Devnet: native coins + your Sepolia tokens only.
                </p>
              )}
              {filter !== '' &&
                payableChains.every(
                  (chain) =>
                    !chainMatchesFilter(chain) &&
                    tokensForChain(chain).filter(tokenMatchesFilter).length === 0,
                ) && (
                  <p className="text-sm text-muted-foreground">
                    No tokens match your search.
                  </p>
                )}
              {[...payableChains].sort((a, b) => chainConfig(a).displayName.localeCompare(chainConfig(b).displayName, 'en-GB')).map((chain) => {
                const config = chainConfig(chain);
                const nativeMatches = chainMatchesFilter(chain);
                // Iter15: searching a chain name showed only its
                // native coin ("Ethereum — 1 token") and hid
                // every token on it. A chain match lists the
                // chain's tokens; a token match still filters.
                const tokens =
                  filter !== '' && nativeMatches
                    ? tokensForChain(chain)
                    : tokensForChain(chain).filter(tokenMatchesFilter);
                if (!nativeMatches && tokens.length === 0) return null;
                const nativeKey = tokenOptionKey(chain);
                // Deep Audit 2 (D U4): a group is open when it holds a
                // selection, when the filter matches inside it, or
                // when the merchant opened it — otherwise collapsed.
                const selectedOnChain = selected.filter(
                  (key) => key.split(':')[0] === chain,
                ).length;
                const expanded =
                  !collapsedChains.has(chain) &&
                  (filter !== '' || selectedOnChain > 0 || expandedChains.has(chain));
                const optionCount = tokens.length + (nativeMatches ? 1 : 0);
                return (
                  <section key={chain} aria-label={`${config.displayName} tokens`} className="scroll-mb-44 space-y-2">
                    <button
                      type="button"
                      aria-expanded={expanded}
                      aria-label={`${config.displayName} tokens${selectedOnChain > 0 ? `, ${selectedOnChain} selected` : ''}`}
                      onClick={() => {
                        if (expanded) {
                          setCollapsedChains((current) => new Set(current).add(chain));
                          setExpandedChains((current) => {
                            const next = new Set(current);
                            next.delete(chain);
                            return next;
                          });
                        } else {
                          setCollapsedChains((current) => {
                            const next = new Set(current);
                            next.delete(chain);
                            return next;
                          });
                          setExpandedChains((current) => new Set(current).add(chain));
                        }
                      }}
                      className="flex min-h-11 w-full items-center gap-2 text-left text-base font-semibold text-ink"
                    >
                      <ChainLogo chain={chain} size={24} />
                      <span className="min-w-0 flex-1 truncate">{config.displayName}</span>
                      <span className="shrink-0 text-sm font-normal text-muted-foreground">
                        {selectedOnChain > 0
                          ? `${selectedOnChain} selected`
                          : `${optionCount} token${optionCount === 1 ? '' : 's'}`}
                      </span>
                      <BawaIcon
                        name="chevron-down"
                        aria-hidden="true"
                        className={expanded ? 'size-5 shrink-0 rotate-180' : 'size-5 shrink-0'}
                      />
                    </button>
                    {expanded && (
                    <>
                    <div>
                      <button
                        type="button"
                        className="inline-flex min-h-11 items-center rounded-full bg-ink/5 px-4 text-sm font-semibold text-ink"
                        onClick={() =>
                          setSelected((current) => {
                            const keys = [
                              tokenOptionKey(chain),
                              ...tokensForChain(chain).map((candidate) =>
                                tokenOptionKey(chain, candidate.contract),
                              ),
                            ];
                            const next = new Set(current);
                            if (keys.every((key) => next.has(key))) {
                              for (const key of keys) next.delete(key);
                            } else {
                              for (const key of keys) next.add(key);
                            }
                            return [...next];
                          })
                        }
                      >
                        {selectedOnChain >= optionCount && optionCount > 0
                          ? `Clear ${config.displayName}`
                          : `Select all on ${config.displayName}`}
                      </button>
                    </div>
                    <ul className="space-y-2">
                      {nativeMatches && (
                        <li>
                          <label className="flex min-h-11 cursor-pointer items-center gap-2 rounded-flat-sm border border-ink bg-paper hover:bg-ink/[0.04] px-2 text-base text-ink">
                            <input
                              type="checkbox"
                              checked={selected.includes(nativeKey)}
                              onChange={() => toggleSelected(chain)}
                              aria-label={`${config.displayName} · ${config.symbol} · Native coin`}
                              className="size-5 shrink-0 accent-ink"
                            />
                            <span className="min-w-0 flex-1 truncate font-semibold">
                              {config.symbol} · Native coin
                            </span>
                          </label>
                        </li>
                      )}
                      {tokens.map((candidate) => {
                        const key = tokenOptionKey(chain, candidate.contract);
                        return (
                          <li key={key}>
                            <label className="flex min-h-11 cursor-pointer items-center gap-2 rounded-flat-sm border border-ink bg-paper hover:bg-ink/[0.04] px-2 text-base text-ink">
                              <input
                                type="checkbox"
                                checked={selected.includes(key)}
                                onChange={() => toggleSelected(chain, candidate.contract)}
                                aria-label={`${candidate.name} · ${candidate.symbol} · ${config.displayName}`}
                                className="size-5 shrink-0 accent-ink"
                              />
                              <TokenLogo
                                symbol={candidate.symbol}
                                size={24}
                                iconUrl={candidate.iconUrl ?? null}
                                allowSymbolLogo={isVerifiedToken(candidate)}
                              />
                              <span className="min-w-0 flex-1 truncate">
                                {candidate.name} · {candidate.symbol}
                                <span className="font-normal text-ink">
                                  {` · ${shortContract(candidate.contract)}`}
                                </span>
                              </span>
                            </label>
                          </li>
                        );
                      })}
                    </ul>
                    </>
                    )}
                  </section>
                );
              })}
              {selected.length > 0 && (
                <div>
                  <Button type="button" variant="secondary" onClick={() => setSelected([])}>
                    Clear selection
                  </Button>
                </div>
              )}
            </section>
          )}

          {/* Batch 4 merchant options (Tier 1): reference, merchant
              name, return URL, support, tolerance. All optional, all
              carried in the link; no expiry, no server, no webhook. */}
          <section aria-label="Payment options" className="space-y-2">
            <button
              type="button"
              aria-expanded={optionsOpen}
              aria-controls="pay-options-body"
              onClick={() => setOptionsOpen(!optionsOpen)}
              className="pay-disclosure flex min-h-11 w-full cursor-pointer items-center justify-between gap-3 rounded-2xl px-3 py-2 text-left text-base font-semibold text-ink"
            >
              <span>Optional details</span>
              <span aria-hidden="true">{optionsOpen ? '▾' : '▸'}</span>
            </button>
            <div id="pay-options-body" hidden={!optionsOpen} className="space-y-3 pt-1">
              <div className="space-y-1">
                <Label htmlFor="payment-reference">Reference (optional)</Label>
                <Input
                  id="payment-reference"
                  type="text"
                  value={reference}
                  maxLength={PAYMENT_REFERENCE_MAX_LENGTH}
                  onChange={(event) => { setReference(event.target.value); setCreateError(null); }}
                  placeholder="Left blank, an order id is made for you"
                  height="md"
                />
                {/* Iter64: maxLength truncated a paste
                    silently, unlike the label field. */}
                {reference.length >= PAYMENT_REFERENCE_MAX_LENGTH && (
                  <p className="text-sm text-muted-foreground">
                    {`Reference is at the ${PAYMENT_REFERENCE_MAX_LENGTH}-character limit.`}
                  </p>
                )}
              </div>
              <div className="space-y-1">
                <Label htmlFor="payment-merchant-name">Merchant name (optional)</Label>
                <Input
                  id="payment-merchant-name"
                  type="text"
                  value={merchantName}
                  maxLength={PAYMENT_MERCHANT_NAME_MAX_LENGTH}
                  onChange={(event) => { setMerchantName(event.target.value); setCreateError(null); }}
                  placeholder="Shown on the payment page and invoice"
                  height="md"
                />
                {merchantName.length >= PAYMENT_MERCHANT_NAME_MAX_LENGTH && (
                  <p className="text-sm text-muted-foreground">
                    {`Merchant name is at the ${PAYMENT_MERCHANT_NAME_MAX_LENGTH}-character limit.`}
                  </p>
                )}
              </div>
              <div className="space-y-1">
                <Label htmlFor="payment-redirect">Return URL after payment (optional)</Label>
                <Input
                  id="payment-redirect"
                  type="url"
                  value={redirectUrl}
                  onChange={(event) => { setRedirectUrl(event.target.value); setCreateError(null); }}
                  placeholder="https://your-shop.example/thanks"
                  height="md"
                  aria-invalid={redirectError !== null}
                  aria-describedby={redirectError !== null ? 'payment-redirect-error' : undefined}
                />
                {redirectError !== null && (
                  <p id="payment-redirect-error" role="alert" className="text-base text-error-text">
                    {redirectError}
                  </p>
                )}
              </div>
              <div className="space-y-1">
                <Label htmlFor="payment-support">Support contact (optional)</Label>
                <Input
                  id="payment-support"
                  type="text"
                  value={supportContact}
                  onChange={(event) => { setSupportContact(event.target.value); setCreateError(null); }}
                  placeholder="Email or https:// link"
                  height="md"
                  aria-invalid={supportError !== null}
                  aria-describedby={supportError !== null ? 'payment-support-error' : undefined}
                />
                {supportError !== null && (
                  <p id="payment-support-error" role="alert" className="text-base text-error-text">
                    {supportError}
                  </p>
                )}
              </div>
              <div className="space-y-1">
                <Label htmlFor="payment-tolerance">If the payer sends slightly less</Label>
                <select
                  id="payment-tolerance"
                  value={toleranceBps}
                  onChange={(event) => setToleranceBps(Number(event.target.value))}
                  className="h-12 w-full rounded-flat-sm border border-ink bg-paper px-4 text-base text-ink"
                >
                  {PAYMENT_TOLERANCE_OPTIONS_BPS.map((bps) => (
                    <option key={bps} value={bps}>
                      {bps === 0 ? 'Exact amount only' : `Count paid within ${bps / 100}%`}
                    </option>
                  ))}
                  {/* Iter15: a merchant system (tol=37) or a
                      restored draft can carry a tolerance that
                      is not a preset. Without its own option
                      the select displayed "Exact amount only"
                      while the link was created with tol=37. */}
                  {!PAYMENT_TOLERANCE_OPTIONS_BPS.includes(toleranceBps) && (
                    <option value={toleranceBps}>
                      {`Count paid within ${toleranceBps / 100}%`}
                    </option>
                  )}
                </select>
              </div>
            </div>
          </section>

          {/* Batch 1 (owner order 2026-12-13): the Expires-after
              control is removed entirely — payment pages and the
              API key have no expiration validity. New links carry
              no exp; already-issued links keep theirs. */}
          {!devnetEnabled &&
            (noSignChains.length > 0 ||
              signOnlyChains.length > 0 ||
              mode === 'all' ||
              selectedOptions.some(
                (option) => option.tokenContract !== undefined,
              )) && (
            <Alert className="mb-2">
              <AlertDescription>
                <span className="font-semibold">
                  Payable is not always spendable from Bawa.{' '}
                </span>
                {noSignChains.length > 0 && (
                  <>
                    No sending yet from {chainNames(noSignChains)} — moving
                    those funds needs another wallet with your recovery
                    phrase.{' '}
                  </>
                )}
                {signOnlyChains.length > 0 && (
                  <>
                    {chainNames(signOnlyChains)} can be signed offline, not
                    broadcast yet.{' '}
                  </>
                )}
                {(mode === 'all' ||
                  selectedOptions.some(
                    (option) => option.tokenContract !== undefined,
                  )) && (
                  <>
                    Token payments need the network coin on the receiving
                    address before they can be moved.
                  </>
                )}
              </AlertDescription>
            </Alert>
          )}

          {/* Fix loop 2: the action row sticks above the mobile
              bottom nav (69px, app.tsx) and at the viewport bottom
              on desktop, so Create is always visible in an 800px
              viewport (Send-review sticky pattern). The create
              error rides inside the bar so it is never below the
              fold either. */}
          <div
            data-pay-create-actions
            className="pay-card-soft sticky bottom-[69px] z-[5] flex flex-wrap items-center gap-x-2 gap-y-1 p-1.5 shadow-[0_-6px_16px_rgba(0,0,0,0.08)] desktop:bottom-0"
          >
            {createError !== null && (
              <p role="alert" className="w-full text-base text-error-text">
                {createError}
              </p>
            )}
            {!canCreate && !isCreating && createBlockedReason !== null && (
              <p role="status" className="min-w-0 flex-1 text-sm font-medium leading-5 text-ink">
                {createBlockedReason}
              </p>
            )}
            <Button type="button" variant="secondary" onClick={() => setStep(1)}>
              Back
            </Button>
            <Button
              type="button"
              variant="primary"
              disabled={!canCreate}
              onClick={() => void handleCreate()}
            >
              {isCreating ? 'Creating…' : 'Create payment page'}
            </Button>
          </div>

          {/* A002: fresh-address counters live on this device. A
              second device (or a reset) can issue an address an
              earlier unpaid link already carries; the creation
              time in each link keeps an old payment from
              completing a new invoice, and creating links from
              one device keeps addresses unique. */}
          <p className="text-sm leading-5 text-muted-foreground">
            Each link gets a fresh address from this device. Create
            payment links from one device so addresses stay unique
            across your links.
          </p>
          {/* Iter38 declutter: demo moved below the create actions —
              it sat above Allowed tokens, before the actual task. */}
          <details className="pay-card-soft px-3 py-1">
            <summary className="flex min-h-11 cursor-pointer items-center text-sm font-semibold text-ink">
              Try a demo purchase instead
            </summary>
            <div className="flex flex-wrap items-center gap-x-3 gap-y-2 pb-2.5">
              <p className="min-w-0 flex-1 text-sm leading-5 text-ink">
                Sample item — 0.01 {chainConfig(payableChains.includes('eth') ? 'eth' : (payableChains[0] ?? 'eth')).symbol},
                invoice + page in one click.
              </p>
              <Button type="button" variant="secondary" onClick={handleDemoPurchase}>
                Buy demo item
              </Button>
            </div>
          </details>
          <RecentPaymentPages records={records} sessionOnly={recordsSessionOnly} onChange={() => setRecords(readPaymentPageRecords())} />
        </div>
      )}

      {step === 3 && created !== null && (
        // Deep Audit 5 (F3, D-N6): same mobile compaction as step 1.
        <div className="space-y-6 pb-24 max-desktop:space-y-4">
          <h2
            id="payment-ready-heading"
            ref={stepHeadingRef}
            tabIndex={-1}
            className="sr-only focus:outline-none"
          >
            Embed &amp; share
          </h2>
          {created.params.net === 'devnet' && (
            <Alert>
              <AlertDescription>
                Devnet test funds only — never share as a real payment.
              </AlertDescription>
            </Alert>
          )}
          {modeChangeNote !== '' && (
            <Alert>
              <AlertDescription>{modeChangeNote}</AlertDescription>
            </Alert>
          )}
          <section aria-label="Payment link" className="pay-card space-y-3 p-5">
            <Label htmlFor="payment-page-link">Payment link</Label>
            <div className="flex items-center gap-2">
              <Input
                id="payment-page-link"
                readOnly
                value={created.link}
                className="min-w-0 flex-1 font-mono text-base"
              />
              <CopyButton value={created.link} label="Copy payment link" className="h-12" />
            </div>
            <PaymentQr link={created.link} />
            <p>
              <a
                href={created.link}
                target="_blank"
                rel="noreferrer"
                className="pay-disclosure inline-flex min-h-11 items-center rounded-full bg-ink/5 px-4 text-base font-semibold text-ink"
              >
                Open payment page
              {/* Iter65: a new-tab link did not say so. */}
              <span className="sr-only"> (opens in a new tab)</span>
              </a>
            </p>
            {/* Iter43: token scope + expiry merged into the link
                card as one muted line — iter42 left it as a lone
                one-line card between link and invoice. The invoice
                still repeats label/amount/reference, so only scope
                (which the invoice network row alone would misstate
                for an all-tokens page) is kept, here. */}
            {/* Iter44: balanced wrap — "expiry" orphaned alone
                on the second line at 412. Iter45: secondary size
                — at text-base this muted scope line wrapped to
                two lines and outranked the 14px invoice rows;
                at text-sm it is one line at 412. */}
            <p className="text-sm text-muted-foreground [text-wrap:balance]">
              {created.params.mode === 'all'
                ? `All payable tokens on ${created.params.chains.length} network${created.params.chains.length === 1 ? '' : 's'}`
                : `${created.params.options.length} token${created.params.options.length === 1 ? '' : 's'} on ${created.params.chains.length} network${created.params.chains.length === 1 ? '' : 's'}`}{' '}
              · No expiry
            </p>
          </section>
          <InvoiceCard
            invoice={buildPaymentInvoice({
              id: created.params.id,
              label: created.params.label,
              reference: created.params.reference,
              merchantName: created.params.merchantName,
              amountDueText: `${created.params.priceAmount} ${multiPriceSymbol(created.params)}`,
              networkName: chainConfig(created.params.priceChain).displayName,
              address:
                addressForMultiOption(created.params, {
                  chain: created.params.priceChain,
                }) ?? null,
              status: 'pending',
              devnet: created.params.net === 'devnet',
              createdAtMs: created.params.createdAtMs,
              paymentLink: created.link,
            })}
          />
          <section aria-label="Embed on your website" className="pay-card-soft space-y-3 p-2">
            {/* Deep Audit 5 (F3, D-N6): starts collapsed — the snippet
                is secondary to the link + QR above, and keeping it
                open pushed step 3 to 2.58 viewports. The F2 Send
                fee-toggle pattern; the content stays mounted inside. */}
            <button
              type="button"
              aria-expanded={embedOpen}
              aria-controls="pay-embed-body"
              onClick={() => setEmbedOpen(!embedOpen)}
              className="pay-disclosure flex min-h-11 w-full cursor-pointer items-center justify-between gap-3 rounded-2xl px-3 py-2 text-left text-base font-semibold text-ink"
            >
              <span>Embed on your website</span>
              <span aria-hidden="true">{embedOpen ? '▾' : '▸'}</span>
            </button>
            <div id="pay-embed-body" hidden={!embedOpen} className="space-y-3 pt-1">
              <div className="space-y-1">
                <Label htmlFor="payment-website-snippet" className="sr-only">Website snippet</Label>
                <textarea
                  id="payment-website-snippet"
                  readOnly
                  autoComplete="off"
                  spellCheck={false}
                  autoCapitalize="off"
                  autoCorrect="off"
                  rows={5}
                  value={websiteSnippet}
                  className="w-full rounded-flat-sm border border-ink bg-paper px-3 py-2 font-mono text-base text-ink"
                />
              </div>
              <div>
                <CopyButton value={websiteSnippet} label="Copy website snippet" />
              </div>
            </div>
          </section>
          <section aria-label="Share with a bot" className="pay-card-soft space-y-3 p-2">
            {/* Deep Audit 5 (F3, D-N6): same as Embed above. */}
            <button
              type="button"
              aria-expanded={botOpen}
              aria-controls="pay-bot-body"
              onClick={() => setBotOpen(!botOpen)}
              className="pay-disclosure flex min-h-11 w-full cursor-pointer items-center justify-between gap-3 rounded-2xl px-3 py-2 text-left text-base font-semibold text-ink"
            >
              <span>Share with a bot</span>
              <span aria-hidden="true">{botOpen ? '▾' : '▸'}</span>
            </button>
            <div id="pay-bot-body" hidden={!botOpen} className="space-y-3 px-3 pb-2 pt-1">
              <p className="text-sm leading-5 text-muted-foreground">
                Copy the payment link and send it from your bot. The
                payer opens it and pays — no account needed.
              </p>
              <div>
                <CopyButton value={created.link} label="Copy link for a bot" />
              </div>
            </div>
          </section>
          {keyMasked !== null && keyFull !== null && (
            <section aria-label="Your payment API key" className="pay-card-soft space-y-1 p-2" data-print-hide>
              {/* Deep Audit 5 (F3, D-N6): same as Embed above. */}
              <button
                type="button"
                aria-expanded={step3KeyOpen}
                aria-controls="pay-step3-key-body"
                onClick={() => setStep3KeyOpen(!step3KeyOpen)}
                className="pay-disclosure flex min-h-11 w-full cursor-pointer items-center justify-between gap-3 rounded-2xl px-3 py-2 text-left text-base font-semibold text-ink"
              >
                <span>Your payment API key</span>
                <span aria-hidden="true">{step3KeyOpen ? '▾' : '▸'}</span>
              </button>
              <div id="pay-step3-key-body" hidden={!step3KeyOpen} className="space-y-1 pt-1">
                <p className="text-base text-ink">
                  <code className="font-mono text-sm">{keyMasked}</code>{' '}
                  <CopyButton value={keyFull} label="Copy API key" sensitive />
                </p>
                <p className="text-sm text-muted-foreground">
                  Keep private — it cannot move funds.
                </p>
              </div>
            </section>
          )}
          <div>
            <Button type="button" variant="secondary" onClick={handleCreateAnother}>
              Create another
            </Button>
          </div>
          <RecentPaymentPages records={records} sessionOnly={recordsSessionOnly} onChange={() => setRecords(readPaymentPageRecords())} />
        </div>
      )}
    </div>
  );
}

function RecentPaymentPages({
  records,
  sessionOnly,
  onChange,
}: {
  records: PaymentPageRecord[];
  sessionOnly: boolean;
  onChange: () => void;
}) {
  const [clearArmed, setClearArmed] = useState(false);
  // Iter16: announce disarming too (see address book).
  const [armNote, setArmNote] = useState('');
  // Launch-loop-again iter14: an armed two-tap confirm disarms on
  // Escape and after 8 s, like the devnet pill — a stray later tap
  // must never complete a destructive action armed minutes ago.
  useArmedDisarm(clearArmed, () => {
    setClearArmed(false);
    setArmNote('Clear all cancelled.');
  });
  const recent = records.slice(0, 5);
  // Iter15: Remove/Clear unmount the focused button (Clear
  // unmounts the whole section), dropping keyboard focus to
  // the body. Land on the Recent heading, or the page heading
  // when the section is gone.
  const focusAfterChange = (): void => {
    window.setTimeout(() => {
      const heading = document.getElementById('pay-recent-heading');
      if (heading !== null) {
        heading.focus();
        return;
      }
      const pageHeading = document.querySelector('h1');
      if (pageHeading !== null) {
        pageHeading.tabIndex = -1;
        pageHeading.focus();
      }
    }, 0);
  };
  if (recent.length === 0) return null;
  const now = Date.now();
  return (
    <section aria-labelledby="pay-recent-heading" className="space-y-3">
      <div className="flex items-center justify-between gap-3">
        <h2
          id="pay-recent-heading"
          tabIndex={-1}
          className="font-semibold text-ink focus:outline-none"
        >
          Recent payment links
        </h2>
        <button
          type="button"
          id="payment-clear-all"
          className="min-h-11 text-sm font-semibold text-ink underline underline-offset-4"
          onClick={(event) => {
            // Iter75: a double-tap must not confirm the clear
            // its first tap armed (see double-tap).
            if (clearArmed && isDoubleTap(event)) return;
            if (!clearArmed) { setArmNote(''); setClearArmed(true); return; }
            clearPaymentPageRecords();
            setClearArmed(false);
            setArmNote('');
            onChange();
            focusAfterChange();
          }}
        >
          {clearArmed ? 'Confirm clear' : 'Clear all'}
        </button>
        {clearArmed && (
          <button
            type="button"
            className="min-h-11 text-sm font-semibold text-ink underline underline-offset-4"
            onClick={() => {
              setClearArmed(false);
              setArmNote('Clear all cancelled.');
              // Iter15: Keep unmounts; return focus.
              document.getElementById('payment-clear-all')?.focus();
            }}
          >
            Keep
          </button>
        )}
        {/* Launch-loop-again iter15: announce the armed clear. */}
        <span role="status" className="sr-only">
          {clearArmed
            ? 'Clear all armed. Confirm clear, or Keep to cancel.'
            : armNote}
        </span>
      </div>
      <p className="text-sm text-muted-foreground">
        {sessionOnly
          ? 'Not saved on this device — storage is full or blocked. These links are kept for this session only and will disappear on reload. Copy any link you need. Removing one here does not switch the link off — it still works.'
          : 'Removing one here does not switch the link off. Newest 20 kept, 5 shown.'}
      </p>
      {records.length > recent.length && (
        <p className="text-sm text-muted-foreground">
          {/* 1B-F37: the list caps at five — state the cap and the
              total instead of cutting older pages off silently.
              There is no all-pages screen to link to, so the note
              names the cap rather than promising one. */}
          {recent.length} of {records.length}
        </p>
      )}
      <ul className="space-y-2">
        {recent.map((record) => {
          const link =
            record.link ?? buildPaymentPageLink(window.location.origin, record);
          const state = paymentPageExpiryState(record, now);
          const recordConfig = chainConfig(record.chain);
          return (
            <li
              key={record.id}
              className="space-y-1 rounded-flat-sm border border-ink bg-paper p-3"
            >
              <p className="text-base font-semibold text-ink [overflow-wrap:anywhere]">{record.label}</p>
              <p className="text-sm text-muted-foreground">
                {record.amount} {paymentSymbol(record)} ·{' '}
                {recordConfig.displayName} ·{' '}
                {state === 'expired'
                  ? 'Expired'
                  : record.expiresAtMs === null
                    ? 'Link active · no expiry'
                    : Number.isFinite(record.expiresAtMs) &&
                        !Number.isNaN(new Date(record.expiresAtMs).getTime())
                      ? `Active until ${formatDateTime(record.expiresAtMs)}`
                      : 'Active · Expiry unknown'}
              </p>
              <div className="flex items-center gap-2">
                <a
                  href={link}
                  target="_blank"
                  rel="noreferrer"
                  aria-label={`Open ${record.label} payment page (opens in a new tab)`}
                  className="inline-flex min-h-11 items-center rounded-full bg-ink/5 px-4 text-base font-semibold text-ink"
                >
                  Open
                </a>
                <CopyButton value={link} label={`Copy link for ${record.label}`} />
                <button
                  type="button"
                  aria-label={`Remove ${record.label} from this device. The link still works.`}
                  className="inline-flex min-h-11 items-center rounded-full bg-ink/5 px-4 text-sm font-semibold text-ink"
                  onClick={() => {
                    removePaymentPageRecord(record.id);
                    onChange();
                    focusAfterChange();
                  }}
                >
                  Remove from device
                </button>
              </div>
            </li>
          );
        })}
      </ul>
    </section>
  );
}

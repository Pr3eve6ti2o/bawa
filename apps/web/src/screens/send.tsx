// Send screen (Phase 4, assembled hands-on from Sol p1/p2/p3/p5 + probes).
// Stepped flow (Round 2, item 8): chain → token → address + amount in
// one place → review → send → result. Each step fits the
// viewport without scrolling to reach the next control: the chain step
// is chips only, the token step lists one chain's assets, and the
// recipient and amount share one step. Send-flow fix (owner order
// 2026-11-29): one tap sends — the review's Send button signs offline
// with the vault key and broadcasts in the same tap. There is no
// signed-not-sent step and no second confirmation.
// TEMPORARY devnet mode (owner order 2026-11-22): when devnet is on,
// the signed transaction broadcasts to the test network via
// broadcastSignedDevnet instead of mainnet.
import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router';
import { amountPasteHandler } from './amount-paste';
import {
  clearPendingInput,
  extractSharedPayload,
  PENDING_INPUT_EVENT,
  readPendingInput,
  savePendingInput,
} from './pending-input';
import { useWakeLock } from './use-wake-lock';
import { AddressIdenticon } from '../ui/components/address-identicon';
import { Button } from '../ui/components/button';
import { copyTextToClipboard } from '../ui/components/copy-text';
import { ScanIcon } from '../ui/components/icons';
import { Label } from '../ui/components/label';
import { PageHeader } from '../ui/components/patterns';
import {
  ensureAdapters,
  ensureDevnetAdapters,
  humanReasonMessage,
  useWallet,
} from '../state/wallet-context';
import { chainConfig, SUPPORTED_CHAINS } from '../wallet/chains';
import { filterAllowedChains } from '../wallet/template';
import { useBeforeUnloadGuard } from './use-beforeunload-guard';
import { readAddressBook, shortAddress } from '../wallet/address-book';
import {
  buildKnownAddresses,
  dismissLookalike,
  findPoisoningDust,
  labelAfterYour,
  lookalikeFamily,
  looksLikeAddress,
  readDismissedLookalikes,
  recogniseAddress,
} from '../wallet/lookalike';
import { isUnknownBroadcastOutcome } from '../wallet/broadcast-outcome';
import { SIGNING_CHAINS, isEvmTxChain } from '../engine/watch-only-families';
import {
  DEVNET_BROADCAST_CHAINS,
  DEVNET_CHAIN_CONFIGS,
  devnetChainConfigOrUndefined,
  isDevnetBroadcastChain,
} from '../wallet/devnet-endpoints';
import { unverifiedPathsEnabled } from '../wallet/unverified-paths';
import { CHAIN_DECIMALS, decimalToBaseUnits, formatNativeWithSymbol } from '../wallet/chain-amount-format';
import { fiatMinorUnitsForUsdPrice, formatFeePreview, formatFiatUSD } from '../wallet/money';
import { describeFeeEstimate, buildFeeBreakdown } from '../wallet/fee-display';
import { isEnsName, resolveEnsName } from '../wallet/ens';
import {
  deriveFeeTiers,
  deriveUtxoFeeTiers,
  formatGwei,
  maxSendReserveWei,
  type FeeTier,
  type FeeTierBase,
  type FeeTierId,
  type FeeTierSelection,
  type UtxoFeeTier,
} from '../wallet/fee-tiers';
import type { UtxoFeeTierData } from '../wallet/adapters/types';
import {
  isFreshQuote,
  usePrices,
  type PriceEntry,
} from '../wallet/prices';
import { useTokenPrices } from '../wallet/token-prices';
import { usePriceFeedAutoRefresh } from './use-live-prices';
import {
  clearPendingSendLink,
  parseBawaSendLink,
  parsePaymentUri,
  readPendingSendLink,
  savePendingSendLink,
  type BawaSendLinkParams,
} from '../wallet/payment-links';
import {
  DEFAULT_TOKENS,
  isVerifiedToken,
  orderAssetsByBalance,
  tokenKey,
  tokenKeyOf,
  tokenSlug,
  tokenStandardFor,
  type TokenRecord,
} from '../wallet/tokens';
import { sameContract } from '../wallet/identity';
import {
  validateRecipient,
  previewSendAmount,
  simulateSend,
  signEvmOffline,
  signBtcOffline,
  signTrxOffline,
  signTonOffline,
  signSolOffline,
  broadcastSigned,
  broadcastSignedDevnet,
  buildErc20TransferData,
  ERC20_GAS_LIMIT,
  estimateTokenSendFee,
  previewTokenSendAmount,
  signEvmTokenOffline,
  signJettonOffline,
  signSplOffline,
  signTrc20Offline,
  simulateTokenSend,
  type MainnetBroadcastResult,
  type SendFailure,
  type SendPreview,
  type TokenSendPreview,
} from '../wallet/send';
import { getLatestBlockHeader } from '../wallet/adapters/trx';
import { fetchSolanaAccountExists } from '../wallet/adapters/sol';
import {
  deriveAssociatedTokenAddress,
  fetchJettonWalletAddress,
  fetchTokenBalance,
} from '../wallet/adapters/token-balances';
import type { AdapterResult } from '../wallet/adapters/types';
import type { BalanceState } from '../wallet/balance-state';
import { getAdapterForMode } from '../wallet/adapters';
import { isOpStackChainId } from '../wallet/adapters/evm';
import {
  recordPendingBroadcast,
  recordPendingBroadcastDevnet,
} from '../state/pending-broadcasts';
import {
  beginTxLifecycleToast,
  type TxLifecycleHandle,
} from '../wallet/tx-lifecycle-toast';
import { toast } from '../ui/components/toast';
import { displayAccountName } from '../wallet/account-names';
import { getSessionPassphrase, withMnemonicAsync } from '../wallet/vault';
import { QrScanner } from '../wallet/qr-scanner';
import { SendReview } from './send-review';
import { runSendSimulation } from '../wallet/run-send-simulation';
import type { TxSimulationResult } from '../wallet/tx-simulation';
import {
  createTransactionIntent,
  type SigningIntent,
} from '../wallet/signing-intent';
import { normalizeEvmAddress } from '../wallet/adapters/evm';
import {
  ChainSearchSelect,
  readLastUsedChain,
  recordLastUsedChain,
  SEND_RECENT_CHAINS_KEY,
} from './chain-search-select';
import type { ClearSigningInput } from '../wallet/clear-signing';
import {
  describeRecipientDetection,
  findVerifiedNamesake,
  isSameAddress,
} from '../wallet/address-detection';
import { ChainLogo, TokenLogo } from './token-logo';
import { TokenPickerRow } from './token-picker-row';
import type { SendApprovalStage } from './send-approval';
import type { ChainId } from '../engine/boundary';
import { draftStampMatches } from './draft-stamp';

// Chains with offline signing today (wallet/send.ts). Lane 80-APP
// (2026-11-24): all sixty-five EVM-transaction chains join — the general
// EVM signer covers each with its own chain id and key — alongside
// BTC, TRX and TON. Solana joined in the expansion (Lane SOL):
// native SOL and SPL transfers are signed with @solana/web3.js from
// the derived ed25519 keypair (the Wallet Core Solana signer cannot
// produce a valid wire transaction — see wallet/send.ts).
// SIGNING_CHAINS gates NATIVE sends only. Token sends are gated
// separately, on tokenStandardFor(chain): every chain with a token
// standard (all 65 EVM-transaction chains, TRON, TON, Solana) signs token
// transfers offline. (C-8: 65 is the EVM-transaction chain count; 63 is the
// count sharing the default derivation path, EVM_PATH in
// wallet/chains.ts — the two numbers count different things.)
// Chains with no token standard (27 of them, including BTC, LTC and DOGE)
// cannot send tokens at all. Filecoin, the non-EVM expanded chains,
// LTC and DOGE have no native send: the screen says so honestly
// instead of offering one.
// SIGNING_CHAINS lives in engine/watch-only-families.ts so the
// asset detail and this screen gate Send on the same set.

type Step = 'chain' | 'token' | 'details' | 'review' | 'result';

type SignState =
  | { status: 'idle' }
  | { status: 'signing' }
  | {
      status: 'signed';
      txHash: string;
      payload: string;
      payloadLabel: string;
    }
  | { status: 'error'; reason: string };

// TEMPORARY devnet mode: the outcome of the test-network broadcast after
// signing. Mainnet never reaches these states.
type DevnetBroadcastState =
  | { status: 'idle' }
  | { status: 'broadcasting' }
  | { status: 'submitted'; txHash: string; explorerUrl: string }
  | { status: 'error'; reason: string };

// Send-fix Lane D (owner order 2026-11-29): the outcome of the mainnet
// broadcast after the user taps Send on the review step. 'error'
// splits in two: a clear refusal (the network rejected the transaction
// before it could land — nothing was sent, so the retry re-runs the
// whole send with live fees) and an unknown outcome (the
// acknowledgement was lost — the transaction may have landed, so there
// is no retry, only the network check). 'unsupported' is a chain whose
// adapter cannot broadcast yet.
type MainnetBroadcastState =
  | { status: 'idle' }
  | { status: 'broadcasting' }
  | { status: 'submitted'; txHash: string; explorerUrl: string | null }
  | { status: 'error'; reason: string; unknownOutcome: boolean }
  | { status: 'unsupported'; reason: string };

// Field-by-field link equality: the sync effect below re-runs when
// state changes, and must not re-set state with a fresh-but-equal
// object (that would loop).
function sameLink(
  a: BawaSendLinkParams | null,
  b: BawaSendLinkParams | null,
): boolean {
  if (a === null || b === null) return a === b;
  return (
    a.chain === b.chain &&
    a.to === b.to &&
    a.amount === b.amount &&
    a.token === b.token
  );
}

/**
 * Shared signed-transaction result for the per-chain signing branches
 * (ETH, BTC, TRON, TON): the hash, the signed payload and its label
 * differ per chain, the envelope does not.
 */
function signedTxResult(
  txHash: string,
  payload: string,
  payloadLabel: string,
): { ok: true; txHash: string; payload: string; payloadLabel: string } {
  return { ok: true as const, txHash, payload, payloadLabel };
}

// Launch-loop-again iter9: the typed recipient and amount
// survive in-app navigation away and back (sessionStorage only,
// dies with the tab, cleared while locked). They used to be
// silently discarded.
const SEND_DRAFT_KEY = 'bawa:send-draft';
function readSendDraft(): {
  recipient: string;
  amount: string;
  devnet?: unknown;
  account?: unknown;
} {
  try {
    const raw = sessionStorage.getItem(SEND_DRAFT_KEY);
    // Iter48: bound the raw draft before parsing it.
    if (raw === null || raw.length > 4_096) return { recipient: '', amount: '' };
    const parsed = JSON.parse(raw) as Partial<{
      recipient: string;
      amount: string;
      devnet: unknown;
      account: unknown;
    }>;
    // Iter43: bound restored draft lengths like the other
    // session drafts — a million-character recipient or
    // amount must not be restored whole.
    return {
      recipient:
        typeof parsed.recipient === 'string' && parsed.recipient.length <= 256
          ? parsed.recipient
          : '',
      amount:
        typeof parsed.amount === 'string' && parsed.amount.length <= 100
          ? parsed.amount
          : '',
      devnet: parsed.devnet,
      account: parsed.account,
    };
  } catch {
    return { recipient: '', amount: '' };
  }
}

export function SendScreen() {
  const { vaultState, vaultAddresses, vaultAccount, vaultAccounts: vaultAccountsRaw, vaultAccountNames: vaultAccountNamesRaw, selectVaultAccount, balances, selectedChain, customTokens, tokenBalances, tokenBalancesSettled: tokenBalancesSettledRaw, devnetEnabled, refreshBalances, refreshTokenBalances, history, discoveredReceiveAddresses: discoveredReceiveAddressesRaw, receiveIndexForAddress: receiveIndexForAddressRaw, xpubs: xpubsRaw, setChainEnabled, enabledChains } = useWallet();
  // Deep Audit 3 (B-N3): older mocked contexts may not provide the
  // token-pass settled flag; default to unsettled (loading), never
  // to a zero balance.
  const tokenBalancesSettled = tokenBalancesSettledRaw ?? false;
  // Deep Audit 2 (U-SEND-WO): the watch-only signal for the empty
  // state below — a watched wallet IS a wallet, so "No wallet yet"
  // is false when one exists. Older mocked contexts may not provide
  // xpubs; default to none.
  const hasWatchOnly = Object.values(xpubsRaw ?? {}).some(
    (wallet) => wallet !== null,
  );
  // W-03: older mocked contexts may not provide the discovery fields;
  // default them so the screen still renders (the account fields above
  // do the same). In production the provider always supplies them.
  const discoveredReceiveAddresses = discoveredReceiveAddressesRaw ?? {};
  const receiveIndexForAddress = receiveIndexForAddressRaw ?? ((): number | null => 0);
  const [searchParams, setSearchParams] = useSearchParams();
  const navigate = useNavigate();
  // Older mocked contexts may not provide the account fields; default
  // them so the screen still renders (wallet-management.tsx does the
  // same). In production the provider always supplies them.
  const vaultAccounts = vaultAccountsRaw ?? [];
  const vaultAccountNames = vaultAccountNamesRaw ?? {};
  // Pending deep link (UI/UX round 2, deep-link fix): the payment the
  // link that opened this screen asked for. Starts from the URL; the
  // sync effect below resumes a stored one when the URL has none (the
  // user came back from creating, importing or unlocking a wallet).
  const [pendingLink, setPendingLink] = useState<BawaSendLinkParams | null>(() =>
    parseBawaSendLink(`?${searchParams.toString()}`),
  );
  // The vault account chosen for this link. Null until the chooser is
  // resolved (or the link needs none — a single account applies at
  // once). Kept in state, not a ref, so choosing re-renders.
  const [chosenAccount, setChosenAccount] = useState<number | null>(null);
  const [switchingAccount, setSwitchingAccount] = useState(false);
  const [chooserError, setChooserError] = useState<string | null>(null);
  // Devnet mode: only the four E1-covered broadcast chains can send
  // (exception E1, expires 2027-02-20). The other 52 devnet chains
  // have test networks and live balances, but no broadcast cover, and
  // offering one used to crash the details step (devnetChainConfig
  // throws for chains without a config). Mainnet offers all chains.
  // chainsWithWallet follows the same list, so the starting chain is
  // always a devnet chain in devnet mode.
  const offeredChains: readonly ChainId[] = filterAllowedChains(
    devnetEnabled ? DEVNET_BROADCAST_CHAINS : SUPPORTED_CHAINS,
  );
  const chainsWithWallet: ChainId[] = offeredChains.filter(
    (chain) => (vaultAddresses[chain] ?? []).length > 0,
  );
  // Full asset list (token gaps, item 4): the selected chain's native
  // coin plus its tokens. Moved up: the asset shortcut below resolves
  // its token against this list before the initial chain is picked.
  const allTokens = [...DEFAULT_TOKENS, ...(customTokens ?? [])];
  // Lane P2-C (F7/F8): the asset-detail shortcut — /send?chain=&token=
  // — pre-selects the asset and lands on the amount form (details).
  // The token is the detail route's slug (tokenSlug: symbol for a
  // default token, contract for a user-added one) or a contract
  // address; an unknown slug is ignored, never an error — the chain
  // still pre-selects and the native coin is the fallback. A Bawa
  // payment link (?chain=&to=...) still wins: it carries a recipient,
  // so pendingLink !== null keeps the chain step and the link apply
  // effect owns the prefill (it resolves the same token the same way).
  const assetChainParam = searchParams.get('chain');
  const assetChain: ChainId | null =
    assetChainParam !== null &&
    assetChainParam.length <= 32 &&
    (offeredChains as readonly string[]).includes(assetChainParam)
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
  // The asset prefill came from this screen's own URL. A manual
  // chain/token change abandons it: the params leave the URL, or a
  // later mount would resurrect the prefilled asset (the deep-link
  // pattern in selectChain/selectToken below).
  const assetPrefillRef = useRef(assetChain !== null);
  // P1 (Lane S1): the starting chain is the last-used chain — the
  // shared last-used pick the picker records on every selection,
  // then the wallet-context selection (the asset-detail shortcut and
  // Receive both set it), then the first chain with a wallet. The
  // asset shortcut's chain leads them all: the user tapped Send on
  // that asset's detail, so that asset is the starting point — even
  // when it has no wallet here, in which case the chain step shows
  // it with the honest no-wallet note instead of silently opening
  // another chain's amount form.
  const lastUsedChain = readLastUsedChain(offeredChains);
  const initialChain: ChainId =
    assetChain !== null
      ? assetChain
      : lastUsedChain !== null && chainsWithWallet.includes(lastUsedChain)
        ? lastUsedChain
        : chainsWithWallet.includes(selectedChain)
          ? selectedChain
          : // Deep Audit 2 (B-F3): a fresh wallet's headline address
            // is Ethereum, but the chain list starts with Bitcoin —
            // Send opened on BTC without ever showing a chain
            // choice. Ethereum leads when no last-used chain exists —
            // mainnet only; in devnet mode the first chain with a
            // wallet is the devnet fallback (see the devnet test).
            !devnetEnabled && chainsWithWallet.includes('eth')
            ? 'eth'
            : (chainsWithWallet[0] ?? 'eth');
  const [chain, setChain] = useState<ChainId>(initialChain);
  // P1 (Lane S1): the common case needs no chain step — when the
  // starting chain has a wallet, Send opens straight on the amount
  // form (details) with the native coin selected, so the flow is
  // Send, type, Review (2 taps). A pending link, or a starting chain
  // with no wallet, keeps the chain step; the link apply effect and
  // the no-wallet gate still own those cases.
  const initialStep: Step =
    pendingLink === null && chainsWithWallet.includes(initialChain)
      ? 'details'
      : 'chain';
  const [step, setStep] = useState<Step>(initialStep);
  // The step the flow entered on: the entry banner ("One tap sends
  // it...", or the devnet variant) shows once, at entry, whichever
  // step that is.
  const [entryStep] = useState<Step>(initialStep);
  // Iter27: the draft is read once, with its mode/account stamp.
  const [initialSendDraft] = useState(() =>
    vaultState === 'locked'
      ? { recipient: '', amount: '' }
      : readSendDraft(),
  );
  const sendAccountIndex = vaultAccount?.account ?? null;
  const sendDraftCleared =
    initialSendDraft.amount.trim() !== '' &&
    !draftStampMatches(initialSendDraft, devnetEnabled, sendAccountIndex);
  const [recipient, setRecipient] = useState(initialSendDraft.recipient);
  const [recipientError, setRecipientError] = useState<string | null>(null);
  // P2-A, M1: ENS resolution for the recipient field. `resolvedRecipient`
  // is the address a `.eth` name resolved to; the send always uses
  // `effectiveRecipient` below, never the raw name. `ensName` is the
  // name that resolved, shown next to the shortened address.
  const [resolvedRecipient, setResolvedRecipient] = useState<string | null>(null);
  const [ensStatus, setEnsStatus] = useState<'idle' | 'resolving' | 'resolved' | 'invalid'>('idle');
  const [ensName, setEnsName] = useState('');
  const effectiveRecipient =
    ensStatus === 'resolved' && resolvedRecipient !== null
      ? resolvedRecipient
      : recipient;
  // Address book (UX-major Lane 5): entries saved on the Address book
  // screen, read once here; picking one fills the recipient below.
  const [bookEntries] = useState(() => readAddressBook());
  const bookForChain = bookEntries.filter((entry) => entry.chain === chain);
  // Survey Lane 2 (Kenning, MIT — see wallet/lookalike.ts):
  // address-poisoning defence. The recipient is recognised against
  // the user's known addresses — own wallets, the address book,
  // history counterparties — plus Kenning's built-in public labels.
  // A lookalike (same start and end as a known address, different
  // middle) is flagged BEFORE the send, with the full-address diff
  // and the poisoning-dust check from the loaded history. Trusted
  // exact matches (own/book/public) win over lookalike detection; a
  // history exact match does not (P1.2 — dust plants it there). An
  // address the user
  // marked "This is mine" is remembered locally. `history` may be
  // absent in older mocked contexts (send.test.tsx) — the optional
  // chain below keeps those renders working with an empty history.
  const family = lookalikeFamily(chain);
  const [dismissedLookalikes, setDismissedLookalikes] = useState<ReadonlySet<string>>(() =>
    readDismissedLookalikes(),
  );
  // One-send acknowledgement: the exact recipient string the user
  // confirmed with "I checked — continue anyway". It resets whenever
  // the recipient or the chain changes (see the effect below), so an
  // acknowledgement never carries over to a different address.
  const [lookalikeAcknowledged, setLookalikeAcknowledged] = useState('');
  const knownAddresses = useMemo(
    () =>
      buildKnownAddresses(
        vaultAddresses[chain] ?? [],
        bookForChain.map((entry) => ({ address: entry.address, label: entry.label })),
        (history?.[chain]?.txs ?? [])
          .map((tx) => tx.counterparty)
          .filter((address): address is string => address !== null),
        family,
        dismissedLookalikes,
      ),
    [vaultAddresses, chain, bookForChain, history, family, dismissedLookalikes],
  );
  const recognition = useMemo(
    () => recogniseAddress(effectiveRecipient, knownAddresses, family),
    [effectiveRecipient, knownAddresses, family],
  );
  const poisoningDust = useMemo(
    () =>
      recognition.state === 'lookalike'
        ? findPoisoningDust(
            effectiveRecipient,
            knownAddresses,
            history?.[chain]?.txs ?? [],
            (vaultAddresses[chain] ?? [])[0] ?? '',
            CHAIN_DECIMALS[chain],
            family,
          )
        : {},
    [recognition.state, effectiveRecipient, knownAddresses, history, chain, vaultAddresses, family],
  );
  useEffect(() => {
    setLookalikeAcknowledged('');
  }, [effectiveRecipient, chain]);
  // Lane J: the dashboard Scan tile links to /send?scan=1, so the
  // scanner opens on arrival. Unknown params are ignored by
  // parseBawaSendLink, so ?scan=1 alone never becomes a send link.
  const [showScanner, setShowScanner] = useState(
    () => searchParams.get('scan') === '1',
  );
  // Deep Audit 5 (F2): whether the fee-speed choice is open. Closed
  // by default — the toggle names the current tier, so the closed
  // state still says what the fee line uses. The Swap slippage
  // toggle (DA4 F2) is the same pattern: a control the quote needs,
  // not a paragraph the form needs open. One state for both tier
  // blocks (EVM and Bitcoin) — only one chain's block renders.
  const [feeTiersOpen, setFeeTiersOpen] = useState(false);
  // Launch-loop-again iter9: Escape closes the fee disclosure,
  // like every picker and sheet.
  useEffect(() => {
    if (!feeTiersOpen) return undefined;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setFeeTiersOpen(false);
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [feeTiersOpen]);
  const [amount, setAmount] = useState(
    sendDraftCleared ? '' : initialSendDraft.amount,
  );
  useEffect(() => {
    try {
      if (vaultState === 'locked' || (recipient === '' && amount === '')) {
        sessionStorage.removeItem(SEND_DRAFT_KEY);
      } else {
        sessionStorage.setItem(
          SEND_DRAFT_KEY,
          JSON.stringify({ recipient, amount, devnet: devnetEnabled, account: sendAccountIndex }),
        );
      }
    } catch {
      // Draft retention is best-effort; storage may be unavailable.
    }
  }, [recipient, amount, vaultState, devnetEnabled, sendAccountIndex]);
  const [preview, setPreview] = useState<SendPreview | TokenSendPreview | null>(null);
  // A-7: the signing intent created when the send entered review,
  // from the exact details the review screen shows. Null outside a
  // review; handleSend refuses to sign without one.
  const [reviewIntent, setReviewIntent] = useState<SigningIntent | null>(null);
  // G-02: the pre-send chain simulation result for the current
  // review — undefined while the review-time run is in flight or
  // when the chain has no simulation leg. The tap-time gate refreshes
  // it with the freshest check.
  const [txSimulation, setTxSimulation] = useState<TxSimulationResult | undefined>(undefined);
  // G-02: sequence token for the review-time run — a result that
  // resolves after the user left review is dropped, never shown
  // for a review it was not run for.
  const txSimulationSeq = useRef(0);
  const [previewBusy, setPreviewBusy] = useState(false);
  // Iter24: a network-mode flip (header pill, Networks switch, or
  // another tab) must never silently re-target a filled send — a
  // devnet draft carried into mainnet becomes a real-funds send
  // with only the header pill changed. On a flip with work in
  // hand, clear the amount and any review state and say so in the
  // form; the recipient stays visible for re-checking.
  const [modeChangeNote, setModeChangeNote] = useState(
    sendDraftCleared
      ? 'Network mode or account changed while you were away. Amount cleared — check the recipient and the From account before sending.'
      : '',
  );
  const lastDevnetEnabled = useRef(devnetEnabled);
  useEffect(() => {
    if (lastDevnetEnabled.current === devnetEnabled) return;
    lastDevnetEnabled.current = devnetEnabled;
    if (recipient.trim() === '' && amount.trim() === '' && step !== 'review') return;
    setAmount('');
    setPreview(null);
    setReviewIntent(null);
    setTxSimulation(undefined);
    if (step === 'review') setStep('details');
    setModeChangeNote(
      devnetEnabled
        ? 'Network mode changed to devnet test. Amount cleared — check the recipient before sending test tokens.'
        : 'Network mode changed to mainnet. Amount cleared — check the recipient before sending real funds.',
    );
  }, [devnetEnabled, recipient, amount, step]);
  // Iter26: an account switch must never silently re-target a
  // filled send — the From address changes while recipient and
  // amount carry. Clear the amount and any review state and say
  // so, mirroring the mode flip above.
  const accountIndex = vaultAccount?.account ?? null;
  const lastAccountIndex = useRef(accountIndex);
  useEffect(() => {
    if (lastAccountIndex.current === accountIndex) return;
    lastAccountIndex.current = accountIndex;
    if (recipient.trim() === '' && amount.trim() === '' && step !== 'review') return;
    setAmount('');
    setPreview(null);
    setReviewIntent(null);
    setTxSimulation(undefined);
    if (step === 'review') setStep('details');
    setModeChangeNote(
      'Account changed. Amount cleared — check the recipient and the From account before sending.',
    );
  }, [accountIndex, recipient, amount, step]);
  const [signState, setSignState] = useState<SignState>({ status: 'idle' });
  const [approvalStage, setApprovalStage] = useState<SendApprovalStage>('review');
  // Lane G3 (SE07): leaving mid-send warns — the browser asks before
  // a reload or tab close while the send holds unsent work: a details
  // step with a recipient or amount typed, the review step, or the
  // signing/broadcast in flight. Terminal result states (sent,
  // broadcast-failed) and the untouched chain/token steps do not arm
  // it: nothing would be lost there, and a prompt would only annoy.
  // In-app route changes never trigger it (the hook only listens for
  // beforeunload, which those do not fire).
  useBeforeUnloadGuard(
    (step === 'details' &&
      (recipient.trim() !== '' || amount.trim() !== '')) ||
      step === 'review' ||
      (step === 'result' &&
        (approvalStage === 'simulating' ||
          approvalStage === 'signing' ||
          approvalStage === 'broadcasting' ||
          approvalStage === 'broadcast-devnet')),
  );
  const [devnetBroadcast, setDevnetBroadcast] = useState<DevnetBroadcastState>({ status: 'idle' });
  const [mainnetBroadcast, setMainnetBroadcast] = useState<MainnetBroadcastState>({ status: 'idle' });
  // Iter69: keep the screen awake while signing or
  // broadcasting, so sleep cannot throttle the wait.
  useWakeLock(
    signState.status === 'signing' ||
      devnetBroadcast.status === 'broadcasting' ||
      mainnetBroadcast.status === 'broadcasting',
  );
  // Lane P2-B (M4): the transaction's lifecycle toast. The handle lives
  // in a ref because the toast — and its confirmation poll — outlive
  // this screen: the user can navigate away while the transaction
  // confirms and the toast follows them. It starts at signing and
  // moves to submitted (or failed) when the broadcast resolves.
  const txToastRef = useRef<TxLifecycleHandle | null>(null);
  const [copied, setCopied] = useState(false);
  // Full asset list (token gaps, item 4): the selected chain's native
  // coin plus its tokens. A token send previews and signs offline on
  // every chain with a token standard (see SIGNING_CHAINS above).
  // The asset shortcut's token starts pre-selected (see assetToken
  // above); otherwise the native coin is the starting asset.
  const [selectedToken, setSelectedToken] = useState<TokenRecord | null>(assetToken);
  const [prefillNote, setPrefillNote] = useState<string | null>(null);
  const prefillApplied = useRef(false);
  const chainTokens = allTokens.filter((token) => token.chain === chain);
  const assetSymbol = selectedToken?.symbol ?? chainConfig(chain).symbol;

  // W-03 (receive discovery): the sending address. The main address
  // (index 0) is the default; when this chain has discovered receive
  // addresses (rotated to on Receive, or found by the gap-limit scan),
  // the picker below offers them and the send spends from the chosen
  // one only — its own balance, nonce / UTXOs / seqno, and signing key.
  // `signingIndex` is derived from the chosen address (never trusted
  // from a separate piece of state), so a stale picker index can never
  // sign with the wrong key.
  const [fromIndex, setFromIndex] = useState(0);
  const fromOptions = useMemo(() => {
    const main = (vaultAddresses[chain] ?? [])[0];
    const list: Array<{ index: number; address: string }> =
      main === undefined ? [] : [{ index: 0, address: main }];
    for (const entry of discoveredReceiveAddresses[chain] ?? []) {
      if (!list.some((kept) => kept.address === entry.address)) {
        list.push(entry);
      }
    }
    return list;
  }, [vaultAddresses, discoveredReceiveAddresses, chain]);
  const from =
    (fromOptions.find((entry) => entry.index === fromIndex) ?? fromOptions[0])
      ?.address ?? '';
  const signingIndex =
    from === '' ? 0 : (receiveIndexForAddress(chain, from) ?? 0);
  // A chain change starts the send from the main address again.
  useEffect(() => {
    setFromIndex(0);
  }, [chain]);
  const config = chainConfig(chain);
  // P2-A, M2: fee tiers. `feeTierBase` is the live base fee data from
  // the adapter (null when the chain has no tiers); the three tiers
  // are derived in render — the gas limit depends on the selected
  // token, so the derivation re-runs when the token changes. Memoised:
  // the fee effect depends on this array's identity, and a fresh
  // array every render would re-run it in a loop.
  const [feeTierBase, setFeeTierBase] = useState<FeeTierBase | null>(null);
  const [feeTierId, setFeeTierId] = useState<FeeTierId>('standard');
  const feeTiers = useMemo<FeeTier[] | null>(
    () =>
      feeTierBase === null || !isEvmTxChain(chain)
        ? null
        : deriveFeeTiers(
            feeTierBase,
            selectedToken !== null ? ERC20_GAS_LIMIT : 21000n,
          ),
    [feeTierBase, chain, selectedToken],
  );
  const selectedFeeTier: FeeTier | null =
    feeTiers?.find((tier) => tier.id === feeTierId) ?? feeTiers?.[1] ?? null;
  const feeTierSelection: FeeTierSelection | undefined =
    selectedFeeTier ?? undefined;
  // L-35: UTXO fee tiers (BTC only — LTC has no send path). The
  // adapter's live sat/vB rates; the picked tier's rate plans the
  // fee, like the EVM tiers plan the gas fee. The same feeTierId
  // state: the user's speed preference carries across chains.
  const [utxoFeeTierBase, setUtxoFeeTierBase] =
    useState<UtxoFeeTierData | null>(null);
  const utxoFeeTiers = useMemo<UtxoFeeTier[] | null>(
    () =>
      utxoFeeTierBase === null || chain !== 'btc'
        ? null
        : deriveUtxoFeeTiers(utxoFeeTierBase),
    [utxoFeeTierBase, chain],
  );
  const selectedUtxoFeeTier: UtxoFeeTier | null =
    utxoFeeTiers?.find((tier) => tier.id === feeTierId) ??
    utxoFeeTiers?.[1] ??
    null;
  // Lane 3 (UX-major): smart detection for the recipient field — what
  // the pasted value looks like, and whether it belongs to this
  // network. Pure and synchronous, so it updates as the user types;
  // it never blocks Review and never approves a send (validateRecipient
  // still decides). The copycat check is local registry data only: an
  // unverified selected token sharing a name/symbol with a verified
  // token on the same chain.
  const recipientDetection = useMemo(
    () =>
      describeRecipientDetection({
        value: recipient,
        chain,
        chainName: config.displayName,
        chainIsEvm: isEvmTxChain(chain),
        from,
        tokenContract: selectedToken?.contract,
        tokenSymbol: selectedToken?.symbol,
      }),
    [recipient, chain, config.displayName, from, selectedToken],
  );
  const tokenNamesake =
    selectedToken === null
      ? null
      : findVerifiedNamesake(selectedToken, allTokens);
  // Audit W-12: the recipient warnings that reach the review screen.
  // The token-contract check runs on the effective (ENS-resolved)
  // recipient here, not only on the raw field the details step
  // detects on, so a name resolving to the token's own contract is
  // caught too. The first-time warning fires for a well-formed
  // address that is in neither the address book nor the history —
  // `looksLikeAddress` keeps it from firing on every keystroke of a
  // half-typed address. A burn address never reaches Review at all:
  // validateRecipient blocks it.
  const reviewRecipientWarning = useMemo(() => {
    const warnings: string[] = [];
    if (
      selectedToken !== null &&
      isSameAddress(effectiveRecipient, selectedToken.contract)
    ) {
      warnings.push(
        `This is the ${selectedToken.symbol} contract address, not a wallet. Sending here would lose the tokens.`,
      );
    }
    if (
      recognition.state === 'new' &&
      looksLikeAddress(effectiveRecipient, family)
    ) {
      warnings.push(
        'This address is new — it is not in your address book or history. Check it carefully before sending.',
      );
    }
    return warnings.length > 0 ? warnings.join(' ') : undefined;
  }, [selectedToken, effectiveRecipient, recognition.state, family]);
  // P2-A, M1: debounced ENS resolution while typing (600 ms, the
  // mined pattern's delay). Shows "Resolving…" then the resolved name
  // + shortened address below the field; a bad name shows "Invalid
  // address". The submit path (handleDetailsNext) resolves inline
  // through validateRecipient, so Review never waits on this timer —
  // this effect is the live display only. Non-EVM chains never
  // resolve: a name there is just an invalid address. A name that
  // already resolved (paste, scan, submit) is not re-resolved.
  useEffect(() => {
    if (!isEvmTxChain(chain) || !isEnsName(recipient)) {
      setEnsStatus('idle');
      setEnsName('');
      setResolvedRecipient(null);
      return;
    }
    const name = recipient.trim();
    if (
      ensStatus === 'resolved' &&
      ensName === name &&
      resolvedRecipient !== null
    ) {
      return;
    }
    let cancelled = false;
    setEnsStatus('resolving');
    setEnsName(name);
    const timer = setTimeout(() => {
      void resolveEnsName(name).then((result) => {
        if (cancelled) return;
        if (result.ok) {
          setResolvedRecipient(result.address);
          setEnsStatus('resolved');
          setRecipientError(null);
        } else {
          setResolvedRecipient(null);
          setEnsStatus('invalid');
          setRecipientError('Invalid address.');
        }
      });
    }, 600);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [recipient, chain, ensStatus, ensName, resolvedRecipient]);
  // Devnet test-network name, or undefined when this chain has no
  // test network. The picker never offers such a chain, but a shared
  // send link can force one (applyPrefill sets the chain and jumps to
  // the details step), so the render paths below must never throw
  // for it — the old devnetChainConfig call did, and the screen unmounted.
  // W-03: live balances for the chosen from-address. Null while the
  // send is from the main address (the context's aggregated balances
  // above decide then); loaded by the effect below when the send is
  // from a discovered address. The retry nonce re-runs the fetch when
  // the user retries a failed balance.
  const [fromLiveNative, setFromLiveNative] = useState<BalanceState | null>(null);
  const [fromLiveToken, setFromLiveToken] = useState<BalanceState | null>(null);
  const [fromLiveNonce, setFromLiveNonce] = useState(0);
  const devnetName = devnetEnabled
    ? devnetChainConfigOrUndefined(chain)?.devnetName
    : undefined;
  // Devnet extension (2026-12-08): 56 chains have a test network,
  // but only the four E1 broadcast chains can actually send — the
  // banner must not promise a broadcast for the other 52.
  // P2.4: TON devnet signing is an unverified path, off by
  // default — the banner must not promise a TON testnet send
  // while it is off (the library refuses it regardless).
  const tonDevnetOff =
    devnetEnabled && chain === 'ton' && !unverifiedPathsEnabled();
  const devnetCanBroadcast =
    devnetEnabled && isDevnetBroadcastChain(chain) && !tonDevnetOff;
  // W-03: the balance the amount step decides on is the CHOSEN
  // address's, not the dashboard total. From the main address that is
  // the context balance (which already aggregates every owned
  // address); from a discovered address it is that address's live
  // balance, read below — the aggregate would overstate what the
  // chosen address can spend.
  const balance: BalanceState =
    signingIndex === 0
      ? (balances[chain] ?? { status: 'unavailable', reason: 'no-adapter' })
      : (fromLiveNative ?? { status: 'loading' });
  const tokenBalance =
    selectedToken === null
      ? undefined
      : signingIndex === 0
        ? (tokenBalances ?? {})[tokenKey(selectedToken.chain, selectedToken.contract)]
        : (fromLiveToken ?? { status: 'loading' });
  // W-03: read the chosen discovered address's live balances (native
  // via its adapter, token via the token-balance read). The preview
  // re-reads them live at Review too, so this is the amount step's
  // early check, not the enforcement. Token reads are mainnet-only
  // (see refreshTokenBalances): in devnet mode the token balance is
  // unavailable, never a mainnet read leaked into test mode. The
  // native read is devnet-aware through getAdapterForMode.
  useEffect(() => {
    if (signingIndex === 0 || from === '') {
      setFromLiveNative(null);
      setFromLiveToken(null);
      return;
    }
    let cancelled = false;
    setFromLiveNative({ status: 'loading' });
    setFromLiveToken(selectedToken === null ? null : { status: 'loading' });
    void (async () => {
      const toState = (result: AdapterResult<{ valueBaseUnits: string }>): BalanceState =>
        result.status === 'ok'
          ? result.data.valueBaseUnits === '0'
            ? { status: 'zero', value: '0', fetchedAtMs: Date.now() }
            : { status: 'available', value: result.data.valueBaseUnits, fetchedAtMs: Date.now() }
          : result.status === 'unavailable'
            ? { status: 'unavailable', reason: result.reason }
            : { status: 'error', reason: result.reason };
      try {
        const adapter = getAdapterForMode(chain, devnetEnabled);
        if (!adapter) {
          if (!cancelled) {
            setFromLiveNative({ status: 'unavailable', reason: 'no-adapter' });
            setFromLiveToken(
              selectedToken === null ? null : { status: 'unavailable', reason: 'no-adapter' },
            );
          }
          return;
        }
        const native = await adapter.getBalance(from);
        if (cancelled) return;
        setFromLiveNative(toState(native));
        if (selectedToken === null) return;
        if (devnetEnabled) {
          setFromLiveToken({ status: 'unavailable', reason: 'devnet-no-tokens' });
          return;
        }
        const token = await fetchTokenBalance({
          chain,
          contract: selectedToken.contract,
          ownerAddress: from,
          decimals: selectedToken.decimals,
        });
        if (!cancelled) setFromLiveToken(toState(token));
      } catch {
        if (!cancelled) {
          setFromLiveNative({ status: 'error', reason: 'fetch-failed' });
          setFromLiveToken(
            selectedToken === null ? null : { status: 'error', reason: 'fetch-failed' },
          );
        }
      }
    })();
    return () => {
      cancelled = true;
    };
    // fromLiveNonce (not a value) re-runs the fetch on Retry.
  }, [signingIndex, from, chain, selectedToken, devnetEnabled, fromLiveNonce]);
  // Deep Audit 3 (B-N3): a token with no entry yet is NOT a failed
  // balance. Before the first token pass settles there is no row for
  // it at all (the pass is what creates rows) — that reads as
  // "Loading balance…". Once a pass has settled, the pass produced a
  // row for every token it attempted, so a still-missing entry is a
  // zero balance ("0 <SYMBOL>"), not a failure. "Balance unavailable"
  // stays for a row that genuinely failed (unavailable/error).
  const balanceText =
    selectedToken !== null
      ? tokenBalance === undefined
        ? tokenBalancesSettled
          ? formatNativeWithSymbol(
              '0',
              selectedToken.decimals,
              selectedToken.symbol,
            )
          : 'Loading balance…'
        : tokenBalance.status === 'unavailable' || tokenBalance.status === 'error'
          ? 'Balance unavailable'
          : tokenBalance.status === 'loading'
            ? 'Loading balance…'
            : formatNativeWithSymbol(
                tokenBalance.value ?? '0',
                selectedToken.decimals,
                selectedToken.symbol,
              )
      : balance.status === 'available' || balance.status === 'zero'
        ? formatNativeWithSymbol(
            balance.value ?? '0',
            CHAIN_DECIMALS[chain],
            config.symbol,
          )
        : balance.status === 'loading'
          ? 'Loading balance…'
          : 'Balance unavailable';

  // P0-6: the balance the amount step decides on. A failed balance
  // used to sit there as "Balance unavailable" with no way back —
  // Max dead, Review blind. The failed state below (next to the
  // Balance row) names the reason in one line and offers a Retry
  // that refetches the balance. Gated: no Retry when the reason is
  // no-adapter — no balance adapter exists for the chain, so a
  // refetch cannot succeed.
  const failedBalance =
    selectedToken !== null
      ? tokenBalance !== undefined &&
        (tokenBalance.status === 'unavailable' || tokenBalance.status === 'error')
        ? tokenBalance
        : null
      : balance.status === 'unavailable' || balance.status === 'error'
        ? balance
        : null;
  const balanceRetryable =
    failedBalance !== null && failedBalance.reason !== 'no-adapter';

  // Redesign Lane 3 (Send): the chain picker, the error summary, the
  // paste fallback note and the recipient re-check sequence. The
  // summary/paste notes clear whenever the step changes (see the effect
  // below) so a note from one step never lingers on the next.
  const [noWalletNote, setNoWalletNote] = useState<string | null>(null);
  const [summaryVisible, setSummaryVisible] = useState(false);
  const [pasteNote, setPasteNote] = useState<string | null>(null);
  const errorSummaryRef = useRef<HTMLDivElement | null>(null);

  // Live prices for the fiat equivalent under the amount (DESIGN-SYSTEM
  // §6 Send: "fiat equivalent under the amount"). Same hooks as
  // asset-detail; the price modules already live in the shared index
  // chunk, so importing them here costs ~0 extra bundle. Token prices
  // cover only the selected token — the native feed covers the native
  // coin. Both auto-fetch on mount and refresh about every 60 s while
  // this screen is mounted, like the dashboard.
  const { state: pricesState, refresh: refreshPrices } = usePrices();
  usePriceFeedAutoRefresh(pricesState.status, refreshPrices);
  const priceTokenList = useMemo(
    () => (selectedToken === null ? [] : [selectedToken]),
    [selectedToken],
  );
  const { state: tokenPricesState, refresh: refreshTokenPrices } =
    useTokenPrices(priceTokenList);
  usePriceFeedAutoRefresh(tokenPricesState.status, refreshTokenPrices);
  // The token feed's auto-refresh only fires while idle: switching
  // tokens leaves it 'ready' with no entry for the new token, so
  // refresh explicitly when the selected token has no entry yet.
  useEffect(() => {
    if (selectedToken === null) return;
    if (tokenPricesState.entries[tokenKeyOf(selectedToken)] !== undefined) return;
    refreshTokenPrices();
  }, [selectedToken, tokenPricesState.entries, refreshTokenPrices]);

  // Deep Audit 3 (B-N3): start the token-balance pass when Send
  // appears — the boot refresh never runs it and Send never did, so
  // a direct /send open left every token row with no entry at all.
  // The addresses key re-runs it after unlock / account switch, like
  // the asset rows' effect. The guarded entry dedups against the
  // dashboard's pass and its freshness window, so this is a no-op
  // when the pass already ran; the undefined guard is for older
  // mocked contexts, like the asset rows'.
  const sendTokenAddress = (vaultAddresses[chain] ?? [])[0] ?? '';
  useEffect(() => {
    if (refreshTokenBalances === undefined) return;
    if (sendTokenAddress === '') return;
    void refreshTokenBalances();
  }, [refreshTokenBalances, sendTokenAddress]);

  // Step-scoped notes clear on every step change, so a note from one
  // step (a no-wallet pick, a paste failure, a shown error summary)
  // never lingers on the next.
  useEffect(() => {
    setNoWalletNote(null);
    setSummaryVisible(false);
    setPasteNote(null);
  }, [step]);

  // The price entry for the asset being sent (native or token).
  const priceEntry: PriceEntry | undefined =
    selectedToken !== null
      ? tokenPricesState.entries[tokenKeyOf(selectedToken)]
      : pricesState.entries[chain];

  // Fiat equivalent of a base-units amount, from the live feed.
  // Mainnet only: devnet test tokens have no value. Null when there is
  // no fresh quote or the amount does not convert — never an invented
  // dollar figure.
  function fiatTextForBaseUnits(
    amountBaseUnits: string,
    decimals: number,
    entry: PriceEntry | undefined,
  ): string | null {
    if (devnetEnabled) return null;
    if (entry === undefined || entry.status !== 'fresh') return null;
    if (!isFreshQuote(entry.quote, Date.now())) return null;
    // L-28: fiatMinorUnitsForUsdPrice returns null for an unpriceable (too large)
    // value instead of throwing — no try/catch needed here any more.
    const minorUnits = fiatMinorUnitsForUsdPrice(
      amountBaseUnits,
      decimals,
      entry.quote.usdPrice,
    );
    if (minorUnits === null) return null;
    return `≈ ${formatFiatUSD(minorUnits)}`;
  }

  // The typed amount, parsed to base units (null while empty or
  // unparseable — the preview reports those on Review).
  // decimalToBaseUnits trims and returns null for those itself.
  const amountBaseUnits = decimalToBaseUnits(
    amount,
    selectedToken?.decimals ?? CHAIN_DECIMALS[chain],
  );
  // Fiat equivalent of the typed amount.
  const amountFiatText =
    amountBaseUnits === null
      ? null
      : fiatTextForBaseUnits(
          amountBaseUnits,
          selectedToken?.decimals ?? CHAIN_DECIMALS[chain],
          priceEntry,
        );
  // Inline insufficient-balance check (Bitget transfer-form pattern):
  // as soon as the typed amount parses and the balance is loaded, say
  // so under the field — the user should not have to press Review to
  // learn the wallet cannot cover it.
  const amountBalanceBaseUnits =
    selectedToken !== null
      ? tokenBalance !== undefined &&
        (tokenBalance.status === 'available' || tokenBalance.status === 'zero')
        ? (tokenBalance.value ?? null)
        : null
      : balance.status === 'available' || balance.status === 'zero'
        ? (balance.value ?? null)
        : null;
  const amountError =
    // Deep Audit 2 (B-F14): a zero amount used to show no inline
    // error at all — the failure only surfaced as the "Check before
    // you review" summary after tapping Continue. Zero is the most
    // common fat-finger case; it gets the same immediate inline
    // treatment as the over-balance case. (An empty field parses to
    // null, so no error shows before anything is typed.)
    amount.trim() !== '' && amountBaseUnits === null
      ? 'Enter a valid amount.'
      : amountBaseUnits !== null && BigInt(amountBaseUnits) === 0n
        ? 'Enter an amount greater than 0.'
        : amountBaseUnits !== null &&
            amountBalanceBaseUnits !== null &&
            BigInt(amountBaseUnits) > BigInt(amountBalanceBaseUnits)
          ? 'Amount exceeds available balance.'
          : null;

  // Per-row balance for the token picker: the balance is the decision
  // input at pick time, so each row shows its own (the old rows showed
  // no balance at all). Deep Audit 3 (B-N3): same no-entry rule as
  // balanceText above — a token with no row yet is loading before the
  // first token pass settles and a zero balance after it, never a
  // failure. That is what kept every zero-balance ERC-20 row reading
  // "Balance unavailable" while the native row correctly showed
  // "0 ETH".
  function rowBalanceText(token: TokenRecord | null): string {
    if (token === null) return balanceText;
    const entry = (tokenBalances ?? {})[tokenKey(token.chain, token.contract)];
    if (entry === undefined) {
      return tokenBalancesSettled
        ? formatNativeWithSymbol('0', token.decimals, token.symbol)
        : 'Loading balance…';
    }
    if (entry.status === 'unavailable' || entry.status === 'error') {
      return 'Balance unavailable';
    }
    if (entry.status === 'loading') return 'Loading balance…';
    return formatNativeWithSymbol(
      entry.value ?? '0',
      token.decimals,
      token.symbol,
    );
  }

  function selectChain(next: ChainId): void {
    setChain(next);
    setSelectedToken(null);
    // Picking a chain advances to the token step (Round 2, item 8):
    // chain and token are separate steps now.
    setStep('token');
    setRecipient('');
    setRecipientError(null);
    setAmount('');
    setPreview(null);
    setReviewIntent(null);
    setSignState({ status: 'idle' });
    setPrefillNote(null);
    setDevnetBroadcast({ status: 'idle' });
    // A manual chain change abandons the deep link — and the asset
    // shortcut, when one brought the user here: both must not
    // re-apply on the next mount. The link/asset params leave the URL
    // too, or the sync effect above would resurrect the link from them.
    if (pendingLink !== null || assetPrefillRef.current) {
      setPendingLink(null);
      assetPrefillRef.current = false;
      clearPendingSendLink();
      navigate('/send', { replace: true });
    }
  }

  function selectToken(token: TokenRecord | null): void {
    setSelectedToken(token);
    setStep('details');
    setRecipient('');
    setRecipientError(null);
    setAmount('');
    setPreview(null);
    setReviewIntent(null);
    setSignState({ status: 'idle' });
    setPrefillNote(null);
    // A manual token change abandons the deep link and the asset
    // shortcut, same as a chain change above: clear both and strip
    // their params from the URL.
    if (pendingLink !== null || assetPrefillRef.current) {
      setPendingLink(null);
      assetPrefillRef.current = false;
      clearPendingSendLink();
      navigate('/send', { replace: true });
    }
  }

  // Redesign Lane 3: the chain picker offers every chain (the list is
  // searchable now, so the long list is usable), but only a chain with
  // a wallet can be picked. A chain without one stays on this step
  // with the honest reason — never a dead control, never a silent
  // no-op, and never an advance into a token step with nothing to
  // send from.
  function handleChainPick(next: ChainId): void {
    if ((vaultAddresses[next] ?? []).length === 0) {
      setNoWalletNote(
        `No ${chainConfig(next).displayName} wallet here yet. Create or import one first.`,
      );
      return;
    }
    setChainEnabled?.(next, true);
    selectChain(next);
  }

  // Prefill a payment from a Bawa web link (/send?chain=&to=&amount=
  // &token=) or a scanned payment URI (token gaps, item 3). The link
  // opens this screen with chain, recipient, amount and token filled
  // in; the flow lands on the details step so both are visible
  // prefilled. Returns false when the
  // payment's chain has no wallet here — the caller says so, instead
  // of the scan silently doing nothing (UI/UX Round 2, item 1).
  async function applyPrefill(prefill: {
    chain: ChainId;
    to: string;
    amount?: string;
    tokenContract?: string;
  }): Promise<boolean> {
    if ((vaultAddresses[prefill.chain] ?? []).length === 0) return false;
    const tokenRecord =
      prefill.tokenContract === undefined
        ? null
        : allTokens.find(
            (token) =>
              token.chain === prefill.chain &&
              sameContract(token.chain, token.contract, prefill.tokenContract!),
          ) ?? null;
    setChain(prefill.chain);
    recordLastUsedChain(prefill.chain);
    setSelectedToken(tokenRecord);
    setRecipient(prefill.to);
    if (prefill.amount !== undefined) setAmount(prefill.amount);
    setStep('details');
    setPreview(null);
    setReviewIntent(null);
    setSignState({ status: 'idle' });
    if (prefill.tokenContract !== undefined && tokenRecord === null) {
      setPrefillNote(
        'This link pays a token that is not in your wallet yet. Add it from its contract address first.',
      );
    } else {
      // S3: a successful prefill still came from outside the wallet —
      // say so, so a crafted link or QR cannot silently choose the
      // recipient and amount.
      setPrefillNote('Prefilled from a link/QR — check the address');
    }
    const result = await validateRecipient(prefill.chain, prefill.to);
    if (result.ok) {
      setRecipientError(null);
      // P2-A, M1: a prefilled ENS name validates to its address.
      if (result.resolvedAddress !== undefined) {
        setResolvedRecipient(result.resolvedAddress);
        setEnsStatus('resolved');
        setEnsName(prefill.to.trim());
      }
    } else {
      setRecipientError(result.reason);
    }
    return true;
  }

  // Deep-link sync (UI/UX round 2, deep-link fix): a link in the URL
  // becomes the pending link and is stored, so it survives the trip
  // to create, import or unlock. With no link in the URL, a stored
  // one is resumed (the user came back from one of those screens).
  useEffect(() => {
    const search = searchParams.toString();
    if (search !== '') {
      const link = parseBawaSendLink(`?${search}`);
      if (link !== null) {
        savePendingSendLink(search);
        setPendingLink((current) => (sameLink(current, link) ? current : link));
        return;
      }
    }
    if (pendingLink === null) {
      const stored = readPendingSendLink();
      if (stored !== null) setPendingLink(stored);
    }
  }, [searchParams, pendingLink]);

  // Deep-link apply (UI/UX round 2, deep-link fix): the pending link
  // prefills once the wallet can actually send from its chain. The
  // old code applied once, on mount, against the mount render's
  // vaultAddresses — on a cold start the vault is locked (or absent)
  // at mount, so the addresses are empty, the apply bailed out, and
  // the once-only guard meant it never retried after unlock or
  // hydration. This effect re-runs whenever the wallet state changes
  // and applies the first time the address is there; the flag is set
  // only when the apply really runs, and cleared again if it reports
  // no address yet. While the vault is locked or there is no vault
  // the link waits (the panels below explain that) — it is never
  // dropped. With more than one vault account the chooser must
  // resolve first, and the apply waits until the chosen account's
  // addresses are in state.
  useEffect(() => {
    if (pendingLink === null || prefillApplied.current) return;
    if (vaultState !== 'unlocked') return;
    if ((vaultAddresses[pendingLink.chain] ?? []).length === 0) return;
    if (vaultAccounts.length > 1 && selectVaultAccount !== undefined) {
      if (chosenAccount === null) return;
      if (vaultAccount?.account !== chosenAccount) return;
    }
    prefillApplied.current = true;
    void applyPrefill({
      chain: pendingLink.chain,
      to: pendingLink.to,
      amount: pendingLink.amount,
      tokenContract: pendingLink.token,
    }).then((applied) => {
      if (applied) {
        clearPendingSendLink();
      } else {
        prefillApplied.current = false;
        setPrefillNote(
          `This link is for ${chainConfig(pendingLink.chain).displayName}, which has no wallet here yet.`,
        );
      }
    });
    // applyPrefill reads the wallet snapshot from this render; the
    // effect re-runs when that snapshot changes, so the closure is
    // always fresh enough — the dependency list names exactly the
    // values the decision reads.
  }, [pendingLink, vaultState, vaultAddresses, vaultAccount, vaultAccounts, selectVaultAccount, chosenAccount]);

  // Wallet chooser (UI/UX round 2, deep-link fix): with more than one
  // vault account the link asks which wallet sends it, instead of
  // silently using whichever account is selected. Choosing switches
  // the account (the apply effect above then prefills once the new
  // account's addresses are in state); picking the current account
  // just resolves the chooser. A failed switch leaves the chooser up
  // with the reason.
  async function chooseAccountForLink(account: number): Promise<void> {
    if (switchingAccount) return;
    setChooserError(null);
    if (account === vaultAccount?.account || selectVaultAccount === undefined) {
      setChosenAccount(account);
      return;
    }
    setSwitchingAccount(true);
    try {
      await selectVaultAccount(account);
      setChosenAccount(account);
    } catch (error: unknown) {
      setChooserError(
        error instanceof Error
          ? humanReasonMessage(error.message, 'general')
          : humanReasonMessage(String(error), 'general'),
      );
    } finally {
      setSwitchingAccount(false);
    }
  }

  // The payment a pending link asks for, in plain words. Shown on
  // the no-wallet, locked and chooser panels so the link is never a
  // silent redirect: the user always sees what it asked for before
  // anything else happens.
  function pendingLinkSummary(link: BawaSendLinkParams) {
    const tokenForLink =
      link.token === undefined
        ? null
        : (allTokens.find(
            (token) =>
              token.chain === link.chain &&
              sameContract(token.chain, token.contract, link.token!),
          ) ?? null);
    const symbol = tokenForLink?.symbol ?? chainConfig(link.chain).symbol;
    const amountText =
      link.amount === undefined ? `some ${symbol}` : `${link.amount} ${symbol}`;
    return (
      <p className="text-sm leading-5 text-muted-foreground">
        This link asks to send{' '}
        <span className="font-semibold text-ink">{amountText}</span> to{' '}
        <code className="break-all font-mono text-ink">{link.to}</code> on{' '}
        {chainConfig(link.chain).displayName}.
      </p>
    );
  }

  // Round 2, item 8: recipient and amount share one step, so there is a
  // single Continue: validate the recipient, then preview the amount.
  // A bad recipient stops here with its error; a chain without offline
  // signing reports honestly instead of previewing.
  // Redesign Lane 3: a failed Review shows the error summary (and moves
  // focus to it — see the effect below), so the failure is visible
  // where the user is looking instead of below the action row.
  async function handleDetailsNext(): Promise<void> {
    // The recipient is trimmed on blur and on paste, and focusing the
    // Review button blurs the field first — by the time this runs the
    // value is trimmed. validateRecipient trims internally too.
    const recipientResult = await validateRecipient(chain, recipient, { devnet: devnetEnabled });
    if (!recipientResult.ok) {
      setRecipientError(recipientResult.reason);
      setSummaryVisible(true);
      return;
    }
    setRecipientError(null);
    // P2-A, M1: an ENS name validated to its address — the rest of
    // the flow sends to the resolved address, never to the name. The
    // local `to` is passed down (state would not have settled yet);
    // the state mirror is for the review/sign steps below.
    const to = recipientResult.resolvedAddress ?? recipient;
    if (recipientResult.resolvedAddress !== undefined) {
      setResolvedRecipient(recipientResult.resolvedAddress);
      setEnsStatus('resolved');
      setEnsName(recipient.trim());
    } else {
      setResolvedRecipient(null);
      setEnsStatus('idle');
      setEnsName('');
    }
    // Survey Lane 2 (Kenning): a lookalike recipient stops here until
    // the user picks the known address, marks it as theirs, or
    // explicitly acknowledges this address. The check runs on `to`
    // (the resolved address when an ENS name was typed), not only on
    // the raw field, so a resolved lookalike is caught too. The
    // warning panel below the field is the same check, so the stop is
    // never a surprise — the panel explains it and offers the fixes.
    if (
      recogniseAddress(to, knownAddresses, family).state === 'lookalike' &&
      lookalikeAcknowledged !== to.trim()
    ) {
      return;
    }
    // Inline insufficient-balance: no preview call — the amount cannot
    // be covered, and the preview would only repeat the same failure
    // below the fold.
    if (amountError !== null) {
      setPreview({ ok: false, code: 'insufficient-funds', reason: amountError });
      setSummaryVisible(true);
      return;
    }
    await handleAmountNext(to);
  }

  // Redesign Lane 3: validate on blur, once the user has entered
  // something (ui-ux-pro-max inline-validation; no premature flag on
  // an untouched or empty field — empty is reported on submit).
  // Whitespace is trimmed on blur (forgiving-formats): a pasted
  // address with a trailing newline is still the same address.
  async function handleRecipientBlur(): Promise<void> {
    const trimmed = recipient.trim();
    if (trimmed !== recipient) setRecipient(trimmed);
    if (trimmed === '') return;
    // P2-A, M1: a name is validated by the resolver (the debounced
    // effect above), not by the raw-address check — validating it
    // here would wrongly flag it as an invalid address while it is
    // still resolving.
    if (isEvmTxChain(chain) && isEnsName(trimmed)) return;
    const result = await validateRecipient(chain, trimmed, { devnet: devnetEnabled });
    setRecipientError(result.ok ? null : result.reason);
  }

  // Once a field shows an error, re-check it on input (error-clears-
  // on-fix): the error must disappear the moment the value is valid
  // again, not only on the next Review press.
  function handleRecipientChange(next: string): void {
    setRecipient(next);
    // P2-A, M1: a name's validation is the resolver's job — clear
    // any stale error while it resolves instead of re-running the
    // raw-address check on it.
    if (isEvmTxChain(chain) && isEnsName(next)) {
      setRecipientError(null);
      return;
    }
    if (recipientError === null) return;
    void validateRecipient(chain, next, { devnet: devnetEnabled }).then((result) => {
      setRecipientError(result.ok ? null : result.reason);
    });
  }

  // Redesign Lane 3: paste beside the field (DESIGN-SYSTEM §6 wants
  // paste + scan beside the recipient input — paste used to rely on
  // the OS long-press menu). A pasted value is complete, so it is
  // validated at once; a denied clipboard says so instead of failing
  // silently.
  // Iter69: a pasted payment URI or Bawa link follows the scan
  // path (chain, recipient and amount prefilled), and a bare
  // address copied with internal line breaks or zero-width
  // characters is cleaned before validation. Scanning the same
  // payload already worked; pasting it read "Invalid address."
  async function processRecipientPaste(raw: string): Promise<void> {
    const cleaned = raw.replace(/[\u200B-\u200D\uFEFF]/g, '').trim();
    if (/^[a-z][a-z0-9+.-]*:/i.test(cleaned) && !isEnsName(cleaned)) {
      await handleScan(cleaned);
      return;
    }
    const pasted = cleaned.replace(/\s+/g, '');
    setRecipient(pasted);
    const result = await validateRecipient(chain, pasted, { devnet: devnetEnabled });
    setRecipientError(result.ok ? null : result.reason);
    // P2-A, M1: a pasted ENS name validates to its address — the
    // send uses the resolved address, and the display effect shows
    // the name + shortened address instead of re-resolving.
    if (result.ok && result.resolvedAddress !== undefined) {
      setResolvedRecipient(result.resolvedAddress);
      setEnsStatus('resolved');
      setEnsName(pasted);
    }
  }

  async function handlePaste(): Promise<void> {
    setPasteNote(null);
    try {
      if (!navigator.clipboard?.readText) {
        setPasteNote('Clipboard paste is not available in this browser — paste the address yourself.');
        return;
      }
      const text = await navigator.clipboard.readText();
      // Iter51: an overlong clipboard is not an address;
      // refuse it instead of retaining/validating it whole.
      if (text.length > 4_096) {
        setPasteNote('That clipboard text is too long to be an address.');
        return;
      }
      if (text.trim() === '') {
        setPasteNote('The clipboard is empty.');
        return;
      }
      await processRecipientPaste(text);
    } catch {
      setPasteNote('Clipboard unavailable — paste the address yourself.');
    }
  }

  // The error summary, when shown, takes focus so keyboard and screen
  // reader users land on the failure instead of hunting for it.
  const showSummary =
    summaryVisible &&
    (recipientError !== null || (preview !== null && !preview.ok));
  useEffect(() => {
    if (showSummary) errorSummaryRef.current?.focus();
  }, [showSummary]);

  // A summary link moves focus to its field.
  function focusField(id: string): void {
    document.getElementById(id)?.focus();
  }

  async function handleScan(value: string): Promise<void> {
    setShowScanner(false);
    // Iter51: bound the scanned payload before parsing it
    // (the scanner caps too; this is the screen boundary).
    if (value.length > 8_192) {
      setPrefillNote('That QR code is too long to be a payment request.');
      return;
    }
    // A scanned payment URI (BIP-21, EIP-681, Solana Pay, TON) or a
    // Bawa web link prefills the whole payment — chain, recipient,
    // amount and token — instead of being treated as a bare address.
    // When the QR's chain has no wallet here, say so on this screen
    // instead of silently staying put (UI/UX Round 2, item 1).
    const payment = parsePaymentUri(value, allTokens);
    if (payment.ok) {
      const applied = await applyPrefill({
        chain: payment.request.chain,
        to: payment.request.address,
        amount: payment.request.amount,
        tokenContract: payment.request.tokenContract,
      });
      if (!applied) {
        setPrefillNote(
          `This QR is for ${chainConfig(payment.request.chain).displayName}, which has no wallet here yet.`,
        );
      } else if (payment.request.chainIdExplicit === false) {
        // B28: the QR named no network; EIP-681 defaults to
        // Ethereum mainnet (chain 1) — the payer confirms here.
        setPrefillNote(
          'This QR did not name a network, so it is set to Ethereum (chain 1). Check the network before sending.',
        );
      } else if (payment.request.memo || payment.request.label) {
        // B22: Solana Pay memo/label name the invoice being paid.
        setPrefillNote(
          `Payment reference: ${payment.request.memo ?? payment.request.label}`,
        );
      }
      return;
    }
    if (value.startsWith('http')) {
      try {
        const link = parseBawaSendLink(new URL(value).search);
        if (link !== null) {
          const applied = await applyPrefill({
            chain: link.chain,
            to: link.to,
            amount: link.amount,
            tokenContract: link.token,
          });
          if (!applied) {
            setPrefillNote(
              `This QR is for ${chainConfig(link.chain).displayName}, which has no wallet here yet.`,
            );
          }
          return;
        }
      } catch {
        // Not a parseable URL — fall through to the plain-address path.
      }
    }
    setRecipient(value);
    const result = await validateRecipient(chain, value, { devnet: devnetEnabled });
    setRecipientError(result.ok ? null : result.reason);
    // P2-A, M1: a scanned ENS name validates to its address — see handlePaste.
    if (result.ok && result.resolvedAddress !== undefined) {
      setResolvedRecipient(result.resolvedAddress);
      setEnsStatus('resolved');
      setEnsName(value.trim());
    }
    // The recipient and amount inputs only render on the details step,
    // so a scan from the chain step must advance there — otherwise the
    // scanner closes with nothing visibly changed (Lane 7: a bare
    // address scan silently did nothing). Advancing is a no-op when
    // the scan already happened on the details step.
    setStep('details');
  }

  // Iter69: a dropped QR image/address or text shared into the
  // installed app arrives through session storage and is treated
  // exactly like a scan. It waits while the vault is locked, the
  // same way a send link does, and is consumed once.
  const handleScanRef = useRef(handleScan);
  handleScanRef.current = handleScan;
  useEffect(() => {
    const consume = () => {
      if (vaultState !== 'unlocked') return;
      const payload = readPendingInput();
      if (payload === null) return;
      clearPendingInput();
      if (payload === 'bawa:no-qr-found') {
        setPrefillNote('No QR code found in that image. Try another image.');
        setStep('details');
        return;
      }
      void handleScanRef.current(payload);
    };
    consume();
    window.addEventListener(PENDING_INPUT_EVENT, consume);
    return () => window.removeEventListener(PENDING_INPUT_EVENT, consume);
  }, [vaultState]);

  // Iter69: the manifest share target lands here with
  // share_title/share_text/share_url. Take the payload, then
  // clean the parameters from the address bar so a reload does
  // not apply it twice and the shared address does not linger.
  useEffect(() => {
    const title = searchParams.get('share_title');
    const text = searchParams.get('share_text');
    const url = searchParams.get('share_url');
    if (title === null && text === null && url === null) return;
    const payload = extractSharedPayload({ title, text, url });
    const next = new URLSearchParams(searchParams);
    next.delete('share_title');
    next.delete('share_text');
    next.delete('share_url');
    setSearchParams(next, { replace: true });
    if (payload !== null) savePendingInput(payload);
  }, [searchParams, setSearchParams]);

  // A-7: build the signing intent from the reviewed details — the
  // chain, the recipient, the amount in base units from the preview
  // (the amount the review screen shows) and the token, when the
  // send is a token transfer. The sequence is not reviewed (the
  // nonce/blockhash is fetched live at signing), so the intent
  // carries '' there and does not pin it. EVM values use the same
  // canonical form the signer asserts against: a `ronin:` recipient
  // is stripped, and a token recipient is lowercased to match the
  // ERC-20 calldata. `to` is the effective recipient — the resolved
  // address when the user typed an ENS name (P2-A, M1).
  function buildReviewIntent(
    token: TokenRecord | null,
    amountBaseUnits: string,
    to: string,
  ): SigningIntent {
    if (token !== null) {
      if (tokenStandardFor(chain).standard === 'erc20') {
        return createTransactionIntent(
          chain,
          token.contract,
          amountBaseUnits,
          '',
          normalizeEvmAddress(to).toLowerCase(),
        );
      }
      return createTransactionIntent(
        chain,
        token.contract,
        amountBaseUnits,
        '',
        to,
      );
    }
    if (isEvmTxChain(chain)) {
      return createTransactionIntent(
        chain,
        normalizeEvmAddress(to),
        amountBaseUnits,
        '',
      );
    }
    return createTransactionIntent(chain, to, amountBaseUnits, '');
  }

  // A-7: entering review snapshots the reviewed send into the
  // intent and stores it; handleSend passes that stored intent to
  // the signer, so signing binds to what the user reviewed. If the
  // intent cannot be built from the reviewed details, review is not
  // entered — the send stays on the details step with the failure
  // shown, instead of signing unbound.
  function enterReview(
    token: TokenRecord | null,
    result: { amountBaseUnits: string },
    to: string,
  ): void {
    try {
      setReviewIntent(buildReviewIntent(token, result.amountBaseUnits, to));
      setStep('review');
    } catch {
      setReviewIntent(null);
      setPreview({
        ok: false,
        code: 'invalid-input',
        reason:
          'The reviewed details could not be confirmed. Please go back and try again.',
      });
      setSummaryVisible(true);
    }
  }

  async function handleAmountNext(to: string): Promise<void> {
    // A token send previews against the cached token balance (the
    // sign step re-reads it live — see handleSend). Native sends on
    // chains without offline signing are not built: say so here
    // instead of previewing a native send the user did not ask for
    // (token gaps, item 4). `to` is the effective recipient — the
    // resolved address when the user typed an ENS name (P2-A, M1).
    // P2-A, M2: the picked fee tier rides in the preview options, so
    // the reviewed fee is the tier's fee, not the flat quote.
    // L-35: a picked UTXO tier rides the same way, as its sat/vB rate.
    const previewOptions =
      feeTierSelection !== undefined
        ? { devnet: devnetEnabled, feeTier: feeTierSelection }
        : selectedUtxoFeeTier !== null
          ? { devnet: devnetEnabled, feeRateSatPerVB: selectedUtxoFeeTier.satPerVByte }
          : { devnet: devnetEnabled };
    if (selectedToken !== null) {
      setPreviewBusy(true);
      try {
        try {
          await (devnetEnabled ? ensureDevnetAdapters() : ensureAdapters());
        } catch {
          setPreview({ ok: false, code: 'adapter-unavailable', reason: 'Balance adapters could not be loaded. Check your connection and retry.' });
          setSummaryVisible(true);
          return;
        }
        const token = selectedToken;
        const result = await previewTokenSendAmount(
          chain,
          token,
          from,
          to,
          amount,
          tokenBalance !== undefined &&
            (tokenBalance.status === 'available' || tokenBalance.status === 'zero')
            ? tokenBalance.value ?? null
            : null,
          previewOptions,
        );
        setPreview(result);
        if (result.ok) enterReview(token, result, to);
        else setSummaryVisible(true);
      } finally {
        setPreviewBusy(false);
      }
      return;
    }
    if (!SIGNING_CHAINS.includes(chain)) {
      setPreview({
        ok: false,
        code: 'adapter-unavailable',
        reason: `Sending on ${config.displayName} isn't available yet. This wallet signs native transfers offline for BTC, TRX, TON, SOL and EVM chains only.`,
      });
      setSummaryVisible(true);
      return;
    }
    setPreviewBusy(true);
    try {
      try {
        await (devnetEnabled ? ensureDevnetAdapters() : ensureAdapters());
      } catch {
        setPreview({ ok: false, code: 'adapter-unavailable', reason: 'Balance adapters could not be loaded. Check your connection and retry.' });
        setSummaryVisible(true);
        return;
      }
      const result = await previewSendAmount(chain, from, to, amount, previewOptions);
      setPreview(result);
      if (result.ok) enterReview(null, result, to);
      else setSummaryVisible(true);
    } finally {
      setPreviewBusy(false);
    }
  }

  // A-7: leaving review abandons the review snapshot with it — a
  // later Review rebuilds the intent from the (possibly edited)
  // details instead of signing against stale ones.
  function handleReviewBack(): void {
    setReviewIntent(null);
    setStep('details');
  }

  // G-02: review-time simulation run (display). Entering review
  // starts the chain simulation for the reviewed send, with the
  // review's own inputs — chain, sender, effective recipient,
  // preview amount, token/mint/decimals, and the preview's gas
  // limit where it has one. A fresh entry clears the previous
  // result and re-runs, so an edited amount or recipient never
  // shows a stale result. Chains with no leg (runSendSimulation
  // returns null) leave the result undefined and the review shows
  // the honest "not available for this chain" note.
  useEffect(() => {
    if (step !== 'review' || preview === null || !preview.ok) return;
    if (from === '' || effectiveRecipient === '') return;
    const seq = ++txSimulationSeq.current;
    setTxSimulation(undefined);
    const gasLimitBaseUnits =
      'gasLimitBaseUnits' in preview ? preview.gasLimitBaseUnits : undefined;
    void runSendSimulation({
      chain,
      from,
      to: effectiveRecipient,
      amountBaseUnits: preview.amountBaseUnits,
      token: selectedToken,
      gasLimitBaseUnits,
      devnet: devnetEnabled,
    }).then((result) => {
      if (txSimulationSeq.current !== seq) return;
      if (result !== null) setTxSimulation(result);
    });
  }, [step, preview, chain, from, effectiveRecipient, selectedToken, devnetEnabled]);

  // Send-flow fix (owner order 2026-11-29): one tap sends. The Send
  // tap simulates, signs AND broadcasts in one go — there is no
  // signed-not-sent step and no second confirmation. A clear broadcast
  // refusal ends on 'broadcast-failed' with "Try sending again", which
  // re-runs this whole function (fresh simulate -> sign -> broadcast
  // with live fees, never a replay of the refused payload); an unknown
  // outcome offers no retry. Devnet still broadcasts immediately
  // after signing, to the test network only.
  async function handleSend(): Promise<void> {
    // Merge 2: BOTH guards. The lock guard is the rebuild's (Lane A2
    // restores the 'locked' VaultState, so the guard and its message
    // are live again); the double-submit guard is repo-study's.
    if (vaultState !== 'unlocked') {
      setSignState({
        status: 'error',
        reason: 'Your wallet is locked. Unlock it to sign.',
      });
      setApprovalStage('review');
      setStep('review');
      return;
    }
    if (
      approvalStage === 'simulating' ||
      approvalStage === 'signing' ||
      approvalStage === 'broadcasting'
    )
      return;
    if (!preview || !preview.ok) return;
    try {
      await (devnetEnabled ? ensureDevnetAdapters() : ensureAdapters());
    } catch {
      setSignState({ status: 'error', reason: "We couldn't load this network's balance. Please retry." });
      setApprovalStage('review');
      setStep('review');
      return;
    }
    const previewOk = preview;
    const token = selectedToken;
    // A-7: signing binds to the intent created when this send
    // entered review. A missing intent means the review snapshot
    // was lost — refuse to sign unbound rather than silently
    // falling back to the signer's self-built intent.
    if (reviewIntent === null) {
      setSignState({
        status: 'error',
        reason:
          'The reviewed transaction is no longer available. Go back and review it again.',
      });
      setApprovalStage('review');
      setStep('review');
      return;
    }
    // A retry from the result step re-runs the whole send: clear the
    // previous broadcast outcome first, so the result shows the send
    // in flight instead of the old failure (and the retry button
    // hides while the fresh send runs).
    setMainnetBroadcast({ status: 'idle' });
    // Send-flow fix: the lifecycle toast starts at the Send tap — it
    // covers the whole single tap (signing + broadcast), so it begins
    // before the simulation, not at a second confirmation that no
    // longer exists.
    txToastRef.current = beginTxLifecycleToast();
    setApprovalStage('simulating');
    // P2-A, M1: the simulation and every signer below use the
    // effective recipient — the resolved address when the user typed
    // an ENS name. P2-A, M2: the simulation re-previews with the
    // picked tier, so it checks the same fee the review showed.
    const simulationOptions =
      feeTierSelection !== undefined
        ? { devnet: devnetEnabled, feeTier: feeTierSelection }
        : { devnet: devnetEnabled };
    const simulation = token !== null
      ? await simulateTokenSend(chain, token, from, effectiveRecipient, amount, simulationOptions)
      : await simulateSend(chain, from, effectiveRecipient, amount, simulationOptions);
    if (!simulation.ok) {
      setSignState({ status: 'error', reason: simulation.reason });
      setApprovalStage('review');
      setStep('review');
      txToastRef.current?.failed();
      txToastRef.current = null;
      return;
    }

    // G-02: tap-time chain simulation — the enforcement gate (R-13).
    // Re-run after the freshness check passes, before any signing,
    // with the same inputs. A revert blocks with the same pattern
    // as the freshness failure above (error + back to review +
    // failed toast) — the Send button stays enabled on a review-time
    // revert precisely because this re-run is the enforcement and
    // chain state may have changed. An unavailable simulation never
    // blocks (the review-time section already warned). An ok
    // refreshes the review-time result with the freshest check. The
    // gas limit is the freshness simulation's re-estimated one when
    // it has it, else the preview's — the limit the signer is about
    // to use.
    const chainSimulation = await runSendSimulation({
      chain,
      from,
      to: effectiveRecipient,
      amountBaseUnits: previewOk.amountBaseUnits,
      token,
      gasLimitBaseUnits:
        simulation.gasLimitBaseUnits ??
        ('gasLimitBaseUnits' in previewOk
          ? previewOk.gasLimitBaseUnits
          : undefined),
      devnet: devnetEnabled,
    });
    if (chainSimulation !== null) {
      if (chainSimulation.status === 'revert') {
        setSignState({
          status: 'error',
          reason: `This send would revert: ${chainSimulation.reason}`,
        });
        setApprovalStage('review');
        setStep('review');
        txToastRef.current?.failed();
        txToastRef.current = null;
        return;
      }
      setTxSimulation(chainSimulation);
    }

    // W-01/W-02: the simulation's re-estimated EVM fields, read here
    // while the narrowing above still holds — the `signTokenSend`
    // function declaration below is hoisted, so TS resets the
    // narrowing inside it and `simulation.*` would not typecheck
    // there. Both signing branches read these locals instead.
    const simulationGasLimit = simulation.gasLimitBaseUnits;
    const simulationMaxFeePerGas = simulation.maxFeePerGasWei;
    const simulationMaxPriorityFee = simulation.maxPriorityFeePerGasWei;

    // One signing branch per token standard. The recipient lives
    // inside the transfer itself (ERC-20/TRC-20 calldata, the SPL
    // instruction, the Jetton message); the fee in the preview is
    // native, the amount is tokens — the two are never added.
    async function signTokenSend(
      mnemonic: string,
      tokenToSend: TokenRecord,
    ): Promise<
      | { ok: true; txHash: string; payload: string; payloadLabel: string }
      | SendFailure
    > {
      const standard = tokenStandardFor(chain);
      if (standard.standard === 'erc20') {
        const adapter = getAdapterForMode(chain, devnetEnabled);
        if (!adapter) throw new Error("Sending isn't available for this network.");
        const inputs = await adapter.getTxInputs(from);
        if (inputs.status !== 'ok') throw new Error(inputs.reason);
        if (inputs.data.kind !== 'nonce') {
          throw new Error(`We couldn't prepare your ${config.displayName} transaction. Please retry.`);
        }
        // W-01/W-02: as the native branch — the per-gas fee and gas
        // limit come from the simulation (re-estimated at Send
        // time), falling back to the details preview, then the
        // picked tier. The tier's total fee is maxFeePerGas x
        // estimated gas PLUS the OP-stack L1 data fee, so recovering
        // the gas price by dividing the total fails on OP-stack
        // chains — and the L1 fee is not part of the signed
        // transaction at all. Without a tier or a carried per-gas
        // fee (flat adapter quote, L2-only) the fee divides exactly
        // by the limit actually used, and the division stays the
        // liveness guard there.
        const gasLimit =
          simulationGasLimit ??
          previewOk.gasLimitBaseUnits ??
          ERC20_GAS_LIMIT.toString();
        const gasPrice =
          simulationMaxFeePerGas ??
          previewOk.maxFeePerGasWei ??
          selectedFeeTier?.maxFeePerGasWei ??
          (() => {
            const fee = BigInt(previewOk.feeBaseUnits);
            const limit = BigInt(gasLimit);
            if (fee % limit !== 0n) {
              throw new Error(
                'Fee quote does not match a transfer at the estimated gas limit.',
              );
            }
            return (fee / limit).toString();
          })();
        const result = await signEvmTokenOffline(
          chain,
          mnemonic,
          getSessionPassphrase(),
          tokenToSend.contract,
          effectiveRecipient,
          previewOk.amountBaseUnits,
          String(inputs.data.nonce),
          gasPrice,
          // W-03: sign from the chosen receive address (default 0).
          {
            devnet: devnetEnabled,
            intent: reviewIntent ?? undefined,
            maxPriorityFeePerGasWei:
              simulationMaxPriorityFee ??
              selectedFeeTier?.maxPriorityFeePerGasWei,
            gasLimitBaseUnits: gasLimit,
            addressIndex: signingIndex,
          },
        );
        if (!result.ok) return result;
        return signedTxResult(result.txHash, result.signedTxHex, 'Signed transaction (hex)');
      }
      if (standard.standard === 'trc20') {
        const header = await getLatestBlockHeader(
          devnetEnabled
            ? { baseUrl: DEVNET_CHAIN_CONFIGS.trx.apiBaseUrl }
            : undefined,
        );
        if (header.status !== 'ok') throw new Error(header.reason);
        const result = await signTrc20Offline(
          mnemonic,
          getSessionPassphrase(),
          tokenToSend.contract,
          effectiveRecipient,
          previewOk.amountBaseUnits,
          header.data,
          // W-03: sign from the chosen receive address (default 0).
          // C-M02: the review-time intent binds the contract, the
          // payee and the amount before any key is derived.
          // 1A-F31: the review intent binds the signed transfer to
          // what the user reviewed.
          { devnet: devnetEnabled, intent: reviewIntent ?? undefined, addressIndex: signingIndex },
        );
        if (!result.ok) return result;
        return signedTxResult(result.txId, result.signedTxJson, 'Signed transaction (JSON)');
      }
      if (standard.standard === 'spl') {
        // Solana: the recipient token account is checked live just
        // before signing, so a race that creates it between preview
        // and sign does not build a transaction that would fail on
        // broadcast (signSplOffline creates it when it is missing).
        const adapter = getAdapterForMode(chain, devnetEnabled);
        if (!adapter) throw new Error("Sending isn't available for this network.");
        const inputs = await adapter.getTxInputs(from);
        if (inputs.status !== 'ok') throw new Error(inputs.reason);
        if (inputs.data.kind !== 'blockhash') {
          throw new Error(`We couldn't prepare your ${config.displayName} transaction. Please retry.`);
        }
        const recipientAta = deriveAssociatedTokenAddress(
          effectiveRecipient,
          tokenToSend.contract,
        );
        if (recipientAta === null) {
          throw new Error('Invalid Solana recipient address.');
        }
        const recipientAtaExists =
          await fetchSolanaAccountExists(recipientAta);
        const result = await signSplOffline(
          mnemonic,
          getSessionPassphrase(),
          tokenToSend.contract,
          effectiveRecipient,
          previewOk.amountBaseUnits,
          tokenToSend.decimals,
          inputs.data.blockhash,
          recipientAtaExists,
          // W-03: sign from the chosen receive address (default 0).
          { devnet: devnetEnabled, account: vaultAccount.account, intent: reviewIntent ?? undefined, addressIndex: signingIndex },
        );
        if (!result.ok) return result;
        return signedTxResult(result.signature, result.signedTxBase64, 'Signed transaction (base64)');
      }
      if (standard.standard === 'jetton') {
        const jettonWallet = await fetchJettonWalletAddress({
          contract: tokenToSend.contract,
          ownerAddress: from,
        });
        if (jettonWallet === null) {
          throw new Error('You have no Jetton wallet for this token yet.');
        }
        const adapter = getAdapterForMode(chain, devnetEnabled);
        if (!adapter) throw new Error("Sending isn't available for this network.");
        const inputs = await adapter.getTxInputs(from);
        if (inputs.status !== 'ok') throw new Error(inputs.reason);
        if (inputs.data.kind !== 'seqno') {
          throw new Error("We couldn't prepare your TON transaction. Please retry.");
        }
        const result = await signJettonOffline(
          mnemonic,
          getSessionPassphrase(),
          jettonWallet,
          effectiveRecipient,
          previewOk.amountBaseUnits,
          inputs.data.seqno,
          // W-03: sign from the chosen receive address (default 0).
          // C-M02: the review-time intent binds the Jetton master,
          // the payee and the amount before any key is derived.
          // 1A-F31: the review intent binds the signed transfer to
          // what the user reviewed.
          // R45 (Lane D2): the version the adapter read travels with
          // the seqno — the signer signs V4R2 only and refuses any
          // other version loudly instead of assuming V4R2.
          { walletVersion: inputs.data.walletVersion, devnet: devnetEnabled, account: vaultAccount.account, intent: reviewIntent ?? undefined, tokenContract: tokenToSend.contract, addressIndex: signingIndex },
        );
        if (!result.ok) return result;
        return signedTxResult(result.messageHash, result.signedBocBase64, 'Signed message (base64 BOC)');
      }
      throw new Error(`Token sending on ${config.displayName} isn't available yet.`);
    }

    setApprovalStage('signing');
    setSignState({ status: 'signing' });
    try {
      const signed = await withMnemonicAsync(async (mnemonic) => {
        if (token !== null) return signTokenSend(mnemonic, token);
        const adapter = getAdapterForMode(chain, devnetEnabled);
        if (!adapter) throw new Error("Sending isn't available for this network.");
        if (isEvmTxChain(chain)) {
          const inputs = await adapter.getTxInputs(from);
          if (inputs.status !== 'ok') throw new Error(inputs.reason);
          if (inputs.data.kind !== 'nonce') {
            throw new Error(`We couldn't prepare your ${config.displayName} transaction. Please retry.`);
          }
          // W-01/W-02: the per-gas fee and gas limit come from the
          // simulation (re-estimated at Send time), falling back to
          // the details preview, then the picked tier. The tier's
          // total fee is maxFeePerGas x estimated gas PLUS the
          // OP-stack L1 data fee, so recovering the gas price by
          // dividing the total fails on OP-stack chains (the L1 fee
          // is not a multiple of the gas limit) — and the L1 fee is
          // not part of the signed transaction at all. Without a
          // tier or a carried per-gas fee (flat adapter quote,
          // L2-only) the fee divides exactly by the limit actually
          // used, and the division stays the liveness guard there.
          // The signer builds a type-2 transaction from the tier's
          // max fee + priority fee; the limit is the estimate, not
          // the old fixed 21,000.
          const gasLimit =
            simulationGasLimit ??
            previewOk.gasLimitBaseUnits ??
            '21000';
          const gasPrice =
            simulationMaxFeePerGas ??
            previewOk.maxFeePerGasWei ??
            selectedFeeTier?.maxFeePerGasWei ??
            (() => {
              const fee = BigInt(previewOk.feeBaseUnits);
              const limit = BigInt(gasLimit);
              if (fee % limit !== 0n) {
                throw new Error(
                  'Fee quote does not match a transfer at the estimated gas limit.',
                );
              }
              return (fee / limit).toString();
            })();
          const result = await signEvmOffline(
            chain,
            mnemonic,
            getSessionPassphrase(),
            effectiveRecipient,
            previewOk.amountBaseUnits,
            String(inputs.data.nonce),
            gasPrice,
            // W-03: sign from the chosen receive address (default 0).
            {
              devnet: devnetEnabled,
              intent: reviewIntent ?? undefined,
              maxPriorityFeePerGasWei:
                simulationMaxPriorityFee ??
                selectedFeeTier?.maxPriorityFeePerGasWei,
              gasLimitBaseUnits: gasLimit,
              addressIndex: signingIndex,
            },
          );
          if (!result.ok) return result;
          return signedTxResult(result.txHash, result.signedTxHex, 'Signed transaction (hex)');
        }
        if (chain === 'btc') {
          const inputs = await adapter.getTxInputs(from);
          if (inputs.status !== 'ok') throw new Error(inputs.reason);
          if (inputs.data.kind !== 'utxo') {
            throw new Error("We couldn't prepare your Bitcoin transaction. Please retry.");
          }
          const fee = await adapter.estimateFee();
          if (fee.status !== 'ok') throw new Error(fee.reason);
          const result = await signBtcOffline(
            mnemonic,
            getSessionPassphrase(),
            effectiveRecipient,
            previewOk.amountBaseUnits,
            inputs.data.utxos,
            fee.data.feeBaseUnits,
            from,
            // W-03: sign from the chosen receive address (default 0).
          {
            devnet: devnetEnabled,
            addressIndex: signingIndex,
            intent: reviewIntent ?? undefined,
          },
          );
          if (!result.ok) return result;
          return signedTxResult(result.txHash, result.signedTxHex, 'Signed transaction (hex)');
        }
        if (chain === 'trx') {
          const header = await getLatestBlockHeader(
            devnetEnabled
              ? { baseUrl: DEVNET_CHAIN_CONFIGS.trx.apiBaseUrl }
              : undefined,
          );
          if (header.status !== 'ok') throw new Error(header.reason);
          const result = await signTrxOffline(
            mnemonic,
            getSessionPassphrase(),
            effectiveRecipient,
            previewOk.amountBaseUnits,
            header.data,
            // W-03: sign from the chosen receive address (default 0).
          {
            devnet: devnetEnabled,
            addressIndex: signingIndex,
            intent: reviewIntent ?? undefined,
          },
          );
          if (!result.ok) return result;
          return signedTxResult(result.txId, result.signedTxJson, 'Signed transaction (JSON)');
        }
        if (chain === 'sol') {
          const inputs = await adapter.getTxInputs(from);
          if (inputs.status !== 'ok') throw new Error(inputs.reason);
          if (inputs.data.kind !== 'blockhash') {
            throw new Error(`We couldn't prepare your ${config.displayName} transaction. Please retry.`);
          }
          const result = await signSolOffline(
            mnemonic,
            getSessionPassphrase(),
            effectiveRecipient,
            previewOk.amountBaseUnits,
            inputs.data.blockhash,
            // W-03: sign from the chosen receive address (default 0).
          { devnet: devnetEnabled, account: vaultAccount.account, intent: reviewIntent ?? undefined, addressIndex: signingIndex },
          );
          if (!result.ok) return result;
          return signedTxResult(result.signature, result.signedTxBase64, 'Signed transaction (base64)');
        }
        const inputs = await adapter.getTxInputs(from);
        if (inputs.status !== 'ok') throw new Error(inputs.reason);
        if (inputs.data.kind !== 'seqno') {
          throw new Error("We couldn't prepare your TON transaction. Please retry.");
        }
        const result = await signTonOffline(
          mnemonic,
          getSessionPassphrase(),
          effectiveRecipient,
          previewOk.amountBaseUnits,
          inputs.data.seqno,
          // W-03: sign from the chosen receive address (default 0).
          {
            // R45 (Lane D2): the version the adapter read travels with
            // the seqno — the signer signs V4R2 only and refuses any
            // other version loudly instead of assuming V4R2.
            walletVersion: inputs.data.walletVersion,
            devnet: devnetEnabled,
            account: vaultAccount.account,
            addressIndex: signingIndex,
            intent: reviewIntent ?? undefined,
          },
        );
        if (!result.ok) return result;
        return signedTxResult(result.messageHash, result.signedBocBase64, 'Signed message (base64 BOC)');
      });
      if (!signed.ok) {
        setSignState({ status: 'error', reason: signed.reason });
        // A failed sign returns to review so the send can be tried
        // again — the Send button is only enabled at the review stage.
        setApprovalStage('review');
        setStep('review');
        txToastRef.current?.failed();
        txToastRef.current = null;
        return;
      }
      setSignState({
        status: 'signed',
        txHash: signed.txHash,
        payload: signed.payload,
        payloadLabel: signed.payloadLabel,
      });
      setStep('result');
      if (devnetEnabled) {
        // TEMPORARY devnet mode: broadcast the signed transaction to the
        // test network. broadcastSignedDevnet asserts devnet mode, a
        // devnet networkId and a non-test provenance before any write.
        setApprovalStage('broadcast-devnet');
        setDevnetBroadcast({ status: 'broadcasting' });
        try {
          const broadcast = await broadcastSignedDevnet(chain, signed.payload, {
            devnet: true,
            messageHash: signed.txHash,
          });
          recordPendingBroadcastDevnet({ txHash: broadcast.txHash, chain });
          setDevnetBroadcast({
            status: 'submitted',
            txHash: broadcast.txHash,
            explorerUrl: broadcast.explorerUrl,
          });
          // Lane P2-B (M4): the broadcast landed — the toast moves to
          // "Transaction submitted / Waiting for confirmation…" with
          // the hash and explorer link, and starts polling for the
          // confirmation in the background.
          txToastRef.current?.submitted({
            chain,
            txHash: broadcast.txHash,
            explorerUrl: broadcast.explorerUrl,
            devnet: true,
          });
        } catch (error) {
          setDevnetBroadcast({
            status: 'error',
            reason:
              error instanceof Error
                ? humanReasonMessage(error.message, 'general')
                : 'Broadcast failed.',
          });
          txToastRef.current?.failed();
          txToastRef.current = null;
        }
      } else {
        // Send-flow fix (owner order 2026-11-29): one tap sends — the
        // broadcast follows signing in the same tap, never on a second
        // confirmation. The lifecycle toast started at the Send tap,
        // so no second toast begins here.
        setMainnetBroadcast({ status: 'broadcasting' });
        setApprovalStage('broadcasting');
        try {
          const broadcast: MainnetBroadcastResult = await broadcastSigned(
            chain,
            signed.payload,
          );
          if (broadcast.status === 'unsupported') {
            dismissLifecycleToast();
            setMainnetBroadcast({
              status: 'unsupported',
              reason: humanReasonMessage(broadcast.reason, 'general'),
            });
            setApprovalStage('broadcast-failed');
            return;
          }
          recordPendingBroadcast({ txHash: broadcast.txHash, chain });
          setMainnetBroadcast({
            status: 'submitted',
            txHash: broadcast.txHash,
            explorerUrl: broadcast.explorerUrl,
          });
          setApprovalStage('sent');
          if (broadcast.explorerUrl !== null) {
            txToastRef.current?.submitted({
              chain,
              txHash: broadcast.txHash,
              explorerUrl: broadcast.explorerUrl,
              devnet: false,
            });
          } else {
            // No explorer link for this chain: the toast cannot offer a
            // "View on Explorer" action, so dismiss its "Waiting for
            // wallet…" instead of leaving it hanging. The result step
            // itself carries the hash.
            dismissLifecycleToast();
          }
        } catch (error: unknown) {
          const reason =
            error instanceof Error ? error.message : 'Broadcast failed.';
          const unknownOutcome = isUnknownBroadcastOutcome(reason);
          if (unknownOutcome) {
            // The transaction may have landed: record it pending so the
            // ambiguous broadcast is not forgotten (reconciled on load).
            recordPendingBroadcast({ txHash: signed.txHash, chain });
            // Do NOT fail the toast: "failed" claims the transaction
            // never landed, which is exactly what is unknown here. The
            // result step carries the check-first guidance instead.
            dismissLifecycleToast();
          } else {
            txToastRef.current?.failed();
            txToastRef.current = null;
          }
          setMainnetBroadcast({
            status: 'error',
            reason: humanReasonMessage(reason, 'general'),
            unknownOutcome,
          });
          setApprovalStage('broadcast-failed');
        }
      }
    } catch (error: unknown) {
      setSignState({
        status: 'error',
        reason:
          error instanceof Error
            ? humanReasonMessage(error.message, 'general')
            : 'Signing failed.',
      });
      setApprovalStage('review');
      setStep('review');
      txToastRef.current?.failed();
      txToastRef.current = null;
    }
  }

  // Broadcast-outcome classification: wallet/broadcast-outcome.ts
  // (shared with Swap; unknown = check first, never blind retry).

  // Send-flow fix: the lifecycle toast's dismiss helper — used when
  // the broadcast ends without a submitted hash (an unsupported
  // chain, an unknown outcome, or no explorer link for the toast's
  // "View on Explorer" action). A submitted broadcast records the
  // pending broadcast (so an ambiguous outcome is never forgotten)
  // and moves the toast to submitted; a chain without broadcast
  // reports 'unsupported' and the result step shows the guided path.
  function dismissLifecycleToast(): void {
    if (txToastRef.current !== null) {
      toast.dismiss(txToastRef.current.id);
      txToastRef.current = null;
    }
  }

  async function copyPayload(): Promise<void> {
    if (signState.status !== 'signed') return;
    // Iter77: shared copy path with fallback — where
    // navigator.clipboard is absent this used to return
    // silently, leaving the signed transaction uncopied with
    // no sign why.
    if (await copyTextToClipboard(signState.payload)) {
      setCopied(true);
      // Iter56: reset after 2 s, like every other copy button.
      window.setTimeout(() => setCopied(false), 2000);
    } else {
      setCopied(false);
    }
  }

  const [feeEstimate, setFeeEstimate] = useState<
    | {
        ok: true;
        feeBaseUnits: string;
        note: string;
        // The adapter's unit: 'wei' (EVM), 'lamports' (SOL), 'sun'
        // (TRON token sends), 'sat/vB' (BTC/LTC/DOGE rate), 'SUN per
        // unit of energy' (TRON native rate). The fee display sorts
        // amounts from rates on it (see wallet/fee-display.ts) — a
        // rate must never be formatted as an amount.
        unit: string;
        feeUnknown?: boolean;
      }
    | { ok: false; reason: string }
    | null
  >(null);

  // P2-A, M2: live fee data for the tier selector. The EVM adapter
  // reads estimateFeesPerGas on the chain's RPC; the BTC adapter
  // reads the mempool's fee targets (L-35). A chain without tiers
  // (or a failed read) leaves the selector off and the flat fee
  // stands — tiers are never derived from a guessed number.
  useEffect(() => {
    // P2-A, M2/M3: tiers are fetched on the details step, but the last
    // fetched tiers are KEPT when the flow moves to review — the
    // review fee was quoted from that tier, so the breakdown's Max /
    // Priority rows must read the same tier instead of falling back
    // to a gas price recovered by division (which has no priority
    // component). A chain with neither tier shape clears both;
    // picking a chain or returning to details re-fetches.
    if (!isEvmTxChain(chain) && chain !== 'btc') {
      setFeeTierBase(null);
      setUtxoFeeTierBase(null);
      return;
    }
    if (step !== 'details') return;
    let cancelled = false;
    setFeeTierBase(null);
    setUtxoFeeTierBase(null);
    void (async () => {
      // Send-fix gas (Lane C): the adapter registry loads lazily
      // (dynamic import + registerAllAdapters), and this effect reads
      // it synchronously — on a fresh boot the effect fires before
      // registration and the tiers never appear (no re-run trigger).
      // Ensure the adapters first so the tiers load on first visit.
      await (devnetEnabled ? ensureDevnetAdapters() : ensureAdapters());
      if (cancelled) return;
      const adapter = getAdapterForMode(chain, devnetEnabled);
      // L-35: BTC loads its UTXO tiers (live sat/vB rates) the same
      // way EVM loads its gas tiers.
      if (chain === 'btc') {
        if (adapter?.estimateUtxoFeeTiers === undefined) {
          if (!cancelled) setUtxoFeeTierBase(null);
          return;
        }
        const result = await adapter.estimateUtxoFeeTiers();
        if (cancelled) return;
        setUtxoFeeTierBase(result.status === 'ok' ? result.data : null);
        return;
      }
      if (adapter?.estimateFeeTiers === undefined) {
        if (!cancelled) setFeeTierBase(null);
        return;
      }
      const result = await adapter.estimateFeeTiers();
      if (cancelled) return;
      setFeeTierBase(
        result.status === 'ok'
          ? {
              maxFeePerGasWei: result.data.maxFeePerGasWei,
              maxPriorityFeePerGasWei: result.data.maxPriorityFeePerGasWei,
              l1FeeNativeWei: result.data.l1FeeNativeWei,
              l1FeeTokenWei: result.data.l1FeeTokenWei,
              l1FeeUnavailable: result.data.l1FeeUnavailable,
            }
          : null,
      );
    })();
    return () => {
      cancelled = true;
    };
  }, [step, chain, devnetEnabled]);

  useEffect(() => {
    if (step !== 'details') return;
    let cancelled = false;
    setFeeEstimate(null);
    // P2-A, M2: when tiers are loaded for an EVM chain, the selected
    // tier IS the fee — its max fee x the gas limit, no adapter call
    // needed. The fee line, Max and the preview all read this one
    // estimate, so they agree. Native and token alike: the tier's
    // feeBaseUnits already carries the right gas limit.
    if (feeTiers !== null && selectedFeeTier !== null) {
      setFeeEstimate({
        ok: true,
        feeBaseUnits: selectedFeeTier.feeBaseUnits,
        note: `${selectedFeeTier.label} tier at ${formatGwei(selectedFeeTier.maxFeePerGasWei)} Gwei max fee; it may change before signing.`,
        unit: 'wei',
      });
      return;
    }
    // L-35: when UTXO tiers are loaded for BTC, the selected tier's
    // rate IS the fee estimate — the preview plans the fee from it,
    // so the line, Max and the review all read this one rate.
    // (A total needs the vsize, which the preview computes.)
    if (utxoFeeTiers !== null && selectedUtxoFeeTier !== null) {
      setFeeEstimate({
        ok: true,
        feeBaseUnits: selectedUtxoFeeTier.satPerVByte,
        note: `${selectedUtxoFeeTier.label} tier at ${selectedUtxoFeeTier.satPerVByte} sat/vB; the final fee depends on the transaction size, and it may change before signing.`,
        unit: 'sat/vB',
      });
      return;
    }
    // 1B-F46: the estimate below is a network call, debounced 600 ms
    // like the Swap auto-quote and the ENS resolver on this screen —
    // every keystroke in the amount or recipient field used to re-run
    // it at once. The timer is cleared when the inputs change again,
    // so only the settled values fetch. The tier branch above stays
    // immediate: it needs no network call.
    const timer = setTimeout(() => {
      void (async () => {
        // Send-fix gas (Lane C): same lazy-registry race as the tier
        // effect above — ensure the adapters before reading them.
        await (devnetEnabled ? ensureDevnetAdapters() : ensureAdapters());
        if (cancelled) return;
        if (selectedToken !== null) {
          // Token sends: the fee is native (gas / energy / SOL signatures
          // / unknown for TON) — estimateTokenSendFee quotes it per
          // standard. The amount itself is tokens; the fee never comes
          // out of it.
          // Solana only: pass the recipient so the rent is exact (the
          // recipient token account is checked live); other chains
          // ignore the extra argument. TRON only: pass the sender and
          // the amount as well, so the energy is estimated live per
          // transfer (audit W-10) instead of the upper bound.
          const result = await estimateTokenSendFee(chain, selectedToken, {
            devnet: devnetEnabled,
          }, recipient, undefined, from === '' ? undefined : from, amountBaseUnits ?? undefined);
          if (cancelled) return;
          setFeeEstimate(
            result.ok
              ? {
                  ok: true,
                  feeBaseUnits: result.feeBaseUnits,
                  note: result.feeNote,
                  // Token fees are native amounts in the chain's unit
                  // (EVM wei, SOL lamports, TRON SUN); TON reports an
                  // unknown fee, so the unit never renders as an amount.
                  unit:
                    chain === 'sol'
                      ? 'lamports'
                      : chain === 'trx'
                        ? 'sun'
                        : 'wei',
                  feeUnknown: result.feeUnknown ?? false,
                }
              : { ok: false, reason: humanReasonMessage(result.reason, 'general') },
          );
          return;
        }
        const adapter = getAdapterForMode(chain, devnetEnabled);
        if (!adapter) {
          if (!cancelled) setFeeEstimate({ ok: false, reason: "A fee estimate isn't available for this network." });
          return;
        }
        const result = await adapter.estimateFee();
        if (cancelled) return;
        setFeeEstimate(
          result.status === 'ok'
            ? {
                ok: true,
                feeBaseUnits: result.data.feeBaseUnits,
                note: result.data.note,
                unit: result.data.unit,
              }
            // Lane D: the adapter reason is a machine code (a TRON
            // getchainparameters 429 surfaced here as a bare 'HTTP 429').
            // No screen renders a raw reason (wallet-context rule) —
            // map it to the human sentence first.
            : { ok: false, reason: humanReasonMessage(result.reason, 'general') },
        );
      })();
    }, 600);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [step, chain, selectedToken, devnetEnabled, recipient, feeTiers, feeTierId, selectedFeeTier, utxoFeeTiers, selectedUtxoFeeTier, from, amountBaseUnits]);

  // Max preserves the fee reserve. The EVM path uses a flat native fee estimate
  // (the selected fee tier's fee, plus the maxSendReserveWei safety reserve;
  // the flat-quote path subtracts the fee estimate): BTC quotes a sat/vB rate,
  // TRX quotes SUN per unit of energy, and TON has no fee estimate — for those
  // chains Max stays disabled with the honest reason, per spec §8.
  const maxInfo = ((): { enabled: false; reason: string } | { enabled: true; maxBaseUnits: string; reserveBaseUnits: string } => {
    if (selectedToken !== null) {
      // Max for a token is the full token balance: the fee is paid in
      // the native coin, so no fee reserve comes out of the token
      // amount. The preview still refuses when the native balance
      // does not cover the fee.
      if (tokenBalance === undefined || (tokenBalance.status !== 'available' && tokenBalance.status !== 'zero')) {
        return { enabled: false, reason: 'Max is unavailable: the token balance is not loaded yet.' };
      }
      if (BigInt(tokenBalance.value ?? '0') <= 0n) {
        return { enabled: false, reason: 'Max is unavailable: the token balance is zero.' };
      }
      return { enabled: true, maxBaseUnits: tokenBalance.value ?? '0', reserveBaseUnits: '0' };
    }
    if (chain === 'ton') return { enabled: false, reason: 'Max is unavailable: no fee estimate is available for TON.' };
    if (chain === 'btc') return { enabled: false, reason: 'Max is unavailable: the Bitcoin fee is a rate, and the planned fee depends on the transaction.' };
    if (chain === 'trx') return { enabled: false, reason: 'Max is unavailable: TRON fees depend on energy use, not a flat fee.' };
    if (balance.status !== 'available' && balance.status !== 'zero') return { enabled: false, reason: 'Max is unavailable: the balance is not loaded yet.' };
    if (!feeEstimate || !feeEstimate.ok) return { enabled: false, reason: 'Max is unavailable: the fee estimate is not loaded yet.' };
    // Send-flow fix (Lane A): Max leaves a safety reserve for the
    // OP-stack L1 data fee — see maxSendReserveWei in
    // wallet/fee-tiers.ts. The tier's fee is used directly (not the
    // feeEstimate state) so a tier change cannot leave a stale flat
    // fee behind for one render.
    if (selectedFeeTier !== null) {
      if (selectedFeeTier.l1FeeUnavailable === true) {
        return { enabled: false, reason: 'Max is unavailable: the L1 data fee could not be read for this network, so the full fee is unknown.' };
      }
      const reserve = maxSendReserveWei(selectedFeeTier);
      const remaining = BigInt(balance.value ?? '0') - BigInt(selectedFeeTier.feeBaseUnits) - reserve;
      if (remaining <= 0n) return { enabled: false, reason: 'Max is unavailable: the balance does not cover the estimated fee and the safety reserve.' };
      return { enabled: true, maxBaseUnits: remaining.toString(), reserveBaseUnits: reserve.toString() };
    }
    // Flat-quote path (no tier selected): the flat fee is L2-only,
    // so on an OP-stack chain the L1 fee is unknown — Max stays
    // disabled rather than guessing a reserve. Chains with no L1
    // fee keep the old behaviour (reserve 0).
    const evmChainId = chainConfig(chain).evmChainId;
    if (isEvmTxChain(chain) && evmChainId !== null && isOpStackChainId(evmChainId)) {
      return { enabled: false, reason: 'Max is unavailable: the L1 data fee is unknown for this network, so the full fee cannot be covered safely.' };
    }
    const remaining = BigInt(balance.value ?? '0') - BigInt(feeEstimate.feeBaseUnits);
    if (remaining <= 0n) return { enabled: false, reason: 'Max is unavailable: the balance does not cover the estimated fee.' };
    return { enabled: true, maxBaseUnits: remaining.toString(), reserveBaseUnits: '0' };
  })();

  function handleMax(): void {
    if (!maxInfo.enabled) return;
    const maxBase = BigInt(maxInfo.maxBaseUnits);
    const decimals = selectedToken?.decimals ?? CHAIN_DECIMALS[chain];
    const divisor = 10n ** BigInt(decimals);
    const whole = maxBase / divisor;
    const frac = (maxBase % divisor).toString().padStart(decimals, '0').replace(/0+$/, '');
    setAmount(frac ? `${whole}.${frac}` : `${whole}`);
  }

  // Review display values. A token preview shows the token amount
  // and "{amount} + {fee}" — the fee is native and the amount is
  // tokens, so the two are never added into one total; a native
  // preview shows its totalBaseUnits. A token preview has no
  // totalBaseUnits, so the native branch narrows on the property
  // itself ('totalBaseUnits' in preview). The native cost of a token
  // send is the fee plus the rent (creating a recipient token account
  // on Solana); every other chain reports rent '0', so this changes
  // nothing for them. The attached TON amount stays out of the total,
  // as before — its feeNote explains it.
  const reviewNativeCostBaseUnits =
    preview !== null &&
    preview.ok &&
    selectedToken !== null &&
    'rentBaseUnits' in preview
      ? (BigInt(preview.feeBaseUnits) + BigInt(preview.rentBaseUnits)).toString()
      : null;
  const reviewAmountText =
    preview !== null && preview.ok
      ? selectedToken !== null
        ? formatNativeWithSymbol(preview.amountBaseUnits, selectedToken.decimals, selectedToken.symbol)
        : formatNativeWithSymbol(preview.amountBaseUnits, CHAIN_DECIMALS[chain], config.symbol)
      : '';
  const reviewTotalText =
    preview !== null && preview.ok
      ? preview.feeUnknown
        ? `${reviewAmountText} + network fee`
        : 'totalBaseUnits' in preview
          ? formatNativeWithSymbol(preview.totalBaseUnits, CHAIN_DECIMALS[chain], config.symbol)
          : `${reviewAmountText} + ${formatNativeWithSymbol(reviewNativeCostBaseUnits ?? preview.feeBaseUnits, CHAIN_DECIMALS[chain], config.symbol)}`
      : '';
  // Fiat equivalent of the reviewed amount, same feed and rules as the
  // details step (mainnet only, fresh quote only, never invented).
  const reviewFiatAmount =
    preview !== null && preview.ok
      ? fiatTextForBaseUnits(
          preview.amountBaseUnits,
          selectedToken?.decimals ?? CHAIN_DECIMALS[chain],
          priceEntry,
        )
      : null;

  // Lane 6 (UX-major programme): the fee's own display shape and fiat
  // value. The fee is always paid in the native coin — even for token
  // sends — so the fiat comes from the NATIVE feed entry, not the
  // token one. Null when there is no fresh quote, when the fee is a
  // rate (BTC sat/vB, TRON native energy), or when it is unknown
  // (TON): never an invented dollar figure. The review fee includes
  // the SOL rent where the preview reports it (reviewNativeCost).
  const nativePriceEntry: PriceEntry | undefined = pricesState.entries[chain];
  const feeDisplay =
    feeEstimate !== null && feeEstimate.ok
      ? describeFeeEstimate(feeEstimate)
      : null;
  const feeFiatText =
    feeDisplay !== null && feeDisplay.kind === 'amount' && feeEstimate?.ok
      ? fiatTextForBaseUnits(
          feeEstimate.feeBaseUnits,
          CHAIN_DECIMALS[chain],
          nativePriceEntry,
        )
      : null;
  const reviewFeeFiatText =
    preview !== null && preview.ok && !preview.feeUnknown
      ? fiatTextForBaseUnits(
          reviewNativeCostBaseUnits ?? preview.feeBaseUnits,
          CHAIN_DECIMALS[chain],
          nativePriceEntry,
        )
      : null;

  // P2-A, M3: the review fee breakdown — total by default, the
  // composition on expand (see send-review.tsx). The BTC/TRX rate
  // comes from the details-step estimate, which is still in state on
  // the review step; the SOL rent from the preview; the EVM tier
  // from the picked tier. Empty when the fee is unknown (TON) or the
  // preview failed — the review then shows no breakdown, never a
  // guessed one.
  const reviewFeeRate =
    feeEstimate !== null &&
    feeEstimate.ok &&
    (feeEstimate.unit === 'sat/vB' ||
      feeEstimate.unit.toLowerCase().includes('energy'))
      ? { rateBaseUnits: feeEstimate.feeBaseUnits, rateUnit: feeEstimate.unit }
      : null;
  const reviewFeeBreakdown =
    preview !== null && preview.ok && !preview.feeUnknown
      ? buildFeeBreakdown({
          chain,
          isToken: selectedToken !== null,
          tier: isEvmTxChain(chain) ? selectedFeeTier : null,
          feeBaseUnits: preview.feeBaseUnits,
          gasLimitBaseUnits:
            'gasLimitBaseUnits' in preview
              ? preview.gasLimitBaseUnits
              : undefined,
          rentBaseUnits:
            'rentBaseUnits' in preview ? preview.rentBaseUnits : undefined,
          rateBaseUnits: reviewFeeRate?.rateBaseUnits,
          rateUnit: reviewFeeRate?.rateUnit,
          energyUnits:
            'energyUnits' in preview ? preview.energyUnits : undefined,
          energyLive:
            'energyLive' in preview ? preview.energyLive : undefined,
        })
      : [];

  // Contract call for the review screen's clear-signing section: an
  // ERC-20 token send calls the token contract with
  // transfer(recipient, amount) calldata — the same calldata the
  // signer builds. Built only when the preview, token and chain are
  // all valid; any failure leaves the section off rather than
  // breaking the review.
  let reviewContractCall: ClearSigningInput | undefined;
  if (
    preview !== null &&
    preview.ok &&
    selectedToken !== null &&
    tokenStandardFor(chain).standard === 'erc20'
  ) {
    const evmChainId = chainConfig(chain).evmChainId;
    if (evmChainId !== null) {
      try {
        reviewContractCall = {
          chainId: evmChainId,
          contract: selectedToken.contract,
          data: buildErc20TransferData(effectiveRecipient, preview.amountBaseUnits),
          token: {
            decimals: selectedToken.decimals,
            symbol: selectedToken.symbol,
          },
        };
      } catch {
        reviewContractCall = undefined;
      }
    }
  }

  // G-02: the Solana observed recipient amount, in display form,
  // for the review's Simulation section ("Recipient receives X, as
  // observed in the simulation"). Only the Solana engine ever sets
  // an observed amount — a plain eth_call cannot trace balance
  // changes, so the EVM leg never has one.
  const simulationObservedAmount =
    txSimulation !== undefined &&
    txSimulation.status === 'ok' &&
    txSimulation.observedRecipientAmountBaseUnits !== undefined
      ? formatNativeWithSymbol(
          txSimulation.observedRecipientAmountBaseUnits,
          selectedToken?.decimals ?? CHAIN_DECIMALS[chain],
          selectedToken?.symbol ?? config.symbol,
        )
      : undefined;

  if (chainsWithWallet.length === 0 || !from) {
    // Locked vault, no addresses in state (UI/UX round 2, deep-link
    // fix): the vault exists — the header says so — so "No wallet
    // yet" is the wrong message here. The link waits until the vault
    // is unlocked; the lock screen returns to this URL, and the apply
    // effect above then prefills.
    if (vaultState === 'locked') {
      return (
        <div className="space-y-6">
          <PageHeader title="Send" />
          {pendingLink !== null && pendingLinkSummary(pendingLink)}
          <p className="text-sm leading-5 text-muted-foreground">
            Locked.
          </p>
          <div className="flex flex-wrap gap-3">
            <Link
              to="/lock"
              aria-label="Unlock your wallet"
              className="inline-flex min-h-11 items-center text-base font-medium text-link underline underline-offset-4"
            >
              Unlock
            </Link>
          </div>
          {/* B1 fix (2026-12-10): /send keeps the shell now, so the
              gate is no longer a dead end — but the back link stays
              as the in-flow way back, same as the watch-only gate
              below. */}
          <p className="text-sm leading-5">
            <Link
              to="/"
              aria-label="Back to Home"
              className="inline-flex min-h-11 min-w-11 items-center justify-center font-medium text-ink underline underline-offset-4"
            >
              Home
            </Link>
          </p>
        </div>
      );
    }
    // Deep Audit 2 (U-SEND-WO): a watch-only wallet IS imported —
    // "No wallet yet" is false and Import cannot fix it (a watched
    // wallet can never send). Say so plainly, with the actions that
    // can: create a vault wallet, or manage the watched wallets.
    if (hasWatchOnly) {
      return (
        <div className="space-y-6">
          <PageHeader title="Send" />
          {pendingLink !== null && pendingLinkSummary(pendingLink)}
          <p className="text-sm leading-5 text-muted-foreground">
            Watch-only — can&apos;t send.
          </p>
          <div className="flex flex-wrap gap-3">
            <Button asChild size="lg">
              <Link to="/create-wallet">Create a wallet</Link>
            </Button>
            <Button asChild variant="secondary" size="md">
              <Link to="/wallets" aria-label="Manage watched wallets">
                Manage wallets
              </Link>
            </Button>
          </div>
          {/* Detail+proportion programme: the gate was a dead end
              when /send hid the nav — no sidebar, no bottom nav,
              only the header account link or browser back out. A back
              link gives the way out in-flow, and the card names what
              a watch-only wallet CAN do, so the page is not three
              elements over a ~600 px void. (B1 fix, 2026-12-10: the
              nav is back on /send; the back link stays.) */}
          <p className="text-sm leading-5">
            <Link
              to="/"
              aria-label="Back to Home"
              className="inline-flex min-h-11 min-w-11 items-center justify-center font-medium text-ink underline underline-offset-4"
            >
              Home
            </Link>
          </p>
          <p className="flex flex-wrap gap-x-5 gap-y-1 text-base">
            <Link to="/receive" className="inline-flex min-h-11 min-w-11 items-center justify-center font-medium text-ink underline underline-offset-4">Receive</Link>
            <Link to="/track" className="inline-flex min-h-11 min-w-11 items-center justify-center font-medium text-ink underline underline-offset-4">Track</Link>
            <Link to="/transactions" className="inline-flex min-h-11 min-w-11 items-center justify-center font-medium text-ink underline underline-offset-4">Activity</Link>
          </p>
        </div>
      );
    }
    return (
      <div className="space-y-6">
        <PageHeader title="Send" />
        {pendingLink !== null && pendingLinkSummary(pendingLink)}
        <p className="text-sm leading-5 text-muted-foreground">
          No wallet yet.
        </p>
        <div className="flex flex-wrap gap-3">
          <Button asChild size="lg">
            <Link to="/create-wallet">Create a wallet</Link>
          </Button>
          <Button asChild variant="secondary" size="md">
            <Link to="/import-wallet">Import a wallet</Link>
          </Button>
        </div>
        {/* Detail+proportion programme: the gate used to be a dead
            end when /send hid the nav, so it needs its own way back
            — same back link as the watch-only gate above. (B1 fix,
            2026-12-10: the nav is back on /send; the back link
            stays.) */}
        <p className="text-sm leading-5">
          <Link
            to="/"
            className="inline-flex min-h-11 min-w-11 items-center justify-center font-medium text-ink underline underline-offset-4"
          >
            Back to Home
          </Link>
        </p>
        {pendingLink !== null && (
          <p className="text-sm leading-5 text-muted-foreground">
            Saved for when your wallet is ready.
          </p>
        )}
      </div>
    );
  }

  // Wallet chooser (UI/UX round 2, deep-link fix): more than one
  // vault account, and the link has not picked one yet. The current
  // account shows its address on the link's chain; the other
  // accounts' addresses appear once they are chosen (only the
  // selected account's addresses are in state).
  if (
    pendingLink !== null &&
    vaultState === 'unlocked' &&
    vaultAccounts.length > 1 &&
    selectVaultAccount !== undefined &&
    chosenAccount === null
  ) {
    return (
      <div className="space-y-6">
        <PageHeader title="Send" />
        {pendingLinkSummary(pendingLink)}
        <p className="text-sm leading-5 text-muted-foreground">
          Which wallet?
        </p>
        <ul className="space-y-2">
          {vaultAccounts.map((account) => {
            const isCurrent = account === vaultAccount?.account;
            const address = isCurrent
              ? (vaultAddresses[pendingLink.chain] ?? [])[0]
              : undefined;
            return (
              <li key={account}>
                <button
                  type="button"
                  disabled={switchingAccount}
                  onClick={() => void chooseAccountForLink(account)}
                  className="flex w-full flex-col gap-1 rounded-flat-sm border border-ink bg-paper p-3 text-left text-ink disabled:opacity-60"
                >
                  <span className="text-base font-semibold">
                    {displayAccountName(account, vaultAccountNames)}
                    {isCurrent ? ' · Current' : ''}
                  </span>
                  {address !== undefined && (
                    <span className="break-all font-mono text-sm">{address}</span>
                  )}
                </button>
              </li>
            );
          })}
        </ul>
        {switchingAccount && (
          <p aria-live="polite" className="text-sm text-muted-foreground">
            Loading…
          </p>
        )}
        {chooserError && (
          <p role="alert" className="text-base text-error">
            {chooserError}
          </p>
        )}
      </div>
    );
  }

  return (
    // S1 (single-column stacked): the header + progress sit above the
    // current step in one column at every width - no sticky left rail.
    // Wrappers use space-y-3 to match this screen's mobile spacing
    // (not the tag's space-y-6).
    <div className="mx-auto w-full max-w-[560px] space-y-3">
      <div className="space-y-3">
      <header className="space-y-2">
        <PageHeader title="Send" />
        {/* Redesign Lane 3: the full banner sets expectations once, at
            flow entry (chain). Later steps do not repeat it — the
            review carries its own warning box, and repeating the same
            three lines on every step cost ~100 px of form space. In
            devnet the details step keeps a one-line test-network note
            (the banner was its only devnet indicator there).
            Deep Audit 5 (F2): when the flow enters on details, the
            banner lives below the action row in the details section
            instead — up here it cost 94px and put Review below the
            fold. It stays here for a chain entry and for devnet,
            where the test-network warning must stay prominent. */}
        {modeChangeNote !== '' && (
          <p
            role="alert"
            className="rounded-flat-lg border border-ink bg-sun p-4 text-base text-ink"
          >
            {modeChangeNote}
          </p>
        )}
        {step === entryStep && devnetEnabled && (
        <p
          role="note"
          className="rounded-flat-lg border border-ink bg-sun p-4 text-base text-ink"
        >
          {tonDevnetOff
            ? 'Devnet — TON testnet signing is switched off in this build (unverified path). Test tokens have no value.'
            : devnetCanBroadcast && devnetName
              ? `Devnet — ${devnetName} test network only. Test tokens have no value.`
              : devnetName
                ? 'Devnet — sends on BTC, ETH (Sepolia), TRON (Nile) and TON testnet only. Test tokens have no value.'
                : `Devnet — no test network for ${config.displayName}.`}
        </p>
        )}
        {!devnetEnabled && enabledChains !== undefined && !enabledChains.includes(chain) && (
          <p role="note" className="text-sm text-ink">
            {config.displayName} is off in Networks, so its balance
            stays hidden on Home and Assets.{' '}
            <button
              type="button"
              className="font-medium text-link underline underline-offset-4"
              onClick={() => setChainEnabled(chain, true)}
            >
              Turn {config.displayName} on
            </button>
          </p>
        )}
        {step === 'details' && devnetEnabled && entryStep === 'chain' && (
          <p className="text-sm text-muted-foreground">
            {devnetCanBroadcast && devnetName
              ? `Devnet — ${devnetName} only.`
              : devnetName
                ? 'Devnet — sends on BTC, ETH (Sepolia), TRON (Nile) and TON testnet only.'
                : `Devnet — no test network for ${config.displayName}.`}
          </p>
        )}
      </header>

      {(() => {
        // Round 2, item 8: chain → token → address + amount → review →
        // send → result. The recipient and amount are one step now.
        // Send-flow fix: the Send tap is one step — simulating and
        // signing are its first half, broadcasting its second.
        const steps = ['Chain', 'Token', 'Address & amount', 'Review', 'Send', 'Result'] as const;
        const activeIndex =
          step === 'chain'
            ? 0
            : step === 'token'
              ? 1
              : step === 'details'
              ? 2
              : step === 'review' || step === 'result'
                ? {
                    review: 3,
                    simulating: 4,
                    signing: 4,
                    broadcasting: 5,
                    sent: 5,
                    'broadcast-failed': 5,
                    'broadcast-devnet': 5,
                  }[approvalStage]
                : 5;
        return (
          <div className="space-y-2">
            {/* Text diet (Batch 8): six numbered boxes were heavy
                chrome for one fact; a slim bar plus the text line
                below carries the same progress. */}
            <div
              role="progressbar"
              aria-label="Send progress"
              aria-valuemin={1}
              aria-valuemax={steps.length}
              aria-valuenow={activeIndex + 1}
              aria-valuetext={steps[activeIndex]}
              className="h-1.5 overflow-hidden rounded-flat-sm border border-ink bg-paper"
            >
              <div
                aria-hidden="true"
                className="h-full bg-sun"
                style={{ width: `${((activeIndex + 1) / steps.length) * 100}%` }}
              />
            </div>
            <p className="text-sm font-medium text-panel-text-muted">
              {`${activeIndex + 1}/6 · ${steps[activeIndex]}`}
            </p>
          </div>
        );
      })()}

      </div>
      <div className="space-y-3">

      {step === 'chain' && (
        <section aria-labelledby="send-chain-heading" className="space-y-3">
          <h2 id="send-chain-heading" className="font-semibold">
            Network
          </h2>
      {/* Scan first (UI/UX Round 2, item 1): a payment QR fills in
          the network, token, amount and address by itself, so the
          scanner lives here too — not only on the recipient step,
          after the network and token were already picked by hand. */}
      <div className="flex flex-wrap items-center gap-3 rounded-flat-sm border border-ink bg-paper p-3">
        <button
          type="button"
          aria-label="Scan QR code"
          aria-expanded={showScanner}
          onClick={() => setShowScanner((current) => !current)}
          className="inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-full transition-transform active:scale-95"
        >
          <ScanIcon className="h-11 w-11 text-ink" />
        </button>
        <div className="min-w-0 flex-1">
          <p className="text-base font-semibold text-ink">Scan QR</p>
        </div>
      </div>
      {prefillNote && (
        <p role="note" className="text-base text-ink">
          {prefillNote}
        </p>
      )}
      {showScanner && (
        <QrScanner
          onScan={(value) => void handleScan(value)}
          onCancel={() => setShowScanner(false)}
        />
      )}
      {/* Redesign Lane 3: the chain picker is a search picker, not an
          95-chip wall. Measured before: the chip group alone was
          1,180 px tall at 390 px — the step never fit, and finding a
          chain meant scanning all 95. The search picker is the same
          component the watch-only screen uses (search + Recent row +
          listbox); Send keeps its own Recent list so the two never
          mix. Deviation from DESIGN-SYSTEM §6 "chain step is chips
          only", recorded: chips-only cannot fit 95 chains without
          scrolling, and the system's own §1 convenience test plus the
          Receive picker pattern (§6 Receive) call for search. */}
      <ChainSearchSelect
        chains={offeredChains}
        value={chain}
        onChange={(next) => handleChainPick(next)}
        recentKey={SEND_RECENT_CHAINS_KEY}
        ariaLabel="Network"
        hideLabel
      />
      {noWalletNote && (
        <p role="note" className="text-base text-ink">
          {noWalletNote}
        </p>
      )}
        </section>
      )}

      {step === 'token' && (
      <section aria-labelledby="send-token-heading" className="space-y-3">
        <h2 id="send-token-heading" className="font-semibold">
          {config.displayName}
        </h2>
        <ul className="space-y-2">
          {orderAssetsByBalance([
            {
              token: null as TokenRecord | null,
              hasBalance: balance.status === 'available',
              fiatMinorUnits: null,
            },
            ...chainTokens.map((token) => ({
              token,
              hasBalance:
                ((tokenBalances ?? {})[tokenKeyOf(token)]?.status ??
                  'unavailable') === 'available',
              fiatMinorUnits: null as number | null,
            })),
          ])
            .map(({ token }) => {
              const selected =
                token === null
                  ? selectedToken === null
                  : selectedToken !== null &&
                    selectedToken.chain === token.chain &&
                    sameContract(token.chain, selectedToken.contract, token.contract);
              const label =
                token === null
                  ? `${config.displayName} · ${config.symbol}`
                  : `${token.name} · ${token.symbol}`;
              return (
                <TokenPickerRow
                  key={token === null ? `native:${chain}` : tokenKeyOf(token)}
                  selected={selected}
                  onSelect={() => selectToken(token)}
                  balanceText={rowBalanceText(token)}
                  logo={
                    <>
                      {/* Lane G: the real chain/token mark — the
                          hand-drawn blob with the ticker text inside
                          rendered as a crossed-out logo. */}
                      {token === null ? (
                        <ChainLogo chain={chain} size={32} />
                      ) : (
                        <TokenLogo
                          symbol={token.symbol}
                          size={32}
                          iconUrl={token.iconUrl ?? null}
                          allowSymbolLogo={isVerifiedToken(token)}
                        />
                      )}
                    </>
                  }
                >
                  {label}
                </TokenPickerRow>
              );
            })}
        </ul>
        {selectedToken !== null && tokenStandardFor(chain).standard === null && (
          <p className="text-base text-ink">
            {`Sending ${selectedToken.symbol} isn't available yet. Only ${config.displayName}'s native coin can be sent.`}
          </p>
        )}
        {!SIGNING_CHAINS.includes(chain) && selectedToken === null && (
          <p className="text-base text-ink">
            {`Sending on ${config.displayName} isn't available yet — BTC, TRX, TON, SOL and EVM only.`}
          </p>
        )}
        </section>
      )}

      {/* Redesign Lane 3: the summary bar is the back path on the token
          and details steps only. On review the Back button covers it,
          and on result the screen speaks for itself — the bar would
          eat ~60 px on both. */}
      {(step === 'token' || step === 'details') && (
        <p className="flex flex-wrap items-center justify-between gap-3 rounded-flat-sm border border-ink bg-paper p-2 text-base text-ink">
          <span>
            <span className="font-semibold">
              {selectedToken === null
                ? `${config.displayName} · ${config.symbol}`
                : `${selectedToken.name} · ${selectedToken.symbol}`}
            </span>
          </span>
          <Button
            type="button"
            variant="secondary"
            onClick={() => setStep(step === 'details' ? 'token' : 'chain')}
          >
            {/* Deep Audit 2 (B-F9): one label, two destinations — the
                details step changes the token, the token step changes
                the network. Name the destination. */}
            {step === 'details' ? 'Change token' : 'Change network'}
          </Button>
        </p>
      )}

      {step === 'details' && (
        <section aria-labelledby="send-details-heading" className="space-y-3">
          {/* Round 2, item 8: the step label above ("Step 3 of 6:
              Address & amount") is the visible title; the heading stays
              for screen readers so the section keeps its name. */}
          <h2 id="send-details-heading" className="sr-only">
            {`Address & amount · ${config.displayName}`}
          </h2>
          {/* Redesign Lane 3: the error summary sits at the top of the
              step, where the user is looking, and takes focus — the
              old preview error rendered below the action row, where a
              failed Review looked like nothing had happened. */}
          {showSummary && (
            <div
              ref={errorSummaryRef}
              role="alert"
              tabIndex={-1}
              className="space-y-1 rounded-flat-lg border border-ink bg-paper p-3 outline-none"
            >
              <p className="font-semibold">Check before you review</p>
              <ul className="list-inside list-disc space-y-1 text-base">
                {recipientError !== null && (
                  <li>
                    <a
                      href="#send-recipient"
                      className="inline-block min-h-11 py-2.5 underline underline-offset-4"
                      onClick={(event) => {
                        event.preventDefault();
                        focusField('send-recipient');
                      }}
                    >
                      {recipientError}
                    </a>
                  </li>
                )}
                {preview !== null && !preview.ok && (
                  <li>
                    <a
                      href="#send-amount"
                      className="inline-block min-h-11 py-2.5 underline underline-offset-4"
                      onClick={(event) => {
                        event.preventDefault();
                        focusField('send-amount');
                      }}
                    >
                      {preview.reason}
                    </a>
                  </li>
                )}
              </ul>
            </div>
          )}
          {/* Redesign Lane 3: the From/To/Balance list duplicated the
              recipient field ("To" mirrored the input, "—" when empty).
              The summary card keeps only what the form does not already
              say — where it is sent from, and what is available. The
              address wraps in full: truncating it would need a copy
              button to stay useful, and the copy lives on the
              Receive/account screens already. */}
          {/* Deep Audit 5 (F2): the From/Balance card is a disclosure
              now — the summary names the funding address and the
              balance, the full address, the picker and the Retry live
              inside. The card cost ~100 px with the address wrapping
              over two lines; the summary is one line. The full
              address stays mounted inside, so the From-address
              picker test and the "sender shown below" check still
              read it. A failed balance opens the disclosure by
              itself, so the Retry is never one tap away when it is
              the thing the user needs. */}
          <details
            className="rounded-flat-sm border border-ink bg-paper p-3 text-base"
            open={failedBalance !== null ? true : undefined}
          >
            <summary className="min-h-11 cursor-pointer py-1 text-base font-medium text-ink">
              From · {shortAddress(from)} · {balanceText}
            </summary>
            <div className="space-y-1 pt-2">
            {/* W-03 (receive discovery): when this chain has discovered
                receive addresses, the send can spend from any of them —
                the picker chooses which address funds the send, and the
                balance below is that address's own (not the dashboard
                total). One address funds one send. */}
            {fromOptions.length > 1 && (
              <div className="space-y-2 border-b border-panel-border pb-2">
                <Label htmlFor="send-from-address" className="sr-only">
                  From address
                </Label>
                <select
                  id="send-from-address"
                  value={signingIndex}
                  onChange={(event) => setFromIndex(Number(event.target.value))}
                  className="w-full rounded-flat-lg border border-ink bg-paper px-3 py-2 text-base text-ink min-h-11"
                >
                  {fromOptions.map((entry) => (
                    <option key={entry.index} value={entry.index}>
                      {`Receiving address ${entry.index + 1}${entry.index === 0 ? ' (main)' : ''} — ${shortAddress(entry.address)}`}
                    </option>
                  ))}
                </select>
              </div>
            )}
            <div className="flex min-w-0 items-start gap-2">
              {/* Lane P2-C (M6): the sending address pairs with its
                  identicon, like every other address display. */}
              <AddressIdenticon address={from} size={20} />
              <span className="min-w-0 break-all font-mono">{from}</span>
            </div>
            {/* P0-6: one line + the reason + a gated Retry (see
                failedBalance above). The flow is not blocked by a
                failed balance: Review re-reads it live through the
                adapters (handleAmountNext), so this Retry restores
                the check — it does not gate the flow. */}
            {failedBalance !== null && (
              <div className="flex flex-wrap items-center justify-between gap-3 border-t border-panel-border pt-2">
                <p className="text-sm text-muted-foreground">
                  {failedBalance.reason
                    ? `Balance unavailable. ${humanReasonMessage(failedBalance.reason, 'balance')}`
                    : 'Balance unavailable.'}
                </p>
                {balanceRetryable && (
                  <Button
                    type="button"
                    variant="secondary"
                    size="sm"
                    onClick={() => {
                      // W-03: a send from a discovered address reads
                      // that address live (see the effect above), so
                      // its Retry re-runs the live read too.
                      setFromLiveNonce((nonce) => nonce + 1);
                      void (selectedToken !== null
                        ? refreshTokenBalances({ force: true })
                        : refreshBalances({ force: true }));
                    }}
                  >
                    Retry
                  </Button>
                )}
              </div>
            )}
            </div>
          </details>
          {/* Deep Audit 5 (F2): the "Check the address. Sent funds
              can't come back." line is gone — the Review screen
              repeats the same warning before anything signs, so this
              copy only repeated it one step early. */}
          {/* Lane 3 (UX-major): copycat warning — the selected token is
              unverified, but a verified token with the same name or
              symbol exists on this chain under a different contract.
              The token is never called a scam: the user is told to
              check the contract address. */}
          {tokenNamesake !== null && selectedToken !== null && (
            <p
              role="alert"
              className="rounded-flat-lg border border-warning-border bg-warning-surface p-3 text-base text-warning-text"
            >
              {`Unverified ${selectedToken.symbol} — a verified ${tokenNamesake.symbol} exists on ${config.displayName}. Check the contract address before sending.`}
            </p>
          )}
          <div className="space-y-2">
            <div className="flex items-center justify-between gap-3">
              <Label htmlFor="send-recipient">Recipient</Label>
              {/* Deep Audit 5 (F2): the Manage link lives on the label
                  row now — its own 44 px row below the field cost a
                  full row, and the row already has the label's height
                  to share. It renders unconditionally, as before. */}
              <Link
                to="/address-book"
                className="inline-flex min-h-11 shrink-0 items-center text-sm font-medium text-muted-foreground underline underline-offset-4"
              >
                Saved
              </Link>
            </div>
            {/* Deep Audit 5 (F2): Scan and Paste live inside the
                recipient group now — the amount group already puts
                Max inside its border, and the separate Scan/Paste row
                cost a full row above the only field that matters. The
                "OR" between them goes with the row: both buttons stay
                visible side by side in the group, so neither way in
                needs discovering. The scan button keeps its
                aria-label, so the existing scan tests still find it. */}
            <div className="flex h-14 items-center gap-2 rounded-flat-lg border border-ink bg-paper pl-4 pr-2 focus-within:outline-none focus-within:ring-2 focus-within:ring-ink">
              <input
                id="send-recipient"
                type="text"
                value={recipient}
                onChange={(event) => handleRecipientChange(event.target.value)}
                onPaste={(event) => {
                  const text = event.clipboardData.getData('text');
                  if (text.length > 4_096) {
                    event.preventDefault();
                    setPasteNote('That paste is too long to be an address.');
                    return;
                  }
                  // Only intercept a complete payload; a partial
                  // paste into existing text stays native.
                  if (
                    recipient !== '' &&
                    !/^[a-z][a-z0-9+.-]*:/i.test(text.trim())
                  ) {
                    return;
                  }
                  event.preventDefault();
                  setPasteNote(null);
                  void processRecipientPaste(text);
                }}
                onBlur={() => void handleRecipientBlur()}
                placeholder={
                  // DECISIONS section 88: short enough to fit the
                  // 172px input at 390px width, .eth hint included.
                  // The chain name is already on screen.
                  isEvmTxChain(chain) ? 'Address or .eth name' : 'Enter address'
                }
                autoComplete="off"
                spellCheck={false}
                autoCapitalize="off"
                autoCorrect="off"
                aria-invalid={recipientError !== null}
                aria-describedby={recipientError !== null ? 'send-recipient-error' : undefined}
                className="h-full min-w-0 flex-1 bg-transparent text-base outline-none placeholder:text-muted-foreground selection:bg-sun selection:text-ink"
              />
              <Button
                type="button"
                variant="secondary"
                size="sm"
                aria-label="Scan QR code"
                aria-expanded={showScanner}
                onClick={() => {
                  setShowScanner((current) => !current);
                }}
              >
                <ScanIcon className="h-5 w-5 text-ink" />
                Scan
              </Button>
              <Button
                type="button"
                variant="secondary"
                size="sm"
                onClick={() => void handlePaste()}
              >
                Paste
              </Button>
            </div>
            {recipientError && (
              <p id="send-recipient-error" role="alert" className="text-base text-error">
                {recipientError}
              </p>
            )}
            {/* P2-A, M1: the ENS resolution state — "Resolving…" while
                the name resolves, then the name + shortened resolved
                address, so the user sees what the name means before
                Review. A bad name reports "Invalid address" above. */}
            {ensStatus === 'resolving' && (
              <p aria-live="polite" className="text-base text-ink">
                Loading…
              </p>
            )}
            {ensStatus === 'resolved' && resolvedRecipient !== null && (
              <>
                <p aria-live="polite" className="text-base text-ink">
                  {ensName} → {shortAddress(resolvedRecipient)}
                </p>
                {/* Deep Audit 2 (B-F13): the screen tells the user to
                    "check the full address before sending" while only
                    showing the shortened one — the full resolved
                    address sits under the ENS line now, so the check
                    can actually be done before Review. */}
                <p className="break-all font-mono text-sm text-muted-foreground">
                  {resolvedRecipient}
                </p>
              </>
            )}
            {/* Lane 3 (UX-major): what the pasted value looks like — the
                network it belongs to, or a warning when it belongs to
                another network, is a secret, or is the token's own
                contract. Advisory only: Review is still gated by
                validateRecipient, and a warning never blocks it. */}
            {/* Batch 3 hunt (2026-12-13): when validation already
                shows the same words as the field error (the burn
                address warning), the detection note repeats them
                verbatim — show it only when it adds something. */}
            {recipientDetection !== null &&
              recipientDetection.text !== recipientError && (
                <p
                  role={recipientDetection.tone === 'warn' ? 'alert' : 'note'}
                  className="text-base text-ink"
                >
                  {recipientDetection.text}
                </p>
              )}
            {/* Audit W-12: the first-time recipient note. `recogniseAddress`
                returns 'new' for anything not in the address book or
                history — including a half-typed address — so the note
                only shows for a well-formed address shape, and only
                while the recipient is genuinely new (a known, seen or
                lookalike address takes its own state). Advisory only:
                Review is still gated by validateRecipient, and the
                same warning is repeated on the review screen. */}
            {recognition.state === 'new' &&
              looksLikeAddress(effectiveRecipient, family) && (
                <p role="note" className="text-base text-ink">
                  New address — not in your address book or history.
                  Check it in full.
                </p>
              )}
            {/* Survey Lane 2 (Kenning): the lookalike warning. The full
                addresses are shown with every differing character
                marked, so the user compares the whole address, not
                just its start and end — and one click restores the
                known address. The warning never says "malicious": the
                address might be a harmless coincidence or the user's
                own vanity address, which is why "This is mine" is
                always one click away. Review is gated on this check
                (see handleDetailsNext) until the user picks the known
                address, marks it as theirs, or acknowledges it. */}
            {recognition.state === 'lookalike' && recognition.lookalike !== undefined && (
              <div role="alert" className="space-y-3 rounded-flat-lg border border-error bg-paper p-3">
                <p className="font-semibold text-error">{recognition.headline}</p>
                <p className="text-base text-ink">
                  {recognition.detail}
                  {poisoningDust.fromCandidate !== undefined
                    ? ' This address also sent you a tiny incoming transaction — the classic poisoning pattern.'
                    : poisoningDust.fromLookalike !== undefined
                      ? ' A similar address also sent you a tiny incoming transaction.'
                      : ' Check the full address below before sending — a sent transaction cannot be undone.'}
                </p>
                <div className="space-y-1 font-mono text-sm">
                  <p className="break-all">
                    <span className="font-sans text-muted-foreground">You entered: </span>
                    {recognition.lookalike.candidateSpans.map((span, index) => (
                      <span
                        key={index}
                        className={span.same ? undefined : 'font-bold text-error underline'}
                      >
                        {span.text}
                      </span>
                    ))}
                  </p>
                  <p className="break-all">
                    <span className="font-sans text-muted-foreground">
                      Your{' '}
                      {labelAfterYour(
                        recognition.lookalike.known.label ?? 'known address',
                      )}
                      :{' '}
                    </span>
                    {recognition.lookalike.knownSpans.map((span, index) => (
                      <span
                        key={index}
                        className={span.same ? undefined : 'font-bold text-error underline'}
                      >
                        {span.text}
                      </span>
                    ))}
                  </p>
                </div>
                {lookalikeAcknowledged === effectiveRecipient.trim() ? (
                  <p className="text-base text-ink">
                    Confirmed.
                  </p>
                ) : (
                  <div className="flex flex-wrap gap-2">
                    <Button
                      type="button"
                      size="sm"
                      onClick={() =>
                        handleRecipientChange(recognition.lookalike?.known.address ?? '')
                      }
                    >
                      Use {recognition.lookalike.known.label ?? 'the known address'} instead
                    </Button>
                    <Button
                      type="button"
                      variant="secondary"
                      size="sm"
                      onClick={() => {
                        dismissLookalike(effectiveRecipient, family);
                        setDismissedLookalikes(readDismissedLookalikes());
                      }}
                    >
                      This is mine — remember it
                    </Button>
                    <Button
                      type="button"
                      variant="secondary"
                      size="sm"
                      onClick={() => setLookalikeAcknowledged(effectiveRecipient.trim())}
                    >
                      I checked — continue anyway
                    </Button>
                  </div>
                )}
              </div>
            )}
            {pasteNote !== null ? (
              <p role="status" className="text-base text-ink">
                {pasteNote}
              </p>
            ) : (
              prefillNote !== null && (
                <p role="note" className="text-base text-ink">
                  {prefillNote}
                </p>
              )
            )}
          </div>
          {/* Address book (UX-major Lane 5): a saved label for this chain
              fills the recipient. Only entries saved by the user on the
              Address book screen appear — nothing is added from history.
              The Manage link below renders even with an empty book
              (Lane T2 F3): otherwise a first-time mobile user could
              never reach the screen that adds the first entry. */}
          {bookForChain.length > 0 && (
            <div className="space-y-2">
              <Label htmlFor="send-address-book" className="sr-only">
                Saved addresses
              </Label>
              <select
                id="send-address-book"
                value=""
                onChange={(event) => {
                  if (event.target.value !== '') {
                    handleRecipientChange(event.target.value);
                  }
                }}
                className="w-full rounded-flat-lg border border-ink bg-paper px-3 py-2 text-base text-ink min-h-11"
              >
                <option value="">Saved address</option>
                {bookForChain.map((entry) => (
                  <option key={entry.id} value={entry.address}>
                    {entry.label} — {shortAddress(entry.address)}
                  </option>
                ))}
              </select>
            </div>
          )}
          {showScanner && (
            <QrScanner
              onScan={(value) => void handleScan(value)}
              onCancel={() => setShowScanner(false)}
            />
          )}
          <div className="space-y-2">
            <Label htmlFor="send-amount">{`Amount (${assetSymbol})`}</Label>
            {/* Redesign Lane 3: the amount is the decision input, so it
                reads like one — a large h-14 group with Max inside
                (DESIGN-SYSTEM §6: "amount large with balance + Max
                beside it"). A plain input inside the bordered group:
                the shared Input carries its own border, and cn() is a
                plain join, so nesting it would double the border.
                P3-B: the group's focus signal is a coral ring on
                focus-within (the inner input is outline-none, so the
                old wavy focus underline was its only signal — and it
                is gone under style B); an invalid amount turns the
                group's border red, and the error text below it is red
                too. */}
            <div className={`flex h-14 items-center gap-2 rounded-flat-lg border ${amountError !== null ? 'border-error' : 'border-ink'} bg-paper pl-4 pr-2 focus-within:outline-none focus-within:ring-2 focus-within:ring-ink`}>
              <input
                id="send-amount"
                type="text"
                inputMode="decimal"
                value={amount}
                onChange={(event) => setAmount(event.target.value)}
                onPaste={amountPasteHandler(setAmount)}
                placeholder="0.0"
                autoComplete="off"
                spellCheck={false}
                autoCapitalize="off"
                autoCorrect="off"
                aria-invalid={amountError !== null}
                aria-describedby={amountError !== null ? 'send-amount-error' : undefined}
                className="h-full min-w-0 flex-1 bg-transparent text-xl font-semibold tabular-nums outline-none placeholder:font-normal placeholder:text-muted-foreground selection:bg-sun selection:text-ink"
              />
              <Button
                type="button"
                variant="secondary"
                size="sm"
                disabled={!maxInfo.enabled}
                aria-label={
                  maxInfo.enabled
                    ? BigInt(maxInfo.reserveBaseUnits) > 0n
                      ? 'Max — full balance minus fee and L1 reserve'
                      : 'Max — full balance minus fee'
                    : `Max unavailable — ${maxInfo.reason}`
                }
                onClick={handleMax}
              >
                Max
              </Button>
            </div>
            {amountError && (
              <p id="send-amount-error" role="alert" className="text-base text-error">
                {amountError}
              </p>
            )}
            {/* Redesign Lane 3: the fiat equivalent under the amount
                (DESIGN-SYSTEM §6). The per-unit price shows while no
                amount is typed; the converted amount replaces it once
                typed. Mainnet only, fresh quote only — devnet test
                tokens have no value, and a stale or missing feed shows
                nothing rather than an invented dollar figure. */}
            {amountFiatText !== null && (
              <p className="text-sm text-muted-foreground">{amountFiatText}</p>
            )}
            {/* Lane 6 (UX-major programme): the fee line shows on
                every chain that quotes one. Before, only ETH got a
                formatted fee, other chains got only the note, and TON
                token sends got nothing at all. Rates (BTC sat/vB,
                TRON native energy) render as rates, never as amounts
                (wallet/fee-display.ts); the fiat value is the live
                native feed. The fee line sits before the primary
                button (DESIGN-SYSTEM §6). */}
            {feeEstimate === null && (
              <p aria-live="polite" className="sr-only">
                Loading fee…
              </p>
            )}
            {feeDisplay?.kind === 'amount' && feeEstimate?.ok && (
              <p className="text-sm text-muted-foreground">
                Fee ≈{' '}
                {/* Estimated fee is a preview: formatFeePreview opts into adaptive precision here, so a non-zero fee never displays as "0" (send-fix merge); the review screen keeps the exact fee. The fee note lives in About this fee. */}
                {formatFeePreview(feeEstimate.feeBaseUnits, CHAIN_DECIMALS[chain], config.symbol, 6, true)}
                {feeFiatText !== null && ` (${feeFiatText})`}
              </p>
            )}
            {feeDisplay?.kind === 'rate' && feeEstimate?.ok && (
              <p className="text-sm text-muted-foreground">
                {/* Deep Audit 2 (B-F15): a rate-only fee cannot be
                    totalled here — the total depends on the
                    transaction size, which is only known once the
                    transaction is built (UTXO selection happens on
                    Review). Say so, instead of leaving the user to
                    reach Review with no sense of the cost at all. */}
                Fee rate: {feeDisplay.rateText} — total on Review.
              </p>
            )}
            {feeDisplay?.kind === 'unknown' && feeEstimate?.ok && (
              <p className="text-sm text-muted-foreground">{feeEstimate.note}</p>
            )}
            {feeEstimate && !feeEstimate.ok && (
              <p className="text-sm text-muted-foreground">
                {`Fee unavailable: ${feeEstimate.reason}`}
              </p>
            )}
          </div>
          <div className="flex flex-wrap gap-3">
            <Button type="button" variant="secondary" size="md" onClick={() => setStep('token')}>
              Back
            </Button>
            <Button
              type="button"
              size="md"
              disabled={previewBusy || amountError !== null || recipientError !== null}
              onClick={() => void handleDetailsNext()}
            >
              {previewBusy ? 'Loading…' : 'Review'}
            </Button>
          </div>
          {/* Deep Audit 5 (F2): the entry banner lives here when the
              flow enters on details — in the header it cost 94px and
              put Review below the fold. Same copy, same role="note";
              it is orientation, not a decision input, so it sits
              below the action with the other below-fold notes. The
              devnet variant stays in the header (see above). */}
          {/* Deep Audit 5 (F2): the fee-speed toggle and the
              Max-disabled reason sit below the action row now. Both
              are refinements, not decision inputs for Review: the
              speed has a safe default (Standard) and the fee line
              above the fold still shows the fee that will sign, and
              the Max button itself carries the reason in its title.
              Keeping them in the flow cost 100px+ on tier chains and
              put Review below the fold in every filled state. The
              blocks themselves are unchanged — only their position
              moved. */}
          {/* P2-A, M2: fee tiers — Slow / Standard / Fast, each with
              its time estimate and cost in Gwei, from the live fee
              data. The selected tier is the fee the line above
              shows, the fee the review shows, and the fee that
              signs. Hidden when the chain has no tier data: the
              flat fee above stands instead. */}
          {feeTiers !== null && selectedFeeTier !== null && feeEstimate?.ok && (
            <div>
              {/* Deep Audit 5 (F2): the speed choice is a toggle
                  naming the current tier — the Swap slippage toggle
                  (DA4 F2) is the same pattern. The three buttons
                  stay mounted inside, so the choice keeps working
                  exactly as before. */}
              <button
                type="button"
                aria-expanded={feeTiersOpen}
                aria-controls="send-fee-tier-body"
                onClick={() => setFeeTiersOpen(!feeTiersOpen)}
                className="flex min-h-11 w-full cursor-pointer items-center justify-between gap-3 rounded-flat-sm py-2 text-left text-base font-semibold text-ink"
              >
                <span>Fee · {selectedFeeTier.label}</span>
                <span aria-hidden="true">{feeTiersOpen ? '▾' : '▸'}</span>
              </button>
              <div
                id="send-fee-tier-body"
                hidden={!feeTiersOpen}
                className="space-y-2 pt-2"
              >
              <div role="group" aria-label="Fee speed" className="flex gap-2">
                {feeTiers.map((tier) => {
                  const active = tier.id === selectedFeeTier.id;
                  return (
                    <button
                      key={tier.id}
                      type="button"
                      aria-pressed={active}
                      onClick={() => setFeeTierId(tier.id)}
                      className={`flex min-h-11 flex-1 flex-col items-center justify-center rounded-flat-sm border border-ink p-1.5 text-sm text-ink ${active ? 'bg-sun' : 'bg-paper hover:bg-sun'}`}
                    >
                      <span className="font-semibold">{tier.label}</span>
                      <span>{tier.estimatedLabel}</span>
                      <span>{formatGwei(tier.maxFeePerGasWei)} Gwei</span>
                    </button>
                  );
                })}
              </div>
              </div>
            </div>
          )}
          {/* L-35: the same speed choice for Bitcoin — the mempool's
              own fast / standard / slow sat/vB rates, not invented
              multipliers. The selected tier's rate is the fee the
              line above shows, the fee the review shows, and the
              fee that signs. Hidden when the chain has no tier
              data: the flat fee above stands instead. */}
          {utxoFeeTiers !== null && selectedUtxoFeeTier !== null && feeEstimate?.ok && (
            <div>
              {/* Deep Audit 5 (F2): same toggle as the EVM speed
                  choice above — one shared open state, only one
                  chain's block renders. */}
              <button
                type="button"
                aria-expanded={feeTiersOpen}
                aria-controls="send-utxo-fee-tier-body"
                onClick={() => setFeeTiersOpen(!feeTiersOpen)}
                className="flex min-h-11 w-full cursor-pointer items-center justify-between gap-3 rounded-flat-sm py-2 text-left text-base font-semibold text-ink"
              >
                <span>Fee · {selectedUtxoFeeTier.label}</span>
                <span aria-hidden="true">{feeTiersOpen ? '▾' : '▸'}</span>
              </button>
              <div
                id="send-utxo-fee-tier-body"
                hidden={!feeTiersOpen}
                className="space-y-2 pt-2"
              >
              <div role="group" aria-label="Fee speed" className="flex gap-2">
                {utxoFeeTiers.map((tier) => {
                  const active = tier.id === selectedUtxoFeeTier.id;
                  return (
                    <button
                      key={tier.id}
                      type="button"
                      aria-pressed={active}
                      onClick={() => setFeeTierId(tier.id)}
                      className={`flex min-h-11 flex-1 flex-col items-center justify-center rounded-flat-sm border border-ink p-1.5 text-sm text-ink ${active ? 'bg-sun' : 'bg-paper hover:bg-sun'}`}
                    >
                      <span className="font-semibold">{tier.label}</span>
                      <span>{tier.estimatedLabel}</span>
                      <span>{tier.satPerVByte} sat/vB</span>
                    </button>
                  );
                })}
              </div>
              </div>
            </div>
          )}
          {/* Redesign Lane 3 ordered this reason above the action
              row; Deep Audit 5 (F2) moves it below — a disabled Max
              explains itself in the Max button's title, and the line
              cost 40px+ on exactly the 0-balance states where Review
              must stay above the fold. A failed Review still surfaces
              its error above the fold. */}
          {/* Deep Audit 5 (F2): "About this fee" sits below the action
              row now — it is reference copy, not a decision input, and
              the step cannot fit Review above the fold with it in the
              flow. The disclosure itself is unchanged (Lane 6: what
              the fee does NOT offer — fee-token payment is not
              supported on any network; the speed choice is live on
              EVM networks and Bitcoin only). */}
          <details className="text-sm text-muted-foreground">
            <summary className="min-h-11 cursor-pointer py-3.5 font-medium text-ink">
              About this fee
            </summary>
            <p className="leading-relaxed">
              {feeTiers !== null || utxoFeeTiers !== null
                ? `Fee paid in ${config.symbol}. No fee-token payment; fee may change before signing.`
                : `One live gas price; no speed choice. Fee paid in ${config.symbol}. No fee-token payment; fee may change before signing.`}
              {chain === 'ton'
                ? ' TON fee is charged at broadcast.'
                : ''}
              {feeEstimate?.ok && feeEstimate.note
                ? ` ${feeEstimate.note}`
                : ''}
            </p>
          </details>
        </section>
      )}

      {step === 'review' && preview && preview.ok && (
        <div className="space-y-4">
          <SendReview
            chainName={config.displayName}
            symbol={config.symbol}
            from={from}
            recipient={effectiveRecipient}
            amount={reviewAmountText}
            fiatAmount={reviewFiatAmount ?? undefined}
            fee={
              preview.feeUnknown
                ? 'Unknown. Charged by the network at broadcast.'
                : formatNativeWithSymbol(
                    reviewNativeCostBaseUnits ?? preview.feeBaseUnits,
                    CHAIN_DECIMALS[chain],
                    config.symbol,
                  ) +
                  (reviewFeeFiatText !== null ? ` (${reviewFeeFiatText})` : '')
            }
            total={reviewTotalText}
            feeNote={preview.feeNote}
            feeBreakdown={reviewFeeBreakdown}
            tokenContract={selectedToken?.contract}
            contractCall={reviewContractCall}
            simulation={txSimulation}
            simulationObservedAmount={simulationObservedAmount}
            tokenWarning={
              tokenNamesake !== null && selectedToken !== null
                ? `Unverified ${selectedToken.symbol} — a verified ${tokenNamesake.symbol} exists on ${config.displayName}. Check the contract address before signing.`
                : undefined
            }
            lookalikeWarning={
              recognition.state === 'lookalike'
                ? `${recognition.headline}. ${recognition.detail}${
                    poisoningDust.fromCandidate !== undefined
                      ? ' This address also sent you a tiny incoming transaction.'
                      : ''
                  }`
                : undefined
            }
            recipientWarning={reviewRecipientWarning}
            disabledReason="One tap signs and broadcasts. Check recipient and amount — it cannot be undone."
            stage={approvalStage}
            devnetNetworkName={devnetName}
            onBack={handleReviewBack}
            onSend={() => void handleSend()}
          />
          {signState.status === 'signing' && (
            <p aria-live="polite" className="text-sm text-muted-foreground">
              Loading…
            </p>
          )}
          {signState.status === 'error' && (
            <div role="alert" className="space-y-2 text-base">
              <p className="text-error">
                {signState.reason}
              </p>
              {vaultState !== 'unlocked' && (
                <Link
                  to="/lock"
                  className="inline-flex min-h-11 items-center font-medium text-link underline underline-offset-4"
                >
                  Go to the lock screen to unlock
                </Link>
              )}
            </div>
          )}
        </div>
      )}

      {step === 'result' && signState.status === 'signed' && (
        <section aria-labelledby="send-result-heading" className="space-y-4">
          <h2 id="send-result-heading" className="font-semibold">
            {devnetEnabled && devnetBroadcast.status === 'error'
              ? 'Send signed — broadcast failed'
              : devnetEnabled
                ? 'Send broadcast to the test network'
                : mainnetBroadcast.status === 'submitted'
                  ? 'Sent'
                  : mainnetBroadcast.status === 'broadcasting'
                    ? 'Sending…'
                    : mainnetBroadcast.status === 'unsupported'
                      ? 'Signed, not sent yet'
                      : mainnetBroadcast.status === 'error' &&
                          mainnetBroadcast.unknownOutcome
                        ? 'Send unclear — check the network'
                        : mainnetBroadcast.status === 'error'
                          ? 'Send failed — not sent'
                          : 'Sending…'}
          </h2>
          <p className="text-sm leading-5 text-muted-foreground">
            {devnetEnabled && devnetBroadcast.status === 'error'
              ? `Signed, but broadcast to the ${devnetName ?? config.displayName} test network failed. Test tokens have no value.`
              : devnetEnabled
                ? `Broadcast to the ${devnetName ?? config.displayName} test network. Test tokens have no value.`
                : mainnetBroadcast.status === 'submitted'
                  ? `Sent on ${config.displayName}.`
                  : mainnetBroadcast.status === 'broadcasting'
                    ? `Broadcasting to the ${config.displayName} network…`
                    : mainnetBroadcast.status === 'unsupported'
                      ? mainnetBroadcast.reason
                      : mainnetBroadcast.status === 'error' &&
                          mainnetBroadcast.unknownOutcome
                        ? 'Outcome unclear. Do not resend — check the network first.'
                        : mainnetBroadcast.status === 'error'
                          ? 'The network refused it. Nothing was sent.'
                          : `Sending to the ${config.displayName} network…`}
          </p>
          {/* Send-flow fix: the result restates what was sent (or
              failed to send) — the same values as the review step,
              never re-derived. There is no second tap to inform. */}
          {!devnetEnabled && (
            <dl className="space-y-1 text-base">
              <div className="flex justify-between gap-3">
                <dt className="text-muted-foreground">To</dt>
                <dd className="min-w-0 break-all font-mono">
                  {effectiveRecipient}
                </dd>
              </div>
              <div className="flex justify-between gap-3">
                <dt className="text-muted-foreground">Amount</dt>
                <dd className="min-w-0 break-words text-right">
                  {reviewAmountText}
                  {reviewFiatAmount !== null
                    ? ` (${reviewFiatAmount})`
                    : ''}
                </dd>
              </div>
              <div className="flex justify-between gap-3">
                <dt className="text-muted-foreground">Network fee</dt>
                <dd className="min-w-0 break-words text-right">
                  {preview !== null && preview.ok && preview.feeUnknown
                    ? 'Unknown. Charged by the network at broadcast.'
                    : preview !== null && preview.ok
                      ? formatNativeWithSymbol(
                          reviewNativeCostBaseUnits ??
                            preview.feeBaseUnits,
                          CHAIN_DECIMALS[chain],
                          config.symbol,
                        ) +
                        (reviewFeeFiatText !== null
                          ? ` (${reviewFeeFiatText})`
                          : '')
                      : '—'}
                </dd>
              </div>
            </dl>
          )}
          {devnetEnabled && devnetBroadcast.status === 'broadcasting' && (
            <p aria-live="polite" className="text-sm text-muted-foreground">
              Broadcasting to the test network…
            </p>
          )}
          {devnetEnabled && devnetBroadcast.status === 'submitted' && (
            <div className="space-y-2 text-base">
              <a
                href={devnetBroadcast.explorerUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-block min-h-11 break-all py-2.5 font-medium text-link underline underline-offset-4"
              >
                View on explorer
              {/* Iter65: a new-tab link did not say so. */}
              <span className="sr-only"> (opens in a new tab)</span>
              </a>
            </div>
          )}
          {devnetEnabled && devnetBroadcast.status === 'error' && (
            <div role="alert" className="space-y-2 text-base">
              <p className="text-error">
                {devnetBroadcast.reason}
              </p>
              <p className="text-muted-foreground">
                Signed, not sent. Check the network before retrying.
              </p>
            </div>
          )}
          {!devnetEnabled && mainnetBroadcast.status === 'submitted' && (
            <div className="space-y-2 text-base">
              {mainnetBroadcast.explorerUrl !== null ? (
                <a
                  href={mainnetBroadcast.explorerUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-block min-h-11 break-all py-2.5 font-medium text-link underline underline-offset-4"
                >
                  View on explorer
                <span className="sr-only"> (opens in a new tab)</span>
                </a>
              ) : (
                <p className="text-muted-foreground">
                  No explorer link.
                </p>
              )}
            </div>
          )}
          {!devnetEnabled && mainnetBroadcast.status === 'error' && (
            <div role="alert" className="space-y-2 text-base">
              <p className="text-error">
                {mainnetBroadcast.reason}
              </p>
              {mainnetBroadcast.unknownOutcome ? (
                <p className="text-muted-foreground">
                  Recorded as pending — check the explorer first.
                </p>
              ) : (
                <p className="text-muted-foreground">
                  Not sent. Retry rebuilds it with live fees.
                </p>
              )}
            </div>
          )}
          {!devnetEnabled &&
            mainnetBroadcast.status === 'error' &&
            mainnetBroadcast.unknownOutcome &&
            config.historyExplorerBase !== undefined && (
              <p className="text-base">
                <a
                  href={`${config.historyExplorerBase}/tx/${encodeURIComponent(signState.txHash)}`}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-flex min-h-11 items-center break-all font-medium text-link underline underline-offset-4"
                >
                  Check this transaction on the explorer
                <span className="sr-only"> (opens in a new tab)</span>
                </a>
              </p>
            )}
          {!devnetEnabled && mainnetBroadcast.status === 'unsupported' && (
            <div className="space-y-2 text-base">
              <p className="text-muted-foreground">
                The signed transaction below is ready to submit from
                any {config.displayName} broadcast tool. Nothing has
                been sent yet.
              </p>
              {config.historyExplorerBase !== undefined && (
                <p>
                  <a
                    href={`${config.historyExplorerBase}/tx/${encodeURIComponent(signState.txHash)}`}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="inline-flex min-h-11 items-center break-all font-medium text-link underline underline-offset-4"
                  >
                    Check this transaction on the explorer
                  <span className="sr-only"> (opens in a new tab)</span>
                  </a>
                </p>
              )}
            </div>
          )}
          {/* Audit W-05: a transaction hash is shown only once the
              network has accepted the broadcast (submitted — the
              network-assigned hash), or when the outcome is unknown
              (the transaction may have landed, so the hash is shown
              with the check-first guidance above), or for a chain
              whose adapter cannot broadcast yet (unsupported — the
              signed hash is what the manual broadcast will produce,
              labelled as such). A broadcast the node clearly refused
              has no transaction: the row says so instead of showing
              the signed payload's local hash as if it were one. While
              the broadcast is still in flight there is no hash to
              show yet. */}
          {mainnetBroadcast.status === 'submitted' ||
          (devnetEnabled && devnetBroadcast.status === 'submitted') ||
          (!devnetEnabled &&
            mainnetBroadcast.status === 'error' &&
            mainnetBroadcast.unknownOutcome) ||
          (!devnetEnabled && mainnetBroadcast.status === 'unsupported') ? (
            <dl className="space-y-1 text-base">
              <div className="flex justify-between gap-3">
                <dt className="text-muted-foreground">
                  {mainnetBroadcast.status === 'submitted' ||
                  (devnetEnabled && devnetBroadcast.status === 'submitted')
                    ? 'Transaction'
                    : !devnetEnabled &&
                        mainnetBroadcast.status === 'error' &&
                        mainnetBroadcast.unknownOutcome
                      ? 'Transaction — check the explorer'
                      : 'Transaction hash (signed, not broadcast yet)'}
                </dt>
                <dd className="min-w-0 break-all font-mono">
                  {mainnetBroadcast.status === 'submitted'
                    ? mainnetBroadcast.txHash
                    : devnetEnabled &&
                        devnetBroadcast.status === 'submitted'
                      ? devnetBroadcast.txHash
                      : signState.txHash}
                </dd>
              </div>
            </dl>
          ) : mainnetBroadcast.status === 'error' ||
            (devnetEnabled && devnetBroadcast.status === 'error') ? (
            <dl className="space-y-1 text-base">
              <div className="flex justify-between gap-3">
                <dt className="text-muted-foreground">Transaction</dt>
                <dd className="min-w-0 break-all font-mono">
                  Not sent — no transaction exists on the network.
                </dd>
              </div>
            </dl>
          ) : null}
          <details className="space-y-2">
            <summary className="min-h-11 cursor-pointer py-3.5 text-base font-medium text-ink">
              {signState.payloadLabel}
            </summary>
            <pre
              id="send-signed-payload"
              className="max-h-48 overflow-auto whitespace-pre-wrap break-all rounded-flat-lg border border-border bg-muted p-4 text-sm"
            >
              {signState.payload}
            </pre>
            <Button type="button" variant="secondary" onClick={() => void copyPayload()}>
              {copied ? 'Copied' : 'Copy signed transaction'}
            </Button>
          </details>
          {!devnetEnabled && mainnetBroadcast.status === 'broadcasting' && (
            <Button type="button" size="md" disabled>
              Sending…
            </Button>
          )}
          {!devnetEnabled &&
            mainnetBroadcast.status === 'error' &&
            !mainnetBroadcast.unknownOutcome && (
              <Button
                type="button"
                size="md"
                onClick={() => void handleSend()}
              >
                Retry send
              </Button>
            )}
          <Link
            to="/"
            aria-label="Back to Home"
            className="inline-flex min-h-11 items-center text-base font-medium text-link underline underline-offset-4"
          >
            Home
          </Link>
        </section>
      )}

      {/* Redesign Lane 3: the bottom nav is hidden on /send, so this is
          the in-flow way across to Receive — kept only where it is a
          natural next action: flow entry (chain) and after a signed
          send (result). On token/details/review it competes with the
          flow it sits under. */}
      {(step === 'chain' || step === 'result') && (
        <Link
          to="/receive"
          aria-label="Receive funds"
          className="inline-flex min-h-11 items-center text-base font-medium underline underline-offset-4"
        >
          Receive
        </Link>
      )}
      </div>
    </div>
  );
}

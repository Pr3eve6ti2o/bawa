// Three import modes. Mode A (recovery phrase) restores a vault wallet: the
// phrase lives in this screen's local state only until it is validated and
// derived, then the input is cleared immediately, and on unmount. It is never
// stored, logged or passed to the watch-only path. Mode B (watch-only public
// key) keeps the existing behaviour exactly: a mnemonic, seed or private key
// must never be pasted there — secret-like input is rejected and cleared at
// once. Watch-only accounts can never sign. Mode C (private key, enabled
// 2026-12-13) imports one EVM key: warnings first, acknowledgement
// required, the key is sealed under a password with the vault envelope
// and only the sealed envelope is stored; the input is cleared on submit
// and on unmount. Sending from an imported key is wired (Batch 3,
// 2026-12-13): each listed key links to the send-from-imported-key
// screen, which reviews, then signs offline.
import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Link, useLocation } from 'react-router';
import { isComposingKey } from '../ui/components/keyboard';
import type { WatchOnlyWallet } from '@bawa/contracts';
import { validateWatchOnlyImport, type ChainId } from '../engine/boundary';
import { detectAddressFormat } from '../wallet/address-detection';
import { useWallet } from '../state/wallet-context';
import {
  deriveAddresses,
  deriveSolanaImportCandidates,
  restoreWallet,
  type SolanaImportCandidate,
  type WalletAddresses,
} from '../wallet/core';
import { accountName } from '../wallet/account-names';
import { createVault, hasVault, replaceVault } from '../wallet/vault';
import {
  PRIVATE_KEY_IMPORT_WARNINGS,
  listImportedPrivateKeys,
  privateKeyImportNotConfiguredReason,
  removeImportedPrivateKey,
  sealImportedPrivateKey,
  storeImportedPrivateKey,
  type SealedPrivateKey,
} from '../wallet/private-key-import';
import {
  PASSPHRASE_NFKD_MIGRATION_WARNING,
  setPassphraseUsed,
} from '../wallet/passphrase';
import {
  IMPORT_PHRASE_HINT,
  detectImportSchemes,
  parseImportPhrase,
  validateBip39Mnemonic,
} from '../wallet/bip39-validation';
import { chainConfig, profileFor, SUPPORTED_CHAINS } from '../wallet/chains';
import { filterAllowedChains } from '../wallet/template';
import { ChainSearchSelect, readLastUsedChain } from './chain-search-select';
import { useBeforeUnloadGuard } from './use-beforeunload-guard';
import { WalletReadyActions } from './wallet-ready-actions';
import { Alert, AlertDescription } from '../ui/components/alert';
import { Badge } from '../ui/components/badge';
import { Button } from '../ui/components/button';
import { CopyButton } from '../ui/components/copy-button';
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from '../ui/components/card';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';
import { toast } from '../ui/components/toast';
import {
  Disclosure,
  PageHeader,
  PasswordField,
  SegmentedControl,
} from '../ui/components/patterns';
import { wordlist } from '@scure/bip39/wordlists/english.js';
import { passwordRejectionReason, passwordStrengthHint } from '../ui/password-strength';
import {
  MIN_VAULT_PASSWORD_LENGTH,
  NO_PASSWORD_ACKNOWLEDGEMENT,
  isNoPasswordChoice,
  vaultPasswordChoice,
} from '../ui/vault-password-choice';

// Unique-prefix completion for the recovery-phrase input (repo-study
// Phase 3, item 31): Tab completes the word being typed when exactly
// one BIP-39 word has that prefix. Ambiguous prefixes and already
// complete words are left alone, so Tab keeps its normal focus behaviour
// when nothing expands.
export function expandUniquePrefix(value: string): string {
  const start = value.lastIndexOf(' ') + 1;
  // Iter51: only a word-sized last token can complete; never
  // slice/lowercase an unbounded paste tail.
  if (value.length - start > 8) return value;
  const prefix = value.slice(start).toLowerCase();

  if (!prefix || wordlist.includes(prefix)) return value;

  const matches = wordlist.filter((word) => word.startsWith(prefix));
  return matches.length === 1
    ? `${value.slice(0, start)}${matches[0]} `
    : value;
}

// Watch-only chain auto-detection (UX-major Lane 7 merge, 2026-11-26):
// the format table lives once now, in wallet/address-detection.ts
// (Lane 3), and this function is a thin translation of its result
// into the single chain the watch-only picker needs. Behaviour is
// preserved exactly — the differential test in
// wallet/address-detection-differential.test.ts pins it:
//   - a 0x address is the same address on all 64 EVM chains, so the
//     picker keeps its legacy reading of 'eth';
//   - bare base58 (32-44 chars) is deliberately NOT detected as
//     Solana here: too many chains share the shape, so the picker
//     stays where the user put it for those;
//   - 0x + 64 hex is deliberately NOT detected at all (R13): the
//     shape is an Aptos address, a Starknet address, and a 32-byte
//     private key at once — no format check can tell them apart
//     (isValidAptosAddress and isValidStarknetAddress both accept
//     it), so guessing 'aptos' mis-routed Starknet pastes. The
//     picker stays where the user put it and they pick the chain;
//     a hand pick wins over auto-detection (D-03).
// Extended keys (xpub/zpub/Ltub/dpub/...) never match: they carry no
// address prefix to detect from.
export function detectWatchOnlyChain(value: string): ChainId | null {
  const input = value.trim();
  if (input === '') return null;
  const format = detectAddressFormat(input);
  if (format === null) return null;
  if (format.kind === 'evm') return 'eth';
  if (format.kind === 'secret') return null;
  if (format.chain === 'sol') return null;
  return format.chain;
}

// Merge lane (2026-11-24): the picker used to hardcode the original 22
// chains while validation, derivation and labels already covered all 95
// registry chains — the picker is now the full SUPPORTED_CHAINS list.
// Phase 8: the watch-only chain search offers only chains this
// build's template allows. The picker itself filters again.
const chains: ChainId[] = filterAllowedChains([...SUPPORTED_CHAINS]);
// Token gaps, item 6 + item 8: the picker used to list only the first
// four chains even though validation (validateWatchOnlyImport), address
// derivation (deriveAddresses, incl. the single-address SOL/TON path)
// and the input labels below already cover all 95 registry chains. A
// Solana or Dogecoin address could not be watched at all.

type ImportInputConfig = {
  label: string;
  placeholder: string;
};

const inputConfigByChain: Record<ChainId, ImportInputConfig> = {
  // Lane B (Finish the Product): every chain accepts a plain public
  // address as well as its extended key. An address fans out to every
  // chain in its family (one 0x address covers all 64 0x EVM chains —
  // Lane 80-APP; Ronin keeps its ronin: prefix and Filecoin its f1
  // form, so neither joins the 0x family). The fourteen address-only
  // chains accept an address only: they have no extended public key.
  btc: { label: 'Bitcoin address or account public key (xpub / zpub)', placeholder: 'bc1… or xpub…' },
  eth: { label: 'Ethereum address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  trx: { label: 'TRON address (T…) or account public key (xpub)', placeholder: 'T… or xpub…' },
  ton: { label: 'TON public address', placeholder: 'UQ… or 0:…' },
  sol: { label: 'Solana public address', placeholder: 'GjJy…' },
  bsc: { label: 'BNB Smart Chain address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  matic: { label: 'Polygon address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  arb: { label: 'Arbitrum One address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  op: { label: 'OP Mainnet address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  base: { label: 'Base address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  avax: { label: 'Avalanche C-Chain address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  gnosis: { label: 'Gnosis address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  celo: { label: 'Celo address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  linea: { label: 'Linea address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  mantle: { label: 'Mantle address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  scroll: { label: 'Scroll address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  opbnb: { label: 'opBNB address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  metis: { label: 'Metis address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  aurora: { label: 'Aurora address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  fantom: { label: 'Fantom address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  // Lane A: both LTC serialisations are accepted (Ltub, what this
  // wallet exports, and zpub, what Trust Wallet lists as Litecoin's
  // segwit xpub) — same key.
  ltc: { label: 'Account public key (Ltub or zpub)', placeholder: 'Ltub… or zpub…' },
  // Lane C: both DOGE serialisations are accepted (dpub, what Trust
  // Wallet Core emits, and dgub, what bip_utils emits) — same key.
  doge: { label: 'Dogecoin address or account public key (dpub or dgub)', placeholder: 'D… or dpub…' },
  zksync: { label: 'ZKsync Era address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  cronos: { label: 'Cronos address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  kava: { label: 'Kava address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  filecoin: { label: 'Filecoin address (f1…) or account public key (xpub)', placeholder: 'f1… or xpub…' },
  zora: { label: 'Zora address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  mode: { label: 'Mode address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  fraxtal: { label: 'Fraxtal address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  berachain: { label: 'Berachain address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  sei: { label: 'Sei address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  arbnova: { label: 'Arbitrum Nova address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  worldchain: { label: 'World Chain address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  manta: { label: 'Manta Pacific address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  unichain: { label: 'Unichain address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  ink: { label: 'Ink address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  abstract: { label: 'Abstract address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  soneium: { label: 'Soneium address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  apechain: { label: 'ApeChain address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  sonic: { label: 'Sonic address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  hyperevm: { label: 'HyperEVM address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  monad: { label: 'Monad address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  ronin: { label: 'Ronin address (ronin:…) or account public key (xpub)', placeholder: 'ronin:… or xpub…' },
  immutable: { label: 'Immutable zkEVM address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  fuse: { label: 'Fuse address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  velas: { label: 'Velas address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  syscoin: { label: 'Syscoin address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  theta: { label: 'Theta address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  iotex: { label: 'IoTeX address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  xlayer: { label: 'X Layer address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  boba: { label: 'Boba Network address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  taiko: { label: 'Taiko address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  astar: { label: 'Astar address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  telos: { label: 'Telos address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  conflux: { label: 'Conflux eSpace address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  core: { label: 'Core address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  songbird: { label: 'Songbird address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  rootstock: { label: 'Rootstock address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  pulsechain: { label: 'PulseChain address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  xdc: { label: 'XDC Network address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  chiliz: { label: 'Chiliz address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  etc: { label: 'Ethereum Classic address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  flare: { label: 'Flare address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  zetachain: { label: 'ZetaChain address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  hemi: { label: 'Hemi address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  bob: { label: 'BOB address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  flowevm: { label: 'Flow EVM address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  cosmos: { label: 'Cosmos Hub address (cosmos1…) or account public key (xpub)', placeholder: 'cosmos1… or xpub…' },
  osmosis: { label: 'Osmosis address (osmo1…) or account public key (xpub)', placeholder: 'osmo1… or xpub…' },
  xrp: { label: 'XRP Ledger address (r…) or account public key (xpub)', placeholder: 'r… or xpub…' },
  stellar: { label: 'Stellar public address', placeholder: 'GB3J…' },
  polkadot: { label: 'Polkadot public address', placeholder: '14E9…' },
  near: { label: 'NEAR Protocol public address', placeholder: '5510…' },
  aptos: { label: 'Aptos public address', placeholder: '0xeb…' },
  tezos: { label: 'Tezos public address', placeholder: 'tz1…' },
  algorand: { label: 'Algorand public address', placeholder: 'EP2D…' },
  hedera: { label: 'Hedera public address', placeholder: '0.0.…' },
  injective: { label: 'Injective address (inj1…) or account public key (xpub)', placeholder: 'inj1… or xpub…' },
  celestia: { label: 'Celestia address (celestia1…) or account public key (xpub)', placeholder: 'celestia1… or xpub…' },
  dydx: { label: 'dYdX address (dydx1…) or account public key (xpub)', placeholder: 'dydx1… or xpub…' },
  seicosmos: { label: 'Sei (Cosmos) address (sei1…) or account public key (xpub)', placeholder: 'sei1… or xpub…' },
  axelar: { label: 'Axelar address (axelar1…) or account public key (xpub)', placeholder: 'axelar1… or xpub…' },
  noble: { label: 'Noble address (noble1…) or account public key (xpub)', placeholder: 'noble1… or xpub…' },
  juno: { label: 'Juno address (juno1…) or account public key (xpub)', placeholder: 'juno1… or xpub…' },
  // Lane B: no xpub for any of the three — Cardano is Ed25519, Kaspa
  // has no Wallet Core coin, Starknet keys are ground from a private
  // key — so the input is a plain public address only.
  cardano: { label: 'Cardano address (addr1…)', placeholder: 'addr1…' },
  kaspa: { label: 'Kaspa address (kaspa:…)', placeholder: 'kaspa:…' },
  starknet: { label: 'Starknet address (0x…)', placeholder: '0x…' },
  // Lane E (redo2, 2026-12-09): the 6 new EVM chains take the shared
  // 0x/xpub input; Sui and Provenance are address-only (no xpub).
  robinhood: { label: 'Robinhood Chain address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  arc: { label: 'Arc address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  plasma: { label: 'Plasma address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  stable: { label: 'Stable address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  pharos: { label: 'Pharos address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
  sui: { label: 'Sui address (0x…)', placeholder: '0x…' },
  provenance: { label: 'Provenance address (pb1…)', placeholder: 'pb1…' },
  hyperliquid: { label: 'Hyperliquid L1 address (0x…) or account public key (xpub)', placeholder: '0x… or xpub…' },
};

// Text diet: the visible watch-only label is short; the full
// chain-specific config label stays as the input aria-label.
function watchOnlyVisibleLabel(chain: ChainId): string {
  const full = inputConfigByChain[chain].label;
  if (full.includes('or account public key')) return 'Address or xpub';
  if (full.includes('account public key')) return 'Public key';
  return 'Address';
}

const DISPLAY_ORDER = ['eth', 'btc', 'trx', 'ton'] as const;
const CHAIN_LABELS: Record<string, string> = {
  eth: 'Ethereum',
  btc: 'Bitcoin',
  trx: 'TRON',
  ton: 'TON',
};

type ImportMode = 'phrase' | 'private-key' | 'watch-only';
type PhraseStep = 'enter' | 'preview' | 'saved' | 'same' | 'different';

/**
 * Derived-address list shared by the four phrase-step cards (same
 * phrase, different phrase, preview, restored). The preview and
 * restored cards offer a copy button per address; the comparison
 * cards do not.
 */
function DerivedAddressesList({
  derived,
  copyable,
}: {
  derived: WalletAddresses;
  copyable: boolean;
}) {
  return (
    <ul className="space-y-3">
      {DISPLAY_ORDER.map((chainId) => (
        <li key={chainId} className="space-y-1">
          {copyable ? (
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="text-base font-semibold">{CHAIN_LABELS[chainId]}</div>
              <CopyButton
                value={derived[chainId]}
                label={`Copy ${CHAIN_LABELS[chainId]} address`}
              />
            </div>
          ) : (
            <div className="text-base font-semibold">{CHAIN_LABELS[chainId]}</div>
          )}
          <code className="block break-all rounded-flat-sm border border-border bg-paper p-3 font-mono text-sm leading-5 text-ink">
            {derived[chainId]}
          </code>
        </li>
      ))}
    </ul>
  );
}

// Paste handling: phrases copied from paper notes or other wallets
// often arrive with line breaks or repeated spaces. Normalise the
// whitespace only — the words themselves are never altered, and the
// same validation runs on submit.
export function normalisePhrasePaste(value: string): string {
  // Iter51: bound the paste work. An overlong paste is not
  // applied at all (empty), never truncated into a phrase
  // that could silently differ from what was copied; the
  // paste handler names it.
  if (value.length > 4_096) return '';
  return value.replace(/\s+/g, ' ').trim();
}

export function ImportWalletScreen() {
  const {
    xpubs,
    addXpub,
    addWatchOnlyAddress,
    refreshVaultAccounts,
    resetReceiveRotation = () => {},
    vaultAddresses,
    vaultAccounts,
    vaultPassphraseNeeded,
    createVaultAccounts,
    selectVaultAccount,
    enabledChains,
    setChainEnabled,
    devnetEnabled,
  } = useWallet();
  const imported = chains
    .map((id) => xpubs[id])
    .filter((wallet): wallet is WatchOnlyWallet => wallet !== null);
  // Lane 5: Welcome's tertiary "Watch a wallet" links here with
  // ?mode=watch-only, so a user who only wants to look lands straight
  // on the Watch-only tab instead of having to find it.
  const location = useLocation();
  const [mode, setMode] = useState<ImportMode>(() =>
    new URLSearchParams(location.search).get('mode') === 'watch-only'
      ? 'watch-only'
      : 'phrase',
  );

  // Mode B (watch-only) state — existing behaviour, unchanged.
  // P1 (Lane S1): the chain starts at the last-used chain.
  // Deep Audit 2 (C-F15): the fallback is Ethereum, matching
  // Address book and Price alerts — Track and Import used to open
  // on Bitcoin instead.
  const [chain, setChain] = useState<ChainId>(() => readLastUsedChain(chains) ?? 'eth');
  const [xpub, setXpub] = useState('');
  const [label, setLabel] = useState('');
  const [error, setError] = useState<string | null>(null);
  // Lane 5: the chain detected from what the user pasted, if the
  // value is unambiguous (see detectWatchOnlyChain). Shown under the
  // input as "Detected: Ethereum" — the picker follows the paste, so
  // a valid address for another chain is never rejected for being
  // pasted under the wrong chain.
  const [detectedChain, setDetectedChain] = useState<ChainId | null>(null);
  // Deep-testing fixes (D-03): whether the chain picker was chosen by
  // hand in this session. A hand pick wins over auto-detection — a
  // paste never silently overrides it (a Starknet address used to be
  // re-routed to Aptos by the legacy 0x+64-hex rule in
  // detectWatchOnlyChain, and the mis-routed wallet then blocked the
  // real Aptos import as "already watched").
  const [chainExplicitlyPicked, setChainExplicitlyPicked] = useState(false);
  // Lane B: the result of the last successful watch-only add — how many
  // chains an address fanned out to, and how many were already watched.
  const [notice, setNotice] = useState<string | null>(null);
  const [isAdding, setIsAdding] = useState(false);

  // Mode A (recovery phrase) state.
  const [phrase, setPhrase] = useState('');
  const [phraseStep, setPhraseStep] = useState<PhraseStep>('enter');
  const [normalizedMnemonic, setNormalizedMnemonic] = useState<string | null>(null);
  const [derived, setDerived] = useState<WalletAddresses | null>(null);
  const [phraseError, setPhraseError] = useState<string | null>(null);
  const [vaultPassword, setVaultPassword] = useState('');
  const [vaultPasswordConfirm, setVaultPasswordConfirm] = useState('');
  // Empty password is a deliberate, acknowledged choice — never a
  // silent default (see ui/vault-password-choice.ts).
  const [noPasswordAcknowledged, setNoPasswordAcknowledged] =
    useState(false);
  // Whether the just-saved vault was created without a password, so the
  // "Wallet restored" card can say so plainly.
  const [savedWithoutPassword, setSavedWithoutPassword] = useState(false);
  const [passwordError, setPasswordError] = useState<string | null>(null);
  // The BIP-39 passphrase (extra word) that came with the pasted
  // phrase, if any — from the split, never typed separately. It is never
  // stored; it shapes the previewed addresses below.
  const [splitPassphrase, setSplitPassphrase] = useState('');
  // B03: separate byte-exact passphrase field; spaces are significant.
  const [passphraseField, setPassphraseField] = useState('');
  // B11: scheme candidates for the current paste + explicit BIP-39 confirm.
  const [schemeCandidates, setSchemeCandidates] = useState<string[]>([]);
  const [bip39Confirmed, setBip39Confirmed] = useState(false);
  // B12: both Solana paths, shown in the preview.
  const [solanaCandidates, setSolanaCandidates] = useState<SolanaImportCandidate[]>([]);
  const [isRestoring, setIsRestoring] = useState(false);
  const [isSaving, setIsSaving] = useState(false);
  // Q3 (DECISIONS §61 follow-up): the restore path creates a vault
  // with the same async KDF as the create path, so it has the same
  // silently-aborted window. True only from "Save to vault" until
  // createVault settles; lifts the moment the vault is persisted.
  const [isSavingVault, setIsSavingVault] = useState(false);
  useBeforeUnloadGuard(isSavingVault);
  const [vaultExists, setVaultExists] = useState(false);
  const [addedAccount, setAddedAccount] = useState<number | null>(null);
  const [isAddingAccount, setIsAddingAccount] = useState(false);
  // True when a vault exists but its addresses are not in memory (it is
  // locked), so a pasted phrase cannot be compared with it yet.
  const [compareUnavailable, setCompareUnavailable] = useState(false);
  // Deep Audit 2 (D-F6): the replace-vault confirm is armed, never
  // one tap — deleting the current vault is destructive.
  const [replaceArmed, setReplaceArmed] = useState(false);
  // Confirmed replacement is not executed until the new wallet is
  // saved. Until then the current vault stays untouched, so backing
  // out of the password step cannot strand the user with no wallet.
  const [replaceConfirmed, setReplaceConfirmed] = useState(false);

  // Clear the phrase when the screen unmounts.
  useEffect(() => () => {
    setPhrase('');
    setPassphraseField('');
    setSplitPassphrase('');
    setNormalizedMnemonic(null);
  }, []);

  useEffect(() => {
    setVaultExists(hasVault());
  }, [mode]);

  async function handlePhraseSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isRestoring) return;
    setPhraseError(null);
    setAddedAccount(null);
    setCompareUnavailable(false);
    setReplaceArmed(false);
    setReplaceConfirmed(false);
    // One field takes every form: 12/15/18/21/24 words, or more words
    // where the rest is the BIP-39 passphrase (the 25-word form).
    // The input is cleared immediately: a rejected phrase must not linger.
    const pasted = phrase;
    const separatePassphrase = passphraseField;
    const detection = detectImportSchemes(pasted);
    setSchemeCandidates(detection.candidates);
    if (detection.candidates.length > 1 && !bip39Confirmed) {
      setPhraseError(
        'This phrase could belong to more than one scheme: ' +
          detection.candidates.join(', ') +
          '. Tick the BIP-39 confirmation below if it is a BIP-39 phrase, so the choice is yours and never guessed.',
      );
      return;
    }
    setPhrase('');
    setPassphraseField('');
    let split: { mnemonic: string; passphrase: string };
    try {
      split = parseImportPhrase(pasted, separatePassphrase);
    } catch (cause) {
      setPhraseError(cause instanceof Error ? cause.message : IMPORT_PHRASE_HINT);
      return;
    }
    setIsRestoring(true);
    try {
      const restored = await restoreWallet(split.mnemonic);
      const addresses = await deriveAddresses(restored, split.passphrase);
      setSolanaCandidates(
        await deriveSolanaImportCandidates(restored, split.passphrase),
      );
      setNormalizedMnemonic(restored);
      setSplitPassphrase(split.passphrase);
      setDerived(addresses);
      // Lane C, item 6: a vault already exists. The old code blocked
      // here and told the user to delete it — even for the SAME phrase.
      // Instead, compare the derived addresses with the vault's: the
      // same phrase offers a new account from it; a different phrase
      // still needs a vault replace (one vault per phrase).
      if (hasVault()) {
        const currentEth = vaultAddresses.eth[0];
        const currentBtc = vaultAddresses.btc[0];
        if (currentEth === undefined || currentBtc === undefined) {
          // The vault is locked, so its addresses are not in memory
          // and nothing can be compared yet.
          setCompareUnavailable(true);
          setPhraseStep('different');
        } else if (
          addresses.eth === currentEth &&
          addresses.btc === currentBtc
        ) {
          setPhraseStep('same');
        } else {
          setPhraseStep('different');
        }
        return;
      }
      setPhraseStep('preview');
    } catch {
      setNormalizedMnemonic(null);
      setDerived(null);
      setSplitPassphrase('');
      setPhraseError(
        'That recovery phrase is not valid. Check every word and try again.',
      );
    } finally {
      setIsRestoring(false);
    }
  }

  // Lane C, item 6: the pasted phrase is the same as the vault's.
  // Add a new account from it (Account 2, Account 3, …) — no deletion,
  // no replacement. Blocked while the vault's BIP-39 passphrase is
  // unknown to the session: a new account derived without it would get
  // the wrong addresses.
  async function handleAddSamePhraseAccount() {
    if (isAddingAccount) return;
    setPhraseError(null);
    setIsAddingAccount(true);
    try {
      const added = await createVaultAccounts(1);
      const next = added[0];
      if (next === undefined) throw new Error('No account was created.');
      // Same as the save path: no background fetch on the import
      // screen — the viewing screens fetch on mount.
      await selectVaultAccount(next, { skipBackgroundRefresh: true });
      setAddedAccount(next);
    } catch (cause) {
      setPhraseError(
        cause instanceof Error
          ? cause.message
          : 'The account could not be added. Please try again.',
      );
    } finally {
      setIsAddingAccount(false);
    }
  }

  async function handleSaveSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isSaving || normalizedMnemonic === null) return;
    setPhraseError(null);
    setPasswordError(null);
    // The password is optional (owner order 2026-11-28), but both
    // fields empty now needs the explicit acknowledgement below:
    // a no-password vault can be opened (and spent from) by anyone
    // with this device or a copy of its browser storage. A password
    // that IS set must be at least 8 characters and match its repeat.
    const choice = vaultPasswordChoice(
      vaultPassword,
      vaultPasswordConfirm,
      noPasswordAcknowledged,
    );
    if (
      choice.state !== 'password-set' &&
      choice.state !== 'no-password-acknowledged'
    ) {
      setPasswordError(choice.error);
      return;
    }
    setIsSaving(true);
    setIsSavingVault(true);
    try {
      const profileIds = [...new Set(SUPPORTED_CHAINS.map((chainId) => profileFor(chainId)))];
      const mnemonic = normalizedMnemonic;
      const passphrase = splitPassphrase;
      // Merge 1 (Lane B): an imported mnemonic is recorded as
      // 'imported', not 'created' — createVault's default provenance is
      // 'created', which is only correct for the create-wallet flow.
      const saveVault = replaceConfirmed ? replaceVault : createVault;
      await saveVault(mnemonic, vaultPassword, profileIds, passphrase, {
        source: 'imported',
        isTesting: false,
      });
      // The vault is persisted now — the guard lifts before the
      // (recoverable on next load) address refresh below.
      setIsSavingVault(false);
      setVaultExists(true);
      setReplaceConfirmed(false);
      // A new phrase starts HD receive rotation at index 0.
      resetReceiveRotation();
      setNormalizedMnemonic(null);
      setSavedWithoutPassword(vaultPassword.length === 0);
      setVaultPassword('');
      setVaultPasswordConfirm('');
      setPassphraseUsed(passphrase.length > 0);
      setSplitPassphrase('');
      // Import stays local: no balance/history fetch here (see
      // addXpub in wallet-context) — the dashboard and the asset list
      // fetch on mount when the user looks at the wallet.
      await refreshVaultAccounts(undefined, { skipBackgroundRefresh: true });
      setPhraseStep('saved');
    } catch {
      setNormalizedMnemonic(null);
      setPhraseError(
        'The wallet could not be saved. Please try again.',
      );
    } finally {
      setIsSaving(false);
      setIsSavingVault(false);
    }
  }

  // Mode C (private key) state. The key draft lives only until submit,
  // when it is cleared before sealing — the same discipline as the
  // phrase and watch-only fields.
  const [pkDraft, setPkDraft] = useState('');
  const [pkPassword, setPkPassword] = useState('');
  const [pkPasswordConfirm, setPkPasswordConfirm] = useState('');
  const [pkAcknowledged, setPkAcknowledged] = useState(false);
  const [pkError, setPkError] = useState<string | null>(null);
  const [pkNotice, setPkNotice] = useState<string | null>(null);
  const pkNoticeRef = useRef<HTMLDivElement | null>(null);
  // The success notice renders below the warnings and password
  // fields; without this a first-timer can miss that the import
  // worked (launch-loop-again iteration 2).
  useEffect(() => {
    if (pkNotice !== null) {
      pkNoticeRef.current?.scrollIntoView?.({ block: 'nearest' });
    }
  }, [pkNotice]);
  const [pkBusy, setPkBusy] = useState(false);
  const [importedKeys, setImportedKeys] = useState<SealedPrivateKey[]>(() =>
    listImportedPrivateKeys(),
  );
  const pkUnavailable = privateKeyImportNotConfiguredReason();

  useEffect(() => () => {
    setPkDraft('');
    setPkPassword('');
    setPkPasswordConfirm('');
  }, []);

  async function handlePrivateKeySubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pkBusy) return;
    setPkError(null);
    setPkNotice(null);
    const draft = pkDraft;
    setPkDraft('');
    if (!pkAcknowledged) {
      setPkError('Read the warnings and tick the acknowledgement first.');
      return;
    }
    const pkRejection = passwordRejectionReason(pkPassword);
    if (pkRejection !== null) {
      setPkError(pkRejection);
      return;
    }
    if (pkPassword.length < MIN_VAULT_PASSWORD_LENGTH) {
      setPkError(
        `Set a password of at least ${MIN_VAULT_PASSWORD_LENGTH} characters — an imported key is never stored unprotected.`,
      );
      return;
    }
    if (pkPassword !== pkPasswordConfirm) {
      setPkError('Passwords do not match.');
      return;
    }
    setPkBusy(true);
    try {
      const result = await sealImportedPrivateKey({
        family: 'evm',
        privateKey: draft,
        password: pkPassword,
        warningsAcknowledged: pkAcknowledged,
      });
      if (result.status !== 'ok') {
        setPkError(result.reason);
        return;
      }
      const stored = storeImportedPrivateKey(result.sealed);
      if (stored.status !== 'ok') {
        setPkError(stored.reason);
        return;
      }
      setImportedKeys(listImportedPrivateKeys());
      setPkPassword('');
      setPkPasswordConfirm('');
      setPkAcknowledged(false);
      setPkNotice(
        `Imported ${result.sealed.address}. It is sealed on this device. You can send from it on EVM chains from Wallets.`,
      );
      toast.success('Private key imported.');
    } catch {
      setPkError('The key could not be imported. Please try again.');
    } finally {
      setPkBusy(false);
    }
  }

  function handleRemoveImportedKey(address: string): void {
    if (removeImportedPrivateKey(address)) {
      setImportedKeys(listImportedPrivateKeys());
      setPkNotice(`Removed ${address}. The sealed copy on this device is gone.`);
    }
  }

  // Lane 5: detect the chain from the pasted value as it is typed,
  // and let the picker follow an unambiguous paste (see
  // detectWatchOnlyChain). The input is never cleared here — only a
  // rejected submit clears it, as before. Deep-testing fixes (D-03):
  // the picker follows a paste only when the user has NOT picked a
  // chain by hand — an explicit pick wins, and the "Detected:" line
  // below says so instead of silently re-routing the address.
  function handleWatchOnlyInput(value: string): void {
    // Iter51: bound the retained paste (detection was already
    // bounded); an overlong value is refused, not retained.
    if (value.length > 2_048) {
      setError('That paste is too long to be a wallet address or public key.');
      return;
    }
    setXpub(value);
    setError(null);
    setNotice(null);
    const detected = detectWatchOnlyChain(value);
    setDetectedChain(detected);
    if (detected !== null && detected !== chain && !chainExplicitlyPicked) setChain(detected);
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isAdding) return;

    const publicKey = xpub.trim();
    // T41: clear the draft immediately. A pasted mnemonic or private key
    // must not linger in the field (and in React state / the DOM) after
    // a rejected submission; the old code returned on validation failure
    // with the input still populated.
    setXpub('');
    // Deep Audit 2 (U-DET): the "Detected:" line describes the field,
    // so it clears with the field — a successful add used to leave
    // "Detected: Ethereum…" under an empty input.
    setDetectedChain(null);
    // T43 r2b Fix (a): validate before setting the adding state, so a
    // rejected value reports its specific error and returns early.
    const validation = await validateWatchOnlyImport(chain, publicKey);
    if (!validation.ok) {
      // Clear again inside the failure block (already cleared above by
      // the T41 step): the rejection path must clear before reporting.
      setXpub('');
      // Lane 5: a value that is a valid address for ANOTHER chain was
      // the commonest rejection (a 0x address pasted under Bitcoin).
      // Name the chain it looks like instead of reporting the raw
      // validator jargon ("invalid base58 character in extended key").
      // Deep Audit 2 (D-F2): the fallback used to interpolate the
      // raw validator message verbatim, so garbage input reported
      // "invalid base58 character in extended key" with no full
      // stop before the next sentence. Plain language instead.
      const detected = detectWatchOnlyChain(publicKey);
      setError(
        detected !== null && detected !== chain
          ? `That looks like a ${chainConfig(detected).displayName} address, not a ${chainConfig(chain).displayName} one. The input was cleared — pick ${chainConfig(detected).displayName} above and try again. Never paste a mnemonic or private key here.`
          : `That doesn't look like a wallet address or public key. The input was cleared; never paste a mnemonic, seed or private key here.`,
      );
      return;
    }

    setError(null);
    setNotice(null);
    setIsAdding(true);
    try {
      // 1B-F22: validated once above — same chain and input, nothing
      // async in between — so the pre-check's `validation` is reused
      // below (validation.kind). Re-validating here called the
      // validator twice per submit.
      // Lane B: a plain address fans out to every chain in its family
      // (one 0x address covers all 64 EVM chains); an extended key
      // watches one chain, as before.
      if (validation.kind === 'address') {
        const { added, skipped, persisted } = await addWatchOnlyAddress(chain, publicKey, label.trim());
        if (added.length === 0) {
          setNotice(
            skipped.length === 1
              ? 'That address is already watched on this chain. Nothing changed.'
              : `That address is already watched on all ${skipped.length} chains in its family. Nothing changed.`,
          );
          // Hero-switcher fix (D6): nothing was added, so no success
          // toast — the old code fired "Watch-only wallet added."
          // above this same "Nothing changed." notice, contradicting
          // itself in one view. The underlying one-address-per-chain
          // model (a second EVM address can never be added while the
          // first occupies the family's slots) is a separate follow-up.
        } else {
          setNotice(
            `Watching this address on ${added.length} ${added.length === 1 ? 'chain' : 'chains'}` +
              (skipped.length > 0
                ? ` (${skipped.length} ${skipped.length === 1 ? 'chain' : 'chains'} already watched — kept as they were).`
                : '.') +
              (persisted
                ? ''
                : ' Not saved — storage is full or blocked on this device, so it is kept for this session only and will disappear on reload.'),
          );
          if (persisted) toast.success('Watch-only wallet added.');
        }
      } else {
        const persisted = await addXpub(chain, publicKey, label.trim());
        setNotice(
          `Added. Watching this wallet on ${chainConfig(chain).displayName}.` +
            (persisted
              ? ''
              : ' Not saved — storage is full or blocked on this device, so it is kept for this session only and will disappear on reload.'),
        );
        if (persisted) toast.success('Watch-only wallet added.');
      }
      setLabel('');
    } catch {
      setError('The wallet could not be added. Please try again.');
    } finally {
      setIsAdding(false);
    }
  }

  return (
    <div className="mx-auto w-full max-w-[640px] space-y-6">
      <PageHeader title="Import a wallet" />
      <SegmentedControl
        ariaLabel="Import mode"
        options={[
          { value: 'phrase', label: 'Phrase' },
          { value: 'private-key', label: 'Private key' },
          { value: 'watch-only', label: 'Watch-only' },
        ]}
        value={mode}
        onChange={setMode}
        className="flex w-full [&>button]:flex-1"
      />

      {mode === 'private-key' && (
        <Card>
          <CardHeader>
            <CardTitle>Import a private key</CardTitle>
            <CardDescription>
              One EVM key, one address, every EVM chain. Solana, TON,
              Bitcoin and other key types are not supported.
            </CardDescription>
          </CardHeader>
          <CardContent className="space-y-4">
            {pkUnavailable !== null ? (
              <Alert variant="destructive" role="alert">
                <AlertDescription>{pkUnavailable}</AlertDescription>
              </Alert>
            ) : (
              <form className="space-y-4" noValidate onSubmit={(event) => void handlePrivateKeySubmit(event)}>
                <fieldset disabled={pkBusy} className="space-y-4">
                  <Alert variant="destructive">
                    <AlertDescription>
                      <ul className="list-disc space-y-1 pl-5">
                        {PRIVATE_KEY_IMPORT_WARNINGS.map((warning) => (
                          <li key={warning}>{warning}</li>
                        ))}
                      </ul>
                    </AlertDescription>
                  </Alert>
                  {/* Iter22: a typed private key never prints. */}
                  <div className="space-y-2" data-print-hide>
                    <Label htmlFor="private-key-input">EVM private key</Label>
                    <Input
                      id="private-key-input"
                      type="password"
                      autoComplete="off"
                      autoCapitalize="off"
                      autoCorrect="off"
                      spellCheck={false}
                      placeholder="64 hex characters, with or without 0x"
                      value={pkDraft}
                      onChange={(event) => { setPkDraft(event.target.value); setPkError(null); }}
                    />
                  </div>
                  <p className="bawa-print-only text-base">
                    Private key hidden in print.
                  </p>
                  <PasswordField
                    id="private-key-password"
                    label="Password for this key"
                    autoComplete="new-password"
                    value={pkPassword}
                    onChange={(event) => { setPkPassword(event.target.value); setPkError(null); }}
                    hint={passwordStrengthHint(pkPassword) ?? 'Min. 8 characters. The key is sealed under it on this device.'}
                  />
                  <PasswordField
                    id="private-key-password-confirm"
                    label="Repeat password"
                    autoComplete="new-password"
                    value={pkPasswordConfirm}
                    onChange={(event) => { setPkPasswordConfirm(event.target.value); setPkError(null); }}
                  />
                  <label className="flex items-start gap-3 text-sm">
                    <input
                      type="checkbox"
                      className="mt-1 h-5 w-5 shrink-0"
                      checked={pkAcknowledged}
                      onChange={(event) => { setPkAcknowledged(event.target.checked); setPkError(null); }}
                    />
                    <span>
                      I have read the warnings. I understand there are no
                      backup words for this key and anyone who has seen it
                      can take the funds.
                    </span>
                  </label>
                  {pkError && (
                    <Alert variant="destructive" role="alert">
                      <AlertDescription>{pkError}</AlertDescription>
                    </Alert>
                  )}
                  {pkNotice && (
                    <div ref={pkNoticeRef}>
                      <Alert>
                        <AlertDescription>{pkNotice}</AlertDescription>
                      </Alert>
                    </div>
                  )}
                  <Button type="submit" size="lg" className="w-full">
                    {pkBusy ? 'Importing…' : 'Import key'}
                  </Button>
                </fieldset>
              </form>
            )}
            {importedKeys.length > 0 && (
              <div className="space-y-3">
                <h3 className="text-sm font-medium">Imported keys on this device</h3>
                {importedKeys.map((row) => (
                  <div
                    key={row.address}
                    className="flex flex-wrap items-center gap-2 rounded-lg border p-3"
                  >
                    <span className="min-w-0 flex-1 break-all font-mono text-xs">
                      {row.address}
                    </span>
                    <CopyButton value={row.address} label="Copy address" />
                    <Button type="button" asChild>
                      <Link to={`/send-imported-key?from=${row.address}`}>Send</Link>
                    </Button>
                    <Button
                      type="button"
                      variant="secondary"
                      onClick={() => handleRemoveImportedKey(row.address)}
                    >
                      Remove
                    </Button>
                  </div>
                ))}
                <p className="text-sm text-muted-foreground">
                  Sealed under the password set at import. Send signs
                  offline on EVM chains after a review.
                </p>
              </div>
            )}
          </CardContent>
        </Card>
      )}

      <div className="space-y-6">
      {mode === 'phrase' && vaultExists && (
        <Alert>
          <AlertDescription>
            Same phrase? Add an account. A different phrase replaces the wallet.
          </AlertDescription>
        </Alert>
      )}

      {mode === 'phrase' && phraseStep === 'enter' && (
        <Card>
          <CardHeader>
            <CardDescription>12, 15, 18, 21 or 24 words, in order. Cleared after use.</CardDescription>
          </CardHeader>
          <CardContent>
            <form className="space-y-4" noValidate onSubmit={(event) => void handlePhraseSubmit(event)}>
              <fieldset disabled={isRestoring} className="space-y-4">
                {/* Iter22: a typed recovery phrase never prints. */}
                <div className="space-y-2" data-print-hide>
                  <Label htmlFor="recovery-phrase">Recovery phrase</Label>
                  <Input
                    id="recovery-phrase"
                    type="text"
                    className="font-mono"
                    value={phrase}
                    onChange={(event) => {
                      setPhrase(event.target.value);
                      setPhraseError(null);
                      setBip39Confirmed(false);
                      setSchemeCandidates([]);
                    }}
                    onPaste={(event) => {
                      const pasted = event.clipboardData.getData('text');
                      if (pasted === '') return;
                      event.preventDefault();
                      if (pasted.length > 4_096) {
                        setPhraseError('That paste is too long to be a recovery phrase.');
                        return;
                      }
                      setPhrase(normalisePhrasePaste(pasted));
                      setPhraseError(null);
                    }}
                    aria-invalid={phraseError !== null}
                    aria-describedby={phraseError ? 'recovery-phrase-error' : undefined}
                    onKeyDown={(event) => {
                      if (isComposingKey(event)) return;
                      if (event.key !== 'Tab' || event.shiftKey) return;
                      const expanded = expandUniquePrefix(phrase);
                      if (expanded !== phrase) {
                        event.preventDefault();
                        setPhrase(expanded);
                      }
                    }}
                    autoComplete="off"
                    autoCapitalize="none"
                    autoCorrect="off"
                    spellCheck={false}
                    placeholder="word word word…"
                  />
                  {/* Lane 5: live word count (DESIGN-SYSTEM §6). The
                      old placeholder carried the whole instruction and
                      clipped at 390 px; the count is what the user
                      needs while typing. */}
                  {phrase.trim() !== '' && (
                    <p className="text-sm text-muted-foreground">
                      {(() => {
                        const count = phrase.trim().split(/\s+/).length;
                        // 1B-F21: 25 words is an accepted form — the 25th
                        // word is the BIP-39 passphrase (see "About the
                        // 25th word" below), so it reads "ready to
                        // restore" like the phrase lengths, not as an
                        // error.
                        // Iter16: the tick means valid, not just
                        // counted — twelve nonsense words used to
                        // earn "12 words ✓". Wordlist + checksum
                        // decide; 25 checks the first 24.
                        const words = phrase
                          .trim()
                          .split(/\s+/)
                          .map((word) => word.toLowerCase());
                        const valid =
                          count === 25
                            ? validateBip39Mnemonic(words.slice(0, 24).join(' '))
                            : [12, 15, 18, 21, 24].includes(count) &&
                              validateBip39Mnemonic(words.join(' '));
                        return [12, 15, 18, 21, 24, 25].includes(count)
                          ? valid
                            ? count === 25
                              ? '25 words — 24 plus passphrase ✓'
                              : `${count} words ✓`
                            : `${count} words entered — not a valid phrase yet. Check every word.`
                          : `${count} ${count === 1 ? 'word' : 'words'} — a phrase has 12, 15, 18, 21 or 24 words (25 with a passphrase).`;
                      })()}
                    </p>
                  )}
                  <Disclosure title="Advanced">
                    <div className="space-y-3">
                      <p className="text-sm leading-5 text-muted-foreground">
                        BIP-39 passphrase: use its own field so spaces
                        are kept exactly as set. Never stored; a
                        different passphrase = a different wallet
                        (Cardano unchanged).{' '}
                        {PASSPHRASE_NFKD_MIGRATION_WARNING}
                      </p>
                      <div className="space-y-2" data-print-hide>
                        <Label htmlFor="import-passphrase">
                          Passphrase (only if this wallet uses one)
                        </Label>
                        <Input
                          id="import-passphrase"
                          type="password"
                          value={passphraseField}
                          onChange={(event) => {
                            setPassphraseField(event.target.value);
                            setPhraseError(null);
                          }}
                          autoComplete="off"
                          autoCapitalize="none"
                          autoCorrect="off"
                          spellCheck={false}
                          placeholder="Exact passphrase, spaces included"
                        />
                      </div>
                    </div>
                  </Disclosure>
                  {(schemeCandidates.length > 1 ||
                    detectImportSchemes(phrase).candidates.length > 1) && (
                    <div className="space-y-2">
                      <p className="text-sm leading-5">
                        This phrase could belong to:{' '}
                        {(schemeCandidates.length > 1
                          ? schemeCandidates
                          : detectImportSchemes(phrase).candidates
                        ).join(', ')}
                        . Bawa restores
                        BIP-39 phrases.
                      </p>
                      <label className="flex min-h-11 items-start gap-3 text-sm">
                        <input
                          id="import-bip39-confirmation"
                          type="checkbox"
                          className="mt-1 h-5 w-5 shrink-0"
                          checked={bip39Confirmed}
                          onChange={(event) =>
                            setBip39Confirmed(event.target.checked)
                          }
                        />
                        <span>
                          This is a BIP-39 recovery phrase — restore it
                          as BIP-39.
                        </span>
                      </label>
                    </div>
                  )}
                </div>
                <p className="bawa-print-only text-base">
                  Recovery phrase hidden in print.
                </p>
                {phraseError && (
                  <p id="recovery-phrase-error" role="alert" className="text-sm font-medium leading-5 text-error-text">
                    {phraseError}
                  </p>
                )}
                <Button type="submit" size="lg" className="w-full" disabled={isRestoring}>
                  {isRestoring ? 'Restoring…' : 'Restore wallet'}
                </Button>
              </fieldset>
            </form>
          </CardContent>
        </Card>
      )}

      {mode === 'phrase' && phraseStep === 'same' && derived !== null && (
        <Card>
          <CardHeader>
            <CardTitle>Same phrase</CardTitle>
            <CardDescription>Addresses match — add an account.</CardDescription>
          </CardHeader>
          <CardContent className="space-y-4">
            <DerivedAddressesList derived={derived} copyable={false} />
            {addedAccount !== null ? (
              <>
                <p role="status" className="text-base leading-6">
                  {accountName(addedAccount)} added, with its own addresses.
                </p>
                <Button asChild size="wrap">
                  <Link to="/wallets">See your accounts</Link>
                </Button>
              </>
            ) : (
              <>
                {vaultPassphraseNeeded && splitPassphrase !== '' && (
                  <Alert>
                    <AlertDescription>
                      Unlock with your BIP-39 passphrase first — adding now would derive the wrong addresses.
                    </AlertDescription>
                  </Alert>
                )}
                <Button
                  type="button"
                  disabled={isAddingAccount || (vaultPassphraseNeeded && splitPassphrase !== '')}
                  onClick={() => void handleAddSamePhraseAccount()}
                  size="wrap"
                >
                  {isAddingAccount
                    ? 'Adding…'
                    : `Add as ${accountName(vaultAccounts.length === 0 ? 0 : Math.max(...vaultAccounts) + 1)}`}
                </Button>
                {vaultPassphraseNeeded && splitPassphrase !== '' && (
                  <Button asChild variant="secondary" size="wrap">
                    <Link to="/lock" aria-label="Unlock with your BIP-39 passphrase">Unlock</Link>
                  </Button>
                )}
              </>
            )}
            <Button
              type="button"
              variant="secondary"
              onClick={() => {
                setPhraseStep('enter');
                setDerived(null);
                setNormalizedMnemonic(null);
                setSplitPassphrase('');
                setAddedAccount(null);
              }}
            >
              Back
            </Button>
          </CardContent>
        </Card>
      )}

      {mode === 'phrase' && phraseStep === 'different' && derived !== null && (
        <Card>
          <CardHeader>
            <CardTitle>
              {compareUnavailable
                ? 'Your wallet is locked'
                : 'Different phrase'}
            </CardTitle>
            {compareUnavailable && (
              <CardDescription>Unlock to compare this phrase.</CardDescription>
            )}
          </CardHeader>
          <CardContent className="space-y-4">
            <DerivedAddressesList derived={derived} copyable={false} />
            {compareUnavailable ? (
              <p className="text-base leading-6">
                Unlock, then restore to compare.
              </p>
            ) : (
              <p className="text-base leading-6">
                Replacing removes this wallet from this device when the
                new wallet is saved. Keep its phrase written down.
              </p>
            )}
            {/* Deep Audit 2 (D-F6): the different-phrase screen used
                to dead-end at "delete the vault first" with no path
                here — the user had to leave for Security, delete, and
                start the import over. Replace is a two-step confirm:
                arm, then confirm, and the screen drops into the
                normal save flow (password choice included) with the
                entered phrase still loaded. */}
            {!compareUnavailable && replaceArmed && (
              <Alert>
                <AlertDescription>
                  This wallet stays on the device until the new wallet
                  is saved. After that, only its written phrase restores it.
                </AlertDescription>
              </Alert>
            )}
            <div className="flex flex-col gap-3">
              {!compareUnavailable && !replaceArmed && (
                <Button
                  type="button"
                  variant="secondary"
                  onClick={() => setReplaceArmed(true)}
                >
                  Replace wallet
                </Button>
              )}
              {!compareUnavailable && replaceArmed && (
                <>
                  <Button
                    type="button"
                    variant="primary"
                    onClick={() => {
                      // Confirm only. The old vault is replaced inside
                      // the save operation after the new envelope has
                      // been encrypted, never before it.
                      setReplaceConfirmed(true);
                      setReplaceArmed(false);
                      setPhraseStep('preview');
                    }}
                  >
                    Yes, replace
                  </Button>
                  <Button
                    type="button"
                    variant="secondary"
                    onClick={() => setReplaceArmed(false)}
                  >
                    Cancel
                  </Button>
                </>
              )}
              {compareUnavailable ? (
                <Button asChild size="wrap">
                  <Link to="/lock" aria-label="Unlock your wallet">Unlock</Link>
                </Button>
              ) : (
                <Button asChild size="wrap">
                  <Link to="/wallets" aria-label="Add an account from your current phrase">Add account instead</Link>
                </Button>
              )}
              <Button asChild variant="secondary" size="wrap">
                <Link to="/security" aria-label="Go to security settings">Security</Link>
              </Button>
              <Button
                type="button"
                variant="secondary"
                onClick={() => {
                  setPhraseStep('enter');
                  setDerived(null);
                  setNormalizedMnemonic(null);
                  setSplitPassphrase('');
                  setCompareUnavailable(false);
                  setReplaceArmed(false);
                  setReplaceConfirmed(false);
                }}
              >
                Back
              </Button>
            </div>
          </CardContent>
        </Card>
      )}

      {mode === 'phrase' && (!vaultExists || replaceConfirmed) && phraseStep === 'preview' && derived !== null && (
        <Card>
          <CardHeader>
            <CardTitle>Check addresses</CardTitle>
            <CardDescription>Yours? If not, stop.</CardDescription>
          </CardHeader>
          <CardContent className="space-y-4">
            {splitPassphrase !== '' && (
              <Alert>
                <AlertDescription>
                  Extra word = BIP-39 passphrase (Cardano excepted). Never
                  stored; without it, a different wallet.
                </AlertDescription>
              </Alert>
            )}
            {replaceConfirmed && (
              <Alert>
                <AlertDescription>
                  Your current wallet stays saved until you choose
                  “Replace and save” below.
                </AlertDescription>
              </Alert>
            )}
            <DerivedAddressesList derived={derived} copyable />
            {solanaCandidates.length > 0 && (
              <div className="space-y-2">
                <h3 className="text-sm font-medium">
                  Solana addresses for this phrase
                </h3>
                <ul className="space-y-2">
                  {solanaCandidates.map((candidate) => (
                    <li key={candidate.path} className="rounded-lg border p-3">
                      <p className="text-sm font-medium">
                        {candidate.label} ({candidate.path})
                        {candidate.usedByBawa
                          ? ' — the address Bawa shows for account 1'
                          : ' — shown so you can recognise it; add it as watch-only to follow it here'}
                      </p>
                      <p className="break-all font-mono text-xs">
                        {candidate.address}
                      </p>
                    </li>
                  ))}
                </ul>
              </div>
            )}
             <Button
               type="button"
               variant="secondary"
               onClick={() => {
                 setPhraseStep('enter');
                 setDerived(null);
                 setNormalizedMnemonic(null);
                 setSplitPassphrase('');
                 setReplaceConfirmed(false);
               }}
             >
               Edit phrase
             </Button>
             <form className="space-y-4" noValidate onSubmit={(event) => void handleSaveSubmit(event)}>
              <fieldset disabled={isSaving} className="space-y-4">
                <PasswordField
                  id="import-vault-password"
                  label="Password (optional)"
                  autoComplete="new-password"
                  value={vaultPassword}
                  onChange={(event) => { setVaultPassword(event.target.value); setPasswordError(null); }}
                  hint={passwordStrengthHint(vaultPassword) ?? 'Empty = no password (tick below) — anyone with this device or a copy of its browser storage can open it and spend from it. Min. 8 characters.'}
                />
                <PasswordField
                  id="import-vault-password-confirm"
                  label="Repeat password"
                  autoComplete="new-password"
                  value={vaultPasswordConfirm}
                  onChange={(event) => { setVaultPasswordConfirm(event.target.value); setPasswordError(null); }}
                  error={passwordError ?? undefined}
                />
                {isNoPasswordChoice(vaultPassword, vaultPasswordConfirm) && (
                  <label className="flex min-h-11 items-start gap-3 text-sm">
                    <input
                      id="import-no-password-acknowledgement"
                      type="checkbox"
                      className="mt-1 h-5 w-5 shrink-0"
                      checked={noPasswordAcknowledged}
                      onChange={(event) => {
                        setNoPasswordAcknowledged(event.target.checked);
                        setPasswordError(null);
                      }}
                    />
                    <span>{NO_PASSWORD_ACKNOWLEDGEMENT}</span>
                  </label>
                )}
                {phraseError && (
                  <Alert variant="destructive" role="alert">
                    <AlertDescription>{phraseError}</AlertDescription>
                  </Alert>
                )}
                <Button type="submit" size="lg" className="w-full">
                  {isSaving
                    ? 'Saving…'
                    : replaceConfirmed
                      ? 'Replace and save'
                      : 'Save wallet'}
                </Button>
              </fieldset>
            </form>
          </CardContent>
        </Card>
      )}

      {mode === 'phrase' && phraseStep === 'saved' && derived !== null && (
        <Card>
          <CardHeader>
            <CardTitle>Wallet restored</CardTitle>
            <CardDescription>
              {savedWithoutPassword
                ? 'Stored without a password — anyone with this device or a copy of its browser storage can open it and spend from it.'
                : 'Encrypted on this device.'}
            </CardDescription>
          </CardHeader>
          <CardContent className="space-y-4">
            <div className="flex flex-col gap-3">
              <Button asChild size="lg" className="w-full">
                <Link to="/">Go to wallet</Link>
              </Button>
              <Button asChild variant="secondary" size="lg" className="w-full">
                <Link to="/receive">Receive</Link>
              </Button>
              <WalletReadyActions />
            </div>
          </CardContent>
        </Card>
      )}
      {mode === 'watch-only' && (
        <>
          {/* Lane 5: the form comes first. The two warning paragraphs
              used to sit above it, so the chain picker, address input
              and Add button were all below the fold on a phone. The
              warnings are unchanged — they now live in a disclosure
              below the imported list, where they are one tap away. */}
          <Card>
            <CardHeader>
              <CardDescription>Mainnet only. Can never sign.</CardDescription>
            </CardHeader>
            <CardContent>
          <form
            className="space-y-4"
            noValidate
            aria-busy={isAdding}
            onSubmit={(event) => void handleSubmit(event)}
          >
            {/* Watch-only display programme (audit F7): the address
                field is first now. The chain picker used to sit above
                it, so a pasted address landed in the chain search and
                dead-ended at "No chains match…". Detection already
                worked — the field order was the trap. The picker stays
                below, for the cases detection cannot settle (an xpub,
                or an address valid on more than one chain). */}
            <div className="space-y-2">
              <Label htmlFor="wallet-xpub">{watchOnlyVisibleLabel(chain)}</Label>
              <Input
                id="wallet-xpub" name="xpub" type="text"
                className="font-mono"
                value={xpub}
                onChange={(event) => handleWatchOnlyInput(event.target.value)}
                onPaste={(event) => {
                  const pasted = event.clipboardData.getData('text');
                  if (pasted === '') return;
                  event.preventDefault();
                  handleWatchOnlyInput(pasted.trim());
                }}
                autoComplete="off" autoCapitalize="none"
                    autoCorrect="off" spellCheck={false}
                placeholder={inputConfigByChain[chain].placeholder} disabled={isAdding}
                aria-label={inputConfigByChain[chain].label}
                aria-invalid={error !== null}
                aria-describedby={error ? 'watch-only-notice import-error' : 'watch-only-notice'}
              />
              {/* Lane 5: the detected chain, shown explicitly
                  (DESIGN-SYSTEM §6). The picker follows an
                  unambiguous paste, so this line confirms what
                  happened instead of leaving the user to guess. */}
              {detectedChain !== null && (
                <p className="text-base font-medium text-ink">
                  {chainExplicitlyPicked && detectedChain !== chain ? (
                    <>
                      Detected: {chainConfig(detectedChain).displayName} — but{' '}
                      {chainConfig(chain).displayName} is picked below, so this will be added as{' '}
                      {chainConfig(chain).displayName}.
                    </>
                  ) : (
                    <>
                      Detected: {chainConfig(detectedChain).displayName}
                      {detectedChain === 'eth'
                        ? ' — watches all 64 EVM chains.'
                        : '.'}
                    </>
                  )}
                </p>
              )}
              {chain === 'ton' && (
                <p className="text-sm text-muted-foreground">
                  TON: this address only.
                </p>
              )}
            </div>

            {/* UI/UX Round 2, item 3: the chain picker was one horizontal
                row of 22 pills that slid sideways and cut the later
                chains off past the edge. It is now a search bar: click
                it and the full list opens, typing filters it, and the
                chains picked before stay in a Recent row below it. */}
            <div className="space-y-2">
              <ChainSearchSelect
                chains={chains}
                value={chain}
                // Deep-testing fixes (D-03): a hand pick marks the
                // chain as explicitly picked — from here on a paste
                // never overrides it (see handleWatchOnlyInput).
                onChange={(next) => {
                  setChainExplicitlyPicked(true);
                  setChain(next);
                }}
                id="watch-only-chain-search"
                placeholder="Search…"
                disabled={isAdding}
              />
              {/* Launch-loop-again iter11: name a switched-off chain
                  here too, as Receive/Send/Swap/Track already do —
                  its balance stays hidden until it is turned on. */}
              {!devnetEnabled &&
                enabledChains !== undefined &&
                !enabledChains.includes(chain) && (
                  <p className="text-sm text-muted-foreground">
                    {chainConfig(chain).displayName} is off in Networks, so
                    its balance stays hidden.{' '}
                    <button
                      type="button"
                      className="font-medium text-link underline underline-offset-4"
                      onClick={() => setChainEnabled?.(chain, true)}
                    >
                      Turn on
                    </button>
                  </p>
                )}
            </div>

            <div className="space-y-2">
              <Label htmlFor="wallet-label">Label (optional)</Label>
              <Input
                id="wallet-label" name="label" type="text"
                value={label}
                onChange={(event) => setLabel(event.target.value)}
                autoComplete="off" disabled={isAdding}
                maxLength={40}
              />
              {label.length >= 40 && (
                <p className="text-sm text-muted-foreground">
                  Label is at the 40-character limit.
                </p>
              )}
            </div>

            {error && (
              <Alert id="import-error" variant="destructive" role="alert">
                <AlertDescription>{error}</AlertDescription>
              </Alert>
            )}
            {notice && (
              <p role="status" className="text-base leading-6">
                {notice}
              </p>
            )}
            {notice &&
              (notice.startsWith('Watching') ||
                notice.startsWith('Added.')) && (
                <p>
                  <Link
                    to="/"
                    className="inline-flex min-h-11 items-center text-base font-semibold text-link underline"
                  >
                    Go to wallet
                  </Link>
                </p>
              )}
            <Button type="submit" size="lg" className="w-full" disabled={isAdding}>
              {isAdding ? 'Adding…' : 'Add'}
            </Button>
          </form>
            </CardContent>
          </Card>

          {imported.length > 0 && (
          <section aria-labelledby="imported-wallets" className="space-y-3">
            <h2 id="imported-wallets" className="font-semibold">Imported wallets</h2>
            {(
              <ul className="space-y-2">
                {(() => {
                  // Lane B: one address import fans out to a whole family
                  // (64 rows for one 0x address). Group by the stored
                  // value so one import is one row with all its chain
                  // badges, instead of sixty-four near-identical rows.
                  const groups = new Map<string, WatchOnlyWallet[]>();
                  for (const wallet of imported) {
                    const list = groups.get(wallet.xpub) ?? [];
                    list.push(wallet);
                    groups.set(wallet.xpub, list);
                  }
                  return [...groups.entries()].map(([value, wallets]) => (
                    <li key={value} className="space-y-2 rounded-flat-lg border bg-card p-4 text-foreground">
                      {/* Deep Audit 2 (A-F8): the label used to sit in
                          the same flex row as the badges + disclosure
                          ("Show 51 more chains  Unlabelled wallet" as
                          one jumbled phrase). It has its own line now. */}
                      <span className="block text-base font-medium">{wallets[0]?.label || 'Unlabelled'}</span>
                      <div className="flex flex-wrap items-center gap-2">
                        {wallets.length === 1 ? (
                          <Badge variant="secondary">{wallets[0]?.chain.toUpperCase()}</Badge>
                        ) : (
                          <>
                            <Badge variant="secondary">{wallets.length} chains</Badge>
                            <details>
                              <summary className="flex min-h-11 cursor-pointer items-center text-sm font-semibold text-ink">
                                Show chains
                              </summary>
                              <div className="mt-2 flex flex-wrap gap-2">
                                {wallets.map((wallet) => (
                                  <Badge key={wallet.chain} variant="secondary">{wallet.chain.toUpperCase()}</Badge>
                                ))}
                              </div>
                            </details>
                          </>
                        )}
                      </div>
                      <code className="block break-all text-sm">
                        {`${value.slice(0, 12)}…${value.slice(-8)}`}
                      </code>
                    </li>
                  ));
                })()}
              </ul>
            )}
          </section>
          )}

          {/* Lane 5: the watch-only warnings, moved below the form
              (they used to bury it). Same words, one tap away. The
              notice paragraph sits outside the closed disclosure so
              it is always visible — and so the address input above,
              which references it with aria-describedby, points at
              visible help (1B-F23). */}
          <p id="watch-only-notice" className="text-sm leading-5 text-muted-foreground">
            Never paste a private key or phrase.
          </p>
          <details className="rounded-flat-lg border border-border bg-paper p-4">
            {/* Lane G2: this summary was a 324x20 tap target at
                390px. py-3.5 with -my-3.5 expands the hit area to
                44px+ without changing the layout — the Lane 4B
                pattern. The details' own p-4 absorbs the negative
                margins. */}
            <summary className="cursor-pointer text-sm font-semibold text-ink py-3.5 -my-3.5">
              Watch-only limits
            </summary>
            <div className="mt-3 space-y-3">
              {/* The tracking warning lives here, in this disclosure —
                  one tap away — not in the nested "Which key?" one
                  below it. Each sentence sits on one source line so
                  the regression test's substring matches hold. */}
              <p className="mt-2 text-sm leading-5 text-muted-foreground">
                An extended public key lets its holder track this account&apos;s addresses, balances and history, but can never spend.
                Keys are stored in this browser (localStorage), readable by this site&apos;s scripts and extensions with access.
                Locking does not delete them — they stay stored until you forget them.
              </p>
              <details>
                {/* Lane G2: the nested summary was also a 20px tap
                    target once its parent is open. Same Lane 4B
                    expansion as its parent. */}
                <summary className="cursor-pointer text-sm font-semibold text-ink py-3.5 -my-3.5">
                  Which key?
                </summary>
                <p className="mt-2 text-sm leading-5 text-muted-foreground">
                  Account-level key (depth 3, account 0) or a public address.
                  Private extended keys (xprv/zprv) are rejected.
                </p>
              </details>
            </div>
          </details>
        </>
      )}

      <Link to="/" aria-label="Back to wallet" className="inline-flex min-h-11 min-w-11 items-center justify-center text-sm underline underline-offset-4">
        Back
      </Link>
      </div>
    </div>
  );
}

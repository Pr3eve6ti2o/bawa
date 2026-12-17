// Address book (UX-major Lane 5): saved recipient addresses, stored
// locally, never sent anywhere.
//
// Same persistence pattern as bawa:enabled-chains:v1 /
// bawa:custom-tokens:v1 in ./tokens.ts: versioned JSON under one key,
// best-effort writes, corrupt or stale data falls back to empty.
// What is stored is public data only — a label, a chain and a public
// receiving address. No private key, no recovery phrase, no secret of
// any kind ever goes here (cf. token-storage-security: localStorage
// holds no tokens or credentials; the watch-only xpubs follow the
// same public-data-only precedent).
//
// An entry is only ever added by the user typing or pasting it on the
// Address book screen. Nothing is auto-added from history, balances
// or received payments: saving a counterparty's address without being
// asked would be a consent surprise, and a mistyped save is the
// user's to fix (edit/delete on the screen).

import type { ChainId } from '../engine/boundary';
import { cleanDisplayText, isRecord } from './guards';
import { isValidKaspaAddress } from '../engine/kaspa-address';
import { isValidProvenanceAddress } from '../engine/provenance-address';
import { isValidStarknetAddress } from '../engine/starknet-derive';
import { isEvmChain } from '../engine/watch-only-families';
import { detectAddressFormat } from './address-detection';
import { SUPPORTED_CHAINS } from './chains';
import { addressIdentity } from './identity';

export const ADDRESS_BOOK_KEY = 'bawa:address-book:v1';

/** Hard cap: a book is a short list of frequent recipients, not a dump. */
export const MAX_ADDRESS_BOOK_ENTRIES = 100;

export interface AddressBookEntry {
  id: string;
  label: string;
  address: string;
  chain: ChainId;
}

interface AddressBookStore {
  getItem(key: string): string | null;
  setItem(key: string, value: string): void;
}

function defaultStore(): AddressBookStore | null {
  try {
    if (typeof globalThis.localStorage === 'undefined') return null;
    return globalThis.localStorage;
  } catch {
    return null;
  }
}

function isEntry(value: unknown): value is AddressBookEntry {
  if (!isRecord(value)) return false;
  // Iter45: bound the stored fields like every other stored
  // list — a crafted book rendered 2,000 entries with
  // 2,000-char labels as a 4.1 MB page on the start bundle.
  if (
    typeof value.id !== 'string' ||
    value.id.length === 0 ||
    value.id.length > 128 ||
    typeof value.label !== 'string' ||
    cleanDisplayText(value.label, 120).length === 0 ||
    value.label.trim().length > 120 ||
    typeof value.address !== 'string' ||
    value.address.trim().length === 0 ||
    value.address.trim().length > 512 ||
    typeof value.chain !== 'string' ||
    !(SUPPORTED_CHAINS as readonly string[]).includes(value.chain)
  ) {
    return false;
  }
  // 1A-F06: a hand-edited or corrupt entry used to pass with any
  // non-empty string and be offered as a recipient; send-time
  // validation was the only backstop. Re-validate the address format
  // against its chain here and drop what cannot be that chain.
  return isAddressFormatValidForChain(
    value.chain as ChainId,
    value.address.trim(),
  );
}

/**
 * Sync format check for one (chain, address) pair. `detectAddressFormat`
 * covers the 64 0x chains plus the 22 patterned non-EVM chains; the nine
 * chains it has no pattern for get a dedicated validator below. Anything
 * that positively matches another chain's form — or no known form for a
 * covered chain — is not that chain's address.
 */
function isAddressFormatValidForChain(
  chain: ChainId,
  address: string,
): boolean {
  if (address.length === 0 || /\s/.test(address)) return false;
  // Chains detectAddressFormat has no pattern for (95 - 64 - 22 = 9).
  if (chain === 'kaspa') return isValidKaspaAddress(address);
  if (chain === 'starknet') return isValidStarknetAddress(address);
  if (chain === 'cardano') {
    // Shelley addr1… (bech32) or a legacy Byron base58 address.
    return (
      /^addr1[0-9a-z]+$/.test(address) ||
      /^[1-9A-HJ-NP-Za-km-z]{50,}$/.test(address)
    );
  }
  if (chain === 'algorand') return /^[A-Z2-7]{58}$/.test(address);
  if (chain === 'aptos') return /^0x[0-9a-fA-F]{1,64}$/.test(address);
  if (chain === 'near') {
    // A named account (alice.near) or a 64-hex implicit account.
    return (
      /^[a-z0-9_.-]{2,64}$/.test(address) ||
      /^[0-9a-fA-F]{64}$/.test(address)
    );
  }
  if (chain === 'sui') {
    // A Sui address is 0x + 64 hex — the same shape
    // detectAddressFormat reads as a private key, so the chain
    // context must decide here: in the address book the chain is
    // known, so the shape is an address, not a secret. (Lane B R9.)
    return /^0x[0-9a-fA-F]{64}$/.test(address);
  }
  if (chain === 'provenance') return isValidProvenanceAddress(address);
  if (chain === 'hyperliquid') {
    // Hyperliquid L1 addresses are plain 0x + 40 hex (EVM form on the
    // L1); the chain is not an EVM-tx chain, so the generic evm branch
    // below would drop it. (Lane B R9.)
    return /^0x[0-9a-fA-F]{40}$/.test(address);
  }
  const format = detectAddressFormat(address);
  if (format === null) return false;
  if (format.kind === 'secret') return false;
  if (format.kind === 'evm') return isEvmChain(chain);
  // 1A-F16 overlap: a Solana address can match the XRP / Tezos /
  // Filecoin prefixed patterns first, so for SOL those detections are
  // ambiguous and the entry is kept; every other mismatch drops.
  if (format.chain !== chain) {
    return (
      chain === 'sol' &&
      (format.chain === 'xrp' ||
        format.chain === 'tezos' ||
        format.chain === 'filecoin')
    );
  }
  return true;
}

export function readAddressBook(store?: AddressBookStore): AddressBookEntry[] {
  const storage = store ?? defaultStore();
  try {
    const raw = storage?.getItem(ADDRESS_BOOK_KEY);
    if (raw === null || raw === undefined || raw.length > 262_144) {
      return [];
    }
    const parsed: unknown = JSON.parse(raw);
    if (!isRecord(parsed) || parsed.version !== 1 || !Array.isArray(parsed.entries)) {
      return [];
    }
    // Iter45: the write side caps at MAX_ADDRESS_BOOK_ENTRIES;
    // the read side returned every stored entry. Bound the
    // walk, dedupe by id first-wins, cap at the write cap.
    // Iteration 54: also dedupe by chain + address identity —
    // the same Aptos/bech32/TON address stored in two spellings
    // rendered as two saved entries (verified live), while
    // Solana case variants are distinct and both stay.
    const seen = new Set<string>();
    const seenIdentities = new Set<string>();
    const entries: AddressBookEntry[] = [];
    for (const value of (parsed.entries as unknown[]).slice(0, 10_000)) {
      if (!isEntry(value) || seen.has(value.id)) continue;
      const identity =
        value.chain + ':' + addressIdentity(value.chain, value.address);
      if (seenIdentities.has(identity)) continue;
      seen.add(value.id);
      seenIdentities.add(identity);
      entries.push({
        id: value.id,
        label: cleanDisplayText(value.label, 120),
        address: value.address.trim(),
        chain: value.chain,
      });
      if (entries.length >= MAX_ADDRESS_BOOK_ENTRIES) break;
    }
    return entries;
  } catch {
    return [];
  }
}

/** Iter23: merge this tab's session entries with the stored list
 * before a whole-blob write. Writing the in-memory list alone lost
 * an entry another tab had just saved (verified live: Alice saved
 * in tab A, Bob in stale tab B, Alice gone). Stored entries win by
 * id; session-only entries (kept after a quota refusal) survive. */
export function mergeAddressBookEntries(
  session: readonly AddressBookEntry[],
  stored: readonly AddressBookEntry[],
): AddressBookEntry[] {
  const storedIds = new Set(stored.map((entry) => entry.id));
  return [
    ...stored,
    ...session.filter((entry) => !storedIds.has(entry.id)),
  ];
}

export function writeAddressBook(
  entries: readonly AddressBookEntry[],
  store?: AddressBookStore,
): boolean {
  const storage = store ?? defaultStore();
  try {
    if (storage === null) return false;
    storage.setItem(
      ADDRESS_BOOK_KEY,
      JSON.stringify({ version: 1, entries: entries.map((entry) => ({ ...entry, label: cleanDisplayText(entry.label, 120) })).filter((entry) => entry.label !== '') }),
    );
    return true;
  } catch {
    // Iter16: report the failure — the screen must not claim an
    // entry saved when storage is full or blocked (private mode);
    // it would vanish on reload behind a success message.
    return false;
  }
}

/** Stable-enough id for a user-created entry (never a secret). */
export function newAddressBookId(): string {
  return Date.now().toString(36) + Math.random().toString(36).slice(2, 10);
}

/** Short form for option labels and list rows; the full address is
    always shown beside it (or one tap away via Copy). */
export function shortAddress(address: string): string {
  const trimmed = address.trim();
  if (trimmed.length <= 18) return trimmed;
  return trimmed.slice(0, 8) + '…' + trimmed.slice(-6);
}

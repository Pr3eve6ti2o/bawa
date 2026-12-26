// Smart address detection + recipient security checks (UX-major Lane 3,
// 2026-11-26, hands-on, 0 Sol calls).
//
// What this is: pure, synchronous, offline format detection for the
// address a user pastes into the Send recipient field, plus the three
// recipient checks that need no network and no new data:
//
//   1. detection — what the pasted value looks like (EVM 0x, Solana
//      base58, BTC bech32/base58, TRON, TON, …) and whether it belongs
//      to the network this send is on;
//   2. secrets — a pasted recovery phrase or private key is never a
//      recipient address, and is warned about, never sent anywhere;
//   3. self-send / contract-send — sending to your own address, or to
//      the selected token's own contract address (which would lose the
//      tokens), is called out before Review.
//   4. burn addresses — the zero address, the dead address and the
//      other chains' canonical burn addresses (see
//      isZeroOrBurnAddress). Sending there is a certain loss, so it is
//      warned about here and blocked in validateRecipient (send.ts).
//
// What this is NOT, stated plainly:
//   - A 0x address is the same address on all 64 EVM chains, so chain
//     auto-detection from a bare 0x address is IMPOSSIBLE — the module
//     says "the same address on all 64 EVM chains" instead of guessing
//     one. Chain auto-detection from a bare address only exists for
//     formats that belong to exactly one chain (bc1 → Bitcoin, T… →
//     TRON, UQ/EQ → TON, bare base58 32–44 → Solana, …).
//   - This is format detection, not validation: whether the address is
//     valid on the selected chain is still decided by
//     validateRecipient (Wallet Core) on blur/paste/Review. A detection
//     line never blocks, and never approves, a send.
//   - No scam list exists for recipient addresses anywhere in this
//     repo (verified by grep: no scam/blocklist/denylist data; the
//     Jupiter banned list covers token mints only, and is checked by
//     isBannedToken in token-verification.ts). Nothing here calls an
//     address a scam — the warnings are all derived from the pasted
//     value itself, the selected chain, and the registry data the
//     screen already holds.
//   - No contract is resolved here: resolving an arbitrary pasted
//     contract needs the async trusted-list lookup
//     (resolveTokenListVerification), which the Add Token dialog
//     already runs with its CoinGecko-first flow. The one contract
//     check that IS local — recipient equals the selected token's own
//     contract — is in describeRecipientDetection.
//
// Layering: detectWatchOnlyChain lives in screens/import-wallet.tsx
// and is a thin translation of detectAddressFormat (UX-major Lane 7
// merge, 2026-11-26) — the format table exists once, here. This
// module does NOT import from a screen. The translation preserves the
// legacy watch-only readings exactly (0x -> eth, bare base58 -> null,
// 0x + 64 hex -> aptos); see the differential test.
import type { ChainId } from '../engine/boundary';
import {
  BASE58_ALPHABET,
  RIPPLE_BASE58_ALPHABET,
  decodeBase58,
} from '../engine/address-codecs';
import { blake2b } from '@noble/hashes/blake2.js';
import { sha256 } from '@noble/hashes/sha2.js';
import { isEvmTxChain } from '../engine/watch-only-families';
import type { TokenRecord } from './tokens';
import { sameContract } from './identity';

/** The EVM chains sharing one 0x address string — the fifty-nine
    0x EVM chains (watch-only-families). Ronin is the sixty-fifth EVM
    transaction chain, but its addresses are shown with a ronin:
    prefix, not as 0x strings, so it is not counted here. Hardcoded
    in the copy, with a unit test asserting EVM_CHAIN_COUNT stays 64
    and EVM_TX_CHAINS.length stays 65, so a chain change fails the
    test instead of silently shipping a stale number. */
export const EVM_CHAIN_COUNT = 64;

/** What a pasted value looks like, by shape alone. */
type AddressFormat =
  | { kind: 'evm' }
  | { kind: 'chain'; chain: ChainId; label: string }
  | { kind: 'secret'; secret: 'private-key' | 'mnemonic' };

const BASE58 = '1-9A-HJ-NP-Za-km-z';

// 1A-F16: three prefixed patterns overlap the bare-base58 Solana
// fallback (an 'r' address of 32–35 chars, a 'tz1' address, an 'f1'
// address are all valid Solana shapes), and the old shape-only match
// warned "Looks like a XRP Ledger address" on a real Solana address.
// The prefixed forms are checksummed, so the match is now gated on
// the checksum — a Solana address fails it and falls through to the
// Solana row below, while a real XRP/Tezos/Filecoin address still
// matches. (Filecoin's tail is also tightened to the real base32
// alphabet — a real f1 address never contains 1, 8 or 9.)
function isBase58Check(
  value: string,
  expectedLength: number,
  prefix: readonly number[],
  alphabet: string = BASE58_ALPHABET,
): boolean {
  const decoded = decodeBase58(value, alphabet);
  if (decoded === null || decoded.length !== expectedLength) return false;
  for (let i = 0; i < prefix.length; i++) {
    if (decoded[i] !== prefix[i]) return false;
  }
  const payload = decoded.subarray(0, decoded.length - 4);
  const checksum = decoded.subarray(decoded.length - 4);
  const expected = sha256(sha256(payload)).subarray(0, 4);
  return checksum.every((byte, index) => byte === expected[index]);
}

// XRP: 25 bytes — version 0x00 + 20-byte account id + 4-byte
// double-SHA256 checksum, in the Ripple base58 alphabet.
const isXrpAddress = (value: string): boolean =>
  isBase58Check(value, 25, [0x00], RIPPLE_BASE58_ALPHABET);

// Tezos tz1: 27 bytes — prefix 06 A1 9F + 20-byte hash + 4-byte
// double-SHA256 checksum, in the Bitcoin base58 alphabet.
const isTezosAddress = (value: string): boolean =>
  isBase58Check(value, 27, [0x06, 0xa1, 0x9f]);

const BASE32_ALPHABET = 'abcdefghijklmnopqrstuvwxyz234567';

function decodeBase32(input: string): Uint8Array | null {
  let buffer = 0;
  let bits = 0;
  const bytes: number[] = [];
  for (const character of input) {
    const digit = BASE32_ALPHABET.indexOf(character);
    if (digit === -1) return null;
    buffer = (buffer << 5) | digit;
    bits += 5;
    if (bits >= 8) {
      bits -= 8;
      bytes.push((buffer >> bits) & 0xff);
      // Keep only the leftover bits — without this the accumulator
      // grows past 32 bits and the shift discards pending bits.
      buffer &= (1 << bits) - 1;
    }
  }
  // Leftover bits are the pad bits of the final character — they
  // must be zero in a canonical encoding.
  if (bits > 0 && (buffer & ((1 << bits) - 1)) !== 0) return null;
  return new Uint8Array(bytes);
}

// Filecoin f1: 'f' + '1' + 39 base32 chars = 20-byte payload +
// 4-byte checksum, where the checksum is the first 4 bytes of
// blake2b(protocol byte 0x01 + payload).
function isFilecoinAddress(value: string): boolean {
  const decoded = decodeBase32(value.slice(2));
  if (decoded === null || decoded.length !== 24) return false;
  const payload = decoded.subarray(0, 20);
  const checksum = decoded.subarray(20);
  // Filecoin checksums with blake2b-256 — @noble/hashes defaults
  // blake2b to a 64-byte digest, whose first bytes differ, so the
  // output length must be pinned.
  const expected = blake2b(new Uint8Array([1, ...payload]), {
    dkLen: 32,
  }).subarray(0, 4);
  return checksum.every((byte, index) => byte === expected[index]);
}

// One-chain formats, most specific first. A bare 0x address is NOT in
// this table — it belongs to all 64 EVM chains at once (see above) —
// and bare base58 32–44 chars is last: it is Solana only once every
// prefixed form above it has failed to match. A `validate` entry
// checksum-gates a shape whose prefix overlaps the Solana fallback
// (see 1A-F16 above): a failed checksum does not stop the scan, it
// lets the value fall through to the Solana row.
type ChainPattern = readonly [
  pattern: RegExp,
  chain: ChainId,
  label: string,
  validate?: (value: string) => boolean,
];
const CHAIN_PATTERNS: ReadonlyArray<ChainPattern> = [
  [/^bc1[qpzry9x8gf2tvdw0s3jn54khce6mua7l]{11,60}$/, 'btc', 'Bitcoin'],
  [/^1[1-9A-HJ-NP-Za-km-z]{25,34}$/, 'btc', 'Bitcoin'],
  [/^ltc1[qpzry9x8gf2tvdw0s3jn54khce6mua7l]{11,60}$/, 'ltc', 'Litecoin'],
  [/^L[1-9A-HJ-NP-Za-km-z]{25,34}$/, 'ltc', 'Litecoin'],
  // LTC P2SH (1A-F15): without this an M... address is not even
  // detected as Litecoin.
  [/^M[1-9A-HJ-NP-Za-km-z]{25,34}$/, 'ltc', 'Litecoin'],
  [/^D[1-9A-HJ-NP-Za-km-z]{25,34}$/, 'doge', 'Dogecoin'],
  [/^T[1-9A-HJ-NP-Za-km-z]{33}$/, 'trx', 'TRON'],
  [/^(UQ|EQ)[0-9A-Za-z_-]{46}$/, 'ton', 'TON'],
  [/^0:[0-9a-fA-F]{64}$/, 'ton', 'TON'],
  [/^cosmos1[0-9a-z]{38}$/, 'cosmos', 'Cosmos Hub'],
  [/^osmo1[0-9a-z]{38}$/, 'osmosis', 'Osmosis'],
  [/^inj1[0-9a-z]{38}$/, 'injective', 'Injective'],
  [/^celestia1[0-9a-z]{38}$/, 'celestia', 'Celestia'],
  [/^dydx1[0-9a-z]{38}$/, 'dydx', 'dYdX'],
  [/^sei1[0-9a-z]{38}$/, 'seicosmos', 'Sei'],
  [/^axelar1[0-9a-z]{38}$/, 'axelar', 'Axelar'],
  [/^noble1[0-9a-z]{38}$/, 'noble', 'Noble'],
  [/^juno1[0-9a-z]{38}$/, 'juno', 'Juno'],
  [/^r[0-9A-HJ-NP-Za-km-z]{24,34}$/, 'xrp', 'XRP Ledger', isXrpAddress],
  [/^f1[a-z2-7]{39}$/, 'filecoin', 'Filecoin', isFilecoinAddress],
  [/^ronin:[0-9a-fA-F]{40}$/, 'ronin', 'Ronin'],
  [/^G[A-Z0-9]{55}$/, 'stellar', 'Stellar'],
  [/^tz1[1-9A-HJ-NP-Za-km-z]{33}$/, 'tezos', 'Tezos', isTezosAddress],
  [/^0\.0\.\d{1,19}$/, 'hedera', 'Hedera'],
  // Polkadot SS58 starts with '1' like Bitcoin P2PKH, but is 48
  // chars — Bitcoin tops out at 35. Length disambiguates.
  [/^1[1-9A-HJ-NP-Za-km-z]{47}$/, 'polkadot', 'Polkadot'],
  [new RegExp(`^[${BASE58}]{32,44}$`), 'sol', 'Solana'],
];

/** Shape of one pasted value, or null when it matches no known form.
    A null is not an error — the validator still decides. */
export function detectAddressFormat(value: string): AddressFormat | null {
  // Iter49: bound the paste before trim, split or regex —
  // the longest real shape here (a 24-word phrase) is far
  // below 512 chars.
  if (value.length > 512) return null;
  const input = value.trim();
  if (input === '') return null;
  // A recovery phrase: 12/15/18/21/24 lowercase words. Checked first —
  // a phrase must never be mistaken for an address.
  const words = input.split(/\s+/);
  if (
    (words.length === 12 ||
      words.length === 15 ||
      words.length === 18 ||
      words.length === 21 ||
      words.length === 24) &&
    words.every((word) => /^[a-z]+$/i.test(word))
  ) {
    return { kind: 'secret', secret: 'mnemonic' };
  }
  // A 64-hex string is a 32-byte private key. (A 0x-prefixed one is
  // also an Aptos address shape — in a recipient field the safe
  // reading wins: it is warned about as a key, never sent anywhere.)
  if (/^(0x)?[0-9a-fA-F]{64}$/.test(input)) {
    return { kind: 'secret', secret: 'private-key' };
  }
  if (/^0x[0-9a-fA-F]{40}$/.test(input)) return { kind: 'evm' };
  for (const [pattern, chain, label, validate] of CHAIN_PATTERNS) {
    if (!pattern.test(input)) continue;
    if (validate !== undefined && !validate(input)) continue;
    return { kind: 'chain', chain, label };
  }
  return null;
}

const TON_BASE64URL =
  'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_';

/** Base64url-decode a 48-char TON friendly address to its 36 bytes, or null. */
function decodeTonFriendly(value: string): Uint8Array | null {
  const bytes = new Uint8Array(36);
  for (let i = 0; i < 48; i += 4) {
    const a = TON_BASE64URL.indexOf(value.charAt(i));
    const b = TON_BASE64URL.indexOf(value.charAt(i + 1));
    const c = TON_BASE64URL.indexOf(value.charAt(i + 2));
    const d = TON_BASE64URL.indexOf(value.charAt(i + 3));
    if (a < 0 || b < 0 || c < 0 || d < 0) return null;
    const offset = (i / 4) * 3;
    bytes[offset] = (a << 2) | (b >> 4);
    bytes[offset + 1] = ((b & 0x0f) << 4) | (c >> 2);
    bytes[offset + 2] = ((c & 0x03) << 6) | d;
  }
  return bytes;
}

/**
 * Canonical key for a TON address: workchain + 32-byte hash. The flag
 * byte (bounceable EQ vs non-bounceable UQ) and the CRC are ignored,
 * so the two spellings of one wallet compare equal; the raw `0:<hex>`
 * form canonicalises to the same key. Null when the value is not a
 * TON address shape. Local decode (same layout as engine/boundary's
 * validator): this module does not import it.
 */
function tonCanonicalKey(value: string): string | null {
  const raw = /^(-1|0):([0-9a-fA-F]{64})$/.exec(value);
  if (raw !== null) return `${raw[1]}:${(raw[2] as string).toLowerCase()}`;
  if (!/^(EQ|UQ)[0-9A-Za-z_-]{46}$/.test(value)) return null;
  const bytes = decodeTonFriendly(value);
  if (bytes === null) return null;
  const baseTag = (bytes[0] as number) & 0x7f;
  if (baseTag !== 0x11 && baseTag !== 0x51) return null;
  const workchain = bytes[1] as number;
  if (workchain !== 0x00 && workchain !== 0xff) return null;
  let hash = '';
  for (let i = 2; i < 34; i += 1) {
    hash += (bytes[i] as number).toString(16).padStart(2, '0');
  }
  return `${workchain === 0 ? 0 : -1}:${hash}`;
}

/**
 * Strict bech32 spelling (Bitcoin / Litecoin / testnet): a known HRP,
 * exactly one '1' (the HRP separator), and bech32-only data chars.
 * Bech32 is case-insensitive; the shape guard keeps this from ever
 * applying to case-sensitive base58 addresses.
 */
function isBech32Spelling(value: string): boolean {
  if (value.length > 128) return false;
  if (
    !/^(bc1|tb1|ltc1)[qpzry9x8gf2tvdw0s3jn54khce6mua7l]{11,60}$/.test(
      value.toLowerCase(),
    )
  ) {
    return false;
  }
  return value.indexOf('1') === value.lastIndexOf('1');
}

/** Same account, two spellings: exact, 0x case-insensitive,
    ronin:0x… versus bare 0x… (Ronin stores the prefixed form), TON
    EQ/UQ spellings of one wallet (and the raw `0:<hex>` form), or
    upper/lowercase bech32 (bc1q…). Exported for the review screen's
    self-send note. */
export function isSameAddress(a: string, b: string): boolean {
  if (a === b) return true;
  if (a.length > 512 || b.length > 512) return false;
  const left = a.trim();
  const right = b.trim();
  if (left === right) return true;
  const stripRonin = (value: string): string =>
    value.startsWith('ronin:') ? value.slice('ronin:'.length) : value;
  const l = stripRonin(left);
  const r = stripRonin(right);
  if (
    l.startsWith('0x') &&
    r.startsWith('0x') &&
    l.toLowerCase() === r.toLowerCase()
  ) {
    return true;
  }
  const lTon = tonCanonicalKey(l);
  const rTon = tonCanonicalKey(r);
  if (lTon !== null && rTon !== null) return lTon === rTon;
  if (isBech32Spelling(l) && isBech32Spelling(r)) {
    return l.toLowerCase() === r.toLowerCase();
  }
  return false;
}

type RecipientDetection =
  | { tone: 'info'; text: string }
  | { tone: 'warn'; text: string };

/** The reason a burn-address recipient is refused, shared by the
    details-step warning and validateRecipient's block so the two
    never disagree. */
export const BURN_ADDRESS_REASON =
  'This is a burn address — anything sent here is lost forever.';

/**
 * Whether the value is a zero / burn address on the selected chain
 * (audit W-12). Only chains with a canonical burn address are
 * covered; the rest have no well-defined one, so they return false
 * rather than guessing:
 *
 * - EVM (all 0x chains, Ronin included): the zero address
 *   0x000…000 and the dead address 0x000…dEaD.
 * - TRON: the zero address T9yD14Nj9j7xAB4dbGeiX9h8unkKHxuWwb —
 *   base58check of 0x41 + 20 zero bytes — and its hex spelling.
 * - TON: any friendly spelling (EQ/UQ mainnet, 0Q/kQ testnet) or
 *   raw `0:`/`-1:` form whose 32-byte hash is all zeros. The flag
 *   byte and CRC are ignored, like tonCanonicalKey.
 * - Solana: the incinerator 1nc1nerator11111111111111111111111111111111.
 *
 * BTC / LTC / DOGE and the other chains have no canonical burn
 * address, so nothing is blocked for them here.
 */
export function isZeroOrBurnAddress(chain: ChainId, value: string): boolean {
  if (value.length > 512) return false;
  const trimmed = value.trim();
  if (trimmed === '') return false;
  if (isEvmTxChain(chain)) {
    const hex = trimmed.startsWith('ronin:')
      ? trimmed.slice('ronin:'.length)
      : trimmed;
    const lower = hex.toLowerCase();
    return (
      lower === '0x0000000000000000000000000000000000000000' ||
      lower === '0x000000000000000000000000000000000000dead'
    );
  }
  if (chain === 'trx') {
    return (
      trimmed === 'T9yD14Nj9j7xAB4dbGeiX9h8unkKHxuWwb' ||
      trimmed.toLowerCase() === '410000000000000000000000000000000000000000'
    );
  }
  if (chain === 'ton') {
    if (/^(-1|0):0{64}$/.test(trimmed)) return true;
    if (!/^(EQ|UQ|0Q|kQ)[0-9A-Za-z_-]{46}$/.test(trimmed)) return false;
    const bytes = decodeTonFriendly(trimmed);
    if (bytes === null) return false;
    for (let i = 2; i < 34; i += 1) {
      if (bytes[i] !== 0) return false;
    }
    return true;
  }
  if (chain === 'sol') {
    return trimmed === '1nc1nerator11111111111111111111111111111111';
  }
  return false;
}

/**
 * The one detection line for the Send recipient field, or null when
 * the value says nothing yet. Advisory only: it never blocks Review
 * and never approves a send — validateRecipient still decides.
 * Every branch is derived from the value, the selected chain, the
 * sender, and the selected token's contract — no network, no guess.
 */
export function describeRecipientDetection(input: {
  value: string;
  chain: ChainId;
  chainName: string;
  chainIsEvm: boolean;
  from: string;
  tokenContract?: string;
  tokenSymbol?: string;
}): RecipientDetection | null {
  if (input.value.length > 512) return null;
  const value = input.value.trim();
  if (value === '') return null;
  const format = detectAddressFormat(value);
  if (format !== null && format.kind === 'secret') {
    return format.secret === 'mnemonic'
      ? {
          tone: 'warn',
          text: 'This looks like a recovery phrase. Never paste it here — anyone with it controls your wallet.',
        }
      : {
          tone: 'warn',
          text: 'This looks like a private key. Never paste a private key here — it is not a recipient address.',
        };
  }
  if (input.from !== '' && isSameAddress(value, input.from)) {
    return { tone: 'info', text: 'This is your own address.' };
  }
  // Audit W-12: a burn address is a certain loss, so it is warned
  // about here while typing and blocked in validateRecipient — the
  // two share BURN_ADDRESS_REASON, so they never disagree.
  if (isZeroOrBurnAddress(input.chain, value)) {
    return { tone: 'warn', text: BURN_ADDRESS_REASON };
  }
  if (
    input.tokenContract !== undefined &&
    input.tokenContract !== '' &&
    isSameAddress(value, input.tokenContract)
  ) {
    return {
      tone: 'warn',
      text: `This is the ${input.tokenSymbol ?? 'token'} contract address, not a wallet. Sending here would lose the tokens.`,
    };
  }
  if (format === null) return null;
  // One shared mismatch sentence: the two call sites differ only in
  // the label, article included ("an Ethereum (0x)" vs "a Bitcoin").
  const mismatch = (label: string): RecipientDetection => ({
    tone: 'warn',
    text: `Looks like ${label} address, but this send is on ${input.chainName}. Check the network before continuing.`,
  });
  if (format.kind === 'evm') {
    if (!input.chainIsEvm) {
      return mismatch('an Ethereum (0x)');
    }
    if (input.chain === 'ronin') {
      return {
        tone: 'warn',
        text: 'This is a bare 0x address. Ronin addresses start with ronin: — check the address before sending.',
      };
    }
    return {
      tone: 'info',
      text: `Detected: 0x address — the same address on all ${EVM_CHAIN_COUNT} EVM chains.`,
    };
  }
  if (format.chain === input.chain) {
    return { tone: 'info', text: `Detected: ${format.label} address.` };
  }
  return mismatch(`a ${format.label}`);
}

/**
 * Copycat check, local only: the token is unverified AND a verified
 * token on the same chain shares its name or symbol under a different
 * contract. Identity is chain + contract, never name/symbol — this
 * function only reports that a namesake exists, so the screen can
 * tell the user to check the contract address. Returns the verified
 * namesake's name/symbol, or null. Verified follows isVerifiedToken:
 * a verifiedSource, or a CoinGecko id — a pre-Lane-A record carries
 * the id and no source, and is still a verified namesake.
 */
export function findVerifiedNamesake(
  token: Pick<TokenRecord, 'chain' | 'contract' | 'name' | 'symbol' | 'verifiedSource' | 'coingeckoId'>,
  registry: ReadonlyArray<
    Pick<TokenRecord, 'chain' | 'contract' | 'name' | 'symbol' | 'verifiedSource' | 'coingeckoId'>
  >,
): { name: string; symbol: string } | null {
  if (
    (token.verifiedSource !== undefined && token.verifiedSource !== null) ||
    token.coingeckoId !== null
  ) {
    return null;
  }
  // Iter49: bound token fields and the registry walk
  // before any case fold.
  if (
    token.symbol.length > 64 ||
    token.name.length > 256 ||
    token.contract.length > 256
  ) {
    return null;
  }
  const symbol = token.symbol.toLowerCase();
  const name = token.name.toLowerCase();
  for (const entry of registry.slice(0, 10_000)) {
    if (
      entry.symbol.length > 64 ||
      entry.name.length > 256 ||
      entry.contract.length > 256
    ) {
      continue;
    }
    if (entry.chain !== token.chain) continue;
    const entryVerified =
      (entry.verifiedSource !== undefined && entry.verifiedSource !== null) ||
      entry.coingeckoId !== null;
    if (!entryVerified) {
      continue;
    }
    if (sameContract(token.chain, entry.contract, token.contract)) {
      continue;
    }
    if (
      entry.symbol.toLowerCase() === symbol ||
      entry.name.toLowerCase() === name
    ) {
      return { name: entry.name, symbol: entry.symbol };
    }
  }
  return null;
}

/** Shorten an address for display (6…4, the tokens.ts contract
    convention). Short values are shown whole. The full value is
    always kept alongside — a shortened address is never the only
    copy. */
export function shortenAddress(value: string): string {
  return value.length <= 13
    ? value
    : `${value.slice(0, 6)}…${value.slice(-4)}`;
}

// Address-poisoning (lookalike) detection for the Send flow.
//
// Port of the public detection rules from getkenning/kenning
// (https://github.com/getkenning/kenning, MIT, copyright (c) 2026 Kamil):
//   docs/detection-rules.md — the rule specification
//   crates/kenning-core/src/lookalike.rs — compare() / is_lookalike()
//   crates/kenning-core/src/diff.rs — spans()
//   crates/kenning-core/src/classify.rs — precedence (exact > lookalike > seen > new),
//   with one Bawa safety change (P1.2): an exact HISTORY match no longer
//   silences the lookalike warning. History is attacker-plantable (dust),
//   so a poisoned address must warn even after it lands in history.
//   Trusted exact matches (mine/team/contact/public) still win; history
//   exact is only the 'seen' fallback when nothing resembles it.
//   crates/kenning-labels/data/*.toml — the built-in public labels
// Nothing is copied verbatim: the rules are re-implemented in TypeScript
// against Bawa's own chain and history types. The 17 lookalike test cases
// from Kenning's tests/lookalikes/corpus.toml are ported in
// ./lookalike.test.ts and must stay green.
//
// The attack this stops: an attacker grinds an address whose start and end
// match an address the user knows, then sends the user a tiny incoming
// transaction (dust) from it, so the poisoned address lands in the user's
// history — and the user later copies it from history instead of the real
// one, because people check only the first and last few characters.
// Kenning's rule: two different addresses on the same chain are lookalikes
// when their bodies share at least min_prefix leading characters AND at
// least min_suffix trailing characters, and the two together reach a
// minimum total (7 against your own book/history, 8 against a public
// label — public labels need one more, because there are tens of
// thousands of them and false alarms teach people to ignore the warning).
//
// The body is the address without its fixed prefix, which an attacker
// gets for free: `0x` (EVM), `T` (Tron), `1`/`3` (legacy Bitcoin),
// `bc1q`/`bc1p`/`tb1q`/`ltc1q`… (segwit). Solana has no fixed prefix.
// Comparison ignores letter case on every chain: a person comparing
// `7xKX` with `7xkx` at a glance will not see the difference either.
// Suffix matching never overlaps the prefix match.
//
// Bawa extensions beyond Kenning (marked where they occur):
// - TON addresses (EQ/UQ base64) are treated like Solana: no fixed
//   prefix, case-insensitive comparison. Kenning has no TON rule.
// - The dust check: Kenning's desktop app knows when a lookalike sent
//   you something; here it is a check against the wallet's loaded
//   history (an incoming transaction from the entered address, or from
//   a lookalike of a known address, with a zero or tiny amount).
// - "This is mine" dismissal is persisted locally (never sent anywhere)
//   so an exact book match wins over lookalike detection forever, as
//   Kenning's precedence requires.

import type { ChainId } from '../engine/boundary';
import { isEvmTxChain } from '../engine/watch-only-families';
import type { AdapterTx } from './adapters/types';

/** Kenning's defaults (lookalike.rs `Rules::default`). */
export const LOOKALIKE_MIN_PREFIX = 3;
export const LOOKALIKE_MIN_SUFFIX = 3;
export const LOOKALIKE_MIN_TOTAL_PERSONAL = 7;
export const LOOKALIKE_MIN_TOTAL_PUBLIC = 8;

/** Local key for persisted "This is mine" dismissals (public data only). */
export const DISMISSED_LOOKALIKES_KEY = 'bawa:lookalike-dismissed:v1';

export type LookalikeFamily = 'evm' | 'solana' | 'bitcoin' | 'tron' | 'ton' | 'other';

/**
 * Which address family a Bawa chain belongs to for lookalike purposes.
 * EVM is every 0x chain; the UTXO coins share Bitcoin's bech32/base58
 * body rules; everything else compares the whole address.
 */
export function lookalikeFamily(chain: ChainId): LookalikeFamily {
  if (isEvmTxChain(chain)) return 'evm';
  switch (chain) {
    case 'sol':
      return 'solana';
    case 'btc':
    case 'ltc':
    case 'doge':
      return 'bitcoin';
    case 'trx':
      return 'tron';
    case 'ton':
      return 'ton';
    default:
      return 'other';
  }
}

/**
 * Length of the fixed prefix Kenning strips before comparing.
 * EVM `0x` (2); Tron `T` (1); segwit bech32 — `bc1q`/`bc1p`/`tb1q`
 * (4: 2-char human-readable part + `1` + version character) and
 * `ltc1q`/`ltc1p` (5: 3-char human-readable part + `1` + version
 * character); legacy Bitcoin `1`/`3` (1). Solana, TON and anything
 * else: 0. (Lane B R4: ltc1 was 4, leaving the version character
 * `q` in the compared body and inflating samePrefix by 1.)
 */
export function fixedPrefixLength(address: string, family: LookalikeFamily): number {
  const value = address.trim();
  if (family === 'evm') return value.startsWith('0x') || value.startsWith('0X') ? 2 : 0;
  if (family === 'tron') return value.startsWith('T') ? 1 : 0;
  if (family === 'bitcoin') {
    if (/^(bc1|tb1)[qp]/.test(value)) return 4;
    if (/^ltc1[qp]/.test(value)) return 5;
    if (value.startsWith('1') || value.startsWith('3')) return 1;
    return 0;
  }
  return 0;
}

/** The comparable body: the address without its fixed prefix. */
export function addressBody(address: string, family: LookalikeFamily): string {
  return address.trim().slice(fixedPrefixLength(address, family));
}

/** How two addresses on the same chain compare, character by character. */
export interface Similarity {
  /** Matching characters at the start of the body. */
  samePrefix: number;
  /** Matching characters at the end of the body (never overlapping the prefix). */
  sameSuffix: number;
  /** Characters of the candidate body that differ from the known one. */
  differing: number;
  /** Length of the candidate body. */
  length: number;
}

export function similarityTotal(sim: Similarity): number {
  return sim.samePrefix + sim.sameSuffix;
}

/** Port of Kenning lookalike.rs `compare()`. Case-insensitive, both bodies. */
export function compareAddresses(
  candidate: string,
  known: string,
  family: LookalikeFamily,
): Similarity {
  // Iter49: never case-fold or walk an unbounded address.
  if (candidate.length > 512 || known.length > 512) {
    return {
      samePrefix: 0,
      sameSuffix: 0,
      differing: candidate.length,
      length: candidate.length,
    };
  }
  const a = addressBody(candidate, family).toLowerCase();
  const b = addressBody(known, family).toLowerCase();
  const max = Math.min(a.length, b.length);
  let samePrefix = 0;
  while (samePrefix < max && a[samePrefix] === b[samePrefix]) samePrefix++;
  let sameSuffix = 0;
  while (
    sameSuffix < max - samePrefix &&
    a[a.length - 1 - sameSuffix] === b[b.length - 1 - sameSuffix]
  ) {
    sameSuffix++;
  }
  // Middle characters can only line up position by position when the
  // bodies have equal length (always true except for Solana).
  let middleSame = 0;
  if (a.length === b.length) {
    for (let i = samePrefix; i < a.length - sameSuffix; i++) {
      if (a[i] === b[i]) middleSame++;
    }
  }
  return {
    samePrefix,
    sameSuffix,
    differing: a.length - samePrefix - sameSuffix - middleSame,
    length: a.length,
  };
}

/** Port of Kenning lookalike.rs `is_lookalike()`. */
export function isLookalike(sim: Similarity, isPublic: boolean): boolean {
  const minTotal = isPublic ? LOOKALIKE_MIN_TOTAL_PUBLIC : LOOKALIKE_MIN_TOTAL_PERSONAL;
  return (
    sim.differing > 0 &&
    sim.samePrefix >= LOOKALIKE_MIN_PREFIX &&
    sim.sameSuffix >= LOOKALIKE_MIN_SUFFIX &&
    similarityTotal(sim) >= minTotal
  );
}

/** A run of characters that either match the other address or differ. */
export interface AddressSpan {
  text: string;
  same: boolean;
}

/**
 * Port of Kenning diff.rs `spans()`: split an address into runs of
 * matching / differing characters relative to the address it resembles.
 * The fixed prefix always counts as matching.
 */
export function diffSpans(
  address: string,
  other: string,
  sim: Similarity,
  family: LookalikeFamily,
): AddressSpan[] {
  if (address.length > 512 || other.length > 512) {
    return [{ text: address.slice(0, 512), same: false }];
  }
  const fixed = fixedPrefixLength(address, family);
  const body = addressBody(address, family);
  const otherBody = addressBody(other, family);
  const sameLength = body.length === otherBody.length;
  const suffixStart = body.length - sim.sameSuffix;
  const out: AddressSpan[] = [];
  const push = (text: string, same: boolean): void => {
    const last = out[out.length - 1];
    if (last !== undefined && last.same === same) last.text += text;
    else out.push({ text, same });
  };
  if (fixed > 0) push(address.trim().slice(0, fixed), true);
  const lowerBody = body.toLowerCase();
  const lowerOther = otherBody.toLowerCase();
  for (let i = 0; i < body.length; i++) {
    const same =
      i < sim.samePrefix ||
      i >= suffixStart ||
      (sameLength && lowerBody[i] === lowerOther[i]);
    push(body[i] as string, same);
  }
  return out;
}

/**
 * Port of Kenning's grouping: the address split into groups of 4, e.g.
 * `0x 5aAe b605 3F3E …` or `TR7N Hqje KQxG …`. Grouping starts after a
 * multi-character fixed prefix (`0x`, `bc1q`), which stands alone, or
 * at 0 for single-character prefixes (`T`, `1`) that read better as
 * part of the first group.
 */
export function groupAddress(address: string, family: LookalikeFamily): string {
  if (address.length > 512) return address.slice(0, 512);
  const value = address.trim();
  const fixed = fixedPrefixLength(value, family);
  const start = fixed >= 2 ? fixed : 0;
  const head = value.slice(0, start);
  const rest = value.slice(start);
  const groups: string[] = [];
  for (let i = 0; i < rest.length; i += 4) groups.push(rest.slice(i, i + 4));
  return head === '' ? groups.join(' ') : [head, ...groups].join(' ');
}

/** Whether two addresses are the same address on this chain. EVM is
 *  case-insensitive (EIP-55 checksum case carries no meaning); every
 *  other family compares exactly, as Kenning does. */
export function isSameKnownAddress(a: string, b: string, family: LookalikeFamily): boolean {
  if (a === b) return true;
  if (a.length > 512 || b.length > 512) return false;
  if (family === 'evm') return a.trim().toLowerCase() === b.trim().toLowerCase();
  return a.trim() === b.trim();
}

/** Loose shape check: is this string even an address for this chain?
 *  The recogniser only runs on values that pass this, so typing a name
 *  or a half-pasted address never produces a lookalike warning. */
export function looksLikeAddress(value: string, family: LookalikeFamily): boolean {
  const v = value.trim();
  switch (family) {
    case 'evm':
      return /^0x[0-9a-fA-F]{40}$/.test(v);
    case 'solana':
      return /^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(v);
    case 'bitcoin':
      return (
        /^(bc1|tb1|ltc1)[qp][a-z0-9]{38,58}$/.test(v) ||
        // Base58 P2PKH/P2SH: 1/3 Bitcoin, D Dogecoin, L Litecoin
        // P2PKH, M Litecoin P2SH (1A-F15 — the L/M omission left
        // LTC legacy addresses with no lookalike warning at all).
        /^[13DLM][1-9A-HJ-NP-Za-km-z]{25,34}$/.test(v)
      );
    case 'tron':
      return /^T[1-9A-HJ-NP-Za-km-z]{33}$/.test(v);
    case 'ton':
      return /^[A-Za-z0-9_-]{48}$/.test(v);
    default:
      return v.length >= 26 && v.length <= 256 && /^[A-Za-z0-9]+$/.test(v);
  }
}

// ---------------------------------------------------------------------------
// Public labels — port of Kenning crates/kenning-labels/data/*.toml
// (well-known token / contract / program addresses, each with the source
// a reviewer can open and check). Only the labels Kenning ships are
// ported; Bawa adds none of its own.
// ---------------------------------------------------------------------------

export interface PublicLabel {
  address: string;
  name: string;
  kind: 'token' | 'contract' | 'program' | 'exchange' | 'other';
  source: string;
  family: LookalikeFamily;
}

export const PUBLIC_LABELS: readonly PublicLabel[] = [
  // EVM (Ethereum mainnet)
  { address: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48', name: 'USDC', kind: 'token', source: 'https://developers.circle.com/stablecoins/usdc-contract-addresses', family: 'evm' },
  { address: '0xdAC17F958D2ee523a2206206994597C13D831ec7', name: 'USDT', kind: 'token', source: 'https://tether.to/en/supported-protocols', family: 'evm' },
  { address: '0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2', name: 'WETH', kind: 'token', source: 'https://etherscan.io/token/0xc02aaa39b223fe8d0a0e5c4f27ead9083c756cc2', family: 'evm' },
  { address: '0x6B175474E89094C44Da98b954EedeAC495271d0F', name: 'DAI', kind: 'token', source: 'https://docs.makerdao.com/', family: 'evm' },
  { address: '0xae7ab96520DE3A18E5e111B5EaAb095312D7fE84', name: 'Lido: stETH', kind: 'token', source: 'https://docs.lido.fi/deployed-contracts/', family: 'evm' },
  { address: '0x7a250d5630B4cF539739dF2C5dAcb4c659F2488D', name: 'Uniswap V2: Router 2', kind: 'contract', source: 'https://docs.uniswap.org/contracts/v2/reference/smart-contracts/v2-deployments', family: 'evm' },
  { address: '0xE592427A0AEce92De3Edee1F18E0157C05861564', name: 'Uniswap V3: Router', kind: 'contract', source: 'https://docs.uniswap.org/contracts/v3/reference/deployments/ethereum-deployments', family: 'evm' },
  { address: '0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45', name: 'Uniswap V3: Router 2', kind: 'contract', source: 'https://docs.uniswap.org/contracts/v3/reference/deployments/ethereum-deployments', family: 'evm' },
  { address: '0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD', name: 'Uniswap: Universal Router', kind: 'contract', source: 'https://docs.uniswap.org/contracts/v3/reference/deployments/ethereum-deployments', family: 'evm' },
  { address: '0x000000000022D473030F116dDEE9F6B43aC78BA3', name: 'Uniswap: Permit2', kind: 'contract', source: 'https://docs.uniswap.org/contracts/v3/reference/deployments/ethereum-deployments', family: 'evm' },
  { address: '0x1111111254EEB25477B68fb85Ed929f73A960582', name: '1inch: Aggregation Router V5', kind: 'contract', source: 'https://etherscan.io/address/0x1111111254eeb25477b68fb85ed929f73a960582', family: 'evm' },
  { address: '0x111111125421cA6dc452d289314280a0f8842A65', name: '1inch: Aggregation Router V6', kind: 'contract', source: 'https://etherscan.io/address/0x111111125421ca6dc452d289314280a0f8842a65', family: 'evm' },
  { address: '0x00000000219ab540356cBB839Cbe05303d7705Fa', name: 'Ethereum: Beacon Deposit Contract', kind: 'contract', source: 'https://ethereum.org/en/staking/deposit-contract/', family: 'evm' },
  { address: '0x28C6c06298d514Db089934071355E5743bf21d60', name: 'Binance 14', kind: 'exchange', source: 'https://etherscan.io/address/0x28c6c06298d514db089934071355e5743bf21d60', family: 'evm' },
  // Solana (mainnet-beta)
  { address: '11111111111111111111111111111111', name: 'System Program', kind: 'program', source: 'https://docs.solana.com/developing/runtime-facilities/programs', family: 'solana' },
  { address: 'TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA', name: 'SPL Token Program', kind: 'program', source: 'https://spl.solana.com/token', family: 'solana' },
  { address: 'TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb', name: 'SPL Token-2022 Program', kind: 'program', source: 'https://spl.solana.com/token-2022', family: 'solana' },
  { address: 'ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL', name: 'Associated Token Account Program', kind: 'program', source: 'https://spl.solana.com/associated-token-account', family: 'solana' },
  { address: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v', name: 'USDC (mint)', kind: 'token', source: 'https://developers.circle.com/stablecoins/usdc-contract-addresses', family: 'solana' },
  { address: 'Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB', name: 'USDT (mint)', kind: 'token', source: 'https://tether.to/en/supported-protocols', family: 'solana' },
  { address: 'So11111111111111111111111111111111111111112', name: 'Wrapped SOL (mint)', kind: 'token', source: 'https://spl.solana.com/token#wrapping-sol', family: 'solana' },
  { address: 'JUP6LkbZbjS1jKKwapdHNy74zcZ3tLUZoi5QNyVTaV4', name: 'Jupiter Aggregator v6', kind: 'program', source: 'https://station.jup.ag/docs/', family: 'solana' },
  { address: 'whirLbMiicVdio4qvUfM5KAg6Ct8VwpYzGff3uctyCc', name: 'Orca Whirlpools', kind: 'program', source: 'https://orca-so.github.io/whirlpools/', family: 'solana' },
  { address: '675kPX9MHTjS2zt1qfr1NYHuzeLXfQM9H24wFSUt1Mp8', name: 'Raydium AMM v4', kind: 'program', source: 'https://docs.raydium.io/raydium/protocol/developers/addresses', family: 'solana' },
  // Tron
  { address: 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t', name: 'USDT (TRC-20)', kind: 'token', source: 'https://tether.to/en/supported-protocols', family: 'tron' },
  { address: 'TEkxiTehnzSmSe2XqrBj4w32RUN966rdz8', name: 'USDC (TRC-20)', kind: 'token', source: 'https://tronscan.org/#/token20/TEkxiTehnzSmSe2XqrBj4w32RUN966rdz8', family: 'tron' },
  // Bitcoin
  { address: '1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa', name: 'Genesis block coinbase', kind: 'other', source: 'https://en.bitcoin.it/wiki/Genesis_block', family: 'bitcoin' },
  { address: '34xp4vRoCGJym3xR7yCVPFHoCNxv4Twseo', name: 'Binance: cold wallet', kind: 'exchange', source: 'https://mempool.space/address/34xp4vRoCGJym3xR7yCVPFHoCNxv4Twseo', family: 'bitcoin' },
];

// ---------------------------------------------------------------------------
// Recognition — Kenning classify.rs precedence, with the P1.2 change:
//   1. exact match in a book (mine / team / contact) or a public label —
//      book entries win over public labels, and an exact book match also
//      wins over lookalike detection ("This is mine" is remembered forever);
//   2. lookalike of anything known (book, public label, history) —
//      checked even when the candidate itself is in history, because a
//      dust-planted poisoned address is in history by design;
//   3. seen before (exact match in history, resembles nothing known);
//   4. new.
// ---------------------------------------------------------------------------

export type KnownKind = 'mine' | 'team' | 'contact' | 'public' | 'history';

export interface KnownAddress {
  address: string;
  kind: KnownKind;
  /** Display label: the book name, the public label, or undefined. */
  label?: string;
}

export type RecognitionState = 'mine' | 'team' | 'contact' | 'public' | 'lookalike' | 'seen' | 'new';

export interface LookalikeMatch {
  known: KnownAddress;
  similarity: Similarity;
  /** The entered address, split into matching / differing runs. */
  candidateSpans: AddressSpan[];
  /** The known address, split the same way. */
  knownSpans: AddressSpan[];
}

export interface Recognition {
  address: string;
  state: RecognitionState;
  /** The book / public label the address matched exactly, if any. */
  label?: string;
  /** Best lookalike match, if any. */
  lookalike?: LookalikeMatch;
  /** How many other known addresses it also resembles. */
  moreLookalikes: number;
  /** One-line UI copy, e.g. "Binance 14" or "This is not your Cold wallet". */
  headline: string;
  /** Second line, e.g. "Matches 6 + 4 characters, 30 differ." */
  detail: string;
}

const KIND_PRECEDENCE: Record<KnownKind, number> = {
  mine: 0,
  team: 1,
  contact: 2,
  public: 3,
  history: 4,
};

/**
 * A known-address label as it reads after "your": the own-wallet
 * label "My wallet" would give "This is not your My wallet", so a
 * leading "My " is dropped ("your wallet"). Other labels pass
 * through unchanged ("your Cold wallet").
 */
export function labelAfterYour(label: string): string {
  return label.replace(/^my\s+/i, '');
}

/**
 * Decide what an entered address is, against the user's known addresses
 * (own wallets, address book, history counterparties) plus the built-in
 * public labels. `known` must already be filtered to this chain's family;
 * the caller passes the public labels for the family too (as kind
 * 'public'). Returns 'new' for anything that is not an address shape.
 */
export function recogniseAddress(
  candidate: string,
  known: readonly KnownAddress[],
  family: LookalikeFamily,
): Recognition {
  const address =
    candidate.length <= 512 ? candidate.trim() : candidate.slice(0, 512);
  const base: Recognition = {
    address,
    state: 'new',
    moreLookalikes: 0,
    headline: 'New address',
    detail: 'This address is not in your address book or history.',
  };
  if (!looksLikeAddress(address, family)) return base;

  // 1. Trusted exact match: the best-precedence kind wins (book over
  // public). A history exact match is NOT trusted here (P1.2): it is
  // remembered for the 'seen' fallback below, but it must not silence
  // the lookalike check — planting the poisoned address in history
  // with a dust transfer is the attack itself.
  const exactMatches = known
    .slice(0, 10_000)
    .filter((entry) => isSameKnownAddress(address, entry.address, family))
    .sort((a, b) => KIND_PRECEDENCE[a.kind] - KIND_PRECEDENCE[b.kind]);
  const exact = exactMatches.find((entry) => entry.kind !== 'history');
  const seenInHistory = exactMatches.some((entry) => entry.kind === 'history');
  if (exact !== undefined) {
    const state = exact.kind as 'mine' | 'team' | 'contact' | 'public';
    return {
      ...base,
      state,
      label: exact.label,
      headline: exact.label ?? 'Known address',
      detail:
        state === 'mine'
          ? 'This is one of your own addresses.'
          : state === 'public'
            ? 'This is a well-known public address.'
            : 'This address is in your address book.',
    };
  }

  // 2. Lookalike: best match by total shared characters, then prefix.
  const matches: LookalikeMatch[] = [];
  for (const entry of known.slice(0, 10_000)) {
    if (isSameKnownAddress(address, entry.address, family)) continue;
    const similarity = compareAddresses(address, entry.address, family);
    if (isLookalike(similarity, entry.kind === 'public')) {
      matches.push({
        known: entry,
        similarity,
        candidateSpans: diffSpans(address, entry.address, similarity, family),
        knownSpans: diffSpans(entry.address, address, similarity, family),
      });
    }
  }
  matches.sort(
    (a, b) =>
      similarityTotal(b.similarity) - similarityTotal(a.similarity) ||
      b.similarity.samePrefix - a.similarity.samePrefix ||
      KIND_PRECEDENCE[a.known.kind] - KIND_PRECEDENCE[b.known.kind],
  );
  const best = matches[0];
  if (best !== undefined) {
    const knownLabel = best.known.label ?? best.known.address;
    return {
      ...base,
      state: 'lookalike',
      lookalike: best,
      moreLookalikes: matches.length - 1,
      headline: `This is not your ${labelAfterYour(knownLabel)}`,
      detail: `Matches ${best.similarity.samePrefix} + ${best.similarity.sameSuffix} characters, ${best.similarity.differing} differ.`,
    };
  }

  // 3. Seen fallback: in history and resembles nothing known.
  if (seenInHistory) {
    return {
      ...base,
      state: 'seen',
      headline: 'Seen before',
      detail: 'You have transacted with this address before.',
    };
  }

  return base;
}

// ---------------------------------------------------------------------------
// Poisoning dust — the Bawa extension. A poisoned address earns its place
// in the user's history by sending a tiny incoming transaction first.
// An incoming transaction counts as dust when its amount is zero, or
// below one millionth of a whole unit (10^(decimals-6) base units) —
// far below any genuine payment, and the shape poisoning transfers take
// (usually exactly zero). The check runs against the wallet's loaded
// history only; nothing is fetched for it.
// ---------------------------------------------------------------------------

export interface PoisoningDust {
  /** An incoming dust transaction FROM the entered address itself. */
  fromCandidate?: AdapterTx;
  /** An incoming dust transaction from an address resembling a known one. */
  fromLookalike?: { address: string; tx: AdapterTx };
}

export function isDustAmount(amountBaseUnits: string, decimals: number): boolean {
  // Iter49: bound the amount before BigInt and decimals
  // before the power — an unbounded exponent freezes.
  if (
    amountBaseUnits.length > 1_000 ||
    !Number.isSafeInteger(decimals) ||
    decimals < 0 ||
    decimals > 36
  ) {
    return false;
  }
  let amount: bigint;
  try {
    amount = BigInt(amountBaseUnits);
  } catch {
    return false;
  }
  if (amount === 0n) return true;
  if (decimals < 6) return false;
  return amount < 10n ** BigInt(decimals - 6);
}

/**
 * Look for poisoning dust in the loaded history of this chain: incoming
 * transactions to the user's own address from the entered address, or
 * from any address that is a lookalike of a known address.
 */
export function findPoisoningDust(
  candidate: string,
  known: readonly KnownAddress[],
  txs: readonly AdapterTx[],
  ownAddress: string,
  decimals: number,
  family: LookalikeFamily,
): PoisoningDust {
  const result: PoisoningDust = {};
  if (ownAddress === '' || ownAddress.length > 512) return result;
  for (const tx of txs.slice(0, 10_000)) {
    if (tx.direction !== 'in' || tx.counterparty === null) continue;
    if (!isDustAmount(tx.amountBaseUnits, decimals)) continue;
    if (isSameKnownAddress(tx.counterparty, candidate, family)) {
      result.fromCandidate = tx;
      continue;
    }
    if (result.fromLookalike !== undefined) continue;
    const resembles = known.slice(0, 10_000).some(
      (entry) =>
        entry.kind !== 'public' &&
        !isSameKnownAddress(tx.counterparty as string, entry.address, family) &&
        isLookalike(compareAddresses(tx.counterparty as string, entry.address, family), false),
    );
    if (resembles) result.fromLookalike = { address: tx.counterparty, tx };
  }
  return result;
}

// ---------------------------------------------------------------------------
// "This is mine" — persisted dismissal. An address the user confirmed as
// theirs is remembered forever (local only, public data), so the exact
// match wins over lookalike detection on every later send, exactly as
// Kenning's precedence requires. A dismissal is keyed by the normalised
// address (lowercased for EVM, exact otherwise).
// ---------------------------------------------------------------------------

function normaliseDismissed(address: string, family: LookalikeFamily): string {
  return family === 'evm' ? address.trim().toLowerCase() : address.trim();
}

interface DismissedStore {
  getItem(key: string): string | null;
  setItem(key: string, value: string): void;
}

function defaultStore(): DismissedStore | null {
  try {
    if (typeof globalThis.localStorage === 'undefined') return null;
    return globalThis.localStorage;
  } catch {
    return null;
  }
}

export function readDismissedLookalikes(store?: DismissedStore): Set<string> {
  const storage = store ?? defaultStore();
  try {
    const raw = storage?.getItem(DISMISSED_LOOKALIKES_KEY);
    // Iter49: bound the raw stored string before parsing
    // (1,000 entries of at most 256 chars, with quotes).
    if (raw === null || raw === undefined || raw.length > 300_000) {
      return new Set();
    }
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) return new Set();
    // Iter45: bound the walk and each entry — a dismissal is
    // one address, never an unbounded string, and the set is
    // rebuilt on every send-screen read.
    const dismissed = new Set<string>();
    for (const entry of (parsed as unknown[]).slice(0, 10_000)) {
      if (typeof entry !== 'string' || entry === '' || entry.length > 256) {
        continue;
      }
      dismissed.add(entry);
      if (dismissed.size >= 1000) break;
    }
    return dismissed;
  } catch {
    return new Set();
  }
}

export function isDismissedLookalike(
  address: string,
  family: LookalikeFamily,
  store?: DismissedStore,
): boolean {
  return readDismissedLookalikes(store).has(normaliseDismissed(address, family));
}

export function dismissLookalike(
  address: string,
  family: LookalikeFamily,
  store?: DismissedStore,
): void {
  if (address.length > 256) return;
  const storage = store ?? defaultStore();
  const dismissed = readDismissedLookalikes(storage ?? undefined);
  dismissed.add(normaliseDismissed(address, family));
  try {
    storage?.setItem(DISMISSED_LOOKALIKES_KEY, JSON.stringify([...dismissed]));
  } catch {
    // Persistence is best-effort; the in-memory dismissal still applies
    // for this send (the caller keeps its own acknowledged set).
  }
}

/**
 * The known addresses for one chain, as the Send screen builds them:
 * the user's own wallets first, then the address book, dismissed
 * lookalikes and the built-in public labels, then history
 * counterparties last (deduplicated, never the user's own address),
 * chain's family. A dismissed lookalike is added as a 'mine' entry so
 * the exact match wins from then on — and it is added BEFORE the
 * public labels (L-48): a dismissed address that is also a public
 * label (a token contract, an exchange wallet) must keep the 'mine'
 * entry, or the dismissal would not stick and the warning would
 * return. First entry per address wins; the later copies drop out.
 */
export function buildKnownAddresses(
  ownAddresses: readonly string[],
  bookEntries: readonly { address: string; label: string }[],
  historyCounterparties: readonly string[],
  family: LookalikeFamily,
  dismissed: ReadonlySet<string> = new Set(),
): KnownAddress[] {
  const known: KnownAddress[] = [];
  const seen = new Set<string>();
  const key = (address: string): string =>
    family === 'evm' ? address.trim().toLowerCase() : address.trim();
  // Iter49: cap each walk and each address before folding.
  for (const address of ownAddresses.slice(0, 10_000)) {
    if (address.length > 256) continue;
    if (key(address) === '' || seen.has(key(address))) continue;
    seen.add(key(address));
    known.push({ address: address.trim(), kind: 'mine', label: 'My wallet' });
  }
  for (const entry of bookEntries.slice(0, 10_000)) {
    if (entry.address.length > 256) continue;
    if (key(entry.address) === '' || seen.has(key(entry.address))) continue;
    seen.add(key(entry.address));
    known.push({
      address: entry.address.trim(),
      kind: 'contact',
      label: entry.label.slice(0, 256),
    });
  }
  // Dismissed and public labels BEFORE history (P1.2, extending
  // L-48): a dismissed or public address that also sits in history
  // (a dust plant, a token contract you received from) must keep its
  // trusted kind, or the history copy claims it first and the
  // dismissal / label never applies.
  // Dismissed BEFORE the public labels (L-48): a dismissal is the
  // user saying "this is mine", so it must beat a public label for
  // the same address — otherwise the 'mine' entry is never created
  // and the warning returns.
  for (const address of [...dismissed].slice(0, 10_000)) {
    if (address.length > 256) continue;
    if (key(address) === '' || seen.has(key(address))) continue;
    seen.add(key(address));
    known.push({ address: address.trim(), kind: 'mine', label: 'My wallet' });
  }
  for (const label of PUBLIC_LABELS) {
    if (label.family !== family || seen.has(key(label.address))) continue;
    seen.add(key(label.address));
    known.push({ address: label.address, kind: 'public', label: label.name });
  }
  for (const address of historyCounterparties.slice(0, 10_000)) {
    if (address.length > 256) continue;
    if (key(address) === '' || seen.has(key(address))) continue;
    seen.add(key(address));
    known.push({ address: address.trim(), kind: 'history' });
  }
  return known;
}

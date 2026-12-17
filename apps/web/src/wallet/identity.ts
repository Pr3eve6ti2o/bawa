// identity.ts — canonical identity for addresses, contracts and
// transaction hashes (launch-loop-again iteration 54).
//
// Identity comparisons used to case-fold everything or compare
// everything exactly, and both are wrong somewhere: a Solana mint
// or TON Jetton master is case-sensitive (no checksum exists for a
// mint, so a case variant is a different token), while EVM hex,
// bech32 and the TON raw/friendly forms are spelling variants of
// one identity. Every duplicate check, lookup key and selection
// comparison goes through here so the rule lives in one place.

import type { ChainId } from './chains';
import { tonIdentity } from '../ui/components/identity-shape';

export {
  hashIdentity,
  isCaseFoldableIdentifier,
  sameHash,
  tonIdentity,
  watchIdentity,
} from '../ui/components/identity-shape';

const HEX_0X = /^0x[0-9a-fA-F]+$/;
const BARE_HEX_64 = /^[0-9a-fA-F]{64}$/;
// Bech32/bech32m: one case only (mixed case is invalid), data part
// from the bech32 charset. The human-readable part may carry a
// chain prefix colon (kaspa:q...).
const BECH32_SINGLE_CASE =
  /^(?:[a-z0-9]+:)?[a-z0-9]+1[qpzry9x8gf2tvdw0s3jn54khce6mua7l]{6,}$|^(?:[A-Z0-9]+:)?[A-Z0-9]+1[QPZRY9X8GF2TVDW0S3JN54KHCE6MUA7L]{6,}$/;
// Chains whose addresses are bech32/bech32m, where upper and lower
// case are the same address. Everywhere else a case variant is a
// different (or invalid) address and stays exact.
const BECH32_CHAINS: ReadonlySet<ChainId> = new Set([
  'btc', 'ltc', 'cosmos', 'osmosis', 'injective', 'celestia',
  'dydx', 'seicosmos', 'axelar', 'noble', 'juno', 'cardano',
  'kaspa', 'provenance', 'sei',
]);

/**
 * Canonical contract identity on one chain: 0x-hex contracts
 * (EVM, Starknet) lowercased, TON Jetton masters canonicalised,
 * everything else exact — Solana mints and TRON base58check
 * addresses are case-sensitive spellings.
 */
export function contractIdentity(chain: ChainId, contract: string): string {
  const trimmed = contract.trim();
  if (chain === 'ton') return tonIdentity(trimmed) ?? trimmed;
  if (HEX_0X.test(trimmed)) return trimmed.toLowerCase();
  return trimmed;
}

export function sameContract(
  chain: ChainId,
  a: string,
  b: string,
): boolean {
  return contractIdentity(chain, a) === contractIdentity(chain, b);
}

/**
 * Canonical address identity on one chain: hex forms (0x or a
 * bare 64-hex implicit account) and single-case bech32
 * lowercased, TON forms canonicalised, everything else exact —
 * base58/base64 addresses (Solana, TRON, Tezos, XRP) keep case.
 */
export function addressIdentity(chain: ChainId, address: string): string {
  const trimmed = address.trim();
  if (chain === 'ton') return tonIdentity(trimmed) ?? trimmed;
  if (HEX_0X.test(trimmed)) return trimmed.toLowerCase();
  if (BARE_HEX_64.test(trimmed)) return trimmed.toLowerCase();
  if (chain === 'kaspa' && /^kaspa:[qpzry9x8gf2tvdw0s3jn54khce6mua7l]+$/i.test(trimmed) && !(/[a-z]/.test(trimmed) && /[A-Z]/.test(trimmed))) {
    return trimmed.toLowerCase();
  }
  if (BECH32_CHAINS.has(chain) && BECH32_SINGLE_CASE.test(trimmed)) {
    return trimmed.toLowerCase();
  }
  return trimmed;
}

export function sameAddress(
  chain: ChainId,
  a: string,
  b: string,
): boolean {
  return addressIdentity(chain, a) === addressIdentity(chain, b);
}

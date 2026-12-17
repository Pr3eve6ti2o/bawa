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
const BECH32_HRP =
  /^(?:bc|tb|ltc|tltc|cosmos|osmo|inj|celestia|dydx|sei|axelar|noble|juno|addr|kaspa|pb)1[qpzry9x8gf2tvdw0s3jn54khce6mua7l]{6,}$|^(?:BC|TB|LTC|TLTC|COSMOS|OSMO|INJ|CELESTIA|DYDX|SEI|AXELAR|NOBLE|JUNO|ADDR|KASPA|PB)1[QPZRY9X8GF2TVDW0S3JN54KHCE6MUA7L]{6,}$/;

/** CRC-16/XMODEM, the TON friendly-address checksum. */
function crc16(bytes: readonly number[]): number {
  let crc = 0;
  for (const byte of bytes) {
    crc ^= byte << 8;
    for (let bit = 0; bit < 8; bit += 1) {
      crc = crc & 0x8000 ? ((crc << 1) ^ 0x1021) & 0xffff : (crc << 1) & 0xffff;
    }
  }
  return crc;
}

function base64UrlBytes(value: string): number[] | null {
  if (!/^[A-Za-z0-9_-]+$/.test(value)) return null;
  const alphabet =
    'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_';
  const bytes: number[] = [];
  let buffer = 0;
  let bits = 0;
  for (const char of value) {
    const digit = alphabet.indexOf(char);
    if (digit < 0) return null;
    buffer = (buffer << 6) | digit;
    bits += 6;
    if (bits >= 8) {
      bits -= 8;
      bytes.push((buffer >> bits) & 0xff);
    }
  }
  return bytes;
}

/**
 * Canonical TON identity `workchain:hexhash`, or null when the
 * value is neither the raw form (`0:` + 64 hex) nor a friendly
 * form (48 base64url chars: flag, workchain, 32-byte hash, CRC).
 * Bounceable, non-bounceable and testnet flags name the same
 * account, so the flag is dropped; the CRC is verified so a
 * typo'd friendly address never merges with a real one.
 */
export function tonIdentity(value: string): string | null {
  const trimmed = value.trim();
  const raw = /^(-1|0):([0-9a-fA-F]{64})$/.exec(trimmed);
  if (raw !== null) return `${raw[1]}:${raw[2]!.toLowerCase()}`;
  if (trimmed.length !== 48) return null;
  const bytes = base64UrlBytes(trimmed);
  if (bytes === null || bytes.length !== 36) return null;
  const flag = bytes[0]!;
  if (flag !== 0x11 && flag !== 0x51 && flag !== 0x91 && flag !== 0xd1) {
    return null;
  }
  const workchain = bytes[1] === 0xff ? -1 : bytes[1] === 0x00 ? 0 : null;
  if (workchain === null) return null;
  const expected = (bytes[34]! << 8) | bytes[35]!;
  if (crc16(bytes.slice(0, 34)) !== expected) return null;
  const hash = bytes
    .slice(2, 34)
    .map((byte) => byte.toString(16).padStart(2, '0'))
    .join('');
  return `${workchain}:${hash}`;
}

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

/**
 * Shape-only identity for a watched-wallet address whose chain
 * is not at hand: the same rules as addressIdentity, with TON
 * friendly/raw forms recognised by shape.
 */
export function watchIdentity(address: string): string {
  const trimmed = address.trim();
  const ton = tonIdentity(trimmed);
  if (ton !== null) return ton;
  if (HEX_0X.test(trimmed)) return trimmed.toLowerCase();
  if (BARE_HEX_64.test(trimmed)) return trimmed.toLowerCase();
  if (BECH32_HRP.test(trimmed)) return trimmed.toLowerCase();
  return trimmed;
}

/**
 * Canonical transaction-hash identity: hex-shaped hashes (0x or
 * bare) lowercased, everything else exact — base58 signatures
 * (Solana, NEAR) are case-sensitive.
 */
export function hashIdentity(hash: string): string {
  const trimmed = hash.trim();
  if (HEX_0X.test(trimmed)) return trimmed.toLowerCase();
  if (/^[0-9a-fA-F]{32,}$/.test(trimmed) && trimmed.length % 2 === 0) {
    return trimmed.toLowerCase();
  }
  return trimmed;
}

export function sameHash(a: string, b: string): boolean {
  return hashIdentity(a) === hashIdentity(b);
}

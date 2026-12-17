// identity-shape.ts — shape-only canonical identity for addresses
// and transaction hashes (launch-loop-again iterations 54-55).
//
// This leaf lives in ui because the address identicon needs it
// and ui imports only ui; wallet/identity re-exports it for
// wallet and screen callers, and adds the chain-aware rules.
//
// The rule: hex and single-case bech32 spellings fold to lower
// case, TON raw and friendly forms canonicalise to workchain
// and hash, and everything else — base58 and base64 included,
// whose case is significant — stays exact.

const HEX_0X = /^0x[0-9a-fA-F]+$/;
const BARE_HEX_64 = /^[0-9a-fA-F]{64}$/;
const BECH32_HRP =
  /^(?:bc|tb|ltc|tltc|cosmos|osmo|inj|celestia|dydx|sei|axelar|noble|juno|addr|kaspa|pb)1[qpzry9x8gf2tvdw0s3jn54khce6mua7l]{6,}$|^(?:BC|TB|LTC|TLTC|COSMOS|OSMO|INJ|CELESTIA|DYDX|SEI|AXELAR|NOBLE|JUNO|ADDR|KASPA|PB)1[QPZRY9X8GF2TVDW0S3JN54KHCE6MUA7L]{6,}$/;
// Kaspa spells its bech32 with a colon prefix (kaspa:q...), one
// case only, like every bech32 form.
const KASPA_SINGLE_CASE =
  /^kaspa:[qpzry9x8gf2tvdw0s3jn54khce6mua7l]+$|^KASPA:[QPZRY9X8GF2TVDW0S3JN54KHCE6MUA7L]+$/;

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
 * True when letter case is spelling only for this identifier
 * shape — 0x hex, a bare 64-hex account, single-case bech32 or
 * the kaspa: form — so a search fragment may fold case. TON is
 * handled by canonicalisation, not folding; base58/base64
 * identifiers return false and keep exact case.
 */
export function isCaseFoldableIdentifier(value: string): boolean {
  const trimmed = value.trim();
  return (
    HEX_0X.test(trimmed) ||
    BARE_HEX_64.test(trimmed) ||
    BECH32_HRP.test(trimmed) ||
    KASPA_SINGLE_CASE.test(trimmed)
  );
}

/**
 * Shape-only identity for an address whose chain is not at
 * hand: hex and single-case bech32 lowercased, TON forms
 * canonicalised, everything else exact.
 */
export function watchIdentity(address: string): string {
  const trimmed = address.trim();
  const ton = tonIdentity(trimmed);
  if (ton !== null) return ton;
  if (isCaseFoldableIdentifier(trimmed)) return trimmed.toLowerCase();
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

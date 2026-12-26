/**
 * Provenance address encoding (Cosmos-SDK bech32, `pb1…` prefix).
 *
 * Lane E (redo2, 2026-12-09): Provenance has no Wallet Core coin in
 * 4.9.3, so its address is derived in-app from the secp256k1 key at
 * the 505 path (ethereum coin as curve carrier, like Kaspa) — the
 * standard Cosmos-SDK construction: hash160 (SHA-256 then RIPEMD-160)
 * of the compressed public key, bech32-encoded with HRP `pb`
 * (BIP-173). The encoder is shared with the Cosmos cross-check in
 * provenance-address.test.ts, which pins it against the Wallet Core
 * Cosmos address for the same test-vector mnemonic — the same key
 * material, the same construction, only the HRP differs.
 *
 * Algorithm reference: BIP-173 (Pieter Wuille) for bech32; the
 * Cosmos SDK address derivation (secp256k1 compressed pubkey ->
 * SHA-256 -> RIPEMD-160 -> bech32). The bech32 primitives
 * (polymod, hrpExpand, convertBits, charset) are the shared ones in
 * address-codecs.ts; the hashes come from @noble/hashes.
 */
import { ripemd160 } from '@noble/hashes/legacy.js';
import { sha256 } from '@noble/hashes/sha2.js';
import {
  BECH32_CHARSET,
  BECH32_CONSTANT,
  bech32Polymod,
  convertBits,
  hrpExpand,
} from './address-codecs';

/** Hash160 of a compressed secp256k1 public key (the address bytes). */
export function hash160CompressedPubkey(pubkey: Uint8Array): Uint8Array {
  if (pubkey.length !== 33 || pubkey[0] !== 0x02 && pubkey[0] !== 0x03) {
    throw new Error('Expected a 33-byte compressed secp256k1 public key.');
  }
  return ripemd160(sha256(pubkey));
}

/** Bech32-encode 20 address bytes under the given HRP (BIP-173). */
export function bech32AddressFromHash160(hrp: string, hash: Uint8Array): string {
  if (hash.length !== 20) {
    throw new Error('Expected 20 address bytes.');
  }
  const data = convertBits([...hash], 8, 5, true);
  if (data === null) {
    throw new Error('convertBits failed for address bytes.');
  }
  const values = [...hrpExpand(hrp), ...data];
  const polymod = bech32Polymod([...values, 0, 0, 0, 0, 0, 0]) ^ BECH32_CONSTANT;
  const checksum: number[] = [];
  for (let i = 0; i < 6; i++) {
    checksum.push((polymod >> (5 * (5 - i))) & 31);
  }
  return (
    hrp +
    '1' +
    [...data, ...checksum].map((value) => BECH32_CHARSET[value]!).join('')
  );
}

/** Cosmos-SDK address from a compressed secp256k1 public key, any HRP. */
export function cosmosStyleAddressFromCompressedPubkey(
  hrp: string,
  pubkey: Uint8Array,
): string {
  return bech32AddressFromHash160(hrp, hash160CompressedPubkey(pubkey));
}

/** Provenance (`pb1…`) address from a compressed secp256k1 public key. */
export function provenanceAddressFromCompressedPubkey(pubkey: Uint8Array): string {
  return cosmosStyleAddressFromCompressedPubkey('pb', pubkey);
}

/** Validate a Provenance address: `pb1…`, 20-byte payload, bech32 checksum. */
export function isValidProvenanceAddress(address: string): boolean {
  if (typeof address !== 'string' || !address.startsWith('pb1')) {
    return false;
  }
  const dataPart = address.slice(3);
  // 20 bytes -> 32 five-bit groups, plus 6 checksum groups.
  if (dataPart.length !== 38) return false;
  const values: number[] = [];
  for (const char of dataPart) {
    const value = BECH32_CHARSET.indexOf(char);
    if (value === -1) return false;
    values.push(value);
  }
  if (bech32Polymod([...hrpExpand('pb'), ...values]) !== BECH32_CONSTANT) {
    return false;
  }
  // R62 (Lane D2): the checksum alone does not prove the payload size —
  // decode the 32 data groups and assert 20 bytes, like the Kaspa
  // validator (isValidKaspaAddress checks the decoded payload length).
  // The 38-char length implies it today, but the direct check means a
  // future length change cannot silently admit a wrong-size payload.
  const decoded = convertBits(values.slice(0, 32), 5, 8);
  return decoded !== null && decoded.length === 20;
}

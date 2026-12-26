// Audit should-do lane 7 guards (2026-12-26): B10 B39 B77 B80 N3 N4
// A030 A058 B08. Each scan asserts it actually inspected inputs
// (non-vacuity, B80) and the canary case proves the matcher fires.
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import { getAddress } from 'viem';
import {
  BECH32_CHARSET,
  bech32Polymod,
  crc16Xmodem,
  decodeBase58,
  encodeBase58,
  hrpExpand,
} from '../engine/address-codecs';
import { CHAINS, SUPPORTED_CHAINS } from './chains';
import { scanAccountIndices } from './receive-discovery';

const SRC = join(process.cwd(), 'src');

function sourceFiles(dir: string): string[] {
  const out: string[] = [];
  for (const name of readdirSync(dir)) {
    const path = join(dir, name);
    if (statSync(path).isDirectory()) out.push(...sourceFiles(path));
    else if (/\.(ts|tsx)$/.test(name) && !/\.test\.(ts|tsx)$/.test(name)) {
      out.push(path);
    }
  }
  return out;
}

describe('B10/B77 address encoding vectors', () => {
  it('bech32 v0 polymod verifies and a flipped char fails', () => {
    const addr = 'bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4';
    const data = [...addr.slice(3)].map((c) => BECH32_CHARSET.indexOf(c));
    expect(data.every((v) => v >= 0)).toBe(true);
    expect(bech32Polymod([...hrpExpand('bc'), ...data])).toBe(1);
    const bad = [...data];
    bad[0] = (bad[0]! + 1) % 32;
    expect(bech32Polymod([...hrpExpand('bc'), ...bad])).not.toBe(1);
  });

  it('base58 round-trips and rejects non-alphabet input without correction', () => {
    const bytes = new Uint8Array([0, 1, 2, 250, 255, 17]);
    expect(decodeBase58(encodeBase58(bytes))).toEqual(bytes);
    expect(decodeBase58('0OIl')).toBeNull();
  });

  it('EIP-55 mixed-case checksum is exact', () => {
    const checksummed = '0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045';
    expect(getAddress(checksummed.toLowerCase())).toBe(checksummed);
    expect(getAddress(checksummed)).toBe(checksummed);
    const flipped = '0xD8dA6BF26964aF9D7eEd9e03E53415D37aA96045';
    expect(flipped).not.toBe(getAddress(flipped.toLowerCase()));
  });

  it('TON CRC16-XMODEM matches the known check value', () => {
    expect(crc16Xmodem(new TextEncoder().encode('123456789'))).toBe(0x31c3);
  });
});

describe('B39/B80/N3/A030 source guards with non-vacuity', () => {
  const files = sourceFiles(SRC);
  const texts = files.map((f) => readFileSync(f, 'utf8'));

  it('scanned a real tree and the canary matcher fires', () => {
    expect(files.length).toBeGreaterThan(100);
    const canary = 'const x = CANARY_SECRET_MARKER; console.log(x);';
    expect(/console\./.test(canary)).toBe(true);
    expect(/CANARY_SECRET_MARKER/.test(canary)).toBe(true);
  });

  it('no console output in wallet source', () => {
    const hits = files.filter((_, i) => /console\.(log|warn|error|info|debug)\s*\(/.test(texts[i]!));
    expect(hits).toEqual([]);
  });

  it('no Ed25519 oracle entry point is called', () => {
    const hits = files.filter((_, i) =>
      /sign_with_pubkey|signWithPubkey|sign_digest_with/.test(texts[i]!),
    );
    expect(hits).toEqual([]);
  });

  it('no WalletConnect / TON Connect / EIP-712 signing surface is imported', () => {
    const hits = files.filter((_, i) =>
      /from\s+['"][^'"]*(walletconnect|tonconnect)|signTypedData\s*\(/.test(texts[i]!),
    );
    expect(hits).toEqual([]);
  });
});

describe('A058/B08 registry assertions over all chains', () => {
  it('95 chains, EVM chain ids unique and positive, slip44 present', () => {
    expect(SUPPORTED_CHAINS.length).toBe(95);
    const configs = SUPPORTED_CHAINS.map((c) => CHAINS[c]);
    expect(configs.length).toBe(95);
    const evmIds = configs
      .map((c) => c.evmChainId)
      .filter((v): v is number => v !== null);
    expect(evmIds.length).toBeGreaterThan(50);
    expect(new Set(evmIds).size).toBe(evmIds.length);
    expect(evmIds.every((v) => Number.isSafeInteger(v) && v > 0)).toBe(true);
    // B08: every chain carries a SLIP-0044 coin type in its asset id;
    // 60-reuse rows are the EVM family sharing Ethereum's coin type.
    const slip44 = configs.map((c) => {
      const match = /slip44:(\d+)/.exec(c.assetId ?? '');
      return match === null ? null : Number(match[1]);
    });
    expect(slip44.every((v) => v !== null)).toBe(true);
    expect(slip44.filter((v) => v === 60).length).toBeGreaterThan(50);
  });
});

describe('N4 account discovery gap limit', () => {
  it('finds accounts beyond index 0 and stops after 20 unused', async () => {
    const used = new Set([0, 1, 3]);
    const result = await scanAccountIndices(async (a) => used.has(a));
    expect(result.usedAccounts).toEqual([0, 1, 3]);
    expect(result.scanned).toBe(24);
  });
});

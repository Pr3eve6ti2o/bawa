// scripts/validate-registry.test.mjs — tests for the registry validator.
// Run: node scripts/validate-registry.test.mjs
// Plain node:test; no dependencies. The validateAll tests run against the
// real registry/ tree (read-only) and against a temp copy for the
// negative cases, so a malformed tokens.json / chains.json fails the
// registry job instead of passing it (fix-audit-2 M-09).

import test from 'node:test';
import assert from 'node:assert/strict';
import { cpSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { validateAll, validateCapabilityDrift, validateChainsAndTokens } from './validate-registry.mjs';

const REPO_ROOT = join(dirname(fileURLToPath(import.meta.url)), '..');
const REGISTRY_DIR = join(REPO_ROOT, 'registry');

function chain(overrides = {}) {
  return {
    id: 'eth',
    name: 'Ethereum',
    symbol: 'ETH',
    network: 'mainnet',
    coinType: 60,
    decimals: 18,
    derivationPath: "m/44'/60'/0'/0/0",
    rpcEndpoints: ['https://ethereum-rpc.publicnode.com'],
    coingeckoId: 'ethereum',
    evmChainId: 1,
    explorerUrl: 'https://eth.blockscout.com',
    explorerTxUrlPattern: null,
    curve: 'secp256k1',
    ...overrides,
  };
}

function solChain(overrides = {}) {
  return {
    id: 'sol',
    name: 'Solana',
    symbol: 'SOL',
    network: 'mainnet',
    coinType: 501,
    decimals: 9,
    derivationPath: "m/44'/501'/0'",
    rpcEndpoints: ['https://api.mainnet-beta.solana.com'],
    coingeckoId: 'solana',
    evmChainId: null,
    explorerUrl: null,
    explorerTxUrlPattern: null,
    curve: 'ed25519',
    derivationTemplate: null,
    ...overrides,
  };
}

function token(overrides = {}) {
  return {
    chain: 'eth',
    contract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
    tokenKey: 'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48',
    name: 'USD Coin',
    symbol: 'USDC',
    decimals: 6,
    coingeckoId: 'usd-coin',
    verifiedSource: 'curated',
    priceSource: 'coingecko',
    priceFallback: 'dexscreener',
    ...overrides,
  };
}

function files(overrides = {}) {
  return {
    chains: { chains: [chain(), solChain()] },
    tokens: {
      tokens: [
        token(),
        token({
          chain: 'sol',
          contract: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
          tokenKey: 'sol:epjfwdd5aufqssqem2qn1xzybapc8g4weggkzwytdt1v',
          coingeckoId: 'usd-coin',
        }),
      ],
    },
    ...overrides,
  };
}

test('real registry validates: 8 files, 146 entries', () => {
  const result = validateAll(REGISTRY_DIR);
  assert.deepEqual(result.errors, []);
  assert.equal(result.counts.files, 8);
  // 12 profiles + 8 capabilities + 6 engines + 11 ui + 87 chains + 22 tokens.
  assert.equal(result.counts.entries, 146);
});

test('minimal valid chains + tokens pass', () => {
  assert.deepEqual(validateChainsAndTokens(files()), []);
});

test('chain missing rpcEndpoints fails', () => {
  const noRpc = chain();
  delete noRpc.rpcEndpoints;
  const errors = validateChainsAndTokens(files({ chains: { chains: [noRpc] } }));
  assert.ok(errors.some((e) => e.includes('rpcEndpoints')));
});

test('chain with an http (non-https) RPC URL fails', () => {
  const errors = validateChainsAndTokens(
    files({ chains: { chains: [chain({ rpcEndpoints: ['http://example.com'] })] } }),
  );
  assert.ok(errors.some((e) => e.includes('rpcEndpoints')));
});

test('chain with an empty rpcEndpoints list fails', () => {
  const errors = validateChainsAndTokens(
    files({ chains: { chains: [chain({ rpcEndpoints: [] })] } }),
  );
  assert.ok(errors.some((e) => e.includes('rpcEndpoints')));
});

test('duplicate chain id fails', () => {
  const errors = validateChainsAndTokens(
    files({ chains: { chains: [chain(), chain()] } }),
  );
  assert.ok(errors.some((e) => e.includes('duplicate chain id')));
});

test('chain with a negative decimals fails', () => {
  const errors = validateChainsAndTokens(
    files({ chains: { chains: [chain({ decimals: -1 })] } }),
  );
  assert.ok(errors.some((e) => e.includes('decimals')));
});

test('token on an unknown chain fails', () => {
  const errors = validateChainsAndTokens(
    files({ tokens: { tokens: [token({ chain: 'no-such-chain' })] } }),
  );
  assert.ok(errors.some((e) => e.includes('not a chain in chains.json')));
});

test('token with a malformed EVM contract fails', () => {
  const errors = validateChainsAndTokens(
    files({
      tokens: {
        tokens: [
          token({ contract: '0x1234', tokenKey: 'eth:0x1234' }),
        ],
      },
    }),
  );
  assert.ok(errors.some((e) => e.includes('40-hex-char')));
});

test('token whose tokenKey does not match chain + contract fails', () => {
  const errors = validateChainsAndTokens(
    files({
      tokens: { tokens: [token({ tokenKey: 'eth:0xdeadbeef' })] },
    }),
  );
  assert.ok(errors.some((e) => e.includes('tokenKey')));
});

test('duplicate tokenKey fails', () => {
  const errors = validateChainsAndTokens(
    files({ tokens: { tokens: [token(), token()] } }),
  );
  assert.ok(errors.some((e) => e.includes('duplicate token key')));
});

test('token missing coingeckoId fails', () => {
  const noGecko = token();
  delete noGecko.coingeckoId;
  const errors = validateChainsAndTokens(
    files({ tokens: { tokens: [noGecko] } }),
  );
  assert.ok(errors.some((e) => e.includes('coingeckoId')));
});

test('non-EVM contracts are accepted (base58 mint, TON address)', () => {
  const tonToken = token({
    chain: 'sol',
    contract: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
    tokenKey: 'sol:epjfwdd5aufqssqem2qn1xzybapc8g4weggkzwytdt1v',
  });
  assert.deepEqual(
    validateChainsAndTokens(files({ tokens: { tokens: [tonToken] } })),
    [],
  );
});

test('validateAll fails on a temp registry with a malformed tokens.json', () => {
  const dir = mkdtempSync(join(tmpdir(), 'bawa-registry-'));
  try {
    cpSync(REGISTRY_DIR, join(dir, 'registry'), { recursive: true });
    const tokensPath = join(dir, 'registry', 'tokens.json');
    const tokensDoc = JSON.parse(readFileSync(tokensPath, 'utf8'));
    tokensDoc.tokens[0].contract = 'not-an-address';
    tokensDoc.tokens[0].tokenKey = 'eth:not-an-address';
    writeFileSync(tokensPath, JSON.stringify(tokensDoc, null, 2));
    const result = validateAll(join(dir, 'registry'));
    assert.ok(result.errors.length > 0);
    assert.ok(result.errors.some((e) => e.includes('tokens.json')));
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test('validateAll fails on a temp registry with a bad chains.json RPC URL', () => {
  const dir = mkdtempSync(join(tmpdir(), 'bawa-registry-'));
  try {
    cpSync(REGISTRY_DIR, join(dir, 'registry'), { recursive: true });
    const chainsPath = join(dir, 'registry', 'chains.json');
    const chainsDoc = JSON.parse(readFileSync(chainsPath, 'utf8'));
    chainsDoc.chains[0].rpcEndpoints = ['ftp://example.com/rpc'];
    writeFileSync(chainsPath, JSON.stringify(chainsDoc, null, 2));
    const result = validateAll(join(dir, 'registry'));
    assert.ok(result.errors.length > 0);
    assert.ok(result.errors.some((e) => e.includes('chains.json')));
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

// 1E-F08: a missing generator and a missing toolchain both skip with a
// warning; a generator that exists and throws fails the run.
test('validateCapabilityDrift skips when the generator file is absent', async () => {
  const dir = mkdtempSync(join(tmpdir(), 'bawa-registry-'));
  try {
    const result = await validateCapabilityDrift(join(dir, 'registry'), dir);
    assert.equal(result.skipped, true);
    assert.deepEqual(result.errors, []);
    assert.match(result.reason, /absent/);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test('validateCapabilityDrift fails when the generator throws', async () => {
  const dir = mkdtempSync(join(tmpdir(), 'bawa-registry-'));
  try {
    const genDir = join(dir, 'apps', 'web', 'scripts');
    mkdirSync(genDir, { recursive: true });
    writeFileSync(
      join(genDir, 'generate-android-registry.mjs'),
      `export async function buildRegistry() { throw new Error('boom: generator broke'); }\n`,
    );
    const result = await validateCapabilityDrift(join(dir, 'registry'), dir);
    assert.equal(result.skipped, false);
    assert.equal(result.errors.length, 1);
    assert.match(result.errors[0], /generator failed: boom/);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test('validateCapabilityDrift skips when the generator cannot load typescript', async () => {
  const dir = mkdtempSync(join(tmpdir(), 'bawa-registry-'));
  try {
    const genDir = join(dir, 'apps', 'web', 'scripts');
    mkdirSync(genDir, { recursive: true });
    writeFileSync(
      join(genDir, 'generate-android-registry.mjs'),
      `export async function buildRegistry() { const e = new Error('cannot load \`typescript\` from apps/web/node_modules'); e.code = 'MODULE_NOT_FOUND'; throw e; }\n`,
    );
    const result = await validateCapabilityDrift(join(dir, 'registry'), dir);
    assert.equal(result.skipped, true);
    assert.deepEqual(result.errors, []);
    assert.match(result.reason, /cannot load `typescript`/);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

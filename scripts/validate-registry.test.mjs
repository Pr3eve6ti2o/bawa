// scripts/validate-registry.test.mjs — tests for the registry validator.
// Run: node scripts/validate-registry.test.mjs
// Plain node:test; no dependencies. The validateAll tests run against the
// real registry/ tree (read-only) and against a temp copy for the
// negative cases, so a malformed tokens.json / chains.json fails the
// registry job instead of passing it (fix-audit-2 M-09).

import test from 'node:test';
import assert from 'node:assert/strict';
import { cpSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { validateAll, validateChainsAndTokens, validateCoins, COINS_REQUIRED_FIELDS } from './validate-registry.mjs';
import { REQUIRED_FIELDS as GENERATE_CHAINS_REQUIRED_FIELDS } from '../apps/web/scripts/generate-chains.mjs';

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

// 1E-F25: the coins required-field set is one set, enforced in both
// scripts/validate-registry.mjs (validateCoins) and
// apps/web/scripts/generate-chains.mjs (validateCoins). The fixture is
// the real bitcoin coin entry (all 18 fields; slip44 is null there,
// which is the recorded no-value shape — presence, not a value, is
// what is required).
function coinFixture(overrides = {}) {
  return {
    registryId: 'bitcoin',
    bawaChainId: 'btc',
    coinTypeName: 'bitcoin',
    coinId: 0,
    slip44: null,
    symbol: 'BTC',
    registrySymbol: 'BTC',
    decimals: 8,
    curve: 'secp256k1',
    derivationTemplate: "m/84'/0'/{account}'/0/{index}",
    xpubVersion: '0x04b24746',
    evmChainId: null,
    status: 'supported',
    displayName: 'Bitcoin',
    networkId: 'bip122:000000000019d6689c085ae165831e93',
    assetId: 'bip122:000000000019d6689c085ae165831e93/slip44:0',
    profileId: 'bawa-btc-bip84-v1',
    rpcEndpoints: ['https://mempool.space/api'],
    ...overrides,
  };
}

function coinsFiles(coin) {
  return {
    capabilities: {
      coins: { bitcoin: coin },
      chainSupport: { btc: {} },
    },
  };
}

test('1E-F25: validator and generator enforce the same 18-field coins set', () => {
  assert.deepEqual(COINS_REQUIRED_FIELDS, GENERATE_CHAINS_REQUIRED_FIELDS);
  assert.equal(COINS_REQUIRED_FIELDS.length, 18);
});

test('1E-F25: a coin missing slip44, registrySymbol or xpubVersion fails validateCoins', () => {
  for (const field of ['slip44', 'registrySymbol', 'xpubVersion']) {
    const coin = coinFixture();
    delete coin[field];
    const errors = validateCoins(coinsFiles(coin));
    assert.ok(
      errors.some((e) => e.includes(`missing required field "${field}"`)),
      `expected a missing-${field} error, got: ${errors.join('; ')}`,
    );
  }
});

test('1E-F25: null slip44 / xpubVersion pass validateCoins (null is the no-value shape)', () => {
  const coin = coinFixture({ slip44: null, xpubVersion: null });
  assert.deepEqual(validateCoins(coinsFiles(coin)), []);
});

test('1E-F25: a coin missing slip44 fails the generator side too', async () => {
  const { validateCoins: generateChainsValidateCoins } = await import(
    '../apps/web/scripts/generate-chains.mjs'
  );
  const coin = coinFixture();
  delete coin.slip44;
  assert.throws(
    () => generateChainsValidateCoins({ coins: { bitcoin: coin } }),
    /coins\.bitcoin\.slip44: missing required field/,
  );
});

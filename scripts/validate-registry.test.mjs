// scripts/validate-registry.test.mjs — tests for the registry validator.
// Run: node scripts/validate-registry.test.mjs
// Plain node:test; no dependencies. The validateAll tests run against the
// real registry/ tree (read-only) and against a temp copy for the
// negative cases, so a malformed tokens.json / chains.json fails the web
// job's Registry validator tests step instead of passing it
// (fix-audit-2 M-09).

import test from 'node:test';
import assert from 'node:assert/strict';
import { cpSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { validateAll, validateCapabilityDrift, validateChainsAndTokens, validateChainsAndTokensSchemas, validateCoins, COINS_REQUIRED_FIELDS } from './validate-registry.mjs';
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

// C-L12: the schema check reads the real schemas, so the fixtures below
// carry every required field the schemas name (the minimal chain() /
// token() fixtures above do not — they are for validateChainsAndTokens
// only, which does not consult the schemas).
const CHAINS_SCHEMA = JSON.parse(
  readFileSync(join(REGISTRY_DIR, 'schemas', 'chains.schema.json'), 'utf8'),
);
const TOKENS_SCHEMA = JSON.parse(
  readFileSync(join(REGISTRY_DIR, 'schemas', 'tokens.schema.json'), 'utf8'),
);

function fullChain(overrides = {}) {
  return {
    ...chain(),
    assetSlip44: 60,
    coinTypeName: 'Ethereum',
    trustWalletCoinType: 60,
    networkId: 'mainnet',
    assetId: 'eth',
    profileId: 'web-wallet',
    addressFormat: null,
    derivationTemplate: null,
    priceSources: ['coingecko'],
    priceFallbackIds: [],
    ...overrides,
  };
}

function fullToken(overrides = {}) {
  return {
    ...token(),
    coingeckoPlatform: 'ethereum',
    ...overrides,
  };
}

function schemaFiles(overrides = {}) {
  return {
    chainsSchema: CHAINS_SCHEMA,
    tokensSchema: TOKENS_SCHEMA,
    // The top-level required fields of both schemas (generated,
    // generator, ...), so the positive control is a conforming doc.
    chains: {
      generated: true,
      generator: 'test',
      registry: 'test',
      version: 1,
      generatedAt: '2026-12-02T00:00:00Z',
      sourceCommit: 'test',
      sourceDirty: false,
      chainCount: 1,
      chains: [fullChain()],
      testnets: [],
      coverage: {},
    },
    tokens: {
      generated: true,
      generator: 'test',
      registry: 'test',
      version: 1,
      generatedAt: '2026-12-02T00:00:00Z',
      sourceCommit: 'test',
      sourceDirty: false,
      tokenCount: 1,
      tokens: [fullToken()],
      coverage: {},
    },
    ...overrides,
  };
}

// Expected registry entry count, derived from the registry files
// themselves (profiles + capabilities + engines + ui + chains +
// tokens), so adding an entry no longer needs a test edit: the old
// hardcoded 148 went stale when tokens went 22 -> 23 (total 149,
// registry regenerated at 2166644a).
function expectedEntryCount(registryDir) {
  const read = (name) => JSON.parse(readFileSync(join(registryDir, name), 'utf8'));
  const profiles = read('profiles.json');
  const collections = [
    Array.isArray(profiles) ? profiles : profiles.profiles,
    read('capabilities.json').entries,
    read('engines.json').entries,
    read('ui.json').entries,
    read('chains.json').chains,
    read('tokens.json').tokens,
  ];
  return collections.reduce(
    (total, collection) => total + (Array.isArray(collection) ? collection.length : 0),
    0,
  );
}

test('real registry validates: 10 files, entry count matches the registry', () => {
  const result = validateAll(REGISTRY_DIR);
  assert.deepEqual(result.errors, []);
  assert.equal(result.counts.files, 10);
  // Current breakdown: 12 profiles + 9 capabilities + 6 engines +
  // 12 ui + 95 chains + 23 tokens = 157.
  assert.equal(result.counts.entries, expectedEntryCount(REGISTRY_DIR));
});

// C-L12: the chains/tokens schemas are now loaded and enforced.
test('schema check passes for a schema-conforming chain + token', () => {
  assert.deepEqual(validateChainsAndTokensSchemas(schemaFiles()), []);
});

test('schema check fails on a chain missing a required field', () => {
  const noCoinTypeName = fullChain();
  delete noCoinTypeName.coinTypeName;
  const errors = validateChainsAndTokensSchemas(
    schemaFiles({ chains: { chains: [noCoinTypeName] } }),
  );
  assert.ok(errors.some((e) => e.includes('coinTypeName')));
});

test('schema check fails on a chain with an unknown field', () => {
  const errors = validateChainsAndTokensSchemas(
    schemaFiles({
      chains: { chains: [fullChain({ bogusField: 'x' })] },
    }),
  );
  assert.ok(errors.some((e) => e.includes('bogusField')));
});

test('schema check fails on a token missing a required field', () => {
  const noPlatform = fullToken();
  delete noPlatform.coingeckoPlatform;
  const errors = validateChainsAndTokensSchemas(
    schemaFiles({ tokens: { tokens: [noPlatform] } }),
  );
  assert.ok(errors.some((e) => e.includes('coingeckoPlatform')));
});

test('schema check fails on a token with an unknown field', () => {
  const errors = validateChainsAndTokensSchemas(
    schemaFiles({
      tokens: { tokens: [fullToken({ bogusField: 'x' })] },
    }),
  );
  assert.ok(errors.some((e) => e.includes('bogusField')));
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

test('validateAll fails on a temp registry with a chain missing a schema-required field', () => {
  const dir = mkdtempSync(join(tmpdir(), 'bawa-registry-'));
  try {
    cpSync(REGISTRY_DIR, join(dir, 'registry'), { recursive: true });
    const chainsPath = join(dir, 'registry', 'chains.json');
    const chainsDoc = JSON.parse(readFileSync(chainsPath, 'utf8'));
    delete chainsDoc.chains[0].coinTypeName;
    writeFileSync(chainsPath, JSON.stringify(chainsDoc, null, 2));
    const result = validateAll(join(dir, 'registry'));
    assert.ok(result.errors.length > 0);
    assert.ok(result.errors.some((e) => e.includes('coinTypeName')));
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

// L7 L13: registrySymbol must equal symbol for the same coin.
function tonCoin(overrides = {}) {
  return {
    registryId: 'ton',
    bawaChainId: 'ton',
    coinTypeName: 'ton',
    coinId: 607,
    slip44: null,
    symbol: 'TON',
    registrySymbol: 'TON',
    decimals: 9,
    curve: 'ed25519',
    derivationTemplate: "m/44'/607'/0'",
    xpubVersion: null,
    evmChainId: null,
    status: 'supported',
    displayName: 'TON',
    networkId: 'ton:-239',
    assetId: 'ton:-239/slip44:607',
    profileId: 'bawa-ton-v4r2-v1',
    rpcEndpoints: ['https://toncenter.com/api/v2/jsonRPC'],
    ...overrides,
  };
}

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

test('registrySymbol matching symbol passes', () => {
  assert.deepEqual(
    validateCoins({ capabilities: { coins: { ton: tonCoin() }, chainSupport: { ton: {} } } }),
    [],
  );
});

test('registrySymbol differing from symbol fails', () => {
  const errors = validateCoins({
    capabilities: {
      coins: { ton: tonCoin({ registrySymbol: 'GRAM' }) },
      chainSupport: { ton: {} },
    },
  });
  assert.ok(errors.some((e) => e.includes('registrySymbol')));
});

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

test('R59 (Lane D2): the generator emits only the 4 supported coins; a prospective coin may carry a bawaChainId', async () => {
  const { validateCoins: generateChainsValidateCoins } = await import(
    '../apps/web/scripts/generate-chains.mjs'
  );
  const registry = JSON.parse(
    readFileSync(join(REGISTRY_DIR, 'capabilities.json'), 'utf8'),
  );
  // The live registry passes validation (before R59 --check exited 1
  // on the 35 prospective coins carrying a bawaChainId).
  const supported = generateChainsValidateCoins(registry);
  assert.deepEqual(
    supported.map((entry) => entry.bawaChainId),
    ['btc', 'eth', 'trx', 'ton'],
  );
  // A prospective coin with a bawaChainId is accepted, not an error:
  // validated alongside a supported coin, it adds no error and is not
  // emitted (validateCoins throws on a registry with no supported entry
  // at all, so the prospective coin is checked in company, not alone).
  const prospective = registry.coins.base;
  assert.equal(prospective.status, 'prospective');
  assert.equal(prospective.bawaChainId, 'base');
  const again = generateChainsValidateCoins({
    coins: { bitcoin: coinFixture(), base: prospective },
  });
  assert.deepEqual(
    again.map((entry) => entry.bawaChainId),
    ['btc'],
  );
});

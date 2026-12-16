import { describe, expect, it } from 'vitest';
import type { ChainId } from '../engine/boundary';
import { SUPPORTED_CHAINS, chainConfig } from './chains';
import { EXPANDED_CHAINS } from './chains-expanded';
import {
  deriveAddresses,
  deriveAddressesAt,
  getAccountExtendedPublicKey,
} from './core';
import { validateWatchOnlyImport } from '../engine/boundary';
import {
  EVM_TX_CHAINS,
  SIGNING_CHAINS,
  EVM_WATCH_CHAINS,
  isEvmChain,
  isEvmTxChain,
} from '../engine/watch-only-families';
import { CHAIN_DECIMALS } from './chain-amount-format';
import { PRICE_ASSET_IDS, PRICE_IDS } from './prices';
import { priceFallbackSourcesFor } from './price-fallbacks';
import { chainLogoFor } from '../screens/token-logo';
import { registerAllAdapters, registeredChains } from './adapters';

// BIP-39 test-vector mnemonic, empty passphrase, no funds (same fixture
// as core.test.ts). Expected addresses below are the Wallet Core 4.9.3
// probe outputs (Lane 80-APP probes 3 + 4, 2026-11-24).
const TEST_VECTOR_MNEMONIC = 'abandon '.repeat(11) + 'about';

const EXPECTED: Record<string, string> = {
    zksync: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    cronos: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    kava: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    filecoin: 'f1qode47ievxlxzk6z2viuovedabmn3tq6t57uqhq',
    zora: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    mode: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    fraxtal: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    berachain: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    sei: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    arbnova: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    worldchain: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    manta: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    unichain: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    ink: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    abstract: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    soneium: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    apechain: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    sonic: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    hyperevm: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    monad: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    ronin: 'ronin:9858EfFD232B4033E47d90003D41EC34EcaEda94',
    immutable: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    fuse: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    velas: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    syscoin: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    theta: '0xB16f8D941d7D281aDCEf3e950aBF2147D7AC2D33',
    iotex: '0x1D39DD01342203b5E9b9C5b0205a9aC2b887cE00',
    xlayer: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    boba: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    taiko: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    astar: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    telos: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    conflux: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    core: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    songbird: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    rootstock: '0xa2CC70eE855b5f577eeCA688539D8a022550de45',
    pulsechain: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    xdc: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    chiliz: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    etc: '0xFA22515E43658ce56A7682B801e9B5456f511420',
    flare: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    zetachain: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    hemi: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    bob: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    flowevm: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    cosmos: 'cosmos19rl4cm2hmr8afy4kldpxz3fka4jguq0auqdal4',
    osmosis: 'osmo19rl4cm2hmr8afy4kldpxz3fka4jguq0a5m7df8',
    xrp: 'rHsMGQEkVNJmpGWs8XUBoTBiAAbwxZN5v3',
    stellar: 'GB3JDWCQJCWMJ3IILWIGDTQJJC5567PGVEVXSCVPEQOTDN64VJBDQBYX',
    polkadot: '14E9StbjYhJiAfsNMEcq5tETq79Q6EqaGyebdziY214hNWDH',
    near: '5510e2b44cae6eb807e3e0e45d579dda058c274abcba15e5cb84636f5d1ee412',
    aptos: '0xeb663b681209e7087d681c5d3eed12aaa8e1915e7c87794542c3f96e94b3d3bf',
    tezos: 'tz1VQA4RP4fLjEEMW2FR4pE9kAg5abb5h5GL',
    algorand: 'EP2D7TV7IAFANZHK3B6QLKB53N5UTD7RARVXZTWCPCRQQBKYVGM2XIMT2Q',
    hedera: '0.0.302a300506032b6570032100793af21fd5a0a7cc1076195263717fab12600496dfc7ad49e902acdd0bf22331',
    injective: 'inj1npvwllfr9dqr8erajqqr6s0vxnk2ak55re90dz',
    celestia: 'celestia19rl4cm2hmr8afy4kldpxz3fka4jguq0ad2ud9c',
    dydx: 'dydx19rl4cm2hmr8afy4kldpxz3fka4jguq0a4erelz',
    seicosmos: 'sei19rl4cm2hmr8afy4kldpxz3fka4jguq0a3vute5',
    axelar: 'axelar19rl4cm2hmr8afy4kldpxz3fka4jguq0acwm455',
    noble: 'noble19rl4cm2hmr8afy4kldpxz3fka4jguq0a5rc48m',
    juno: 'juno19rl4cm2hmr8afy4kldpxz3fka4jguq0a2jwxcf',
    cardano: 'addr1qy8ac7qqy0vtulyl7wntmsxc6wex80gvcyjy33qffrhm7sh927ysx5sftuw0dlft05dz3c7revpf7jx0xnlcjz3g69mq4afdhv',
    kaspa: 'kaspa:qqd6e65yefepe9wk0m9vuxdufxd80sphy67gwwd0vdaumzdt4tc9s3qt0lqeh',
    starknet: '0x036d5a79899430e71529a201899de2ba628fa576e7c56de933d9fda68dacfdb4',
    robinhood: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    arc: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    plasma: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    stable: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    pharos: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
    sui: '0x5e93a736d04fbb25737aa40bee40171ef79f65fae833749e3c089fe7cc2161f1',
    provenance: 'pb1fpwxdyscnu2dzjwghpstx7l9xtvsap48l5gnrm',
    hyperliquid: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
};

// Index-1 addresses (xpub-derived, probe 4): the deriveAddressesAt
// pubkey-form check — the Cosmos-family chains only agree with the
// COMPRESSED pubkey, filecoin only with the uncompressed one.
const EXPECTED_INDEX_1: Record<string, string> = {
  cosmos: 'cosmos1jrkmdcwgq94uaamx6zax2luewlhf7u4kucx3kz',
  xrp: 'r3AgF9mMBFtaLhKcg96weMhbbEFLZ3mx17',
  filecoin: 'f12nzdrhfh6caurft7gwy6d3uazvgy3lhl7rfzvpq',
  theta: '0xf2142cb79CEEC9aD39C15151CdEa90f0b853EA1C',
  ronin: 'ronin:6Fac4D18c912343BF86fa7049364Dd4E424Ab9C0',
  injective: 'inj1d7ky6xxfzg6rh7r05uzfxexafepy4wwqp4z8h8',
  celestia: 'celestia1jrkmdcwgq94uaamx6zax2luewlhf7u4kdjhpv0',
  cardano: 'addr1qyz85693g4fr8c55mfyxhae8j2u04pydxrgqr73vmwpx3a8927ysx5sftuw0dlft05dz3c7revpf7jx0xnlcjz3g69mqu2c0f9',
  kaspa: 'kaspa:qp6r0d88yj4fazlj057wc35245jfgs87n9jn6nahfg223996dfukvgpgq6pcp',
  starknet: '0x006bdb8b02bdb47c866bfff6462ffd3d73bab079f7d0c12fe7e5f967bf89be73',
  sui: '0xf7c7a39996ac7f1c307b96c96d65cce0855dcc7ccd021c453964f2f62f98e71f',
  provenance: 'pb1wqczt252gxx4lnwvfq6036nqanqsf53rqmk59e',
};

// Full test-vector xpubs (probe 5, 2026-11-24).
const ZKSYNC_XPUB =
  'xpub6DCoCpSuQZB2jawqnGMEPS63ePKWkwWPH4TU45Q7LPXWuNd8TMtVxRrgjtEshuqpK3mdhaWHPFsBngh5GFZaM6si3yZdUsT8ddYM3PwnATt';
// What Wallet Core exports for Stellar (an Ed25519 chain): a key no
// derivation can consume — the wallet must refuse it, never store it.
const STELLAR_XPUB =
  'xpub6CzpMbupTF2cqWtmnPt2ZYfvyvQWwwU2PJimxZh9vWr9UcvjG3rbxGfz5eYxckWdTHjDq5yCDJtcQgzfVFSMMceBNRdwBu3PtmAtVHqR2ZM';

const ED25519_NO_XPUB = ['stellar', 'polkadot', 'near', 'aptos', 'tezos', 'algorand', 'hedera', 'cardano', 'sui'] as const;

// Lane B: Kaspa and Starknet refuse xpubs for their own reasons, not
// Ed25519 — Kaspa has no Wallet Core coin to export one with, Starknet
// keys are ground from a private key.
const NO_XPUB_REASON: Record<string, RegExp> = {
  kaspa: /no Wallet Core coin/,
  starknet: /private key/,
  provenance: /no Wallet Core coin/,
};

describe('chains-expanded wiring (Lane 80-APP)', () => {
  it('covers all 95 chains: the 22 existing plus the 73 expanded', () => {
    expect(EXPANDED_CHAINS).toHaveLength(73);
    expect(SUPPORTED_CHAINS).toHaveLength(95);
    for (const c of EXPANDED_CHAINS) {
      expect(SUPPORTED_CHAINS).toContain(c.key);
      expect(chainConfig(c.key as ChainId).displayName).toBe(c.displayName);
      expect(chainConfig(c.key as ChainId).symbol).toBe(c.symbol);
      expect(chainConfig(c.key as ChainId).evmChainId).toBe(c.evmChainId);
      expect(chainConfig(c.key as ChainId).networkId).toBe(c.networkId);
      expect(chainConfig(c.key as ChainId).assetId).toBe(c.assetId);
      expect(chainConfig(c.key as ChainId).rpcEndpoints).toEqual(c.rpcEndpoints);
    }
  });

  it('derives the probe test-vector addresses on all 73 new chains', async () => {
    const addresses = await deriveAddresses(TEST_VECTOR_MNEMONIC);
    for (const [key, expected] of Object.entries(EXPECTED)) {
      expect(addresses[key as keyof typeof addresses], key).toBe(expected);
    }
  });

  it('derives the same address at account 0 index 0 via both paths, and the probed index-1 addresses', async () => {
    const at00 = await deriveAddressesAt(TEST_VECTOR_MNEMONIC, '', 0, 0);
    const base = await deriveAddresses(TEST_VECTOR_MNEMONIC);
    expect(at00).toEqual(base);
    const at01 = await deriveAddressesAt(TEST_VECTOR_MNEMONIC, '', 0, 1);
    for (const [key, expected] of Object.entries(EXPECTED_INDEX_1)) {
      expect(at01[key as keyof typeof at01], key).toBe(expected);
    }
  });

  it('templates expand to the recorded derivation path at account 0 index 0', () => {
    for (const c of EXPANDED_CHAINS) {
      const config = chainConfig(c.key as ChainId);
      expect(config.pathFor(0, 0), c.key).toBe(c.derivationPath);
    }
  });

  it('exports an xpub for the 61 secp256k1 chains and refuses it for the 9 Ed25519 chains and the 3 no-coin chains', async () => {
    for (const c of EXPANDED_CHAINS) {
      if ((ED25519_NO_XPUB as readonly string[]).includes(c.key)) {
        await expect(
          getAccountExtendedPublicKey(TEST_VECTOR_MNEMONIC, '', c.key as ChainId, 0),
        ).rejects.toThrow(/Ed25519/);
        continue;
      }
      const noXpubReason = NO_XPUB_REASON[c.key];
      if (noXpubReason !== undefined) {
        await expect(
          getAccountExtendedPublicKey(TEST_VECTOR_MNEMONIC, '', c.key as ChainId, 0),
        ).rejects.toThrow(noXpubReason);
        continue;
      }
      const xpub = await getAccountExtendedPublicKey(
        TEST_VECTOR_MNEMONIC,
        '',
        c.key as ChainId,
        0,
      );
      expect(xpub.startsWith('xpub'), c.key).toBe(true);
    }
  });

  it('validates watch-only imports for the new chains', async () => {
    // A 0x address is an address on every 0x EVM chain.
    expect(await validateWatchOnlyImport('zksync', '0x9858EfFD232B4033E47d90003D41EC34EcaEda94')).toEqual({
      ok: true,
      kind: 'address',
    });
    // A Cosmos address validates through Wallet Core, not viem.
    expect(await validateWatchOnlyImport('cosmos', EXPECTED.cosmos!)).toEqual({
      ok: true,
      kind: 'address',
    });
    // A Ronin address keeps its ronin: prefix.
    expect(await validateWatchOnlyImport('ronin', EXPECTED.ronin!)).toEqual({
      ok: true,
      kind: 'address',
    });
    // An xpub imports as an xpub on a secp256k1 chain…
    expect(await validateWatchOnlyImport('zksync', ZKSYNC_XPUB)).toEqual({
      ok: true,
      kind: 'xpub',
    });
    // …but never on an Ed25519 chain, even though Wallet Core exports one.
    const stellar = await validateWatchOnlyImport('stellar', STELLAR_XPUB);
    expect(stellar.ok).toBe(false);
    // Lane B: Cardano validates through Wallet Core, Kaspa and Starknet
    // through their in-app validators — all three accept a plain address
    // and refuse an xpub.
    expect(await validateWatchOnlyImport('cardano', EXPECTED.cardano!)).toEqual({
      ok: true,
      kind: 'address',
    });
    expect(await validateWatchOnlyImport('kaspa', EXPECTED.kaspa!)).toEqual({
      ok: true,
      kind: 'address',
    });
    expect(await validateWatchOnlyImport('starknet', EXPECTED.starknet!)).toEqual({
      ok: true,
      kind: 'address',
    });
    // Lane E (redo2, 2026-12-09): Sui validates through Wallet Core,
    // Provenance through its in-app bech32 validator — both accept a
    // plain address and refuse an xpub.
    expect(await validateWatchOnlyImport('sui', EXPECTED.sui!)).toEqual({
      ok: true,
      kind: 'address',
    });
    expect(await validateWatchOnlyImport('provenance', EXPECTED.provenance!)).toEqual({
      ok: true,
      kind: 'address',
    });
    expect((await validateWatchOnlyImport('provenance', ZKSYNC_XPUB)).ok).toBe(false);
    expect(await validateWatchOnlyImport('provenance', 'pb1invalid')).toEqual({
      ok: false,
      reason: 'invalid-address',
      message: 'Invalid PROVENANCE address.',
    });
    expect((await validateWatchOnlyImport('kaspa', ZKSYNC_XPUB)).ok).toBe(false);
    expect((await validateWatchOnlyImport('starknet', ZKSYNC_XPUB)).ok).toBe(false);
    expect(await validateWatchOnlyImport('kaspa', 'kaspa:invalid')).toEqual({
      ok: false,
      reason: 'invalid-address',
      message: 'Invalid KASPA address.',
    });
    expect(await validateWatchOnlyImport('starknet', '0x1234')).toEqual({
      ok: false,
      reason: 'invalid-address',
      message: 'Invalid STARKNET address.',
    });
  });

  it('keeps the 0x EVM family at 64 chains and the EVM-transaction set at 65', () => {
    expect(EVM_WATCH_CHAINS).toHaveLength(64);
    expect(EVM_TX_CHAINS).toHaveLength(65);
    expect(EVM_TX_CHAINS).toContain('ronin');
    expect(EVM_WATCH_CHAINS).not.toContain('ronin');
    expect(EVM_WATCH_CHAINS).not.toContain('filecoin');
    for (const chain of EVM_WATCH_CHAINS) expect(isEvmChain(chain)).toBe(true);
    for (const chain of EVM_TX_CHAINS) expect(isEvmTxChain(chain)).toBe(true);
    expect(isEvmChain('ronin')).toBe(false);
    expect(isEvmTxChain('ronin')).toBe(true);
    expect(isEvmChain('filecoin')).toBe(false);
    expect(isEvmTxChain('filecoin')).toBe(false);
    expect(isEvmChain('cosmos')).toBe(false);
  });

  it('registers the EVM adapter for all 65 EVM-transaction chains', () => {
    registerAllAdapters();
    const registered = registeredChains();
    for (const chain of EVM_TX_CHAINS) {
      expect(registered, chain).toContain(chain);
    }
    // Iteration 30: Filecoin registers the native-balance
    // adapter (Glif WalletBalance), never the EVM adapter —
    // isEvmTxChain('filecoin') stays false above.
    expect(registered).toContain('filecoin');
    expect(registered).toContain('polkadot');
    // Iteration 31: Hedera and Hyperliquid register the
    // native-balance adapter; Cardano stays unregistered.
    expect(registered).toContain('hedera');
    expect(registered).not.toContain('cardano');
    expect(registered).toContain('hyperliquid');
    // Send invariant (iteration 30): exactly the 69 signing
    // chains may offer Send; balance-only and history-only
    // chains never do.
    expect(SIGNING_CHAINS).toHaveLength(69);
    for (const chain of ['filecoin', 'polkadot', 'aptos', 'starknet', 'cosmos', 'hedera', 'cardano', 'hyperliquid'] as const) {
      expect(SIGNING_CHAINS, chain).not.toContain(chain);
    }
    // Iteration 28: Cosmos Hub registers the LCD balance adapter.
    expect(registered).toContain('cosmos');
  });

  it('covers all 95 chains in the price maps, with a fallback for 95', () => {
    expect(Object.keys(PRICE_IDS).sort()).toEqual([...SUPPORTED_CHAINS].sort());
    expect(Object.keys(PRICE_ASSET_IDS).sort()).toEqual([...SUPPORTED_CHAINS].sort());
    for (const chain of SUPPORTED_CHAINS) {
      expect(PRICE_ASSET_IDS[chain]).toBe(chainConfig(chain).assetId);
    }
    const withFallback = SUPPORTED_CHAINS.filter(
      (chain) => priceFallbackSourcesFor(chain).length > 1,
    );
    expect(withFallback).toHaveLength(95);
    // The eight chains no other fallback covers are priced by
    // DefiLlama (price-fix, 2026-12-08; Lane E, 2026-12-09: Stable
    // and Provenance join them), named honestly. PulseChain left
    // this set in R18 (2026-12-10): its verified WPLS contract
    // gives it a DexScreener leg on top of DefiLlama.
    for (const chain of ['fraxtal', 'velas', 'telos', 'songbird', 'rootstock', 'xdc', 'stable', 'provenance'] as const) {
      expect(priceFallbackSourcesFor(chain)).toEqual(['CoinGecko', 'DefiLlama']);
    }
    expect(priceFallbackSourcesFor('pulsechain')).toEqual([
      'CoinGecko',
      'DexScreener',
      'DefiLlama',
    ]);
    // Lane E (redo2, 2026-12-09): Plasma joins the DefiLlama map on
    // top of its Coinbase leg.
    expect(priceFallbackSourcesFor('plasma')).toEqual(['CoinGecko', 'Coinbase', 'DefiLlama']);
    // Lane B (fix-deep-audit, 2026-12-09): Pharos joins the
    // DefiLlama map on top of its Coinbase leg, now that its
    // CoinGecko id is corrected to 'pharos-network' (D1).
    expect(priceFallbackSourcesFor('pharos')).toEqual(['CoinGecko', 'Coinbase', 'DefiLlama']);
    // Token-feed follow-up, 2026-12-08: Monad and ZetaChain join
    // the DefiLlama map on top of their Coinbase leg.
    expect(priceFallbackSourcesFor('monad')).toEqual(['CoinGecko', 'Coinbase', 'DefiLlama']);
    expect(priceFallbackSourcesFor('zetachain')).toEqual(['CoinGecko', 'Coinbase', 'DefiLlama']);
    // Fix-feeds (Lane A, 2026-12-08): Polygon joins the DefiLlama
    // map on top of its DexScreener WPOL leg — the WPOL leg produced
    // zero responses in 4/15 live loads, so POL read "No price".
    expect(priceFallbackSourcesFor('matic')).toEqual(['CoinGecko', 'DexScreener', 'DefiLlama', 'GeckoTerminal']);
  });

  it('covers all 95 chains in CHAIN_DECIMALS', () => {
    expect(Object.keys(CHAIN_DECIMALS).sort()).toEqual([...SUPPORTED_CHAINS].sort());
    // Spot-check the non-18-decimal chains (Trust Wallet Core registry).
    const non18: Record<string, number> = {
      cosmos: 6, osmosis: 6, xrp: 6, tezos: 6, algorand: 6, celestia: 6,
      seicosmos: 6, axelar: 6, noble: 6, juno: 6, stellar: 7, polkadot: 10,
      near: 24, aptos: 8, hedera: 8, cardano: 6, kaspa: 8, sui: 9,
      // Batch 3 (2026-12-13): HASH is 9 decimals (nhash = 1e-9
      // HASH; genesis supply 1e20 nhash = 100B HASH, probed live).
      // The earlier 6 was wrong and would have overstated balances
      // a thousandfold once the adapter landed.
      provenance: 9, hyperliquid: 8,
    };
    for (const [key, decimals] of Object.entries(non18)) {
      expect(CHAIN_DECIMALS[key as keyof typeof CHAIN_DECIMALS], key).toBe(decimals);
    }
  });

  it('has a real logo for all 73 expanded chains', () => {
    // Lane E (2026-11-24): the 28 chains without a Trust Wallet Assets
    // directory now have a bundled real mark (DefiLlama / CoinGecko /
    // Tatum), so every expanded chain resolves to a logo.
    const withIcon = EXPANDED_CHAINS.filter((c) => c.iconUrl !== null).map((c) => c.key);
    expect(withIcon).toHaveLength(73);
    for (const key of withIcon) {
      expect(chainLogoFor(key), key).toBeDefined();
    }
  });
});

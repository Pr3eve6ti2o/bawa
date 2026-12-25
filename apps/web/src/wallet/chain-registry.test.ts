import { describe, expect, it } from 'vitest';
import {
  CHAINS,
  SUPPORTED_CHAINS,
  availableFor,
  capabilitiesFor,
} from './chains';

/**
 * Registry drift guard for token discovery: every supported chain must
 * have a pinned RPC endpoint (an empty rpcEndpoints list means the chain
 * cannot fetch a balance, so its row could never be honest), and the
 * dead Polygon host must never be pinned.
 */
describe('chain registry — token discovery', () => {
  it('pins an RPC endpoint for every supported chain', () => {
    for (const chain of SUPPORTED_CHAINS) {
      expect(
        CHAINS[chain].rpcEndpoints.length,
        `${chain} must have a pinned RPC endpoint`,
      ).toBeGreaterThan(0);
      for (const endpoint of CHAINS[chain].rpcEndpoints) {
        expect(endpoint.startsWith('https://')).toBe(true);
      }
    }
  });

  it('never pins the dead polygon-rpc host', () => {
    const registryText = JSON.stringify(CHAINS);
    expect(registryText).not.toContain('polygon-rpc.publicnode.com');
    expect(CHAINS.matic.rpcEndpoints).toEqual([
      'https://polygon-bor-rpc.publicnode.com',
      'https://polygon.drpc.org',
    ]);
  });

  it('pins the live-verified RPC for each new chain', () => {
    expect(CHAINS.sol.rpcEndpoints).toEqual([
      'https://solana-rpc.publicnode.com',
      'https://solana.publicnode.com',
    ]);
    expect(CHAINS.bsc.rpcEndpoints).toEqual([
      'https://bsc-rpc.publicnode.com',
      'https://bsc-dataseed.binance.org',
      'https://bsc-dataseed1.defibit.io',
    ]);
    expect(CHAINS.arb.rpcEndpoints).toEqual([
      'https://arbitrum-rpc.publicnode.com',
      'https://arb1.arbitrum.io/rpc',
    ]);
    expect(CHAINS.op.rpcEndpoints).toEqual([
      'https://optimism-rpc.publicnode.com',
      'https://mainnet.optimism.io',
    ]);
    expect(CHAINS.base.rpcEndpoints).toEqual([
      'https://base-rpc.publicnode.com',
      'https://mainnet.base.org',
    ]);
    expect(CHAINS.avax.rpcEndpoints).toEqual([
      'https://avalanche-rpc.publicnode.com',
      'https://api.avax.network/ext/bc/C/rpc',
    ]);
    // UI/UX fixes item 14 (2026-11-23): each new chain pins two
    // independent keyless endpoints, both verified live.
    expect(CHAINS.gnosis.rpcEndpoints).toEqual([
      'https://gnosis-rpc.publicnode.com',
      'https://rpc.gnosischain.com',
    ]);
    expect(CHAINS.celo.rpcEndpoints).toEqual([
      'https://celo-rpc.publicnode.com',
      'https://forno.celo.org',
    ]);
    expect(CHAINS.linea.rpcEndpoints).toEqual([
      'https://linea-rpc.publicnode.com',
      'https://rpc.linea.build',
    ]);
    expect(CHAINS.mantle.rpcEndpoints).toEqual([
      'https://mantle-rpc.publicnode.com',
      'https://rpc.mantle.xyz',
    ]);
    expect(CHAINS.scroll.rpcEndpoints).toEqual([
      'https://scroll-rpc.publicnode.com',
      'https://rpc.scroll.io',
    ]);
    expect(CHAINS.opbnb.rpcEndpoints).toEqual([
      'https://opbnb-rpc.publicnode.com',
      'https://opbnb-mainnet-rpc.bnbchain.org',
    ]);
    expect(CHAINS.metis.rpcEndpoints).toEqual([
      'https://metis-rpc.publicnode.com',
      'https://andromeda.metis.io',
    ]);
    expect(CHAINS.aurora.rpcEndpoints).toEqual([
      'https://mainnet.aurora.dev',
      'https://aurora.drpc.org',
    ]);
    // Survey follow-through Lane 4 (2026-11-29): the Tatum free
    // gateway is a third Fantom RPC, probed live keyless
    // (eth_chainId 0xfa; eth_getLogs caps at 100 blocks). It is an
    // RPC node for the eth_getLogs supplement, NOT a history source.
    expect(CHAINS.fantom.rpcEndpoints).toEqual([
      'https://rpc.fantom.network',
      'https://rpc2.fantom.network',
      'https://fantom-mainnet.gateway.tatum.io',
    ]);
    // Lane E (redo2, 2026-12-09): each new chain pins the endpoints
    // probed live that day (eth_chainId + zero-address balance
    // agreement on the EVM pairs; GraphQL chainIdentifier for Sui;
    // /status for Provenance; info meta + allMids for Hyperliquid L1).
    expect(CHAINS.robinhood.rpcEndpoints).toEqual([
      'https://rpc.mainnet.chain.robinhood.com',
      'https://robinhood-rpc.publicnode.com',
      'https://robinhood.drpc.org',
    ]);
    expect(CHAINS.arc.rpcEndpoints).toEqual([
      'https://rpc.mainnet.arc.io',
      'https://rpc.drpc.mainnet.arc.io',
    ]);
    expect(CHAINS.plasma.rpcEndpoints).toEqual([
      'https://rpc.plasma.to',
      'https://9745.rpc.thirdweb.com',
    ]);
    expect(CHAINS.stable.rpcEndpoints).toEqual([
      'https://rpc.stable.xyz',
      'https://stable.drpc.org',
    ]);
    expect(CHAINS.pharos.rpcEndpoints).toEqual([
      'https://rpc.pharos.xyz',
      'https://pharos.drpc.org',
      'https://infra.originstake.com/pharos/evm',
    ]);
    expect(CHAINS.sui.rpcEndpoints).toEqual([
      'https://graphql.mainnet.sui.io/graphql',
      'https://fullnode.mainnet.sui.io:443',
    ]);
    expect(CHAINS.provenance.rpcEndpoints).toEqual([
      'https://rpc.provenance.io',
      'https://provenance-rpc.kleomedes.network',
    ]);
    expect(CHAINS.hyperliquid.rpcEndpoints).toEqual([
      'https://api.hyperliquid.xyz',
    ]);
    expect(CHAINS.ltc.rpcEndpoints).toEqual(['https://litecoinspace.org/api']);
    expect(CHAINS.doge.rpcEndpoints).toEqual([
      'https://sochain.com/api/v3',
      'https://api.blockcypher.com/v1/doge/main',
    ]);
  });

  it('lists all 94 chains for balance once their adapters land', () => {
    // Lane 80-APP (2026-11-24): 22 pre-existing chains + the 44 new EVM
    // chains wired to the generic EVM adapter; the 21 derive-only chains
    // (filecoin + 20 non-EVM, incl. the 3 Lane B chains) have no balance
    // adapter. Lane E (redo2, 2026-12-09): 6 more EVM chains join the
    // adapter set and 3 more chains (Sui, Provenance, Hyperliquid L1)
    // join derive-only, so 71 of 95 carry a balance. Enable-all
    // Batch 2 item 4 (2026-12-13): Sui leaves derive-only (GraphQL
    // balance + history, probed live), so 72 of 95 carry a balance.
    // Batch 3 (2026-12-13): Provenance leaves derive-only too
    // (Polkachu LCD balance + history, probed live), so 73 of 95.
    // Iteration 28 (2026-12-16): the nine Cosmos SDK chains leave
    // derive-only (Polkachu LCD native balance, probed live;
    // balance only, history stays blocked), so 82 of 95.
    // Iteration 29 (2026-12-16): XRP, Stellar, NEAR, Tezos,
    // Algorand and Kaspa leave derive-only (keyless native
    // balance, probed live; balance only), so 88 of 95.
    // Iteration 30 (2026-12-16): Filecoin and Polkadot leave
    // derive-only (keyless native balance, probed live; balance
    // only) and Aptos and Starknet gain verified balance on
    // their existing adapters, so 92 of 95.
    // Iteration 31 (2026-12-16): Hedera (mirror-node
    // account.publickey query) and Hyperliquid (spot HYPE)
    // leave derive-only, so 94 of 95. Remaining derive-only:
    // Cardano (Koios sends no CORS; keyless alternatives
    // rechecked the same day).
    const DERIVE_ONLY = new Set([
      'cardano',
    ]);
    expect(availableFor('balance')).toEqual(
      SUPPORTED_CHAINS.filter((chain) => !DERIVE_ONLY.has(chain)),
    );
  });

  it('marks balance verified for the 9 new chains with a dated live cross-check', () => {
    for (const chain of ['sol', 'bsc', 'matic', 'arb', 'op', 'base', 'avax', 'ltc', 'doge'] as const) {
      const caps = capabilitiesFor(chain);
      expect(caps.balance.status).toBe('verified');
      expect(caps.balance.evidenceLevel).toBe('mainnet-confirmed');
      expect(caps.balance.evidence).toContain('live mainnet cross-check 2026-11-22');
    }
  });

  it('marks balance verified for the 9 item-14 chains with a dated live cross-check', () => {
    for (const chain of ['gnosis', 'celo', 'linea', 'mantle', 'scroll', 'opbnb', 'metis', 'aurora', 'fantom'] as const) {
      const caps = capabilitiesFor(chain);
      expect(caps.balance.status).toBe('verified');
      expect(caps.balance.evidenceLevel).toBe('mainnet-confirmed');
      expect(caps.balance.evidence).toContain('live mainnet cross-check 2026-11-23');
    }
  });

  it('keeps fee-quote blocked for the 9 new chains (send signing verified except ltc/doge), and history blocked except sol, ltc, doge, op, avax, matic, arb, bsc and base', () => {
    for (const chain of ['sol', 'bsc', 'matic', 'arb', 'op', 'base', 'avax', 'ltc', 'doge'] as const) {
      const caps = capabilitiesFor(chain);
      for (const capability of ['fee-quote', 'post-sign-verify'] as const) {
        expect(caps[capability].status).toBe('blocked');
        expect(caps[capability].evidence).toContain('never faked');
      }
      // Error-fix 2026-12-25: unsigned-plan/local-sign follow
      // SIGNING_CHAINS (ltc/doge stay blocked).
      for (const capability of ['unsigned-plan', 'local-sign'] as const) {
        if (chain === 'ltc' || chain === 'doge') {
          expect(caps[capability].status).toBe('blocked');
          expect(caps[capability].evidence).toContain('never faked');
        } else {
          expect(caps[capability].status).toBe('verified');
        }
      }
      // Lane C, item 16 (2026-11-23): history is verified for sol/ltc/
      // doge (adapters + live mainnet cross-check 2026-11-23, second
      // source). Lane B (Finish the Product, 2026-11-23): op and avax
      // join them — Optimism via explorer.optimism.io, Avalanche via
      // Routescan, both probed live returning real transactions; matic
      // and arb join them the same day — their Blockscout hosts answer
      // a headless-Chromium fetch (curl is 403 Cloudflare). Base joined
      // them the same day too, but its Blockscout host stopped
      // answering cross-origin (probed live 2026-12-02) and no other
      // keyless source covers it — Base history was blocked since
      // fix-audit-2 Lane C (M-26), like bsc, until the payment-chain
      // allowlist lane (2026-12-04) verified keyed indexers for both:
      // NodeReal MegaNode for BSC, the Ankr Advanced API for Base
      // (live mainnet cross-check 2026-12-04, see chains.ts).
      if (
        chain === 'sol' ||
        chain === 'ltc' ||
        chain === 'doge' ||
        chain === 'op' ||
        chain === 'avax' ||
        chain === 'matic' ||
        chain === 'arb'
      ) {
        expect(caps.history.status).toBe('verified');
        expect(caps.history.evidence).toContain('live mainnet cross-check 2026-11-23');
      } else if (chain === 'bsc' || chain === 'base') {
        expect(caps.history.status).toBe('verified');
        expect(caps.history.evidence).toContain('live mainnet cross-check 2026-12-04');
      } else {
        expect(caps.history.status).toBe('blocked');
        expect(caps.history.evidence).toContain('never faked');
      }
    }
  });
});

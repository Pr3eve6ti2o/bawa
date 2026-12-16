import { createPublicClient, http } from 'viem';
import { sepolia } from 'viem/chains';
import type { ChainId } from '../../engine/boundary';
import { CHAINS, resolveRpcEndpoints } from '../chains';
import type { ChainAdapter } from './types';
import { httpFetchTransport } from './types';
import {
  DEVNET_CHAINS,
  DEVNET_CHAIN_CONFIGS,
  createDevnetBtcBroadcast,
  createDevnetEthBroadcast,
  createDevnetTonBroadcast,
  createDevnetTrxBroadcast,
} from '../devnet-endpoints';
import { createEthAdapter } from './eth';
import { createTronAdapter } from './trx';
import { createTonAdapter } from './ton';
import { createBtcAdapter } from './btc';
import { createEvmAdapter } from './evm';
import { ankrApiKey } from './ankr';
import { noderealApiKey } from './nodereal';
import { createSolanaAdapter } from './sol';
import { createLtcAdapter } from './ltc';
import { createDogeAdapter } from './doge';
import { createStarknetAdapter } from './starknet';
import { createAptosAdapter } from './apt';
import { createSuiAdapter } from './sui';
import { createProvenanceAdapter } from './provenance';
import { COSMOS_BALANCE_CHAINS, createCosmosAdapter } from './cosmos';
import {
  NATIVE_BALANCE_CHAINS,
  createNativeBalanceAdapter,
} from './native-balance';
import { EVM_TX_CHAINS } from '../../engine/watch-only-families';

/**
 * EVM history sources, wired 2026-11-23 (gap 1, Lane D). These are the
 * three non-ETH EVM chains whose hosts answer the Blockscout
 * `?module=account&action=txlist` shape with real transactions, probed
 * live from gray-pinee on 2026-11-23 against
 * 0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045 (and a second address to
 * prove the filter):
 * - Celo: https://celo.blockscout.com/api — 200, real txs.
 * - Optimism: https://explorer.optimism.io/api — 200 (the
 *   optimism.blockscout.com host 301s to explorer.optimism.io).
 * - Scroll: https://scrollscan.com/api — 200 (scroll.blockscout.com
 *   301s to scrollscan.com).
 * The other chains' history bases have since been wired in chains.ts
 * by the expansion lanes, so this table no longer lists them: it
 * survives only for the explicit source labels — 'optimism-explorer'
 * and 'scrollscan' — which the adapter would otherwise derive as plain
 * 'blockscout' from the URL (see registerAllAdapters). The URL values
 * here duplicate chains.ts by design; the labels are the override.
 * (2026-11-28: Gnosis is wired in chains.ts via gnosisscan.io,
 * keyless — the earlier 403 was plain curl; a headless-Chromium
 * fetch and an in-page fetch both return 200 with real
 * transactions, so no Gnosis line is needed here. The other Lane D
 * results stand as probed.)
 */
export const EVM_HISTORY_SOURCES: Record<
  string,
  {
    historyBaseUrl: string;
    historyExplorerBase: string;
    historySource: string;
  }
> = {
  celo: {
    historyBaseUrl: 'https://celo.blockscout.com/api',
    historyExplorerBase: 'https://celo.blockscout.com',
    historySource: 'blockscout',
  },
  op: {
    historyBaseUrl: 'https://explorer.optimism.io/api',
    historyExplorerBase: 'https://explorer.optimism.io',
    historySource: 'optimism-explorer',
  },
  scroll: {
    historyBaseUrl: 'https://scrollscan.com/api',
    historyExplorerBase: 'https://scrollscan.com',
    historySource: 'scrollscan',
  },
};

const adapters = new Map<ChainId, ChainAdapter>();

export function registerAdapter(adapter: ChainAdapter): void {
  adapters.set(adapter.chain, adapter);
}

export function getAdapter(chain: ChainId): ChainAdapter | undefined {
  return adapters.get(chain);
}

export function registeredChains(): ChainId[] {
  return [...adapters.keys()];
}

/**
 * Registers the Phase 2 mainnet adapters plus the token-discovery
 * adapters (all 65 EVM-transaction chains via the generalised EVM factory, Solana,
 * Litecoin, Dogecoin). Call once at startup. First registration wins:
 * never clobber an adapter registered earlier (e.g. a test stub, or an
 * adapter registered before lazy loading ran).
 */
export function registerAllAdapters(): void {
  // The four Phase 2 adapters, each with a lazily-resolved RPC list
  // (item 19): the owner's manager changes apply on the next call.
  if (!adapters.has('btc')) {
    registerAdapter(
      createBtcAdapter({ baseUrls: () => resolveRpcEndpoints('btc') }),
    );
  }
  if (!adapters.has('trx')) {
    registerAdapter(
      createTronAdapter({ baseUrls: () => resolveRpcEndpoints('trx') }),
    );
  }
  if (!adapters.has('ton')) {
    registerAdapter(
      createTonAdapter({ baseUrls: () => resolveRpcEndpoints('ton') }),
    );
  }
  // Ethereum: the RPC list resolves lazily from the registry + the
  // owner's overrides (item 19), so a manager change applies without
  // rebuilding the adapter.
  if (!adapters.has('eth')) {
    registerAdapter(
      createEthAdapter({ rpcUrls: () => resolveRpcEndpoints('eth') }),
    );
  }
  // EVM natives from the registry: the RPC is pinned once, in chains.ts,
  // and the adapter config is derived from it — never duplicated here.
  // The history endpoint is pinned the same way (Lane B): only chains
  // whose keyless indexer was probed live carry one.
  // Lane 80-APP: all sixty-five EVM-transaction chains (the 64 0x chains
  // plus Ronin — the adapter normalises Ronin's ronin: prefix in
  // evm.ts). Filecoin is not an adapter chain: its wallet address is
  // f1…, not 0x, so viem cannot serve it.
  // Payment-chain allowlist lane (2026-12-04): the shared Ankr
  // Advanced API token for Base history and the shared NodeReal
  // MegaNode key for BSC history, read once at startup (build-time
  // VITE_ANKR_API_KEY / VITE_NODEREAL_API_KEY, the buy-provider
  // pattern). Empty = history stays `unavailable` for that chain,
  // with the honest setup reason. Never a key value here.
  const ankrKey = ankrApiKey();
  const noderealKey = noderealApiKey();
  for (const chain of EVM_TX_CHAINS) {
    if (adapters.has(chain)) continue;
    const config = CHAINS[chain];
    const rpcUrl = config.rpcEndpoints[0];
    if (rpcUrl === undefined || config.evmChainId === null) continue;
    const history = EVM_HISTORY_SOURCES[chain];
    registerAdapter(
      createEvmAdapter(
        {
          chain,
          networkId: config.networkId,
          rpcUrl,
          evmChainId: config.evmChainId,
          chainName: config.displayName,
          nativeSymbol: config.symbol,
          // The source label names the configured RPC host: the
          // existing chains keep 'publicnode', a new chain reports
          // its primary RPC hostname (shown as "Last balance from").
          source: rpcUrl.includes('publicnode.com')
            ? 'publicnode'
            : new URL(rpcUrl).hostname,
          historyBaseUrl: config.historyBaseUrl,
          historyExplorerBase: config.historyExplorerBase,
          historyApiBase: config.historyApiBase,
          balanceExplorerBase: config.balanceExplorerBase,
          ...(history !== undefined ? history : {}),
          ...(chain === 'bsc' && noderealKey !== null
            ? { historyNodeRealApiKey: noderealKey }
            : {}),
          ...(chain === 'base' && ankrKey !== null
            ? { historyAnkrApiKey: ankrKey }
            : {}),
        },
        { rpcUrls: () => resolveRpcEndpoints(chain) },
      ),
    );
  }
  if (!adapters.has('sol')) {
    registerAdapter(
      createSolanaAdapter({ rpcUrls: () => resolveRpcEndpoints('sol') }),
    );
  }
  if (!adapters.has('ltc')) {
    registerAdapter(
      createLtcAdapter({ baseUrls: () => resolveRpcEndpoints('ltc') }),
    );
  }
  if (!adapters.has('doge')) {
    registerAdapter(createDogeAdapter());
  }
  // Payment-chain allowlist expansion (2026-12-04): Starknet history
  // over Starkscan's keyless JSON-RPC (starknet_getEvents) — probed
  // live 2026-12-04, 8/8 calls HTTP 200 with real Transfer events.
  // History only: balance / fee-quote / tx-inputs stay unavailable
  // and broadcast stays disabled in the adapter. No rpcUrls override:
  // the chain's rpcEndpoints are generic dRPC Starknet RPCs, which do
  // not serve getEvents (method unavailable, probed) — the history
  // source is the pinned Starkscan URL, the only proven keyless one.
  if (!adapters.has('starknet')) {
    registerAdapter(createStarknetAdapter());
  }
  // Payment-chain allowlist expansion, Lane B2 (2026-12-04): Aptos
  // history + balance via the Aptos Labs indexer GraphQL (keyless).
  // The indexer URL is pinned in apt.ts; the fullnode RPC list in
  // chains.ts is not used by this adapter (the fullnode cannot list
  // incoming transfers or read an FA-migrated APT balance).
  if (!adapters.has('aptos')) {
    registerAdapter(createAptosAdapter());
  }
  // Enable-all Batch 2 item 4 (2026-12-13): Sui history + balance
  // via the public Sui GraphQL endpoint (keyless, CORS *), probed
  // live 2026-12-13. Native SUI only; see sui.ts for the evidence
  // and the rate-limit handling (429 = retryable error, never an
  // empty history).
  if (!adapters.has('sui')) {
    registerAdapter(createSuiAdapter());
  }
  // Blockers+reverify Batch 3 (2026-12-13): Provenance history +
  // balance via the public Polkachu LCD (keyless, CORS *), probed
  // live 2026-12-13. Native HASH only; see provenance.ts.
  if (!adapters.has('provenance')) {
    registerAdapter(createProvenanceAdapter());
  }
  // Iteration 28 (2026-12-16): native balance for the nine
  // Cosmos SDK chains that were derive-only, via public Polkachu
  // LCD endpoints probed live the same day (node_info network id,
  // bank balances, CORS *; see cosmos.ts). Balance only:
  // history, fee-quote and tx inputs stay unavailable.
  for (const spec of COSMOS_BALANCE_CHAINS) {
    if (!adapters.has(spec.chain)) {
      registerAdapter(createCosmosAdapter(spec));
    }
  }
  // Iteration 29/30/31 (2026-12-16): native balance for XRP,
  // Stellar, NEAR, Tezos, Algorand, Kaspa, Filecoin, Polkadot,
  // Hedera and Hyperliquid via keyless public providers
  // probed live the same day (funded and unfunded accounts,
  // CORS; see native-balance.ts and docs/BALANCE-PROVIDERS.md).
  // Balance only: history, fee-quote and tx inputs stay
  // unavailable, and none of them became payable.
  for (const spec of NATIVE_BALANCE_CHAINS) {
    if (!adapters.has(spec.chain)) {
      registerAdapter(createNativeBalanceAdapter(spec));
    }
  }
}

// --- TEMPORARY devnet adapters (owner order 2026-11-22) -----------------
// A separate registry: devnet adapters never replace the mainnet ones,
// and mainnet mode never constructs one (see the mode-isolation test in
// adapters/devnet.test.ts). The same factories are reused with devnet
// overrides (endpoints, network ids, genesis/chain-id pins, explorer
// bases, testnet address forms, devnet broadcast). See
// wallet/devnet-endpoints.ts for the verified endpoints and
// docs/DECISIONS.md for the removal checklist.

const devnetAdapters = new Map<ChainId, ChainAdapter>();

export function registerDevnetAdapter(adapter: ChainAdapter): void {
  devnetAdapters.set(adapter.chain, adapter);
}

export function getDevnetAdapter(
  chain: ChainId,
): ChainAdapter | undefined {
  return devnetAdapters.get(chain);
}

export function registeredDevnetChains(): ChainId[] {
  return [...devnetAdapters.keys()];
}

/**
 * Returns the adapter for the mode: the devnet adapter when devnet is
 * on, the mainnet adapter otherwise. Callers that take a devnet option
 * use this instead of getAdapter so the two registries never mix.
 */
export function getAdapterForMode(
  chain: ChainId,
  devnet: boolean,
): ChainAdapter | undefined {
  return devnet ? getDevnetAdapter(chain) : getAdapter(chain);
}

/**
 * Registers the devnet adapters. First registration wins, like
 * the mainnet registry. The Sepolia viem client is built here so the
 * factory and the devnet broadcast share one client.
 *
 * The four original chains (BTC, ETH Sepolia, TRX, TON) keep their
 * broadcast: exception E1 covers devnet broadcast for those four
 * only. The 2026-12-08 extension chains (51 EVM testnets + Solana
 * devnet) get balances, history where the adapter serves it from the
 * testnet RPC, and receive — but NO broadcast: their EVM adapters
 * carry a throwing broadcast, the SOL adapter's broadcast is disabled
 * by construction, and broadcastSignedDevnet refuses any chain
 * outside DEVNET_BROADCAST_CHAINS. No testnet history base is wired
 * for the new chains (none verified), so their history stays
 * unavailable until a per-chain testnet indexer is verified.
 */
export function registerDevnetAdapters(): void {
  const btc = DEVNET_CHAIN_CONFIGS.btc;
  const eth = DEVNET_CHAIN_CONFIGS.eth;
  const trx = DEVNET_CHAIN_CONFIGS.trx;
  const ton = DEVNET_CHAIN_CONFIGS.ton;
  const sol = DEVNET_CHAIN_CONFIGS.sol;

  if (!eth.rpcUrl) {
    throw new Error('Sepolia RPC URL missing.');
  }
  const sepoliaClient = createPublicClient({
    chain: sepolia,
    // Lane 3B: pin the timeout explicitly (viem's default is also
    // 10 s — the ens.ts precedent). retryCount is left at viem's
    // default: this client also serves the devnet broadcast, whose
    // retry semantics stay untouched.
    transport: http(eth.rpcUrl, { timeout: 10_000 }),
  });

  const created: ChainAdapter[] = [
    createBtcAdapter({
      baseUrl: btc.apiBaseUrl,
      networkId: btc.networkId,
      genesisHash: btc.genesisHash,
      explorerBaseUrl: 'https://mempool.space/testnet4',
      acceptTestnetAddresses: true,
      broadcast: createDevnetBtcBroadcast(),
    }),
    createEthAdapter({
      client: sepoliaClient,
      rpcUrl: eth.rpcUrl,
      historyBaseUrl: eth.historyBaseUrl,
      networkId: eth.networkId,
      expectedChainId: eth.evmChainId,
      explorerBaseUrl: 'https://sepolia.etherscan.io',
      broadcast: createDevnetEthBroadcast(sepoliaClient),
    }),
    createTronAdapter({
      baseUrl: trx.apiBaseUrl,
      networkId: trx.networkId,
      explorerBaseUrl: 'https://nile.tronscan.org',
      broadcast: createDevnetTrxBroadcast(httpFetchTransport, trx.apiBaseUrl),
    }),
    createTonAdapter({
      baseUrl: ton.apiBaseUrl,
      networkId: ton.networkId,
      explorerBaseUrl: 'https://testnet.tonviewer.com',
      acceptTestnetAddresses: true,
      minCallGapMs: 1100,
      broadcast: createDevnetTonBroadcast(httpFetchTransport, ton.apiBaseUrl),
    }),
  ];

  // EVM testnets (2026-12-08 extension): the generic EVM adapter
  // pointed at each chain's verified testnet RPC. Balances come from
  // the testnet RPC; history is NOT wired (no testnet indexer
  // verified — the adapter reports it unavailable, never mainnet
  // history); broadcast is a throwing stub (E1 covers the four
  // original chains only — see DEVNET_BROADCAST_CHAINS).
  for (const chain of DEVNET_CHAINS) {
    if (
      chain === 'btc' ||
      chain === 'eth' ||
      chain === 'trx' ||
      chain === 'ton' ||
      chain === 'sol'
    ) {
      continue;
    }
    const config = DEVNET_CHAIN_CONFIGS[chain];
    if (config.rpcUrl === undefined || config.evmChainId === undefined) {
      throw new Error(`Devnet configuration incomplete for chain: ${chain}.`);
    }
    const rpcUrls = [
      config.rpcUrl,
      ...(config.fallbackRpcUrl !== undefined
        ? [config.fallbackRpcUrl]
        : []),
    ];
    created.push(
      createEvmAdapter(
        {
          chain,
          networkId: config.networkId,
          rpcUrl: config.rpcUrl,
          evmChainId: config.evmChainId,
          chainName: config.displayName,
          nativeSymbol: config.symbol,
          source: config.rpcUrl.includes('publicnode.com')
            ? 'publicnode'
            : new URL(config.rpcUrl).hostname,
          // No historyBaseUrl: no testnet indexer verified. The
          // adapter reports history unavailable for these chains.
        },
        {
          rpcUrls,
          broadcast: async (): Promise<never> => {
            throw new Error(
              'Broadcast is not enabled for this test network: ' +
                'exception E1 covers devnet broadcast for Bitcoin, ' +
                'Ethereum Sepolia, TRON Nile and TON testnet only.',
            );
          },
        },
      ),
    );
  }

  // Solana devnet: the mainnet adapter pointed at the devnet RPC,
  // with the devnet genesis hash pinned (the mainnet pin would refuse
  // it) and devnet explorer links. Broadcast stays disabled — the
  // adapter's broadcast is a disabled stub by construction.
  if (sol.genesisHash === undefined) {
    throw new Error('Solana devnet genesis hash missing.');
  }
  created.push(
    createSolanaAdapter({
      baseUrl: sol.apiBaseUrl,
      rpcUrls: [sol.apiBaseUrl],
      networkId: sol.networkId,
      expectedGenesisHash: sol.genesisHash,
      explorerBaseUrl: 'https://explorer.solana.com',
    }),
  );

  for (const adapter of created) {
    if (!devnetAdapters.has(adapter.chain)) {
      registerDevnetAdapter(adapter);
    }
  }
}

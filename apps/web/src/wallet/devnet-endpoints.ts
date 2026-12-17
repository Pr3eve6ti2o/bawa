/**
 * TEMPORARY devnet endpoints (owner order 2026-11-22). The four adapter
 * chains pointed at their public test networks, verified live on
 * 2026-11-22:
 * - BTC testnet4: mempool.space/testnet4 tip 162786, genesis
 *   00000000da84f2bafbbc53dee25a72ae507ff4914b867c565be350b0da8bf043
 *   (testnet3 is deprecated in Bitcoin Core >= 28; its coins are scarce).
 * - ETH Sepolia: ethereum-sepolia-rpc.publicnode.com reports chain
 *   0xaa36a7 (11155111); history via eth-sepolia.blockscout.com.
 * - TRX Nile: nile.trongrid.io live at block 72,938,490; keyless
 *   fallback https://api.nileex.io (also live at the same block).
 * - TON testnet: testnet.toncenter.com masterchain seqno 99,646,762.
 *
 * Re-checked live 2026-12-02 (fix-audit-3 Lane G): BTC testnet4 tip
 * 164437; ETH Sepolia still 0xaa36a7; TRX Nile block 73,226,930;
 * TON testnet masterchain seqno 101,791,198. All four still live.
 *
 * Extended 2026-12-08 (owner order: devnet showed 4 chains only — add
 * all of them): 51 more EVM chains + Solana devnet, each verified live
 * from mild-elm on 2026-12-08 (eth_chainId must equal the testnet chain
 * id, plus a fresh block number; Solana getHealth + slot). That check
 * was not enough for World Chain: its dRPC endpoint passed it yet
 * refuses eth_getBalance (-32601), failing one balance on every pass
 * — see the worldchain entry and Bug Hunt 2 (2026-12-08); the RPC
 * probe (wallet/rpc-probe.ts) now gates EVM endpoints on a balance
 * read too, so a balance-dead endpoint can no longer pass as live.
 * The new chains carry a testnet RPC (+ a verified fallback where one answers)
 * and a testnet explorer, but NO testnet history base — history stays
 * unavailable for them until a per-chain testnet indexer is verified —
 * and NO broadcast: devnet broadcast stays covered by exception E1
 * (CONSTRAINTS.md:69, expires 2027-02-20) for the original four only
 * (see DEVNET_BROADCAST_CHAINS). Chains with no verified keyless
 * testnet RPC are NOT here: Scroll (key-gated), Fantom (testnet
 * retired), Arbitrum Nova (no testnet exists), Velas / Boba / Taiko /
 * BOB / ZetaChain (no answering keyless RPC from this egress),
 * Filecoin (no adapter — f1 address, viem cannot serve it), and the
 * 21 derive-only chains (no adapter at all). See the programme report
 * (bawa-devnet-chains/REPORT.md) and TESTNETS.md for the full table.
 *
 * This file lives OUTSIDE the generated block in chains.ts — the
 * generator (`node scripts/generate-chains.mjs --check`) never sees
 * it, and the mainnet registry (CHAINS / MAINNET_NETWORK_IDS) is
 * untouched. Devnet is TEMPORARY: see docs/DECISIONS.md for the
 * removal checklist.
 */

import type { ChainId } from '../engine/boundary';
import { isRecord, readBoundedBodyText } from './guards';
import { base64ToHex } from './adapters/ton';
import { fetchWithTimeout } from './adapters/types';
import type {
  BroadcastResult,
  FetchTransport,
} from './adapters/types';

type DevnetChainId =
  | 'btc'
  | 'eth'
  | 'trx'
  | 'ton'
  | 'bsc'
  | 'matic'
  | 'arb'
  | 'op'
  | 'base'
  | 'avax'
  | 'gnosis'
  | 'celo'
  | 'linea'
  | 'mantle'
  | 'opbnb'
  | 'metis'
  | 'aurora'
  | 'zksync'
  | 'cronos'
  | 'kava'
  | 'zora'
  | 'mode'
  | 'fraxtal'
  | 'berachain'
  | 'sei'
  | 'worldchain'
  | 'manta'
  | 'unichain'
  | 'ink'
  | 'abstract'
  | 'soneium'
  | 'apechain'
  | 'sonic'
  | 'hyperevm'
  | 'monad'
  | 'ronin'
  | 'immutable'
  | 'fuse'
  | 'syscoin'
  | 'theta'
  | 'iotex'
  | 'xlayer'
  | 'astar'
  | 'telos'
  | 'conflux'
  | 'core'
  | 'songbird'
  | 'rootstock'
  | 'pulsechain'
  | 'xdc'
  | 'chiliz'
  | 'etc'
  | 'flare'
  | 'hemi'
  | 'flowevm'
  | 'sol';

interface DevnetChainConfig {
  id: DevnetChainId;
  displayName: string;
  /** Short devnet name shown in the UI (e.g. 'Bitcoin testnet4'). */
  devnetName: string;
  symbol: string;
  /** CAIP-2-style network identifier; never a mainnet id. */
  networkId: string;
  /** Read API base URL (balances, history, UTXOs, seqno). */
  apiBaseUrl: string;
  /** RPC URL for EVM chains (Sepolia only). */
  rpcUrl?: string;
  /** Keyless fallback RPC URL (EVM testnets only, verified live). */
  fallbackRpcUrl?: string;
  /** Blockscout-style history API base (Sepolia only — new testnet chains carry none until a testnet indexer is verified). */
  historyBaseUrl?: string;
  /** EVM chain id (testnet chain id for EVM chains). */
  evmChainId?: number;
  /** Genesis hash for the identity check (BTC testnet4, Solana devnet). */
  genesisHash?: string;
  /** Keyless fallback read API (Nile only). */
  fallbackApiBaseUrl?: string;
  /** Transaction explorer URL prefix; the hash is appended. */
  explorerTxUrl: string;
}

export const DEVNET_CHAIN_CONFIGS: Record<DevnetChainId, DevnetChainConfig> = {
  btc: {
    id: 'btc',
    displayName: 'Bitcoin',
    devnetName: 'Bitcoin testnet4',
    symbol: 'BTC',
    networkId:
      'bip122:00000000da84f2bafbbc53dee25a72ae507ff4914b867c565be350b0da8bf043',
    apiBaseUrl: 'https://mempool.space/testnet4/api',
    genesisHash:
      '00000000da84f2bafbbc53dee25a72ae507ff4914b867c565be350b0da8bf043',
    explorerTxUrl: 'https://mempool.space/testnet4/tx/',
  },
  eth: {
    id: 'eth',
    displayName: 'Ethereum',
    devnetName: 'Ethereum Sepolia',
    symbol: 'ETH',
    networkId: 'eip155:11155111',
    apiBaseUrl: 'https://ethereum-sepolia-rpc.publicnode.com',
    rpcUrl: 'https://ethereum-sepolia-rpc.publicnode.com',
    historyBaseUrl: 'https://eth-sepolia.blockscout.com/api',
    evmChainId: 11155111,
    explorerTxUrl: 'https://sepolia.etherscan.io/tx/',
  },
  trx: {
    id: 'trx',
    displayName: 'TRON',
    devnetName: 'TRON Nile',
    symbol: 'TRX',
    // Bawa-internal id: TRON exposes no on-chain chain id and CAIP-2
    // registers no Nile network; it only has to never equal mainnet.
    networkId: 'tron:nile',
    apiBaseUrl: 'https://nile.trongrid.io',
    fallbackApiBaseUrl: 'https://api.nileex.io',
    explorerTxUrl: 'https://nile.tronscan.org/#/transaction/',
  },
  ton: {
    id: 'ton',
    displayName: 'TON',
    devnetName: 'TON testnet',
    symbol: 'TON',
    // TON network ids: mainnet -239, testnet -3.
    networkId: 'ton:-3',
    apiBaseUrl: 'https://testnet.toncenter.com/api/v2/jsonRPC',
    explorerTxUrl: 'https://testnet.tonviewer.com/transaction/',
  },
  bsc: {
    id: 'bsc',
    displayName: 'BNB Smart Chain',
    devnetName: 'BNB Smart Chain testnet',
    symbol: 'BNB',
    networkId: 'eip155:97',
    apiBaseUrl: 'https://bsc-testnet-rpc.publicnode.com',
    rpcUrl: 'https://bsc-testnet-rpc.publicnode.com',
    fallbackRpcUrl: 'https://data-seed-prebsc-1-s1.bnbchain.org:8545',
    evmChainId: 97,
    explorerTxUrl: 'https://testnet.bscscan.com/tx/',
  },
  matic: {
    id: 'matic',
    displayName: 'Polygon',
    devnetName: 'Polygon Amoy',
    symbol: 'POL',
    networkId: 'eip155:80002',
    apiBaseUrl: 'https://polygon-amoy-bor-rpc.publicnode.com',
    rpcUrl: 'https://polygon-amoy-bor-rpc.publicnode.com',
    fallbackRpcUrl: 'https://polygon-amoy.drpc.org',
    evmChainId: 80002,
    explorerTxUrl: 'https://amoy.polygonscan.com/tx/',
  },
  arb: {
    id: 'arb',
    displayName: 'Arbitrum One',
    devnetName: 'Arbitrum Sepolia',
    symbol: 'ETH',
    networkId: 'eip155:421614',
    apiBaseUrl: 'https://arbitrum-sepolia-rpc.publicnode.com',
    rpcUrl: 'https://arbitrum-sepolia-rpc.publicnode.com',
    fallbackRpcUrl: 'https://sepolia-rollup.arbitrum.io/rpc',
    evmChainId: 421614,
    explorerTxUrl: 'https://sepolia.arbiscan.io/tx/',
  },
  op: {
    id: 'op',
    displayName: 'OP Mainnet',
    devnetName: 'Optimism Sepolia',
    symbol: 'ETH',
    networkId: 'eip155:11155420',
    apiBaseUrl: 'https://optimism-sepolia-rpc.publicnode.com',
    rpcUrl: 'https://optimism-sepolia-rpc.publicnode.com',
    fallbackRpcUrl: 'https://sepolia.optimism.io',
    evmChainId: 11155420,
    explorerTxUrl: 'https://sepolia-optimism.etherscan.io/tx/',
  },
  base: {
    id: 'base',
    displayName: 'Base',
    devnetName: 'Base Sepolia',
    symbol: 'ETH',
    networkId: 'eip155:84532',
    apiBaseUrl: 'https://base-sepolia-rpc.publicnode.com',
    rpcUrl: 'https://base-sepolia-rpc.publicnode.com',
    fallbackRpcUrl: 'https://sepolia.base.org',
    evmChainId: 84532,
    explorerTxUrl: 'https://sepolia.basescan.org/tx/',
  },
  avax: {
    id: 'avax',
    displayName: 'Avalanche C-Chain',
    devnetName: 'Avalanche Fuji',
    symbol: 'AVAX',
    networkId: 'eip155:43113',
    apiBaseUrl: 'https://api.avax-test.network/ext/bc/C/rpc',
    rpcUrl: 'https://api.avax-test.network/ext/bc/C/rpc',
    evmChainId: 43113,
    explorerTxUrl: 'https://testnet.snowtrace.io/tx/',
  },
  gnosis: {
    id: 'gnosis',
    displayName: 'Gnosis',
    devnetName: 'Gnosis Chiado',
    symbol: 'XDAI',
    networkId: 'eip155:10200',
    apiBaseUrl: 'https://gnosis-chiado-rpc.publicnode.com',
    rpcUrl: 'https://gnosis-chiado-rpc.publicnode.com',
    fallbackRpcUrl: 'https://rpc.chiadochain.net',
    evmChainId: 10200,
    explorerTxUrl: 'https://blockscout.chiadochain.net/tx/',
  },
  celo: {
    id: 'celo',
    displayName: 'Celo',
    devnetName: 'Celo Sepolia',
    symbol: 'CELO',
    networkId: 'eip155:11142220',
    apiBaseUrl: 'https://forno.celo-sepolia.celo-testnet.org',
    rpcUrl: 'https://forno.celo-sepolia.celo-testnet.org',
    evmChainId: 11142220,
    explorerTxUrl: 'https://celo-sepolia.blockscout.com/tx/',
  },
  linea: {
    id: 'linea',
    displayName: 'Linea',
    devnetName: 'Linea Sepolia',
    symbol: 'ETH',
    networkId: 'eip155:59141',
    apiBaseUrl: 'https://linea-sepolia-rpc.publicnode.com',
    rpcUrl: 'https://linea-sepolia-rpc.publicnode.com',
    fallbackRpcUrl: 'https://rpc.sepolia.linea.build',
    evmChainId: 59141,
    explorerTxUrl: 'https://sepolia.lineascan.build/tx/',
  },
  mantle: {
    id: 'mantle',
    displayName: 'Mantle',
    devnetName: 'Mantle Sepolia',
    symbol: 'MNT',
    networkId: 'eip155:5003',
    apiBaseUrl: 'https://rpc.sepolia.mantle.xyz',
    rpcUrl: 'https://rpc.sepolia.mantle.xyz',
    evmChainId: 5003,
    explorerTxUrl: 'https://sepolia.mantlescan.xyz/tx/',
  },
  opbnb: {
    id: 'opbnb',
    displayName: 'opBNB',
    devnetName: 'opBNB testnet',
    symbol: 'BNB',
    networkId: 'eip155:5611',
    apiBaseUrl: 'https://opbnb-testnet-rpc.publicnode.com',
    rpcUrl: 'https://opbnb-testnet-rpc.publicnode.com',
    fallbackRpcUrl: 'https://opbnb-testnet-rpc.bnbchain.org',
    evmChainId: 5611,
    explorerTxUrl: 'https://testnet.opbnbscan.com/tx/',
  },
  metis: {
    id: 'metis',
    displayName: 'Metis',
    devnetName: 'Metis Sepolia',
    symbol: 'METIS',
    networkId: 'eip155:59902',
    apiBaseUrl: 'https://metis-sepolia-rpc.publicnode.com',
    rpcUrl: 'https://metis-sepolia-rpc.publicnode.com',
    evmChainId: 59902,
    explorerTxUrl: 'https://sepolia-explorer.metis.io/tx/',
  },
  aurora: {
    id: 'aurora',
    displayName: 'Aurora',
    devnetName: 'Aurora testnet',
    symbol: 'ETH',
    networkId: 'eip155:1313161555',
    apiBaseUrl: 'https://testnet.aurora.dev',
    rpcUrl: 'https://testnet.aurora.dev',
    evmChainId: 1313161555,
    explorerTxUrl: 'https://testnet.aurorascan.dev/tx/',
  },
  zksync: {
    id: 'zksync',
    displayName: 'ZKsync Era',
    devnetName: 'zkSync Sepolia',
    symbol: 'ETH',
    networkId: 'eip155:300',
    apiBaseUrl: 'https://sepolia.era.zksync.dev',
    rpcUrl: 'https://sepolia.era.zksync.dev',
    evmChainId: 300,
    explorerTxUrl: 'https://sepolia.explorer.zksync.io/tx/',
  },
  cronos: {
    id: 'cronos',
    displayName: 'Cronos',
    devnetName: 'Cronos testnet',
    symbol: 'CRO',
    networkId: 'eip155:338',
    apiBaseUrl: 'https://evm-t3.cronos.org',
    rpcUrl: 'https://evm-t3.cronos.org',
    evmChainId: 338,
    explorerTxUrl: 'https://testnet.cronoscan.com/tx/',
  },
  kava: {
    id: 'kava',
    displayName: 'Kava',
    devnetName: 'Kava testnet',
    symbol: 'KAVA',
    networkId: 'eip155:2221',
    apiBaseUrl: 'https://evm.testnet.kava.io',
    rpcUrl: 'https://evm.testnet.kava.io',
    evmChainId: 2221,
    explorerTxUrl: 'https://testnet.mintscan.io/kava',
  },
  zora: {
    id: 'zora',
    displayName: 'Zora',
    devnetName: 'Zora Sepolia',
    symbol: 'ETH',
    networkId: 'eip155:999999999',
    apiBaseUrl: 'https://sepolia.rpc.zora.energy',
    rpcUrl: 'https://sepolia.rpc.zora.energy',
    evmChainId: 999999999,
    explorerTxUrl: 'https://sepolia.explorer.zora.energy/tx/',
  },
  mode: {
    id: 'mode',
    displayName: 'Mode',
    devnetName: 'Mode Sepolia',
    symbol: 'ETH',
    networkId: 'eip155:919',
    apiBaseUrl: 'https://sepolia.mode.network',
    rpcUrl: 'https://sepolia.mode.network',
    evmChainId: 919,
    explorerTxUrl: 'https://sepolia.explorer.mode.network/tx/',
  },
  fraxtal: {
    id: 'fraxtal',
    displayName: 'Fraxtal',
    devnetName: 'Fraxtal Hoodi testnet',
    symbol: 'frxETH',
    networkId: 'eip155:2523',
    apiBaseUrl: 'https://rpc.testnet.frax.com',
    rpcUrl: 'https://rpc.testnet.frax.com',
    evmChainId: 2523,
    explorerTxUrl: 'https://hoodi.fraxscan.com/tx/',
  },
  berachain: {
    id: 'berachain',
    displayName: 'Berachain',
    devnetName: 'Berachain Bepolia',
    symbol: 'BERA',
    networkId: 'eip155:80069',
    apiBaseUrl: 'https://bepolia.rpc.berachain.com',
    rpcUrl: 'https://bepolia.rpc.berachain.com',
    evmChainId: 80069,
    explorerTxUrl: 'https://bepolia.berascan.com/tx/',
  },
  sei: {
    id: 'sei',
    displayName: 'Sei',
    devnetName: 'Sei Atlantic-2 (EVM)',
    symbol: 'SEI',
    networkId: 'eip155:1328',
    apiBaseUrl: 'https://evm-rpc-testnet.sei-apis.com',
    rpcUrl: 'https://evm-rpc-testnet.sei-apis.com',
    evmChainId: 1328,
    explorerTxUrl: 'https://testnet.seistream.app/tx/',
  },
  // Bug Hunt 2 (2026-12-08): the dRPC Sepolia endpoint answered
  // eth_chainId (0x12c1) and a fresh block, so the 2026-12-08
  // verification passed it — but it does NOT serve eth_getBalance
  // (-32601 "the method eth_getBalance does not exist/is not
  // available", HTTP 400 from a browser), so every balance pass
  // failed this one leg and Assets reported "1 balance failed" on
  // every refresh. Replaced with Thirdweb's keyless Sepolia RPC,
  // verified live from mild-elm the same day (eth_chainId 0x12c1,
  // eth_getBalance 0x0 in ~0.6 s, fresh eth_blockNumber). The dRPC
  // URL is NOT kept as a fallback: a fallback that cannot serve
  // balances would only burn a failed attempt after the primary.
  worldchain: {
    id: 'worldchain',
    displayName: 'World Chain',
    devnetName: 'World Chain Sepolia',
    symbol: 'ETH',
    networkId: 'eip155:4801',
    apiBaseUrl: 'https://worldchain-sepolia.drpc.org',
    rpcUrl: 'https://4801.rpc.thirdweb.com',
    evmChainId: 4801,
    explorerTxUrl: 'https://sepolia.worldscan.org/tx/',
  },
  manta: {
    id: 'manta',
    displayName: 'Manta Pacific',
    devnetName: 'Manta Pacific Sepolia',
    symbol: 'ETH',
    networkId: 'eip155:3441006',
    apiBaseUrl: 'https://pacific-rpc.sepolia-testnet.manta.network/http',
    rpcUrl: 'https://pacific-rpc.sepolia-testnet.manta.network/http',
    fallbackRpcUrl: 'https://manta-pacific-sepolia.drpc.org',
    evmChainId: 3441006,
    explorerTxUrl: 'https://pacific-explorer.sepolia-testnet.manta.network/tx/',
  },
  unichain: {
    id: 'unichain',
    displayName: 'Unichain',
    devnetName: 'Unichain Sepolia',
    symbol: 'ETH',
    networkId: 'eip155:1301',
    apiBaseUrl: 'https://unichain-sepolia-rpc.publicnode.com',
    rpcUrl: 'https://unichain-sepolia-rpc.publicnode.com',
    fallbackRpcUrl: 'https://sepolia.unichain.org',
    evmChainId: 1301,
    explorerTxUrl: 'https://sepolia.uniscan.xyz/tx/',
  },
  ink: {
    id: 'ink',
    displayName: 'Ink',
    devnetName: 'Ink Sepolia',
    symbol: 'ETH',
    networkId: 'eip155:763373',
    apiBaseUrl: 'https://rpc-gel-sepolia.inkonchain.com',
    rpcUrl: 'https://rpc-gel-sepolia.inkonchain.com',
    evmChainId: 763373,
    explorerTxUrl: 'https://explorer-sepolia.inkonchain.com/tx/',
  },
  abstract: {
    id: 'abstract',
    displayName: 'Abstract',
    devnetName: 'Abstract Sepolia',
    symbol: 'ETH',
    networkId: 'eip155:11124',
    apiBaseUrl: 'https://api.testnet.abs.xyz',
    rpcUrl: 'https://api.testnet.abs.xyz',
    evmChainId: 11124,
    explorerTxUrl: 'https://sepolia.abscan.org/tx/',
  },
  soneium: {
    id: 'soneium',
    displayName: 'Soneium',
    devnetName: 'Soneium Minato',
    symbol: 'ETH',
    networkId: 'eip155:1946',
    apiBaseUrl: 'https://rpc.minato.soneium.org',
    rpcUrl: 'https://rpc.minato.soneium.org',
    evmChainId: 1946,
    explorerTxUrl: 'https://soneium-minato.blockscout.com/tx/',
  },
  apechain: {
    id: 'apechain',
    displayName: 'ApeChain',
    devnetName: 'ApeChain Curtis',
    symbol: 'APE',
    networkId: 'eip155:33111',
    apiBaseUrl: 'https://curtis.rpc.caldera.xyz/http',
    rpcUrl: 'https://curtis.rpc.caldera.xyz/http',
    evmChainId: 33111,
    explorerTxUrl: 'https://curtis.explorer.caldera.xyz/tx/',
  },
  sonic: {
    id: 'sonic',
    displayName: 'Sonic',
    devnetName: 'Sonic Testnet',
    symbol: 'S',
    networkId: 'eip155:14601',
    apiBaseUrl: 'https://rpc.testnet.soniclabs.com',
    rpcUrl: 'https://rpc.testnet.soniclabs.com',
    evmChainId: 14601,
    explorerTxUrl: 'https://testnet.sonicscan.org/tx/',
  },
  hyperevm: {
    id: 'hyperevm',
    displayName: 'HyperEVM',
    devnetName: 'HyperEVM testnet',
    symbol: 'HYPE',
    networkId: 'eip155:998',
    apiBaseUrl: 'https://rpc.hyperliquid-testnet.xyz/evm',
    rpcUrl: 'https://rpc.hyperliquid-testnet.xyz/evm',
    evmChainId: 998,
    explorerTxUrl: 'https://testnet.hyperliquidscan.com/tx/',
  },
  monad: {
    id: 'monad',
    displayName: 'Monad',
    devnetName: 'Monad testnet',
    symbol: 'MON',
    networkId: 'eip155:10143',
    apiBaseUrl: 'https://testnet-rpc.monad.xyz',
    rpcUrl: 'https://testnet-rpc.monad.xyz',
    fallbackRpcUrl: 'https://monad-testnet.drpc.org',
    evmChainId: 10143,
    explorerTxUrl: 'https://testnet.monadexplorer.com/tx/',
  },
  ronin: {
    id: 'ronin',
    displayName: 'Ronin',
    devnetName: 'Ronin Saigon',
    symbol: 'RON',
    networkId: 'eip155:202601',
    apiBaseUrl: 'https://saigon-testnet.roninchain.com/rpc',
    rpcUrl: 'https://saigon-testnet.roninchain.com/rpc',
    evmChainId: 202601,
    explorerTxUrl: 'https://saigon-explorer.roninchain.com/tx/',
  },
  immutable: {
    id: 'immutable',
    displayName: 'Immutable zkEVM',
    devnetName: 'Immutable zkEVM testnet',
    symbol: 'IMX',
    networkId: 'eip155:13473',
    apiBaseUrl: 'https://rpc.testnet.immutable.com',
    rpcUrl: 'https://rpc.testnet.immutable.com',
    evmChainId: 13473,
    explorerTxUrl: 'https://explorer.testnet.immutable.com/tx/',
  },
  fuse: {
    id: 'fuse',
    displayName: 'Fuse',
    devnetName: 'Fuse Spark',
    symbol: 'FUSE',
    networkId: 'eip155:123',
    apiBaseUrl: 'https://rpc.fusespark.io',
    rpcUrl: 'https://rpc.fusespark.io',
    evmChainId: 123,
    explorerTxUrl: 'https://explorer.fusespark.io/tx/',
  },
  syscoin: {
    id: 'syscoin',
    displayName: 'Syscoin',
    devnetName: 'Syscoin Tanenbaum',
    symbol: 'SYS',
    networkId: 'eip155:5700',
    apiBaseUrl: 'https://rpc.tanenbaum.io',
    rpcUrl: 'https://rpc.tanenbaum.io',
    evmChainId: 5700,
    explorerTxUrl: 'https://tanenbaum.io/tx/',
  },
  theta: {
    id: 'theta',
    displayName: 'Theta',
    devnetName: 'Theta testnet',
    symbol: 'TFUEL',
    networkId: 'eip155:365',
    apiBaseUrl: 'https://eth-rpc-api-testnet.thetatoken.org/rpc',
    rpcUrl: 'https://eth-rpc-api-testnet.thetatoken.org/rpc',
    evmChainId: 365,
    explorerTxUrl: 'https://testnet-explorer.thetatoken.org/tx/',
  },
  iotex: {
    id: 'iotex',
    displayName: 'IoTeX',
    devnetName: 'IoTeX testnet',
    symbol: 'IOTX',
    networkId: 'eip155:4690',
    apiBaseUrl: 'https://babel-api.testnet.iotex.io',
    rpcUrl: 'https://babel-api.testnet.iotex.io',
    evmChainId: 4690,
    explorerTxUrl: 'https://testnet.iotexscan.io/tx/',
  },
  xlayer: {
    id: 'xlayer',
    displayName: 'X Layer',
    devnetName: 'X Layer testnet',
    symbol: 'OKB',
    networkId: 'eip155:1952',
    apiBaseUrl: 'https://testrpc.xlayer.tech',
    rpcUrl: 'https://testrpc.xlayer.tech',
    evmChainId: 1952,
    explorerTxUrl: 'https://www.oklink.com/xlayer-test/tx/',
  },
  astar: {
    id: 'astar',
    displayName: 'Astar',
    devnetName: 'Astar Shibuya',
    symbol: 'ASTR',
    networkId: 'eip155:81',
    apiBaseUrl: 'https://evm.shibuya.astar.network',
    rpcUrl: 'https://evm.shibuya.astar.network',
    evmChainId: 81,
    explorerTxUrl: 'https://shibuya.subscan.io/',
  },
  telos: {
    id: 'telos',
    displayName: 'Telos',
    devnetName: 'Telos testnet',
    symbol: 'TLOS',
    networkId: 'eip155:41',
    apiBaseUrl: 'https://rpc.testnet.telos.net',
    rpcUrl: 'https://rpc.testnet.telos.net',
    evmChainId: 41,
    explorerTxUrl: 'https://testnet.teloscan.io/tx/',
  },
  conflux: {
    id: 'conflux',
    displayName: 'Conflux eSpace',
    devnetName: 'Conflux eSpace testnet',
    symbol: 'CFX',
    networkId: 'eip155:71',
    apiBaseUrl: 'https://evmtestnet.confluxrpc.com',
    rpcUrl: 'https://evmtestnet.confluxrpc.com',
    evmChainId: 71,
    explorerTxUrl: 'https://testnet.confluxscan.io/tx/',
  },
  core: {
    id: 'core',
    displayName: 'Core',
    devnetName: 'Core testnet',
    symbol: 'CORE',
    networkId: 'eip155:1114',
    apiBaseUrl: 'https://core-testnet.drpc.org',
    rpcUrl: 'https://core-testnet.drpc.org',
    evmChainId: 1114,
    explorerTxUrl: 'https://scan.test.btcs.network/tx/',
  },
  songbird: {
    id: 'songbird',
    displayName: 'Songbird',
    devnetName: 'Songbird Coston',
    symbol: 'SGB',
    networkId: 'eip155:16',
    apiBaseUrl: 'https://coston-api.flare.network/ext/C/rpc',
    rpcUrl: 'https://coston-api.flare.network/ext/C/rpc',
    evmChainId: 16,
    explorerTxUrl: 'https://coston-explorer.flare.network/tx/',
  },
  rootstock: {
    id: 'rootstock',
    displayName: 'Rootstock',
    devnetName: 'Rootstock testnet',
    symbol: 'RBTC',
    networkId: 'eip155:31',
    apiBaseUrl: 'https://public-node.testnet.rsk.co',
    rpcUrl: 'https://public-node.testnet.rsk.co',
    evmChainId: 31,
    explorerTxUrl: 'https://explorer.testnet.rootstock.io/tx/',
  },
  pulsechain: {
    id: 'pulsechain',
    displayName: 'PulseChain',
    devnetName: 'PulseChain testnet v4',
    symbol: 'PLS',
    networkId: 'eip155:943',
    apiBaseUrl: 'https://rpc.v4.testnet.pulsechain.com',
    rpcUrl: 'https://rpc.v4.testnet.pulsechain.com',
    evmChainId: 943,
    explorerTxUrl: 'https://scan.v4.testnet.pulsechain.com/tx/',
  },
  xdc: {
    id: 'xdc',
    displayName: 'XDC Network',
    devnetName: 'XDC Apothem',
    symbol: 'XDC',
    networkId: 'eip155:51',
    apiBaseUrl: 'https://rpc.apothem.network',
    rpcUrl: 'https://rpc.apothem.network',
    evmChainId: 51,
    explorerTxUrl: 'https://apothem.blocksscan.io/tx/',
  },
  chiliz: {
    id: 'chiliz',
    displayName: 'Chiliz',
    devnetName: 'Chiliz Spicy',
    symbol: 'CHZ',
    networkId: 'eip155:88882',
    apiBaseUrl: 'https://spicy-rpc.chiliz.com',
    rpcUrl: 'https://spicy-rpc.chiliz.com',
    evmChainId: 88882,
    explorerTxUrl: 'https://spicy-explorer.chiliz.com/tx/',
  },
  etc: {
    id: 'etc',
    displayName: 'Ethereum Classic',
    devnetName: 'Ethereum Classic Mordor',
    symbol: 'ETC',
    networkId: 'eip155:63',
    apiBaseUrl: 'https://rpc.mordor.etccooperative.org',
    rpcUrl: 'https://rpc.mordor.etccooperative.org',
    evmChainId: 63,
    explorerTxUrl: 'https://mordor.etcexplorer.io/tx/',
  },
  flare: {
    id: 'flare',
    displayName: 'Flare',
    devnetName: 'Flare Coston2',
    symbol: 'FLR',
    networkId: 'eip155:114',
    apiBaseUrl: 'https://coston2-api.flare.network/ext/C/rpc',
    rpcUrl: 'https://coston2-api.flare.network/ext/C/rpc',
    evmChainId: 114,
    explorerTxUrl: 'https://coston2-explorer.flare.network/tx/',
  },
  hemi: {
    id: 'hemi',
    displayName: 'Hemi',
    devnetName: 'Hemi Sepolia',
    symbol: 'ETH',
    networkId: 'eip155:743111',
    apiBaseUrl: 'https://testnet.rpc.hemi.network/rpc',
    rpcUrl: 'https://testnet.rpc.hemi.network/rpc',
    evmChainId: 743111,
    explorerTxUrl: 'https://testnet.explorer.hemi.xyz/tx/',
  },
  flowevm: {
    id: 'flowevm',
    displayName: 'Flow EVM',
    devnetName: 'Flow EVM testnet',
    symbol: 'FLOW',
    networkId: 'eip155:545',
    apiBaseUrl: 'https://testnet.evm.nodes.onflow.org',
    rpcUrl: 'https://testnet.evm.nodes.onflow.org',
    evmChainId: 545,
    explorerTxUrl: 'https://evm-testnet.flowscan.io/tx/',
  },
  sol: {
    id: 'sol',
    displayName: 'Solana',
    devnetName: 'Solana devnet',
    symbol: 'SOL',
    networkId: 'solana:EtWTRABZaYq6iMfeYKouRu166VU2xqa1',
    apiBaseUrl: 'https://api.devnet.solana.com',
    rpcUrl: 'https://api.devnet.solana.com',
    // Live getGenesisHash on api.devnet.solana.com, 2026-12-08. The
    // network id is the first 32 chars of the genesis hash — the same
    // convention as mainnet (network id 5eykt4UsFv8P8NJdTREpY1vzqKqZKvdp
    // vs genesis hash ...Kuc147dw2N9d). Do NOT shorten this to the
    // network-id form: the identity check compares the full value.
    genesisHash: 'EtWTRABZaYq6iMfeYKouRu166VU2xqa1wcaWoxPkrZBG',
    explorerTxUrl: 'https://explorer.solana.com/tx/',
  },
};

/**
 * Every chain with a devnet config, in config order (the four original
 * adapter chains first, then the 2026-12-08 extension in table order).
 * Derived from the config keys — a chain cannot be listed without a
 * config entry, and a config entry cannot be left unlisted.
 */
export const DEVNET_CHAINS: readonly DevnetChainId[] = Object.keys(
  DEVNET_CHAIN_CONFIGS,
) as DevnetChainId[];

/**
 * Chains whose devnet broadcast is covered by exception E1
 * (CONSTRAINTS.md:69, owner 2026-11-22, expires 2027-02-20): the
 * original four only. broadcastSignedDevnet refuses any other devnet
 * chain, and the send picker in devnet mode offers only these four.
 * Extending this list needs owner re-authorisation with a new expiry —
 * the current exception does not cover it. The other 52 devnet chains
 * have balances and receive, but no send, until then.
 */
export const DEVNET_BROADCAST_CHAINS: readonly DevnetChainId[] = [
  'btc',
  'eth',
  'trx',
  'ton',
];

export function isDevnetBroadcastChain(chain: ChainId): boolean {
  return (DEVNET_BROADCAST_CHAINS as readonly ChainId[]).includes(chain);
}

export const DEVNET_NETWORK_IDS: ReadonlySet<string> = new Set(
  DEVNET_CHAINS.map((chain) => DEVNET_CHAIN_CONFIGS[chain].networkId),
);

export function isDevnetNetworkId(networkId: string): boolean {
  return DEVNET_NETWORK_IDS.has(networkId);
}

/**
 * Looks a chain up by devnet network ID. Anything else throws,
 * including every mainnet ID — the devnet and mainnet registries
 * never resolve each other's networks.
 */
export function chainConfigForDevnetNetwork(
  networkId: string,
): DevnetChainConfig {
  if (!DEVNET_NETWORK_IDS.has(networkId)) {
    throw new Error(`Unsupported network: ${networkId}.`);
  }
  const found = DEVNET_CHAINS.find(
    (chain) => DEVNET_CHAIN_CONFIGS[chain].networkId === networkId,
  );
  if (!found) {
    throw new Error(`Unsupported network: ${networkId}.`);
  }
  return DEVNET_CHAIN_CONFIGS[found];
}

export function devnetExplorerTxUrl(
  chain: DevnetChainId,
  txHash: string,
): string {
  return `${DEVNET_CHAIN_CONFIGS[chain].explorerTxUrl}${encodeURIComponent(txHash)}`;
}


/**
 * BTC testnet4 broadcast: POST the raw transaction hex (no 0x) to
 * mempool.space/testnet4/api/tx; the response body is the txid as
 * plain text. fetchJson cannot be used here: it parses JSON, and
 * mempool returns text.
 */
export function createDevnetBtcBroadcast(): (
  signedTx: unknown,
) => Promise<BroadcastResult> {
  const config = DEVNET_CHAIN_CONFIGS.btc;
  return async (signedTx: unknown): Promise<BroadcastResult> => {
    if (
      typeof signedTx !== 'string' ||
      // Iter50: bound before the regex scan; a real signed
      // BTC transaction is far below this.
      signedTx.length > 2_000_000 ||
      !/^(0x)?[0-9a-fA-F]+$/.test(signedTx) ||
      signedTx.replace(/^0x/, '').length % 2 !== 0
    ) {
      throw new Error('Invalid signed BTC transaction: expected hex.');
    }
    const hex = signedTx.replace(/^0x/, '');
    const response = await fetchWithTimeout(
      `${config.apiBaseUrl}/tx`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'text/plain' },
        body: hex,
      },
      10_000,
    );
    // Iter50: a txid is 64 hex chars; cap the body read.
    const txid = (await readBoundedBodyText(response, 65_536))
      .trim()
      .toLowerCase();
    if (!/^[0-9a-f]{64}$/.test(txid)) {
      throw new Error('Invalid response: expected a transaction id');
    }
    return { txHash: txid, explorerUrl: devnetExplorerTxUrl('btc', txid) };
  };
}

type EthRawTxClient = {
  sendRawTransaction(args: {
    serializedTransaction: `0x${string}`;
  }): Promise<`0x${string}`>;
};

/** ETH Sepolia broadcast: viem sendRawTransaction on the Sepolia client. */
export function createDevnetEthBroadcast(
  client: EthRawTxClient,
): (signedTx: unknown) => Promise<BroadcastResult> {
  return async (signedTx: unknown): Promise<BroadcastResult> => {
    if (
      typeof signedTx !== 'string' ||
      !/^0x[0-9a-fA-F]+$/.test(signedTx) ||
      signedTx.length % 2 !== 0
    ) {
      throw new Error('Invalid signed ETH transaction: expected 0x hex.');
    }
    const hash = await client.sendRawTransaction({
      serializedTransaction: signedTx as `0x${string}`,
    });
    return { txHash: hash, explorerUrl: devnetExplorerTxUrl('eth', hash) };
  };
}

/**
 * TRX Nile broadcast: POST the signed transaction JSON to
 * /wallet/broadcasttransaction; the response carries { result, txid }.
 */
export function createDevnetTrxBroadcast(
  transport: FetchTransport,
  baseUrl: string,
): (signedTx: unknown) => Promise<BroadcastResult> {
  return async (signedTx: unknown): Promise<BroadcastResult> => {
    if (typeof signedTx !== 'string' || signedTx.length > 1_000_000) {
      throw new Error('Invalid signed TRX transaction: expected JSON.');
    }
    let body: unknown;
    try {
      body = JSON.parse(signedTx) as unknown;
    } catch {
      throw new Error('Invalid signed TRX transaction: expected JSON.');
    }
    if (!isRecord(body)) {
      throw new Error('Invalid signed TRX transaction: expected JSON.');
    }
    const raw: unknown = await transport.request(
      `${baseUrl}/wallet/broadcasttransaction`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
      },
    );
    if (!isRecord(raw)) {
      throw new Error('Invalid response: expected an object');
    }
    if (raw['result'] !== true) {
      const code =
        typeof raw['code'] === 'string' ? raw['code'] : 'broadcast failed';
      const message =
        typeof raw['message'] === 'string' ? raw['message'] : '';
      throw new Error(
        message ? `TRON broadcast failed (${code}): ${message}` : `TRON broadcast failed (${code})`,
      );
    }
    const txid = raw['txid'];
    if (typeof txid !== 'string' || !/^[0-9a-fA-F]{64}$/.test(txid)) {
      throw new Error('Invalid response: expected a transaction id');
    }
    return {
      txHash: txid.toLowerCase(),
      explorerUrl: devnetExplorerTxUrl('trx', txid),
    };
  };
}

/**
 * TON testnet broadcast: JSON-RPC sendBoc to testnet TonCenter.
 *
 * Two response shapes exist in the wild, and both are successes:
 * - `result` is a base64 message hash (the REST-style return) — it is
 *   converted to hex for the explorer link.
 * - `result` is `{"@type":"ok"}` (the jsonRPC return, observed live on
 *   testnet 2026-11-22) — no hash is returned at all. The signer's
 *   message hash must then be supplied by the caller as
 *   `{boc, messageHash}`; without one the broadcast cannot be identified
 *   and this throws rather than guessing. The old code threw "expected
 *   a message hash" on every successful jsonRPC broadcast, so the app
 *   reported "not broadcast" for transactions that had in fact landed.
 */
export function createDevnetTonBroadcast(
  transport: FetchTransport,
  baseUrl: string,
): (signedTx: unknown) => Promise<BroadcastResult> {
  return async (signedTx: unknown): Promise<BroadcastResult> => {
    let boc: string;
    let messageHash: string | undefined;
    if (typeof signedTx === 'string') {
      boc = signedTx;
    } else if (
      isRecord(signedTx) &&
      typeof signedTx['boc'] === 'string' &&
      (signedTx['messageHash'] === undefined ||
        typeof signedTx['messageHash'] === 'string')
    ) {
      boc = signedTx['boc'];
      messageHash = signedTx['messageHash'];
    } else {
      throw new Error('Invalid signed TON message: expected base64 BOC.');
    }
    if (boc.trim().length === 0) {
      throw new Error('Invalid signed TON message: expected base64 BOC.');
    }
    const raw: unknown = await transport.request(baseUrl, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        id: 1,
        jsonrpc: '2.0',
        method: 'sendBoc',
        params: { boc },
      }),
    });
    if (!isRecord(raw) || raw['ok'] !== true) {
      const error = isRecord(raw) ? raw['error'] : undefined;
      throw new Error(
        typeof error === 'string'
          ? error
          : isRecord(error) && typeof error['message'] === 'string'
            ? error['message']
            : 'TonCenter request failed (sendBoc)',
      );
    }
    const result = raw['result'];
    if (typeof result === 'string' && result.length > 0) {
      let txHash: string;
      try {
        txHash = base64ToHex(result);
      } catch {
        throw new Error('Invalid response: expected a base64 message hash');
      }
      if (!/^[0-9a-f]{64}$/.test(txHash)) {
        throw new Error('Invalid response: expected a 32-byte message hash');
      }
      return { txHash, explorerUrl: devnetExplorerTxUrl('ton', txHash) };
    }
    if (isRecord(result) && result['@type'] === 'ok') {
      const hash = messageHash?.startsWith('0x')
        ? messageHash.slice(2)
        : messageHash;
      if (hash === undefined || !/^[0-9a-f]{64}$/.test(hash)) {
        throw new Error(
          'TonCenter accepted the message but returned no hash and no message hash was supplied',
        );
      }
      return { txHash: hash, explorerUrl: devnetExplorerTxUrl('ton', hash) };
    }
    throw new Error('Invalid response: expected a message hash');
  };
}

/**
 * Non-throwing variant of devnetChainConfig for screens that can show
 * chains without a devnet (receive lists all ninety-five chains; only
 * the chains in DEVNET_CHAIN_CONFIGS have a test network). Returns
 * undefined when the chain stays mainnet-only.
 */
export function devnetChainConfigOrUndefined(
  chain: ChainId,
): DevnetChainConfig | undefined {
  return (DEVNET_CHAIN_CONFIGS as Record<string, DevnetChainConfig | undefined>)[
    chain
  ];
}

export function devnetChainConfig(chain: ChainId): DevnetChainConfig {
  const config = (DEVNET_CHAIN_CONFIGS as Record<string, DevnetChainConfig>)[
    chain
  ];
  if (!config) {
    throw new Error(`No devnet configuration for chain: ${chain}.`);
  }
  return config;
}

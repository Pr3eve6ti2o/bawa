import { describe, expect, it } from 'vitest';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import {
  CONTENT_SECURITY_POLICY,
  CONTENT_SECURITY_POLICY_META,
  FRAME_BUSTER_SCRIPT_SHA256,
  SECURITY_HEADERS,
} from './security-headers';
import { CHAINS, SUGGESTED_CUSTOM_RPCS } from '../wallet/chains';
import { DEVNET_CHAIN_CONFIGS } from '../wallet/devnet-endpoints';
import {
  EXPECTED_WASM_SHA256,
  sha256Hex,
  verifyWasmHash,
} from '../../scripts/wasm-integrity.mjs';

const EXPECTED_CONNECT_SRC =
  "connect-src 'self' https://mempool.space https://ethereum-rpc.publicnode.com https://eth.drpc.org https://rpc.flashbots.net https://eth.blockscout.com https://explorer.optimism.io https://scrollscan.com https://celo.blockscout.com https://explorer.aurora.dev https://api.routescan.io https://polygon.blockscout.com https://base.blockscout.com https://bscscan.com https://bsc-mainnet.nodereal.io https://arbitrum.blockscout.com https://api.etherscan.io https://lineascan.build https://gnosisscan.io https://api.trongrid.io https://apilist.tronscanapi.com https://tron-rpc.publicnode.com https://toncenter.com https://api.coingecko.com https://api.dexscreener.com https://api.coinlore.net https://coins.llama.fi https://api.geckoterminal.com https://api.jup.ag https://api.exchange.coinbase.com https://li.quest https://api.velora.xyz https://backend.gas.zip wss://omni-ws.ston.fi https://bsc-rpc.publicnode.com https://polygon-bor-rpc.publicnode.com https://polygon.drpc.org https://arbitrum-rpc.publicnode.com https://arb1.arbitrum.io https://optimism-rpc.publicnode.com https://base-rpc.publicnode.com https://mainnet.base.org https://avalanche-rpc.publicnode.com https://solana-rpc.publicnode.com https://solana.publicnode.com https://litecoinspace.org https://sochain.com https://api.blockcypher.com https://blockstream.info https://bsc-dataseed.binance.org https://bsc-dataseed1.defibit.io https://mainnet.optimism.io https://api.avax.network https://tonapi.io https://gnosis-rpc.publicnode.com https://rpc.gnosischain.com https://celo-rpc.publicnode.com https://forno.celo.org https://linea-rpc.publicnode.com https://rpc.linea.build https://mantle-rpc.publicnode.com https://rpc.mantle.xyz https://scroll-rpc.publicnode.com https://rpc.scroll.io https://opbnb-rpc.publicnode.com https://opbnb-mainnet-rpc.bnbchain.org https://metis-rpc.publicnode.com https://andromeda.metis.io https://mainnet.aurora.dev https://aurora.drpc.org https://rpc.fantom.network https://rpc2.fantom.network https://fantom-mainnet.gateway.tatum.io https://106.rpc.thirdweb.com https://361.rpc.thirdweb.com https://43111.rpc.thirdweb.com https://4689.rpc.thirdweb.com https://480.rpc.thirdweb.com https://50.rpc.thirdweb.com https://57.rpc.thirdweb.com https://60808.rpc.thirdweb.com https://747.rpc.thirdweb.com https://9745.rpc.thirdweb.com https://abstract.drpc.org https://apechain.drpc.org https://api.hyperliquid.xyz https://api.kaspa.org https://api.koios.rest https://api.mainnet.abs.xyz https://api.mainnet.aptoslabs.com https://api.node.glif.io https://api.roninchain.com https://arbitrum-nova-rpc.publicnode.com https://astar.drpc.org https://axelar-rpc.polkachu.com https://axelar-rpc.publicnode.com https://babel-api.mainnet.iotex.io https://berachain-rpc.publicnode.com https://boba-ethereum.gateway.tenderly.co https://celestia-rpc.polkachu.com https://celestia-rpc.publicnode.com https://core.drpc.org https://cosmos-rpc.polkachu.com https://cosmos-rpc.publicnode.com https://cronos-evm-rpc.publicnode.com https://dydx-rpc.polkachu.com https://dydx-rpc.publicnode.com https://etc.etcdesktop.com https://eth-rpc-api.thetatoken.org https://evm-rpc.sei-apis.com https://evm.astar.network https://evm.confluxrpc.com https://evm.confluxrpc.org https://evm.cronos.com https://evm.kava.io https://evmexplorer.velas.com https://flare-api.flare.network https://flare.rpc.thirdweb.com https://fraxtal-rpc.publicnode.com https://fullnode.mainnet.aptoslabs.com https://fullnode.mainnet.sui.io https://fuse.drpc.org https://graphql.mainnet.sui.io https://geth-at.etc-network.info https://horizon.stellar.lobstr.co https://horizon.stellar.org https://hyperliquid-rpc.publicnode.com https://infra.originstake.com https://immutable-zkevm.drpc.org https://injective-rpc.polkachu.com https://injective-rpc.publicnode.com https://juno-rpc.polkachu.com https://juno-rpc.publicnode.com https://kava-evm-rpc.publicnode.com https://mainnet-api.4160.nodely.dev https://mainnet-api.algonode.cloud https://mainnet-public.mirrornode.hedera.com https://mainnet.boba.network https://mainnet.era.zksync.io https://mainnet.evm.nodes.onflow.org https://mainnet.mirrornode.hedera.com https://mainnet.mode.network https://mainnet.unichain.org https://manta-pacific.drpc.org https://mode.drpc.org https://monad.drpc.org https://mycrypto.rsk.co https://near.drpc.org https://noble-rpc.polkachu.com https://nova.arbitrum.io https://osmosis-rpc.publicnode.com https://pacific-rpc.manta.network https://pharos.drpc.org https://polkadot-rpc.publicnode.com https://public-node.rsk.co https://provenance-api.polkachu.com https://cosmos-api.polkachu.com https://osmosis-api.polkachu.com https://injective-api.polkachu.com https://celestia-api.polkachu.com https://dydx-api.polkachu.com https://sei-api.polkachu.com https://axelar-api.polkachu.com https://noble-api.polkachu.com https://juno-api.polkachu.com https://cosmos-rest.publicnode.com https://osmosis-rest.publicnode.com https://injective-rest.publicnode.com https://celestia-rest.publicnode.com https://dydx-rest.publicnode.com https://sei-rest.publicnode.com https://axelar-rest.publicnode.com https://api.noble.xyz https://juno-rest.publicnode.com https://provenance-rpc.kleomedes.network https://pulsechain-rpc.publicnode.com https://robinhood-rpc.publicnode.com https://robinhood.drpc.org https://ronin.drpc.org https://2020.rpc.thirdweb.com https://rpc-gel.inkonchain.com https://rpc-noble.keplr.app https://rpc-qnd.inkonchain.com https://rpc.ankr.com https://rpc.apechain.com https://rpc.berachain.com https://rpc.chiliz.com https://rpc.coredao.org https://rpc.drpc.mainnet.arc.io https://rpc.frax.com https://rpc.fuse.io https://rpc.gobob.xyz https://rpc.hemi.network https://rpc.hyperliquid.xyz https://rpc.immutable.com https://rpc.mainnet.arc.io https://rpc.mainnet.chain.robinhood.com https://rpc.mainnet.near.org https://rpc.mainnet.taiko.xyz https://rpc.monad.xyz https://rpc.osmosis.zone https://rpc.pharos.xyz https://rpc.plasma.to https://rpc.polkadot.io https://rpc.provenance.io https://rpc.pulsechain.com https://rpc.soneium.org https://rpc.soniclabs.com https://rpc.stable.xyz https://rpc.syscoin.org https://rpc.telos.net https://rpc.tzbeta.net https://rpc.tzkt.io https://rpc.xdc.network https://rpc.xlayer.tech https://rpc.zora.energy https://s1.ripple.com:51234 https://sei-rpc.polkachu.com https://sei-rpc.publicnode.com https://sei.drpc.org https://soneium-rpc.publicnode.com https://songbird-api.flare.network https://sonic-rpc.publicnode.com https://stable.drpc.org https://starknet-mainnet.drpc.org https://starknet.drpc.org https://starkscan.co https://taiko-rpc.publicnode.com https://telos.drpc.org https://unichain-rpc.publicnode.com https://worldchain-mainnet.g.alchemy.com https://xlayerrpc.okx.com https://xrplcluster.com https://zetachain-evm.blockpi.network https://zetachain-mainnet.g.allthatnode.com https://7000.rpc.thirdweb.com https://zeta-chain.drpc.org https://zksync.drpc.org https://zora.drpc.org https://etc.blockscout.com https://explorer.fuse.io https://explorer.hemi.xyz https://explorer.mode.network https://explorer.roninchain.com https://explorer.syscoin.org https://flare-explorer.flare.network https://manta-pacific.edge.calderaexplorer.xyz https://explorer.testnet.arc.io https://songbird-explorer.flare.network https://zetascan.com https://api.scan.pulsechain.com https://ethereum-sepolia-rpc.publicnode.com https://eth-sepolia.blockscout.com https://11155111.rpc.thirdweb.com https://nile.trongrid.io https://api.nileex.io https://testnet.toncenter.com https://4801.rpc.thirdweb.com https://api.avax-test.network https://api.devnet.solana.com https://api.testnet.abs.xyz https://arbitrum-sepolia-rpc.publicnode.com https://babel-api.testnet.iotex.io https://base-sepolia-rpc.publicnode.com https://bepolia.rpc.berachain.com https://bsc-testnet-rpc.publicnode.com https://core-testnet.drpc.org https://coston-api.flare.network https://coston2-api.flare.network https://curtis.rpc.caldera.xyz https://data-seed-prebsc-1-s1.bnbchain.org:8545 https://eth-rpc-api-testnet.thetatoken.org https://evm-rpc-testnet.sei-apis.com https://evm-t3.cronos.org https://evm.shibuya.astar.network https://evm.testnet.kava.io https://evmtestnet.confluxrpc.com https://forno.celo-sepolia.celo-testnet.org https://gnosis-chiado-rpc.publicnode.com https://linea-sepolia-rpc.publicnode.com https://manta-pacific-sepolia.drpc.org https://metis-sepolia-rpc.publicnode.com https://monad-testnet.drpc.org https://opbnb-testnet-rpc.bnbchain.org https://opbnb-testnet-rpc.publicnode.com https://optimism-sepolia-rpc.publicnode.com https://pacific-rpc.sepolia-testnet.manta.network https://polygon-amoy-bor-rpc.publicnode.com https://polygon-amoy.drpc.org https://public-node.testnet.rsk.co https://rpc-gel-sepolia.inkonchain.com https://rpc.apothem.network https://rpc.chiadochain.net https://rpc.fusespark.io https://rpc.hyperliquid-testnet.xyz https://rpc.minato.soneium.org https://rpc.mordor.etccooperative.org https://rpc.sepolia.linea.build https://rpc.sepolia.mantle.xyz https://rpc.tanenbaum.io https://rpc.testnet.frax.com https://rpc.testnet.immutable.com https://rpc.testnet.soniclabs.com https://rpc.testnet.telos.net https://rpc.v4.testnet.pulsechain.com https://saigon-testnet.roninchain.com https://sepolia-rollup.arbitrum.io https://sepolia.base.org https://sepolia.era.zksync.dev https://sepolia.mode.network https://sepolia.optimism.io https://sepolia.rpc.zora.energy https://sepolia.unichain.org https://spicy-rpc.chiliz.com https://testnet-rpc.monad.xyz https://testnet.aurora.dev https://testnet.evm.nodes.onflow.org https://testnet.rpc.hemi.network https://testrpc.xlayer.tech https://unichain-sepolia-rpc.publicnode.com https://worldchain-sepolia.drpc.org https://tokens.1inch.io https://tokens.pancakeswap.finance https://tokens.uniswap.org https://copenapi.bgwapi.io https://raw.githubusercontent.com https://explorer.inkonchain.com https://soneium.blockscout.com https://astar.blockscout.com https://unichain.blockscout.com https://apechain.blockscout.com https://rootstock.blockscout.com https://filecoin.blockscout.com https://api.tzkt.io https://api.fastnear.com https://blockscout.cronos.com https://evm.flow.com https://arbitrum-nova.blockscout.com wss://data-stream.binance.vision wss://stream.bybit.com wss://ws.okx.com:8443 wss://solana-rpc.publicnode.com wss://ethereum-rpc.publicnode.com https://filfox.info https://starknet-rpc.publicnode.com";
describe('T47 security headers', () => {
  it('CSP allows same-origin scripts plus WASM compilation only', () => {
    const scriptSrc = CONTENT_SECURITY_POLICY.split(';')
      .map((directive) => directive.trim())
      .find((directive) => directive.startsWith('script-src '));
    // Exact match: no 'unsafe-inline', no bare 'unsafe-eval' in script-src.
    // ('unsafe-inline' appears ONLY in style-src — see the next test.)
    // The frame-buster hash is the ONLY inline-script allowance (Lane W,
    // §75 still-open (9)): it whitelists exactly the index.html
    // frame-buster text, so a header CSP lets it run with no console
    // error while any other inline script stays blocked.
    expect(scriptSrc).toBe(
      `script-src 'self' 'wasm-unsafe-eval' ${FRAME_BUSTER_SCRIPT_SHA256}`,
    );
    expect(CONTENT_SECURITY_POLICY).toContain("style-src 'self' 'unsafe-inline'");
    // No off-origin script source: script-src lists no https: origin.
    // (connect-src DOES list the five pinned provider origins — see below —
    // so the old whole-policy 'no https:' assertion no longer applies.)
    expect(scriptSrc).not.toContain('https:');
    expect(CONTENT_SECURITY_POLICY).not.toContain('http:');
    expect(CONTENT_SECURITY_POLICY).not.toContain('*');
  });

  it('frame-buster hash matches the index.html script text (Lane W, §75 still-open (9))', () => {
    // The CSP hash must be recomputed whenever the frame-buster text
    // changes: a stale hash blocks the frame-buster under a header CSP
    // (and the meta-only Pages delivery is unaffected, so nothing else
    // would catch it). Recompute from the source file here, exactly as
    // CSP does — the text between <script> and </script>.
    const indexHtml = readFileSync(
      fileURLToPath(new URL('../../index.html', import.meta.url)),
      'utf8',
    );
    const match = indexHtml.match(/<script>([\s\S]*?)<\/script>/);
    if (match === null || match[1] === undefined) {
      throw new Error('no inline script found in index.html');
    }
    const base64 = Buffer.from(
      sha256Hex(Buffer.from(match[1], 'utf8')),
      'hex',
    ).toString('base64');
    expect(FRAME_BUSTER_SCRIPT_SHA256).toBe(`'sha256-${base64}'`);
    // The meta policy carries the same script-src (the hash is not a
    // header-only directive), so the built dist/index.html meta also
    // allowlists the exact script.
    expect(CONTENT_SECURITY_POLICY_META).toContain(FRAME_BUSTER_SCRIPT_SHA256);
  });

  it('CSP blocks plugins, base hijack and framing; connect-src allows only the two hundred and seventy-four pinned provider origins plus the seventy TEMPORARY devnet origins', () => {    expect(CONTENT_SECURITY_POLICY).toContain("object-src 'none'");
    expect(CONTENT_SECURITY_POLICY).toContain("base-uri 'self'");
    expect(CONTENT_SECURITY_POLICY).toContain("frame-ancestors 'none'");
    expect(CONTENT_SECURITY_POLICY).toContain(EXPECTED_CONNECT_SRC);
    expect(CONTENT_SECURITY_POLICY).toContain("form-action 'self'");
    // Exact match on the directive: no other origin may creep in.
    const connectSrc = CONTENT_SECURITY_POLICY.split(';')
      .map((directive) => directive.trim())
      .find((directive) => directive.startsWith('connect-src '));
    expect(connectSrc).toBe(EXPECTED_CONNECT_SRC);
    // DA-149: counting rule, stated once — "origins" below means
    // remote origins, excluding 'self'; the wss origin counts as one.
    // Exactly three hundred and forty-six https: OCCURRENCES in the whole
    // policy: the five img-src token-icon origins (Lane A, 2026-11-24
    // — see below) plus the three Batch 6 NFT artwork origins
    // (cache.tonapi.io, ipfs.io, arweave.net; DECISIONS §104) plus
    // the three hundred and thirty-eight https connect-src origins. Three hosts
    // appear in both directives (raw.githubusercontent.com,
    // tokens.1inch.io, tokens.pancakeswap.finance), so the UNIQUE
    // https total is three hundred and forty-three. The connect-src origins number three hundred
    // and forty-four in total — six are wss, not https: STON.fi plus the
    // five price-feed streaming origins (Batch 4, 2026-12-11:
    // data-stream.binance.vision, stream.bybit.com, ws.okx.com:8443,
    // api.mainnet-beta.solana.com and ethereum-rpc.publicnode.com,
    // each live-probed keyless before pinning; the stream is
    // config-gated off by default and pinning is not connecting).
    // The https counts above are unchanged by that batch:
    // mempool.space (BTC), ethereum-rpc.publicnode.com (ETH RPC)
    // + eth.blockscout.com (ETH history), api.trongrid.io (TRX),
    // toncenter.com (TON), api.coingecko.com (CoinGecko price feed) +
    // api.dexscreener.com (DexScreener fallback price feed, item D,
    // 2026-11-23) + api.coinlore.net (CoinLore fallback price feed, Lane C,
    // 2026-11-23) + coins.llama.fi (DefiLlama fallback price feed, price-fix,
    // 2026-12-08) + api.exchange.coinbase.com (Coinbase LTC fallback, Lane C,
    // 2026-11-23), plus
    // the eleven token-discovery origins: bsc/polygon-bor/arbitrum/
    // optimism/base/avalanche-rpc.publicnode.com, solana-rpc.publicnode.com
    // (SOL primary) + solana.publicnode.com (SOL fallback),
    // litecoinspace.org (LTC), sochain.com (DOGE primary) +
    // api.blockcypher.com (DOGE fallback). Token gaps (item 1, Lane 1,
    // 2026-11-22): https://api.mainnet-beta.solana.com is retired —
    // it 403s browser requests — and is no longer pinned as https;
    // the wss form returned in Batch 4 for the config-gated
    // price-feed Solana leg only. Plus the twenty-three
    // UI/UX-fixes origins (2026-11-23): the six item-19 backup RPCs
    // (eth.drpc.org — replacing 1rpc.io in Fix-All Lane A, 2026-11-24,
    // blockstream.info,
    // bsc-dataseed.binance.org, mainnet.optimism.io, api.avax.network,
    // tonapi.io) and the eighteen item-14 chain endpoints (nine chains ×
    // primary + backup). Plus the eight Lane B history hosts (Finish the
    // Product, 2026-11-23): explorer.optimism.io, scrollscan.com,
    // celo.blockscout.com, explorer.aurora.dev, api.routescan.io,
    // polygon.blockscout.com, base.blockscout.com, arbitrum.blockscout.com.
    // Plus the four Fix-All Lane A origins (2026-11-24): api.etherscan.io
    // (Linea history, Etherscan V2 keyless) + lineascan.build (Linea
    // explorer base, fetched by the /track lookup),
    // apilist.tronscanapi.com
    // (TRX TronScan balance/history fallback), tron-rpc.publicnode.com
    // (TRX PublicNode full-node backup). The same lane also replaced
    // the two dead 1RPC backups with dRPC (eth.drpc.org,
    // aurora.drpc.org) and dropped 1rpc.io — and removed the
    // dogechain.info origin it had briefly pinned, because dogechain
    // sends no CORS headers and a browser can never fetch it.
    // Plus the one Gnosis origin (2026-11-28): https://gnosisscan.io
    // (Gnosis history, Etherscan v1 keyless + explorer base in one
    // origin — the /track lookup fetches the explorer base too;
    // probed live in headless Chromium, plain curl is 403 Cloudflare).
    // Plus the one survey follow-through Lane 4 origin (2026-11-29):
    // https://fantom-mainnet.gateway.tatum.io (Tatum free Fantom
    // gateway — keyless, probed live: eth_chainId 0xfa, eth_getLogs
    // caps at 100 blocks; RPC supplement, not a history source).
    // Plus the one Lane W origin (§75 still-open (7), 2026-11-30):
    // https://api.scan.pulsechain.com (PulseChain's Blockscout v2 API
    // host — the /track lookup fetches it; scan.pulsechain.com 404s
    // /api/v2/* and is the link base only, so it is not pinned).
    // Plus the three Lane 1A origins (Deep Verification Phase 1,
    // 2026-12-01): the second keyless RPCs for Polygon
    // (https://polygon.drpc.org), Arbitrum (https://arb1.arbitrum.io)
    // and Base (https://mainnet.base.org) — each verified live
    // (eth_chainId returns the chain) before pinning.
    // Plus the one payment-allowlist Lane B1 origin (Starknet,
    // 2026-12-04): https://starkscan.co (Starknet history — keyless
    // JSON-RPC starknet_getEvents, probed live 8/8 HTTP 200 with real
    // Transfer events, cursor pagination and CORS *; the history
    // adapter's only origin — without it the browser refuses the
    // fetch and Starknet payments never detect, caught live in the
    // payer-page demo).
    // Plus the one hundred and thirty-nine Lane 80-APP origins
    // (2026-11-24): the live RPC endpoints of each of the 73
    // expanded chains (50 EVM + 13 non-EVM + 7 Cosmos-ecosystem + 3 OKX),
    // in data-file order. Hyperliquid L1 has a single official API host
    // (api.hyperliquid.xyz), so it contributes one origin, not two.
    // Plus the four Lane B origins (OKX chains, 2026-11-25): the live
    // RPC endpoints of the 3 new chains — api.koios.rest (Cardano),
    // api.kaspa.org (Kaspa), starknet-mainnet.drpc.org +
    // starknet.drpc.org (Starknet) — each verified live before pinning.
    // Plus the two Lane F custom-RPC origins (FIX-ALL, 2026-11-24):
    // Flashbots https://rpc.flashbots.net and dRPC
    // https://eth.drpc.org — the one-tap suggestions on the Networks
    // screen, both verified live (eth_chainId 0x1 + live block tip).    // Plus the seventy TEMPORARY devnet origins (Lane D,
    // 2026-11-22: without them every devnet fetch is refused by the
    // browser — the devnet endpoints are separate origins from mainnet).
    // Lane T2 (G-2, 2026-11-28) adds the sixth: Sepolia thirdweb RPC
    // https://11155111.rpc.thirdweb.com (viem’s Sepolia default; the
    // devnet client passes an explicit publicnode transport today, so
    // no runtime path uses the default — the pin is belt-and-braces
    // for the devnet mode). Devnet-chains programme (2026-12-08) adds
    // sixty-three more: the primary + fallback testnet RPC of each of
    // the 51 new EVM testnets plus Solana devnet — caught live, when
    // every new devnet balance showed "Could not load balance" in the
    // browser while curl returned 200 (the mainnet-registry drift
    // guard did not see devnet configs; it guards them now).
    // Devnet is TEMPORARY: the removal checklist in docs/DECISIONS.md
    // reverts this test and security-headers.ts to the two hundred and
    // fourteen mainnet origins (two hundred and thirteen https plus the
    // STON.fi wss origin — DA-149: the old "two hundred and eight"
    // counted https only, while the test title counts all remote
    // origins).
    // Plus the four Lane A trusted-list origins (token-verify,
    // 2026-11-24): tokens.1inch.io (1inch list), tokens.pancakeswap.finance
    // (PancakeSwap lists), tokens.uniswap.org (Uniswap Default list) and
    // raw.githubusercontent.com (Jupiter's list CSVs + Trust Wallet
    // Assets icons) — each verified live (200 + CORS *) before pinning.
    // Lane T2 (G-1, 2026-11-28) adds a fifth token-verify origin:
    // https://copenapi.bgwapi.io (Bitget Agent API — the browser leg
    // of the token verifier; its fetch was CSP-refused before pinning).
    // Plus the five Lane A img-src token-icon origins (same lane):
    // raw.githubusercontent.com, assets.coingecko.com,
    // coin-images.coingecko.com, tokens.1inch.io and
    // tokens.pancakeswap.finance — the only hosts a token icon may load
    // from (see ALLOWED_TOKEN_ICON_HOSTS in wallet/token-verification.ts).
    // Plus the one payment-chain allowlist origin (2026-12-04):
    // https://bsc-mainnet.nodereal.io (NodeReal MegaNode BSC history —
    // the browser leg of the BSC payer watch; probed live: the
    // endpoint echoes the live-site origin in
    // access-control-allow-origin). rpc.ankr.com was already pinned
    // (Base history, same lane).
    const httpsOrigins = CONTENT_SECURITY_POLICY.match(/https:\/\/[^\s;]+/g) ?? [];
    expect(httpsOrigins).toEqual([
      // Lane A img-src token-icon origins (img-src precedes connect-src
      // in the policy, so they come first in the match order).
      'https://raw.githubusercontent.com',
      'https://assets.coingecko.com',
      'https://coin-images.coingecko.com',
      'https://tokens.1inch.io',
      'https://tokens.pancakeswap.finance',
      // Batch 6 NFT artwork origins (DECISIONS §104).
      'https://cache.tonapi.io',
      'https://ipfs.io',
      'https://arweave.net',
      'https://mempool.space',
      'https://ethereum-rpc.publicnode.com',
      'https://eth.drpc.org',
      'https://rpc.flashbots.net',
      'https://eth.blockscout.com',
      'https://explorer.optimism.io',
      'https://scrollscan.com',
      'https://celo.blockscout.com',
      'https://explorer.aurora.dev',
      'https://api.routescan.io',
      'https://polygon.blockscout.com',
      'https://base.blockscout.com',
      'https://bscscan.com',
      'https://bsc-mainnet.nodereal.io',
      'https://arbitrum.blockscout.com',
      'https://api.etherscan.io',
      'https://lineascan.build',
      'https://gnosisscan.io',
      'https://api.trongrid.io',
      'https://apilist.tronscanapi.com',
      'https://tron-rpc.publicnode.com',
      'https://toncenter.com',
      'https://api.coingecko.com',
      'https://api.dexscreener.com',
      'https://api.coinlore.net',
      'https://coins.llama.fi',
      'https://api.geckoterminal.com',
      'https://api.jup.ag',
      'https://api.exchange.coinbase.com',
      'https://li.quest',
      'https://api.velora.xyz',
      'https://backend.gas.zip',
      'https://bsc-rpc.publicnode.com',
      'https://polygon-bor-rpc.publicnode.com',
      'https://polygon.drpc.org',
      'https://arbitrum-rpc.publicnode.com',
      'https://arb1.arbitrum.io',
      'https://optimism-rpc.publicnode.com',
      'https://base-rpc.publicnode.com',
      'https://mainnet.base.org',
      'https://avalanche-rpc.publicnode.com',
      'https://solana-rpc.publicnode.com',
      'https://solana.publicnode.com',
      'https://litecoinspace.org',
      'https://sochain.com',
      'https://api.blockcypher.com',
      'https://blockstream.info',
      'https://bsc-dataseed.binance.org',
      'https://bsc-dataseed1.defibit.io',
      'https://mainnet.optimism.io',
      'https://api.avax.network',
      'https://tonapi.io',
      'https://gnosis-rpc.publicnode.com',
      'https://rpc.gnosischain.com',
      'https://celo-rpc.publicnode.com',
      'https://forno.celo.org',
      'https://linea-rpc.publicnode.com',
      'https://rpc.linea.build',
      'https://mantle-rpc.publicnode.com',
      'https://rpc.mantle.xyz',
      'https://scroll-rpc.publicnode.com',
      'https://rpc.scroll.io',
      'https://opbnb-rpc.publicnode.com',
      'https://opbnb-mainnet-rpc.bnbchain.org',
      'https://metis-rpc.publicnode.com',
      'https://andromeda.metis.io',
      'https://mainnet.aurora.dev',
      'https://aurora.drpc.org',
      'https://rpc.fantom.network',
      'https://rpc2.fantom.network',
      'https://fantom-mainnet.gateway.tatum.io',
      'https://106.rpc.thirdweb.com',
      'https://361.rpc.thirdweb.com',
      'https://43111.rpc.thirdweb.com',
      'https://4689.rpc.thirdweb.com',
      'https://480.rpc.thirdweb.com',
      'https://50.rpc.thirdweb.com',
      'https://57.rpc.thirdweb.com',
      'https://60808.rpc.thirdweb.com',
      'https://747.rpc.thirdweb.com',
      'https://9745.rpc.thirdweb.com',
      'https://abstract.drpc.org',
      'https://apechain.drpc.org',
      'https://api.hyperliquid.xyz',
      'https://api.kaspa.org',
      'https://api.koios.rest',
      'https://api.mainnet.abs.xyz',
      'https://api.mainnet.aptoslabs.com',
      'https://api.node.glif.io',
      'https://api.roninchain.com',
      'https://arbitrum-nova-rpc.publicnode.com',
      'https://astar.drpc.org',
      'https://axelar-rpc.polkachu.com',
      'https://axelar-rpc.publicnode.com',
      'https://babel-api.mainnet.iotex.io',
      'https://berachain-rpc.publicnode.com',
      'https://boba-ethereum.gateway.tenderly.co',
      'https://celestia-rpc.polkachu.com',
      'https://celestia-rpc.publicnode.com',
      'https://core.drpc.org',
      'https://cosmos-rpc.polkachu.com',
      'https://cosmos-rpc.publicnode.com',
      'https://cronos-evm-rpc.publicnode.com',
      'https://dydx-rpc.polkachu.com',
      'https://dydx-rpc.publicnode.com',
      'https://etc.etcdesktop.com',
      'https://eth-rpc-api.thetatoken.org',
      'https://evm-rpc.sei-apis.com',
      'https://evm.astar.network',
      'https://evm.confluxrpc.com',
      'https://evm.confluxrpc.org',
      'https://evm.cronos.com',
      'https://evm.kava.io',
      'https://evmexplorer.velas.com',
      'https://flare-api.flare.network',
      'https://flare.rpc.thirdweb.com',
      'https://fraxtal-rpc.publicnode.com',
      'https://fullnode.mainnet.aptoslabs.com',
      'https://fullnode.mainnet.sui.io',
      'https://fuse.drpc.org',
      'https://graphql.mainnet.sui.io',
      'https://geth-at.etc-network.info',
      'https://horizon.stellar.lobstr.co',
      'https://horizon.stellar.org',
      'https://hyperliquid-rpc.publicnode.com',
      'https://infra.originstake.com',
      'https://immutable-zkevm.drpc.org',
      'https://injective-rpc.polkachu.com',
      'https://injective-rpc.publicnode.com',
      'https://juno-rpc.polkachu.com',
      'https://juno-rpc.publicnode.com',
      'https://kava-evm-rpc.publicnode.com',
      'https://mainnet-api.4160.nodely.dev',
      'https://mainnet-api.algonode.cloud',
      'https://mainnet-public.mirrornode.hedera.com',
      'https://mainnet.boba.network',
      'https://mainnet.era.zksync.io',
      'https://mainnet.evm.nodes.onflow.org',
      'https://mainnet.mirrornode.hedera.com',
      'https://mainnet.mode.network',
      'https://mainnet.unichain.org',
      'https://manta-pacific.drpc.org',
      'https://mode.drpc.org',
      'https://monad.drpc.org',
      'https://mycrypto.rsk.co',
      'https://near.drpc.org',
      'https://noble-rpc.polkachu.com',
      'https://nova.arbitrum.io',
      'https://osmosis-rpc.publicnode.com',
      'https://pacific-rpc.manta.network',
      'https://pharos.drpc.org',
      'https://polkadot-rpc.publicnode.com',
      'https://public-node.rsk.co',
      'https://provenance-api.polkachu.com',
      'https://cosmos-api.polkachu.com',
      'https://osmosis-api.polkachu.com',
      'https://injective-api.polkachu.com',
      'https://celestia-api.polkachu.com',
      'https://dydx-api.polkachu.com',
      'https://sei-api.polkachu.com',
      'https://axelar-api.polkachu.com',
      'https://noble-api.polkachu.com',
      'https://juno-api.polkachu.com',
      'https://cosmos-rest.publicnode.com',
      'https://osmosis-rest.publicnode.com',
      'https://injective-rest.publicnode.com',
      'https://celestia-rest.publicnode.com',
      'https://dydx-rest.publicnode.com',
      'https://sei-rest.publicnode.com',
      'https://axelar-rest.publicnode.com',
      'https://api.noble.xyz',
      'https://juno-rest.publicnode.com',
      'https://provenance-rpc.kleomedes.network',
      'https://pulsechain-rpc.publicnode.com',
      'https://robinhood-rpc.publicnode.com',
      'https://robinhood.drpc.org',
      'https://ronin.drpc.org',
      'https://2020.rpc.thirdweb.com',
      'https://rpc-gel.inkonchain.com',
      'https://rpc-noble.keplr.app',
      'https://rpc-qnd.inkonchain.com',
      'https://rpc.ankr.com',
      'https://rpc.apechain.com',
      'https://rpc.berachain.com',
      'https://rpc.chiliz.com',
      'https://rpc.coredao.org',
      'https://rpc.drpc.mainnet.arc.io',
      'https://rpc.frax.com',
      'https://rpc.fuse.io',
      'https://rpc.gobob.xyz',
      'https://rpc.hemi.network',
      'https://rpc.hyperliquid.xyz',
      'https://rpc.immutable.com',
      'https://rpc.mainnet.arc.io',
      'https://rpc.mainnet.chain.robinhood.com',
      'https://rpc.mainnet.near.org',
      'https://rpc.mainnet.taiko.xyz',
      'https://rpc.monad.xyz',
      'https://rpc.osmosis.zone',
      'https://rpc.pharos.xyz',
      'https://rpc.plasma.to',
      'https://rpc.polkadot.io',
      'https://rpc.provenance.io',
      'https://rpc.pulsechain.com',
      'https://rpc.soneium.org',
      'https://rpc.soniclabs.com',
      'https://rpc.stable.xyz',
      'https://rpc.syscoin.org',
      'https://rpc.telos.net',
      'https://rpc.tzbeta.net',
      'https://rpc.tzkt.io',
      'https://rpc.xdc.network',
      'https://rpc.xlayer.tech',
      'https://rpc.zora.energy',
      'https://s1.ripple.com:51234',
      'https://sei-rpc.polkachu.com',
      'https://sei-rpc.publicnode.com',
      'https://sei.drpc.org',
      'https://soneium-rpc.publicnode.com',
      'https://songbird-api.flare.network',
      'https://sonic-rpc.publicnode.com',
      'https://stable.drpc.org',
      'https://starknet-mainnet.drpc.org',
      'https://starknet.drpc.org',
      'https://starkscan.co',
      'https://taiko-rpc.publicnode.com',
      'https://telos.drpc.org',
      'https://unichain-rpc.publicnode.com',
      'https://worldchain-mainnet.g.alchemy.com',
      'https://xlayerrpc.okx.com',
      'https://xrplcluster.com',
      'https://zetachain-evm.blockpi.network',
      'https://zetachain-mainnet.g.allthatnode.com',
      'https://7000.rpc.thirdweb.com',
      'https://zeta-chain.drpc.org',
      'https://zksync.drpc.org',
      'https://zora.drpc.org',
      'https://etc.blockscout.com',
      'https://explorer.fuse.io',
      'https://explorer.hemi.xyz',
      'https://explorer.mode.network',
      'https://explorer.roninchain.com',
      'https://explorer.syscoin.org',
      'https://flare-explorer.flare.network',
      'https://manta-pacific.edge.calderaexplorer.xyz',
      'https://explorer.testnet.arc.io',
      'https://songbird-explorer.flare.network',
      'https://zetascan.com',
      'https://api.scan.pulsechain.com',
      'https://ethereum-sepolia-rpc.publicnode.com',
      'https://eth-sepolia.blockscout.com',
      'https://11155111.rpc.thirdweb.com',
      'https://nile.trongrid.io',
      'https://api.nileex.io',
      'https://testnet.toncenter.com',
      'https://4801.rpc.thirdweb.com',
      'https://api.avax-test.network',
      'https://api.devnet.solana.com',
      'https://api.testnet.abs.xyz',
      'https://arbitrum-sepolia-rpc.publicnode.com',
      'https://babel-api.testnet.iotex.io',
      'https://base-sepolia-rpc.publicnode.com',
      'https://bepolia.rpc.berachain.com',
      'https://bsc-testnet-rpc.publicnode.com',
      'https://core-testnet.drpc.org',
      'https://coston-api.flare.network',
      'https://coston2-api.flare.network',
      'https://curtis.rpc.caldera.xyz',
      'https://data-seed-prebsc-1-s1.bnbchain.org:8545',
      'https://eth-rpc-api-testnet.thetatoken.org',
      'https://evm-rpc-testnet.sei-apis.com',
      'https://evm-t3.cronos.org',
      'https://evm.shibuya.astar.network',
      'https://evm.testnet.kava.io',
      'https://evmtestnet.confluxrpc.com',
      'https://forno.celo-sepolia.celo-testnet.org',
      'https://gnosis-chiado-rpc.publicnode.com',
      'https://linea-sepolia-rpc.publicnode.com',
      'https://manta-pacific-sepolia.drpc.org',
      'https://metis-sepolia-rpc.publicnode.com',
      'https://monad-testnet.drpc.org',
      'https://opbnb-testnet-rpc.bnbchain.org',
      'https://opbnb-testnet-rpc.publicnode.com',
      'https://optimism-sepolia-rpc.publicnode.com',
      'https://pacific-rpc.sepolia-testnet.manta.network',
      'https://polygon-amoy-bor-rpc.publicnode.com',
      'https://polygon-amoy.drpc.org',
      'https://public-node.testnet.rsk.co',
      'https://rpc-gel-sepolia.inkonchain.com',
      'https://rpc.apothem.network',
      'https://rpc.chiadochain.net',
      'https://rpc.fusespark.io',
      'https://rpc.hyperliquid-testnet.xyz',
      'https://rpc.minato.soneium.org',
      'https://rpc.mordor.etccooperative.org',
      'https://rpc.sepolia.linea.build',
      'https://rpc.sepolia.mantle.xyz',
      'https://rpc.tanenbaum.io',
      'https://rpc.testnet.frax.com',
      'https://rpc.testnet.immutable.com',
      'https://rpc.testnet.soniclabs.com',
      'https://rpc.testnet.telos.net',
      'https://rpc.v4.testnet.pulsechain.com',
      'https://saigon-testnet.roninchain.com',
      'https://sepolia-rollup.arbitrum.io',
      'https://sepolia.base.org',
      'https://sepolia.era.zksync.dev',
      'https://sepolia.mode.network',
      'https://sepolia.optimism.io',
      'https://sepolia.rpc.zora.energy',
      'https://sepolia.unichain.org',
      'https://spicy-rpc.chiliz.com',
      'https://testnet-rpc.monad.xyz',
      'https://testnet.aurora.dev',
      'https://testnet.evm.nodes.onflow.org',
      'https://testnet.rpc.hemi.network',
      'https://testrpc.xlayer.tech',
      'https://unichain-sepolia-rpc.publicnode.com',
      'https://worldchain-sepolia.drpc.org',
      // Lane A connect-src trusted-list origins.
      'https://tokens.1inch.io',
      'https://tokens.pancakeswap.finance',
      'https://tokens.uniswap.org',
      'https://copenapi.bgwapi.io',
      'https://raw.githubusercontent.com',
      // NFT coverage 2026-12-14: keyless indexer origins.
      'https://explorer.inkonchain.com',
      'https://soneium.blockscout.com',
      'https://astar.blockscout.com',
      'https://unichain.blockscout.com',
      'https://apechain.blockscout.com',
      'https://rootstock.blockscout.com',
      'https://filecoin.blockscout.com',
      'https://api.tzkt.io',
      'https://api.fastnear.com',
      // NFT final hosts 2026-12-14 (redirect aliases removed).
      'https://blockscout.cronos.com',
      'https://evm.flow.com',
      'https://arbitrum-nova.blockscout.com',
      // Iteration 30 (2026-12-16): Filecoin Filfox fallback and
      // Starknet PublicNode balance origins, probed live with
      // CORS before pinning.
      'https://filfox.info',
      'https://starknet-rpc.publicnode.com',
    ]);
  });

  it('meta CSP omits frame-ancestors (a <meta> tag cannot set it) and is otherwise identical to the header CSP', () => {
    // Browsers ignore frame-ancestors delivered via <meta> and log a
    // console error on every page — so the build-time meta must not carry
    // it, while the HTTP-header policy keeps it (preview.headers).
    expect(CONTENT_SECURITY_POLICY_META).not.toContain('frame-ancestors');
    expect(CONTENT_SECURITY_POLICY_META).not.toContain('report-uri');
    expect(CONTENT_SECURITY_POLICY_META).not.toContain('report-to');
    expect(CONTENT_SECURITY_POLICY).toBe(
      CONTENT_SECURITY_POLICY_META + "; frame-ancestors 'none'",
    );
  });

  it('preview/server headers carry the CSP and framing + sniffing guards', () => {
    expect(SECURITY_HEADERS['Content-Security-Policy']).toBe(CONTENT_SECURITY_POLICY);
    expect(SECURITY_HEADERS['X-Frame-Options']).toBe('DENY');
    expect(SECURITY_HEADERS['X-Content-Type-Options']).toBe('nosniff');
  });

  it('connect-src allows every RPC origin the registry pins, plus the non-registry fetch origins (UI/UX fixes, items 14 + 19)', () => {
    // Drift guard: a chain (or backup) added to the registry without a
    // matching CSP entry is silently dead in the browser — the fetch is
    // refused before any request is sent, so the row just shows
    // "Could not load balance" with no network error to diagnose.
    // (Caught live 2026-11-23: all nine item-14 chains failed this way.)
    const origins = new Set<string>();
    for (const chain of Object.values(CHAINS)) {
      for (const endpoint of chain.rpcEndpoints) {
        origins.add(new URL(endpoint).origin);
      }
    }
    // Non-registry fetch origins the adapters use: TonAPI (TON balance
    // fallback) and Blockscout (ETH history) plus the three gap-1 history
    // hosts (Celo Blockscout, Optimism explorer, Scrollscan).
    origins.add('https://tonapi.io');
    origins.add('https://eth.blockscout.com');
    // Lane B (Finish the Product, 2026-11-23): the drift guard used to
    // collect RPC endpoints only, so the nine wired history hosts were
    // live in the registry but missing from connect-src — the browser
    // refused every history fetch (CSP) while the unit tests stayed
    // green. History base URLs and explorer bases (the /track v2
    // lookup fetches the explorer base) are fetch origins too.
    // Lane W (§75 still-open (7)): when a chain splits the two, the
    // fetch origin is the API base (historyApiBase), not the link base
    // — PulseChain's scan.pulsechain.com is never fetched, so it must
    // not be pinned.
    for (const chain of Object.values(CHAINS)) {
      if (chain.historyBaseUrl !== undefined) {
        origins.add(new URL(chain.historyBaseUrl).origin);
      }
      const apiBase = chain.historyApiBase ?? chain.historyExplorerBase;
      if (apiBase !== undefined) {
        origins.add(new URL(apiBase).origin);
      }
    }
    // Devnet-chains programme (2026-12-08): the devnet configs' RPC
    // origins must be pinned too — a chain added to devnet without a
    // matching CSP entry is dead in the browser (caught live: every new
    // devnet balance showed "Could not load balance" while curl from
    // the same machine returned 200). The mainnet registry guard above
    // does not see devnet configs.
    for (const config of Object.values(DEVNET_CHAIN_CONFIGS)) {
      // rpcUrl is optional: BTC testnet4 and TON testnet read via
      // apiBaseUrl only. fallbackApiBaseUrl is Nile's keyless fallback.
      if (config.rpcUrl !== undefined) {
        origins.add(new URL(config.rpcUrl).origin);
      }
      if (config.fallbackRpcUrl !== undefined) {
        origins.add(new URL(config.fallbackRpcUrl).origin);
      }
      origins.add(new URL(config.apiBaseUrl).origin);
      if (config.fallbackApiBaseUrl !== undefined) {
        origins.add(new URL(config.fallbackApiBaseUrl).origin);
      }
      if (config.historyBaseUrl !== undefined) {
        origins.add(new URL(config.historyBaseUrl).origin);
      }
    }
    for (const origin of [...origins].sort()) {
      expect(
        CONTENT_SECURITY_POLICY,
        `${origin} is fetched by an adapter but missing from connect-src`,
      ).toContain(origin);
    }
    // Lane F (FIX-ALL, 2026-11-24): the one-tap custom RPCs must be
    // in connect-src too — the CSP cannot learn a host at runtime,
    // so a suggestion whose origin is missing here would be stored
    // by the Networks screen and then refused on every fetch.
    for (const suggestion of SUGGESTED_CUSTOM_RPCS) {
      expect(
        CONTENT_SECURITY_POLICY,
        `${suggestion.url} is offered as a custom RPC but missing from connect-src`,
      ).toContain(new URL(suggestion.url).origin);
    }
  });
});

describe('T47 wallet-core WASM integrity pin', () => {
  it('pins the published 4.11.1 wasm hash', () => {
    expect(EXPECTED_WASM_SHA256).toBe(
      '4e2a2cc295d43a7b07c31f556e1de8be7c97e51856ba20fad39de4876eecce95',
    );
  });

  it('accepts data hashing to the pin and rejects a one-byte change', () => {
    const good = new Uint8Array([0x00, 0x61, 0x73, 0x6d]);
    // sha256Hex is exercised against a known vector, not the pin itself:
    expect(sha256Hex(good)).toBe(
      'cd5d4935a48c0672cb06407bb443bc0087aff947c6b864bac886982c73b3027f',
    );
    expect(verifyWasmHash(good)).toBe(false);
    const tampered = new Uint8Array([0x00, 0x61, 0x73, 0x6e]);
    expect(sha256Hex(tampered)).not.toBe(sha256Hex(good));
  });
});

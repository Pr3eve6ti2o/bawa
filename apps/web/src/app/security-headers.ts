// Shared security-header policy for the Bawa Web starter (T47).
//
// One source of truth, used by:
// - vite.config.ts: `preview.headers` (served with `vite preview`) and the
//   build-only CSP <meta> injected into dist/index.html.
// - src/app/security-headers.test.ts: regression tests on the policy text.
// Two exports: CONTENT_SECURITY_POLICY (HTTP header, full policy) and
// CONTENT_SECURITY_POLICY_META (<meta> tag: the same policy minus
// frame-ancestors, which a <meta> tag cannot set — see below).
//
// The policy is strict on purpose: the app loads no third-party script,
// style, font, image or worker resource. Everything except the pinned
// read-only provider fetches below is same-origin.
// Notes per directive:
// - script-src 'self' 'wasm-unsafe-eval' plus the frame-buster hash:
//   'wasm-unsafe-eval' is REQUIRED for
//   WebAssembly.compile/instantiateStreaming (wallet-core WASM) once any CSP
//   is present; it does NOT re-enable eval(). No 'unsafe-inline': the built
//   output has exactly one inline script, the frame-buster in index.html,
//   deliberately placed above the build-injected CSP meta so the meta does
//   not govern it (DECISIONS §50: verified in Chromium 159 — under meta-only
//   delivery it runs and hides the framed page). Under a header CSP the
//   script is allowed ONLY by its SHA-256 hash (Lane W, §75 still-open
//   (11), 2026-11-30 — before the hash it was blocked with one console
//   error per load). The hash whitelists exactly this one script text;
//   any OTHER inline script — including an injected one, which could
//   substitute the displayed receive address and exfiltrate xpubs from
//   localStorage — is still blocked. The framing policy is unchanged:
//   frame-ancestors 'none' + X-Frame-Options: DENY. If index.html's
//   frame-buster text changes, the hash MUST be recomputed — the
//   security-headers test recomputes it from index.html and fails if it
//   drifts (and a stale hash would block the frame-buster under a header
//   CSP, so the test is the tripwire, not the build).
// - style-src 'self' 'unsafe-inline': Tailwind v4 + Radix/sonner use inline
//   style attributes; 'unsafe-inline' in style-src does not execute script.
// - img-src 'self' data: plus the five token-icon origins (token-verify
//   Lane A, 2026-11-24): raw.githubusercontent.com (Trust Wallet
//   Assets logos + Jupiter's list CSVs), assets.coingecko.com +
//   coin-images.coingecko.com (CoinGecko token images), tokens.1inch.io
//   and tokens.pancakeswap.finance (the lists' own logo hosts). A
//   token icon from any other host is never used (see
//   ALLOWED_TOKEN_ICON_HOSTS in wallet/token-verification.ts).
//   Batch 6 (2026-12-12, DECISIONS §104) adds exactly three NFT
//   artwork origins, each probed live before pinning:
//   cache.tonapi.io (TonAPI preview thumbnails), ipfs.io (the
//   gateway Ankr image URLs already use, and the rewrite target
//   for ipfs:// URLs) and arweave.net (the ar:// rewrite target).
//   No wildcard: NFT artwork on any other host renders as a
//   placeholder tile (wallet/nfts/image-url.ts). QR codes are inline SVG (no raster
//   fetch); data: is kept for favicon-style assets. font-src 'self'
//   data:: @fontsource woff2 is self-hosted; data: covers inlined
//   font subsets if any.
// - connect-src 'self' plus the two hundred and sixty-nine pinned provider origins (two hundred and sixty-three https plus six wss origins) plus the seventy TEMPORARY devnet origins (three hundred and thirty-nine origins in total; Filfox and Starknet PublicNode origins added 2026-12-16, iteration 30, each probed live with CORS before pinning; nine Cosmos LCD origins added 2026-12-16, iteration 28, each probed live with CORS before pinning; GeckoTerminal and Jupiter price origins added 2026-12-15, owner decision, keyless legs in price-fallbacks.ts; the Bitstamp origin was removed 2026-12-14 when its chart leg moved to DefiLlama; NFT coverage 2026-12-14 added thirteen keyless indexer origins, each probed live with CORS before pinning; Provenance LCD origin https://provenance-api.polkachu.com pinned 2026-12-13, DECISIONS §128 — it was listed in this comment but missing from connect-src, so Provenance balance/history fetches were CSP-blocked live; price-feed streaming Batch 4, 2026-12-11, added five pinned wss origins — wss://data-stream.binance.vision, wss://stream.bybit.com, wss://ws.okx.com:8443, wss://solana-rpc.publicnode.com, wss://ethereum-rpc.publicnode.com — each live-probed keyless from hard-stone before pinning; the CEX stream is default-on (explicit off disables it), pool legs stay opt-in, and the Solana public default is PublicNode, never the Foundation endpoint (not for production use); icon ingest is build-time, so img-src gains no origin): the
//   same-origin wallet-core.wasm fetch plus the read-only balance/history
//   adapter endpoints — BTC https://mempool.space, ETH
//   https://ethereum-rpc.publicnode.com (RPC) and https://eth.blockscout.com
//   (history), TRX https://api.trongrid.io, TON https://toncenter.com, and
//   Lane A (token-verify, 2026-11-24): the four trusted-list origins —
//   tokens.1inch.io (1inch list), tokens.pancakeswap.finance (PancakeSwap
//   lists), tokens.uniswap.org (Uniswap Default list) and
//   raw.githubusercontent.com (Jupiter's list CSVs + Trust Wallet Assets
//   icons) — each verified live (200 + CORS *) before pinning.
//   Lane T2 (G-1, 2026-11-28) adds the Bitget Agent API origin
//   https://copenapi.bgwapi.io — the browser leg of the token verifier.
//   the token-discovery chains: BSC/Polygon/Arbitrum/Optimism/Base/Avalanche
//   via publicnode.com, Solana https://solana-rpc.publicnode.com (primary)
//   + https://solana.publicnode.com (fallback), Litecoin
//   https://litecoinspace.org, Dogecoin https://sochain.com (primary) +
//   https://api.blockcypher.com (fallback). History for the three wired
//   non-ETH EVM chains (gap 1, Lane D, 2026-11-23): Celo
//   https://celo.blockscout.com, Optimism https://explorer.optimism.io,
//   Scroll https://scrollscan.com. api.mainnet-beta.solana.com
//   was retired by the token-gaps programme (2026-11-22): it 403s browser
//   requests. Price feed: CoinGecko https://api.coingecko.com (keyless public API, on-demand quotes only; the optional free Demo key is sent as a header, never as a URL) and DexScreener https://api.dexscreener.com (keyless public API, the fallback price source for tokens CoinGecko does not list — README showcase + Add Token, item D, 2026-11-23; TonAPI rates for TON Jettons need no new origin, https://tonapi.io is already pinned). Lane C (FINISH THE PRODUCT, 2026-11-23): the CoinGecko fallback chain — CoinLore https://api.coinlore.net (keyless batched native-asset quotes, verified live) and Coinbase https://api.exchange.coinbase.com (keyless, LTC only, verified live); both fetch through price-fallbacks.ts when a CoinGecko quote is stale or missing. Price-fix (2026-12-08): DefiLlama https://coins.llama.fi (keyless public prices API — the fallback for the eight chains no other source covers alone, verified live + CORS * before pinning; token-feed follow-up, 2026-12-08: it also backs the listed-token feed). S4-02 (UI/UX REDO 2, 2026-12-04): Bitstamp was pinned as the second chart fallback for USDC/USDT; removed 2026-12-14 when a live-origin probe found its fetch failing from the wallet origin — the leg now uses DefiLlama's coins chart on the already-pinned coins.llama.fi origin, so no replacement origin was added. Lane 6 (UX-major programme, 2026-11-26): LI.FI https://li.quest (keyless public routing API — swap quotes for the Swap screen; verified live + CORS * before pinning). Swap execution (Lane 2, 2026-11-29): Velora https://api.velora.xyz (keyless public routing API — same-chain swap quotes for the Swap screen; verified live + CORS * before pinning; its fetch was CSP-refused before pinning). Lane C (providers programme, Phase 2, 2026-11-26): gas.zip https://backend.gas.zip (keyless public refuel API — Refuel gas on the Swap screen; verified live before pinning) and STON.fi wss://omni-ws.ston.fi (Omniston RFQ WebSocket — pinned for the SDK add; the socket accepts connections, verified live). Relay goes through a deploy-time proxy whose origin must be added here when VITE_RELAY_PROXY_URL is set — the CSP cannot learn a host at runtime.
//   Lane B (OKX chains, 2026-11-25): four more origins, each live-probed
//   before pinning — Cardano https://api.koios.rest (Koios tip + blocks),
//   Kaspa https://api.hyperliquid.xyz https://api.kaspa.org (blockdag + network), Starknet
//   https://stable.drpc.org https://starknet-mainnet.drpc.org + https://starknet.drpc.org (dRPC
//   public gateways; chainId SN_MAIN verified live, other methods -32601). Superseded 2026-12-26: Starknet registry and connect-src now use PublicNode + Starkscan, Ronin/ZetaChain use thirdweb + zeta-chain.drpc origins, each CORS-probed.
//   UI/UX fixes, item 19 (2026-11-23): the backup RPCs — ETH
//   https://eth.drpc.org (dRPC public gateway; 1RPC was the backup
//   until 2026-11-24, when its shared free tier hit its usage limit
//   and every call returned -32001 "usage limit"; blastapi.io was the
//   first backup but is unreachable from the browser — still TypeError
//   after the CSP fix, and intermittent 403 from curl — so it was
//   dropped 2026-11-23), BTC https://blockstream.info,
//   BSC https://bsc-dataseed.binance.org, Optimism
//   https://mainnet.optimism.io, Avalanche https://api.avax.network, TON
//   balance fallback https://tonapi.io. UI/UX fixes, item 14 (2026-11-23):
//   the nine new Trust Wallet Core chains, primary + backup each —
//   Gnosis https://gnosis-rpc.publicnode.com + https://rpc.gnosischain.com,
//   Celo https://celo-rpc.publicnode.com + https://forno.celo.org, Linea
//   https://linea-rpc.publicnode.com + https://rpc.linea.build, Mantle
//   https://mantle-rpc.publicnode.com + https://rpc.mantle.xyz, Scroll
//   https://scroll-rpc.publicnode.com + https://rpc.scroll.io, opBNB
//   https://opbnb-rpc.publicnode.com +
//   https://opbnb-mainnet-rpc.bnbchain.org, Metis
//   https://metis-rpc.publicnode.com + https://andromeda.metis.io, Aurora
//   https://mainnet.aurora.dev + https://aurora.drpc.org (dRPC public
//   gateway, replacing 1RPC 2026-11-24 for the same usage-limit reason),
//   Fantom https://rpc.fantom.network + https://rpc2.fantom.network + https://fantom-mainnet.gateway.tatum.io (survey follow-through Lane 4, 2026-11-29: Tatum free gateway, keyless, probed live — eth_chainId 0xfa, eth_getLogs caps at 100 blocks; RPC supplement, not history) https://106.rpc.thirdweb.com https://361.rpc.thirdweb.com https://43111.rpc.thirdweb.com https://4689.rpc.thirdweb.com https://480.rpc.thirdweb.com https://50.rpc.thirdweb.com https://57.rpc.thirdweb.com https://60808.rpc.thirdweb.com https://747.rpc.thirdweb.com https://9745.rpc.thirdweb.com https://abstract.drpc.org https://apechain.drpc.org https://api.mainnet.abs.xyz https://api.mainnet.aptoslabs.com https://api.node.glif.io https://api.roninchain.com https://arbitrum-nova-rpc.publicnode.com https://astar.drpc.org https://axelar-rpc.polkachu.com https://axelar-rpc.publicnode.com https://babel-api.mainnet.iotex.io https://berachain-rpc.publicnode.com https://boba-ethereum.gateway.tenderly.co https://celestia-rpc.polkachu.com https://celestia-rpc.publicnode.com https://core.drpc.org https://cosmos-rpc.polkachu.com https://cosmos-rpc.publicnode.com https://cronos-evm-rpc.publicnode.com https://dydx-rpc.polkachu.com https://dydx-rpc.publicnode.com https://etc.etcdesktop.com https://eth-rpc-api.thetatoken.org https://evm-rpc.sei-apis.com https://evm.astar.network https://evm.confluxrpc.com https://evm.confluxrpc.org https://evm.cronos.com https://evm.kava.io https://evmexplorer.velas.com https://flare-api.flare.network https://flare.rpc.thirdweb.com https://fraxtal-rpc.publicnode.com https://fullnode.mainnet.aptoslabs.com https://fuse.drpc.org https://graphql.mainnet.sui.io https://geth-at.etc-network.info https://horizon.stellar.lobstr.co https://horizon.stellar.org https://hyperliquid-rpc.publicnode.com https://infra.originstake.com https://immutable-zkevm.drpc.org https://injective-rpc.polkachu.com https://injective-rpc.publicnode.com https://juno-rpc.polkachu.com https://juno-rpc.publicnode.com https://kava-evm-rpc.publicnode.com https://mainnet-api.4160.nodely.dev https://mainnet-api.algonode.cloud https://mainnet-public.mirrornode.hedera.com https://mainnet.boba.network https://mainnet.era.zksync.io https://mainnet.evm.nodes.onflow.org https://mainnet.mirrornode.hedera.com https://mainnet.mode.network https://mainnet.unichain.org https://manta-pacific.drpc.org https://mode.drpc.org https://monad.drpc.org https://mycrypto.rsk.co https://near.drpc.org https://noble-rpc.polkachu.com https://nova.arbitrum.io https://osmosis-rpc.publicnode.com https://pacific-rpc.manta.network https://pharos.drpc.org https://polkadot-rpc.publicnode.com https://public-node.rsk.co https://provenance-api.polkachu.com https://provenance-rpc.kleomedes.network https://pulsechain-rpc.publicnode.com https://robinhood-rpc.publicnode.com https://robinhood.drpc.org https://2020.rpc.thirdweb.com https://rpc-gel.inkonchain.com https://rpc-noble.keplr.app https://rpc-qnd.inkonchain.com https://rpc.ankr.com https://rpc.apechain.com https://rpc.berachain.com https://rpc.chiliz.com https://rpc.coredao.org https://rpc.drpc.mainnet.arc.io https://rpc.frax.com https://rpc.fuse.io https://rpc.gobob.xyz https://rpc.hemi.network https://rpc.hyperliquid.xyz https://rpc.immutable.com https://rpc.mainnet.arc.io https://rpc.mainnet.chain.robinhood.com https://rpc.mainnet.near.org https://rpc.mainnet.taiko.xyz https://rpc.monad.xyz https://rpc.osmosis.zone https://rpc.pharos.xyz https://rpc.plasma.to https://rpc.polkadot.io https://rpc.provenance.io https://rpc.pulsechain.com https://rpc.soneium.org https://rpc.soniclabs.com https://rpc.stable.xyz https://rpc.syscoin.org https://rpc.telos.net https://rpc.tzbeta.net https://rpc.tzkt.io https://rpc.xdc.network https://rpc.xlayer.tech https://rpc.zora.energy https://s1.ripple.com:51234 https://sei-rpc.polkachu.com https://sei-rpc.publicnode.com https://sei.drpc.org https://soneium-rpc.publicnode.com https://songbird-api.flare.network https://sonic-rpc.publicnode.com https://taiko-rpc.publicnode.com https://telos.drpc.org https://unichain-rpc.publicnode.com https://worldchain-mainnet.g.alchemy.com https://xlayerrpc.okx.com https://xrplcluster.com https://7000.rpc.thirdweb.com https://zeta-chain.drpc.org https://zksync.drpc.org https://zora.drpc.org https://etc.blockscout.com https://explorer.fuse.io https://explorer.hemi.xyz https://explorer.mode.network https://explorer.roninchain.com https://explorer.syscoin.org https://flare-explorer.flare.network https://manta-pacific.edge.calderaexplorer.xyz https://explorer.testnet.arc.io https://songbird-explorer.flare.network https://zetascan.com. The ten Blockscout-v2 explorer bases above (mode, manta, ronin, fuse, syscoin, songbird, etc, flare, zetachain, hemi) serve the /track lookups, probed live 2026-11-24. Lane 80-APP (2026-11-24): the 122 origins above are the sixty-two expanded chains' primary + backup RPC endpoints. Lane B
//   (Finish the Product, 2026-11-23): the nine newly-wired history
//   hosts — Optimism https://explorer.optimism.io, Scroll
//   https://scrollscan.com, Celo https://celo.blockscout.com, Aurora
//   https://explorer.aurora.dev, Avalanche + Mantle via Routescan
//   https://api.routescan.io, Polygon https://polygon.blockscout.com,
//   Base https://base.blockscout.com, Arbitrum
//   https://arbitrum.blockscout.com. Fix-All Lane A (2026-11-24): four
//   more origins, each live-probed before pinning — TRX TronScan
//   balance/history fallback https://apilist.tronscanapi.com, TRX
//   PublicNode full-node backup https://tron-rpc.publicnode.com, Linea
//   history via Etherscan V2 https://api.etherscan.io plus its
//   explorer base https://lineascan.build (the /track lookup fetches
//   the explorer base, so it is a fetch origin too). Gnosis history
//   (2026-11-28): https://gnosisscan.io — Etherscan v1 API and explorer
//   base in one origin, probed live in headless Chromium (plain curl
//   is 403 Cloudflare). The same lane
//   also replaced the two dead 1RPC backups (usage limit -32001,
//   2026-11-24) with dRPC: ETH https://eth.drpc.org, Aurora
//   https://aurora.drpc.org — both verified live returning Vitalik's
//   exact on-chain balance; https://1rpc.io is no longer pinned.
//   Lane 1A (Deep Verification Phase 1, 2026-12-01) adds three
//   more second-RPC origins, each verified live (eth_chainId
//   returns the chain) before pinning: Polygon
//   https://polygon.drpc.org (0x89), Arbitrum
//   https://arb1.arbitrum.io (0xa4b1), Base
//   https://mainnet.base.org (0x2105).
//   Payment-allowlist Lane B1 (Starknet, 2026-12-04) adds one origin:
//   https://starkscan.co — Starknet history via its keyless JSON-RPC
//   (starknet_getEvents), probed live 8/8 HTTP 200 with real Transfer
//   events, cursor pagination and CORS *. It is the Starknet history
//   adapter's only origin; without it the browser refuses the fetch
//   (CSP) and Starknet payments never detect — caught live in the
//   payer-page demo, where every poll failed with a network error
//   while curl from the same machine returned 200.
//   dogechain.info was pinned and then removed in the same lane: it
//   sends no CORS headers, so a browser can never fetch it (CDP
//   round 2: the same URL 200s in Node and ERR_FAILEDs in the
//   browser) — see the DOGE adapter header for the full evidence.
//   hosts were live-probed before pinning; without them the browser
//   refuses the history fetch (CSP) and the chain shows "history
//   unavailable" even though the adapter is wired — caught live in
//   CDP 2026-11-23. A chain or backup added to the registry without a
//   matching entry here is dead in the browser — CSP refuses the fetch
//   before any request is sent — so the security-headers test pins
//   every registry origin (drift guard). Lane W (§75 still-open (7),
//   2026-11-30): PulseChain's /track lookup fetches
//   https://api.scan.pulsechain.com (its Blockscout v2 API host —
//   scan.pulsechain.com 404s /api/v2/*, probed live); the link base
//   scan.pulsechain.com is never fetched, so it is not pinned.
//   TEMPORARY devnet mode (Lane D, 2026-11-22): six more origins for the
//   test networks — ETH Sepolia https://ethereum-sepolia-rpc.publicnode.com
//   (RPC), https://eth-sepolia.blockscout.com (history) and
//   https://11155111.rpc.thirdweb.com (viem’s Sepolia default, Lane T2 G-2), TRX Nile
//   https://nile.trongrid.io and https://api.nileex.io (fallback), TON
//   testnet https://testnet.toncenter.com. BTC testnet4 needs no new
//   origin (same https://mempool.space host). Without these, the browser
//   refuses every devnet fetch and devnet mode is dead in the app even
//   though the endpoints answer curl. Devnet-chains programme
//   (2026-12-08): sixty-three more origins — the primary + fallback
//   testnet RPC of each of the 51 new EVM testnets plus Solana devnet
//   (https://api.devnet.solana.com). Caught live: the new chains were
//   wired and unit-green, but every new devnet balance showed "Could
//   not load balance" in the browser while curl returned 200 — the
//   mainnet-registry drift guard does not see devnet configs, so the
//   test now guards them too. Bug Hunt 2 (2026-12-08): one more —
//   World Chain Sepolia's replacement RPC
//   https://4801.rpc.thirdweb.com (the dRPC endpoint it replaces
//   answers chain id but refuses eth_getBalance). Devnet is TEMPORARY: the removal
//   checklist in docs/DECISIONS.md reverts this line and the test to the
//   231 mainnet origins.
//   Lane F (FIX-ALL, 2026-11-24): two more mainnet origins for the
//   one-tap custom RPCs on the Networks screen — Flashbots
//   https://rpc.flashbots.net and dRPC https://eth.drpc.org, both
//   keyless public ETH gateways verified live (eth_chainId 0x1 +
//   eth_blockNumber at the live tip). The CSP is baked into the built
//   index.html and cannot learn a new host at runtime, so a custom
//   RPC outside this list would be stored but refused on every fetch
//   — the Networks screen only accepts origins in this list (see
//   isCustomRpcOriginUsable in wallet/chains.ts) and the test below
//   pins the suggestion origins here. Rejected the same day:
//   LlamaRPC (HTTP 525), Ankr public (now keyed), Cloudflare-eth
//   (refuses eth_blockNumber).
//   Lane A (FIX-ALL, 2026-11-24) removed 1rpc.io from this list: both
//   1RPC backups returned -32001 usage-limit and were replaced by dRPC.
//   No other origin, no wildcard. Explorer links (tronscan.org,
//   tonviewer.com) are plain links, not fetches, so they need no entry.
// - object-src 'none', base-uri 'self': no plugins, no <base> hijack.
// - frame-ancestors 'none' lives ONLY in the HTTP-header policy
//   (CONTENT_SECURITY_POLICY): browsers ignore it — and log a console error
//   — when the policy is delivered via a <meta> tag, so the meta policy
//   (CONTENT_SECURITY_POLICY_META) omits it. It is enforced as an HTTP header
//   (preview.headers); GitHub Pages sends no custom headers, so the Pages
//   deployment has no enforceable frame-ancestors location in this repo —
//   see README.md. X-Frame-Options is header-only and covers older browsers.
// Providers Phase 2, Lane A (2026-11-26): the WalletConnect origins
// (wss://relay.walletconnect.org, https://verify.walletconnect.org,
// https://verify.walletconnect.com) were removed with the feature —
// no Reown Cloud projectId exists, so the relay never connects and
// the screen, client and @walletconnect/* dependencies were deleted
// rather than shipped dead. Nothing in the app fetches them now.
// SHA-256 hash of the exact frame-buster inline script text in
// index.html (the text between <script> and </script>, including its
// leading/trailing whitespace), base64. Allowlisted in script-src so
// the frame-buster runs under a header CSP without a console error
// (Lane W, §75 still-open (11), 2026-11-30). Computed with:
//   node -e "const fs=require('node:fs'),c=require('node:crypto');
//   const m=fs.readFileSync('index.html','utf8').match(/<script>([\s\S]*?)<\/script>/);
//   consoleLog(c.createHash('sha256').update(m[1],'utf8').digest('base64'))"
// If the script text in index.html changes, recompute this — the
// security-headers test recomputes it from index.html and fails on
// drift, and a stale hash blocks the frame-buster under a header CSP.
export const FRAME_BUSTER_SCRIPT_SHA256 =
  "'sha256-Ki2KDTKzUrMRwVUr1+NToNc2kvk3aQpbVWONtBIDzps='";

const CSP_DIRECTIVES = [
  "default-src 'self'",
  `script-src 'self' 'wasm-unsafe-eval' ${FRAME_BUSTER_SCRIPT_SHA256}`,
  "style-src 'self' 'unsafe-inline'",
  "img-src 'self' data: https://raw.githubusercontent.com https://assets.coingecko.com https://coin-images.coingecko.com https://tokens.1inch.io https://tokens.pancakeswap.finance https://cache.tonapi.io https://ipfs.io https://arweave.net",
  "font-src 'self' data:",
  "connect-src 'self' https://mempool.space https://ethereum-rpc.publicnode.com https://eth.drpc.org https://rpc.flashbots.net https://eth.blockscout.com https://explorer.optimism.io https://scrollscan.com https://celo.blockscout.com https://explorer.aurora.dev https://api.routescan.io https://polygon.blockscout.com https://base.blockscout.com https://bscscan.com https://bsc-mainnet.nodereal.io https://arbitrum.blockscout.com https://api.etherscan.io https://lineascan.build https://gnosisscan.io https://api.trongrid.io https://apilist.tronscanapi.com https://tron-rpc.publicnode.com https://toncenter.com https://api.coingecko.com https://api.dexscreener.com https://api.coinlore.net https://coins.llama.fi https://api.geckoterminal.com https://api.jup.ag https://api.exchange.coinbase.com https://li.quest https://api.velora.xyz https://backend.gas.zip wss://omni-ws.ston.fi https://bsc-rpc.publicnode.com https://polygon-bor-rpc.publicnode.com https://polygon.drpc.org https://arbitrum-rpc.publicnode.com https://arb1.arbitrum.io https://optimism-rpc.publicnode.com https://base-rpc.publicnode.com https://mainnet.base.org https://avalanche-rpc.publicnode.com https://solana-rpc.publicnode.com https://solana.publicnode.com https://litecoinspace.org https://sochain.com https://api.blockcypher.com https://blockstream.info https://bsc-dataseed.binance.org https://bsc-dataseed1.defibit.io https://mainnet.optimism.io https://api.avax.network https://tonapi.io https://gnosis-rpc.publicnode.com https://rpc.gnosischain.com https://celo-rpc.publicnode.com https://forno.celo.org https://linea-rpc.publicnode.com https://rpc.linea.build https://mantle-rpc.publicnode.com https://rpc.mantle.xyz https://scroll-rpc.publicnode.com https://rpc.scroll.io https://opbnb-rpc.publicnode.com https://opbnb-mainnet-rpc.bnbchain.org https://metis-rpc.publicnode.com https://andromeda.metis.io https://mainnet.aurora.dev https://aurora.drpc.org https://rpc.fantom.network https://rpc2.fantom.network https://fantom-mainnet.gateway.tatum.io https://106.rpc.thirdweb.com https://361.rpc.thirdweb.com https://43111.rpc.thirdweb.com https://4689.rpc.thirdweb.com https://480.rpc.thirdweb.com https://50.rpc.thirdweb.com https://57.rpc.thirdweb.com https://60808.rpc.thirdweb.com https://747.rpc.thirdweb.com https://9745.rpc.thirdweb.com https://abstract.drpc.org https://apechain.drpc.org https://api.hyperliquid.xyz https://api.kaspa.org https://api.koios.rest https://api.mainnet.abs.xyz https://api.mainnet.aptoslabs.com https://api.node.glif.io https://api.roninchain.com https://arbitrum-nova-rpc.publicnode.com https://astar.drpc.org https://axelar-rpc.polkachu.com https://axelar-rpc.publicnode.com https://babel-api.mainnet.iotex.io https://berachain-rpc.publicnode.com https://boba-ethereum.gateway.tenderly.co https://celestia-rpc.polkachu.com https://celestia-rpc.publicnode.com https://core.drpc.org https://cosmos-rpc.polkachu.com https://cosmos-rpc.publicnode.com https://cronos-evm-rpc.publicnode.com https://dydx-rpc.polkachu.com https://dydx-rpc.publicnode.com https://etc.etcdesktop.com https://eth-rpc-api.thetatoken.org https://evm-rpc.sei-apis.com https://evm.astar.network https://evm.confluxrpc.com https://evm.confluxrpc.org https://evm.cronos.com https://evm.kava.io https://evmexplorer.velas.com https://flare-api.flare.network https://flare.rpc.thirdweb.com https://fraxtal-rpc.publicnode.com https://fullnode.mainnet.aptoslabs.com https://fullnode.mainnet.sui.io https://fuse.drpc.org https://graphql.mainnet.sui.io https://geth-at.etc-network.info https://horizon.stellar.lobstr.co https://horizon.stellar.org https://hyperliquid-rpc.publicnode.com https://infra.originstake.com https://immutable-zkevm.drpc.org https://injective-rpc.polkachu.com https://injective-rpc.publicnode.com https://juno-rpc.polkachu.com https://juno-rpc.publicnode.com https://kava-evm-rpc.publicnode.com https://mainnet-api.4160.nodely.dev https://mainnet-api.algonode.cloud https://mainnet-public.mirrornode.hedera.com https://mainnet.boba.network https://mainnet.era.zksync.io https://mainnet.evm.nodes.onflow.org https://mainnet.mirrornode.hedera.com https://mainnet.mode.network https://mainnet.unichain.org https://manta-pacific.drpc.org https://mode.drpc.org https://monad.drpc.org https://mycrypto.rsk.co https://near.drpc.org https://noble-rpc.polkachu.com https://nova.arbitrum.io https://osmosis-rpc.publicnode.com https://pacific-rpc.manta.network https://pharos.drpc.org https://polkadot-rpc.publicnode.com https://public-node.rsk.co https://provenance-api.polkachu.com https://cosmos-api.polkachu.com https://osmosis-api.polkachu.com https://injective-api.polkachu.com https://celestia-api.polkachu.com https://dydx-api.polkachu.com https://sei-api.polkachu.com https://axelar-api.polkachu.com https://noble-api.polkachu.com https://juno-api.polkachu.com https://cosmos-rest.publicnode.com https://osmosis-rest.publicnode.com https://injective-rest.publicnode.com https://celestia-rest.publicnode.com https://dydx-rest.publicnode.com https://sei-rest.publicnode.com https://axelar-rest.publicnode.com https://api.noble.xyz https://juno-rest.publicnode.com https://provenance-rpc.kleomedes.network https://pulsechain-rpc.publicnode.com https://robinhood-rpc.publicnode.com https://robinhood.drpc.org https://ronin.drpc.org https://2020.rpc.thirdweb.com https://rpc-gel.inkonchain.com https://rpc-noble.keplr.app https://rpc-qnd.inkonchain.com https://rpc.ankr.com https://rpc.apechain.com https://rpc.berachain.com https://rpc.chiliz.com https://rpc.coredao.org https://rpc.drpc.mainnet.arc.io https://rpc.frax.com https://rpc.fuse.io https://rpc.gobob.xyz https://rpc.hemi.network https://rpc.hyperliquid.xyz https://rpc.immutable.com https://rpc.mainnet.arc.io https://rpc.mainnet.chain.robinhood.com https://rpc.mainnet.near.org https://rpc.mainnet.taiko.xyz https://rpc.monad.xyz https://rpc.osmosis.zone https://rpc.pharos.xyz https://rpc.plasma.to https://rpc.polkadot.io https://rpc.provenance.io https://rpc.pulsechain.com https://rpc.soneium.org https://rpc.soniclabs.com https://rpc.stable.xyz https://rpc.syscoin.org https://rpc.telos.net https://rpc.tzbeta.net https://rpc.tzkt.io https://rpc.xdc.network https://rpc.xlayer.tech https://rpc.zora.energy https://s1.ripple.com:51234 https://sei-rpc.polkachu.com https://sei-rpc.publicnode.com https://sei.drpc.org https://soneium-rpc.publicnode.com https://songbird-api.flare.network https://sonic-rpc.publicnode.com https://stable.drpc.org https://starknet-mainnet.drpc.org https://starknet.drpc.org https://starkscan.co https://taiko-rpc.publicnode.com https://telos.drpc.org https://unichain-rpc.publicnode.com https://worldchain-mainnet.g.alchemy.com https://xlayerrpc.okx.com https://xrplcluster.com https://zetachain-evm.blockpi.network https://zetachain-mainnet.g.allthatnode.com https://7000.rpc.thirdweb.com https://zeta-chain.drpc.org https://zksync.drpc.org https://zora.drpc.org https://etc.blockscout.com https://explorer.fuse.io https://explorer.hemi.xyz https://explorer.mode.network https://explorer.roninchain.com https://explorer.syscoin.org https://flare-explorer.flare.network https://manta-pacific.edge.calderaexplorer.xyz https://explorer.testnet.arc.io https://songbird-explorer.flare.network https://zetascan.com https://api.scan.pulsechain.com https://ethereum-sepolia-rpc.publicnode.com https://eth-sepolia.blockscout.com https://11155111.rpc.thirdweb.com https://nile.trongrid.io https://api.nileex.io https://testnet.toncenter.com https://4801.rpc.thirdweb.com https://api.avax-test.network https://api.devnet.solana.com https://api.testnet.abs.xyz https://arbitrum-sepolia-rpc.publicnode.com https://babel-api.testnet.iotex.io https://base-sepolia-rpc.publicnode.com https://bepolia.rpc.berachain.com https://bsc-testnet-rpc.publicnode.com https://core-testnet.drpc.org https://coston-api.flare.network https://coston2-api.flare.network https://curtis.rpc.caldera.xyz https://data-seed-prebsc-1-s1.bnbchain.org:8545 https://eth-rpc-api-testnet.thetatoken.org https://evm-rpc-testnet.sei-apis.com https://evm-t3.cronos.org https://evm.shibuya.astar.network https://evm.testnet.kava.io https://evmtestnet.confluxrpc.com https://forno.celo-sepolia.celo-testnet.org https://gnosis-chiado-rpc.publicnode.com https://linea-sepolia-rpc.publicnode.com https://manta-pacific-sepolia.drpc.org https://metis-sepolia-rpc.publicnode.com https://monad-testnet.drpc.org https://opbnb-testnet-rpc.bnbchain.org https://opbnb-testnet-rpc.publicnode.com https://optimism-sepolia-rpc.publicnode.com https://pacific-rpc.sepolia-testnet.manta.network https://polygon-amoy-bor-rpc.publicnode.com https://polygon-amoy.drpc.org https://public-node.testnet.rsk.co https://rpc-gel-sepolia.inkonchain.com https://rpc.apothem.network https://rpc.chiadochain.net https://rpc.fusespark.io https://rpc.hyperliquid-testnet.xyz https://rpc.minato.soneium.org https://rpc.mordor.etccooperative.org https://rpc.sepolia.linea.build https://rpc.sepolia.mantle.xyz https://rpc.tanenbaum.io https://rpc.testnet.frax.com https://rpc.testnet.immutable.com https://rpc.testnet.soniclabs.com https://rpc.testnet.telos.net https://rpc.v4.testnet.pulsechain.com https://saigon-testnet.roninchain.com https://sepolia-rollup.arbitrum.io https://sepolia.base.org https://sepolia.era.zksync.dev https://sepolia.mode.network https://sepolia.optimism.io https://sepolia.rpc.zora.energy https://sepolia.unichain.org https://spicy-rpc.chiliz.com https://testnet-rpc.monad.xyz https://testnet.aurora.dev https://testnet.evm.nodes.onflow.org https://testnet.rpc.hemi.network https://testrpc.xlayer.tech https://unichain-sepolia-rpc.publicnode.com https://worldchain-sepolia.drpc.org https://tokens.1inch.io https://tokens.pancakeswap.finance https://tokens.uniswap.org https://copenapi.bgwapi.io https://raw.githubusercontent.com https://explorer.inkonchain.com https://soneium.blockscout.com https://astar.blockscout.com https://unichain.blockscout.com https://apechain.blockscout.com https://rootstock.blockscout.com https://filecoin.blockscout.com https://api.tzkt.io https://api.fastnear.com https://blockscout.cronos.com https://evm.flow.com https://arbitrum-nova.blockscout.com wss://data-stream.binance.vision wss://stream.bybit.com wss://ws.okx.com:8443 wss://solana-rpc.publicnode.com wss://ethereum-rpc.publicnode.com https://filfox.info https://starknet-rpc.publicnode.com",




  "object-src 'none'",
  "base-uri 'self'",
  "form-action 'self'",
];

// HTTP-header policy: the full policy, including frame-ancestors 'none'.
// Enforced wherever the app is served with headers (vite preview via
// SECURITY_HEADERS below). GitHub Pages sends no custom headers, so on the
// production Pages host there is no enforceable frame-ancestors location
// in this repo — the <meta> tag cannot supply it.
export const CONTENT_SECURITY_POLICY = [
  ...CSP_DIRECTIVES,
  "frame-ancestors 'none'",
].join('; ');

// <meta>-delivered policy: identical to the header policy minus
// frame-ancestors, which a <meta> tag cannot set — Chrome logs
// "The Content Security Policy directive 'frame-ancestors' is ignored
// when delivered via a <meta> element" for every page that carries it.
// No other directive in this policy is in the set browsers ignore in a
// <meta> (frame-ancestors, report-uri, report-to), so nothing else is
// dropped here.
export const CONTENT_SECURITY_POLICY_META = CSP_DIRECTIVES.join('; ');

export const SECURITY_HEADERS: Record<string, string> = {
  'Content-Security-Policy': CONTENT_SECURITY_POLICY,
  'X-Content-Type-Options': 'nosniff',
  'X-Frame-Options': 'DENY',
  'Referrer-Policy': 'no-referrer',
};

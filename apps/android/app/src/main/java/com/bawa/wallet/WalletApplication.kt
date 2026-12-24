package com.bawa.wallet

import android.app.Application
import androidx.room.Room
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.bawa.wallet.data.AppDatabase
import com.bawa.wallet.data.BalanceService
import com.bawa.wallet.history.HistoryService
import com.bawa.wallet.prices.PriceService
import com.bawa.wallet.send.SendService
import com.bawa.wallet.swap.SwapService
import com.bawa.wallet.tokens.TokenRepository
import com.bawa.wallet.vault.AndroidKeystoreProvider
import com.bawa.wallet.vault.Vault
import java.io.File

/** Service container: one Room database, one vault file, plain services. */
class WalletApplication : Application(), ImageLoaderFactory {
    lateinit var db: AppDatabase
        private set
    lateinit var tokenRepository: TokenRepository
        private set
    lateinit var balanceService: BalanceService
        private set
    lateinit var historyService: HistoryService
        private set
    lateinit var priceService: PriceService
        private set
    // G30: the cost-basis accounting service (journal + backfill +
    // FIFO rebuild). Constructed in onCreate — it needs the db,
    // the history/market services and prefs.
    lateinit var accountingService: com.bawa.wallet.accounting.AccountingService
        private set
    // D6 perf: services are lazy. Eager construction loaded
    // ~30 service classes (and built the market/NFT/FX/
    // token-security OkHttp clients) inside Application
    // init, before the first frame — on the Welcome/Unlock
    // cold path where none of them can run yet. First use
    // constructs exactly the same singleton; identity and
    // behaviour are unchanged after that.
    val sendService by lazy { SendService() }
    val swapService by lazy { SwapService() }
    val marketService by lazy {
        // Batch 1: persistent chart cache in the app's
        // private files dir (hashed names, prices only).
        com.bawa.wallet.market.MarketService(
            chartCacheStore = com.bawa.wallet.market.ChartCacheStore(
                java.io.File(filesDir, "chart-cache"),
            ),
        )
    }
    // PR-2: the token Security section's reads (Blockscout
    // holders, owner() eth_call, SPL mint authorities) — all
    // keyless, beside MarketService as the plan scopes it.
    val tokenSecurityService by lazy {
        com.bawa.wallet.market.TokenSecurityService(budget = marketService.budget)
    }
    val approvalsService by lazy { com.bawa.wallet.approvals.ApprovalsService() }
    // G29: the scoped DeFi positions reader (Aave v3 / Lido /
    // Uniswap v3, Ethereum mainnet) — prices through the app's
    // existing keyless route. The lambda reads priceService at
    // call time (post-onCreate), never at construction.
    val positionsService by lazy {
        com.bawa.wallet.positions.PositionsService(
            priceFor = { keys ->
                priceService.fetchPrices(
                    listOf(com.bawa.wallet.chains.Chain.ETHEREUM), keys,
                )
            },
        )
    }
    // SA-03: instant key sealed under a Keystore key;
    // legacy plaintext migrates on first read.
    private val openSeaKeyStorage by lazy {
        com.bawa.wallet.nft.OpenSeaKeyStorage.android(prefs)
    }
    val nftService by lazy {
        com.bawa.wallet.nft.NftService(
            openSeaKey = { openSeaKeyStorage.read() },
            saveOpenSeaKey = { key -> openSeaKeyStorage.save(key) },
            // DR-03: mint cooldown deadline (epoch ms only,
            // no key material) in plain prefs, so it survives
            // process death beside the sealed key.
            loadMintCooldownUntilMs = {
                prefs.getLong("opensea_mint_cooldown_until_ms", 0L)
            },
            saveMintCooldownUntilMs = { untilMs ->
                prefs.edit()
                    .putLong("opensea_mint_cooldown_until_ms", untilMs)
                    .apply()
            },
            // Batch4: keyless OpenSea slug discovery
            // (GET /api/v2/chains, no key sent), cached 7d;
            // tokenURI metadata enrichment with a 30d cache.
            // Public metadata only in both caches.
            slugDiscovery = {
                com.bawa.wallet.nft.NftService.fetchOpenSeaChainSlugs()
            },
            loadSlugCache = { prefs.getString("opensea_slug_cache", null) },
            saveSlugCache = { value ->
                prefs.edit().putString("opensea_slug_cache", value).apply()
            },
            metadataEnricher = { chain, item ->
                com.bawa.wallet.nft.NftEnrichment.enrich(chain, item)
            },
            loadEnrichCache = { prefs.getString("nft_enrich_cache", null) },
            saveEnrichCache = { value ->
                prefs.edit().putString("nft_enrich_cache", value).apply()
            },
        )
    }
    val fxRateService by lazy { com.bawa.wallet.fx.FxRateService() }

    val btcService by lazy { com.bawa.wallet.nonevm.BtcService() }

    // R7 (UPSTREAM-DATA Batch 3): the five UTXO chains. LTC reuses
    // the esplora-shaped BtcService against litecoinspace.org;
    // DOGE/DASH read BlockCypher; BCH reads Blockchair; ZEC
    // reads SoChain v3 (balance only — no send path).
    val ltcService by lazy {
        com.bawa.wallet.nonevm.BtcService(
            com.bawa.wallet.nonevm.UtxoExplorerEndpoints.LITECOINSPACE,
        )
    }
    val bchService by lazy { com.bawa.wallet.nonevm.BlockchairService() }
    val dogeService by lazy { com.bawa.wallet.nonevm.BlockCypherService("doge") }
    val dashService by lazy { com.bawa.wallet.nonevm.BlockCypherService("dash") }
    val zecService by lazy { com.bawa.wallet.nonevm.SoChainService() }

    val solService by lazy { com.bawa.wallet.nonevm.SolService() }
    // R1 (UPSTREAM-DATA Batch 4a): the eight Cosmos chains —
    // one LCD client per chain (primary + verified fallback
    // hosts where a second one exists; see CosmosEndpoints).
    val cosmosServiceByKind: Map<String, com.bawa.wallet.nonevm.CosmosService> by lazy {
        com.bawa.wallet.nonevm.CosmosChains.ALL.associate { chain ->
            chain.kind to com.bawa.wallet.nonevm.CosmosService(chain)
        }
    }
    // R2/R3 (UPSTREAM-DATA Batch 4b): TON and Tron — one
    // client each (keyless public endpoints; see
    // TonEndpoints / TronEndpoints).
    val tonService by lazy { com.bawa.wallet.nonevm.TonService() }
    val tronService by lazy { com.bawa.wallet.nonevm.TronService() }
    // R4/R5 (UPSTREAM-DATA Batch 4c): Sui (GraphQL) and Aptos
    // (fullnode REST) — one client each (keyless public
    // endpoints; see SuiEndpoints / AptosEndpoints).
    val suiService by lazy { com.bawa.wallet.nonevm.SuiService() }
    val aptosService by lazy { com.bawa.wallet.nonevm.AptosService() }
    // R6 (UPSTREAM-DATA Batch 4d): the six remaining singles —
    // one client each (keyless public endpoints; see the
    // per-family Endpoints objects).
    val xrpService by lazy { com.bawa.wallet.nonevm.XrpService() }
    val nearService by lazy { com.bawa.wallet.nonevm.NearService() }
    val stellarService by lazy { com.bawa.wallet.nonevm.StellarService() }
    val algorandService by lazy { com.bawa.wallet.nonevm.AlgorandService() }
    val polkadotService by lazy { com.bawa.wallet.nonevm.PolkadotService() }
    val cardanoService by lazy { com.bawa.wallet.nonevm.CardanoService() }
    // G24: Jupiter's keyless tier (lite-api) — no API key exists
    // or is ever embedded; see swap/JupiterClient.kt.
    val jupiterClient by lazy { com.bawa.wallet.swap.JupiterClient() }
    val keystoreProvider = AndroidKeystoreProvider

    val vaultFile: File by lazy { File(filesDir, "vault.json") }
    val prefs by lazy { getSharedPreferences(SettingsPrefs.NAME, MODE_PRIVATE) }

    override fun onCreate() {
        super.onCreate()
        // B25: install user-added custom networks before anything
        // reads Chain.ALL.
        // BUGFIX B4b (CORE-017/172): the StrongBox alias marker.
        com.bawa.wallet.vault.AndroidKeystoreProvider.prefs = prefs
        com.bawa.wallet.chains.CustomChains.install(prefs)
        // IMPORTEDB8 (A5): install the per-chain RPC overrides
        // before anything constructs an RpcClient.
        com.bawa.wallet.chains.RpcOverrides.install(
            com.bawa.wallet.chains.RpcOverrides.load(
                prefs,
                allowCleartextLocal = (applicationInfo.flags and
                    android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0,
            ),
        )
        // Schema policy: explicit migrations only (ALL_MIGRATIONS,
        // currently 1->8). There is deliberately NO destructive
        // fallback — a missing migration must fail loudly rather
        // than wipe the user's local data. (An earlier comment
        // here claimed a destructive fallback was installed and
        // acceptable; none ever was — corrected by AUD-059.)
        db = Room.databaseBuilder(this, AppDatabase::class.java, AppDatabase.NAME)
            .addMigrations(*com.bawa.wallet.data.ALL_MIGRATIONS)
            .build()
        tokenRepository = TokenRepository(db)
        balanceService = BalanceService(db)
        historyService = HistoryService(db)
        priceService = PriceService(db)
        accountingService = com.bawa.wallet.accounting.AccountingService(
            db, historyService, marketService, prefs,
        )
    }

    fun vaultExists(): Boolean = Vault.exists(vaultFile)
    fun loadVault(): Vault = Vault.load(vaultFile)

    /**
     * JOB5-PRACTICES #26: the ONE configured Coil ImageLoader for the
     * whole app (previously every call site silently used Coil's
     * default singleton). The values below are exactly Coil 2.7.0's
     * own defaults, made explicit — memory cache 25% of the app's
     * available memory, disk cache 2% of cacheDir under image_cache —
     * so behaviour is unchanged: NFT/token loads keep the sizes the
     * QA-009 bounded requests in Collectibles.kt ask for, and
     * crossfade stays at Coil's default (off; no call site requests
     * it). Any future cache-policy change happens HERE, once.
     */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            // Batch 9: artwork/icon URLs are untrusted
            // (indexer, metadata, search supplied) and load
            // automatically. The house client bounds the call
            // and its redirect guard keeps every hop https on
            // a public host — a public art host can no longer
            // 302 the loader onto the LAN, and cleartext art
            // stays refused exactly as the network config
            // already refused it.
            .okHttpClient {
                com.bawa.wallet.net.HouseHttp.client(
                    10, 15, publicHostsOnly = true,
                )
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizePercent(0.02)
                    .build()
            }
            .build()
}

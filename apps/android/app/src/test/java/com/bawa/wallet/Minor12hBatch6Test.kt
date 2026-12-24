package com.bawa.wallet

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.ActivityFeed
import com.bawa.wallet.history.BlockscoutClient
import com.bawa.wallet.market.CoinGeckoPolicy
import com.bawa.wallet.market.TokenSecurityService
import com.bawa.wallet.tokens.TokenRegistry
import com.bawa.wallet.ui.AdaptiveLayoutPolicy
import com.bawa.wallet.ui.AssetFamily
import com.bawa.wallet.ui.ReceiveAssets
import com.bawa.wallet.ui.TokenSecurityPolicy
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal

/**
 * Batch 6 (minor12h deepen): registry families, batch-5
 * minors, GT holders, history fallback, geometries.
 * Registry candidates: CoinGecko platforms + LI.FI list,
 * every added entry verified on-chain symbol/decimals/name
 * 19 Dec 2026 (minor12h/batch6/verified-candidates.json).
 * History: Ethereum Blockscout address reads 500 live;
 * Routescan keyless answers. GT token-info holders probed
 * keyless on BSC/Ethereum/Solana the same day.
 */
class Minor12hBatch6Test {

    private val json = Json { ignoreUnknownKeys = true }

    // ---- registry families ----

    @Test
    fun registryGrewByVerifiedMembersOnly() {
        assertEquals(116, TokenRegistry.BUNDLED.size) // fixall Batch B: +PEPE/SHIB canonical
        val bySymbol = TokenRegistry.BUNDLED.groupingBy { it.symbol }.eachCount()
        assertEquals(8, bySymbol["AAVE"])
        assertEquals(1, bySymbol["AAVE.e"])
        assertEquals(25, bySymbol["LINK"])
        assertEquals(1, bySymbol["LINK.e"])
        assertEquals(10, bySymbol["UNI"])
        assertEquals(1, bySymbol["UNI.e"])
        // No duplicate identity anywhere in the registry.
        val keys = TokenRegistry.BUNDLED.map { it.chainId to it.contract.lowercase() }
        assertEquals(keys.size, keys.toSet().size)
        // Every entry sits on a built-in chain.
        val builtIns = Chain.BUILT_INS.map { it.chainId }.toSet()
        assertTrue(TokenRegistry.BUNDLED.all { it.chainId in builtIns })
    }

    @Test
    fun rejectedCandidatesStayOut() {
        fun absent(chainId: Long, contract: String) =
            assertNull(
                "$contract on $chainId must stay out",
                TokenRegistry.find(chainId, contract),
            )
        // CG's BSC/Polygon UNI contract is NUNI synthetic.
        absent(56, "0x06e8bde95be4ce5cb1134bd47ad18a79ffb35822")
        absent(137, "0x06e8bde95be4ce5cb1134bd47ad18a79ffb35822")
        // Zero-supply UNI placeholders.
        absent(42220, "0xd7493e84a060292cdca6b67619402f7702336bf4")
        absent(196, "0x57fb37d035e6ad0e687e0a50dc3f515691deb815")
        // LINK Unichain listing conflict; World name unread.
        absent(130, "0xef66491eab4bbb582c57b14778afd8dfb70d8a1a")
        absent(130, "0x5a53B6D19D8EDCb7923F0D840EeBB3f09BBeEfB7")
        absent(480, "0x915b648e994d5f31059b38223b9fbe98ae185473")
        // Native-interface stable contracts (double count).
        absent(5042, "0x3600000000000000000000000000000000000000")
        absent(988, "0x779Ded0c9e1022225f8E0630b35a9b54bE713736")
        absent(4217, "0x20C00000000000000000000014f22CA97301EB73")
    }

    @Test
    fun familiesCoverWorldLineaGnosisSonic() {
        // The batch-2 remains, now closed where verified.
        assertEquals("USDC", AssetFamily.familyIdForEvm(
            480, "0x79a02482a880bce3f13e09da970dc34db4cd24d1"))
        assertEquals("UNI", AssetFamily.familyIdForEvm(
            480, "0x6fd31f56eb971113bea12c5883dec68337b3b7b5"))
        assertEquals("USDT", AssetFamily.familyIdForEvm(
            59144, "0xA219439258ca9da29E9Cc4cE5596924745e12B93"))
        assertEquals("LINK", AssetFamily.familyIdForEvm(
            59144, "0xa18152629128738a5c081eb226335fed4b9c95e9"))
        assertEquals("USDT", AssetFamily.familyIdForEvm(
            100, "0x4ECaBa5870353805a9F068101A40E0f32ed605C6"))
        assertEquals("AAVE", AssetFamily.familyIdForEvm(
            100, "0xDF613aF6B44a31299E48131e9347F034347E2F00"))
        assertEquals("USDC", AssetFamily.familyIdForEvm(
            146, "0x29219dd400f2bf60e5a23d13be72b486d4038894"))
        assertEquals("USDT", AssetFamily.familyIdForEvm(
            146, "0x6047828dc181963ba44974801FF68e538dA5eaF9"))
        assertEquals("LINK", AssetFamily.familyIdForEvm(
            146, "0x71052bae71c25c78e37fd12e5ff1101a71d9018f"))
        // Family sizes: members, not symbols.
        assertEquals(9, AssetFamily.family("AAVE")!!.members.size)
        assertEquals(26, AssetFamily.family("LINK")!!.members.size)
        assertEquals(11, AssetFamily.family("UNI")!!.members.size)
        assertTrue(AssetFamily.family("USDC")!!.chainCount >= 20)
        assertTrue(AssetFamily.family("USDT")!!.chainCount >= 16)
    }

    @Test
    fun bridgedVariantsTaggedIncludingPlainSymbol() {
        fun variant(chainId: Long, contract: String) =
            AssetFamily.memberForEvm(chainId, contract)?.variant
        // .e deployments.
        assertEquals(AssetFamily.Variant.BRIDGED,
            variant(43114, "0x63a72806098bd3d9520cc43356dd78afe5d386d9"))
        assertEquals(AssetFamily.Variant.BRIDGED,
            variant(43114, "0x5947bb275c521040051d82396192181b413227a3"))
        assertEquals(AssetFamily.Variant.BRIDGED,
            variant(43114, "0x8ebaf22b6f053dffeaf46f4dd9efa95d89ba8580"))
        // Plain-symbol bridged USDC.e (exact-contract overrides).
        assertEquals(AssetFamily.Variant.BRIDGED,
            variant(10, "0x7F5c764cBc14f9669B88837ca1490cCa17c31607"))
        assertEquals(AssetFamily.Variant.BRIDGED,
            variant(137, "0x2791Bca1f2de4661ED88A30C99A7a9449Aa84174"))
        assertEquals(AssetFamily.Variant.BRIDGED,
            variant(42161, "0xFF970A61A04b1cA14834A43f5dE4533eBDDB5CC8"))
        assertEquals(AssetFamily.Variant.BRIDGED,
            variant(1329, "0xB75D0B03c06A926e488e2659DF1A861F860bD3d1"))
        // Canonical members stay canonical; lookalikes join nothing.
        assertEquals(AssetFamily.Variant.CANONICAL,
            variant(1, "0x514910771af9ca656af840dff83e8264ecf986ca"))
        assertNull(AssetFamily.familyIdForEvm(
            1, "0x000000000000000000000000000000000000dead"))
    }

    @Test
    fun coinGeckoIdentityForNewFamiliesAndPlatforms() {
        assertEquals("aave", CoinGeckoPolicy.idForEvm(
            8453, "0x63706e401c06ac8513145b7687a14804d17f814b"))
        assertEquals("chainlink", CoinGeckoPolicy.idForEvm(
            146, "0x71052bae71c25c78e37fd12e5ff1101a71d9018f"))
        assertEquals("uniswap", CoinGeckoPolicy.idForEvm(
            480, "0x6fd31f56eb971113bea12c5883dec68337b3b7b5"))
        assertEquals("tether", CoinGeckoPolicy.idForEvm(
            43114, "0x9702230a8ea53601f5cd2dc00fdbc13d4df4a8c7"))
        assertEquals("hyperevm", CoinGeckoPolicy.PLATFORMS[999L])
        assertEquals(999L, CoinGeckoPolicy.CHAIN_ID_BY_PLATFORM["hyperliquid"])
        assertEquals("monad", CoinGeckoPolicy.PLATFORMS[143L])
        assertEquals("ink", CoinGeckoPolicy.PLATFORMS[57073L])
        assertEquals("tempo", CoinGeckoPolicy.PLATFORMS[4217L])
    }

    // ---- batch-5 minors ----

    @Test
    fun dustGroupGrammar() {
        assertEquals("1 transfer", ActivityFeed.dustGroupLabel(1))
        assertEquals("8 transfers", ActivityFeed.dustGroupLabel(8))
        assertEquals("0 transfers", ActivityFeed.dustGroupLabel(0))
    }

    @Test
    fun receivePickerBackReturnsHome() {
        assertTrue(ReceiveAssets.pickerBackReturnsHome(pickerShowing = true))
        assertFalse(ReceiveAssets.pickerBackReturnsHome(pickerShowing = false))
        val src = File(
            "src/main/java/com/bawa/wallet/ui/screens/Receive.kt",
        ).readText()
        assertTrue(src.contains("pickerBackReturnsHome(selectedKey == null)"))
    }

    @Test
    fun contactsEmptyCopyNamesNoSettingsRoute() {
        val strings = File("src/main/res/values/strings.xml").readText()
        val detail = Regex(
            """<string name="contacts_save_address_detail">([^<]*)</string>""",
        ).find(strings)!!.groupValues[1]
        assertFalse(detail.contains("Settings"))
        assertTrue(detail.contains("here"))
    }

    @Test
    fun positionsMetadataIsParallelBounded() {
        val src = File(
            "src/main/java/com/bawa/wallet/positions/PositionsService.kt",
        ).readText()
        assertTrue(src.contains("metadataMap(chain, rawRows.map"))
        assertTrue(src.contains("metadataMap(chain, contracts)"))
        assertTrue(src.contains("Semaphore(METADATA_CONCURRENCY)"))
        // No sequential per-row metadata call remains.
        assertFalse(src.contains("metadataOrNull(chain, position.token0)"))
        assertFalse(src.contains("associate { (contract, _) -> contract to metadataOrNull"))
    }

    // ---- GT holders ----

    @Test
    fun gtHoldersParseIdentityAndBounds() {
        val root = json.parseToJsonElement(
            """{"data":{"attributes":{"address":"0x55d398326f99059ff775485246999027b3197955",
            "holders":{"count":88026508,"distribution_percentage":
            {"top_10":"27.6267","rest":"72.3733"}}}}}""",
        )
        val parsed = TokenSecurityService.parseGtHolders(
            root, "0x55D398326f99059Ff775485246999027B3197955",
            caseSensitive = false,
        )!!
        assertEquals(88026508L, parsed.count)
        assertEquals(0, BigDecimal("27.6267").compareTo(parsed.top10SharePct))
        // Wrong token payload is no fact.
        assertNull(TokenSecurityService.parseGtHolders(
            root, "0x000000000000000000000000000000000000dead",
            caseSensitive = false,
        ))
        // Solana mint case is exact.
        assertNull(TokenSecurityService.parseGtHolders(
            root, "0x55D398326f99059Ff775485246999027B3197955",
            caseSensitive = true,
        ))
        // Out-of-range top-10 drops to null, count survives.
        val bad = json.parseToJsonElement(
            """{"data":{"attributes":{"address":"0xabc",
            "holders":{"count":5,"distribution_percentage":{"top_10":"140"}}}}}""",
        )
        val badParsed = TokenSecurityService.parseGtHolders(bad, "0xabc", false)!!
        assertEquals(5L, badParsed.count)
        assertNull(badParsed.top10SharePct)
    }

    @Test
    fun solSignalsCheckHoldersWhenGtRead() {
        val signals = TokenSecurityPolicy.solSignals(
            TokenSecurityPolicy.SolFacts(
                mintRead = true, mintAuthority = null, freezeAuthority = null,
                holdersCount = 9901117L,
                top10SharePct = BigDecimal("41.5961"),
            ),
        )
        assertEquals("9,901,117", signals.first { it.key == "holders" }.value)
        assertEquals("41.6% of supply", signals.first { it.key == "top10" }.value)
        val chips = TokenSecurityPolicy.solSignals(
            TokenSecurityPolicy.SolFacts(
                mintRead = true, mintAuthority = null, freezeAuthority = null,
            ),
        )
        assertEquals(
            TokenSecurityPolicy.State.COULDNT_CHECK,
            chips.first { it.key == "holders" }.state,
        )
    }

    // ---- history fallback ----

    @Test
    fun routescanConversionMatchesBlockscoutShape() {
        val root = json.parseToJsonElement(
            """{"items":[{"id":"0xabc","timestamp":"2026-12-18T09:12:47.000Z",
            "from":"0x111","to":"0x222","value":"86000000000000","status":true,
            "gasUsed":"21062","gasPrice":"132724017"}]}""",
        ).jsonObject
        val converted = BlockscoutClient.routescanTransactions(root)
        val item = converted["items"]!!.jsonArray[0].jsonObject
        assertEquals("0xabc", item["hash"]!!.jsonPrimitive.content)
        assertEquals("86000000000000", item["value"]!!.jsonPrimitive.content)
        assertEquals(
            (21062L * 132724017L).toString(),
            item["fee"]!!.jsonObject["value"]!!.jsonPrimitive.content,
        )
        assertEquals("ok", item["status"]!!.jsonPrimitive.content)
        assertNull(converted["next_page_params"])

        val transfers = BlockscoutClient.routescanTokenTransfers(
            json.parseToJsonElement(
                """{"items":[{"txHash":"0xdef","timestamp":"2026-12-18T20:06:47.000Z",
                "from":"0x000","to":"0x222","amount":"1000","logIndex":632,
                "tokenAddress":"0xtok","tokenSymbol":"CLI","tokenDecimals":9}]}""",
            ).jsonObject,
        )
        val t = transfers["items"]!!.jsonArray[0].jsonObject
        assertEquals("0xdef", t["transaction_hash"]!!.jsonPrimitive.content)
        assertEquals("632", t["log_index"]!!.jsonPrimitive.content)
        assertEquals(
            "CLI",
            t["token"]!!.jsonObject["symbol"]!!.jsonPrimitive.content,
        )
        assertEquals(
            "9",
            t["total"]!!.jsonObject["decimals"]!!.jsonPrimitive.content,
        )
    }

    @Test
    fun blockscout500FallsBackToRoutescan() = runBlocking {
        val seen = mutableListOf<String>()
        val client = BlockscoutClient { url ->
            seen += url
            if ("blockscout" in url) {
                throw IllegalStateException("Blockscout HTTP 500")
            }
            json.parseToJsonElement(
                """{"items":[{"id":"0xabc","timestamp":"2026-12-18T09:12:47.000Z",
                "from":"0x111","to":"0x222","value":"5","status":true,
                "gasUsed":"21000","gasPrice":"1"}]}""",
            ).jsonObject
        }
        val root = client.transactions(Chain.ETHEREUM, "0x222")
        assertEquals(
            "0xabc",
            root["items"]!!.jsonArray[0].jsonObject["hash"]!!
                .jsonPrimitive.content,
        )
        assertTrue(client.lastUsedFallback)
        assertTrue(seen.any { "api.routescan.io" in it })
        // Avalanche has no Blockscout: Routescan is primary.
        seen.clear()
        client.transactions(Chain.AVALANCHE, "0x222")
        assertTrue(seen.none { "blockscout" in it })
        assertTrue(BlockscoutClient.hasIndexer(Chain.AVALANCHE))
        assertTrue(BlockscoutClient.hasIndexer(Chain.MANTLE))
        assertFalse(BlockscoutClient.hasIndexer(Chain.WORLD))
    }

    @Test
    fun blockscoutFailureWithoutFallbackStillThrows() = runBlocking {
        val client = BlockscoutClient {
            throw IllegalStateException("Blockscout HTTP 403")
        }
        var threw = false
        try {
            client.transactions(Chain.BASE, "0x222")
        } catch (e: IllegalStateException) {
            threw = true
        }
        assertTrue("Base has no Routescan history; failure must stand", threw)
        assertNotNull(Chain.BASE)
    }

    // ---- geometries ----

    @Test
    fun geometryMatrixClassifiesAndCaps() {
        // small phone / large phone / fold / tablet / landscape
        assertEquals(AdaptiveLayoutPolicy.WidthClass.COMPACT,
            AdaptiveLayoutPolicy.widthClass(320))
        assertEquals(AdaptiveLayoutPolicy.WidthClass.COMPACT,
            AdaptiveLayoutPolicy.widthClass(412))
        assertEquals(AdaptiveLayoutPolicy.WidthClass.MEDIUM,
            AdaptiveLayoutPolicy.widthClass(673)) // unfolded fold
        assertEquals(AdaptiveLayoutPolicy.WidthClass.EXPANDED,
            AdaptiveLayoutPolicy.widthClass(800 + 40)) // tablet
        assertEquals(AdaptiveLayoutPolicy.WidthClass.EXPANDED,
            AdaptiveLayoutPolicy.widthClass(1280)) // landscape tablet
        assertEquals(320, AdaptiveLayoutPolicy.contentWidthDp(320))
        assertEquals(640, AdaptiveLayoutPolicy.contentWidthDp(1280))
        assertEquals(640, AdaptiveLayoutPolicy.navBarWidthDp(2560))
        assertFalse(AdaptiveLayoutPolicy.capsContent(412))
        assertTrue(AdaptiveLayoutPolicy.capsContent(800))
    }
}

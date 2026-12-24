package com.bawa.wallet.ui

import com.bawa.wallet.market.MarketTokenCandidate
import com.bawa.wallet.market.TrendingPool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * G27: the global-search policy — the audit's dedupe/section
 * rules and the exact-paste rule, pinned as fixtures. The
 * load-bearing ones: a market candidate already held or in
 * the registry never renders twice; a pasted address is a
 * candidate key, never a recordable recent (no auto-add, no
 * persistence of raw addresses).
 */
class GlobalSearchPolicyTest {

    private fun record(
        chainId: Long,
        contract: String?,
        symbol: String,
        name: String,
        held: Boolean,
        verified: Boolean = true,
    ) = GlobalSearchPolicy.LocalTokenRecord(
        key = GlobalSearchPolicy.tokenKey(chainId, contract),
        chainId = chainId,
        contract = contract,
        symbol = symbol,
        name = name,
        held = held,
        registryVerified = verified,
    )

    private fun candidate(chainId: Long, contract: String, symbol: String) =
        MarketTokenCandidate(
            chainId = chainId,
            contract = contract,
            symbol = symbol,
            name = "$symbol Token",
            priceUsd = BigDecimal.ONE,
            changeH24 = null,
            liquidityUsd = BigDecimal.TEN,
        )

    private val usdcBase = "0x833589fcd6edb6e08f4c7c32d4f71b54bda02913"
    private val usdcEth = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
    private val daiBase = "0x50c5725949a6f0c72e6c4a641f24049a917db0cb"

    // ---------- token keys ----------

    @Test
    fun tokenKeysAreCanonical() {
        assertEquals(
            "8453:$usdcBase",
            GlobalSearchPolicy.tokenKey(8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"),
        )
        assertEquals("8453:native", GlobalSearchPolicy.tokenKey(8453, null))
        assertTrue(GlobalSearchPolicy.isTokenKey("8453:$usdcBase"))
        assertTrue(GlobalSearchPolicy.isTokenKey("1:native"))
        // A raw address is NOT a token key — the rule that keeps
        // pasted addresses out of the recents store.
        assertFalse(GlobalSearchPolicy.isTokenKey(usdcBase))
        assertFalse(GlobalSearchPolicy.isTokenKey("8453:0x123"))
        assertFalse(GlobalSearchPolicy.isTokenKey(""))
        assertFalse(GlobalSearchPolicy.isTokenKey("usdc"))
    }

    // ---------- local token search ----------

    @Test
    fun localSearchRanksExactSymbolFirstAndHeldBeforeUnheld() {
        val records = listOf(
            record(8453, usdcBase, "USDC", "USD Coin", held = false),
            record(1, usdcEth, "USDC", "USD Coin", held = true),
            record(8453, daiBase, "DAI", "Dai Stablecoin", held = true),
            record(1, null, "ETH", "Ethereum", held = true),
        )
        // Exact symbol: both USDCs rank 0; the held one leads.
        val usdc = GlobalSearchPolicy.searchLocalTokens(records, "usdc")
        assertEquals(listOf(1L, 8453L), usdc.map { it.chainId })
        // Prefix: "usd" is a symbol prefix for both USDCs only;
        // the held one still leads.
        val us = GlobalSearchPolicy.searchLocalTokens(records, "usd")
        assertEquals("USDC", us.first().symbol)
        assertEquals(2, us.size)
        // Name containment finds the native by its name.
        val eth = GlobalSearchPolicy.searchLocalTokens(records, "ethereum")
        assertEquals(listOf("ETH"), eth.map { it.symbol })
        // No match is an empty list, never a guess.
        assertTrue(GlobalSearchPolicy.searchLocalTokens(records, "zzzz").isEmpty())
        // A contract address is not a text match (exact-paste's job).
        assertTrue(GlobalSearchPolicy.searchLocalTokens(records, usdcBase).isEmpty())
    }

    @Test
    fun tokenRankOrdersTheMatchKinds() {
        assertEquals(0, GlobalSearchPolicy.tokenRank("USDC", "USD Coin", "usdc"))
        assertEquals(1, GlobalSearchPolicy.tokenRank("USDC", "USD Coin", "usd"))
        assertEquals(2, GlobalSearchPolicy.tokenRank("WETH", "Wrapped Ether", "wrapped"))
        assertEquals(3, GlobalSearchPolicy.tokenRank("DAI", "Dai Stablecoin", "stable"))
        assertNull(GlobalSearchPolicy.tokenRank("DAI", "Dai Stablecoin", "usdc"))
        assertNull(GlobalSearchPolicy.tokenRank("DAI", "Dai Stablecoin", "  "))
    }

    // ---------- market dedupe ----------

    @Test
    fun marketDedupeDropsLocalTokensAndRepeats() {
        val localKeys = setOf(
            GlobalSearchPolicy.tokenKey(8453, usdcBase),
            GlobalSearchPolicy.tokenKey(1, null),
        )
        val candidates = listOf(
            candidate(8453, usdcBase, "USDC"), // held/registry: dropped
            candidate(1, usdcEth, "USDC"), // different chain: kept
            candidate(1, usdcEth, "USDC"), // repeat: dropped
            candidate(8453, daiBase, "DAI"), // new: kept
        )
        val kept = GlobalSearchPolicy.dedupeMarket(localKeys, candidates)
        assertEquals(
            listOf(1L to "USDC", 8453L to "DAI"),
            kept.map { it.chainId to it.symbol },
        )
    }

    @Test
    fun marketDedupeCapsTheSection() {
        val many = (1..15).map { i ->
            candidate(8453, "0x%040d".format(i), "T$i")
        }
        assertEquals(
            GlobalSearchPolicy.capFor(GlobalSearchPolicy.Group.MARKET_MATCHES),
            GlobalSearchPolicy.dedupeMarket(emptySet(), many).size,
        )
    }

    // ---------- exact paste ----------

    @Test
    fun exactPasteResolvesACandidateAndNothingElse() {
        // A full address (any case) is the candidate, lowercased.
        assertEquals(
            usdcBase,
            GlobalSearchPolicy.exactAddress("  0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913  "),
        )
        // Partials and lookalikes are not candidates.
        assertNull(GlobalSearchPolicy.exactAddress("0x833589fCD6"))
        assertNull(GlobalSearchPolicy.exactAddress("833589fcd6edb6e08f4c7c32d4f71b54bda02913"))
        assertNull(GlobalSearchPolicy.exactAddress("0xZZ3589fCD6eDb6E08f4c7C32D4f71b54bdA02913"))
        assertNull(GlobalSearchPolicy.exactAddress("usdc"))
        assertNull(GlobalSearchPolicy.exactAddress(""))
    }

    // ---------- recents ----------

    @Test
    fun recentsRecordSelectionsOnlyNeverRawAddresses() {
        val keyA = GlobalSearchPolicy.tokenKey(8453, usdcBase)
        val keyB = GlobalSearchPolicy.tokenKey(1, null)
        var recents = GlobalSearchPolicy.recordRecent(emptyList(), keyA)
        recents = GlobalSearchPolicy.recordRecent(recents, keyB)
        assertEquals(listOf(keyB, keyA), recents)
        // Re-selecting moves to the front without duplicating.
        recents = GlobalSearchPolicy.recordRecent(recents, keyA)
        assertEquals(listOf(keyA, keyB), recents)
        // A raw address is refused: the list is unchanged. This
        // is the no-auto-add rule at the store's door — a paste
        // can become a candidate, never a recorded selection.
        assertEquals(recents, GlobalSearchPolicy.recordRecent(recents, usdcBase))
        assertEquals(recents, GlobalSearchPolicy.recordRecent(recents, "not a key"))
        // Removal + the cap.
        assertEquals(listOf(keyB), GlobalSearchPolicy.removeRecent(recents, keyA))
        val many = (1..12).fold(emptyList<String>()) { acc, i ->
            GlobalSearchPolicy.recordRecent(acc, GlobalSearchPolicy.tokenKey(i.toLong(), null))
        }
        assertEquals(GlobalSearchPolicy.RECENTS_CAP, many.size)
        assertEquals("12:native", many.first())
    }

    // ---------- contacts ----------

    @Test
    fun contactsRankNameHitsBeforeAddressHits() {
        val records = listOf(
            GlobalSearchPolicy.ContactRecord("Bob", "0x1111111111111111111111111111111111111111", false, null),
            GlobalSearchPolicy.ContactRecord("Alice", "0x2222222222222222222222222222222222222222", false, null),
            GlobalSearchPolicy.ContactRecord("Account 2", "0x3333333333333333333333333333333333333333", true, 1),
        )
        val byName = GlobalSearchPolicy.searchContacts(records, "alice")
        assertEquals(listOf("Alice"), byName.map { it.name })
        val byAddress = GlobalSearchPolicy.searchContacts(records, "0x2222")
        assertEquals(listOf("Alice"), byAddress.map { it.name })
        val accounts = GlobalSearchPolicy.searchContacts(records, "account")
        assertEquals(listOf("Account 2"), accounts.map { it.name })
        assertTrue(accounts.single().isAccount)
        assertTrue(GlobalSearchPolicy.searchContacts(records, "zzzz").isEmpty())
    }

    // ---------- collectibles ----------

    @Test
    fun collectibleMatchingFollowsTheGalleryDiscipline() {
        assertTrue(
            GlobalSearchPolicy.collectibleMatches("Bored Ape", "BAYC", null, "42", "bored"),
        )
        assertTrue(
            GlobalSearchPolicy.collectibleMatches("Bored Ape", "BAYC", null, "42", "bayc"),
        )
        assertTrue(
            GlobalSearchPolicy.collectibleMatches(null, null, "Ape #42", "42", "ape #42"),
        )
        assertTrue(
            GlobalSearchPolicy.collectibleMatches(null, null, null, "12345", "234"),
        )
        assertFalse(
            GlobalSearchPolicy.collectibleMatches("Bored Ape", "BAYC", null, "42", "punk"),
        )
        assertFalse(
            GlobalSearchPolicy.collectibleMatches("Bored Ape", "BAYC", null, "42", "  "),
        )
    }

    // ---------- actions ----------

    @Test
    fun actionsMatchTitlesBeforeKeywords() {
        val add = GlobalSearchPolicy.searchActions("add")
        assertEquals("add-token", add.first().id)
        val seed = GlobalSearchPolicy.searchActions("seed phrase")
        assertEquals("settings-recovery", seed.first().id)
        assertTrue(
            seed.first().route is GlobalSearchPolicy.ActionRoute.SettingsSection,
        )
        assertEquals(
            "recovery-phrase",
            (seed.first().route as GlobalSearchPolicy.ActionRoute.SettingsSection).key,
        )
        // No dapp-connection destination exists to find.
        assertTrue(GlobalSearchPolicy.searchActions("walletconnect").isEmpty())
        assertTrue(GlobalSearchPolicy.searchActions("").isEmpty())
        assertTrue(GlobalSearchPolicy.searchActions("zzzz").isEmpty())
        // Every SettingsSection key the catalogue names is one
        // the Settings screen anchors (the VM stage drives one).
        val sectionKeys = GlobalSearchPolicy.ACTIONS.mapNotNull {
            (it.route as? GlobalSearchPolicy.ActionRoute.SettingsSection)?.key
        }
        assertEquals(
            setOf(
                "networks", "auto-lock", "privacy", "appearance",
                "change-password", "recovery-phrase", "address-book",
            ),
            sectionKeys.toSet(),
        )
    }

    // ---------- sections + empty state ----------

    @Test
    fun sectionOrderIsTheAuditsOrder() {
        val present = setOf(
            GlobalSearchPolicy.Group.ACTIONS,
            GlobalSearchPolicy.Group.MARKET_MATCHES,
            GlobalSearchPolicy.Group.YOUR_TOKENS,
        )
        assertEquals(
            listOf(
                GlobalSearchPolicy.Group.YOUR_TOKENS,
                GlobalSearchPolicy.Group.MARKET_MATCHES,
                GlobalSearchPolicy.Group.ACTIONS,
            ),
            GlobalSearchPolicy.sectionOrder(present),
        )
    }

    @Test
    fun emptyStateNeedsABlankMissEverywhere() {
        assertEquals(
            GlobalSearchPolicy.EmptyState.NO_RESULTS,
            GlobalSearchPolicy.emptyState("zzzz", totalResults = 0, hasPasteCandidate = false),
        )
        // A paste candidate is a result state of its own.
        assertEquals(
            GlobalSearchPolicy.EmptyState.NONE,
            GlobalSearchPolicy.emptyState(usdcBase, totalResults = 0, hasPasteCandidate = true),
        )
        assertEquals(
            GlobalSearchPolicy.EmptyState.NONE,
            GlobalSearchPolicy.emptyState("usdc", totalResults = 2, hasPasteCandidate = false),
        )
        assertEquals(
            GlobalSearchPolicy.EmptyState.NONE,
            GlobalSearchPolicy.emptyState("  ", totalResults = 0, hasPasteCandidate = false),
        )
    }

    // ---------- QA-001: trending row identity ----------

    private fun pool(
        chainId: Long,
        baseContract: String,
        poolAddress: String?,
        poolName: String = "POOL / QUOTE",
    ) = TrendingPool(
        chainId = chainId,
        poolName = poolName,
        baseContract = baseContract,
        baseSymbol = "POOL",
        baseName = "Pool Token",
        priceUsd = BigDecimal("1.0"),
        poolAddress = poolAddress,
    )

    @Test
    fun trendingPoolsSharingABaseTokenGetDistinctRowKeys() {
        // QA-001 regression: the crash fixture's shape — two
        // BNB Chain pools for the SAME base token (the live
        // payload that crashed search on open: token/WBNB and
        // token/USDT). Keyed by base contract, both rows were
        // "trend-56-<base>" and the LazyColumn threw. Keyed by
        // pool address, both survive with distinct keys.
        val base = "0x9dc44ae5be187eca9e2a67e33f27a4c91cea1223"
        val wbnbPool = pool(56, base, "0x1111111111111111111111111111111111111111", "POOL / WBNB")
        val usdtPool = pool(56, base, "0x2222222222222222222222222222222222222222", "POOL / USDT")

        val deduped = GlobalSearchPolicy.dedupeTrending(listOf(wbnbPool, usdtPool))

        assertEquals(listOf(wbnbPool, usdtPool), deduped)
        assertEquals(
            listOf("trend-56-0x1111111111111111111111111111111111111111"),
            listOf(GlobalSearchPolicy.trendingRowKey(wbnbPool)),
        )
        assertEquals(
            2,
            deduped.map { GlobalSearchPolicy.trendingRowKey(it) }.distinct().size,
        )
    }

    @Test
    fun trendingDedupeDropsExactPoolRepeatsFirstWins() {
        val base = "0x9dc44ae5be187eca9e2a67e33f27a4c91cea1223"
        val first = pool(56, base, "0x1111111111111111111111111111111111111111", "POOL / WBNB")
        val repeat = pool(56, base, "0x1111111111111111111111111111111111111111", "POOL / WBNB again")
        assertEquals(
            listOf(first),
            GlobalSearchPolicy.dedupeTrending(listOf(first, repeat)),
        )
    }

    @Test
    fun trendingKeyFallsBackToBaseContractAndStillDedupes() {
        // A payload without pool addresses: the key falls back
        // to the base contract, and two same-base pools then
        // collapse to one row — a row fewer, never a crash.
        val base = "0x9dc44ae5be187eca9e2a67e33f27a4c91cea1223"
        val a = pool(56, base, null, "POOL / WBNB")
        val b = pool(56, base, null, "POOL / USDT")
        assertEquals("trend-56-$base", GlobalSearchPolicy.trendingRowKey(a))
        assertEquals(listOf(a), GlobalSearchPolicy.dedupeTrending(listOf(a, b)))
    }
}

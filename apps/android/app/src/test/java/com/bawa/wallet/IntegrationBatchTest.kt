package com.bawa.wallet

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.net.CertPins
import com.bawa.wallet.net.PrivacySplitting
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.send.TxIntent
import com.bawa.wallet.ui.XpubAddressPolicy
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.util.concurrent.atomic.AtomicInteger

/**
 * Integration batch: paper sweep UI policy, xpub address
 * surface, CORE-174 pin state, WB-12 privacy routing,
 * offline QR chunk UI policy. Pure/fake-driven; no network.
 */
class IntegrationBatchTest {

    // ---------- paper sweep ----------



    // ---------- xpub surface ----------

    private val xpub =
        "xpub6DCVMGrdqkJkrRautCvc1Jqpv4hfbyPtSMpZ5KnYDeyggbX3sgFQTT3wjEqF1RtCMazBPhe7gaWYLgEn6qPLhCUddfndnu8Yq6Y3HygJmeu"

    @Test
    fun xpubRowsSurfaceBeyondIndexZero() {
        val result = XpubAddressPolicy.rows(xpub, 20)
            as XpubAddressPolicy.Rows.Ok
        assertEquals(20, result.rows.size)
        assertEquals((0..19).toList(), result.rows.map { it.index })
        assertEquals(20, result.rows.map { it.address.lowercase() }.distinct().size)
        assertTrue(result.canShowMore)
        assertEquals(40, XpubAddressPolicy.nextCount(20))
        assertEquals(
            XpubAddressPolicy.MAX_SURFACED,
            XpubAddressPolicy.nextCount(XpubAddressPolicy.MAX_SURFACED),
        )
        val capped = XpubAddressPolicy.rows(xpub, 10_000)
            as XpubAddressPolicy.Rows.Ok
        assertEquals(XpubAddressPolicy.MAX_SURFACED, capped.rows.size)
        assertFalse(capped.canShowMore)
    }

    @Test
    fun xpubRowsRefusePrivateKey() {
        val result = XpubAddressPolicy.rows(
            "xprv9s21ZrQH143K3QTDL4LXw2F7HEK3wJUD2nW2nRk4stbPy6cq3jPPqjiChkVvvNKmPGJxWUtg6LnF5kejMRNNU3TGtRBeJgk33yuGBxrMPHi",
        )
        assertTrue(result is XpubAddressPolicy.Rows.Fail)
    }

    // ---------- CORE-174 ----------

    @Test
    fun certPinsEnforcedAfterSecondCapture() {
        // Capture 1 (11 Dec 2026, via CONNECT proxy) and
        // capture 2 (25 Dec 2026, direct from the build VM)
        // agreed exactly — evidence in CERT-PINNING.md — so
        // both hosts are populated and enforced until the
        // 25 Mar 2027 review date, then fail-open.
        assertEquals(
            listOf("mainnet.base.org", "arb1.arbitrum.io"),
            CertPins.PINS.map { it.host },
        )
        val capture2Millis = 1_798_156_800_000L // 25 Dec 2026 UTC
        assertEquals(2, CertPins.activePins(capture2Millis).size)
        assertTrue(CertPins.pinner(capture2Millis) != null)
        val afterReview = 1_805_932_800_001L // past 25 Mar 2027
        assertTrue(CertPins.activePins(afterReview).isEmpty())
        assertEquals(null, CertPins.pinner(afterReview))
        // The shipped pins are the recorded captures, well-formed.
        for (pin in listOf(
            "sha256/eFCs5Q7Jfln2toplYY0hRtvtCCZuSMHMYUQxUrjAOp0=",
            "sha256/kIdp6NNEd8wsugYyyIYFsi1ylMCED3hZbSR8ZFsa/A4=",
            "sha256/drE8NTpYza4X8HpGmaWrl6Hr520fpHorI1demI557cQ=",
            "sha256/brzvtCELCIZUo4sD/qPX0ccRtPsd3DY6RfmxpOU9oB4=",
        )) {
            assertTrue(pin, CertPins.isWellFormedPin(pin))
        }
    }

    @Test
    fun certPinActivationRules() {
        val leaf = "sha256/eFCs5Q7Jfln2toplYY0hRtvtCCZuSMHMYUQxUrjAOp0="
        val backup = "sha256/kIdp6NNEd8wsugYyyIYFsi1ylMCED3hZbSR8ZFsa/A4="
        val now = 1_000_000L
        // Single pin: never enforced.
        assertTrue(
            CertPins.activePins(
                now,
                listOf(CertPins.HostPins("mainnet.base.org", listOf(leaf), now + 1)),
            ).isEmpty(),
        )
        // Leaf + backup, in review: enforced.
        assertEquals(
            1,
            CertPins.activePins(
                now,
                listOf(
                    CertPins.HostPins(
                        "mainnet.base.org", listOf(leaf, backup), now + 1,
                    ),
                ),
            ).size,
        )
        // Past review: dropped (fail-open, never a brick).
        assertTrue(
            CertPins.activePins(
                now,
                listOf(
                    CertPins.HostPins(
                        "mainnet.base.org", listOf(leaf, backup), now - 1,
                    ),
                ),
            ).isEmpty(),
        )
        // Excluded host: never pinned.
        assertTrue(
            CertPins.activePins(
                now,
                listOf(
                    CertPins.HostPins("li.quest", listOf(leaf, backup), now + 1),
                ),
            ).isEmpty(),
        )
        assertTrue("aggregator-api.kyberswap.com" in CertPins.EXCLUDED)
    }

    // ---------- WB-12 ----------

    @Test
    fun privacyGroupingNeverMixesAddresses() {
        val work = listOf(
            "eth.blockscout.com" to "0xAAA",
            "base.blockscout.com" to "0xAAA",
            "eth.blockscout.com" to "0xBBB",
            "ETH.blockscout.com" to "0xaaa",
        )
        val groups = PrivacySplitting.grouped(
            work, host = { it.first }, address = { it.second },
        )
        assertEquals(3, groups.size)
        for (group in groups) {
            assertFalse(
                PrivacySplitting.mixesAddresses(group.map { it.second }),
            )
        }
        assertEquals(
            "eth.blockscout.com",
            PrivacySplitting.hostOf("https://eth.blockscout.com/api/v2"),
        )
        assertEquals("", PrivacySplitting.hostOf(""))
    }

    @Test
    fun privacyMapCappedBoundsConcurrency() = runBlocking {
        val inFlight = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val results = PrivacySplitting.mapCapped((1..12).toList(), 42L) {
            val now = inFlight.incrementAndGet()
            peak.accumulateAndGet(now) { a, b -> maxOf(a, b) }
            delay(20)
            inFlight.decrementAndGet()
            it
        }
        assertEquals((1..12).toSet(), results.toSet())
        assertTrue(peak.get() <= PrivacySplitting.MAX_CONCURRENT)
    }

    @Test
    fun nftGalleriesGroupByIndexerAndAccount() = runBlocking {
        val urls = mutableListOf<String>()
        val service = NftService(
            openSeaKey = { "test-key|${System.currentTimeMillis()}" },
            openSeaGet = { url, _ ->
                synchronized(urls) { urls += url }
                Json.parseToJsonElement("""{"nfts":[],"next":null}""").jsonObject
            },
            routescanGet = { url ->
                synchronized(urls) { urls += url }
                Json.parseToJsonElement("""{"items":[]}""").jsonObject
            },
            getJson = { url ->
                synchronized(urls) { urls += url }
                Json.parseToJsonElement("""{"items":[]}""").jsonObject
            },
        )
        val address = "0xAAA0000000000000000000000000000000000001"
        val results = service.fetchGalleries(
            listOf(Chain.ETHEREUM, Chain.BASE, Chain.AVALANCHE), address,
        )
        // RETEST10H: Avalanche gained OpenSea (+Routescan
        // fallback); all three chains settle, each on its
        // own leg, grouped by real host.
        assertEquals(setOf(1L, 8453L, 43114L), results.keys)
        assertTrue(results.values.all { it.isSuccess })
        // Batch4 parallel legs: Ethereum races Blockscout +
        // OpenSea + Routescan, Avalanche OpenSea + Routescan.
        assertTrue(urls.any { "eth.blockscout.com" in it && address in it })
        assertTrue(urls.any { "api.opensea.io/api/v2/chain/base/" in it })
        assertTrue(urls.any { "api.opensea.io/api/v2/chain/avalanche/" in it })
        assertTrue(urls.any { "api.routescan.io" in it })
    }

    // ---------- offline QR chunks ----------

    private fun intent() = TxIntent(
        chainId = 1,
        from = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266",
        to = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8",
        value = BigInteger.valueOf(1_000),
        nonce = BigInteger.ZERO,
        gasLimit = BigInteger.valueOf(21_000),
        maxPriorityFeePerGas = BigInteger.valueOf(1_000_000_000),
        maxFeePerGas = BigInteger.valueOf(2_000_000_000),
        data = ByteArray(2_000) { 0x5a },
    )


}

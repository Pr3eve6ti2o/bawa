package com.bawa.wallet.chains

import com.bawa.wallet.market.DexChainIds
import com.bawa.wallet.market.MarketService
import com.bawa.wallet.send.L1Fee
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UPSTREAM-DATA Batch 2 (A2): the nineteen additional EVM
 * chains wired as first-class built-ins. Every fact
 * pinned here was probed live from the VM on 9 Dec 2026
 * (eth_chainId per RPC, Blockscout v2 contract per
 * history host, DexScreener / GeckoTerminal coverage
 * per chain) — see branches/IMPORTEDB2-evm-chains.md for the
 * probe record, including the endpoints and hosts that
 * were rejected and why.
 */
class ImportedB2EvmChainsTest {

    companion object {
        /** chainId to (display name, native symbol, native decimals). */
        val A2: Map<Long, Triple<String, String, Int>> = mapOf(
            1329L to Triple("Sei", "SEI", 18),
            42220L to Triple("Celo", "CELO", 18),
            480L to Triple("World Chain", "ETH", 18),
            146L to Triple("Sonic", "S", 18),
            // RETEST8H: Berachain removed from built-ins (dead-chain direction).
            130L to Triple("Unichain", "ETH", 18),
            143L to Triple("Monad", "MON", 18),
            57073L to Triple("Ink", "ETH", 18),
            2741L to Triple("Abstract", "ETH", 18),
            196L to Triple("X Layer", "OKB", 18),
            9745L to Triple("Plasma", "XPL", 18),
            169L to Triple("Manta Pacific", "ETH", 18),
            204L to Triple("opBNB", "BNB", 18),
            // RETEST8H: Fantom removed (superseded by Sonic).
            5042L to Triple("Arc", "USDC", 18),
            4663L to Triple("Robinhood Chain", "ETH", 18),
            988L to Triple("Stable", "USDT0", 18),
            4217L to Triple("Tempo", "USD", 6),
            999L to Triple("HyperEVM", "HYPE", 18),
        )

        /** The A2 chains with a live-verified Blockscout v2
         *  instance. RETEST10H: Manta removed — its explorer
         *  switched REST v2 off (404 live-probed 16 Dec 2026),
         *  so it renders honestly unavailable. */
        val BLOCKSCOUT_COVERED: Map<Long, String> = mapOf(
            42220L to "https://celo.blockscout.com",
            130L to "https://unichain.blockscout.com",
            57073L to "https://explorer.inkonchain.com",
        )

        /** DexScreener slugs for A2 chains (SA-08: legacy
         * Berachain/Fantom entries removed). */
        val DEX_SLUGS: Map<Long, String> = mapOf(
            1329L to "seiv2", 42220L to "celo", 480L to "worldchain",
            146L to "sonic", 130L to "unichain",
            143L to "monad", 57073L to "ink", 2741L to "abstract",
            9745L to "plasma", 169L to "manta", 204L to "opbnb",
            5042L to "arc", 4663L to "robinhood", 988L to "stable",
            999L to "hyperevm",
        )

        /** GeckoTerminal slugs for A2 chains (SA-08). */
        val GT_SLUGS: Map<Long, String> = mapOf(
            1329L to "sei-evm", 42220L to "celo", 480L to "world-chain",
            146L to "sonic", 130L to "unichain",
            143L to "monad", 57073L to "ink", 2741L to "abstract",
            9745L to "plasma", 169L to "manta-pacific", 204L to "opbnb",
            5042L to "arc", 4663L to "robinhood",
            988L to "stable", 4217L to "tempo", 999L to "hyperliquid",
        )
    }

    @Test
    fun builtInsAreTwentyNineWithDistinctIds() {
        assertEquals(29, Chain.BUILT_INS.size)
        assertEquals(29, Chain.BUILT_INS.map { it.chainId }.toSet().size)
        assertEquals(29, Chain.BUILT_INS.map { it.name }.toSet().size)
        for (id in A2.keys) {
            assertTrue("A2 chain $id missing from BUILT_INS", Chain.BUILT_INS.any { it.chainId == id })
        }
    }

    @Test
    fun newChainsResolveAndMatchGemMetadata() {
        for ((id, expected) in A2) {
            val (name, symbol, decimals) = expected
            val chain = Chain.byIdOrNull(id)
            assertNotNull("chain $id must resolve", chain)
            chain!!
            assertEquals(name, chain.name)
            assertEquals(symbol, chain.nativeSymbol)
            assertEquals(decimals, chain.nativeDecimals)
            // Cross-check against the T2 data file: the
            // symbol/decimals come from Upstream's MIT core data,
            // not from memory.
            val upstream = ImportedChainData.byEvmChainId(id)
            assertNotNull("chain $id must be in ImportedChainData", upstream)
            assertEquals(symbol, upstream!!.nativeSymbol)
            assertEquals(decimals, upstream.nativeDecimals)
        }
    }

    @Test
    fun newChainRpcsAreKeylessHttpsPairs() {
        for (id in A2.keys) {
            val chain = Chain.byIdOrNull(id)!!
            assertTrue("${chain.name} needs >= 2 RPCs", chain.rpcUrls.size >= 2)
            for (url in chain.rpcUrls) {
                assertTrue("${chain.name} RPC must be https: $url", url.startsWith("https://"))
                assertFalse("${chain.name} RPC must carry no key: $url", url.contains("API_KEY") || url.contains("apiKey"))
            }
        }
    }

    @Test
    fun noBuiltInEndpointTouchesGemServices() {
        val forbidden = listOf("gemnodes", "api.gemwallet.com", "gemwallet.com", "assets.gemwallet.com")
        for (chain in Chain.BUILT_INS) {
            val urls = chain.rpcUrls + chain.blockscoutBase + chain.explorerBase
            for (url in urls) {
                for (bad in forbidden) {
                    assertFalse("${chain.name} URL touches Upstream services: $url", url.contains(bad))
                }
            }
        }
    }

    @Test
    fun historyAvailabilityIsExactlyFourCovered() {
        for ((id, base) in BLOCKSCOUT_COVERED) {
            assertEquals(base, Chain.byIdOrNull(id)!!.blockscoutBase)
        }
        for (id in A2.keys - BLOCKSCOUT_COVERED.keys) {
            assertEquals(
                "chain $id must render the explicit unavailable state",
                "", Chain.byIdOrNull(id)!!.blockscoutBase,
            )
        }
    }

    @Test
    fun explorerBasesMatchGemExceptTwoRecordedDeviations() {
        // Ink: Upstream's default (57073.routescan.io) 403s to
        // every probe; the canonical Ink explorer (also the
        // Blockscout host) is used instead. opBNB: Upstream's
        // default (opbnb.bscscan.com) is unresolvable from
        // the VM; opbnbscan.com answered HTTP 200.
        val deviations = mapOf(
            57073L to "https://explorer.inkonchain.com",
            204L to "https://opbnbscan.com",
        )
        for (id in A2.keys) {
            val chain = Chain.byIdOrNull(id)!!
            val upstream = ImportedChainData.byEvmChainId(id)!!
            val expected = deviations[id] ?: upstream.explorerBase
            assertEquals("explorer for ${chain.name}", expected, chain.explorerBase)
        }
    }

    @Test
    fun dexSlugsCoverSixteen() {
        for ((id, slug) in DEX_SLUGS) {
            assertEquals(slug, DexChainIds.BY_CHAIN[id])
        }
        // No DexScreener slug: X Layer (no pairs surface),
        // Tempo (only other chains' TEMPO tokens surface),
        // and the SA-08 legacy chains Berachain/Fantom.
        assertNull(DexChainIds.BY_CHAIN[196L])
        assertNull(DexChainIds.BY_CHAIN[250L])
        assertNull(DexChainIds.BY_CHAIN[80094L])
        assertNull(DexChainIds.BY_CHAIN[4217L])
        assertEquals(27, DexChainIds.BY_CHAIN.size)
    }

    @Test
    fun gtNetworksCoverEighteen() {
        for ((id, slug) in GT_SLUGS) {
            assertEquals(slug, MarketService.gtNetwork(id))
        }
        // X Layer is absent from GeckoTerminal's whole
        // 222-network registry; legacy chains are SA-08 out.
        assertNull(MarketService.gtNetwork(196L))
        assertNull(MarketService.gtNetwork(80094L))
        assertNull(MarketService.gtNetwork(250L))
    }

    @Test
    fun opStackSetCoversNewOpChains() {
        // RECHECK F2: + Mantle 5000 (oracle probed live).
        val op = setOf(8453L, 10L, 42220L, 480L, 130L, 57073L, 204L, 5000L)
        for (id in Chain.BUILT_INS.map { it.chainId }) {
            val chain = Chain.byIdOrNull(id)!!
            assertEquals("L1 appliesTo($id)", id in op, L1Fee.appliesTo(chain))
        }
    }

    @Test
    fun everyA2ChainIsInGemData() {
        for (id in A2.keys) {
            assertNotNull("A2 chain $id must come from T2 data", ImportedChainData.byEvmChainId(id))
        }
    }
}

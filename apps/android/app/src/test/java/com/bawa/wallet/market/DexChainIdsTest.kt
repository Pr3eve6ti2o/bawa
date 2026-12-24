package com.bawa.wallet.market

import com.bawa.wallet.net.HouseHttp
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * DEEP-FIX (DL-133): the shared DexScreener chain map and the
 * shared HTTP client factory keep the values the two private
 * copies and five hand-built clients carried before.
 */
class DexChainIdsTest {

    @Test
    fun sharedMapCarriesAllBuiltInChains() {
        // UPSTREAM-DATA Batch 2 (A2): twelve original slugs
        // plus the sixteen verified for the new chains
        // (X Layer and Tempo have no verified DexScreener
        // slug — see ImportedB2EvmChainsTest). Continuation
        // batch 4 SA-08: Berachain's slug left with the
        // dead-chain removal, so 29 built-ins minus the
        // two slug-less chains = 27, and neither legacy
        // id (80094 Berachain, 250 Fantom) may reappear.
        assertEquals(27, DexChainIds.BY_CHAIN.size)
        assertEquals(null, DexChainIds.BY_CHAIN[80094L])
        assertEquals(null, DexChainIds.BY_CHAIN[250L])
        assertEquals("ethereum", DexChainIds.BY_CHAIN[1L])
        assertEquals("base", DexChainIds.BY_CHAIN[8453L])
        assertEquals("gnosis", DexChainIds.BY_CHAIN[100L])
        assertEquals("seiv2", DexChainIds.BY_CHAIN[1329L])
        assertEquals("hyperevm", DexChainIds.BY_CHAIN[999L])
        assertEquals(8453L, DexChainIds.BY_DEX["base"])
        assertEquals("base", MarketService.dexChain(8453L))
    }

    @Test
    fun houseHttpPreservesPerServiceTimeouts() {
        val standard = HouseHttp.client(10, 30)
        assertEquals(10_000, standard.connectTimeoutMillis)
        assertEquals(30_000, standard.readTimeoutMillis)
        val fx = HouseHttp.client(15, 25)
        assertEquals(15_000, fx.connectTimeoutMillis)
        assertEquals(25_000, fx.readTimeoutMillis)
    }
}

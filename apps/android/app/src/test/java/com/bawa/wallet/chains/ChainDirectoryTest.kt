package com.bawa.wallet.chains

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G31 / W4-14: the bundled chain directory — provenance
 * invariants (no collision with a built-in chain, unique
 * ids, https endpoints) and the search/prefill behaviour
 * the B25 form relies on.
 */
class ChainDirectoryTest {

    @Test
    fun `directory overlap with built-ins is exactly the A2 seventeen`() {
        // UPSTREAM-DATA Batch 2 (A2): the nineteen A2 chains
        // joined BUILT_INS and their directory entries stay
        // as the prefill source (the save-time duplicate
        // check in CustomChains is the guard, not the
        // directory's membership — see ChainDirectory.kt).
        // The overlap is enumerated here so it can only
        // change deliberately, never by drift.
        val builtInIds = Chain.BUILT_INS.map { it.chainId }.toSet()
        val overlap = ChainDirectory.ENTRIES.filter { it.chainId in builtInIds }
            .map { it.chainId }.toSet()
        assertEquals(
            setOf(
                1329L, 42220L, 480L, 146L, 130L, 143L,
                57073L, 2741L, 196L, 9745L, 169L, 204L,
                5042L, 4663L, 988L, 4217L, 999L,
            ),
            overlap,
        )
    }

    @Test
    fun `entries are well formed`() {
        val ids = ChainDirectory.ENTRIES.map { it.chainId }
        assertEquals(ids.size, ids.toSet().size)
        ChainDirectory.ENTRIES.forEach { entry ->
            assertTrue(entry.name.isNotBlank())
            assertTrue(entry.nativeSymbol.isNotBlank())
            assertTrue("${entry.name} RPC must be https", entry.rpcUrl.startsWith("https://"))
            assertTrue("${entry.name} explorer must be https", entry.explorerBase.startsWith("https://"))
            assertTrue(entry.chainId > 0)
        }
    }

    @Test
    fun `search matches name, symbol, and chain id`() {
        assertTrue(ChainDirectory.search("celo").any { it.chainId == 42220L })
        assertTrue(ChainDirectory.search("42220").any { it.name == "Celo" })
        assertTrue(ChainDirectory.search("CELO").any { it.chainId == 42220L })
        assertTrue(ChainDirectory.search("no such chain xyz").isEmpty())
    }

    @Test
    fun `a blank search returns the whole directory`() {
        assertEquals(ChainDirectory.ENTRIES.size, ChainDirectory.search("").size)
        assertEquals(ChainDirectory.ENTRIES.size, ChainDirectory.search("   ").size)
    }

    @Test
    fun `prefill maps every form field`() {
        val entry = ChainDirectory.ENTRIES.first { it.chainId == 42220L }
        val data = ChainDirectory.prefill(entry)
        assertEquals("Celo", data.name)
        assertEquals(42220L, data.chainId)
        assertEquals("https://forno.celo.org", data.rpcUrl)
        assertEquals("https://celoscan.io", data.explorerBase)
        assertEquals("CELO", data.nativeSymbol)
    }
}

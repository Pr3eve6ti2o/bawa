package com.bawa.wallet.ui

import com.bawa.wallet.send.EnsResolver
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B21 verification: ENS resolution (already wired into Send since the
 * B14 era) proven live — vitalik.eth resolves over mainnet RPC to
 * its well-known address, and the namehash matches the ENS spec
 * vector for "eth" (keccak-based, no network needed).
 */
class B21LiveEnsTest {

    @Test
    fun namehashSpecVector() {
        // namehash('eth') from the ENS documentation (EIP-137).
        val hex = com.bawa.wallet.chains.Hex.bytesToHex(EnsResolver.namehash("eth"))
        assertEquals(
            "0x93cdeb708b7545dc668eb9280176169d1c33cfd8ed6f04690a0bcc88a93fc4ae",
            hex.lowercase(),
        )
    }

    @Test
    fun resolvesVitalikEthLive() = runBlocking {
        val resolved = EnsResolver.resolve("vitalik.eth")
        assertEquals("0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045", resolved)
        assertTrue(EnsResolver.isEnsName("vitalik.eth"))
    }
}

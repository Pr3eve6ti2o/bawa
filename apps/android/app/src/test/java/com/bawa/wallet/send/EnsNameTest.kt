package com.bawa.wallet.send

import com.bawa.wallet.chains.Hex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DEEP-FIX (DL-038): an ENS name with an empty label used to
 * hash identically to the name without it — the wallet
 * resolved a different identifier than the one entered.
 */
class EnsNameTest {

    @Test
    fun emptyLabelsAreNotEnsNames() {
        assertTrue(EnsResolver.isEnsName("vitalik.eth"))
        assertTrue(EnsResolver.isEnsName("sub.vitalik.eth"))
        assertFalse(EnsResolver.isEnsName("vitalik..eth"))
        assertFalse(EnsResolver.isEnsName(".vitalik.eth"))
        assertFalse(EnsResolver.isEnsName("vitalik.eth."))
        assertFalse(EnsResolver.isEnsName("..eth"))
    }

    @Test
    fun namehashRefusesEmptyLabelsAndMatchesTheCanonicalVector() {
        assertThrows(IllegalArgumentException::class.java) { EnsResolver.namehash("vitalik..eth") }
        assertThrows(IllegalArgumentException::class.java) { EnsResolver.namehash(".vitalik.eth") }
        // EIP-137 worked example: namehash("vitalik.eth").
        assertEquals(
            "0xee6c4522aab0003e8d14cd40a6af439055fd2577951148c14b6cea9a53475835",
            Hex.bytesToHex(EnsResolver.namehash("vitalik.eth")),
        )
    }
}

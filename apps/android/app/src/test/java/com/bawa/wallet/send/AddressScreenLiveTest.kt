package com.bawa.wallet.send

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G5 addendum, live: the recipient screen against the real
 * GoPlus endpoint. The keyless tier currently refuses
 * address_security calls (see the AddressScreen KDoc), so this
 * test pins the invariant that matters in every state of the
 * world: the call never throws, and an UNAVAILABLE result
 * always carries its failure kind — a failed screen is a
 * recorded failure, never a silent pass.
 */
class AddressScreenLiveTest {

    @Test
    fun screenNeverThrowsAndUnavailableAlwaysCarriesAFailure() = runBlocking {
        val result = AddressScreen.screen(
            chainId = 1L,
            address = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045",
        )
        if (result.level == ScreenLevel.UNAVAILABLE) {
            assertTrue(
                "UNAVAILABLE without a failure kind would read as a pass",
                result.failure != null,
            )
        }
        // T-03 (Job 5 Wave 4D): the test previously asserted nothing
        // at all when the screen produced a verdict. Pin the
        // level/flags coherence AddressScreen.evaluate guarantees
        // for every verdict, so a wrong SAFE/DANGER cannot pass
        // vacuously: a verdict carries no failure kind, SAFE
        // carries no flags, and CAUTION/DANGER are always backed
        // by at least one named flag.
        if (result.level != ScreenLevel.UNAVAILABLE) {
            assertTrue(
                "a verdict must not carry a failure kind",
                result.failure == null,
            )
        }
        if (result.level == ScreenLevel.SAFE) {
            assertTrue("SAFE with flags is incoherent", result.flags.isEmpty())
        }
        if (result.level == ScreenLevel.CAUTION || result.level == ScreenLevel.DANGER) {
            assertTrue(
                "${result.level} without a flag would read as unexplained",
                result.flags.isNotEmpty(),
            )
        }
    }
}

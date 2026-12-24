package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F5 (DL-003 deliberate-failure probe): a swallowed tour leg
 * MUST surface. qaRunCatching records the failure and the
 * @After assertion rethrows it as an aggregate
 * AssertionError — a tour whose legs all fail cannot pass.
 * This probe is the proof the registry is load-bearing, not
 * decorative.
 */
class QaRegistryProbeTest {

    @Test
    fun swallowedFailureIsRecordedAndRethrown() {
        qaRunCatching("probe-leg") {
            throw IllegalStateException("deliberate probe failure")
        }
        val recorded = QaNavFailures.recorded()
        assertEquals(1, recorded.size)
        assertTrue(recorded[0].contains("probe-leg"))
        assertTrue(recorded[0].contains("deliberate probe failure"))
        var error: AssertionError? = null
        try {
            qaAssertNoNavFailures("QaRegistryProbeTest")
        } catch (e: AssertionError) {
            error = e
        }
        assertTrue("registry must rethrow", error != null)
        assertTrue(error!!.message!!.contains("probe-leg"))
        // Drained: a clean assertion afterwards passes, so a
        // failed tour does not poison the next class.
        qaAssertNoNavFailures("QaRegistryProbeTest-clean")
    }

    @Test
    fun successfulLegRecordsNothing() {
        var ran = false
        qaRunCatching("probe-ok") { ran = true }
        assertTrue(ran)
        assertTrue(QaNavFailures.recorded().isEmpty())
    }
}

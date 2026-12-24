package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S6-2: the device-trust verdict ladder, pinned over signal
 * combinations — OK / WARN / BLOCK_SIGNING, the emulator cap,
 * and the debuggable-build calibration (info only, because
 * the only build ever delivered of this wallet is a debug
 * APK).
 */
class DeviceTrustPolicyTest {

    private fun verdict(signals: DeviceTrustSignals) =
        DeviceTrustPolicy.evaluate(signals).verdict

    @Test
    fun cleanDeviceIsOk() {
        val report = DeviceTrustPolicy.evaluate(DeviceTrustSignals())
        assertEquals(DeviceTrustVerdict.OK, report.verdict)
        assertTrue(report.findings.isEmpty())
        assertNull(DeviceTrustPolicy.signingBannerText(report))
        assertEquals(DeviceTrustPolicy.SETTINGS_OK_LINE, DeviceTrustPolicy.settingsHeadline(report))
    }

    @Test
    fun debuggableBuildAloneStaysOk() {
        // The delivered build IS a debug build; if this ever
        // warned, every signing review would carry a permanent
        // banner and the warning would mean nothing.
        val report = DeviceTrustPolicy.evaluate(DeviceTrustSignals(debuggableBuild = true))
        assertEquals(DeviceTrustVerdict.OK, report.verdict)
        assertEquals(listOf(DeviceTrustPolicy.INFO_DEBUGGABLE), report.info)
        assertNull(DeviceTrustPolicy.signingBannerText(report))
    }

    @Test
    fun singleAdverseSignalsWarn() {
        assertEquals(DeviceTrustVerdict.WARN, verdict(DeviceTrustSignals(suBinaryFound = true)))
        assertEquals(DeviceTrustVerdict.WARN, verdict(DeviceTrustSignals(rootManagerFound = true)))
        assertEquals(DeviceTrustVerdict.WARN, verdict(DeviceTrustSignals(selinuxPermissive = true)))
        assertEquals(DeviceTrustVerdict.WARN, verdict(DeviceTrustSignals(testKeysBuild = true)))
        assertEquals(DeviceTrustVerdict.WARN, verdict(DeviceTrustSignals(debuggerAttached = true)))
    }

    @Test
    fun suPlusRootManagerBlocks() {
        assertEquals(
            DeviceTrustVerdict.BLOCK_SIGNING,
            verdict(DeviceTrustSignals(suBinaryFound = true, rootManagerFound = true)),
        )
    }

    @Test
    fun permissiveSelinuxPlusAnyRootPathBlocks() {
        assertEquals(
            DeviceTrustVerdict.BLOCK_SIGNING,
            verdict(DeviceTrustSignals(selinuxPermissive = true, suBinaryFound = true)),
        )
        assertEquals(
            DeviceTrustVerdict.BLOCK_SIGNING,
            verdict(DeviceTrustSignals(selinuxPermissive = true, rootManagerFound = true)),
        )
    }

    @Test
    fun emulatorCapsTheVerdictAtWarn() {
        // Userdebug emulator images legitimately carry su and
        // test-keys; the full house still only warns — and the
        // instrumented suite, which signs on the emulator,
        // depends on this cap.
        val report = DeviceTrustPolicy.evaluate(
            DeviceTrustSignals(
                suBinaryFound = true,
                rootManagerFound = true,
                selinuxPermissive = true,
                testKeysBuild = true,
                emulator = true,
            ),
        )
        assertEquals(DeviceTrustVerdict.WARN, report.verdict)
        assertTrue(report.findings.contains(DeviceTrustPolicy.FINDING_EMULATOR))
    }

    @Test
    fun findingsFollowTheSignalOrder() {
        val report = DeviceTrustPolicy.evaluate(
            DeviceTrustSignals(
                debuggerAttached = true,
                suBinaryFound = true,
                emulator = true,
            ),
        )
        assertEquals(
            listOf(
                DeviceTrustPolicy.FINDING_SU,
                DeviceTrustPolicy.FINDING_EMULATOR,
                DeviceTrustPolicy.FINDING_DEBUGGER,
            ),
            report.findings,
        )
    }

    @Test
    fun warnBannerNamesTheFirstFindingAndTheSettingsPath() {
        val report = DeviceTrustPolicy.evaluate(DeviceTrustSignals(testKeysBuild = true))
        val banner = DeviceTrustPolicy.signingBannerText(report)
        assertTrue(banner!!.startsWith("Device warning: "))
        assertTrue(banner.contains(DeviceTrustPolicy.FINDING_TEST_KEYS))
        assertTrue(banner.contains("Device trust"))
        assertEquals(DeviceTrustPolicy.SETTINGS_WARN_LINE, DeviceTrustPolicy.settingsHeadline(report))
    }

    @Test
    fun blockMessageExplainsAndOffersTheRecoveryRoute() {
        val report = DeviceTrustPolicy.evaluate(
            DeviceTrustSignals(suBinaryFound = true, rootManagerFound = true),
        )
        val message = DeviceTrustPolicy.blockMessage("send", report)
        assertTrue(message.contains("won't send here"))
        assertTrue(message.contains(DeviceTrustPolicy.FINDING_SU))
        assertTrue(message.contains("still view your wallet and receive"))
        assertTrue(message.contains("recovery phrase on an unmodified device"))
        assertEquals(DeviceTrustPolicy.SETTINGS_BLOCK_LINE, DeviceTrustPolicy.settingsHeadline(report))
        // The exception carries the same message — the refusal
        // and its explanation are one object.
        val thrown = DeviceTrustBlockedException("send", report)
        assertEquals(message, thrown.message)
    }
}

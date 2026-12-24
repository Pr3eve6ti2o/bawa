package com.bawa.wallet.ui

import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.WalletApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

/**
 * B0-CRASH-HARDENING instrumented regression (H1 class): a
 * corrupt vault file must land on the unlock screen with a
 * plain error — never crash, and never arm the old
 * "already unlocked" amplifier on the next attempt. The
 * original file (if any) is restored afterwards.
 */
class CrashHardeningInstrumentedTest {

    @Test
    fun corruptVaultShowsPlainUnlockErrorAndNeverCrashes() {
        val app = ApplicationProvider.getApplicationContext<WalletApplication>()
        val vaultFile = File(app.filesDir, "vault.json")
        val original = if (vaultFile.exists()) vaultFile.readBytes() else null
        try {
            for (corrupt in listOf(
                "this is not json {{{",
                // Partial-state simulations (kill mid-creation):
                // empty file, truncated record.
                "",
                "{\"version\":2,\"saltB64\":\"AA",
                // Unknown-field record: Vault.load's strict parse
                // refuses it by design; the unlock tap must not.
                """{"version":2,"saltB64":"AA==","iterations":600000,""" +
                    """"passwordWrappedDkB64":"AA==","surpriseField":true}""",
                """{"version":99,"saltB64":"AA==","iterations":600000,""" +
                    """"passwordWrappedDkB64":"AA=="}""",
            )) {
                vaultFile.writeText(corrupt)
                lateinit var vm: WalletViewModel
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    vm = WalletViewModel(app)
                }
                assertEquals(Gate.LOCKED, vm.gate.value)
                // Two attempts: both plain errors, gate stays
                // LOCKED, no throw either time.
                repeat(2) {
                    val ok = vm.unlockWithPassword("any-password".toCharArray())
                    assertFalse(ok)
                    assertEquals(Gate.LOCKED, vm.gate.value)
                    assertEquals(
                        CrashHardeningPolicy.VAULT_UNREADABLE,
                        vm.lifecycleError.value,
                    )
                }
                assertFalse(vm.hasDeviceUnlock)
            }
        } finally {
            if (original != null) {
                vaultFile.writeBytes(original)
            } else {
                vaultFile.delete()
            }
        }
    }
}

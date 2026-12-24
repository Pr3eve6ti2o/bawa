package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.ui.screens.SettingsScreen
import com.bawa.wallet.vault.WalletOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * PR-8 (pipeline plan 7.11) settings-surface proof:
 *  - the backup-status line on Security & privacy states
 *    the recorded origin — CREATED wording for a vault
 *    created in-app, IMPORTED wording for an imported
 *    one (BackupStatusPolicy; the origin is written by
 *    the same createWallet call the onboarding flows
 *    end in);
 *  - the step-up toggle + threshold picker persist:
 *    after choosing them here, StepUpPolicy.load on the
 *    app's prefs (what any relaunch reads) returns them.
 * Methods run one per process with a pm clear between
 * (a vault is created once per app data).
 */
@OptIn(ExperimentalTestApi::class)
class PR8SettingsHarnessTest {
    @get:Rule
    val compose = createComposeRule()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun app() = InstrumentationRegistry.getInstrumentation()
        .targetContext.applicationContext as WalletApplication

    private fun vmWithVault(origin: WalletOrigin): WalletViewModel {
        lateinit var vm: WalletViewModel
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            vm = WalletViewModel(app())
            vm.createWallet(mnemonic, "test-password-1".toCharArray(), null, origin)
        }
        val deadline = System.currentTimeMillis() + 15_000
        while (vm.address.value == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(200)
        }
        assertTrue("vault never unlocked", vm.address.value != null)
        return vm
    }

    private fun save(name: String) = saveRootCapture(compose, name)

    private fun openSecurity(vm: WalletViewModel) {
        compose.setContent {
            MaterialTheme { SettingsScreen(vm, onBack = {}) }
        }
        compose.waitUntilExactlyOneExists(hasText("Security & privacy"), 15_000)
        compose.onNodeWithTag("settings-hub-security").performScrollTo()
        compose.onNodeWithTag("settings-hub-security").performClick()
        compose.waitUntilExactlyOneExists(hasText("Defense System report", substring = true), 15_000)
    }

    private fun backupLineText(): String {
        compose.onNodeWithTag("backup-status-line").performScrollTo()
        return compose.onNodeWithTag("backup-status-line")
            .fetchSemanticsNode().config[
                androidx.compose.ui.semantics.SemanticsProperties.Text,
            ].joinToString("") { it.text }
    }

    @Test
    fun createdVaultShowsCreatedBackupLine() {
        val vm = vmWithVault(WalletOrigin.CREATED)
        openSecurity(vm)
        // Q1 adaptation (Bawa, 7 Dec 2026): createWallet
        // now writes the explicit VERIFIED backup record, so
        // the line is BackupStatusPolicy's VERIFIED_LINE —
        // the timing-neutral verified wording. CREATED_LINE
        // remains the pre-Q1 fallback (no record + created
        // origin), pinned by the JVM suite. Same strength:
        // the rendered line is asserted verbatim against the
        // policy constant for the record this vault carries.
        assertEquals(BackupStatusPolicy.VERIFIED_LINE, backupLineText())
        Thread.sleep(400)
        save("pr8-settings-created.png")
    }

    @Test
    fun importedVaultShowsImportedLineAndStepUpPersists() {
        val vm = vmWithVault(WalletOrigin.IMPORTED)
        openSecurity(vm)
        assertEquals(BackupStatusPolicy.IMPORTED_LINE, backupLineText())
        Thread.sleep(400)
        save("pr8-settings-imported.png")

        // Step-up: default ON since Q2 (Bawa, 7 Dec
        // 2026) — with no stored preference the load reads
        // enabled and the picker is already revealed. The
        // toggle persists in BOTH directions: off stores an
        // OFF the flipped default must not override, on
        // stores it back; choosing $100 then persists.
        compose.onNodeWithTag("stepup-enabled").performScrollTo()
        compose.onNodeWithTag("stepup-enabled").assertExists()
        assertTrue(
            "no stored preference must load as enabled (the Q2 default)",
            StepUpPolicy.load(app().prefs).enabled,
        )
        compose.onNodeWithTag("stepup-enabled").performClick()
        Thread.sleep(800)
        assertTrue(
            "an explicit OFF must persist over the default",
            !StepUpPolicy.load(app().prefs).enabled,
        )
        compose.onNodeWithTag("stepup-enabled").performClick()
        Thread.sleep(800)
        save("pr8-settings-after-toggle.png")
        assertTrue(
            "the toggle must persist enabled to prefs",
            StepUpPolicy.load(app().prefs).enabled,
        )
        compose.waitUntilExactlyOneExists(
            hasText("Step-up above (US dollars): $1000"), 10_000,
        )
        compose.onNodeWithText("Step-up above (US dollars): $1000").performScrollTo()
        compose.onNodeWithText("Step-up above (US dollars): $1000").performClick()
        compose.waitUntilExactlyOneExists(hasText("$100"), 10_000)
        compose.onNodeWithText("$100").performClick()
        Thread.sleep(500)
        val loaded = StepUpPolicy.load(app().prefs)
        assertTrue("step-up must persist as enabled", loaded.enabled)
        assertEquals(
            "threshold must persist as 100",
            0, loaded.thresholdUsd.compareTo(java.math.BigDecimal("100")),
        )
        Thread.sleep(400)
        save("pr8-settings-stepup-on.png")
    }
}

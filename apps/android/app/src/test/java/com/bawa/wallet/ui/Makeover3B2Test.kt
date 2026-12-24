package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MAKEOVER III B2 doorway pins: one-kit migration, recovery
 * screen decision, safety copy/gates present verbatim.
 */
class Makeover3B2Test {

    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }

    private val doorwayFiles = listOf(
        "ui/screens/Onboarding.kt", "ui/screens/Unlock.kt",
        "ui/screens/WatchOnly.kt",
    )

    @Test fun doorwayHasNoRawButtonsWrappersDpOrAlphaLiterals() {
        val raw = Regex("""(?<![A-Za-z])(Button|TextButton|OutlinedButton|IconButton)\(""")
        val wrapper = Regex(
            """(?<![A-Za-z])(InfoRow|SectionLabel|WarningBanner|DetailsExpander|""" +
                """HubRow|SheetFact|PickerField|QuickAction|StatusChip|GroupCard|FilterButton)\(""",
        )
        doorwayFiles.forEach { f ->
            val src = read(f)
            assertEquals("$f raw buttons", 0, raw.findAll(src).count())
            assertEquals("$f wrapper call sites", 0, wrapper.findAll(src).count())
            assertEquals("$f dp literals", 0, Regex("""\d+\.dp""").findAll(src).count())
            assertEquals(
                "$f alpha literals", 0,
                Regex("""alpha = 0\.""").findAll(src).count(),
            )
        }
    }

    @Test fun recoveryScreenNamesPhraseImportWithoutBypass() {
        val unlock = read("ui/screens/Unlock.kt")
        assertTrue(unlock.contains("fun RecoveryContent"))
        // MAKEOVER IV B2: duplicate banner sentence removed;
        // the three points say it verbatim, once.
        // SA-01: copy lives in resources (verbatim EN
        // pinned in I18nSliceTest); pin the references.
        assertTrue(unlock.contains("R.string.unlock_import_with_phrase"))
        assertTrue(
            read("ui/screens/Onboarding.kt")
                .contains("R.string.onboarding_import_recovery_phrase"),
        )
        assertTrue(unlock.contains("\"unlock-forgot\""))
        // ClickTour W1: recovery back bar clears the status
        // bar and system Back returns to Unlock (dead back
        // arrow + exit-app reproduced live on 0.10.37); the
        // Watch stage bar carries the same inset.
        assertTrue(unlock.contains("statusBarsPadding()"))
        assertTrue(unlock.contains("BackHandler { showRecovery = false }"))
        assertTrue(
            read("ui/screens/Onboarding.kt")
                .contains("modifier = Modifier.statusBarsPadding()"),
        )
        // No destructive/bypass door from the locked gate.
        assertFalse(unlock.contains("createWallet"))
        assertFalse(unlock.contains("deleteWallet"))
    }

    @Test fun safetyGatesAndCopyStayVerbatim() {
        val onboarding = read("ui/screens/Onboarding.kt")
        // Backup points, ack, latch, quiz, deferral.
        assertTrue(onboarding.contains("R.string.onboarding_backup_point_lost_phone"))
        assertTrue(onboarding.contains("R.string.onboarding_backup_point_no_recovery"))
        assertTrue(onboarding.contains("R.string.onboarding_backup_point_anyone_sees"))
        assertTrue(onboarding.contains("R.string.onboarding_ack_anyone_can_take"))
        assertTrue(onboarding.contains("OnboardingLatchPolicy"))
        assertTrue(onboarding.contains("QuizPolicy.evaluate"))
        assertTrue(onboarding.contains("R.string.onboarding_remind_me_later"))
        assertTrue(onboarding.contains("R.string.onboarding_write_down_words"))
        // Password consequence + crash-diagnostic slot.
        assertTrue(onboarding.contains("R.string.onboarding_not_your_phrase"))
        assertTrue(onboarding.contains("externalError"))
        val unlock = read("ui/screens/Unlock.kt")
        assertTrue(unlock.contains("R.string.unlock_wrong_password"))
        assertTrue(unlock.contains("R.string.unlock_too_many_wrong"))
        assertTrue(unlock.contains("lifecycleError"))
        val watch = read("ui/screens/WatchOnly.kt")
        assertTrue(watch.contains("R.string.watch_only_heading")) // SA-01 B7-05
        assertTrue(watch.contains("R.string.watch_only_watching_no_keys"))
    }
}

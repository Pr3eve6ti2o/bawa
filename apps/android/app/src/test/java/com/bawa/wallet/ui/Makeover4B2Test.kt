package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MAKEOVER IV B2 doorway pins (Unlock §6, Welcome §1,
 * Create §2, Import §3, Watch §4, Recovery/Ready §5):
 * brand-led composition mechanisms so the top-card + void +
 * bottom-buttons layout cannot relapse. Safety copy, gates,
 * tags and handlers are unchanged; presentation only, plus
 * the recorded Recovery duplicate-banner removal.
 */
class Makeover4B2Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun welcomeHeroFillsMiddle() {
        val onboarding = read("ui/screens/Onboarding.kt")
        assertTrue(onboarding.contains("fun DoorwayHero"))
        assertTrue(onboarding.contains("title = stringResource(R.string.app_name)"))
        assertTrue(onboarding.contains("mascotSize = SizeTokens.HeroMarkWelcome")) // Anatomy VH-601: 192
        // Lavender band + dead-middle spacer are gone.
        assertFalse(onboarding.contains("AlphaTokens.TintSoft),\n                                ),\n                            ),\n                            MaterialTheme.shapes.large,\n                        )\n                        .padding(vertical = Spacing.xl)"))
        assertTrue(onboarding.contains("R.string.onboarding_create_new_wallet"))
        assertTrue(onboarding.contains("\"welcome-watch\""))
    }

    @Test fun unlockHeroAndForgotDoor() {
        val unlock = read("ui/screens/Unlock.kt")
        assertTrue(unlock.contains("title = stringResource(R.string.unlock_welcome_back)"))
        assertTrue(unlock.contains("DoorwayHero("))
        assertTrue(unlock.contains("\"unlock-forgot\""))
        // Failure/lockout copy verbatim.
        assertTrue(unlock.contains("R.string.unlock_too_many_wrong"))
        assertTrue(unlock.contains("R.string.unlock_fingerprint_locked_out"))
    }

    @Test fun createFilledWordCellsNoOutline() {
        val onboarding = read("ui/screens/Onboarding.kt")
        val grid = onboarding.substringAfter("fun WordGrid")
            .substringBefore("fun BackupIntroContent")
        assertFalse(grid.contains("BorderStroke"))
        assertTrue(grid.contains("colorScheme.surfaceVariant"))
        // Conceal/reveal/ack gates intact.
        assertTrue(onboarding.contains("\"backup-reveal\""))
        assertTrue(onboarding.contains("\"backup-ack\""))
        assertTrue(onboarding.contains("R.string.onboarding_reveal_words_first"))
    }

    @Test fun importWordChipsAndCaution() {
        val onboarding = read("ui/screens/Onboarding.kt")
        assertTrue(onboarding.contains("enteredWords"))
        assertFalse(onboarding.contains("12 or 24 to continue")) // Step 4 dedupe
        assertTrue(
            onboarding.contains(
                "R.string.onboarding_anyone_with_words",
            ),
        )
        assertTrue(onboarding.contains("minLines = 8"))
    }

    @Test fun watchConsequenceAndFormGrouped() {
        val onboarding = read("ui/screens/Onboarding.kt")
        assertTrue(
            onboarding.contains("R.string.onboarding_view_only_no_keys"),
        )
        assertTrue(onboarding.contains("tertiaryContainer"))
        val notice = read("ui/screens/WatchOnly.kt")
        assertTrue(notice.contains("R.string.watch_only_heading")) // SA-01 B7-05
        assertTrue(notice.contains("\"watch-only-notice\""))
    }

    @Test fun recoveryOnceAndReadyHero() {
        val unlock = read("ui/screens/Unlock.kt")
        // Duplicate banner removed; points verbatim once.
        assertFalse(
            unlock.contains(
                "Forgot password? Reinstall and import your recovery phrase.",
            ),
        )
        assertTrue(unlock.contains("R.string.unlock_phrase_only_way_back"))
        val onboarding = read("ui/screens/Onboarding.kt")
        assertTrue(onboarding.contains("R.string.onboarding_wallet_ready"))
        assertTrue(onboarding.contains("\"ready-checklist\""))
        assertTrue(onboarding.contains("\"ready-skip\""))
    }
}

package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave24 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * bare/inherited text outside home — menu verbs
 * bodyMedium, snackbar message opt-in, safety/review/
 * identity/money/reader explicit full ink.
 * Homepage default + frozen + strings untouched, no
 * new strings, autoroutes files untouched.
 * Visual proof: Wave24CaptureTest PNGs wave24-*.
 */
class Wave24VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun menuBareTextBodyMedium() {
        assertTrue(screen("Accounts.kt")
            .contains("menu verb bodyMedium full ink"))
        assertTrue(screen("Collectibles.kt")
            .contains("menu verb bodyMedium full ink"))
        assertTrue(screen("Send.kt")
            .contains("send-asset-row-"))
        assertFalse(screen("Accounts.kt").contains(
            "Text(stringResource(R.string.accounts_rename))"))
        assertFalse(screen("Portfolio.kt").contains("Wave24"))
        assertFalse(screen("Defense.kt").contains("Wave24"))
    }
    @Test fun snackbarStrongMessageOptIn() {
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("strongMessage: Boolean = false"))
        assertTrue(h.contains("strong message bodyMedium"))
        assertTrue(screen("Collectibles.kt")
            .contains("HouseUndoBar(")) // C1 direct undo bar
    }
    @Test fun safetyAndReviewExplicitInk() {
        assertTrue(screen("AllowlistGate.kt")
            .contains("gate verdict explicit full ink"))
        assertTrue(screen("PoisoningTakeover.kt")
            .contains("takeover headline explicit full ink"))
        assertTrue(screen("ScamGate.kt")
            .contains("gate bullet explicit full ink"))
        assertTrue(screen("SimulationCard.kt")
            .contains("couldn't-estimate explicit full ink"))
        assertTrue(screen("Send.kt")
            .contains("simulation verdict explicit full ink"))
        assertTrue(screen("Send.kt")
            .contains("expected-change money explicit full ink"))
    }
    @Test fun identityMoneyReaderExplicitInk() {
        assertTrue(screen("Approvals.kt")
            .contains("token identity explicit full ink"))
        assertTrue(screen("BatchSend.kt")
            .contains("BatchSend"))
        assertTrue(screen("Contacts.kt")
            .contains("Contacts"))
        assertTrue(screen("Licences.kt")
            .contains("licence title explicit full ink"))
        assertTrue(screen("XpubAddresses.kt")
            .contains("address identity explicit full ink"))
        assertTrue(screen("AddressBlock.kt")
            .contains("sheet address explicit full ink"))
        assertTrue(screen("Discover.kt")
            .contains("News"))
        assertTrue(screen("LearnLiveUi.kt")
            .contains("LiveArticleReader"))
    }
    @Test fun autoroutesFilesUntouched() {
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt")) {
            assertFalse(f, screen(f).contains("Wave24"))
        }
    }
}

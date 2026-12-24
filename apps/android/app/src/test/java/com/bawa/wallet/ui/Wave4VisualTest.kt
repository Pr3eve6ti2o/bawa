package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave4 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * finer-details fixes outside wave2/wave3-active files —
 * Accounts check-slot alignment, Learn header/row
 * alignment, Receive chevron species, Discover host.
 * Visual proof: Wave4CaptureTest PNGs connect3h/shots.
 */
class Wave4VisualTest {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String =
        File(root(), rel).readText()

    @Test
    fun accountsCheckSlotReservedEveryRow() {
        val accounts = read("ui/screens/Accounts.kt")
        // Both account + watch rows reserve the slot and
        // gap before the overflow disc.
        assertTrue(
            accounts.split("Spacer(Modifier.size(SizeTokens.DiscSmall))")
                .size - 1 >= 2,
        )
        assertTrue(accounts.contains("reserve the check slot"))
    }

    @Test
    fun learnHeaderUpdatedWrapsNeverEllipsises() {
        val learn = read("ui/screens/LearnLiveUi.kt")
        val header = learn.substringAfter("fun LearnLiveBlock")
            .substringBefore("when {")
        assertFalse(header.contains("TextOverflow.Ellipsis"))
        // Wave19: uncapped wrap + stacked stamp at
        // large font, stronger than 2 lines.
        assertTrue(header.contains("maxLines = Int.MAX_VALUE"))
        assertTrue(header.contains("stacks under the header"))
        assertTrue(header.contains("Spacer(Modifier.weight(1f))"))
    }

    @Test
    fun learnRowsShareThumbColumn() {
        val learn = read("ui/screens/LearnLiveUi.kt")
        // Live, skeleton and bundled all reserve LearnThumb.
        assertTrue(
            learn.split("SizeTokens.LearnThumb").size - 1 >= 3,
        )
        assertTrue(learn.contains("AppIcons.ExploreOutline"))
        assertTrue(
            learn.contains("article.source.take(1).uppercase()"),
        )
    }

    @Test
    fun receiveChevronHouseSpecies() {
        val receive = read("ui/screens/Receive.kt")
        val row = receive.substringAfter("fun ReceiveAssetRow")
            .substringBefore("HorizontalDivider")
        assertTrue(row.contains("SizeTokens.GlyphSmall"))
        assertTrue(row.contains("colorScheme.onSurface"))
    }

    @Test
    fun settingsIdentityNameWraps() {
        val settings = read("ui/screens/Settings.kt")
        assertTrue(settings.contains("long account names wrap"))
        assertFalse(settings.contains("TextOverflow.Ellipsis"))
    }

    @Test
    fun discoverHostReadableAndCommentTrue() {
        val discover = read("ui/screens/Discover.kt")
        assertFalse(discover.contains("can't\n * connect"))
        assertTrue(discover.contains("EIP-1193 provider"))
        assertFalse(discover.contains("typography.bodySmall"))
    }
}

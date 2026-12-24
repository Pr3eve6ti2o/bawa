package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MAKEOVER III B7 whole-app pins: one kit final (UiKit2
 * deleted, raw Material buttons only inside HouseKit's
 * primitives and the frozen Defense.kt), §38 sheet/dialog/
 * snackbar grammar, §40 widget privacy + shortcuts +
 * notifications. Safety gates untouched.
 */
class Makeover3B7Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    private fun resRoot(): File {
        val a = File("src/main/res")
        val b = File("app/src/main/res")
        return if (a.exists()) a else b
    }

    @Test fun oneKitFinalRawButtonsOnlyKitAndFrozen() {
        assertFalse(
            "UiKit2.kt deleted",
            File(root(), "ui/screens/UiKit2.kt").exists(),
        )
        val raw = Regex(
            """(?<![A-Za-z.])(Button|TextButton|OutlinedButton|IconButton|FilterChip)\(""",
        )
        val offenders = mutableListOf<String>()
        var total = 0
        root().walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            val n = raw.findAll(f.readText()).count()
            total += n
            if (n > 0 && f.name !in setOf("HouseKit.kt", "Defense.kt", "Widgets.kt")) {
                offenders += "${f.name}:$n"
            }
        }
        assertEquals("raw buttons outside kit/frozen: $offenders", 0, offenders.size)
        // 4 kit primitives + 2 frozen Defense buttons + the
        // frozen-forced legacy TextButton definition.
        // 13 Dec Makeover IV B7: +1 (8) — HouseSnackbarHost's
        // kit-internal inverse action TextButton (Undo); still
        // inside HouseKit, no screen-level raw button added.
        // 20 Dec Wave32: +1 (9) — HouseSnackbarHost's
        // kit-internal dismiss IconButton; still inside
        // HouseKit, no screen-level raw button added.
        // 20 Dec Wave34: +1 (10) — HouseSnackbarHost's
        // kit-internal stacked action TextButton
        // (large-font strong message); still inside
        // HouseKit, no screen-level raw button added.
        assertEquals(11, total) // C1-C3 +1 kit-internal
        // No alpha literals app-wide (tokens only).
        var alphas = 0
        root().walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            alphas += Regex("""alpha = 0\.""").findAll(f.readText()).count()
        }
        assertEquals(0, alphas)
        // Widgets keeps only the three frozen-forced wrappers.
        val widgets = read("ui/screens/Widgets.kt")
        listOf("WarningBanner", "InfoRow", "PickerField").forEach {
            assertFalse(widgets.contains("fun $it("))
        }
        assertTrue(widgets.contains("fun SectionLabel("))
        assertTrue(widgets.contains("fun StatusChip("))
        assertTrue(widgets.contains("fun TextButton("))
        // Strip/nav live in the one kit now.
        val kit = read("ui/screens/HouseKit.kt")
        assertTrue(kit.contains("fun StripRow("))
        assertTrue(kit.contains("fun NavTabIcon(")) // renamed 15 Dec 2026: one glyph both states, no animation
    }

    @Test fun sheetDialogSnackbarGrammar() {
        val kit = read("ui/screens/HouseKit.kt")
        assertTrue(kit.contains("fun HouseDialog("))
        assertTrue(kit.contains("fun HouseSnackbarHost("))
        assertTrue(kit.contains("fun HouseSheetTitle("))
        assertTrue(kit.contains("destructive: Boolean = false"))
        val sheet = read("ui/SheetContainer.kt")
        assertTrue(sheet.contains("SizeTokens.SheetRadius"))
        // F0: handle carries the metadata ink explicitly.
        assertTrue(sheet.contains("BottomSheetDefaults.DragHandle("))
        // Every AlertDialog call site is the kit's own.
        val dialogs = mutableListOf<String>()
        root().walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            if (f.readText().contains("AlertDialog(") && f.name != "HouseKit.kt") {
                dialogs += f.name
            }
        }
        assertEquals("AlertDialog outside kit: $dialogs", 0, dialogs.size)
        // Destructive consequence colour on remove/unverified.
        assertTrue(read("ui/screens/Portfolio.kt").contains("destructive = true"))
        assertTrue(read("ui/screens/SwapPickerSheet.kt").contains("destructive = true"))
        // Snackbar hosts all house grammar.
        listOf("Activity.kt").forEach { // C1 direct HouseUndoBar elsewhere
            assertTrue(read("ui/screens/$it").contains("HouseSnackbarHost("))
        }
    }

    @Test fun shortcutsNotificationsPrivacy() {
        // RETEST10H SA-10: home-screen widget removed entirely.
        assertFalse(File(resRoot(), "layout/widget_portfolio.xml").exists())
        val shortcuts = File(resRoot(), "xml/shortcuts.xml").readText()
        listOf("send", "receive", "swap", "scan").forEach {
            assertTrue(shortcuts.contains("@drawable/ic_shortcut_$it"))
            assertTrue(File(resRoot(), "drawable/ic_shortcut_$it.xml").exists())
        }
        listOf("data/SettleObserver.kt").forEach {
            val src = read(it)
            assertTrue(src.contains("R.color.brand_primary"))
            assertTrue(src.contains("setContentIntent("))
            assertTrue(src.contains("FLAG_IMMUTABLE"))
        }
    }

}

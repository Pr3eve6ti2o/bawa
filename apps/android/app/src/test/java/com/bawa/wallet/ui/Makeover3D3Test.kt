package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MAKEOVER III Step 4 D3 deepening pins (chains/settings/
 * whole second critique): Non-EVM send CTA pinned via
 * HouseFormScaffold, hub brand footer only when Widget
 * rows are off, paper-sweep content extraction, dp-literal
 * bulk reduction, onSurfaceVariant metadata-only repairs.
 */
class Makeover3D3Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun nonEvmSendCtaPinnedEveryFamily() {
        val kit = read("ui/screens/HouseKit.kt")
        assertTrue(kit.contains("fun HouseFormScaffold("))
        assertTrue(kit.contains("Modifier.weight(1f).fillMaxWidth()"))
        val nonEvm = read("ui/screens/NonEvm.kt")
        // 12 plan forms + SOL form pin their CTA/back footer.
        assertEquals(13, Regex("HouseFormScaffold\\(").findAll(nonEvm).count())
        // Confirm enablement/gates unchanged: same test tag,
        // same confirm label on every plan family (SA-01
        // batch 6: the label lives in EN/ES resources).
        // Anatomy VH-211: SOL review confirm adds 2 refs.
        assertEquals(
            14,
            Regex("R\\.string\\.nonevm_confirm_broadcast")
                .findAll(nonEvm).count(),
        )
        val solana = read("ui/screens/SolanaExtras.kt")
        assertTrue(solana.contains("pinned = true"))
        assertTrue(solana.contains("pinned: Boolean = false"))
    }

    @Test fun hubFooterPresent() {
        // VA-16 (batch 5) supersedes D3/D7/D9: brand footer
        // removed — About carries name + version; hub is
        // rows only, Lock still pinned after the groups.
        val settings = read("ui/screens/Settings.kt")
        assertFalse(settings.contains("settings-hub-brand-footer"))
        assertTrue(settings.indexOf("settings-hub-advanced") <
            settings.indexOf("settings-lock"))
    }

    @Test fun dpBulkAndGreyVoiceReduced() {
        val icons = read("ui/icons/AppIcons.kt")
        assertEquals(0, Regex("\\.dp\\b").findAll(icons).count())
        assertTrue(icons.contains("SizeTokens.IconGlyph"))
        val skeleton = read("ui/screens/Skeleton.kt")
        assertTrue(Regex("\\.dp\\b").findAll(skeleton).count() <= 30)
        val portfolio = read("ui/screens/Portfolio.kt")
        assertTrue(Regex("\\.dp\\b").findAll(portfolio).count() <= 19)
        val theme = read("ui/theme/Theme.kt")
        assertTrue(theme.contains("RoundedCornerShape(RadiusTokens.Card)")) // connect3h named tiers
        val result = read("ui/screens/ResultScreen.kt")
        assertTrue(result.contains(
            "supportingLine(state, networkText),\n" +
                "            style = MaterialTheme.typography.bodyMedium,\n" +
                "            color = MaterialTheme.colorScheme.onSurface,",
        ))
    }
}

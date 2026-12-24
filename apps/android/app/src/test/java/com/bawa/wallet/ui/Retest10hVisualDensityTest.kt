package com.bawa.wallet.ui

import com.bawa.wallet.ui.theme.SizeTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * RETEST10H visual-density phase (16 Dec 2026): VA-01/03/07/
 * 11/14/15/17/19/20/21/22 + loop2 eye verdict (stray dot,
 * oversized pills/rows, HyperEVM ellipsis, unexplained
 * chevrons, oversized position panel). Source pins in the
 * Retest10hFixesTest style; device re-drive is the
 * coordinator's.
 */
class Retest10hVisualDensityTest {

    private fun mainRoot(): File {
        val a = File("src/main")
        val b = File("app/src/main")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String =
        File(mainRoot(), "java/com/bawa/wallet/$rel").readText()

    @Test
    fun densityTokensAreMainstream() {
        // Visual pill inside a 48dp touch row; strip legible;
        // landscape content capped.
        assertEquals(40f, SizeTokens.SegmentPillHeight.value)
        assertEquals(6f, SizeTokens.AllocationStripHeight.value)
        assertEquals(640f, SizeTokens.ContentMaxWidth.value)
        assertEquals(48f, SizeTokens.TouchTarget.value)
        assertEquals(64f, SizeTokens.RowMinHeight.value)
    }

    @Test
    fun homeStrayDotSpinnerGone() {
        val p = read("ui/screens/Portfolio.kt")
        assertFalse(p.contains("CircularProgressIndicator"))
        assertFalse(p.contains("heroSpinnerVisible(refreshing"))
        // Freshness wording still states updating.
        assertTrue(p.contains("home-balance-label"))
    }

    @Test
    fun quickActionIsDiscNotWidePill() {
        val k = read("ui/screens/HouseKit.kt")
        val qa = k.substringAfter("fun HouseQuickAction")
            .substringBefore("fun HouseCompactSegment")
        assertTrue(qa.contains(".size(discSize)"))
        assertTrue(qa.contains(".clip(CircleShape)"))
        assertFalse(qa.contains(".fillMaxWidth()\n                .height(discSize)"))
    }

    @Test
    fun compactSegmentKeepsTouchFloor() {
        val k = read("ui/screens/HouseKit.kt")
        val seg = k.substringAfter("fun HouseCompactSegment")
            .substringBefore("StripRow")
        assertTrue(seg.contains("heightIn(min = SizeTokens.TouchTarget)"))
        // Wave19: pill grows at large font (heightIn min).
        assertTrue(seg.contains("heightIn(min = SizeTokens.SegmentPillHeight)"))
        assertTrue(seg.contains("Role.Tab"))
        val p = read("ui/screens/Portfolio.kt")
        assertTrue(p.contains("testTag = \"chart-range-segment\""))
        assertTrue(p.contains("testTag = \"chart-mode-segment\""))
        // VA-17 intent, batch2 VA-07 form: the merged
        // range+toggle row renders while loading (no
        // separate toggle row to reserve), and the segment
        // itself holds the 48dp touch floor asserted above.
        assertTrue(p.contains("if (points.size >= 2 || loading) item"))
    }

    @Test
    fun tokenRowsUseMainstreamDensity() {
        val p = read("ui/screens/Portfolio.kt")
        // COMPLETE-TEST: Bawa phone verdict restored
        // 0.10.5 home anatomy — 64dp floor rows, values at
        // the right edge, price before chain.
        assertTrue(p.contains("heightIn(min = SizeTokens.ThumbRowHeight)"))
        assertFalse(p.contains("Modifier.weight(1f, fill = false).align(Alignment.Top)"))
        assertTrue(p.contains("listOfNotNull(asset.chain.name, disambiguator, priceText)")) // anatomy identity-first
    }

    @Test
    fun landscapeCapsContentAndCompactsHero() {
        val p = read("ui/screens/Portfolio.kt")
        // VA-21 (batch 4): the cap moved to the root
        // scaffold for every screen; Home no longer
        // centres itself by margin.
        assertTrue(read("ui/AppRoot.kt").contains("SizeTokens.ContentMaxWidth"))
        assertFalse(p.contains("val pageMargin"))
        assertTrue(p.contains("if (!heroCompact) PortfolioPnlLine("))
        // BH-023/608: strip slot reserved inside !heroCompact.
        assertTrue(p.contains("com.bawa.wallet.ui.ChainAllocationPolicy.stripVisible("))
    }

    @Test
    fun chevronsLabelledAndPositionCompact() {
        val p = read("ui/screens/Portfolio.kt")
        // Batch 3 (minor12h item 4): the visible Explore
        // stepper below the chart is removed — screen, code
        // and strings. TalkBack custom actions survive.
        assertFalse(p.contains("R.string.portfolio_price_points"))
        assertFalse(p.contains("explore-previous"))
        assertFalse(p.contains("explore-next"))
        assertTrue(p.contains("CustomAccessibilityAction(previousPointLabel)"))
        assertTrue(p.contains("CustomAccessibilityAction(nextPointLabel)"))
        // Position panel: medium radius + md vertical padding.
        val pos = p.substringAfter("position panel was oversized")
        assertTrue(pos.contains("shape = MaterialTheme.shapes.medium"))
        assertTrue(pos.contains("vertical = Spacing.md"))
    }

    @Test
    fun sendReceiveSelectorHierarchyAndFieldClip() {
        val send = read("ui/screens/Send.kt")
        assertTrue(send.contains("HouseOutlinedField(")) // spec 23 Dec outlined send field
        assertTrue(send.contains("title = stringResource(R.string.send_asset)"))
        assertTrue(send.contains("\${it.symbol} · \${it.chain.name}"))
        val receive = read("ui/screens/Receive.kt")
        assertTrue(receive.contains("value = \"\$symbol · \${chain.name}\""))
        assertTrue(receive.contains("value = \"\${item.symbol} · \$networkName\""))
        // Safety warning copy untouched.
        assertTrue(receive.contains("R.string.receive_network_warning"))
        assertTrue(receive.contains("receive-network-warning"))
    }

    @Test
    fun receivePickerIsBottomSheet() {
        val receive = read("ui/screens/Receive.kt")
        assertTrue(receive.contains("fun ReceiveSelectorSheet("))
        assertTrue(receive.contains("HouseSheet(onDismissRequest = onDismiss)"))
        assertTrue(receive.contains("testTag(\"receive-selector-sheet\")"))
        // No inline expansion panel remains.
        assertFalse(receive.contains("asset switcher expands inline"))
    }

    @Test
    fun swapSelectorAndShortcutsClipped() {
        val swap = read("ui/screens/Swap.kt")
        val selector = swap.substringAfter("fun SwapSelectorRow")
            .substringBefore("fun SwapShortcuts")
        assertTrue(selector.contains(".clip(MaterialTheme.shapes.extraLarge)"))
        val cell = swap.substringAfter("fun ShortcutCell")
            .substringBefore("fun QuoteDiffCard")
        assertTrue(cell.contains("heightIn(min = SizeTokens.TouchTarget)"))
        assertTrue(cell.contains(".clip(MaterialTheme.shapes.extraLarge)"))
    }

    @Test
    fun plainTextActionsGetPillGround() {
        val k = read("ui/screens/HouseKit.kt")
        assertTrue(k.contains("pill: Boolean = false"))
        val p = read("ui/screens/Portfolio.kt")
        assertTrue(p.contains("portfolio_export_csv"))
        assertTrue(p.contains("pill = true"))
        val receive = read("ui/screens/Receive.kt")
        assertEquals(2, receive.split("pill = true").size - 1)
    }
}

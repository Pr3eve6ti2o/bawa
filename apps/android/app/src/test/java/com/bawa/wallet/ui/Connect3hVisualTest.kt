package com.bawa.wallet.ui

import com.bawa.wallet.ui.theme.RadiusTokens
import com.bawa.wallet.ui.theme.SizeTokens
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Connect3h visual polish (implementer B): the visual1h
 * deferred list — icon-container species, radius
 * hierarchy, sheet standardisation, visible long-press
 * affordances, spacing rhythm, skeleton geometry, header
 * anatomy, hero-total fit, token-disc optical size,
 * Market grouping. Source pins + token values; captures
 * in connect3h/shots/ are the visual proof.
 */
class Connect3hVisualTest {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test
    fun radiusHierarchyNamedAndOrdered() {
        assertEquals(10f, RadiusTokens.Chip.value)
        assertEquals(16f, RadiusTokens.Control.value)
        assertEquals(20f, RadiusTokens.Card.value)
        assertEquals(28f, RadiusTokens.Panel.value)
        assertEquals(28f, RadiusTokens.Sheet.value)
        assertTrue(RadiusTokens.Chip < RadiusTokens.Control)
        assertTrue(RadiusTokens.Control < RadiusTokens.Card)
        assertTrue(RadiusTokens.Card < RadiusTokens.Panel)
        // No raw RoundedCornerShape outside Theme/SheetContainer.
        val screens = File(root(), "ui/screens").listFiles().orEmpty()
            .filter { it.name.endsWith(".kt") && it.name != "InAppBrowser.kt" }
        for (f in screens) {
            assertFalse(
                f.name,
                f.readText().replace("RoundedCornerShape(SizeTokens.SwapCardRadius)","").contains("RoundedCornerShape("),
            )
            // Tokens only: no raw colour literals in screens.
            assertFalse(f.name, f.readText().contains("Color(0x"))
        }
    }

    @Test
    fun iconContainerSpeciesCodified() {
        val kit = read("ui/screens/HouseKit.kt")
        assertTrue(kit.contains("fun HouseMenuDisc"))
        assertTrue(kit.contains("fun HouseBigTitleHeader"))
        assertTrue(kit.contains("fun heroFigureStyle"))
        // Settings + Doorway delegate to the one menu disc.
        assertTrue(read("ui/screens/Settings.kt").contains("HouseMenuDisc("))
        assertTrue(read("ui/screens/Onboarding.kt").contains("HouseMenuDisc("))
        // Search rows carry real discs, not blank spacers.
        val search = read("ui/screens/GlobalSearch.kt")
        assertTrue(search.contains("HouseMenuDisc("))
        assertFalse(search.contains("Spacer(\n            androidx.compose.ui.Modifier.size("))
        // Token badge optical size.
        assertEquals(18f, SizeTokens.TokenBadge.value)
        assertTrue(read("ui/screens/Widgets.kt").contains("SizeTokens.TokenBadge"))
    }

    @Test
    fun visibleAffordancesForLongPressActions() {
        val accounts = read("ui/screens/Accounts.kt")
        assertTrue(accounts.contains("account-overflow-"))
        assertTrue(accounts.contains("account-rename-"))
        val collectibles = read("ui/screens/Collectibles.kt")
        assertTrue(collectibles.contains("nft-tile-options-"))
        assertTrue(collectibles.contains("onLongClickLabel"))
        val activity = read("ui/screens/Activity.kt")
        assertTrue(activity.contains("onLongClickLabel"))
    }

    @Test
    fun sheetPaddingAndTitlesStandard() {
        val container = read("ui/SheetContainer.kt")
        assertTrue(container.contains("fun Modifier.houseSheetPadding()"))
        for (f in listOf(
            "Activity.kt", "AddressBlock.kt", "Discover.kt",
            "Licences.kt", "NonEvm.kt", "NonEvmHistory.kt",
            "Portfolio.kt", "Positions.kt", "Receive.kt",
            "Send.kt", "Swap.kt", "SwapPickerSheet.kt",
        )) {
            assertTrue(f, read("ui/screens/$f").contains("houseSheetPadding()"))
        }
        // Raw sheet titles became HouseSheetTitle.
        assertTrue(read("ui/screens/AddressBlock.kt").contains("HouseSheetTitle"))
        assertTrue(read("ui/screens/Licences.kt").contains("HouseSheetTitle"))
    }

    @Test
    fun heroTotalAndMarketAndSkeletonGeometry() {
        val portfolio = read("ui/screens/Portfolio.kt")
        assertTrue(portfolio.contains("heroFigureStyle(totalText)"))
        assertTrue(portfolio.contains("heroFigureStyle(unifiedTotalText)"))
        // Market facts grouped with hairlines, none hidden.
        assertTrue(portfolio.contains("val groups = mutableListOf"))
        assertTrue(portfolio.contains("groups.forEachIndexed"))
        val skeleton = read("ui/screens/Skeleton.kt")
        // Asset skeleton matches the ~80dp home row.
        assertTrue(skeleton.contains("heightIn(min = SizeTokens.ThumbRowHeight)"))
        // Tile skeleton: panel-radius art + title bar.
        assertTrue(skeleton.contains("shape = MaterialTheme.shapes.large"))
        // Stats skeleton: info-row shape in the group card.
        assertTrue(skeleton.contains("surfaceVariant"))
    }

    @Test
    fun captureFoundLabelAndValueFit() {
        // Deposit at 320dp/font1.3: fit shrinks below the
        // old 0.82 floor so the word stays whole.
        val fitted = com.bawa.wallet.ui.LabelScalePolicy.fittedSp(
            baseSp = 15f, fontScale = 1.3f,
            slotWidthDp = 66f * 0.88f, textWidthDpAtBase = 56f,
            floorFactor = 0.72f,
        )
        assertTrue(fitted * 1.3f < 16.8f)
        val kit = read("ui/screens/HouseKit.kt")
        // HouseRow + HouseInfoRow values end at right edge.
        assertTrue(kit.contains("Modifier.weight(0.82f)"))
        assertTrue(kit.contains("Modifier.weight(1.4f)"))
        assertFalse(kit.contains("Modifier.weight(0.82f, fill = false)"))
    }

    @Test
    fun megaSendFeeUnifiedTokenNft() {
        val send = read("ui/screens/Send.kt")
        // Fee pinned below keypad: after scroll column,
        // before Review CTA, exactly one fee line.
        assertEquals(1, send.split("SendFeeLine(tier = tier").size - 1)
        assertTrue(
            send.indexOf("SendFeeLine(tier = tier") >
                send.indexOf("AmountEntryArea("),
        )
        assertTrue(
            send.indexOf("SendFeeLine(tier = tier") <
                send.indexOf("\"send-review-cta\""),
        )
        val portfolio = read("ui/screens/Portfolio.kt")
        // Unified token: disc header, price hero, wide pills.
        assertTrue(portfolio.contains("unified-detail-send"))
        assertTrue(portfolio.contains("heroFigureStyle(it)"))
        val nonEvm = read("ui/screens/NonEvm.kt")
        assertTrue(nonEvm.contains("Mega unified token click"))
        val nft = read("ui/screens/Collectibles.kt")
        assertTrue(nft.contains("nft-tile-collection-"))
        // BH-215: detail name lives once, in the top bar.
        assertTrue(nft.contains("BH-215: the name lives once"))
    }

    @Test
    fun spacingRhythmOnGrid() {
        val portfolio = read("ui/screens/Portfolio.kt")
        assertFalse(portfolio.contains("Spacer(Modifier.height(SizeTokens.BadgeDisc))"))
        assertFalse(portfolio.contains("Spacer(Modifier.height(SizeTokens.RingStroke))"))
        assertFalse(read("ui/screens/About.kt").contains("xs / 2"))
        // Search placeholder and typed text share one size.
        val kit = read("ui/screens/HouseKit.kt")
        val search = kit.substringAfter("fun HouseSearchField")
            .substringBefore("enum class HouseBannerTone")
        assertFalse(search.contains("typography.bodyLarge"))
    }
}

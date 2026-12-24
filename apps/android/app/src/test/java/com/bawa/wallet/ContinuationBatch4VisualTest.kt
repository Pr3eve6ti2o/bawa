package com.bawa.wallet

import com.bawa.wallet.ui.AccountUi
import com.bawa.wallet.ui.ManageWalletPolicy
import com.bawa.wallet.ui.AssetFamily
import com.bawa.wallet.ui.theme.SizeTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal

/**
 * Continuation fix batch 4, Worker A (17 Dec 2026):
 * VA-16 (non-Settings slice; Settings.kt is the i18n
 * worker's), VA-19 (price/share/affordance slice; chart +
 * direct actions deferred — product call per audit),
 * VA-21 (root-scaffold cap), VA-28 (already landed batch 1,
 * re-pinned), VA-29, VA-30. Compose surfaces are
 * source-pinned (batch 1-3 pattern); policies exercised
 * directly. No live network.
 */
class ContinuationBatch4VisualTest {

    private fun mainFile(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }

    private fun screen(name: String): String = mainFile("ui/screens/$name")

    // ---- VA-16: account name normalises outside Settings ----

    @Test
    fun displayNameNormalisesStoredDefaultOnly() {
        assertEquals(
            "Account 1",
            ManageWalletPolicy.displayName(AccountUi(0, "Account 01", "0x0")),
        )
        // Custom label that merely looks like a default stays.
        assertEquals(
            "Account 5",
            ManageWalletPolicy.displayName(AccountUi(0, "Account 5", "0x0")),
        )
        assertEquals(
            "Savings",
            ManageWalletPolicy.displayName(AccountUi(1, "Savings", "0x0")),
        )
    }

    @Test
    fun homeAndReceiveUseDisplayNameNotRawName() {
        val portfolio = screen("Portfolio.kt")
        assertFalse(portfolio.contains("currentAccount?.name"))
        assertTrue(portfolio.contains("ManageWalletPolicy"))
        val receive = screen("Receive.kt")
        assertFalse(receive.contains("accounts.map { it.name }"))
        // Options and value normalise together (selector match).
        assertEquals(
            2,
            Regex("ManageWalletPolicy\\.displayName").findAll(receive).count(),
        )
        // Deferred: Settings hub footer/rows/identity
        // (Settings.kt owned by the i18n worker this batch).
    }

    // ---- VA-19: unified screen carries price, share, affordance ----

    private fun member(chain: String, usd: String?): AssetFamily.Member =
        AssetFamily.Member(
            chainId = chain.hashCode().toLong(),
            chainName = chain,
            symbol = "ETH",
            amount = BigDecimal.ONE,
            usdValue = usd?.let { BigDecimal(it) },
            usdPrice = BigDecimal("3000"),
            evm = null,
            nonEvm = null,
        )

    @Test
    fun sharePercentIsHonestAboutMissingData() {
        val group = AssetFamily.Unified(
            "ETH", "Ethereum",
            listOf(member("Ethereum", "75"), member("Base", "25")),
        )
        assertEquals(75, group.sharePercent(group.sortedMembers[0]))
        assertEquals(25, group.sharePercent(group.sortedMembers[1]))
        // Unpriced member: no share claimed.
        val unpriced = AssetFamily.Unified(
            "ETH", "Ethereum",
            listOf(member("Ethereum", "75"), member("Base", null)),
        )
        assertNull(unpriced.sharePercent(unpriced.sortedMembers[1]))
        // Zero total: no division, no share.
        val zero = AssetFamily.Unified(
            "ETH", "Ethereum",
            listOf(member("Ethereum", "0"), member("Base", "0")),
        )
        assertNull(zero.sharePercent(zero.sortedMembers[0]))
        // Rounding half-up, clamped.
        val thirds = AssetFamily.Unified(
            "ETH", "Ethereum",
            listOf(member("A", "1"), member("B", "2")),
        )
        assertEquals(67, thirds.sharePercent(thirds.sortedMembers[0]))
    }

    @Test
    fun unifiedScreenShowsPriceShareAndChevron() {
        val portfolio = screen("Portfolio.kt")
        val unified = portfolio.substringAfter("fun UnifiedTokenScreen(")
            .substringBefore("fun AssetRowContent(")
        // Name title, symbol in metadata line.
        assertTrue(unified.contains("group.name.ifBlank { group.symbol }")) // mega unified header disc+name (was top-bar title)
        assertTrue(unified.contains("group.symbol + \" · \" +"))
        // Price + 24h change, market data (not masked).
        assertTrue(unified.contains("unified-detail-price"))
        assertTrue(unified.contains("formatTokenUnitPrice(")) // mega price hero (was row price text)
        assertTrue(unified.contains("ChangePill(change)"))
        // Member metadata is share, hidden-balances safe.
        assertTrue(unified.contains("group.sharePercent(member)"))
        assertTrue(unified.contains("R.string.portfolio_share_of_total"))
        assertTrue(unified.contains("if (hideBalances)"))
        assertFalse(unified.contains("metadata = member.symbol,"))
        // Row affordance + button role.
        assertTrue(unified.contains("clickable(role = Role.Button)"))
        assertTrue(unified.contains("AppIcons.ChevronRightOutline"))
        // Deferred: chart (needs vm market load on this
        // screen) and direct Send/Receive/Swap on the
        // highest chain — audit flags a product call, and
        // Bawa's direction is actions act on the
        // TAPPED chain (member row -> token page, kept).
    }

    // ---- VA-21: cap in root scaffold, margin token ----

    @Test
    fun contentCapLivesInRootScaffold() {
        assertEquals(640f, SizeTokens.ContentMaxWidth.value)
        assertEquals(16f, SizeTokens.PageMargin.value)
        val appRoot = mainFile("ui/AppRoot.kt")
        val scaffold = appRoot.substringAfter(") { padding ->")
        assertTrue(scaffold.contains("SizeTokens.ContentMaxWidth"))
        // widthIn outside fillMaxSize (cap bounds the
        // constraints fillMaxSize then fills; the reverse
        // order would force min > max on wide screens).
        assertTrue(
            scaffold.substringAfter(".widthIn(")
                .contains(".fillMaxSize(),"),
        )
        assertFalse(scaffold.contains(".fillMaxSize()\n                .widthIn("))
        // Open WebView stays edge-to-edge.
        assertTrue(scaffold.contains("if (webViewOpen)"))
        assertTrue(scaffold.contains("Dp.Unspecified"))
        // Home no longer double-counts its own margin.
        val portfolio = screen("Portfolio.kt")
        assertFalse(portfolio.contains("val pageMargin"))
        assertTrue(portfolio.contains("horizontal = SizeTokens.PageMargin"))
        // Deferred: per-screen margin census (xl/md sites)
        // and bottom-nav cap — capture-judged, not bulk-edited.
    }

    // ---- VA-28: About hierarchy (landed batch 1, re-pinned) ----

    @Test
    fun aboutHeadingOutranksRows() {
        val about = screen("About.kt")
        val heading = about.substringAfter("VA-28: heading outranks")
            .substringBefore("Spacer(Modifier.height(Spacing.sm))")
        assertTrue(heading.contains("typography.titleLarge"))
        assertTrue(heading.contains("colorScheme.onSurface"))
        assertFalse(heading.contains("onSurfaceVariant"))
        // Rows stepped down under it (VA-08).
        assertTrue(about.contains("typography.titleMedium"))
        assertTrue(about.contains("horizontal = SizeTokens.PageMargin"))
    }

    // ---- VA-29: NFT badge, video label, Hidden in toolbar ----

    @Test
    fun nftBadgeAndVideoLabelStepped() {
        val collectibles = screen("Collectibles.kt")
        val badge = collectibles.substringAfter("Chain badge, lower-left")
            .substringBefore("Title below the art")
        assertTrue(badge.contains("colorScheme.surfaceVariant"))
        assertFalse(badge.contains("OverlayColors.OnImage"))
        assertTrue(badge.contains("nft-chain-badge-"))
        // Both video badges (tile + detail) labelLarge (wave17).
        assertEquals(
            2,
            Regex("collectibles_video\\)[\\s\\S]{0,220}labelLarge")
                .findAll(collectibles).count(),
        )
    }

    @Test
    fun hiddenEntryLivesOnToolbarLineNotFooter() {
        val collectibles = screen("Collectibles.kt")
        // One entry, same words/tag/destination.
        assertEquals(
            1,
            Regex("nft-hidden-entry").findAll(collectibles).count(),
        )
        assertTrue(collectibles.contains("R.string.collectibles_hidden_items"))
        assertTrue(collectibles.contains("showHidden = true"))
        // It renders in the toolbar row, before the search field.
        assertTrue(
            collectibles.indexOf("nft-hidden-entry") <
                collectibles.indexOf("HouseSearchField("),
        )
        // Footer HouseRow form is gone.
        assertFalse(
            collectibles.contains("title = \"Hidden items"),
        )
    }

    // ---- VA-30: figure fit floor never wraps ----

    @Test
    fun monoFigureLadderReachesTitleSmallAndNeverWraps() {
        val houseKit = screen("HouseKit.kt")
        val figure = houseKit.substringAfter("fun HouseMonoFigure(")
            .substringBefore("fun HouseInfoRow(")
        assertTrue(figure.contains("type.bodyMedium.asFigures()"))
        assertTrue(figure.contains("type.titleSmall.asFigures()"))
        // Still step-down only from the caller's style.
        assertTrue(figure.contains("filter { it.fontSize < style.fontSize }"))
        // One line, ellipsis last resort, full figure spoken.
        assertTrue(figure.contains("maxLines = 1"))
        assertTrue(figure.contains("softWrap = false"))
        assertTrue(figure.contains("overflow = TextOverflow.Ellipsis"))
        assertTrue(figure.contains("contentDescription = text"))
    }
}

package com.bawa.wallet

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.ui.screens.InAppBrowserPolicy
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Continuation fix batch 1 (17 Dec 2026): VA-02/04/05/06/08/
 * 11/13/28, SA-02/04, DR-01/05. Compose surfaces are
 * source-pinned; the Routescan cursor/leg and the browser
 * phishing policy are exercised directly. No live network.
 */
class ContinuationBatch1Test {

    private fun mainFile(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }

    private fun screen(name: String): String = mainFile("ui/screens/$name")

    private fun json(raw: String): JsonObject =
        Json.parseToJsonElement(raw).jsonObject

    private val owner = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"
    private val contract = "0x1111111111111111111111111111111111111111"

    // ---- VA-02: safety subtitles wrap, never ellipsise ----

    @Test
    fun defenseSubtitlesWrapAtBodySmall() {
        // Wave14: safety subtitles bodyMedium full ink
        // (was bodySmall/grey); wrap-in-full unchanged.
        val settings = screen("Settings.kt")
        val toggle = settings.substringAfter("fun DefenseToggleRow")
            .substringBefore("fun ImpactCeilingRow")
        assertTrue(toggle.contains("typography.bodyMedium"))
        assertFalse(toggle.contains("maxLines"))
        assertFalse(toggle.contains("Ellipsis"))
        val impact = settings.substringAfter("fun ImpactCeilingRow")
            .substringBefore("Spacer(Modifier.height(Spacing.md))")
        assertTrue(impact.contains("typography.bodyMedium"))
        assertTrue(impact.contains("colorScheme.onSurface,"))
        assertFalse(impact.contains("maxLines"))
        assertFalse(impact.contains("Ellipsis"))
    }

    // ---- VA-04: money is Inter figures, mono is addresses ----

    @Test
    fun contactsAndSwapMoneyIsNotMono() {
        val contacts = screen("Contacts.kt")
        assertFalse(contacts.contains("asMono"))
        assertEquals(2, Regex("asFigures\\(\\)").findAll(contacts).count())
        val swap = screen("Swap.kt")
        assertFalse(swap.contains("MonoFamily"))
        assertTrue(
            swap.contains("SpanStyle(fontFeatureSettings = \"tnum\")"),
        )
    }

    // ---- VA-05: warning TEXT uses warningColor(); fills stay ----

    @Test
    fun settlingPendingTextUsesWarningColor() {
        val activity = screen("Activity.kt")
        assertTrue(activity.contains("stringResource(R.string.activity_settling) to warningColor()")) // SA-01 batch8
        assertEquals(
            2,
            Regex("PendingStuckPolicy\\.WORD to warningColor\\(\\)")
                .findAll(activity).count(),
        )
        // Disc/dot fills keep the raw amber (not text).
        assertTrue(activity.contains("item.pending -> SemanticColors.Warning"))
        val portfolio = screen("Portfolio.kt")
        assertTrue(
            portfolio.contains(
                "stringResource(R.string.portfolio_pending) to com.bawa.wallet.ui.theme.warningColor()",
            ),
        )
    }

    // ---- VA-06 + VA-11: Manage balance/total/placeholder ----

    @Test
    fun manageBalanceNeverEllipsisesAndTotalShownOnce() {
        val accounts = screen("Accounts.kt")
        assertFalse(accounts.contains("accounts-group-total"))
        assertTrue(accounts.contains("placeholder = stringResource(R.string.accounts_search_accounts)")) // SA-01 batch8
        val balance = accounts.substringAfter("VA-06: money never ellipsises")
            .substringBefore("account-worth-")
        assertFalse(balance.contains("Ellipsis"))
        // Wave38: uncapped is explicit MAX_VALUE, never a finite cap.
        assertTrue(balance.contains("maxLines = Int.MAX_VALUE"))
        // Honesty lines under Total assets stay.
        assertTrue(accounts.contains("net-worth-honesty"))
        assertTrue(accounts.contains("R.string.accounts_watch_not_included")) // SA-01
    }

    @Test
    fun searchPlaceholderIsBodyMedium() {
        val houseKit = screen("HouseKit.kt")
        val field = houseKit.substringAfter("fun HouseSearchField")
            .substringBefore("enum class HouseBannerTone")
        val placeholder = field.substringAfter("VA-11: placeholder")
        assertTrue(placeholder.contains("typography.bodyMedium"))
    }

    // ---- VA-08 + VA-28: About rhythm and hierarchy ----

    @Test
    fun aboutRowsShrunkHeadingOutranks() {
        val about = screen("About.kt")
        assertFalse(about.contains("padding(vertical = Spacing.xl)"))
        // Anatomy menu species: About rows 74dp (vpad md).
        assertTrue(
            about.contains("padding(vertical = Spacing.md)"),
        )
        assertFalse(
            about.contains(
                "typography.titleLarge\n                    .copy(fontWeight = FontWeight.Bold)",
            ),
        )
        assertTrue(about.contains("typography.titleMedium"))
        assertTrue(about.contains("entry.subtitle"))
        val subtitle = about.substringAfter("entry.subtitle")
        // Wave14: About subtitle bodyMedium full ink.
        assertTrue(subtitle.contains("typography.bodyMedium"))
        val heading = about.substringAfter("VA-28: heading outranks")
            .substringBefore("Spacer(Modifier.height(Spacing.sm))")
        assertTrue(heading.contains("typography.titleLarge"))
        assertTrue(heading.contains("colorScheme.onSurface,"))
    }

    // ---- VA-13 + connect3h: NFT tile one-line reserve,
    // visible options disc (long-press-only was invisible), columns ----

    @Test
    fun nftTileDropsDiscAndReservesOneLine() {
        val collectibles = screen("Collectibles.kt")
        assertTrue(collectibles.contains("MoreVertOutline"))
        assertTrue(collectibles.contains("nft-tile-options-"))
        assertTrue(collectibles.contains("onLongClickLabel"))
        assertTrue(collectibles.contains("R.string.collectibles_options_for"))
        assertTrue(collectibles.contains("lineHeight.toDp() * 3")) // anatomy VH-332 uniform 3-line reserve
        // Two lines still allowed for long names.
        assertTrue(collectibles.contains("heightIn(min = titleMinHeight)"))
        // Width-based columns, not fixed 2-up.
        assertTrue(collectibles.contains("BoxWithConstraints"))
        assertTrue(collectibles.contains("items.chunked(columns)"))
        assertFalse(collectibles.contains("items.chunked(2)"))
    }

    // ---- SA-02: GlobalSearch load errors carry Retry ----

    @Test
    fun globalSearchErrorsHaveWiredRetry() {
        val search = screen("GlobalSearch.kt")
        assertTrue(search.contains("\"global-search-trending-retry\""))
        assertTrue(search.contains("\"global-search-market-retry\""))
        assertEquals(
            2,
            Regex("actionLabel = stringResource\\(R\\.string\\.common_retry\\)")
                .findAll(search).count(),
        )
        assertTrue(search.contains("onRetryTrending = { vm.loadTrendingPools(force = true) }"))
        assertTrue(search.contains("onRetryMarket = { vm.searchMarket(query) }"))
    }

    // ---- SA-04: in-page navigation is phishing-checked ----

    @Test
    fun browserPhishingWarningFlagsListedAndLookalikeOnly() {
        // Bundled-list host.
        assertNotNull(
            InAppBrowserPolicy.phishingWarning(
                "https://metamask-secure-login.com/verify",
            ),
        )
        // Lookalike: brand + bait on a non-canonical host.
        assertNotNull(
            InAppBrowserPolicy.phishingWarning(
                "https://uniswap-claim.example.com/",
            ),
        )
        // Canonical and ordinary hosts are not flagged
        // (not-listed is never presented as "safe").
        assertNull(
            InAppBrowserPolicy.phishingWarning("https://app.uniswap.org/swap"),
        )
        assertNull(
            InAppBrowserPolicy.phishingWarning("https://example.com/article"),
        )
    }

    @Test
    fun browserNavigationAndRedirectsAreChecked() {
        val browser = screen("InAppBrowser.kt")
        val override = browser.substringAfter("override fun shouldOverrideUrlLoading")
            .substringBefore("override fun onPageStarted")
        assertTrue(override.contains("phishingWarning(target)"))
        assertTrue(override.contains("phishingWarning = warning"))
        val started = browser.substringAfter("override fun onPageStarted")
            .substringBefore("override fun onPageFinished")
        assertTrue(started.contains("redirectBlock(pageUrl)"))
        assertTrue(started.contains("RedirectBlock.INSECURE"))
        assertTrue(started.contains("adoptableAsCurrent(pageUrl)"))
        assertTrue(started.contains("view?.stopLoading()"))
        assertTrue(browser.contains("\"inapp-browser-phishing\""))
        assertTrue(browser.contains("HouseBannerTone.DANGER"))
    }

    // ---- DR-01: Routescan cursor, live shape ----

    @Test
    fun routescanCursorPrefersNextTokenFromLiveShape() {
        // Live shape (17 Dec 2026): relative next + nextToken.
        val live = json(
            """{"items":[],"link":{"next":"/v2/network/mainnet/evm/1/address/$owner""" +
                """/erc721-holdings?limit=100&next=tok123","nextToken":"tok123"}}""",
        )
        assertEquals("tok123", NftService.routescanNextCursor(live))
        // Relative next without nextToken: prefixed to an
        // absolute URL the caller loads directly.
        val relativeOnly = json(
            """{"items":[],"link":{"next":"/v2/network/mainnet/evm/1/address/$owner""" +
                """/erc721-holdings?limit=100&next=tok9"}}""",
        )
        assertEquals(
            "https://api.routescan.io/v2/network/mainnet/evm/1/address/$owner" +
                "/erc721-holdings?limit=100&next=tok9",
            NftService.routescanNextCursor(relativeOnly),
        )
        // Absolute next and plain-token shapes unchanged.
        val absolute = json(
            """{"items":[],"link":{"next":"https://api.routescan.io/v2/x?next=t2"}}""",
        )
        assertEquals(
            "https://api.routescan.io/v2/x?next=t2",
            NftService.routescanNextCursor(absolute),
        )
        val token = json("""{"items":[],"link":{"next":"cur1"}}""")
        assertEquals("cur1", NftService.routescanNextCursor(token))
        assertNull(NftService.routescanNextCursor(json("""{"items":[]}""")))
        // Blank nextToken falls through to next.
        val blankToken = json(
            """{"items":[],"link":{"next":"/v2/x?next=t3","nextToken":""}}""",
        )
        assertEquals(
            "https://api.routescan.io/v2/x?next=t3",
            NftService.routescanNextCursor(blankToken),
        )
    }

    @Test
    fun routescanPageTwoSendsNextTokenNotEncodedPath() = runBlocking {
        val urls = mutableListOf<String>()
        val service = NftService(
            routescanGet = { url ->
                urls += url
                when {
                    "erc1155" in url -> json("""{"items":[]}""")
                    "next=tok123" in url -> json(
                        """{"items":[{"tokenAddress":"$contract","tokenId":"2",""" +
                            """"collectionName":"Seals","collectionSymbol":"SEAL"}]}""",
                    )
                    else -> json(
                        """{"items":[{"tokenAddress":"$contract","tokenId":"1",""" +
                            """"collectionName":"Seals","collectionSymbol":"SEAL"}],""" +
                            """"link":{"next":"/v2/network/mainnet/evm/5000/address/$owner""" +
                            """/erc721-holdings?limit=100&next=tok123","nextToken":"tok123"}}""",
                    )
                }
            },
            sleepMs = { },
            getJson = { throw AssertionError("unused") },
        )
        val gallery = service.fetchGallery(Chain.MANTLE, owner)
        assertEquals(listOf("1", "2"), gallery.items.map { it.tokenId })
        assertFalse(gallery.truncated)
        // Page 2 carried the token, never the encoded path.
        assertTrue(urls.any { it.contains("&next=tok123") })
        assertFalse(urls.any { it.contains("%2F") })
    }

    // ---- DR-05: items in hand survive endpoint failures ----

    @Test
    fun routescanBothEndpointsFailingOnPageTwoKeepsItems() = runBlocking {
        val service = NftService(
            routescanGet = { url ->
                if ("next=" in url) {
                    throw IllegalStateException("Routescan HTTP 400")
                }
                val id = if ("erc721" in url) "1" else "2"
                json(
                    """{"items":[{"tokenAddress":"$contract","tokenId":"$id",""" +
                        """"collectionName":"Seals","collectionSymbol":"SEAL"}],""" +
                        """"link":{"next":"/v2/x?next=t$id","nextToken":"t$id"}}""",
                )
            },
            sleepMs = { },
            getJson = { throw AssertionError("unused") },
        )
        val gallery = service.fetchGallery(Chain.MANTLE, owner)
        assertEquals(listOf("1", "2"), gallery.items.map { it.tokenId })
        assertTrue(gallery.truncated)
    }

    @Test
    fun routescanThrowsOnlyWhenNothingLoaded() = runBlocking {
        // Both endpoints fail empty: unreachable, throws.
        val bothDown = NftService(
            routescanGet = { throw IllegalStateException("Routescan HTTP 503") },
            sleepMs = { },
            getJson = { throw AssertionError("unused") },
        )
        assertTrue(
            runCatching { bothDown.fetchGallery(Chain.MANTLE, owner) }
                .isFailure,
        )
        // One fails, the other answers empty: not proof of
        // zero holdings, throws.
        val oneDownEmpty = NftService(
            routescanGet = { url ->
                if ("erc721" in url) {
                    throw IllegalStateException("Routescan HTTP 503")
                }
                json("""{"items":[]}""")
            },
            sleepMs = { },
            getJson = { throw AssertionError("unused") },
        )
        assertTrue(
            runCatching { oneDownEmpty.fetchGallery(Chain.MANTLE, owner) }
                .isFailure,
        )
        // One fails, the other has items: items + truncated.
        val oneDownItems = NftService(
            routescanGet = { url ->
                if ("erc721" in url) {
                    throw IllegalStateException("Routescan HTTP 503")
                }
                json(
                    """{"items":[{"tokenAddress":"$contract","tokenId":"9",""" +
                        """"collectionName":"Seals","collectionSymbol":"SEAL"}]}""",
                )
            },
            sleepMs = { },
            getJson = { throw AssertionError("unused") },
        )
        val gallery = oneDownItems.fetchGallery(Chain.MANTLE, owner)
        assertEquals(listOf("9"), gallery.items.map { it.tokenId })
        assertTrue(gallery.truncated)
    }
}

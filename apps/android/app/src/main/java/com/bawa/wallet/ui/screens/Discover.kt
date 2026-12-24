package com.bawa.wallet.ui.screens

import com.bawa.wallet.ui.icons.AppIcons

import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.HouseSheet
import com.bawa.wallet.ui.houseSheetPadding
import com.bawa.wallet.discover.DappCategory
import com.bawa.wallet.discover.DappEntry
import com.bawa.wallet.discover.DiscoverCatalog
import java.time.LocalDate
import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.SizeTokens

/**
 * G21 + CONNECT3H: Discover — a small reviewed directory.
 * Entries open in the in-app browser (only the stored
 * canonical link) with the EIP-1193 provider; connecting
 * and signing stay behind the approval sheets. No safety
 * claim about a listing — "Link reviewed" is strongest.
 */
@Composable
fun DiscoverScreen(
    // C2: News Mini feature. Off removes the News block,
    // screen and readers — and the feed is never fetched.
    newsEnabled: Boolean = true,
    onBack: (() -> Unit)?,
    onScan: () -> Unit,
    // G27: a global-search result can ask the directory to
    // open on one entry's detail sheet.
    initialDappId: String? = null,
    // RETEST10H VA-27: true while a DApp/Learn page is open
    // in the in-app WebView, so the scaffold can hide the
    // bottom nav and give the page the full height.
    // Coordinator wiring (AppRoot, not this file): hold
    // `var webViewOpen by remember { mutableStateOf(false) }`
    // in MainScaffold, pass `onWebViewOpenChange = { webViewOpen = it }`
    // to both DiscoverScreen call sites, and gate the
    // Scaffold bottomBar on
    // `destination is Destination.TabDest && !webViewOpen`.
    onWebViewOpenChange: (Boolean) -> Unit = {},
) {
    DiscoverContent(
        newsEnabled = newsEnabled,
        onBack = onBack,
        onScan = onScan,
        initialDappId = initialDappId,
        onWebViewOpenChange = onWebViewOpenChange,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverContent(
    todayEpochDay: Long = LocalDate.now().toEpochDay(),
    newsEnabled: Boolean = true,
    onBack: (() -> Unit)?,
    onScan: () -> Unit,
    // G27: open this entry's detail sheet on arrival.
    initialDappId: String? = null,
    // RETEST10H VA-27: see DiscoverScreen.
    onWebViewOpenChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<DappCategory?>(null) }
    var expanded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<DappEntry?>(null) }
    var learnOpen by remember { mutableStateOf<Boolean?>(null) }
    // C2: News list state hoisted here so reader Back
    // restores search/source/scroll; Browser scroll likewise.
    var newsQuery by remember { mutableStateOf("") }
    var newsSource by remember { mutableStateOf<String?>(null) }
    val newsScroll = rememberScrollState()
    val browserScroll = rememberScrollState()
    // C2: shown list + tapped index for the continuous reader.
    var openLive by remember {
        mutableStateOf<Pair<List<com.bawa.wallet.discover.LiveArticle>, Int>?>(null)
    }
    var browsing by remember { mutableStateOf<DappEntry?>(null) }
    // BH-711: arbitrary https address typed in search.
    var browsingUrl by remember { mutableStateOf<String?>(null) }
    // BH-112: News list LazyListState hoisted here so
    // reader Back restores the exact list position (the
    // old ScrollState was ignored by the LazyColumn).
    val newsListState = androidx.compose.foundation.lazy.rememberLazyListState()
    var openArticleId by remember { mutableStateOf<String?>(null) }

    // RETEST10H VA-27: report WebView occupancy to the
    // scaffold (bottom-nav hiding); reset on disposal so a
    // tab switch can never leave the nav hidden. The Learn
    // reader reports its own source-page state through the
    // same callback (LiveArticleReader).
    LaunchedEffect(browsing != null || browsingUrl != null) {
        onWebViewOpenChange(browsing != null || browsingUrl != null)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onWebViewOpenChange(false) }
    }
    // C2: News off closes every News deep state at once.
    LaunchedEffect(newsEnabled) {
        if (!newsEnabled) {
            learnOpen = null
            openLive = null
            openArticleId = null
        }
    }

    // G27: the deep link selects the entry; the sheet renders
    // from `selected` exactly as a row tap does.
    LaunchedEffect(initialDappId) {
        initialDappId?.let { id ->
            DiscoverCatalog.ENTRIES.firstOrNull { it.id == id }
                ?.let { selected = it }
        }
    }

    // Learn reader: one article, offline, back returns to
    // the Browser list exactly as left.
    val openArticle = openArticleId?.let {
        com.bawa.wallet.discover.LearnArticles.byId(it)
    }
    androidx.activity.compose.BackHandler(
        enabled = browsing != null || browsingUrl != null || (newsEnabled && (
            openArticle != null || openLive != null || learnOpen != null
        )),
    ) {
        when {
            browsing != null -> browsing = null
            browsingUrl != null -> browsingUrl = null
            openArticle != null -> openArticleId = null
            openLive != null -> openLive = null
            else -> learnOpen = null
        }
    }
    browsingUrl?.let { target ->
        InAppBrowserScreen(
            title = com.bawa.wallet.ui.screens.InAppBrowserPolicy.hostOf(target),
            url = target,
            // BH-711 honesty: arbitrary addresses are
            // view-only; the provider stays catalogue-only.
            viewOnlyNote = stringResource(R.string.discover_view_only_no_provider),
            onBack = { browsingUrl = null },
            enableProvider = false,
        )
        return
    }
    browsing?.let { entry ->
        InAppBrowserScreen(
            title = entry.name,
            url = entry.launchUrl,
            // RETEST10H VA-27: one-line chip copy; the host
            // bar above it carries the address to check.
            viewOnlyNote = stringResource(R.string.discover_view_only_not_connected),
            onBack = { browsing = null },
            // CONNECT3H: DApp links get the EIP-1193 provider.
            enableProvider = true,
        )
        return
    }
    if (newsEnabled && openArticle != null) {
        LearnReader(
            article = openArticle,
            onBack = { openArticleId = null },
        )
        return
    }
    if (newsEnabled) openLive?.let { (articles, startIndex) ->
        LiveArticleReader(
            articles = articles,
            startIndex = startIndex,
            onBack = { openLive = null },
            onWebViewOpenChange = onWebViewOpenChange,
        )
        return
    }
    if (newsEnabled) learnOpen?.let { focusSearch ->
        LearnScreen(
            focusSearch = focusSearch,
            onBack = { learnOpen = null },
            onOpenArticle = { articles, index -> openLive = articles to index },
            onOpenBundled = { openArticleId = it },
            query = newsQuery,
            onQueryChange = { newsQuery = it },
            source = newsSource,
            onSourceChange = { newsSource = it },
            scrollState = newsScroll,
            listState = newsListState,
        )
        return
    }

    val filtered = DiscoverCatalog.filter(query = query, category = category)
    val shown = if (expanded) filtered else filtered.take(6)
    val focus = LocalFocusManager.current
    val categoryScroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(browserScroll)
            .padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        // B4: one header species (HouseTopBar); the G21
        // catalogue and every testTag below are unchanged.
        HouseTopBar(title = stringResource(R.string.nav_browser), onBack = onBack)
        // RETEST10H VA-25: no standing subtitle — "Check the
        // address every time." on every visit was wallpaper.
        // The check lives where it acts: the detail sheet,
        // the About expander and the in-app host bar.
        // Search takes the full row width; Scan is a labelled
        // icon button beside it, not a competing primary pill.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            // Wave36: scan aligns with the first
            // search line at large font.
            verticalAlignment = if (
                androidx.compose.ui.platform.LocalDensity
                    .current.fontScale > 1.15f
            ) {
                Alignment.Top
            } else {
                Alignment.CenterVertically
            },
        ) {
            HouseSearchField(
                value = query,
                onValueChange = { query = it; expanded = false },
                placeholder = stringResource(R.string.discover_search_apps),
                modifier = Modifier.weight(1f),
                testTag = "discover-search",
                onSearch = { focus.clearFocus() },
            )
            HouseIconButton(
                icon = AppIcons.QrCode,
                contentDescription = stringResource(R.string.discover_scan_qr),
                testTag = "discover-scan",
                onClick = onScan,
            )
        }
        // BH-711: a typed address opens in the wallet
        // browser (view-only) instead of "No apps match".
        browserUrlForQuery(query)?.let { target ->
            val host = InAppBrowserPolicy.hostOf(target)
            val flagged = com.bawa.wallet.send.PhishingDomains.isFlagged(
                com.bawa.wallet.send.PhishingDomains.check(target),
            )
            if (flagged) {
                HouseBanner(
                    text = com.bawa.wallet.send.PhishingDomains.warningLine(
                        com.bawa.wallet.send.PhishingDomains.check(target),
                    ) ?: stringResource(R.string.discover_no_apps_match),
                    tone = HouseBannerTone.DANGER,
                )
            } else {
                HouseGroupCard {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .testTag("discover-open-url")
                            .clip(MaterialTheme.shapes.medium)
                            .clickable(role = Role.Button) {
                                focus.clearFocus()
                                browsingUrl = target
                            }
                            .semantics(mergeDescendants = true) {}
                            .heightIn(min = SizeTokens.RowMinHeight)
                            .padding(vertical = Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            AppIcons.GlobeOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(SizeTokens.IconGlyph),
                        )
                        Spacer(Modifier.width(Spacing.md))
                        Text(
                            stringResource(R.string.discover_open_host, host),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = Int.MAX_VALUE,
                        )
                    }
                }
            }
        }
        // RETEST10H VA-25: fade edge on the chip row — a
        // half-cut chip under a gradient reads as "scrolls",
        // a hard crop reads as clipping. The fade shows only
        // while more chips sit off the right edge.
        androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier.fillMaxWidth().horizontalScroll(categoryScroll),
        ) {
            HouseSelectChip(
                label = stringResource(R.string.discover_all),
                wrapLabel = true,
                selected = category == null,
                testTag = "discover-chip-all",
                onClick = { category = null; expanded = false },
            )
            DiscoverCatalog.categoriesPresent().forEach { cat ->
                HouseSelectChip(
                    label = cat.label,
                    // Wave21: category chip wraps whole.
                    wrapLabel = true,
                    selected = category == cat,
                    testTag = "discover-chip-${cat.name}",
                    onClick = { category = cat; expanded = false },
                )
            }
            // DEEPTEST C: end padding inside the scroll row —
            // the last chip scrolls fully into view with page
            // margin to spare instead of stopping cut flush
            // against the screen edge; the partial chip at
            // rest stays the scroll affordance.
            Spacer(Modifier.width(Spacing.lg))
        }
            if (categoryScroll.canScrollForward) {
                val fade = MaterialTheme.colorScheme.background
                androidx.compose.foundation.layout.Box(
                    // Wave36: fade spans the chip row's
                    // real height (wrapped chips grow
                    // past TouchTarget at font2.0).
                    modifier = Modifier.align(Alignment.CenterEnd)
                        .width(Spacing.xl)
                        .fillMaxHeight()
                        .background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                colors = listOf(
                                    fade.copy(alpha = 0f),
                                    fade,
                                ),
                            ),
                        ),
                )
            }
        }
        if (filtered.isEmpty()) {
            HouseStateBlock(
                heading = stringResource(R.string.discover_no_apps_match),
                headingTestTag = "discover-empty",
                compact = true,
                actionLabel = stringResource(R.string.discover_clear_search),
                onAction = {
                    query = ""
                    category = null
                    expanded = false
                    focus.clearFocus()
                    scope.launch { categoryScroll.scrollTo(0) }
                },
            )
        } else {
            HouseGroupCard {
                shown.forEachIndexed { index, entry ->
                    DappRow(
                        entry = entry,
                        reviewCurrent = DiscoverCatalog.reviewCurrent(entry, todayEpochDay),
                        showDivider = index < shown.lastIndex,
                        onClick = {
                            focus.clearFocus()
                            selected = entry
                        },
                    )
                }
            }
        }
        // RETEST10H VA-25: a quiet centred text action, not a
        // full-width pill competing with the list; expanding
        // is reversible ("Show less").
        if (filtered.size > 6) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                if (!expanded) {
                    HouseTextButton(
                        label = stringResource(R.string.discover_see_all, filtered.size),
                        testTag = "discover-see-all",
                        onClick = { expanded = true },
                    )
                } else {
                    HouseTextButton(
                        label = stringResource(R.string.discover_show_less),
                        testTag = "discover-see-less",
                        onClick = { expanded = false },
                    )
                }
            }
        }
        Spacer(Modifier.height(Spacing.xs))
        // News live (15 Dec 2026, renamed News 20 Dec): fresh
        // articles from allowlisted sources, search, bundled
        // guides offline. C2: not composed while News is off,
        // so rememberLearnLive never fetches.
        if (newsEnabled) {
            LearnLiveBlock(
                onOpenLearn = { focus -> learnOpen = focus },
                onOpenArticle = { articles, index ->
                    openLive = articles to index
                },
                onOpenBundled = { openArticleId = it },
            )
        }
        // B4 loop 2 (coordinator critique): About lives in
        // the footer, one tap deeper — the header stack is
        // verdict, search, actions, chips, apps.
        HouseDetailsExpander(title = stringResource(R.string.discover_about_this_list)) {
            Text(
                stringResource(R.string.discover_about_list_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                // Wave38: about-list body uncapped explicit.
                maxLines = Int.MAX_VALUE,
            )
        }
        // DEEPTEST C: bottom clearance — scrolled to the end,
        // the last card/expander sits fully above the bottom
        // nav with breathing room, never cropped by it.
        Spacer(Modifier.height(Spacing.xl))
    }

    selected?.let { entry ->
        HouseSheet(onDismissRequest = { selected = null }) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .houseSheetPadding(),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                // Wave38: sheet disc aligns with the first name line.
                Row(verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically) {
                    DappDisc(entry)
                    Spacer(Modifier.width(Spacing.md))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            entry.name,
                            style = MaterialTheme.typography.titleLarge,
                            // Wave24: detail identity explicit full ink.
                            color = MaterialTheme.colorScheme.onSurface,
                            // Wave38: detail name identity uncapped.
                            maxLines = Int.MAX_VALUE,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            entry.host,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            // Wave38: detail host trust fact uncapped.
                            maxLines = Int.MAX_VALUE,
                            modifier = Modifier.testTag("discover-detail-host"),
                        )
                    }
                }
                // VA-22: host + Open first; task/checked/
                // review/handoff facts below the action.
                // Safety stays above it: an expired review
                // and any phishing warning render before
                // the button, copy untouched.
                if (!DiscoverCatalog.reviewCurrent(entry, todayEpochDay)) {
                    HouseBanner(
                        text = stringResource(R.string.discover_link_review_expired_check_the_address_carefully),
                        tone = HouseBannerTone.DANGER,
                    )
                }
                // BUGFIX B4b (WB-3): bundled phishing check at
                // dapp launch — a catalogue entry that ever
                // matched the list/lookalike rules is refused,
                // never opened.
                val phishingVerdict = com.bawa.wallet.send
                    .PhishingDomains.check(entry.launchUrl)
                com.bawa.wallet.send.PhishingDomains
                    .warningLine(phishingVerdict)?.let { line ->
                        HouseBanner(text = line, tone = HouseBannerTone.DANGER)
                    }
                HousePrimaryButton(
    label = stringResource(R.string.discover_open_in_wallet),
    enabled = !com.bawa.wallet.send.PhishingDomains
                        .isFlagged(phishingVerdict),
    testTag = "discover-open-site",
    onClick = {
                        // Only the stored canonical link is ever
                        // opened, inside the wallet (RECHECK2:
                        // Browser links never kick out to an
                        // external browser app).
                        selected = null
                        browsing = entry
                    },
)
                // Wave23: task explicit full ink.
                Text(entry.task,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    // Wave38: task line uncapped explicit.
                    maxLines = Int.MAX_VALUE,
                )
                Text(
                    stringResource(
                        R.string.discover_checked_on,
                        entry.chainIds.joinToString(", ") { id ->
                            Chain.ALL.firstOrNull { it.chainId == id }?.name
                                ?: context.getString(R.string.discover_chain_n, id)
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    // Wave38: checked-on trust line uncapped.
                    maxLines = Int.MAX_VALUE,
                )
                if (DiscoverCatalog.reviewCurrent(entry, todayEpochDay)) {
                    Text(
                        DiscoverCatalog.reviewedLabel(entry),
                        style = MaterialTheme.typography.bodyMedium,
                        // Batch-1 review: the reviewed trust signal
                        // keeps its success tint, not grey metadata.
                        color = com.bawa.wallet.ui.theme.successColor(),
                        // Wave38: reviewed trust line uncapped.
                        maxLines = Int.MAX_VALUE,
                    )
                }
                Text(
                    entry.handoff,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    // Wave38: handoff line uncapped explicit.
                    maxLines = Int.MAX_VALUE,
                )
                Spacer(Modifier.height(Spacing.xl))
            }
        }
    }
}

/** The catalogue disc — the site's OWN website icon
 *  (DappIcons: verified primary on the site's host/CDN,
 *  Coil disk-cached, standard-path fallbacks), one species
 *  for row, sheet and search. While loading, offline, or
 *  if every candidate fails, the identity-colour monogram
 *  shows — the honest fallback, never a dead placeholder.
 *  (Before 14 Dec 2026 the monogram was all that existed:
 *  no icon URL, no load attempt — the missing-icons bug.) */
@Composable
internal fun DappDisc(entry: DappEntry) {
    val identity = com.bawa.wallet.ui.theme.AllocationColors.Palette[
        ((entry.host.hashCode() % 7) + 7) % 7
    ]
    val candidates = remember(entry.id) {
        com.bawa.wallet.discover.DappIcons.candidates(entry)
    }
    var stage by remember(candidates) { mutableStateOf(0) }
    val current = candidates.getOrNull(stage)
    var logoReady by remember(current) { mutableStateOf(false) }
    // RETEST10H VA-24 root cause: the AsyncImage carried a
    // white background modifier, which painted an empty
    // white disc OVER the monogram from the first frame —
    // first-load/light showed blank circles until (unless)
    // the icon arrived. Now the monogram disc is always the
    // bottom layer and the icon layer is fully transparent
    // until the image has decoded, then fades in over it;
    // a broken/exhausted candidate chain keeps the monogram.
    val iconAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (com.bawa.wallet.discover.DappIcons
                .monogramVisible(logoReady)
        ) {
            0f
        } else {
            1f
        },
        animationSpec = androidx.compose.animation.core.tween(220),
        label = "dapp-icon-fade-${entry.id}",
    )
    androidx.compose.foundation.layout.Box(
        modifier = Modifier.size(SizeTokens.IconDisc)
            .testTag("dapp-icon-${entry.id}"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = identity,
            // Wave29: identity disc surface content ink explicit.
            contentColor = com.bawa.wallet.ui.theme.DiscColors.onDisc(identity),
            modifier = Modifier.size(SizeTokens.IconDisc),
        ) {
            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                Text(
                    com.bawa.wallet.discover.DappIcons
                        .monogram(entry.name),
                    style = MaterialTheme.typography.titleMedium,
                    color = com.bawa.wallet.ui.theme.DiscColors.onDisc(identity),
                    // BH-111: once the real logo covers the
                    // monogram, the letters leave semantics
                    // too (hierarchy read as letter tiles).
                    modifier = if (logoReady) {
                        Modifier.clearAndSetSemantics { }
                    } else {
                        Modifier
                    },
                )
            }
        }
        if (current != null) {
            val context = LocalContext.current
            val request = remember(current) {
                coil.request.ImageRequest.Builder(context)
                    .data(current)
                    .size(coil.size.Size(192, 192))
                    .precision(coil.size.Precision.INEXACT)
                    .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                    .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                    .networkCachePolicy(coil.request.CachePolicy.ENABLED)
                    .build()
            }
            val fit = entry.id in com.bawa.wallet.discover.DappIcons.FIT_IDS
            coil.compose.AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = if (fit) {
                    androidx.compose.ui.layout.ContentScale.Fit
                } else {
                    androidx.compose.ui.layout.ContentScale.Crop
                },
                modifier = Modifier.size(SizeTokens.IconDisc)
                    // VA-24: the whole layer (white ground
                    // included) is transparent until decode.
                    .graphicsLayer {
                        alpha = iconAlpha
                    }
                    .clip(CircleShape)
                    // White ground: transparent marks (Compound,
                    // Venus, ENS) sit in a clean disc instead of
                    // bleeding into the card.
                    .background(com.bawa.wallet.ui.theme.OverlayColors.OnImage)
                    .then(if (fit) Modifier.padding(Spacing.sm) else Modifier),
                onSuccess = { logoReady = true },
                onError = {
                    stage = com.bawa.wallet.discover.DappIcons
                        .nextStage(stage, candidates.size)
                },
            )
        }
    }
}

@Composable
private fun DappRow(entry: DappEntry, reviewCurrent: Boolean, showDivider: Boolean = true, onClick: () -> Unit) {
    // B4: catalogue rows on the page ground with a hairline —
    // no lavender slab per row (the before-capture mess).
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .testTag("discover-row-${entry.id}")
                // Wave31: dapp row ripple clipped to
                // card radius + paired onSurface ink.
                .clip(MaterialTheme.shapes.medium)
                .clickable(
                    interactionSource = null,
                    indication = androidx.compose.material3.ripple(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    role = Role.Button, onClick = onClick,
                )
                // BH-S21: name/host merge into the button node.
                .semantics(mergeDescendants = true) {}
                // VA-01: menu rows 64 -> RowMinHeight 56dp.
                .heightIn(min = SizeTokens.RowMinHeight)
                .padding(vertical = Spacing.sm),
            // Wave38: row disc/chevron align with the first name line.
            verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
        ) {
            DappDisc(entry)
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f).padding(end = Spacing.sm)) {
                // DEEPTEST C: long names/hosts wrap to a second
                // line before any ellipsis — the host is the
                // trust fact, so it is never cut mid-string at
                // one line; the row height already grows.
                // RETEST8H: name/host wrap in full — ellipsis
                // truncation was "Browser text not fully displayed".
                Text(
                    entry.name,
                    style = MaterialTheme.typography.titleMedium,
                    // Wave24: row identity explicit full ink.
                    color = MaterialTheme.colorScheme.onSurface,
                    // Wave38: row name identity uncapped explicit.
                    maxLines = Int.MAX_VALUE,
                )
                // TITLE-ONLY: name + host (the trust fact);
                // the expired-review warning stays on the row,
                // task/chains live in the sheet one tap away.
                Text(
                    entry.host,
                    style = MaterialTheme.typography.bodyMedium,
                    // Wave12: host is the trust fact —
                    // full ink, not grey metadata.
                    color = MaterialTheme.colorScheme.onSurface,
                    // Wave38: row host trust fact uncapped.
                    maxLines = Int.MAX_VALUE,
                )
                if (!reviewCurrent) {
                    Text(stringResource(R.string.discover_link_review_expired_check_the_address_carefully),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        // Wave38: expired-review warning uncapped.
                        maxLines = Int.MAX_VALUE,
                    )
                }
            }
            Icon(
                AppIcons.ChevronRightOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(SizeTokens.GlyphSmall),
            )
        }
        if (showDivider) {
            androidx.compose.material3.HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}

/**
 * C2 bundled-guides reader: continuous scroll through all
 * guides from the tapped one, same anatomy as the live News
 * reader. No Next button — scrolling is the next article.
 */
@Composable
private fun LearnReader(
    article: com.bawa.wallet.discover.LearnArticle,
    onBack: () -> Unit,
) {
    val all = com.bawa.wallet.discover.LearnArticles.ALL
    val startIndex = all.indexOf(article).coerceAtLeast(0)
    val listState = androidx.compose.foundation.lazy.rememberLazyListState(
        initialFirstVisibleItemIndex = startIndex,
    )
    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.lg),
    ) {
        HouseTopBar(title = stringResource(R.string.discover_learn), onBack = onBack)
        androidx.compose.foundation.lazy.LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag("news-guides-list"),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            itemsIndexed(
                all,
                key = { _, guide -> guide.id },
            ) { index, guide ->
                BundledGuideCard(
                    article = guide,
                    isStart = index == startIndex,
                    index = index,
                )
                if (index < all.lastIndex) {
                    androidx.compose.material3.HorizontalDivider(
                        thickness = Spacing.hairline,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
            item(key = "news-guides-end") {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .padding(vertical = Spacing.lg)
                        .testTag("news-reader-end"),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    Text(
                        stringResource(R.string.news_up_to_date),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    HouseSecondaryButton(
                        label = stringResource(R.string.discover_learn),
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "news-reader-back",
                        onClick = onBack,
                    )
                    Spacer(Modifier.height(Spacing.xl))
                }
            }
        }
    }
}

@Composable
private fun BundledGuideCard(
    article: com.bawa.wallet.discover.LearnArticle,
    isStart: Boolean,
    index: Int,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Text(
            stringResource(R.string.discover_article_meta, article.category, article.minutes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag(
                if (isStart) "learn-article-meta" else "learn-article-meta-$index",
            ),
        )
        Text(
            article.title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() }
                .testTag(
                    if (isStart) "learn-article-title" else "learn-article-title-$index",
                ),
        )
        Text(
            article.summary,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        article.paragraphs.forEach { paragraph ->
            if (paragraph.startsWith("\u2022")) {
                paragraph.split("\u2022").map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .forEach { bullet ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "\u2022",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(end = Spacing.sm),
                            )
                            Text(
                                bullet,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
            } else {
                Text(
                    paragraph,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/**
 * BH-711: a search query that is plainly a web address
 * (domain, optionally https:// + path) normalises to an
 * https URL for the in-app browser; anything else (words,
 * spaces, userinfo, bare labels, non-https schemes) is a
 * catalogue search, not an address. Pure for tests.
 */
internal fun browserUrlForQuery(query: String): String? {
    val q = query.trim()
    if (q.isEmpty() || q.any { it.isWhitespace() } || q.contains('@')) return null
    val rest = when {
        q.startsWith("https://", ignoreCase = true) -> q.substring(8)
        q.contains("://") -> return null
        else -> q
    }
    val hostPort = rest.substringBefore('/').substringBefore('?').substringBefore('#')
    val host = hostPort.substringBefore(':')
    val port = hostPort.substringAfter(':', "")
    if (port.isNotEmpty() && port.toIntOrNull() == null) return null
    val labels = host.split('.')
    if (labels.size < 2) return null
    if (labels.any { label ->
            label.isEmpty() || label.startsWith("-") || label.endsWith("-") ||
                !label.all { it.isLetterOrDigit() || it == '-' }
        }
    ) return null
    val tld = labels.last()
    if (tld.length < 2 || !tld.all { it.isLetter() }) return null
    val tail = rest.substring(hostPort.length)
    return "https://" + host.lowercase() +
        (if (port.isEmpty()) "" else ":$port") + tail
}

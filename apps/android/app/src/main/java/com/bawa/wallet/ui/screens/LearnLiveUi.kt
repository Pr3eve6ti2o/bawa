package com.bawa.wallet.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.bawa.wallet.discover.LearnArticles
import com.bawa.wallet.discover.LearnLive
import com.bawa.wallet.discover.LiveArticle
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Learn live (15 Dec 2026, Bawa: "learning direct link
 * shown from the source inside this wallet, real time
 * updating itself and has search button"). Design drafted by
 * an external model via Experiential, reviewed + rebuilt lean by
 * Muse on the house kit. Headline + summary + link only;
 * full text stays at the source. Allowlisted https only —
 * the parser drops anything else before it can render.
 */

internal class LearnLiveState {
    var articles by mutableStateOf<List<LiveArticle>>(emptyList())
    // BH-113: full fetched pool for search (display cap
    // must not hide fetched articles from search).
    var searchable by mutableStateOf<List<LiveArticle>>(emptyList())
    var loading by mutableStateOf(false)
    var refreshing by mutableStateOf(false)
    var failed by mutableStateOf(false)
    // BH-117/509: last refresh failed while saved
    // articles are on screen — say so, never silent stale.
    var offline by mutableStateOf(false)
    var updatedAt by mutableStateOf<Long?>(null)
    var refreshAction: () -> Unit = {}
}

@Composable
internal fun rememberLearnLive(): LearnLiveState {
    // RETEST10H VA-26: seed from cache at first composition
    // so the skeleton shows only while a first load is
    // actually in flight — never a bundled-guides flash
    // before the effect runs, never skeleton over articles.
    val state = remember {
        LearnLiveState().apply {
            articles = LearnLive.service.cachedArticles
            searchable = LearnLive.service.searchableArticles
            updatedAt = LearnLive.service.lastUpdatedAt
            loading = articles.isEmpty() && LearnLive.service.isStale
        }
    }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        // Cached first paint, then refresh if stale (service TTL).
        state.articles = LearnLive.service.cachedArticles
        state.searchable = LearnLive.service.searchableArticles
        state.updatedAt = LearnLive.service.lastUpdatedAt
        if (LearnLive.service.isStale) {
            state.loading = state.articles.isEmpty()
            val result = LearnLive.service.refresh()
            state.loading = false
            state.articles = LearnLive.service.cachedArticles
        state.searchable = LearnLive.service.searchableArticles
            state.updatedAt = LearnLive.service.lastUpdatedAt
            state.failed = result.isFailure && state.articles.isEmpty()
            state.offline = result.isFailure && state.articles.isNotEmpty()
        }
    }
    state.refreshAction = {
        if (!state.refreshing) scope.launch {
            state.refreshing = true
            // VA-26: skeleton only with nothing to show; a
            // refresh over loaded articles keeps them on screen.
            state.loading = state.articles.isEmpty()
            val result = LearnLive.service.refresh(force = true)
            state.loading = false
            state.articles = LearnLive.service.cachedArticles
        state.searchable = LearnLive.service.searchableArticles
            state.updatedAt = LearnLive.service.lastUpdatedAt
            state.failed = result.isFailure && state.articles.isEmpty()
            state.offline = result.isFailure && state.articles.isNotEmpty()
            state.refreshing = false
        }
    }
    return state
}

@Composable
internal fun learnRelativeTime(publishedAtMillis: Long, nowMillis: Long): String {
    if (publishedAtMillis <= 0L) return ""
    val diff = nowMillis - publishedAtMillis
    return when {
        diff < 60_000L -> stringResource(R.string.learn_now)
        diff < 3_600_000L -> stringResource(R.string.learn_minutes_ago, diff / 60_000L)
        diff < 86_400_000L -> stringResource(R.string.learn_hours_ago, diff / 3_600_000L)
        diff < 604_800_000L -> stringResource(R.string.learn_days_ago, diff / 86_400_000L)
        else -> SimpleDateFormat("d MMM", Locale.US).format(Date(publishedAtMillis))
    }
}

/** RETEST10H VA-26: headlines cap at two lines — the
 *  3-line headline pushed the source/time line to the card
 *  edge where it half-cropped. Two lines + a protected
 *  source line, card height from content. (Supersedes the
 *  DEEPTEST C 3-line cap; coordinator: update
 *  DeepTestFixesCTest's expected value to 2.) */
internal const val LEARN_HEADLINE_MAX_LINES = 2

/** Source/time (live) and category/time (bundled) may wrap
 *  to two lines and are never cropped: rows size to content
 *  (heightIn min only, top-aligned), no fixed card height. */
internal const val LEARN_SOURCE_MAX_LINES = 2

@Composable
internal fun learnUpdatedLabel(updatedAt: Long?): String? =
    updatedAt?.let {
        val base = stringResource(
            R.string.learn_updated,
            SimpleDateFormat("HH:mm", Locale.US).format(Date(it)),
        )
        // BH-113: stale headlines never present as fresh.
        if (com.bawa.wallet.ui.BatchGPolicy.newsIsStale(
                it, System.currentTimeMillis(),
            )
        ) {
            "$base · May be out of date"
        } else {
            base
        }
    }

/** Browser-tab block: Learn + Search, 4 fresh headlines. */
@Composable
internal fun LearnLiveBlock(
    onOpenLearn: (focusSearch: Boolean) -> Unit,
    // C2: the reader gets the shown list + tapped index so
    // scrolling continues into the next articles in order.
    onOpenArticle: (List<LiveArticle>, Int) -> Unit,
    onOpenBundled: (String) -> Unit,
) {
    val state = rememberLearnLive()
    // Wave19 capture: stamp broke mid-word squeezed
    // beside Search at 320dp/font2.0 — at large font
    // the stamp stacks under the header row whole.
    val stackedHeader = LocalDensity.current.fontScale > 1.15f
    // Wave33: hoisted — semantics lambda is not composable.
    val searchLabel = stringResource(R.string.learn_search_articles)
    // Wave40: header/Search align first line at large font.
    if (stackedHeader) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
        ) {
            HouseSectionLabel(
                stringResource(R.string.discover_learn),
                // BH-801: header is a real 48dp door to
                // News, not inert text at the fold.
                modifier = Modifier.heightIn(min = SizeTokens.TouchTarget)
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(role = Role.Button) { onOpenLearn(false) }
                    .padding(vertical = Spacing.sm),
            )
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .testTag("learn-search-btn")
                    // Wave30: ripple clipped + paired primary ink.
                    .clip(MaterialTheme.shapes.large)
                    .clickable(
                        interactionSource = null,
                        indication = androidx.compose.material3.ripple(
                            color = MaterialTheme.colorScheme.primary,
                        ),
                        role = Role.Button,
                    ) { onOpenLearn(true) }
                    .heightIn(min = SizeTokens.TouchTarget)
                    // Wave33: search verb one TalkBack
                    // node (icon + word were two stops).
                    .semantics(mergeDescendants = true) {
                        contentDescription = searchLabel
                    }
                    .padding(horizontal = Spacing.sm),
                verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
            ) {
                Icon(
                    AppIcons.SearchOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(SizeTokens.GlyphSmall),
                )
                Spacer(Modifier.width(Spacing.xs))
                Text(
                    stringResource(R.string.learn_search),
                    // Wave33: search verb bodyMedium,
                    // wraps whole (labelLarge 1-line
                    // softWrap=false clipped at font2.0).
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = Int.MAX_VALUE,
                )
            }
        }
        learnUpdatedLabel(state.updatedAt)?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = Int.MAX_VALUE,
                modifier = Modifier.testTag("learn-updated"),
            )
        }
    } else Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
    ) {
        HouseSectionLabel(
                stringResource(R.string.discover_learn),
                // BH-801: header is a real 48dp door to
                // News, not inert text at the fold.
                modifier = Modifier.heightIn(min = SizeTokens.TouchTarget)
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(role = Role.Button) { onOpenLearn(false) }
                    .padding(vertical = Spacing.sm),
            )
        Spacer(Modifier.weight(1f))
        learnUpdatedLabel(state.updatedAt)?.let {
            // Wave14: freshness stamp full ink.
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                // Wave19: stamp takes the squeeze and
                // wraps whole; Search verb never cuts.
                maxLines = Int.MAX_VALUE,
                modifier = Modifier.weight(1f, fill = false)
                    .testTag("learn-updated"),
            )
            Spacer(Modifier.width(Spacing.sm))
        }
        Row(
            modifier = Modifier
                .testTag("learn-search-btn")
                // Wave30: ripple clipped + paired primary ink.
                .clip(MaterialTheme.shapes.large)
                .clickable(
                    interactionSource = null,
                    indication = androidx.compose.material3.ripple(
                        color = MaterialTheme.colorScheme.primary,
                    ),
                    role = Role.Button,
                ) { onOpenLearn(true) }
                .heightIn(min = SizeTokens.TouchTarget)
                // Wave33: search verb one TalkBack node.
                .semantics(mergeDescendants = true) {
                    contentDescription = searchLabel
                }
                .padding(horizontal = Spacing.sm),
            verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
        ) {
            Icon(
                AppIcons.SearchOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(SizeTokens.GlyphSmall),
            )
            Spacer(Modifier.width(Spacing.xs))
            Text(
                stringResource(R.string.learn_search),
                // Wave33: search verb whole — bodyMedium
                // wraps, no 1-line clip.
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = Int.MAX_VALUE,
            )
        }
    }
    if (state.offline) {
        HouseBanner(
            text = stringResource(R.string.learn_offline_saved),
            actionLabel = stringResource(R.string.common_retry),
            actionTestTag = "learn-offline-retry",
            onAction = { state.refreshAction() },
        )
    }
    when {
        state.loading && state.articles.isEmpty() -> HouseGroupCard {
            repeat(3) { index ->
                LearnSkeletonRow(showDivider = index < 2)
            }
        }
        state.articles.isNotEmpty() -> {
            val top = state.articles.take(4)
            HouseGroupCard {
                top.forEachIndexed { index, article ->
                    LiveArticleRow(
                        article = article,
                        showDivider = index < top.lastIndex,
                        onClick = { onOpenArticle(state.articles, index) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                HouseTextButton(
                    label = stringResource(R.string.learn_all_articles),
                    testTag = "discover-learn-all",
                    onClick = { onOpenLearn(false) },
                )
            }
        }
        else -> {
            if (state.failed) {
                HouseBanner(
                    text = stringResource(R.string.learn_couldnt_update),
                    actionLabel = stringResource(R.string.common_retry),
                    actionTestTag = "learn-retry",
                    onAction = { state.refreshAction() },
                )
            }
            val bundled = LearnArticles.ALL.take(4)
            HouseGroupCard {
                bundled.forEachIndexed { index, article ->
                    BundledArticleRow(
                        title = article.title,
                        meta = stringResource(R.string.learn_guide_meta, article.category, article.minutes),
                        testTag = "discover-learn-${article.id}",
                        showDivider = index < bundled.lastIndex,
                        onClick = { onOpenBundled(article.id) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                HouseTextButton(
                    label = stringResource(R.string.learn_all_articles),
                    testTag = "discover-learn-all",
                    onClick = { onOpenLearn(false) },
                )
            }
        }
    }
}

@Composable
// Wave40: skeleton thumb align matches loaded row Top.
private fun LearnSkeletonRow(showDivider: Boolean) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = SizeTokens.ThumbRowHeight)
                .padding(vertical = Spacing.sm),
            verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(SizeTokens.LearnThumb)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier.fillMaxWidth(0.85f).height(Spacing.lg)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
                Spacer(Modifier.height(Spacing.sm))
                Box(
                    modifier = Modifier.fillMaxWidth(0.4f).height(Spacing.md)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
internal fun LiveArticleRow(
    article: LiveArticle,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    // Wave30: failed thumb falls back to the source
    // initial (was a blank outlineVariant slab).
    var thumbFailed by remember(article.id, article.imageUrl) {
        mutableStateOf(false)
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .testTag("learn-live-row-${article.id}")
                // Wave31: article row ripple clipped to
                // card radius + paired onSurface ink.
                .clip(MaterialTheme.shapes.medium)
                .clickable(
                    interactionSource = null,
                    indication = androidx.compose.material3.ripple(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    role = Role.Button, onClick = onClick,
                )
                // BH-S21: headline/source merge into button.
                .semantics(mergeDescendants = true) {}
                .heightIn(min = SizeTokens.ThumbRowHeight)
                .padding(vertical = Spacing.sm),
            // VA-26: top-aligned, height from content — the
            // thumbnail never constrains headline + source.
            verticalAlignment = Alignment.Top,
        ) {
            // Visual1h: always reserve the thumb column so
            // imageless rows align with imaged rows.
            Box(
                modifier = Modifier.size(SizeTokens.LearnThumb)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(MaterialTheme.colorScheme.outlineVariant),
            ) {
                if (article.imageUrl == null || thumbFailed) {
                    Text(
                        article.source.take(1).uppercase(),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                if (article.imageUrl != null && !thumbFailed) {
                    AsyncImage(
                        model = coil.request.ImageRequest.Builder(LocalContext.current)
                            .data(article.imageUrl).size(168, 168).crossfade(true).build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        // Wave30: error -> initial fallback above.
                        onError = { thumbFailed = true },
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f).padding(end = Spacing.sm)) {
                Text(
                    article.title,
                    // Wave10: step down at large font so
                    // the 2-line cap holds whole headlines
                    // (capture ellipsis 320/font2, 360/1.3).
                    style = if (LocalDensity.current.fontScale > 1.15f) {
                        MaterialTheme.typography.titleSmall
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    // Wave26: headline identity explicit ink.
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = LEARN_HEADLINE_MAX_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(Spacing.xs))
                val rel = learnRelativeTime(
                    article.publishedAtMillis, System.currentTimeMillis(),
                )
                Text(
                    if (rel.isEmpty()) article.source
                    else stringResource(R.string.learn_source_time, article.source, rel),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface /* Wave14: provenance/trust full ink */,
                    maxLines = LEARN_SOURCE_MAX_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                AppIcons.ChevronRightOutline,
                // SA-29: the row is the button; the chevron
                // must not duplicate its label.
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(SizeTokens.GlyphSmall),
            )
        }
        if (showDivider) {
            HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
internal fun BundledArticleRow(
    title: String,
    meta: String,
    testTag: String,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .testTag(testTag)
                // Wave31: guide row ripple clipped to
                // card radius + paired onSurface ink.
                .clip(MaterialTheme.shapes.medium)
                .clickable(
                    interactionSource = null,
                    indication = androidx.compose.material3.ripple(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    role = Role.Button, onClick = onClick,
                )
                // BH-S21: headline/source merge into button.
                .semantics(mergeDescendants = true) {}
                .heightIn(min = SizeTokens.ThumbRowHeight)
                .padding(vertical = Spacing.sm),
            verticalAlignment = Alignment.Top,
        ) {
            // Wave4: same thumb column as live/skeleton
            // rows so guide titles align with headlines.
            Box(
                modifier = Modifier.size(SizeTokens.LearnThumb)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    AppIcons.ExploreOutline,
                    contentDescription = null,
                    // Integration3: house glyph ink, not grey
                    // (chevron-grey census pin, Makeover4Step4R3).
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(SizeTokens.IconGlyph),
                )
            }
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f).padding(end = Spacing.sm)) {
                Text(
                    title,
                    // Wave10: step down at large font so
                    // the 2-line cap holds whole headlines
                    // (capture ellipsis 320/font2, 360/1.3).
                    style = if (LocalDensity.current.fontScale > 1.15f) {
                        MaterialTheme.typography.titleSmall
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    // Wave26: headline identity explicit ink.
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = LEARN_HEADLINE_MAX_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    meta,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface /* Wave14: provenance/trust full ink */,
                    maxLines = LEARN_SOURCE_MAX_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                AppIcons.ChevronRightOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(SizeTokens.GlyphSmall),
            )
        }
        if (showDivider) {
            HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

/**
 * PEPE search fix (adjacent): searching while the live
 * feed FAILED with no articles loaded must show the
 * failure, not "No articles match" — a dead feed is not
 * a search miss. With cached articles loaded, a miss is
 * a genuine no-match over what is on the device.
 */
internal fun learnSearchShowsFailure(
    searching: Boolean,
    failed: Boolean,
    articleCount: Int,
    liveShownCount: Int,
): Boolean = searching && failed && articleCount == 0 && liveShownCount == 0

/** Full Learn screen: REDO C4 lazy keyed list, chrome scrolls away
 * (MF2-21: only 2 articles in viewport with pinned chrome). */
@Composable
internal // header/Search align; skeleton thumb align; search/refresh align;
// updated stamp disclosure uncapped; source chip row align;
// wrapLabel chips identity uncapped (REDO C4 lazy list).
fun LearnScreen(
    focusSearch: Boolean,
    onBack: () -> Unit,
    onOpenArticle: (List<LiveArticle>, Int) -> Unit,
    onOpenBundled: (String) -> Unit,
    query: String = "",
    onQueryChange: (String) -> Unit = {},
    source: String? = null,
    onSourceChange: (String?) -> Unit = {},
    scrollState: androidx.compose.foundation.ScrollState =
        androidx.compose.foundation.rememberScrollState(),
    // BH-112: hoisted by Discover so reader Back restores
    // position; default keeps standalone callers working.
    listState: androidx.compose.foundation.lazy.LazyListState? = null,
) {
    val state = rememberLearnLive()
    val sources = remember(state.articles) { state.articles.map { it.source }.distinct() }
    val searching = query.isNotBlank()
    val liveShown = remember(state.articles, state.searchable, query, source) {
        // BH-113: searching covers the full fetched pool.
        val pool = if (searching && state.searchable.isNotEmpty()) {
            state.searchable
        } else {
            state.articles
        }
        val bySource = if (source == null) pool else pool.filter { it.source == source }
        if (searching) LearnLive.service.search(bySource, query) else bySource
    }
    val bundledShown = remember(query) {
        if (!searching) LearnArticles.ALL
        else LearnArticles.ALL.filter { val hay = "${it.title} ${it.summary} ${it.category}".lowercase()
            query.lowercase().split(Regex("\\s+")).all { tok -> hay.contains(tok) } }
    }
    // BH-402: worst combo + keyboard collapses list chrome
    // so articles keep the viewport.
    val collapseChrome = com.bawa.wallet.ui.BatchGPolicy
        .collapseListChrome(
            androidx.compose.ui.platform.LocalConfiguration.current
                .screenWidthDp,
            LocalDensity.current.fontScale,
            WindowInsets.ime.getBottom(LocalDensity.current) > 0,
        )
    val fallbackListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val effectiveListState = listState ?: fallbackListState
    LazyColumn(state = effectiveListState,
        modifier = Modifier.fillMaxSize().imePadding().padding(horizontal = Spacing.lg)
            .testTag("news-list"),
        // VH-321: no inter-row spacing — rows carry their
        // own padding; spacedBy(md) added 12dp to every
        // pitch (94.9dp live, 5 articles/screen).
        verticalArrangement = Arrangement.Top) {
        item(key = "news-chrome") {
            Column(modifier = Modifier.padding(bottom = Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                HouseTopBar(title = stringResource(R.string.discover_learn), onBack = onBack)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, // search/refresh align
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    val learnFocus = remember { androidx.compose.ui.focus.FocusRequester() }
                    LaunchedEffect(focusSearch) { if (focusSearch) runCatching { learnFocus.requestFocus() } }
                    HouseSearchField(value = query, onValueChange = onQueryChange,
                        placeholder = stringResource(R.string.learn_search_articles),
                        modifier = Modifier.weight(1f).focusRequester(learnFocus),
                        testTag = "learn-search-field")
                    Box(Modifier.testTag("learn-refresh").clip(MaterialTheme.shapes.large)
                        .clickable(role = Role.Button) { state.refreshAction() }
                        .size(SizeTokens.TouchTarget), contentAlignment = Alignment.Center) {
                        if (state.refreshing) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(SizeTokens.IconGlyph).testTag("learn-refreshing"))
                        } else Icon(AppIcons.RefreshOutline,
                            contentDescription = stringResource(R.string.learn_refresh_articles),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(SizeTokens.IconGlyph))
                    }
                }
                if (!collapseChrome) Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    HouseSelectChip(label = stringResource(R.string.discover_all), wrapLabel = true,
                        selected = source == null, testTag = "learn-chip-all",
                        onClick = { onSourceChange(null) })
                    sources.forEach { name ->
                        HouseSelectChip(label = name, wrapLabel = true, selected = source == name,
                            testTag = "learn-chip-$name", onClick = { onSourceChange(name) })
                    }
                    Spacer(Modifier.width(Spacing.lg))
                }
                if (!collapseChrome) learnUpdatedLabel(state.updatedAt)?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("learn-updated"))
                }
                if (state.offline) {
                    HouseBanner(
                        text = stringResource(R.string.learn_offline_saved),
                        actionLabel = stringResource(R.string.common_retry),
                        actionTestTag = "learn-offline-retry",
                        onAction = { state.refreshAction() },
                    )
                }
            }
        }
        when {
            state.loading && state.articles.isEmpty() -> itemsIndexed(List(4){it}, key={_,i->"skel-$i"}) { index,_ ->
                LearnSkeletonRow(showDivider = index < 3) }
            liveShown.isNotEmpty() -> itemsIndexed(liveShown, key = { _, a -> a.id }, contentType = { _, _ -> "news-article" }) { index, article ->
                LiveArticleRow(article = article, showDivider = index < liveShown.lastIndex,
                    onClick = { onOpenArticle(liveShown, index) }) }
            learnSearchShowsFailure(searching, state.failed, state.articles.size, liveShown.size) ->
                item(key="news-fail") { HouseBanner(text = stringResource(R.string.learn_couldnt_update),
                    actionLabel = stringResource(R.string.common_retry), actionTestTag = "learn-retry",
                    onAction = { state.refreshAction() }) }
            searching -> item(key="news-empty") { HouseStateBlock(
                heading = stringResource(R.string.learn_no_articles_match), headingTestTag = "learn-empty",
                compact = true, actionLabel = stringResource(R.string.learn_clear_search),
                onAction = { onQueryChange(""); onSourceChange(null) }) }
            else -> item(key="news-fail2") { HouseBanner(text = stringResource(R.string.learn_couldnt_update),
                actionLabel = stringResource(R.string.common_retry), actionTestTag = "learn-retry",
                onAction = { state.refreshAction() }) }
        }
        if (bundledShown.isNotEmpty()) {
            item(key="guides-label") { Box(Modifier.padding(vertical = Spacing.sm)) { HouseSectionLabel(stringResource(R.string.learn_guides)) } }
            itemsIndexed(bundledShown, key = { _, a -> "guide-" + a.id }, contentType = { _, _ -> "news-guide" }) { index, article ->
                BundledArticleRow(title = article.title,
                    meta = stringResource(R.string.learn_guide_meta, article.category, article.minutes),
                    testTag = "discover-learn-${article.id}",
                    showDivider = index < bundledShown.lastIndex,
                    onClick = { onOpenBundled(article.id) }) }
        }
        item(key="news-end") { Spacer(Modifier.height(Spacing.xl)) }
    }
}

/**
 * C2 News reader: continuous scroll. Opens on the tapped
 * article in its shown list; scrolling continues into the
 * next articles in order (summary cards — full text stays
 * at the source, opened inside the wallet per article).
 * Composition is paginated (MiniFeaturesPolicy): the opened
 * article plus the next page compose first, growing one
 * page ahead of the scroll, so hero images preload before
 * they are reached. Back returns to the list as left.
 */
@Composable
internal fun LiveArticleReader(
    articles: List<LiveArticle>,
    startIndex: Int,
    onBack: () -> Unit,
    // RETEST10H VA-27: report source-page WebView occupancy
    // so the scaffold can hide the bottom nav (see
    // DiscoverScreen for the AppRoot wiring).
    onWebViewOpenChange: (Boolean) -> Unit = {},
) {
    var readingSource by remember {
        mutableStateOf<LiveArticle?>(null)
    }
    LaunchedEffect(readingSource) {
        onWebViewOpenChange(readingSource != null)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onWebViewOpenChange(false) }
    }
    readingSource?.let { article ->
        // RECHECK2: article links load inside the wallet.
        InAppBrowserScreen(
            title = article.source,
            url = article.url,
            viewOnlyNote = null,
            onBack = { readingSource = null },
        )
        return
    }
    // Spec 23 Dec News reels: full-screen page per article,
    // swipe up for next, ~60-second quick read, no timer.
    // Last page is the up-to-date end card.
    val pagerState = androidx.compose.foundation.pager.rememberPagerState(
        initialPage = startIndex.coerceIn(0, (articles.size - 1).coerceAtLeast(0)),
        pageCount = { articles.size + 1 },
    )
    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.lg),
    ) {
        HouseTopBar(title = stringResource(R.string.discover_learn), onBack = onBack)
        androidx.compose.foundation.pager.VerticalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier.weight(1f).fillMaxWidth()
                .testTag("news-reels-pager"),
        ) { page ->
            if (page < articles.size) {
                val article = articles[page]
                Column(
                    modifier = Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = Spacing.md),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    LiveArticleCard(
                        article = article,
                        isStart = page == startIndex,
                        index = page,
                        onReadAtSource = {
                            val uri = Uri.parse(article.url)
                            if (uri.scheme == "https" && uri.host == article.host) {
                                readingSource = article
                            }
                        },
                    )
                    Spacer(Modifier.height(Spacing.lg))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically, // reels count/hint align
                    ) {
                        Text(
                            stringResource(
                                R.string.news_page_count, page + 1, articles.size,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("news-reels-count"),
                        )
                        if (page == startIndex) {
                            Text(
                                stringResource(R.string.news_swipe_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("news-reels-hint"),
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize()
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
                }
            }
        }
    }
}

@Composable
private fun LiveArticleCard(
    article: LiveArticle,
    isStart: Boolean,
    index: Int,
    onReadAtSource: () -> Unit,
) {
    // VH-323/709: a failed hero keeps its reserved slot
    // (source initial inside) — collapsing it mid-scroll
    // jumped every article below by the hero height and
    // read as broken scrolling. No image at all = no slot
    // (known at first composition, nothing to jump).
    var heroFailed by remember(article.id, article.imageUrl) {
        mutableStateOf(false)
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        if (article.imageUrl != null) {
        Box(Modifier.fillMaxWidth().height(SizeTokens.ArticleHeroHeight)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center) {
            if (heroFailed) {
                Text(
                    article.source.take(1).uppercase(),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            } else {
            AsyncImage(
                model = coil.request.ImageRequest.Builder(LocalContext.current)
                    .data(article.imageUrl).size(1080, 525).crossfade(true).build(),
                // Decorative: the headline below is the label.
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { heroFailed = true },
                modifier = Modifier.fillMaxWidth()
                    .height(SizeTokens.ArticleHeroHeight)
                    .clip(MaterialTheme.shapes.medium)
                    .matchParentSize(),
            )
            }
        }
        }
        val rel = learnRelativeTime(
            article.publishedAtMillis, System.currentTimeMillis(),
        )
        Text(
            if (rel.isEmpty()) {
                stringResource(R.string.learn_source_time, article.source, article.host)
            } else {
                stringResource(
                    R.string.learn_reader_source_time_host,
                    article.source, rel, article.host,
                )
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag(
                if (isStart) "learn-reader-source" else "learn-reader-source-$index",
            ),
        )
        Text(
            article.title,
            // VH-709: headlineSmall (22/28) — headlineMedium
            // (30/36) made a 144.8dp box for 4 lines.
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() }
                .testTag(
                    if (isStart) "learn-reader-title" else "learn-reader-title-$index",
                ),
        )
        if (article.summary.isNotBlank()) {
            Text(
                article.summary,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            // Spec 23 Dec: key points from the summary's own
            // sentences (never invented), bit-detailed read.
            val keyPoints = com.bawa.wallet.ui.NewsReelsPolicy
                .keyPoints(article.summary)
            if (keyPoints.isNotEmpty()) {
                HouseSectionLabel(stringResource(R.string.news_key_points))
                keyPoints.forEach { point ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Text(
                            "•",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            point,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        HousePrimaryButton(
            label = stringResource(R.string.learn_read_at_source, article.source),
            testTag = if (isStart) "learn-read-source" else "learn-read-source-$index",
            onClick = onReadAtSource,
        )
        Text(
            stringResource(R.string.learn_opens_inside, article.host),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

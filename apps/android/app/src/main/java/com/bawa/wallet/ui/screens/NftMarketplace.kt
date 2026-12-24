package com.bawa.wallet.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import com.bawa.wallet.R
import com.bawa.wallet.nft.MarketListing
import com.bawa.wallet.nft.MarketResult
import com.bawa.wallet.nft.Marketplace
import com.bawa.wallet.nft.NftMarketplacePolicy
import com.bawa.wallet.ui.theme.AlphaTokens
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import kotlinx.coroutines.CancellationException

/**
 * NFT marketplace section for the empty gallery (connect3h,
 * 19 Dec 2026): real listed NFTs from OpenSea (EVM,
 * per-device key), Magic Eden (Solana, keyless) and Getgems
 * (TON, keyless via TON Center), in the owned gallery's tile
 * anatomy — art square, chain badge lower-left, title below
 * — plus the price pill that makes it a listing.
 *
 * Tap a listing -> main details -> "Buy on OpenSea" opens
 * the exact item page in the in-app browser with the
 * EIP-1193 provider enabled: connect (native approval
 * sheet), buy on the site (existing gated signing), Back
 * returns here and refreshes the owned gallery so the
 * bought NFT displays. Solana/TON listings read "View on
 * X" with one honest line: this wallet injects no provider
 * for those chains yet. Rarible (key-required API) and HOT
 * Craft (NEAR; Paras/Mintbase defunct) are redirect chips,
 * never faked listings.
 */

/** Public listings, cached briefly so segment re-entry and
 *  the detail round-trip do not refetch every marketplace. */
object MarketListingsCache {
    private const val TTL_MS: Long = 5L * 60 * 1000
    @Volatile private var cached: MarketResult? = null
    @Volatile private var cachedAtMs: Long = 0L

    fun get(nowMs: Long = System.currentTimeMillis()): MarketResult? =
        cached?.takeIf { nowMs - cachedAtMs in 0..TTL_MS }

    fun put(result: MarketResult, nowMs: Long = System.currentTimeMillis()) {
        // BH-212: never cache a partial result.
        if (NftMarketplacePolicy.shouldCache(result)) {
            cached = result
            cachedAtMs = nowMs
        }
    }

    fun clear() {
        cached = null
        cachedAtMs = 0L
    }
}

data class MarketBrowse(
    val title: String,
    val url: String,
    val enableProvider: Boolean,
    /** Wave3: listing chain seeds the dApp session chain
     *  (connect sheet still approves it — never silent),
     *  and the expected listing binds the site's buy tx
     *  in the signing sheet (Seaport.binding). */
    val seedChainId: Long? = null,
    val expectedListing:
        com.bawa.wallet.dapp.Seaport.ExpectedListing? = null,
)

/** Expected-listing facts for an EVM listing, or null when
 *  the listing cannot bind (non-EVM / no exact price). */
fun MarketListing.expectedListing():
    com.bawa.wallet.dapp.Seaport.ExpectedListing? {
    val raw = priceRaw ?: return null
    if (chainId <= 0) return null
    return com.bawa.wallet.dapp.Seaport.ExpectedListing(
        chainId = chainId,
        chainName = chainName,
        contract = contract,
        tokenId = tokenId,
        priceRaw = raw,
        priceDecimals = priceDecimals,
        priceCurrency = priceCurrency,
        paymentToken = paymentToken,
        priceText = priceText,
    )
}

/**
 * Full-screen marketplace overlay (detail / buy browser),
 * hosted ABOVE the gallery's scroll column by
 * CollectiblesSegmentContent — nesting either inside the
 * empty branch's verticalScroll would measure them with
 * infinite height. Returns true when it rendered.
 */
@Composable
fun MarketOverlay(
    selected: MarketListing?,
    browsing: MarketBrowse?,
    onBackFromDetail: () -> Unit,
    onOpenBrowse: (MarketBrowse) -> Unit,
    onCloseBrowse: () -> Unit,
    // Marketplace buy browser occupancy: AppRoot hides the
    // bottom nav + lifts the content cap while it is up,
    // exactly as Discover's DApp browser does.
    onWebViewOpenChange: (Boolean) -> Unit = {},
): Boolean {
    LaunchedEffect(browsing != null) {
        onWebViewOpenChange(browsing != null)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onWebViewOpenChange(false) }
    }
    androidx.activity.compose.BackHandler(
        enabled = browsing != null || selected != null,
    ) {
        if (browsing != null) onCloseBrowse() else onBackFromDetail()
    }
    browsing?.let { browse ->
        InAppBrowserScreen(
            title = browse.title,
            url = browse.url,
            viewOnlyNote = if (browse.enableProvider) {
                stringResource(R.string.discover_view_only_not_connected)
            } else {
                null
            },
            onBack = onCloseBrowse,
            enableProvider = browse.enableProvider,
            seedChainId = browse.seedChainId,
            expectedListing = browse.expectedListing,
        )
        return true
    }
    selected?.let { listing ->
        MarketListingDetail(
            listing = listing,
            onBack = onBackFromDetail,
            onOpen = { title, url, connect ->
                if (NftMarketplacePolicy.allowedBuyUrl(url)) {
                    onOpenBrowse(
                        MarketBrowse(
                            title, url, connect,
                            seedChainId = if (connect && listing.chainId > 0) {
                                listing.chainId
                            } else {
                                null
                            },
                            expectedListing = if (connect) {
                                listing.expectedListing()
                            } else {
                                null
                            },
                        ),
                    )
                }
            },
        )
        return true
    }
    return false
}

/**
 * Listed-for-sale section shown only when the merged owned
 * gallery is empty (or a search matches no owned item).
 * Detail and browser are deliberately not rendered here:
 * [MarketOverlay] hosts them above the gallery scroll.
 */
@Composable
fun NftMarketplaceSection(
    query: String,
    loader: suspend () -> MarketResult,
    onOpenListing: (MarketListing) -> Unit = {},
    onOpenBrowse: (MarketBrowse) -> Unit = {},
    // Fixture/capture seam: render this result, no fetch.
    initialResult: MarketResult? = null,
    // C1: the Listed tab header already says "Listed for
    // sale" top-right — no duplicate heading in the body.
    showHeading: Boolean = true,
    onClearQuery: () -> Unit = {},
) {
    var filter by remember { mutableStateOf<Marketplace?>(null) }
    val cached = remember(initialResult) {
        initialResult ?: MarketListingsCache.get()
    }
    var result by remember(initialResult) { mutableStateOf(cached) }
    var loading by remember(initialResult) {
        mutableStateOf(cached == null)
    }
    var loadFailed by remember(initialResult) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(initialResult, attempt) {
        if (initialResult != null) {
            result = initialResult
            loading = false
            loadFailed = false
            return@LaunchedEffect
        }
        // A fresh cache entry is enough for segment re-entry;
        // Retry (attempt > 0) always re-reads the marketplaces.
        if (attempt == 0 && result != null) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        loadFailed = false
        try {
            val fresh = loader()
            result = fresh
            MarketListingsCache.put(fresh)
            loadFailed = fresh.listings.isEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadFailed = true
        } finally {
            loading = false
        }
    }

    // C1: only displayable listings reach the grid.
    val all = NftMarketplacePolicy.displayable(
        result?.listings ?: emptyList(),
    )
    val searched = NftMarketplacePolicy.filter(all, query)
    val shown = if (filter == null) {
        searched
    } else {
        searched.filter { it.marketplace == filter }
    }
    // C1: search is per-tab — a Listed search with no
    // matches says so here with Clear, never a blank tab.
    if (!loading && query.isNotBlank() && searched.isEmpty()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.fillMaxWidth().testTag("nft-marketplace"),
        ) {
            HouseStateBlock(
                heading = stringResource(
                    R.string.collectibles_no_listings_match, query.trim(),
                ),
                compact = true,
                // BH-212: a search miss while a leg is down
                // is not proof nothing matches — name it.
                detail = result?.failed?.takeIf { it.isNotEmpty() }?.let { failed ->
                    stringResource(
                        R.string.collectibles_market_unavailable,
                        failed.joinToString(", ") { it.displayName },
                    )
                },
                actionLabel = if (result?.failed?.isNotEmpty() == true) {
                    stringResource(R.string.common_retry)
                } else {
                    stringResource(R.string.collectibles_clear_search)
                },
                actionTestTag = "nft-market-clear-search",
                onAction = if (result?.failed?.isNotEmpty() == true) {
                    { attempt += 1 }
                } else {
                    onClearQuery
                },
            )
        }
        return
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
        modifier = Modifier.fillMaxWidth().testTag("nft-marketplace"),
    ) {
        if (showHeading) Text(
            stringResource(R.string.collectibles_listed_for_sale),
// Wave25: explicit full ink.
            color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
            // Wave41: listed heading identity uncapped.
            maxLines = Int.MAX_VALUE,
        )
        when {
            loading && all.isEmpty() -> SkeletonTileGrid()
            loadFailed && all.isEmpty() -> HouseStateBlock(
                heading = stringResource(
                    R.string.collectibles_couldnt_load_listings,
                ),
                compact = true,
                actionLabel = stringResource(R.string.common_retry),
                actionTestTag = "nft-market-retry",
                onAction = { attempt++ },
            )
            else -> {
                // BH-212: chips are the supported
                // marketplaces, always — a failed leg keeps
                // its chip instead of vanishing.
                val markets = NftMarketplacePolicy.chipMarkets()
                run {
                    // Wave41: market chip row align first line at large font.
                    Row(
                        verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        modifier = Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        HouseSelectChip(
                            label = stringResource(
                                R.string.collectibles_market_all,
                            ),
                            wrapLabel = true,
                            selected = filter == null,
                            testTag = "nft-market-chip-all",
                            onClick = { filter = null },
                        )
                        markets.forEach { market ->
                            HouseSelectChip(
                                label = market.displayName,
                                // Wave21: market identity chip wraps whole.
                                wrapLabel = true,
                                selected = filter == market,
                                testTag = "nft-market-chip-${market.name}",
                                onClick = { filter = market },
                            )
                        }
                        // Trailing room: the last chip scrolls
                        // clear of the edge instead of clipping
                        // flush against it.
                        Spacer(Modifier.size(Spacing.xs))
                    }
                }
                // BH-212: a failed leg is named ABOVE the
                // grid (first screen) with Retry — it used
                // to sit below the grid, off-screen.
                result?.failed?.takeIf { it.isNotEmpty() }?.let { failed ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(
                                R.string.collectibles_market_unavailable,
                                failed.joinToString(", ") { it.displayName },
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                                .testTag("nft-market-partial"),
                            maxLines = Int.MAX_VALUE,
                        )
                        HouseSecondaryButton(
                            label = stringResource(R.string.common_retry),
                            testTag = "nft-market-retry-leg",
                            onClick = { attempt++ },
                        )
                    }
                }
                when {
                    filter != null && filter in (result?.failed ?: emptySet()) ->
                        HouseStateBlock(
                            heading = stringResource(
                                R.string.collectibles_market_unavailable,
                                filter!!.displayName,
                            ),
                            compact = true,
                            actionLabel = stringResource(R.string.common_retry),
                            actionTestTag = "nft-market-retry-selected",
                            onAction = { attempt++ },
                        )
                    shown.isEmpty() && !loading -> HouseStateBlock(
                        heading = stringResource(
                            R.string.collectibles_couldnt_load_listings,
                        ),
                        compact = true,
                        actionLabel = stringResource(R.string.common_retry),
                        actionTestTag = "nft-market-retry-empty",
                        onAction = { attempt++ },
                    )
                    else -> MarketListingGrid(
                        listings = shown,
                        onOpen = onOpenListing,
                    )
                }
            }
        }
        // C1: no redirect chips for marketplaces/chains whose
        // NFTs cannot display here (Rarible/NEAR doors read as
        // listings from undisplayable chains). The listing
        // detail's own buy redirect is unchanged.
    }
}


@Composable
private fun MarketListingGrid(
    listings: List<MarketListing>,
    onOpen: (MarketListing) -> Unit,
) {
    BoxWithConstraints {
        val columns = when {
            maxWidth < Spacing.xl * 20 -> 2
            maxWidth < Spacing.xl * 30 -> 3
            else -> 4
        }
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            listings.chunked(columns).forEach { row ->
                // Wave41: listing grid row align first line at large font.
                Row(
                    verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) androidx.compose.ui.Alignment.Top else androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    row.forEach { listing ->
                        MarketListingTile(
                            listing = listing,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpen(listing) },
                        )
                    }
                    repeat(columns - row.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Listing tile: the owned gallery's anatomy (art, chain
 *  badge lower-left, title below) + price pill on the art
 *  and the marketplace line under the title. */
@Composable
fun MarketListingTile(
    listing: MarketListing,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var loadFailed by remember(listing.id, listing.imageUrl) {
        mutableStateOf(false)
    }
    var imageLoaded by remember(listing.id, listing.imageUrl) {
        mutableStateOf(false)
    }
    // Wave3: at very large font scales the on-art price
    // pill covers the chain badge and breaks mid-number
    // (320dp/font2.0 capture); there the price moves to a
    // line under the subtitle, whole.
    val priceFontScale =
        androidx.compose.ui.platform.LocalDensity.current.fontScale
    val priceOnArt = priceFontScale <= 1.6f
    Column(
        modifier = modifier
            .testTag("nft-market-tile-${listing.id}")
            // Wave31: market tile ripple clipped to
            // panel radius + paired onSurface ink.
            .clip(MaterialTheme.shapes.large)
            .clickable(
                interactionSource = null,
                indication = androidx.compose.material3.ripple(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                role = Role.Button, onClick = onClick,
            )
            .semantics(mergeDescendants = true) {},
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                .clip(MaterialTheme.shapes.large)
                // C1: neutral placeholder, no random gradient.
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            // Wave30: Box ground content ink explicit.
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides com.bawa.wallet.ui.theme.OverlayColors.OnImage,
            ) {
            if (!imageLoaded || loadFailed) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(Spacing.md),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        (listing.collectionName ?: listing.name)
                            .trim().take(1).uppercase().ifBlank { "?" },
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (listing.imageUrl != null && !loadFailed) {
                AsyncImage(
                    model = nftImageRequest(listing.imageUrl, 512),
                    contentDescription = listing.name,
                    contentScale = ContentScale.Crop,
                    onSuccess = { imageLoaded = true },
                    onError = { loadFailed = true },
                    modifier = Modifier.matchParentSize(),
                )
            }
            // Chain badge, lower-left — same slot as owned.
            val badgeLogo = ChainIcons.logoFor(listing.chainId)
            val badgeBrand = if (badgeLogo == null) {
                BrandIcons.markFor(listing.chainId)
            } else {
                null
            }
            if (badgeLogo != null || badgeBrand != null) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    // Wave29: chain badge surface content ink explicit.
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = androidx.compose.foundation.BorderStroke(
                        SizeTokens.RingStroke / 2,
                        MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.align(Alignment.BottomStart)
                        .padding(Spacing.sm)
                        .size(SizeTokens.DiscSmall)
                        .testTag("nft-market-badge-${listing.id}"),
                ) {
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(
                            if (badgeLogo != null) {
                                chainResource(badgeLogo)
                            } else {
                                brandResource(badgeBrand!!)
                            },
                        ),
                        contentDescription = listing.chainName,
                        modifier = Modifier.padding(Spacing.xs)
                            .clip(CircleShape),
                    )
                }
            } else {
                // Unknown chains have no bundled logo: the
                // chain word is the badge, same corner.
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = com.bawa.wallet.ui.theme.OverlayColors
                        .ImageScrim.copy(alpha = AlphaTokens.ImageScrim),
                    // Wave29: chain word surface content ink explicit.
                    contentColor = com.bawa.wallet.ui.theme.OverlayColors
                        .OnImage,
                    modifier = Modifier.align(Alignment.BottomStart)
                        .padding(Spacing.sm)
                        .testTag("nft-market-badge-${listing.id}"),
                ) {
                    Text(
                        listing.chainName,
                        // Wave17: chain badge labelLarge.
                        style = MaterialTheme.typography.labelLarge,
                        color = com.bawa.wallet.ui.theme.OverlayColors
                            .OnImage,
                        modifier = Modifier.padding(
                            horizontal = Spacing.sm, vertical = Spacing.xs,
                        ),
                    )
                }
            }
            // Price pill, lower-right on the art. Wave3:
            // the price is the tile's primary figure — it
            // never ellipsises its currency (360dp/font1.3
            // rendered "12.5 E…"). Step the label down at
            // large font scales / long figures and let the
            // pill wrap to two lines before it truncates.
            if (priceOnArt) Surface(
                shape = MaterialTheme.shapes.small,
                color = com.bawa.wallet.ui.theme.OverlayColors
                    .ImageScrim.copy(alpha = AlphaTokens.ImageScrim),
                // Wave29: price pill surface content ink explicit.
                contentColor = com.bawa.wallet.ui.theme.OverlayColors
                    .OnImage,
                modifier = Modifier.align(Alignment.BottomEnd)
                    .padding(Spacing.sm)
                    .widthIn(max = Spacing.xxl * 3 + Spacing.md)
                    .testTag("nft-market-price-${listing.id}"),
            ) {
                Text(
                    listing.priceText,
                    style = if (
                        priceFontScale > 1.15f ||
                        listing.priceText.length > 9
                    ) {
                        MaterialTheme.typography.labelMedium
                    } else {
                        MaterialTheme.typography.labelLarge
                    },
                    // Wave19: price figure wraps whole
                    // uncapped, never clips at
                    // font2.0/long price (Clip kept:
                    // currency never ellipsises, wave3).
                    maxLines = Int.MAX_VALUE,
                    overflow = TextOverflow.Clip,
                    color = com.bawa.wallet.ui.theme.OverlayColors
                        .OnImage,
                    modifier = Modifier.padding(
                        horizontal = Spacing.sm, vertical = Spacing.xs,
                    ),
                )
            }
            }
        }
        // Anatomy integration (VH-332/712): reserve ALL
        // THREE title lines, matching the owned tile, so
        // listed and owned name boxes are one height.
        // maxLines stays 3 — reserve, never cut.
        val titleMinHeight =
            with(androidx.compose.ui.platform.LocalDensity.current) {
                MaterialTheme.typography.titleSmall.lineHeight.toDp() * 3
            }
        Text(
            com.bawa.wallet.ui.NftTileText.fitted(listing.name),
            // Wave27: tile identity steps down at
            // large font so the 2-line tile cap holds
            // whole names (Learn headline species).
            style = MaterialTheme.typography.titleSmall, // REDO C6 fitted 15sp
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm)
                .heightIn(min = titleMinHeight),
        )
        // Marketplace only: the chain is already the badge
        // on the art (and a chip on detail) — repeating it
        // here truncated both words at large font scales.
        Text(
            listing.marketplace.displayName,
            // Wave13: marketplace identity two lines full
            // ink — 1-line grey ellipsis hid the seller
            // venue at large font (tile title grammar).
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!priceOnArt) {
            Text(
                listing.priceText,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                // Wave20: tile price money uncapped.
                maxLines = Int.MAX_VALUE,
                modifier = Modifier.testTag(
                    "nft-market-price-${listing.id}",
                ),
            )
        }
    }
}

/** Main details for one listing + the redirect button. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MarketListingDetail(
    listing: MarketListing,
    onBack: () -> Unit,
    onOpen: (title: String, url: String, connect: Boolean) -> Unit,
) {
    var loadFailed by remember(listing.id, listing.imageUrl) {
        mutableStateOf(false)
    }
    var imageLoaded by remember(listing.id, listing.imageUrl) {
        mutableStateOf(false)
    }
    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .verticalScroll(rememberScrollState())
            .testTag("nft-market-detail"),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        HouseTopBar(title = listing.name, onBack = onBack)
        Box(
            modifier = Modifier.fillMaxWidth()
                .aspectRatio(if (listing.imageUrl == null) 16f / 10f else 1f)
                .clip(MaterialTheme.shapes.large)
                // C1: neutral placeholder, no random gradient.
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            // Wave30: Box ground content ink explicit.
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides com.bawa.wallet.ui.theme.OverlayColors.OnImage,
            ) {
            if (!imageLoaded || loadFailed) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(Spacing.md),
                ) {
                    Text(
                        (listing.collectionName ?: listing.name)
                            .trim().take(1).uppercase().ifBlank { "?" },
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    // Wave3: initial only — the collection
                    // chip below names it once (was art text
                    // + chip + provenance duplication).
                }
            }
            if (listing.imageUrl != null && !loadFailed) {
                AsyncImage(
                    model = nftImageRequest(listing.imageUrl, 2048),
                    contentDescription = listing.name,
                    contentScale = ContentScale.Fit,
                    onSuccess = { imageLoaded = true },
                    onError = { loadFailed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            }
        }
        // Price figure-first, then where it is listed.
        Text(
            listing.priceText,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
            // Wave20: detail price money uncapped.
            maxLines = Int.MAX_VALUE,
            modifier = Modifier.testTag("nft-market-detail-price"),
        )
        HouseChipRow {
            HouseStatusPill(
                text = listing.marketplace.displayName,
                tone = ChipTone.NEUTRAL, wrapLabel = true,
            )
            HouseStatusPill(
                text = listing.chainName,
                tone = ChipTone.NEUTRAL, wrapLabel = true,
            )
            listing.collectionName?.takeIf {
                it.isNotBlank() && !listing.name.contains(it)
            }?.let {
                HouseStatusPill(
                    text = it, tone = ChipTone.NEUTRAL, wrapLabel = true,
                )
            }
        }
        if (listing.altBuyUrl != null && listing.altMarketplaceName != null) {
            HouseSecondaryButton(
                label = stringResource(
                    R.string.collectibles_buy_on,
                    listing.altMarketplaceName,
                ),
                modifier = Modifier.fillMaxWidth(),
                testTag = "nft-market-buy-alt",
                onClick = {
                    onOpen(
                        listing.altMarketplaceName,
                        listing.altBuyUrl,
                        listing.canConnectInApp,
                    )
                },
            )
        }
        HouseSectionLabel(
            stringResource(R.string.collectibles_provenance),
        )
        HouseGroupCard {
            // Wave3 finer-details: price + marketplace are
            // the hero + chips above; provenance carries
            // only what is not already on the surface.
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(
                    stringResource(R.string.collectibles_contract),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                AddressBlock(
                    address = listing.contract,
                    testTag = "nft-market-contract",
                )
                if (listing.tokenId != listing.contract) {
                    HouseInfoRow(
                        stringResource(R.string.collectibles_token_id),
                        listing.tokenId, valueMono = true, reflow = true,
                    )
                }
                listing.seller?.let { seller ->
                    Text(
                        stringResource(R.string.collectibles_seller),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    AddressBlock(
                        address = seller,
                        testTag = "nft-market-seller",
                    )
                }
            }
        }
        listing.description?.takeIf { it.isNotBlank() }?.let {
            // Wave23: description explicit full ink.
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (listing.attributes.isNotEmpty()) {
            HouseSectionLabel(
                stringResource(R.string.collectibles_attributes),
            )
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                listing.attributes.forEach { attr ->
                    HouseStatusPill(
                        text = "${attr.traitType}: ${attr.value}",
                        tone = ChipTone.NEUTRAL,
                        wrapLabel = true,
                    )
                }
            }
        }
        // Clearance for the pinned buy bar below.
        Spacer(Modifier.height(Spacing.xxl * 4))
    }
    // Primary action pinned in thumb reach: art + price +
    // chips can push it below the fold on small/font-scaled
    // phones, and buying is this screen's one job.
    Surface(
        color = MaterialTheme.colorScheme.background,
        // Wave29: buy bar surface content ink explicit.
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.align(Alignment.BottomCenter)
            .fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            HousePrimaryButton(
                label = if (listing.canConnectInApp) {
                    stringResource(
                        R.string.collectibles_buy_on,
                        listing.marketplace.displayName,
                    )
                } else {
                    stringResource(
                        R.string.collectibles_view_on_market,
                        listing.marketplace.displayName,
                    )
                },
                testTag = "nft-market-buy",
                onClick = {
                    onOpen(
                        listing.marketplace.displayName,
                        listing.buyUrl,
                        listing.canConnectInApp,
                    )
                },
            )
            Text(
                if (listing.canConnectInApp) {
                    stringResource(R.string.collectibles_market_connect_note)
                } else {
                    stringResource(
                        R.string.collectibles_market_no_connect,
                        listing.chainName,
                    )
                },
                // Wave13: connect/no-connect trust line
                // under Buy — full ink bodyMedium.
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
    }
}

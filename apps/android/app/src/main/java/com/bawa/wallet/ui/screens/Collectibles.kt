package com.bawa.wallet.ui.screens
// Wave15: money/trust/identity/completeness full ink bodyMedium.

import com.bawa.wallet.ui.icons.AppIcons

import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import com.bawa.wallet.ui.HouseField
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import com.bawa.wallet.ui.HouseSheet
import com.bawa.wallet.ui.houseSheetPadding
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Size
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcClient
import com.bawa.wallet.nft.NftCollection
import com.bawa.wallet.nft.NftHideRules
import com.bawa.wallet.nft.NftHideStore
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.nft.NftMediaPolicy
import com.bawa.wallet.nft.NftMediaState
import com.bawa.wallet.nft.NftSnapshotStore
import com.bawa.wallet.nft.NftTransfer
import com.bawa.wallet.history.Direction
import com.bawa.wallet.qr.AddressValidation
import com.bawa.wallet.send.AllowlistPolicy
import com.bawa.wallet.send.DefenseSettings
import com.bawa.wallet.send.FeeOracle
import com.bawa.wallet.send.FeeTier
import com.bawa.wallet.ui.Haptics
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.formatTokenAmount
import com.bawa.wallet.ui.rememberHapticPerformer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.math.BigInteger
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.AlphaTokens
import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.segmentInactiveColor

/**
 * NFT gallery (B26), a first-class portfolio segment since U10:
 * per-chain collectibles from Blockscout, grouped by collection,
 * embedded in the Portfolio screen under the Assets | Collectibles
 * segment control. Chains without a Blockscout instance show the
 * explicit unavailable state — the same honesty rule as history.
 *
 * G20 (Collectibles pack, GPT-05 §1.1–§1.5): reversible
 * hide/spam buckets with a Hidden view, three-state media tiles,
 * per-(owner, chain) snapshot fallback on refresh failure, an
 * ERC-721 preflight with a chain-explicit review, and the
 * detail's provenance order. Decisions recorded in
 * branches/G20-collectibles-pack.md.
 */

/**
 * The item count a chain's chip/header may show, or null when no
 * count is honestly known: a count exists only once that chain's
 * gallery has actually loaded (not while loading, not when the
 * chain is unavailable, not after an error). A loaded-but-empty
 * gallery honestly counts 0.
 */
fun nftChainCount(state: WalletViewModel.NftUiState): Int? =
    if (state.loading || state.unavailable || state.error != null) {
        null
    } else {
        state.collections.sumOf { it.items.size }
    }

/**
 * RETEST10H SA-20: a tile's stable identity across refresh,
 * search and hide — chain, contract and token, never its
 * position in the grid. Grid row keys, tile state and the
 * overflow test tag all derive from this one key.
 */
fun nftTileKey(item: NftItem): String =
    "${item.chainId}:${item.contract.lowercase()}:${item.tokenId}"

/** SA-20: overflow tag unique per chain + contract + token. */
fun nftOverflowTag(item: NftItem): String = "nft-overflow-${nftTileKey(item)}"

/**
 * RETEST10H SA-05: a count that may not be the whole set is
 * labelled partial ("12+") wherever it is shown — a truncated,
 * still-loading or partly-failed gallery never presents its
 * visible sum as the total.
 */
fun nftCountLabel(count: Int, partial: Boolean): String =
    if (partial) "$count+" else "$count"

/**
 * Batch9 captures nit: the toolbar count describes what is
 * ON SCREEN. While a search query filters the grid, the
 * header is the filtered tile count exactly ("1
 * collectibles" over one tile) — pre-fix it kept claiming
 * the unfiltered "3+" total above a single result. With no
 * query the SA-05 total/partial rule stands unchanged.
 */
fun nftToolbarCountText(
    query: String,
    filteredCount: Int,
    allDisplayCount: Int?,
    visibleTotal: Int,
    galleryPartial: Boolean,
): String? = when {
    query.isNotBlank() -> "$filteredCount"
    allDisplayCount != null -> nftCountLabel(allDisplayCount, galleryPartial)
    visibleTotal > 0 && galleryPartial -> "$visibleTotal+"
    else -> null
}

/** C1: the two NFT tabs (Bawa: header "NFT owned" with
 *  "Listed for sale" top-right). */
enum class NftTab { OWNED, LISTED }

/**
 * C1 default-tab policy, pure: a holder lands on Owned, a
 * settled-empty account lands on Listed, and nothing flashes
 * the wrong tab while chains are still checking (Owned
 * skeleton first). A failed read is not an empty gallery —
 * it stays on Owned with its error + Retry, never defaults
 * to Listed. A manual choice wins for the visit; the caller
 * keys that state by account so switching re-derives.
 */
fun nftDefaultTab(
    visibleOwned: Int,
    settled: Boolean,
    cleanEmpty: Boolean,
    listingsAvailable: Boolean,
    userChose: NftTab?,
): NftTab = when {
    userChose != null -> userChose
    visibleOwned > 0 -> NftTab.OWNED
    !settled -> NftTab.OWNED
    cleanEmpty && listingsAvailable -> NftTab.LISTED
    else -> NftTab.OWNED
}

/** C1: only chains whose NFTs can actually display may
 *  contribute tiles — readable EVM routes + Solana. An
 *  unreadable chain is named in the partial notice, never
 *  rendered as placeholder/random tiles. */
fun nftIsDisplayableChain(chain: Chain): Boolean =
    com.bawa.wallet.nft.NftService.isReadable(chain) ||
        chain.chainId == com.bawa.wallet.nft.NftService.SOLANA_CHAIN_ID

/**
 * B14-NFT-01 (batch14 live matrix, 17 Dec 2026): the gallery
 * may hold more than it shows whenever ANY section is
 * unavailable — including the 12 built-ins with no keyless
 * NFT route at all (Linea/Gnosis/World/Sonic/X Layer/Plasma/
 * Manta/opBNB/Arc/Robinhood/Stable/Tempo; live re-probed:
 * no Blockscout instance answers keyless, Routescan serves
 * only Ethereum/Avalanche/Mantle, OpenSea mint 429/timeout
 * so no new slug could be verified). Pre-fix only readable
 * chains counted toward partial (an unavailable chain only
 * when it still showed cached items), so with every readable
 * chain loaded the toolbar claimed an EXACT total ("5
 * collectibles") while 12 networks were never checked — the
 * quiet partial line named the gap, the headline count
 * contradicted it. Now the count reads "5+" until every
 * section has actually been checked complete.
 */
fun nftGalleryPartial(
    sections: List<Pair<Chain, WalletViewModel.NftUiState>>,
    degradedChainIds: Set<Long> = emptySet(),
): Boolean = sections.any { (chain, state) ->
    state.unavailable || state.saved ||
        (com.bawa.wallet.nft.NftService.isReadable(chain) &&
            (state.loading || state.error != null || state.truncated ||
                chain.chainId in degradedChainIds))
}

/**
 * B14-NFT-02: a search with no hits may only be stated
 * exactly ("No collectibles match X") when every section was
 * actually checked — no unavailable, loading or failed
 * chain. Otherwise the heading itself carries the qualifier
 * ("…on the networks checked so far"), not only the partial
 * line above it: a collectible on an unchecked chain must
 * never read as proven absent.
 */
fun nftSearchNoMatchIsExact(
    sections: List<Pair<Chain, WalletViewModel.NftUiState>>,
): Boolean = sections.none { (_, state) ->
    state.unavailable || state.loading || state.error != null
}

/**
 * RETEST10H VA-28: the gallery's ONE quiet partial-failure
 * line. Every gap — failed chains, chains still checking,
 * chains that can't be checked, a page-capped (truncated)
 * listing, degraded chains showing saved holdings — folds
 * into this single sentence under/above the grid instead of
 * stacking red error lines until the error text IS the
 * gallery. Null when nothing is partial. [includeFailed] is
 * false where a full error state already carries the failure
 * (the empty failed branch), so the fact is never said twice.
 */
/** SA-01 (batch 9): one part of the partial notice — a
 *  string/plurals resource plus its format args, resolved
 *  by the composable that renders the line. */
sealed interface NftNoticePart {
    data class Text(val res: Int, val args: List<Any> = emptyList()) : NftNoticePart
    data class Plural(
        val res: Int,
        val quantity: Int,
        val args: List<Any> = emptyList(),
    ) : NftNoticePart
}

fun nftPartialNotice(
    pending: Int,
    failed: Int,
    unavailable: Int,
    truncated: Boolean,
    degradedNames: List<String> = emptyList(),
    includeFailed: Boolean = true,
    // DR-07: names of chains with no NFT route, so the
    // partial line says WHICH networks can't be checked
    // instead of a vague "some networks".
    unavailableNames: List<String> = emptyList(),
    // RETEST10H: hidden/spam count, surfaced only when the
    // gallery would otherwise look empty (visible == 0) so
    // an apparently empty gallery explains itself.
    hiddenCount: Int = 0,
    visibleCount: Int = -1,
    // Batch4: failed chains named (not a vague "some"),
    // saved-disk chains labelled, mint-cooldown retry time.
    failedNames: List<String> = emptyList(),
    savedNames: List<String> = emptyList(),
    retryInMinutes: Int? = null,
): List<NftNoticePart>? {
    val parts = mutableListOf<NftNoticePart>()
    if (visibleCount == 0 && hiddenCount > 0) {
        parts += NftNoticePart.Plural(
            R.plurals.collectibles_notice_hidden_spam, hiddenCount, listOf(hiddenCount),
        )
    }
    when {
        degradedNames.size == 1 ->
            parts += NftNoticePart.Text(
                R.string.collectibles_notice_degraded_named,
                listOf(degradedNames.first()),
            )
        degradedNames.size > 1 ->
            parts += NftNoticePart.Plural(
                R.plurals.collectibles_notice_degraded_chains,
                degradedNames.size,
                listOf(degradedNames.size),
            )
    }
    if (savedNames.isNotEmpty()) {
        parts += if (savedNames.size == 1) {
            NftNoticePart.Text(
                R.string.collectibles_notice_saved_updating,
                listOf(savedNames.first()),
            )
        } else {
            NftNoticePart.Text(
                R.string.collectibles_notice_saved_updating_more,
            )
        }
    }
    if (failed > 0 && includeFailed) {
        parts += when {
            failedNames.isEmpty() -> NftNoticePart.Text(
                R.string.collectibles_notice_some_couldnt_load,
            )
            failedNames.size <= 3 -> NftNoticePart.Text(
                R.string.collectibles_notice_couldnt_load_named,
                listOf(failedNames.joinToString(", ")),
            )
            else -> NftNoticePart.Text(
                R.string.collectibles_notice_couldnt_load_more,
                listOf(
                    failedNames.take(3).joinToString(", "),
                    failedNames.size - 3,
                ),
            )
        }
    }
    if (retryInMinutes != null && retryInMinutes > 0) {
        parts += NftNoticePart.Text(
            R.string.collectibles_notice_retry_in, listOf(retryInMinutes),
        )
    }
    if (pending > 0) {
        parts += NftNoticePart.Plural(
            R.plurals.collectibles_notice_still_checking, pending, listOf(pending),
        )
    }
    if (unavailable > 0) {
        parts += if (unavailableNames.isEmpty()) {
            NftNoticePart.Text(R.string.collectibles_notice_some_cant_be_checked)
        } else {
            // Name up to three, count the rest: specific
            // without turning the quiet line into a roster.
            val named = unavailableNames.take(3).joinToString(", ")
            val rest = unavailableNames.size - 3
            if (rest > 0) {
                NftNoticePart.Text(
                    R.string.collectibles_notice_cant_check_more, listOf(named, rest),
                )
            } else {
                NftNoticePart.Text(
                    R.string.collectibles_notice_cant_check_named, listOf(named),
                )
            }
        }
    }
    if (truncated) {
        parts += NftNoticePart.Text(R.string.collectibles_notice_more_than_shown)
    }
    if (parts.isEmpty()) return null
    // REDO C7: open surface = one quiet line; chain names live in Details
    // (nftCoverageDetails). Hidden-spam explanation stays when empty.
    val hidden = parts.firstOrNull { it is NftNoticePart.Plural &&
        it.res == R.plurals.collectibles_notice_hidden_spam }
    // BH-216: hidden-spam explanation stands alone even
    // when no-route chains also exist — it must not morph
    // into a permanent "couldn't load" line.
    if (visibleCount == 0 && hidden != null && failed == 0 && pending == 0) {
        return listOf(hidden)
    }
    return listOf(NftNoticePart.Text(
        if (pending > 0) R.string.common_checking
        else R.string.collectibles_notice_some_couldnt_load))
}

/** REDO C7 Details sheet content: chains named verbatim, off the open surface. */
fun nftCoverageDetails(
    failedNames: List<String>, unavailableNames: List<String>,
    degradedNames: List<String>, savedNames: List<String>,
): List<String> = buildList {
    if (failedNames.isNotEmpty()) add("Couldn't load: " + failedNames.joinToString(", "))
    if (unavailableNames.isNotEmpty()) add("Can't check: " + unavailableNames.joinToString(", "))
    if (degradedNames.isNotEmpty()) add("Showing saved: " + degradedNames.joinToString(", "))
    if (savedNames.isNotEmpty()) add("Updating: " + savedNames.joinToString(", "))
}

/**
 * BH-216/S02/S03: what may appear on the OPEN gallery
 * surface. Pending chains and chains with no NFT route are
 * permanent/ambient facts — the count's "+" and the
 * Details door carry them, never an open "couldn't load"
 * line with a Retry that can never clear it. Only an
 * actionable failure (a readable chain actually failed)
 * or the hidden-spam explanation for an empty gallery
 * earns an open line.
 */
fun nftShowOpenNotice(failed: Int, hiddenCount: Int, visibleCount: Int): Boolean =
    // Anatomy B (VH-330/712): with collectibles on screen a
    // failed chain earns no open "Some networks couldn't
    // load" banner above the grid — the count's "+" and
    // the Details door carry it, pull-to-refresh retries.
    // The open line remains only when the gallery is empty
    // (failure/hidden-spam is the explanation for emptiness).
    visibleCount == 0 && (failed > 0 || hiddenCount > 0)

/** BH-S03: the coverage honesty policy, wired — the state
 *  behind the count/Details presentation. */
fun nftCoverageState(
    pending: Int,
    failed: Int,
    unavailable: Int,
    truncated: Boolean,
    visibleCount: Int,
): com.bawa.wallet.ui.CoverageHonestyPolicy.State =
    com.bawa.wallet.ui.CoverageHonestyPolicy.state(
        loading = pending > 0,
        complete = pending == 0 && failed == 0 &&
            unavailable == 0 && !truncated,
        hasData = visibleCount > 0,
    )

/**
 * RECHECK F1: the All body's full skeleton is only for the
 * first paint — no readable chain has settled yet. Once any
 * chain has settled (loaded, failed or unavailable) the body
 * must show what is known (items, empty, or the named
 * pending/failed lines) instead of skeleton cards: gating
 * the whole body on the slowest of 31 chains left it
 * skeletonised after 18s even though a chain had answered.
 */
fun nftAllShowsSkeleton(
    sections: List<Pair<Chain, WalletViewModel.NftUiState>>,
    mergedEmpty: Boolean,
): Boolean {
    if (!mergedEmpty) return false
    val readable = sections.filter { com.bawa.wallet.nft.NftService.isReadable(it.first) }
    return readable.isNotEmpty() && readable.all { it.second.loading }
}

/**
 * FINAL-TOUR-1 defect 1: a fresh empty wallet where SOME
 * readable chains loaded empty and others failed is an
 * empty gallery with a partial line (Retry included), not
 * a full error state. The full "Couldn't load" state is
 * only for when no readable chain loaded at all — nothing
 * is known, so empty would be a fabrication. Unavailable
 * chains neither prove empty nor block it; the partial
 * notice names every gap either way.
 */
fun nftEmptyIsClean(
    sections: List<Pair<Chain, WalletViewModel.NftUiState>>,
    mergedEmpty: Boolean,
    queryBlank: Boolean,
): Boolean {
    if (!mergedEmpty || !queryBlank) return false
    return sections.any { (chain, state) ->
        com.bawa.wallet.nft.NftService.isReadable(chain) &&
            !state.loading && !state.unavailable && state.error == null
    }
}

/**
 * The "All" chip's count: the sum across readable chains, shown
 * only when EVERY Blockscout chain has loaded — a total stitched
 * from partial loads is never presented as complete. Chains that
 * can never be read (no Blockscout) are excluded by definition:
 * the total describes the merged view the chip opens.
 */
fun nftAllCount(sections: List<Pair<Chain, WalletViewModel.NftUiState>>): Int? {
    val readable = sections.filter { com.bawa.wallet.nft.NftService.isReadable(it.first) }
    if (readable.isEmpty()) return null
    var total = 0
    for ((_, state) in readable) {
        // RETEST10H NFT route: a chain settling unavailable
        // (unknown OpenSea slug 400) is excluded like a
        // never-readable chain; it must not block the exact
        // total forever. Loading/error still block.
        if (state.unavailable) continue
        total += nftChainCount(state) ?: return null
    }
    return total
}

/**
 * Client-side search over loaded items (wave-3 report, U10):
 * matches a collection by name/symbol (whole collection kept) or
 * by token ID (collection kept with only the matching items, so
 * the header count stays truthful for what is on screen).
 */
fun filterNftCollections(
    collections: List<NftCollection>,
    query: String,
): List<NftCollection> {
    val q = query.trim()
    if (q.isEmpty()) return collections
    return collections.mapNotNull { collection ->
        val nameHit = (collection.name ?: "").contains(q, ignoreCase = true) ||
            (collection.symbol ?: "").contains(q, ignoreCase = true)
        if (nameHit) {
            collection
        } else {
            // RETEST10H SA-04: search must find what the tile
            // shows — item name and contract too, not only ID.
            val items = collection.items.filter {
                it.tokenId.contains(q, ignoreCase = true) ||
                    it.displayName.contains(q, ignoreCase = true) ||
                    it.contract.contains(q, ignoreCase = true)
            }
            if (items.isEmpty()) null else collection.copy(items = items)
        }
    }
}

/** The merged "All" view: every loaded chain's collections in one
 *  list, largest first (the B26 per-chain order, extended). */
fun mergeNftCollections(
    sections: List<Pair<Chain, WalletViewModel.NftUiState>>,
): List<NftCollection> =
    sections.flatMap { it.second.collections }
        .sortedWith(
            compareByDescending<NftCollection> { it.items.size }
                .thenBy { it.name ?: it.contract },
        )

/**
 * Batch4 grid order (auditC D5), batch8 round-robin fix.
 * Live 19 Dec (batch7 drive): first tiles were all the
 * same collection ("Content" Condor x4+) despite the
 * batch4 round-robin — because turns were taken per
 * TIER and per collection OBJECT: a named-with-art
 * flood (tier 0) filled the first screens while every
 * other collection sat in tier 1/2, and same-named
 * editions split across contracts/chains each earned
 * their own turn.
 *
 * Now one queue per collection NAME (normalised; the
 * contract identity when unnamed), items inside a queue
 * ordered named-with-art > named/art > placeholder.
 * Queues take turns by ROUND: round 0 is every
 * collection's best item (best-tier queues first,
 * largest first inside a tier), round 1 every
 * collection's second item, and so on. A flood can
 * never fill the first screen while other collections
 * wait, and a placeholder-only collection still sorts
 * after art collections in round 0. Search results use
 * the same order — the filtered set is what is shown.
 */
fun orderedNftItems(collections: List<NftCollection>): List<NftItem> {
    fun tier(item: NftItem): Int = when {
        !item.name.isNullOrBlank() && !item.imageUrl.isNullOrBlank() -> 0
        !item.name.isNullOrBlank() || !item.imageUrl.isNullOrBlank() -> 1
        else -> 2
    }
    fun groupKey(collection: NftCollection): String {
        val name = collection.name?.takeIf { it.isNotBlank() }
            ?: collection.items.firstNotNullOfOrNull {
                it.collectionName?.takeIf { n -> n.isNotBlank() }
            }
        return if (name != null) {
            "name:" + name.trim().lowercase()
        } else {
            // Unnamed: contract alone, not chain+contract
            // — the same placeholder contract on two
            // chains renders identical tiles and must
            // share one turn (live drive 19 Dec: two
            // "Collectible 0xa0BD… #1" tiles first).
            // Collection identity elsewhere keeps the
            // chain (AUD-079); this is display order only.
            "contract:" + collection.contract.lowercase()
        }
    }
    val queues = collections
        .groupBy { groupKey(it) }
        .values
        .map { group ->
            group.flatMap { it.items }
                .sortedWith(
                    compareBy<NftItem> { tier(it) }
                        // BH-216: domain-bearing names never
                        // lead their tier, even when they
                        // escape spam segregation.
                        .thenBy { if (NftHideRules.hasDomainName(it)) 1 else 0 }
                        .thenBy { it.displayName.lowercase() },
                )
        }
        .filter { it.isNotEmpty() }
        .sortedWith(
            compareBy<List<NftItem>> { tier(it.first()) }
                // BH-216: a domain-bearing lead item demotes
                // its whole queue, not just its tier slot.
                .thenBy {
                    if (NftHideRules.hasDomainName(it.first())) 1 else 0
                }
                .thenByDescending { it.size }
                .thenBy { it.first().displayName.lowercase() },
        )
    val out = mutableListOf<NftItem>()
    val rounds = queues.maxOfOrNull { it.size } ?: 0
    for (round in 0 until rounds) {
        for (queue in queues) {
            queue.getOrNull(round)?.let { out += it }
        }
    }
    return out
}

/** Batch4: hidden/spam matches for a search query, so a
 *  no-match result can say the item exists in Hidden. */
fun nftHiddenMatchCount(
    hidden: List<NftCollection>,
    spam: List<NftCollection>,
    query: String,
): Int = if (query.isBlank()) {
    0
} else {
    filterNftCollections(hidden + spam, query).sumOf { it.items.size }
}

/**
 * G20 partial sync (GPT-05 §1.5): a chain whose refresh failed
 * renders its saved snapshot's collections instead of the error
 * alone — missing never reads as zero. True only when the state
 * is an error AND a snapshot exists for the chain.
 */
fun nftIsDegraded(
    state: WalletViewModel.NftUiState,
    snapshot: List<NftCollection>?,
): Boolean = state.error != null && snapshot != null

/** The collections a body actually renders for a chain: the
 *  snapshot's when degraded, otherwise the state's own. */
fun nftEffectiveCollections(
    state: WalletViewModel.NftUiState,
    snapshot: List<NftCollection>?,
): List<NftCollection> =
    // SA-06: no force-unwrap; degraded implies a snapshot,
    // and an empty snapshot list is still the honest set.
    if (nftIsDegraded(state, snapshot)) {
        snapshot ?: state.collections
    } else {
        state.collections
    }

/**
 * JOB5-WAVE2H (F-06): the snapshot map with one chain's
 * just-saved snapshot folded in. The save effect writes
 * through this, so the degraded fallback reads snapshots
 * saved THIS session too — pre-fix the map was a read-once
 * `remember`, and a chain that loaded then failed within
 * one visit rendered the plain error despite its snapshot
 * sitting on disk.
 */
fun nftSnapshotsWithSaved(
    current: Map<Long, List<NftCollection>>,
    chainId: Long,
    collections: List<NftCollection>,
): Map<Long, List<NftCollection>> = current + (chainId to collections)

/**
 * The Collectibles segment, wired to the ViewModel. Filter and
 * search state are hoisted into PortfolioScreen so they survive
 * the round trip into an item's detail (the segment leaves the
 * composition while the detail is shown).
 */
@Composable
fun CollectiblesSegment(
    vm: WalletViewModel,
    query: String,
    onQuery: (String) -> Unit,
    onOpenItem: (Chain, NftItem) -> Unit,
    // DU-8: the empty state's one action (spec §5.11) — the
    // host's Receive route, defaulted so existing call sites
    // and fixtures compile unchanged.
    onReceive: () -> Unit = {},
    onWebViewOpenChange: (Boolean) -> Unit = {},
    // Hoisted market detail/browser (Portfolio renders them
    // full-screen like owned NFT detail). Null = internal.
    onOpenMarketListing: ((com.bawa.wallet.nft.MarketListing) -> Unit)? = null,
    onOpenMarketBrowse: ((MarketBrowse) -> Unit)? = null,
) {
    val byChain by vm.nftByChain.collectAsState()
    val address by vm.address.collectAsState()

    // Entering the segment (or switching accounts) loads every
    // chain's gallery once; the ViewModel's per-owner cache makes
    // re-entry free and keeps accounts' galleries apart.
    LaunchedEffect(address) { vm.loadAllNfts() }

    // G20: the hide-rule and snapshot stores are prefs-backed and
    // owner-scoped, reached via the app services — no ViewModel
    // involvement (the task's wiring rule).
    val hideStore = remember(address) {
        address?.let { NftHideStore(vm.services().prefs, it) }
    }
    val snapshotStore = remember(address) {
        address?.let { NftSnapshotStore(vm.services().prefs, it) }
    }
    var hideRules by remember(address) { mutableStateOf(hideStore?.load() ?: emptySet()) }
    // JOB5-WAVE2H (F-06): state, not a read-once remember —
    // the save effect below folds each saved snapshot back
    // in, so the degraded fallback sees this session's saves.
    var snapshots by remember(address) {
        mutableStateOf(
            Chain.ALL.mapNotNull { chain ->
                snapshotStore?.load(chain.chainId)?.let { chain.chainId to it }
            }.toMap(),
        )
    }
    // Save a snapshot on every successful publish (a loaded state
    // with no error), so a later failure has saved holdings to
    // show. Errors and unavailable states never overwrite one.
    // N-1 (JOB5-WAVE2E): completeness is threaded through — a
    // truncated (page-capped) gallery is NOT a complete snapshot:
    // the store refuses it as the authoritative copy and it is
    // not folded into the session snapshots either, so the last
    // complete snapshot survives a truncated refresh on both
    // paths. The live truncated gallery still renders in its own
    // state, with its AUD-026 truncation note.
    LaunchedEffect(byChain) {
        val store = snapshotStore ?: return@LaunchedEffect
        byChain.values.forEach { state ->
            // Solana snapshots are owner-scoped to the Solana
            // address and saved by the ViewModel; this store
            // is the EVM owner's.
            if (state.chainId ==
                com.bawa.wallet.nft.NftService.SOLANA_CHAIN_ID
            ) {
                return@forEach
            }
            if (!state.loading && !state.unavailable && state.error == null) {
                if (state.truncated) {
                    // Batch4 provisional slot: disk first paint
                    // may show it, complete authority untouched.
                    store.saveProvisional(state.chainId, state.collections)
                } else if (store.save(
                        state.chainId, state.collections, complete = true,
                    )
                ) {
                    snapshots = nftSnapshotsWithSaved(snapshots, state.chainId, state.collections)
                }
            }
        }
    }

    // Batch4: Solana joins the unified gallery when the
    // account has a Solana address; its items carry the
    // chain badge like every other chain.
    val galleryChains = Chain.ALL +
        if (vm.nftSolanaAddress() != null) {
            listOf(com.bawa.wallet.nft.NftService.SOLANA_CHAIN)
        } else {
            emptyList()
        }
    val sections = galleryChains.map { chain ->
        chain to (byChain[chain.chainId]
            ?: WalletViewModel.NftUiState(
                chainId = chain.chainId,
                loading = address != null,
            ))
    }
    CollectiblesSegmentContent(
        sections = sections,
        // C1: tab choice/default re-derive per account.
        accountKey = address,
        query = query,
        onQuery = onQuery,
        onOpenItem = onOpenItem,
        // V4: pull-to-refresh — a pull drops this account's
        // NFT cache and re-reads every chain (refreshNfts).
        onRefresh = { vm.refreshNfts() },
        hideRules = hideRules,
        onHideItem = { item -> hideStore?.let { hideRules = it.hideItem(item) } },
        onHideContract = { item -> hideStore?.let { hideRules = it.hideContract(item) } },
        onUnhide = { item -> hideStore?.let { hideRules = it.unhideFor(item) } },
        snapshots = snapshots,
        onRetryChain = { chain -> vm.loadNfts(chain) },
        onReceive = onReceive,
        // Connect3h marketplace: empty gallery shows listed
        // NFTs; OpenSea reads ride the per-device instant
        // key, Magic Eden/Getgems are keyless. Returning
        // from the buy browser refreshes owned collectibles
        // so a bought NFT displays here.
        marketLoader = {
            com.bawa.wallet.nft.NftMarketplaceService(
                openSeaJson = { path ->
                    vm.services().nftService.openSeaJson(path)
                },
            ).fetchListings()
        },
        onMarketReturn = { vm.refreshNfts() },
        onWebViewOpenChange = onWebViewOpenChange,
        onOpenMarketListing = onOpenMarketListing,
        onOpenMarketBrowse = onOpenMarketBrowse,
    )
}

@Composable
fun CollectiblesSegmentContent(
    sections: List<Pair<Chain, WalletViewModel.NftUiState>>,
    query: String,
    // C1: identity for per-account tab state; fixtures null.
    accountKey: String? = null,
    onQuery: (String) -> Unit,
    onOpenItem: (Chain, NftItem) -> Unit,
    // V4: defaulted so V7/U10 fixture call sites compile
    // unchanged — the wired segment passes refreshNfts.
    onRefresh: () -> Unit = {},
    // G20: every G20 parameter is defaulted for the same reason —
    // B26/U10/V7 fixture call sites compile unchanged and simply
    // exercise the pre-G20 behaviour (no rules, no snapshots).
    hideRules: Set<com.bawa.wallet.nft.NftHideKey> = emptySet(),
    onHideItem: (NftItem) -> Unit = {},
    onHideContract: (NftItem) -> Unit = {},
    onUnhide: (NftItem) -> Unit = {},
    snapshots: Map<Long, List<NftCollection>> = emptyMap(),
    onRetryChain: (Chain) -> Unit = {},
    // DU-8: the All view's empty-state action (spec §5.11),
    // defaulted like the G20 parameters above.
    onReceive: () -> Unit = {},
    // Connect3h marketplace, defaulted like the G20
    // parameters: fixtures keep the plain empty state.
    marketLoader: (suspend () -> com.bawa.wallet.nft.MarketResult)? = null,
    onMarketReturn: () -> Unit = {},
    onWebViewOpenChange: (Boolean) -> Unit = {},
    onOpenMarketListing: ((com.bawa.wallet.nft.MarketListing) -> Unit)? = null,
    onOpenMarketBrowse: ((MarketBrowse) -> Unit)? = null,
) {
    // C1: direct Undo bar state (PB-03 class), explicit
    // holder so the bar's onUndo assigns the same state.
    val lastHiddenNftState = remember {
        mutableStateOf<Pair<NftItem, String>?>(null)
    }
    LaunchedEffect(lastHiddenNftState.value) {
        if (lastHiddenNftState.value != null) {
            kotlinx.coroutines.delay(10_000)
            lastHiddenNftState.value = null
        }
    }
    var showHidden by remember { mutableStateOf(false) }
    // Connect3h marketplace overlay state, hoisted above
    // the gallery scroll (detail/browser are full-screen).
    var marketSelected by remember {
        mutableStateOf<com.bawa.wallet.nft.MarketListing?>(null)
    }
    var marketBrowsing by remember { mutableStateOf<MarketBrowse?>(null) }
    // Spam rows the user unhid from the Hidden view stay visible
    // for this session (no rule exists to remove for them).
    var revealedSpam by remember { mutableStateOf(emptySet<com.bawa.wallet.nft.NftHideKey>()) }

    // G20: hide/spam filtering happens in the content layer,
    // BEFORE counts — the counts describe what the gallery
    // shows, so hidden and segregated items never inflate a
    // chip (recorded reasoning, G20 branch file).
    val partitions = sections.map { (chain, state) ->
        chain to NftHideRules.partition(
            nftEffectiveCollections(state, snapshots[chain.chainId]),
            hideRules,
            revealedSpam,
        )
    }
    val hiddenCollections = partitions.flatMap { it.second.hiddenByYou }
    val spamCollections = partitions.flatMap { it.second.suspectedSpam }
    val hiddenTotal = hiddenCollections.sumOf { it.items.size } +
        spamCollections.sumOf { it.items.size }

    // Display sections: visible collections only; a degraded
    // chain's error is cleared for the body (its snapshot is
    // what renders, under the degraded row) but kept in the
    // degraded flag so the row and counts stay honest.
    val display = sections.mapIndexed { index, (chain, state) ->
        val degraded = nftIsDegraded(state, snapshots[chain.chainId])
        val visibleState = state.copy(
            collections = partitions[index].second.visible,
            error = if (degraded) null else state.error,
        )
        Triple(chain, visibleState, degraded)
    }
    val displaySections = display.map { it.first to it.second }
    val degradedChains = display.filter { it.third }.map { it.first }

    fun displayCount(index: Int): Int? {
        val (_, state, degraded) = display[index]
        // A degraded chain keeps its count from the snapshot.
        return if (degraded) state.collections.sumOf { it.items.size } else nftChainCount(state)
    }
    val allDisplayCount: Int? = run {
        // A readable chain that settled unavailable is
        // excluded like a never-readable one (nftAllCount's
        // policy): it must not block the exact total forever
        // or make the toolbar count vanish while items show.
        // The partial notice below still names the gap.
        val readableIdx = display.indices.filter {
            com.bawa.wallet.nft.NftService.isReadable(display[it].first) &&
                !display[it].second.unavailable
        }
        if (readableIdx.isEmpty()) {
            null
        } else {
            var total = 0
            var complete = true
            for (i in readableIdx) {
                val c = displayCount(i)
                if (c == null) { complete = false; break }
                total += c
            }
            if (complete) total else null
        }
    }

    // RETEST10H SA-05: the toolbar count is the visible-only
    // total (hidden and spam never inflate it), labelled
    // partial ("12+") whenever the gallery may hold more than
    // it shows — a chain truncated at the page cap, still
    // loading, failed, or degraded to saved holdings. The
    // exact total shows only once every readable chain has
    // loaded complete; while nothing is visible yet and chains
    // are still settling, no count is claimed at all.
    // B14-NFT-01: unavailable sections (incl. the 12 with no
    // keyless route) are partial too — see nftGalleryPartial.
    val visibleTotal = display.sumOf { (_, state, _) ->
        state.collections.sumOf { it.items.size }
    }
    val galleryPartial = nftGalleryPartial(
        displaySections,
        degradedChains.map { it.chainId }.toSet(),
    )
    // Batch9: filtered count = the tiles the grid actually
    // shows for this query (same merge+filter NftAllBody
    // renders), so header and grid can never disagree.
    val filteredCount = if (query.isBlank()) {
        visibleTotal
    } else {
        filterNftCollections(mergeNftCollections(displaySections), query)
            .sumOf { it.items.size }
    }
    val toolbarCountText = nftToolbarCountText(
        query, filteredCount, allDisplayCount, visibleTotal, galleryPartial,
    )
    // C1: count rides the Owned tab as a bare figure — the
    // old "%s collectibles" gave "1 collectibles" (Phase B)
    // and "0+ collectibles"; zero shows no count at all.
    val toolbarLabel: String? = toolbarCountText
        ?.takeIf { it != "0" && it != "0+" }

    val thisChainText = stringResource(R.string.collectibles_this_chain)
    val collectibleHiddenText = stringResource(R.string.collectibles_collectible_hidden)
    val undoText = stringResource(R.string.collectibles_undo)
    val hideContext = LocalContext.current
    fun hideWithUndo(item: NftItem, contractScope: Boolean) {
        val chainName = Chain.byIdOrNull(item.chainId)?.name ?: thisChainText
        if (contractScope) onHideContract(item) else onHideItem(item)
        lastHiddenNftState.value = item to if (contractScope) {
            hideContext.getString(
                R.string.collectibles_hidden_contract_snackbar, chainName,
            )
        } else {
            collectibleHiddenText
        }
    }

    if (showHidden) {
        NftHiddenContent(
            hiddenCollections = hiddenCollections,
            spamCollections = spamCollections,
            hideRules = hideRules,
            onUnhide = onUnhide,
            onRevealSpam = { item ->
                revealedSpam = revealedSpam + NftHideRules.itemKey(item)
            },
            onBack = { showHidden = false },
        )
        return
    }

    // Connect3h: listing detail / buy browser take the
    // segment over, exactly like the Hidden view. Closing
    // the browser refreshes owned collectibles so a bought
    // NFT displays in the gallery on return.
    if (MarketOverlay(
            selected = marketSelected,
            browsing = marketBrowsing,
            onBackFromDetail = { marketSelected = null },
            onOpenBrowse = { marketBrowsing = it },
            onCloseBrowse = {
                marketBrowsing = null
                // Land back on the gallery itself, refreshed,
                // so a just-bought NFT is what the user sees.
                marketSelected = null
                MarketListingsCache.clear()
                onMarketReturn()
            },
            onWebViewOpenChange = onWebViewOpenChange,
        )
    ) {
        return
    }

    // V4: the segment is the pull surface. isRefreshing
    // derives from the sections' loading states — the
    // placeholders included, so the indicator shows from
    // segment entry while the galleries read. Keep exactly one
    // vertical scroll owner per body, including long error states.
    RefreshableList(
        isRefreshing = PullToRefreshPolicy.nftIsRefreshing(sections.map { it.second }),
        onRefresh = onRefresh,
        testTag = "ptr-portfolio-collectibles",
        modifier = Modifier.fillMaxSize(),
        // Wave30: refreshing disc visible (opt-in).
        refreshingIndicator = true,
    ) {
    Box(modifier = Modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxSize()) {
        // C1 (Bawa): header "NFT owned" left, "Listed
        // for sale" top-right — two tabs. Default by holdings
        // per account (nftDefaultTab): holder -> Owned,
        // settled-empty -> Listed, checking/failed -> Owned
        // (no wrong-tab flash, failed is not empty). Manual
        // choice wins this visit; account switch re-derives
        // (state keyed by accountKey). The settled-empty
        // latch stops a pull-refresh re-check flipping a
        // Listed landing back to Owned and forth.
        // BH-213: saveable, not plain remember — opening a
        // Listed detail unmounts this segment (Portfolio
        // overlay), and plain remember disposed the tab
        // choice so Back always landed on Owned. The
        // saveable registry restores it on return; the
        // account key still re-derives per account.
        var userChoseTabName by rememberSaveable(accountKey) {
            mutableStateOf<String?>(null)
        }
        val userChoseTab: NftTab? =
            userChoseTabName?.let { runCatching { NftTab.valueOf(it) }.getOrNull() }
        var settledEmptyLatch by rememberSaveable(accountKey) {
            mutableStateOf(false)
        }
        val pendingReadable = displaySections.any { (chain, state) ->
            com.bawa.wallet.nft.NftService.isReadable(chain) &&
                state.loading
        }
        val cleanEmpty = nftEmptyIsClean(
            displaySections, visibleTotal == 0, queryBlank = true,
        )
        LaunchedEffect(pendingReadable, cleanEmpty, visibleTotal) {
            when {
                visibleTotal > 0 -> settledEmptyLatch = false
                !pendingReadable && cleanEmpty ->
                    settledEmptyLatch = true
            }
        }
        val activeTab = nftDefaultTab(
            visibleOwned = visibleTotal,
            settled = !pendingReadable || settledEmptyLatch,
            cleanEmpty = cleanEmpty || settledEmptyLatch,
            listingsAvailable = marketLoader != null,
            userChose = userChoseTab,
        )
        Row(
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = SizeTokens.TouchTarget),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // C1 re-drive: underline fillMaxWidth made the
            // Owned tab eat the row and pushed Listed off the
            // right edge (sliver x975-1080). Two equal tab
            // cells: Owned left, Listed right-aligned.
            NftHeaderTab(
                label = stringResource(R.string.collectibles_nft_owned),
                count = toolbarLabel,
                selected = activeTab == NftTab.OWNED,
                testTag = "nft-tab-owned",
                modifier = Modifier.weight(1f),
            ) { userChoseTabName = NftTab.OWNED.name }
            NftHeaderTab(
                label = stringResource(R.string.collectibles_listed_for_sale),
                count = null,
                selected = activeTab == NftTab.LISTED,
                testTag = "nft-tab-listed",
                modifier = Modifier.weight(1f),
                alignEnd = true,
            ) { userChoseTabName = NftTab.LISTED.name }
        }
        if (activeTab == NftTab.OWNED && hiddenTotal > 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                HouseTextButton(
                    label = stringResource(
                        R.string.collectibles_hidden_items, hiddenTotal,
                    ),
                    testTag = "nft-hidden-entry",
                    edgeAligned = true,
                    edgeAlignEnd = true,
                    onClick = { showHidden = true },
                )
            }
        }
        Spacer(Modifier.height(Spacing.sm))
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        HouseSearchField(
            value = query,
            onValueChange = onQuery,
            placeholder = stringResource(R.string.collectibles_search_collectibles),
            testTag = "nft-search",
            onSearch = { focus.clearFocus() },
        )
        Spacer(Modifier.height(Spacing.md))
        Box(modifier = Modifier.weight(1f)) {
            when (activeTab) {
                NftTab.OWNED -> NftAllBody(
                    sections = displaySections,
                    query = query,
                    onOpenItem = onOpenItem,
                    degradedChains = degradedChains,
                    hiddenCount = hiddenTotal,
                    hiddenMatchCount = nftHiddenMatchCount(
                        hiddenCollections, spamCollections, query,
                    ),
                    visibleCount = visibleTotal,
                    onRetryChain = onRetryChain,
                    onHideItem = { hideWithUndo(it, contractScope = false) },
                    onHideContract = { hideWithUndo(it, contractScope = true) },
                    onReceive = onReceive,
                    onClearQuery = { onQuery("") },
                )
                NftTab.LISTED -> Column(
                    modifier = Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = Spacing.xxl)
                        .testTag("nft-listed-body"),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    val loader = marketLoader
                    if (loader == null) {
                        HouseStateBlock(
                            heading = stringResource(
                                R.string.collectibles_couldnt_load_listings,
                            ),
                            compact = true,
                        )
                    } else {
                        NftMarketplaceSection(
                            query = query,
                            loader = loader,
                            showHeading = false,
                            onClearQuery = { onQuery("") },
                            onOpenListing = { listing ->
                                if (onOpenMarketListing != null) {
                                    onOpenMarketListing(listing)
                                } else {
                                    marketSelected = listing
                                }
                            },
                            onOpenBrowse = { browse ->
                                if (onOpenMarketBrowse != null) {
                                    onOpenMarketBrowse(browse)
                                } else {
                                    marketBrowsing = browse
                                }
                            },
                        )
                    }
                }
            }
        }
    }
    lastHiddenNftState.value?.let { (item, message) ->
        HouseUndoBar(
            message = message,
            undoLabel = undoText,
            onUndo = {
                onUnhide(item)
                lastHiddenNftState.value = null
            },
            modifier = Modifier.align(Alignment.BottomCenter)
                .padding(bottom = Spacing.md),
            testTag = "nft-hide-undo",
        )
    }
    }
    }
}

/** C1: one NFT header tab — underline species matching the
 *  Home Tokens/NFTs tabs; count is a bare figure beside the
 *  Owned label (never "1 collectibles"). */
@Composable
private fun NftHeaderTab(
    label: String,
    count: String?,
    selected: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    alignEnd: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = if (alignEnd) {
            Alignment.End
        } else {
            Alignment.Start
        },
        modifier = modifier.heightIn(min = SizeTokens.TouchTarget)
            .clickable(role = Role.Tab) { onClick() }
            .semantics(mergeDescendants = true) { this.selected = selected }
            .testTag(testTag)
            .padding(top = Spacing.sm, end = Spacing.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    segmentInactiveColor()
                },
                maxLines = 2,
            )
            if (count != null) {
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    count,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("nft-owned-count"),
                )
            }
        }
        Spacer(Modifier.height(Spacing.sm))
        Box(
            modifier = Modifier.fillMaxWidth()
                .height(SizeTokens.RingStroke)
                .background(
                    if (selected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                ),
        )
    }
}

/** The G20 Hidden view (GPT-05 §1.1): one column, 64 dp rows,
 *  40 dp thumbnails, an Unhide per row, in two buckets. */
@Composable
private fun NftHiddenContent(
    hiddenCollections: List<NftCollection>,
    spamCollections: List<NftCollection>,
    hideRules: Set<com.bawa.wallet.nft.NftHideKey>,
    onUnhide: (NftItem) -> Unit,
    onRevealSpam: (NftItem) -> Unit,
    onBack: () -> Unit,
) {
    Column(
        // AUD-034: this column now scrolls — without it, hidden
        // rows past one screen height (and their Unhide buttons)
        // were clipped and unreachable, effectively stuck hidden.
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .testTag("nft-hidden-view"),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        HouseTopBar(
            title = stringResource(R.string.collectibles_hidden),
            onBack = onBack,
        )
        HouseSectionLabel(stringResource(R.string.common_hidden_by_you))
        if (hiddenCollections.all { it.items.isEmpty() }) {
            Text(stringResource(R.string.collectibles_nothing_hidden_by_you),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        hiddenCollections.forEach { collection ->
            collection.items.forEach { item ->
                val contractScope = hideRules.any {
                    it.isContractScope && it.chainId == item.chainId &&
                        it.contract == item.contract.lowercase()
                }
                NftHiddenRow(
                    item = item,
                    scopeLine = if (contractScope) {
                        stringResource(R.string.collectibles_whole_contract_hidden, Chain.byIdOrNull(item.chainId)?.name ?: "")
                    } else {
                        stringResource(R.string.collectibles_hidden_by_you_on_chain, Chain.byIdOrNull(item.chainId)?.name ?: "")
                    },
                    onUnhide = { onUnhide(item) },
                )
            }
        }
        HouseSectionLabel(stringResource(R.string.collectibles_suspected_spam))
        if (spamCollections.any { it.items.isNotEmpty() }) HouseBanner(
            // DR-06: state both signals honestly — claim-bait,
            // and fully-unindexed on the metadata leg only;
            // ownership-only items are never separated for
            // metadata their leg does not publish.
            text = stringResource(R.string.collectibles_suspected_spam_explainer),
        )
        if (spamCollections.all { it.items.isEmpty() }) {
            Text(stringResource(R.string.collectibles_no_suspected_spam),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        spamCollections.forEach { collection ->
            collection.items.forEach { item ->
                NftHiddenRow(
                    item = item,
                    scopeLine = stringResource(R.string.collectibles_suspected_spam_on_chain, Chain.byIdOrNull(item.chainId)?.name ?: ""),
                    onUnhide = { onRevealSpam(item) },
                )
            }
        }
    }
}

/**
 * QA-009: a size-bounded Coil request for NFT artwork. The
 * register's unrenderable item is a 5,712×4,284 camera-photo
 * JPEG (~1.7 MB, ~98 MB decoded at full size): an unbounded
 * request makes Coil decode at the frame's full resolution
 * with no cap, and on constrained hardware the load stalls
 * behind the placeholder indefinitely. The caps sit far
 * above every surface's display size (128 hidden-row thumb,
 * 512 grid tile, 2048 detail — the detail's pinch zoom
 * included), so nothing displayed changes; only the decode
 * is bounded.
 */
@Composable
fun nftImageRequest(url: String?, maxSizePx: Int): ImageRequest {
    val context = LocalContext.current
    return remember(url, maxSizePx) {
        ImageRequest.Builder(context)
            .data(url)
            .size(Size(maxSizePx, maxSizePx))
            .precision(Precision.INEXACT)
            .build()
    }
}

/**
 * Batch4 artwork with fallback chain: https-upgraded
 * primary, then IPFS gateway rotation on Coil error (max
 * 3 gateways), bounded raster data URIs decoded in-app.
 * onLoaded/onFailed report the final outcome so tiles keep
 * their placeholder logic. Size-bounded as before.
 */
@Composable
fun NftArtwork(
    item: NftItem,
    maxSizePx: Int,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
    onLoaded: () -> Unit = {},
    onFailed: () -> Unit = {},
) {
    val state = NftMediaPolicy.classify(item)
    when (state) {
        NftMediaState.DATA_IMAGE -> {
            val bitmap = remember(item.imageUrl) {
                NftMediaPolicy.decodeDataUri(item.imageUrl)?.let { bytes ->
                    val opts = android.graphics.BitmapFactory.Options().apply {
                        inJustDecodeBounds = true
                    }
                    android.graphics.BitmapFactory.decodeByteArray(
                        bytes, 0, bytes.size, opts,
                    )
                    var sample = 1
                    while (opts.outWidth / (sample * 2) >= maxSizePx &&
                        opts.outHeight / (sample * 2) >= maxSizePx
                    ) {
                        sample *= 2
                    }
                    android.graphics.BitmapFactory.decodeByteArray(
                        bytes, 0, bytes.size,
                        android.graphics.BitmapFactory.Options().apply {
                            inSampleSize = sample
                        },
                    )
                }
            }
            LaunchedEffect(bitmap) {
                if (bitmap != null) onLoaded() else onFailed()
            }
            if (bitmap != null) {
                androidx.compose.foundation.Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null, // name Text carries it (tile/detail)
                    contentScale = contentScale,
                    modifier = modifier,
                )
            }
        }
        NftMediaState.REMOTE -> {
            val urls = remember(item.imageUrl) {
                com.bawa.wallet.nft.NftMedia.fallbackUrls(item.imageUrl)
            }
            var attempt by remember(item.imageUrl) { mutableIntStateOf(0) }
            AsyncImage(
                model = nftImageRequest(urls.getOrNull(attempt), maxSizePx),
                contentDescription = null, // name Text carries it (tile/detail)
                contentScale = contentScale,
                onSuccess = { onLoaded() },
                onError = {
                    if (attempt + 1 < urls.size) {
                        attempt++
                    } else {
                        onFailed()
                    }
                },
                modifier = modifier,
            )
        }
        else -> LaunchedEffect(item.imageUrl) { onFailed() }
    }
}

@Composable
private fun NftHiddenRow(item: NftItem, scopeLine: String, onUnhide: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = SizeTokens.ThumbRowHeight),
        // Wave39: thumb/Unhide align first line at large font.
        verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Box(
            modifier = Modifier.size(SizeTokens.IconDisc).clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (NftMediaPolicy.classify(item) in
                setOf(NftMediaState.REMOTE, NftMediaState.DATA_IMAGE)
            ) {
                NftArtwork(
                    item = item, maxSizePx = 128,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    "#${item.shortId}",
                    // Wave17: NFT id identity body strength.
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                item.displayName, style = MaterialTheme.typography.titleMedium,
                // Wave24: hidden name explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                // Wave19: hidden-row name identity wraps
                // whole, row grows (Unhide stays).
                maxLines = Int.MAX_VALUE,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Text(
                scopeLine,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                // Wave39: hidden scope disclosure uncapped.
                maxLines = Int.MAX_VALUE,
            )
        }
        HouseTextButton(
            label = stringResource(R.string.collectibles_unhide),
            edgeAligned = true,
            edgeAlignEnd = true,
            onClick = onUnhide,
        )
    }
}

/**
 * RETEST10H VA-28: the one quiet partial-failure line plus
 * its Retry — muted body text, never red, never stacked.
 * The retry tag keeps the per-chain form when exactly one
 * chain is retryable (the G20 harness tag), else one tag
 * retries them all.
 */
@Composable
private fun NftPartialRow(
    notice: String,
    retryChains: List<Chain>,
    onRetryChain: (Chain) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        // Wave39: notice/Retry align first line at large font.
        verticalAlignment = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Text(
            notice,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            // Wave39: partial notice disclosure uncapped.
            maxLines = Int.MAX_VALUE,
            modifier = Modifier.weight(1f).testTag("nft-partial-note"),
        )
        if (retryChains.isNotEmpty()) {
            HouseSecondaryButton(
                label = stringResource(R.string.common_retry),
                testTag = if (retryChains.size == 1) {
                    "nft-retry-${retryChains.first().chainId}"
                } else {
                    "nft-retry-all"
                },
                onClick = { retryChains.forEach(onRetryChain) },
            )
        }
    }
}

/**
 * The merged "All" body — the ONE live gallery body
 * (RETEST10H SA-09: the per-chain bodies are deleted).
 * RETEST10H VA-28: every gap in the merged view — failed,
 * pending, unavailable, truncated, degraded-to-snapshot —
 * is stated once, in the single quiet partial line
 * ([nftPartialNotice]) with one Retry, above the grid or
 * above the empty state it qualifies. Error text is never
 * the gallery, and no gap is silent.
 */
@Composable
private fun NftAllBody(
    sections: List<Pair<Chain, WalletViewModel.NftUiState>>,
    query: String,
    onOpenItem: (Chain, NftItem) -> Unit,
    degradedChains: List<Chain> = emptyList(),
    hiddenCount: Int = 0,
    visibleCount: Int = -1,
    hiddenMatchCount: Int = 0,
    onRetryChain: (Chain) -> Unit = {},
    onHideItem: (NftItem) -> Unit = {},
    onHideContract: (NftItem) -> Unit = {},
    // DU-8: the designed empty state's action (spec §5.11).
    onReceive: () -> Unit = {},
    onClearQuery: () -> Unit = {},
) {
    // C1: Owned tab only — listings live on their own tab.
    // Tiles come only from displayable chains.
    val merged = filterNftCollections(
        mergeNftCollections(
            sections.filter { nftIsDisplayableChain(it.first) },
        ),
        query,
    )
    val pending = sections.filter {
        com.bawa.wallet.nft.NftService.isReadable(it.first) && it.second.loading
    }
    val failed = sections.filter {
        com.bawa.wallet.nft.NftService.isReadable(it.first) && it.second.error != null
    }
    val unavailable = sections.filter { it.second.unavailable }
    val truncated = sections.any { it.second.truncated }
    // Batch4: Retry also covers unavailable-but-retryable
    // chains (mint cooldown / slug rejected) — during a
    // cooldown there was previously no retry affordance at
    // all. No-route chains stay named unchecked.
    val retryableUnavailable = unavailable.filter {
        it.second.unavailableRetryable
    }
    val retryChains = (failed.map { it.first } + degradedChains +
        retryableUnavailable.map { it.first })
        .distinctBy { it.chainId }
    val savedChains = sections.filter { it.second.saved && it.second.loading }
    val retryAtMs = sections.mapNotNull { it.second.retryAtMs }
        .filter { it > System.currentTimeMillis() }.minOrNull()
    // Auto-retry once when a mint cooldown expires while
    // the gallery is open.
    LaunchedEffect(retryAtMs) {
        val at = retryAtMs ?: return@LaunchedEffect
        val wait = at - System.currentTimeMillis()
        if (wait in 1..(30L * 60 * 1000)) {
            kotlinx.coroutines.delay(wait + 250)
            retryableUnavailable.forEach { onRetryChain(it.first) }
        }
    }
    fun notice(includeFailed: Boolean = true): List<NftNoticePart>? = nftPartialNotice(
        pending = pending.size,
        failed = failed.size,
        unavailable = unavailable.size,
        unavailableNames = unavailable.map { it.first.name },
        truncated = truncated,
        degradedNames = degradedChains.map { it.name },
        includeFailed = includeFailed,
        hiddenCount = hiddenCount,
        visibleCount = visibleCount,
        failedNames = failed.map { it.first.name },
        savedNames = savedChains.map { it.first.name },
        retryInMinutes = retryAtMs?.let {
            ((it - System.currentTimeMillis()) / 60_000L).toInt()
                .coerceAtLeast(1)
        },
    )
    val noticeContext = LocalContext.current
    // BH-216/S03: chain names live behind Details (wired
    // at last); the open surface carries only an actionable
    // failure line or the hidden-spam explanation.
    val coverageDetails = nftCoverageDetails(
        failedNames = failed.map { it.first.name },
        unavailableNames = unavailable.map { it.first.name },
        degradedNames = degradedChains.map { it.name },
        savedNames = savedChains.map { it.first.name },
    )
    var showCoverage by remember { mutableStateOf(false) }
    val partialRow: @Composable (Boolean) -> Unit = { includeFailed ->
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            if (nftShowOpenNotice(
                    failed = if (includeFailed) failed.size else 0,
                    hiddenCount = hiddenCount,
                    visibleCount = visibleCount,
                )
            ) {
                notice(includeFailed)?.let { parts ->
                    NftPartialRow(
                        notice = parts.joinToString(" · ") { part ->
                            when (part) {
                                is NftNoticePart.Text ->
                                    noticeContext.getString(part.res, *part.args.toTypedArray())
                                is NftNoticePart.Plural -> noticeContext.resources
                                    .getQuantityString(part.res, part.quantity, *part.args.toTypedArray())
                            }
                        } + ".",
                        retryChains = if (includeFailed) {
                            retryChains
                        } else {
                            (degradedChains + retryableUnavailable.map { it.first })
                                .distinctBy { it.chainId }
                        },
                        onRetryChain = onRetryChain,
                    )
                }
            }
            if (coverageDetails.isNotEmpty()) {
                HouseTextButton(
                    label = stringResource(R.string.coverage_details),
                    testTag = "nft-coverage-details",
                    onClick = { showCoverage = true },
                )
            }
        }
        if (showCoverage) {
            HouseSheet(onDismissRequest = { showCoverage = false }) {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .houseSheetPadding()
                        .testTag("nft-coverage-sheet"),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    HouseSheetTitle(stringResource(R.string.coverage_details))
                    coverageDetails.forEach { line ->
                        Text(
                            line,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
    Column(
        modifier = if (merged.isEmpty()) Modifier.verticalScroll(rememberScrollState()) else Modifier,
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        when {
            merged.isNotEmpty() -> NftUnifiedGrid(
                collections = merged,
                overview = if (coverageDetails.isNotEmpty() ||
                    nftShowOpenNotice(failed.size, hiddenCount, visibleCount)
                ) {
                    ({ partialRow(true) })
                } else {
                    null
                },
                onOpenItem = onOpenItem,
                onHideItem = onHideItem,
                onHideContract = onHideContract,
            )
            nftAllShowsSkeleton(sections, merged.isEmpty()) -> SkeletonTileGrid()
            pending.isNotEmpty() -> Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                // Some chains settled with nothing visible and
                // others are still reading: say so once, in
                // the partial line — never skeleton cards,
                // never a row per chain.
                Text(
                    // BH-S02: quiet verdict; Details carries
                    // which networks are still unchecked.
                    if (query.isBlank()) {
                        stringResource(R.string.collectibles_no_collectibles_yet)
                    } else {
                        stringResource(R.string.collectibles_no_match, query.trim())
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    // Wave24: empty verdict explicit full ink.
                    color = MaterialTheme.colorScheme.onSurface,
                )
                partialRow(true)
            }
            failed.isNotEmpty() &&
                !nftEmptyIsClean(sections, merged.isEmpty(), query.isBlank()) ->
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                // The error state carries the failure and its
                // Retry; the partial line adds only the other
                // gaps (unavailable / truncated), if any.
                HouseStateBlock(
                    heading = stringResource(R.string.collectibles_couldnt_load),
                    compact = true,
                    actionLabel = stringResource(R.string.common_retry),
                    actionTestTag = "nft-error-retry-all",
                    onAction = { failed.forEach { onRetryChain(it.first) } },
                )
                partialRow(false)
            }
            query.isNotBlank() -> Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                partialRow(true)
                HouseStateBlock(
                    // B14-NFT-02: exact no-match only when
                    // every chain was checked; otherwise the
                    // heading carries the qualifier itself.
                    // BH-S02: quiet verdict + Details door
                    // above qualifies it; no open narration.
                    heading = stringResource(
                        R.string.collectibles_no_match, query.trim(),
                    ),
                    compact = true,
                    actionLabel = stringResource(R.string.collectibles_clear_search),
                    onAction = onClearQuery,
                )
                if (hiddenMatchCount > 0) {
                    Text(
                        androidx.compose.ui.res.pluralStringResource(
                            R.plurals.collectibles_search_hidden_matches,
                            hiddenMatchCount, hiddenMatchCount,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("nft-search-hidden-matches"),
                    )
                }
            }
            // DU-8 (spec §5.11 + P8): the designed empty
            // state. FINAL-TOUR-1 defect 1: also reached when
            // some readable chains loaded empty and others
            // failed/unavailable — the partial line above it
            // (with Retry) qualifies "yet" honestly instead
            // of a full error state on a fresh empty wallet.
            else -> Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                partialRow(true)
                CollectiblesEmptyState(onReceive = onReceive)
            }
        }
    }
}

/**
 * DU-8 (spec §5.11, P8): the Collectibles empty state —
 * mascot + one plain sentence + one action, the
 * HomeEmptyState shape. The action routes to the Receive
 * asset list (the host's onReceive), the one way a
 * collectible arrives.
 */
@Composable
private fun CollectiblesEmptyState(onReceive: () -> Unit) {
    // R3: house shape; heading and Receive tag preserved.
    // C1: no random/empty art image (Bawa) — one line
    // + Receive. Listings are the Listed tab, top-right.
    HouseStateBlock(
        heading = stringResource(R.string.collectibles_no_collectibles_yet),
        compact = true,
        actionLabel = stringResource(R.string.common_receive),
        actionTestTag = "nft-empty-receive",
        onAction = onReceive,
    )
}

/**
 * RETEST8H unified gallery: every chain merged into ONE flat
 * two-up grid — no chain sections, no collection headers.
 * Order: largest collections first (mergeNftCollections),
 * items in collection order. Chain identity is the badge on
 * each card (NftTile), search filters before this renders.
 * RETEST10H SA-20: row keys and tile composition keys are
 * the items' own identities ([nftTileKey]), so refresh,
 * search and hide never reattach one NFT's tile state
 * (menu, failed image) to another.
 */
@Composable
private fun NftUnifiedGrid(
    collections: List<NftCollection>,
    onOpenItem: (Chain, NftItem) -> Unit,
    onHideItem: (NftItem) -> Unit = {},
    onHideContract: (NftItem) -> Unit = {},
    overview: (@Composable () -> Unit)? = null,
) {
    val items = orderedNftItems(collections)
    // VA-13: columns from width — 2 on phones, 3-4 on
    // wide/landscape instead of enormous fixed 2-up tiles.
    BoxWithConstraints {
    val columns = com.bawa.wallet.ui.NftTileText.columnsForWidth(maxWidth.value.toInt())
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
        // C1: last row clears the bottom nav (cards were
        // clipped by it, Phase B).
        contentPadding = PaddingValues(bottom = Spacing.xxl),
        modifier = Modifier.testTag("nft-unified-grid"),
    ) {
        if (overview != null) item(key = "partial") { overview() }
        val rows = items.chunked(columns)
        items(
            rows.size,
            key = { rowIndex -> rows[rowIndex].joinToString("|") { nftTileKey(it) } },
        ) { rowIndex ->
            // Wave42: nft grid row align top at large font.
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md), verticalAlignment = Alignment.Top) {
                rows[rowIndex].forEach { nft ->
                    key(nftTileKey(nft)) {
                        NftTile(
                            nft,
                            Modifier.weight(1f),
                            onHideItem = onHideItem,
                            onHideContract = onHideContract,
                        ) {
                            (Chain.byIdOrNull(nft.chainId)
                                ?: if (nft.chainId ==
                                    com.bawa.wallet.nft.NftService.SOLANA_CHAIN_ID
                                ) {
                                    com.bawa.wallet.nft.NftService.SOLANA_CHAIN
                                } else {
                                    null
                                })?.let { onOpenItem(it, nft) }
                        }
                    }
                }
                repeat(columns - rows[rowIndex].size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    }
}

/** Full-screen detail for one collectible, hosted by Portfolio
 *  (U10) — the B26 detail + ERC-721 transfer, unchanged. */
@Composable
fun NftDetailScreen(
    vm: WalletViewModel,
    chain: Chain,
    item: NftItem,
    onBack: () -> Unit,
) {
    val transfer by vm.nftTransfer.collectAsState()
    // NFT-TOUR D1: watch-only gate at entry, matching
    // Approvals/Send/Swap — the detail must never offer a
    // send form (or swipe) to an account with no keys.
    val watching by vm.watchAccount.collectAsState()
    val deviceTrustState by vm.deviceTrust.collectAsState()
    // GP-B (§3.12): the transfer draft recipient, held HERE —
    // above the result takeover — so a proven-failed result's
    // "Review and try again" returns to the detail with the
    // typed recipient intact (the detail content below is
    // disposed while the result renders; its own remember
    // would die with it).
    val nftRecipientState = remember { mutableStateOf("") }
    val accountAddress by vm.address.collectAsState()
    val haptics = rememberHapticPerformer()
    // W2C2: the allowlist mode applies to NFT transfer
    // recipients (the same SendService pipeline, §7). Trust
    // sources are the live flows; the chain's history loads for
    // the confirmed-OUT corpus.
    val contacts by vm.contacts.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val history by vm.history.collectAsState()
    val allowlistOn = vm.services().prefs.getBoolean(DefenseSettings.KEY_ALLOWLIST, false)
    var allowlistEditorAddress by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(chain) {
        if (chain.chainId !=
            com.bawa.wallet.nft.NftService.SOLANA_CHAIN_ID
        ) {
            vm.loadHistory(chain)
        }
    }
    val allowlistVerdictFor: (String) -> AllowlistPolicy.Verdict = { recipient ->
        AllowlistPolicy.evaluate(
            recipient = recipient,
            chainId = chain.chainId,
            contacts = contacts.flatMap { contact ->
                contact.addresses.map {
                    AllowlistPolicy.ContactTrust(it.address, it.chainId)
                }
            },
            ownAccounts = accounts.map { it.address },
            confirmedOut = history
                .filter { it.direction == Direction.OUT && !it.pending }
                .mapNotNull { it.counterparty }
                .toSet(),
        )
    }
    // G4: a broadcast transfer replaces the detail with the
    // shared result screen; Done returns to the detail.
    val done = transfer as? WalletViewModel.NftTransferState.Done
    if (done != null) {
        LaunchedEffect(done.txHash) { haptics.perform(Haptics.Action.BROADCAST) }
        TxResultScreen(
            vm = vm,
            chain = chain,
            hash = done.txHash,
            amountLabel = stringResource(R.string.collectibles_collectible_label),
            amountText = item.displayName,
            recipientLabel = stringResource(R.string.collectibles_recipient_label),
            recipientText = done.recipient,
            feeText = null,
            expectedTo = done.expectedTo,
            expectedValue = java.math.BigInteger.ZERO,
            expectedDataHex = done.expectedDataHex,
            startedAtMillis = done.startedAtMillis,
            onDone = { vm.resetNftTransfer() },
            // GP-B (§3.12): the proven-failed retry returns to
            // the detail with the draft recipient preserved
            // (recipientState below, held above this takeover);
            // the transfer re-runs its preflight and prepares
            // fresh — no signed payload is reused.
            onRetry = { vm.resetNftTransfer() },
            onConfirmed = { vm.refreshNfts() },
            // W2C1 (Q4): NFT transfers are in replacement scope.
            allowReplacement = true,
        )
        return
    }
    // W2C2: the gate block's Add to contacts, hosted here so
    // the transfer continues in place after the save.
    allowlistEditorAddress?.let { address ->
        ContactEditorContent(
            initial = null,
            initialAddress = address,
            onSave = { name, note, addresses ->
                vm.saveContact(null, name, note, addresses)
                allowlistEditorAddress = null
            },
            onDelete = null,
            onBack = { allowlistEditorAddress = null },
        )
        return
    }
    NftDetailContent(
        item = item,
        chain = chain,
        transferState = transfer,
        onTransfer = { to, amount -> vm.transferNft(chain, item, to, amount) },
        onBack = {
            vm.resetNftTransfer()
            onBack()
        },
        ownerAddress = if (chain.chainId ==
            com.bawa.wallet.nft.NftService.SOLANA_CHAIN_ID
        ) {
            vm.nftSolanaAddress()
        } else {
            accountAddress
        },
        allowlistOn = allowlistOn,
        allowlistVerdictFor = allowlistVerdictFor,
        onAllowlistAddContact = { address -> allowlistEditorAddress = address },
        // S6-2: the device-trust signing banner.
        deviceTrustBanner = com.bawa.wallet.ui.DeviceTrustPolicy.signingBannerText(deviceTrustState),
        deviceTrustBlocked = deviceTrustState.verdict == com.bawa.wallet.ui.DeviceTrustVerdict.BLOCK_SIGNING,
        // GP-B: the hoisted transfer draft (see the state
        // held at this screen's head).
        recipientState = nftRecipientState,
        watchName = watching?.name,
    )
}

/**
 * One collectible card in the unified gallery.
 * RETEST10H VA-29: art square on top, title BELOW it (full
 * card width) — the chain badge sits in the art's
 * lower-left corner and can never cover or truncate the
 * title. Connect3h visual B2: the hide menu has a
 * visible ⋮ disc over the art (top-end) as well as
 * long-press — VA-13's long-press-only menu was an
 * invisible affordance. RETEST10H VA-28: a
 * missing/unsupported/failed image falls back to the
 * collection initial + name on the gradient — never a
 * "Couldn't load" pill as the card's content. SA-20: all
 * tile state is keyed by [nftTileKey].
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun NftTile(
    item: NftItem,
    modifier: Modifier = Modifier,
    onHideItem: (NftItem) -> Unit = {},
    onHideContract: (NftItem) -> Unit = {},
    onClick: () -> Unit,
) {
    val tileKey = nftTileKey(item)
    val mediaState = NftMediaPolicy.classify(item)
    var loadFailed by remember(tileKey, item.imageUrl) { mutableStateOf(false) }
    var imageLoaded by remember(tileKey, item.imageUrl) { mutableStateOf(false) }
    var menuOpen by remember(tileKey) { mutableStateOf(false) }
    val chainName = Chain.byIdOrNull(item.chainId)?.name
        ?: if (item.chainId ==
            com.bawa.wallet.nft.NftService.SOLANA_CHAIN_ID
        ) {
            "Solana"
        } else {
            stringResource(R.string.collectibles_this_chain)
        }
    // Anatomy integration (VH-332/712): reserve ALL THREE
    // title lines so every name box is the same height
    // (was 32/38.1/40dp uneven). maxLines stays 3 and the
    // fitted budget stays 60 chars — uniformity is bought
    // with reserve, never by cutting a name shorter.
    val titleMinHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
        MaterialTheme.typography.titleSmall.lineHeight.toDp() * 3
    }
    val collectionLineHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
        MaterialTheme.typography.bodySmall.lineHeight.toDp()
    }
    // The WHOLE card is the tap target — art and title alike
    // (U10: a title tap was a no-op when combinedClickable
    // sat on the art Box only, below which the title lives).
    // Long-press anywhere opens the hide menu, and the
    // visible ⋮ disc over the art opens the same menu;
    // onLongClickLabel keeps it a named a11y action.
    Column(
        modifier = modifier
            .testTag(nftOverflowTag(item))
            // Batch 8 a11y: one TalkBack stop per tile
            // (name + chain badge merged), announced as
            // a button; the long-press menu stays a
            // named action.
            // Wave31: tile ripple clipped to panel
            // radius + paired onSurface ink.
            .clip(MaterialTheme.shapes.large)
            .combinedClickable(
                interactionSource = null,
                indication = androidx.compose.material3.ripple(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                onClick = onClick,
                onLongClickLabel = stringResource(R.string.collectibles_options_for, item.displayName),
                onLongClick = { menuOpen = true },
                role = Role.Button,
            )
            .semantics(mergeDescendants = true) {},
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                .clip(MaterialTheme.shapes.large)
                // C1: neutral placeholder ground — no random
                // gradient art behind a missing/failed image;
                // loaded artwork covers it.
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            // Wave30: Box ground content ink explicit.
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides com.bawa.wallet.ui.theme.OverlayColors.OnImage,
            ) {
            if (!imageLoaded || loadFailed) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(Spacing.md),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        NftMediaPolicy.fallbackInitial(item),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                }
            }
            if (mediaState in
                setOf(NftMediaState.REMOTE, NftMediaState.DATA_IMAGE)
            ) {
                NftArtwork(
                    item = item, maxSizePx = 512,
                    contentScale = ContentScale.Crop,
                    onLoaded = { imageLoaded = true; loadFailed = false },
                    onFailed = { loadFailed = true },
                    modifier = Modifier.matchParentSize(),
                )
            }
            if (NftMediaPolicy.hasVideoBadge(item) && !loadFailed) {
                Surface(
                    color = com.bawa.wallet.ui.theme.OverlayColors.ImageScrim.copy(alpha = AlphaTokens.ImageScrim),
                    // Wave29: scrim badge surface content ink explicit.
                    contentColor = com.bawa.wallet.ui.theme.OverlayColors.OnImage,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.align(Alignment.TopStart).padding(Spacing.sm)
                        .heightIn(min = SizeTokens.IconGlyph),
                ) {
                    Text(
                        stringResource(R.string.collectibles_video),
                        // VA-29 floor, raised wave17.
                        // Wave17: video badge labelLarge.
                        style = MaterialTheme.typography.labelLarge,
                        color = com.bawa.wallet.ui.theme.OverlayColors.OnImage,
                        modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                    )
                }
            }
            // Visible ⋮ disc (48dp target, 32dp scrim disc)
            // anchoring the hide menu at the art's top-end.
            Box(modifier = Modifier.align(Alignment.TopEnd)) {
                Box(
                    modifier = Modifier
                        .padding(Spacing.xs)
                        .size(SizeTokens.TouchTarget)
                        .clip(CircleShape)
                        // Wave30: ripple paired OnImage ink
                        // on the scrim disc (was ambient).
                        .clickable(
                            interactionSource = null,
                            indication = androidx.compose.material3.ripple(
                                color = com.bawa.wallet.ui.theme
                                    .OverlayColors.OnImage,
                            ),
                            role = Role.Button,
                        ) { menuOpen = true }
                        // Wave33: options disc one TalkBack
                        // node (glyph label merged in).
                        .semantics(mergeDescendants = true) {}
                        .testTag("nft-tile-options-$tileKey"),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = com.bawa.wallet.ui.theme.OverlayColors.ImageScrim
                            .copy(alpha = AlphaTokens.ImageScrim),
                        // Wave29: options disc surface content ink explicit.
                        contentColor = com.bawa.wallet.ui.theme.OverlayColors.OnImage,
                        modifier = Modifier.size(SizeTokens.DiscSmall),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                AppIcons.MoreVertOutline,
                                contentDescription = stringResource(
                                    R.string.collectibles_options_for, item.displayName,
                                ),
                                tint = com.bawa.wallet.ui.theme.OverlayColors.OnImage,
                                modifier = Modifier.size(SizeTokens.GlyphSmall),
                            )
                        }
                    }
                }
                HouseMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    HouseMenuItem(
                        text = { Text(stringResource(R.string.collectibles_hide_this_item), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }, // Wave24: menu verb bodyMedium full ink.
                        leadingIcon = {
                            Icon(
                                AppIcons.EyeOffOutline,
                                contentDescription = null,
                                // Wave27: menu glyph explicit
                                // full ink.
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(SizeTokens.GlyphSmall),
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onHideItem(item)
                        },
                        modifier = Modifier.testTag("nft-hide-item"),
                    
            /* Wave26: menu full ink */ strongColors = true,
)
                    HouseMenuItem(
                        text = { Text(stringResource(R.string.collectibles_hide_collection_here), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }, // Wave24: menu verb bodyMedium full ink.
                        leadingIcon = {
                            Icon(
                                AppIcons.EyeOffOutline,
                                contentDescription = null,
                                // Wave27: menu glyph explicit
                                // full ink.
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(SizeTokens.GlyphSmall),
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onHideContract(item)
                        },
                        modifier = Modifier.testTag("nft-hide-contract"),
                    
            /* Wave26: menu full ink */ strongColors = true,
)
                }
            }
            // Chain badge, lower-left corner of the ART — the
            // unified gallery's only chain marker, clear of
            // the title below by construction.
            val badgeLogo = ChainIcons.logoFor(item.chainId)
            val badgeBrand = if (badgeLogo == null) {
                BrandIcons.markFor(item.chainId)
            } else {
                null
            }
            if (badgeLogo != null || badgeBrand != null) {
                val logo = badgeLogo
                Surface(
                    shape = CircleShape,
                    // VA-29: surfaceVariant disc, not white —
                    // the white disc was the brightest element
                    // on dark art. Border keeps the disc
                    // defined on light art / dark logos.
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
                        .testTag("nft-chain-badge-$tileKey"),
                ) {
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(
                            if (logo != null) {
                                chainResource(logo)
                            } else {
                                brandResource(badgeBrand!!)
                            },
                        ),
                        contentDescription = chainName,
                        modifier = Modifier.padding(Spacing.xs).clip(CircleShape),
                    )
                }
            }
            }
        }
        // Title below the art: full width, one line reserved,
        // two allowed so long names are not cut to one line
        // by the badge or the card edge.
        Text(
            com.bawa.wallet.ui.NftTileText.fitted(item.displayName),
            // Wave27: tile identity steps down at
            // large font so the 2-line tile cap holds
            // whole names (Learn headline species).
            style = MaterialTheme.typography.titleSmall, // REDO C6 fitted 15sp
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = titleMinHeight)
                .padding(top = Spacing.sm),
        )
        // Mega NFT polish: collection under the name,
        // marketplace anatomy (muted, one line). Anatomy
        // integration: the slot is reserved even when the
        // collection line is suppressed, so tiles in a row
        // end at the same height.
        Box(
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = collectionLineHeight),
        ) {
            com.bawa.wallet.ui.NftTileText.collectionLine(
                item.displayName, item.collectionName)?.let { collection ->
                Text(
                    collection,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().testTag("nft-tile-collection-$tileKey"),
                )
            }
        }
    }
}

/** G20 ERC-721 preflight outcomes (GPT-05 §1.3). */
sealed interface NftPreflight {
    data object Idle : NftPreflight
    data object Checking : NftPreflight
    data class Blocked(
        val reasonRes: Int,
        val reasonArgs: List<Any?> = emptyList(),
    ) : NftPreflight
    data object Unavailable : NftPreflight
    data class Ready(val feeText: String) : NftPreflight
}

private const val ZERO_ADDRESS = "0x0000000000000000000000000000000000000000"

/**
 * The preflight itself: ownerOf re-read, the exact
 * safeTransferFrom simulated from the sending account, then a
 * gas estimate priced through FeeOracle. Fail-closed: an RPC
 * failure is [NftPreflight.Unavailable] (sending stays
 * disabled), a simulation failure after a successful ownerOf
 * read is a known revert — Blocked. SendService re-simulates
 * at execute time regardless; this check exists so the review
 * is honest, not as the only gate.
 *
 * Selector note: ownerOf is 0x6352211e (the G20 task brief's
 * 0x6352211c is a typo — B26TransferTest's working fork code
 * uses 0x6352211e, and that is the ERC-721 selector).
 */
suspend fun runNftPreflight(
    rpc: RpcClient,
    chain: Chain,
    item: NftItem,
    owner: String?,
    recipientRaw: String,
    // BUGFIX B2 (CORE-315): copies to send (ERC-1155 only).
    amount: BigInteger = BigInteger.ONE,
): NftPreflight {
    val recipient = recipientRaw.trim()
    if (!AddressValidation.isValidEvmAddress(recipient)) {
        return NftPreflight.Blocked(R.string.collectibles_preflight_valid_recipient)
    }
    if (recipient.equals(ZERO_ADDRESS, ignoreCase = true)) {
        return NftPreflight.Blocked(R.string.collectibles_preflight_zero_address)
    }
    val account = owner?.takeIf { it.isNotBlank() } ?: return NftPreflight.Unavailable
    val tokenId = try {
        BigInteger(item.tokenId)
    } catch (e: NumberFormatException) {
        return NftPreflight.Blocked(R.string.collectibles_preflight_would_fail)
    }
    if (!item.isSendable) {
        // tokenType is chain data (e.g. ERC-721); a null
        // arg renders the localised fallback words.
        return NftPreflight.Blocked(
            R.string.collectibles_sending_type_unsupported,
            listOf(item.tokenType),
        )
    }
    if (item.isErc1155) {
        // BUGFIX B2: re-read the held copies on-chain; the
        // gallery's amount is indexer data and is never the
        // authority for what can be sent.
        if (amount.signum() <= 0) {
            return NftPreflight.Blocked(R.string.collectibles_preflight_enter_copies)
        }
        val balanceHex = try {
            rpc.ethCall(
                item.contract,
                Hex.bytesToHex(NftTransfer.balanceOf1155Data(account, item.tokenId)),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return NftPreflight.Unavailable
        }
        val held = runCatching {
            BigInteger(balanceHex.removePrefix("0x").ifEmpty { "0" }, 16)
        }.getOrNull() ?: return NftPreflight.Unavailable
        if (held.signum() == 0) {
            return NftPreflight.Blocked(R.string.collectibles_preflight_no_longer_held)
        }
        if (amount > held) {
            return NftPreflight.Blocked(
                if (held == BigInteger.ONE) {
                    R.string.collectibles_you_hold_copy_cant_send
                } else {
                    R.string.collectibles_you_hold_copies_cant_send
                },
                listOf(held.toString(), amount.toString()),
            )
        }
    } else {
        val ownerHex = try {
            rpc.ethCall(item.contract, "0x6352211e" + Hex.uintWord(tokenId))
        } catch (e: CancellationException) {
            // JOB5-WAVE2H (F-05): cancellation is the lifecycle
            // signal, not an unavailable preflight.
            throw e
        } catch (e: Exception) {
            return NftPreflight.Unavailable
        }
        val onChainOwner = "0x" + ownerHex.takeLast(40)
        if (!onChainOwner.equals(account, ignoreCase = true)) {
            return NftPreflight.Blocked(R.string.collectibles_preflight_no_longer_held)
        }
    }
    val data = try {
        NftTransfer.transferData(item, account, recipient, amount)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        return NftPreflight.Blocked(R.string.collectibles_preflight_would_fail)
    }
    val dataHex = Hex.bytesToHex(data)
    try {
        rpc.ethCall(item.contract, dataHex, from = account)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        return NftPreflight.Blocked(R.string.collectibles_preflight_would_fail)
    }
    return try {
        val gas = rpc.estimateGas(account, item.contract, BigInteger.ZERO, dataHex)
        val quote = FeeOracle.quote(rpc, FeeTier.NORMAL)
        val feeWei = gas * quote.maxFeePerGas
        NftPreflight.Ready(formatTokenAmount(feeWei, chain.nativeDecimals, chain.nativeSymbol))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        NftPreflight.Unavailable
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun NftDetailContent(
    item: NftItem,
    chain: Chain,
    transferState: WalletViewModel.NftTransferState,
    // BUGFIX B2: recipient + copies (copies is 1 for ERC-721).
    onTransfer: (String, BigInteger) -> Unit,
    onBack: () -> Unit,
    // G20: defaulted so B26 fixture call sites compile unchanged.
    ownerAddress: String? = null,
    // G20: injectable for harness tests; production builds the
    // chain's client directly (the SendScreen probe precedent).
    preflightRpc: RpcClient? = null,
    // W2C2: the allowlist gate for the transfer recipient —
    // defaulted off/silent so B26/G20 fixture call sites
    // compile and behave exactly as before.
    allowlistOn: Boolean = false,
    allowlistVerdictFor: (String) -> AllowlistPolicy.Verdict =
        { AllowlistPolicy.Verdict.TRUSTED },
    onAllowlistAddContact: (String) -> Unit = {},
    // S6-2: defaulted so B26/G20 fixture call sites compile
    // unchanged — the device-trust signing banner; null = OK.
    deviceTrustBanner: String? = null,
    deviceTrustBlocked: Boolean = false,
    // GP-B: the hoisted transfer draft. Defaulted null —
    // fixture call sites keep their own local state and
    // behave exactly as before; the production host passes
    // its holder so the draft survives the result round-trip.
    recipientState: androidx.compose.runtime.MutableState<String>? = null,
    // NFT-TOUR D1: non-null = watch-only session; the send
    // section is replaced by the shared view-only notice
    // (the Approvals gate). Defaulted so fixture call sites
    // compile unchanged. The VM funnel still refuses too.
    watchName: String? = null,
) {
    val context = LocalContext.current
    val openExplorer = com.bawa.wallet.ui.rememberExplorerOpener()
    val scope = rememberCoroutineScope()
    val haptics = rememberHapticPerformer()
    // GP-B: the draft recipient — the host's hoisted holder
    // when one is passed, a local remember otherwise. Every
    // read and write below goes through this one delegate.
    val localRecipientState = remember { mutableStateOf("") }
    var recipient by (recipientState ?: localRecipientState)
    // W2C2: the per-send acknowledgement, bound to the draft.
    var ackAllowlist by remember(recipient) { mutableStateOf(false) }
    // BUGFIX B2: copies to send (ERC-1155 only), default 1.
    var copiesText by remember(item.contract, item.tokenId, chain.chainId) {
        mutableStateOf("1")
    }
    val copies = copiesText.trim().toBigIntegerOrNull()
    var preflight by remember(item.contract, item.tokenId, chain.chainId) {
        mutableStateOf<NftPreflight>(NftPreflight.Idle)
    }
    val mediaState = NftMediaPolicy.classify(item)
    var detailLoadFailed by remember(nftTileKey(item), item.imageUrl) { mutableStateOf(false) }
    var detailImageLoaded by remember(nftTileKey(item), item.imageUrl) { mutableStateOf(false) }
    // DS-7 (S15): the media zoom — Magic UI's Lens
    // translated as the direct pinch (magicui-CATALOGUE
    // §B, via the mapping): pinch scales the media, a drag
    // pans it while zoomed, and NftZoomPolicy owns the
    // bounds (never below the fitted size, never panned
    // past its own overshoot — so returning to 1× is the
    // shipped framing by construction). State resets per
    // collectible. While zoomed, the page's scroll stands
    // down so a pan is never a scroll; at rest the media
    // area gives its drags to the zoom detector (the
    // standard trade for in-place media zoom — the page
    // still scrolls from every other surface, and every
    // fact and the transfer form below are untouched).
    var zoomScale by remember(item.contract, item.tokenId, chain.chainId) {
        mutableFloatStateOf(com.bawa.wallet.ui.NftZoomPolicy.MIN_SCALE)
    }
    var zoomOffsetX by remember(item.contract, item.tokenId, chain.chainId) {
        mutableFloatStateOf(0f)
    }
    var zoomOffsetY by remember(item.contract, item.tokenId, chain.chainId) {
        mutableFloatStateOf(0f)
    }
    val detailScroll = rememberScrollState()
    // Step 3: Send pinned in thumb reach — it scrolls to
    // the transfer form (same gates below, unchanged)
    // and hides once the form itself is reached.
    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .verticalScroll(
                detailScroll,
                enabled = zoomScale <= com.bawa.wallet.ui.NftZoomPolicy.MIN_SCALE,
            ),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        // B3 (§18): name in the top bar, hero directly under
        // it — identity before provenance facts.
        HouseTopBar(title = item.displayName, onBack = onBack)
        // RETEST10H VA-30: the device-trust signing warning
        // lives with the Send section it gates (below), not
        // dominating the screen above the art.
        Box(
            // D2: no-image placeholder takes the hero-tile
            // 16/10 shape, not a full square slab pushing
            // provenance + transfer below the fold; loaded
            // artwork keeps the square.
            modifier = Modifier.fillMaxWidth()
                .aspectRatio(if (mediaState in setOf(NftMediaState.REMOTE, NftMediaState.DATA_IMAGE)) 1f else 16f / 10f)
                .clip(MaterialTheme.shapes.large)
                // Step 4 round 2: same solid fallback as tile.
                .background(
                    Brush.linearGradient(
                        listOf(
                            com.bawa.wallet.ui.theme.AllocationColors.Palette[
                                ((item.collectionName.hashCode() % 7) + 7) % 7
                            ],
                            com.bawa.wallet.ui.theme.BrandColors.HeroEnd,
                        ),
                    ),
                )
                .then(
                    if (mediaState in setOf(
                            NftMediaState.REMOTE, NftMediaState.DATA_IMAGE,
                        )
                    ) {
                        Modifier.pointerInput(
                            item.contract,
                            item.tokenId,
                            chain.chainId,
                        ) {
                            detectTransformGestures { _, pan, gestureZoom, _ ->
                                val newScale =
                                    com.bawa.wallet.ui.NftZoomPolicy
                                        .clampScale(zoomScale * gestureZoom)
                                zoomScale = newScale
                                zoomOffsetX =
                                    com.bawa.wallet.ui.NftZoomPolicy
                                        .clampOffset(
                                            zoomOffsetX + pan.x,
                                            size.width.toFloat(),
                                            newScale,
                                        )
                                zoomOffsetY =
                                    com.bawa.wallet.ui.NftZoomPolicy
                                        .clampOffset(
                                            zoomOffsetY + pan.y,
                                            size.height.toFloat(),
                                            newScale,
                                        )
                            }
                        }
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            // Wave30: Box ground content ink explicit.
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides com.bawa.wallet.ui.theme.OverlayColors.OnImage,
            ) {
            // The zoomed layer: the placeholder and the image
            // scale together inside the frame's clip; the
            // video badge below stays chrome, outside the
            // layer, exactly where it shipped.
            Box(
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = zoomScale
                    scaleY = zoomScale
                    translationX = zoomOffsetX
                    translationY = zoomOffsetY
                },
                contentAlignment = Alignment.Center,
            ) {
                if (!detailImageLoaded || detailLoadFailed) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // VA-28: collection initial + name, never
                    // a "Couldn't load" pill as the content.
                    Text(
                        NftMediaPolicy.fallbackInitial(item),
                        style = MaterialTheme.typography.headlineLarge,
                        color = com.bawa.wallet.ui.theme.OverlayColors.OnImage,
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    Text(
                        NftMediaPolicy.fallbackLabel(item),
                        style = MaterialTheme.typography.bodyMedium,
                        color = com.bawa.wallet.ui.theme.OverlayColors.OnImage,
                        // Wave21: fallback identity uncapped.
                        maxLines = Int.MAX_VALUE,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(horizontal = Spacing.md),
                    )
                }
                }
                if (mediaState in
                    setOf(NftMediaState.REMOTE, NftMediaState.DATA_IMAGE)
                ) {
                    NftArtwork(
                        item = item, maxSizePx = 2048,
                        contentScale = ContentScale.Fit,
                        onLoaded = {
                            detailImageLoaded = true
                            detailLoadFailed = false
                        },
                        onFailed = { detailLoadFailed = true },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            if (NftMediaPolicy.hasVideoBadge(item) && !detailLoadFailed) {
                Surface(
                    color = com.bawa.wallet.ui.theme.OverlayColors.ImageScrim.copy(alpha = AlphaTokens.ImageScrim),
                    // Wave29: scrim badge surface content ink explicit.
                    contentColor = com.bawa.wallet.ui.theme.OverlayColors.OnImage,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.align(Alignment.TopStart).padding(Spacing.sm).heightIn(min = SizeTokens.IconGlyph),
                ) {
                    Text(stringResource(R.string.collectibles_video),
                        // VA-29: as the tile badge.
                        // Wave17: video badge labelLarge.
                        style = MaterialTheme.typography.labelLarge,
                        color = com.bawa.wallet.ui.theme.OverlayColors.OnImage,
                        modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                    )
                }
            }
            }
        }
        if (zoomScale > com.bawa.wallet.ui.NftZoomPolicy.MIN_SCALE) {
            HouseTextButton(
                label = stringResource(R.string.collectibles_reset_zoom),
                testTag = "nft-reset-zoom",
                onClick = {
                    zoomScale = com.bawa.wallet.ui.NftZoomPolicy.MIN_SCALE
                    zoomOffsetX = 0f
                    zoomOffsetY = 0f
                },
            )
        }
        // BH-215: the name lives once, in the top bar —
        // the hero repeat under the art is gone; only a
        // distinct collection line remains.
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            item.collectionName?.takeIf {
                it.isNotBlank() && !item.displayName.contains(it)
            }?.let { collection ->
                Text(
                    collection,
                    style = MaterialTheme.typography.bodyMedium,
                    // Wave15: collection identity full ink.
                    color = MaterialTheme.colorScheme.onSurface,
                    // Wave19: detail collection name gets
                    // uncapped identity wrap (tile keeps
                    // 2-line grid anatomy).
                    maxLines = Int.MAX_VALUE,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
        HouseChipRow {
            HouseStatusPill(text = chain.name, tone = ChipTone.NEUTRAL, wrapLabel = true)
            item.tokenType?.let {
                HouseStatusPill(text = it, tone = ChipTone.NEUTRAL, wrapLabel = true)
            }
            com.bawa.wallet.ui.SectionStatesPolicy.copiesLine(item.amount)?.let {
                HouseStatusPill(text = it, tone = ChipTone.NEUTRAL, wrapLabel = true)
            }
        }
        // BH-215: a non-sendable collectible says so on
        // the first screen, not only at the scroll's end.
        if (!item.isSendable && watchName == null) {
            Text(
                stringResource(
                    R.string.collectibles_sending_type_unsupported_version,
                    item.tokenType ?: stringResource(R.string.collectibles_this_type_of),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("nft-send-unsupported"),
            )
        }
        // G20 provenance (GPT-05 §1.4): chain → contract → full
        // token ID → standard → owner, under one label.
        // B3: facts grouped in one card.
        HouseSectionLabel(stringResource(R.string.collectibles_provenance))
        HouseGroupCard {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(stringResource(R.string.collectibles_contract),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        AddressBlock(address = item.contract, testTag = "nft-contract-address")
        HouseInfoRow(stringResource(R.string.collectibles_token_id), item.tokenId, valueMono = true, reflow = true)
        if (ownerAddress != null) {
            Text(stringResource(R.string.collectibles_owner),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            AddressBlock(address = ownerAddress, testTag = "nft-owner-address")
            Text(
                if (preflight is NftPreflight.Ready) {
                    stringResource(R.string.collectibles_owner_verified)
                } else {
                    stringResource(R.string.collectibles_held_by_account)
                },
                style = MaterialTheme.typography.bodyMedium,
                // Wave12: owner-verified disclosure in
                // full ink, not grey metadata.
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        }
        }
        item.description?.takeIf { it.isNotBlank() }?.let {
            // Wave23: description explicit full ink.
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (item.attributes.isNotEmpty()) {
            HouseSectionLabel(stringResource(R.string.collectibles_attributes))
            // Makeover IV B3 (§18): traits as chips — scan
            // the set at a glance, same trait/value facts.
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                item.attributes.forEach { attr ->
                    HouseStatusPill(
                        text = "${attr.traitType}: ${attr.value}",
                        tone = ChipTone.NEUTRAL,
                        wrapLabel = true,
                    )
                }
            }
        }
        HouseSecondaryButton(
            label = stringResource(R.string.collectibles_view_on_block_explorer),
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val url = if (chain.chainId ==
                    com.bawa.wallet.nft.NftService.SOLANA_CHAIN_ID
                ) {
                    "${chain.explorerBase}/token/${item.contract}"
                } else {
                    "${chain.explorerBase}/token/${item.contract}/instance/" +
                        Uri.encode(item.tokenId)
                }
                openExplorer(url)
            },
        )

        if (watchName != null) {
            WatchOnlyNoticeContent(watchName)
        } else if (item.isSendable) {
            HouseSectionLabel(stringResource(R.string.collectibles_send_this_collectible))
            // VA-30: signing warning where signing happens.
            if (deviceTrustBanner != null) {
                DeviceTrustBanner(deviceTrustBanner, deviceTrustBlocked)
            }
            HouseBanner(
                text = stringResource(R.string.collectibles_transfer_pipeline_banner),
                tone = HouseBannerTone.CAUTION,
            )
            HouseField(
                value = recipient,
                onValueChange = {
                    recipient = it
                    // A new recipient invalidates any earlier
                    // preflight — the review never outlives its
                    // inputs.
                    preflight = NftPreflight.Idle
                },
                label = stringResource(R.string.collectibles_recipient_address),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("nft-transfer-to"),
            )
            if (item.isErc1155) {
                item.amount?.takeIf { it.isNotBlank() }?.let { held ->
                    Text(
                        if (held == "1") {
                            stringResource(R.string.collectibles_you_hold_copy, held)
                        } else {
                            stringResource(R.string.collectibles_you_hold_copies, held)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                HouseField(
                    value = copiesText,
                    onValueChange = {
                        copiesText = it.filter { c -> c.isDigit() }
                        preflight = NftPreflight.Idle
                    },
                    label = stringResource(R.string.collectibles_copies_to_send),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("nft-transfer-copies"),
                )
            }
            HouseSecondaryButton(
                label = stringResource(R.string.collectibles_review_transfer),
                blockerLabel = stringResource(R.string.collectibles_enter_recipient),
                enabled = recipient.isNotBlank() &&
                    preflight !is NftPreflight.Checking &&
                    transferState !is WalletViewModel.NftTransferState.Working,
                working = preflight is NftPreflight.Checking,
                modifier = Modifier.fillMaxWidth(),
                testTag = "nft-transfer-review",
                onClick = {
                    preflight = NftPreflight.Checking
                    val checkedRecipient = recipient
                    val checkedCopies = copiesText
                    scope.launch {
                        val result = runNftPreflight(
                            rpc = preflightRpc ?: RpcClient(chain),
                            chain = chain,
                            item = item,
                            owner = ownerAddress,
                            recipientRaw = recipient,
                            amount = copies ?: BigInteger.ZERO,
                        )
                        // Race guard: edits during Checking
                        // invalidate the result for old inputs.
                        if (recipient == checkedRecipient &&
                            copiesText == checkedCopies
                        ) {
                            preflight = result
                        }
                    }
                },
            )
            // W2C2: the allowlist verdict for the current
            // recipient, recomputed live — a contact save from
            // the gate block clears the gate in place.
            val trimmedRecipient = recipient.trim()
            val allowlistVerdict = if (
                AddressValidation.isValidEvmAddress(trimmedRecipient)
            ) {
                allowlistVerdictFor(trimmedRecipient)
            } else {
                AllowlistPolicy.Verdict.TRUSTED
            }
            val allowlistFires = AllowlistPolicy.gateFires(allowlistOn, allowlistVerdict)
            when (val pf = preflight) {
                is NftPreflight.Blocked -> HouseBanner(
                    text = context.getString(
                        pf.reasonRes,
                        *pf.reasonArgs.map { arg ->
                            arg ?: context.getString(R.string.collectibles_this_type_of)
                        }.toTypedArray(),
                    ),
                    tone = HouseBannerTone.DANGER,
                    testTag = "nft-preflight-blocked",
                )
                NftPreflight.Unavailable -> HouseBanner(
                    text = stringResource(R.string.collectibles_couldn_t_run_the_pre_transfer_check_try_again),
                    tone = HouseBannerTone.DANGER,
                    testTag = "nft-preflight-unavailable",
                )
                is NftPreflight.Ready -> {
                    HouseSectionLabel(stringResource(R.string.collectibles_review))
                    HouseGroupCard {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text(stringResource(R.string.collectibles_from),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    AddressBlock(address = ownerAddress ?: "", testTag = "nft-review-from")
                    Text(stringResource(R.string.collectibles_to),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    AddressBlock(address = recipient.trim(), testTag = "nft-review-to")
                    HouseInfoRow(stringResource(R.string.collectibles_network), chain.name, /* Wave26: fitted whole */ reflow = true)
                    if (item.isErc1155) {
                        HouseInfoRow(stringResource(R.string.collectibles_copies), copies?.toString() ?: "—", valueMono = true, /* Wave26: fitted whole */ reflow = true)
                    }
                    // MK-4: the fee figure takes the mono role,
                    // like the send review's fee rows (MK-1).
                    HouseInfoRow(stringResource(R.string.collectibles_estimated_network_fee), pf.feeText, valueMono = true, /* Wave26: fitted whole */ reflow = true)
                    Text(
                        stringResource(R.string.collectibles_stays_on_chain, chain.name),
                        style = MaterialTheme.typography.bodyMedium,
                        // Wave24: network-safety line explicit full ink.
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    // W2C2: the gate block joins the Ready
                    // review; the transfer's one enablement
                    // value below includes its acknowledgement.
                    }
                    }
                    if (allowlistFires) {
                        AllowlistGateBlock(
                            verdict = allowlistVerdict,
                            chainName = chain.name,
                            enteredName = null,
                            ack = ackAllowlist,
                            onAck = { ackAllowlist = it },
                            onAddToContacts = {
                                onAllowlistAddContact(trimmedRecipient)
                            },
                        )
                    }
                }
                else -> Unit
            }
            when (transferState) {
                is WalletViewModel.NftTransferState.Working ->
                    Text(stringResource(R.string.collectibles_preparing_and_sending), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) // Wave24: status explicit full ink.
                // G4: Done is rendered by NftDetailScreen as the
                // shared result screen — never as a bare "Sent."
                // line here again.
                is WalletViewModel.NftTransferState.Done -> Unit
                is WalletViewModel.NftTransferState.Failed -> HouseBanner(
                    text = transferState.reason,
                    tone = HouseBannerTone.DANGER,
                )
                WalletViewModel.NftTransferState.Idle -> Unit
            }
            // VU6: one enablement source + one action for the
            // tap CTA and the swipe track. W2C2: the allowlist
            // acknowledgement joins that one value.
            val transferEnabled = preflight is NftPreflight.Ready &&
                transferState !is WalletViewModel.NftTransferState.Working &&
                (!allowlistFires || ackAllowlist)
            // G20 fail-closed: the final send exists only
            // behind a Ready preflight for the current
            // recipient. B3: blocker names the missing step.
            HousePrimaryButton(
                label = stringResource(R.string.collectibles_send_nft),
                blockerLabel = when {
                    allowlistFires && !ackAllowlist ->
                        stringResource(R.string.collectibles_tick_to_continue)
                    else -> stringResource(R.string.collectibles_review_first)
                },
                enabled = transferEnabled,
                working = transferState is WalletViewModel.NftTransferState.Working,
                testTag = "nft-transfer-confirm",
                onClick = { onTransfer(recipient, copies ?: BigInteger.ONE) },
            )
            SwipeToConfirm(
                label = if (transferState is WalletViewModel.NftTransferState.Working) {
                    stringResource(R.string.collectibles_sending)
                } else {
                    stringResource(R.string.collectibles_swipe_to_send_nft)
                },
                armed = transferEnabled,
                onDragStart = { haptics.perform(Haptics.Action.CONFIRM_PRESS) },
                onConfirm = { onTransfer(recipient, copies ?: BigInteger.ONE) },
                testTagPrefix = "nft-swipe-confirm",
            )
        } else {
            // BH-215: unsupported line already stated up top.
            Unit
        }
        Spacer(Modifier.height(Spacing.sm))
        // RETEST10H VA-30: bottom padding equals the pinned
        // Send CTA's full height (button + its vertical
        // padding), so the CTA can never overlay the
        // provenance/transfer content at full scroll. No CTA
        // pins for a view-only item, so no dead space there.
        if (item.isSendable && watchName == null) {
            Spacer(Modifier.height(SizeTokens.ButtonHeight + Spacing.lg * 2))
        }
    }
    if (item.isSendable && watchName == null && detailScroll.canScrollForward) {
        HousePrimaryButton(
            label = stringResource(R.string.collectibles_send_label),
            testTag = "nft-send-jump",
            modifier = Modifier.align(Alignment.BottomCenter)
                .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
            onClick = {
                scope.launch {
                    detailScroll.animateScrollTo(detailScroll.maxValue)
                }
            },
        )
    }
    }
}

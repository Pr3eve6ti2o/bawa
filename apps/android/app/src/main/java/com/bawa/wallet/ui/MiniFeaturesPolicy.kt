package com.bawa.wallet.ui

/**
 * C2 (Bawa, 20 Dec 2026): "Additional features" returns
 * ONLY as the Mini features sub-section holding four named
 * on/off switches — Send to many, News, Positions, NFTs.
 * Every other extra removed on 15 Dec stays removed.
 *
 * Defaults are ON for all four: an absent pref is the shipped
 * behaviour, so upgrading changes nothing until the user opts
 * out. The toggles are display/entry gating only — turning a
 * feature off removes its entry points, never a safety check,
 * and never deletes data (drafts in an open batch are
 * discarded exactly as Back discards them).
 */
data class MiniFeatures(
    val sendToMany: Boolean = true,
    val news: Boolean = true,
    val positions: Boolean = true,
    val nfts: Boolean = true,
)

object MiniFeaturesPolicy {

    const val KEY_SEND_TO_MANY = "mini_send_to_many"
    const val KEY_NEWS = "mini_news"
    const val KEY_POSITIONS = "mini_positions"
    const val KEY_NFTS = "mini_nfts"

    /** The shipped behaviour an absent pref must reproduce. */
    val DEFAULTS = MiniFeatures()

    // ---- gating matrix: OFF closes every entry, not one row ----

    /** Send's pinned link and the batch overlay itself. */
    fun showSendToMany(features: MiniFeatures): Boolean = features.sendToMany

    /** Browser News block, News screen and both readers; OFF
     *  also means the feed is never fetched. */
    fun showNews(features: MiniFeatures): Boolean = features.news

    /** More row, Home footer row and the Positions overlay. */
    fun showPositions(features: MiniFeatures): Boolean = features.positions

    /** More row, Home NFTs tab/segment, gallery/detail/market
     *  overlays and the search Collectibles group. */
    fun showNfts(features: MiniFeatures): Boolean = features.nfts

    /** Search idle scopes: Collectibles is named only while
     *  the NFTs feature can actually be opened. */
    fun searchScopes(nftsEnabled: Boolean): List<String> =
        if (nftsEnabled) {
            SectionStatesPolicy.SEARCH_SCOPES
        } else {
            SectionStatesPolicy.SEARCH_SCOPES - "Collectibles"
        }

    fun searchScopeLine(nftsEnabled: Boolean): String =
        searchScopes(nftsEnabled).joinToString(" · ")

    // REDO C4: reader composition pagination deleted; LazyColumn bounds.
}

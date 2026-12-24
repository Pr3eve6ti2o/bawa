package com.bawa.wallet.nft

/**
 * G20 (GPT-05 §1.2): the three NFT media states, classified
 * purely from the image URL so the decision is unit-testable
 * and identical on tiles and in the detail viewer.
 *
 * - [NO_IMAGE]: the item published no image URL at all.
 * - [UNSUPPORTED]: media this app will never render — `data:`
 *   URIs and `.svg` / `.html` targets. No WebView ever renders
 *   NFT media in this app, and no unrestricted SVG parser is
 *   bundled, so these are a state, not a load attempt. (GPT-05
 *   §1.2 allows restricted SVG rasterisation; Muse does not
 *   ship a parser it can bound, so the honest state wins.)
 * - [REMOTE]: a loadable remote URL. Whether it loads is a
 *   runtime question Coil answers; a load failure renders the
 *   "Couldn’t load" label in the same tile bounds.
 */
enum class NftMediaState { NO_IMAGE, UNSUPPORTED, REMOTE, DATA_IMAGE }

object NftMediaPolicy {

    fun classify(imageUrl: String?): NftMediaState {
        val url = imageUrl?.trim().orEmpty()
        if (url.isEmpty()) return NftMediaState.NO_IMAGE
        // Batch4: bounded raster data URIs decode in-app
        // (2/44 sampled live); SVG/HTML data and oversized
        // payloads stay UNSUPPORTED, never a WebView.
        if (url.startsWith("data:", ignoreCase = true)) {
            return if (isBoundedRasterDataUri(url)) {
                NftMediaState.DATA_IMAGE
            } else {
                NftMediaState.UNSUPPORTED
            }
        }
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        if (path.endsWith(".svg") || path.endsWith(".html") || path.endsWith(".htm")) {
            return NftMediaState.UNSUPPORTED
        }
        // DL-146: a percent-encoded extension (image%2Esvg)
        // escaped the check above and read as REMOTE, so Coil
        // attempted a load that could only fail. Decode %2E
        // and re-check the extension.
        if (path.contains("%2e")) {
            val decoded = path.replace("%2e", ".")
            if (decoded.endsWith(".svg") || decoded.endsWith(".html") || decoded.endsWith(".htm")) {
                return NftMediaState.UNSUPPORTED
            }
        }
        return NftMediaState.REMOTE
    }

    fun classify(item: NftItem): NftMediaState = classify(item.imageUrl)

    /** data:image/{png,jpeg,gif,webp};base64,<payload> with
     *  an encoded-size cap (~2MB decoded). */
    fun isBoundedRasterDataUri(url: String): Boolean {
        val lower = url.lowercase()
        val mimeOk = listOf(
            "data:image/png;base64,", "data:image/jpeg;base64,",
            "data:image/jpg;base64,", "data:image/gif;base64,",
            "data:image/webp;base64,",
        ).any { lower.startsWith(it) }
        if (!mimeOk) return false
        val payload = url.substringAfter(',', "")
        return payload.isNotEmpty() && payload.length <= MAX_DATA_URI_CHARS
    }

    const val MAX_DATA_URI_CHARS: Int = 2_800_000

    /** Decoded bytes of a bounded raster data URI, or null. */
    fun decodeDataUri(url: String?): ByteArray? {
        val value = url?.trim() ?: return null
        if (!isBoundedRasterDataUri(value)) return null
        val payload = value.substringAfter(',', "")
        return runCatching {
            java.util.Base64.getDecoder().decode(payload)
        }.getOrNull()?.takeIf { it.size <= 2 * 1024 * 1024 }
    }

    /** The tile/detail label for a state; REMOTE's failure label
     *  is used only after Coil reports an error. */
    fun label(state: NftMediaState): String = when (state) {
        NftMediaState.NO_IMAGE -> "No image"
        NftMediaState.UNSUPPORTED -> "Unsupported media"
        NftMediaState.REMOTE -> "Couldn’t load"
        NftMediaState.DATA_IMAGE -> "Couldn’t load"
    }

    /** A passive "Video" badge shows when an animation exists
     *  behind a shown poster image. Playback itself is NOT
     *  built: Media3 is not in the dependency set (recorded in
     *  the G20 branch file). */
    fun hasVideoBadge(item: NftItem): Boolean =
        !item.animationUrl.isNullOrBlank() &&
            classify(item) in setOf(NftMediaState.REMOTE, NftMediaState.DATA_IMAGE)

    /**
     * QA-009: the placeholder glyph — the first letter or
     * digit of the item's DISPLAY NAME, uppercased. The
     * placeholder used to print "#<tokenId>", which
     * contradicted the title whenever the metadata name
     * carried its own number ("cloud #1" over a "#777"
     * placeholder — the name's #1 is the artwork's number,
     * 777 is the token id, and only one of them belongs
     * under the title). A name with no letter or digit at
     * all falls back to "#".
     */
    fun placeholderInitial(item: NftItem): String =
        item.displayName.firstOrNull { it.isLetterOrDigit() }
            ?.uppercaseChar()?.toString() ?: "#"

    /**
     * RETEST10H VA-28: the image fallback's label — the
     * collection name when the source published one, else
     * the item's display name. The fallback IS this name
     * under its initial; a "Couldn't load" pill is never
     * the card's content.
     */
    fun fallbackLabel(item: NftItem): String =
        item.collectionName?.takeIf { it.isNotBlank() } ?: item.displayName

    /** VA-28: the fallback initial comes from the same name
     *  the fallback label shows (collection first). */
    fun fallbackInitial(item: NftItem): String =
        fallbackLabel(item).firstOrNull { it.isLetterOrDigit() }
            ?.uppercaseChar()?.toString() ?: "#"
}

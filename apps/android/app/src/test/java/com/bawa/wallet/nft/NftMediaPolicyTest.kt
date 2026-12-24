package com.bawa.wallet.nft

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** G20: the three media states + the video-badge rule. */
class NftMediaPolicyTest {

    @Test
    fun noImageWhenUrlMissing() {
        assertEquals(NftMediaState.NO_IMAGE, NftMediaPolicy.classify(null))
        assertEquals(NftMediaState.NO_IMAGE, NftMediaPolicy.classify("  "))
        assertEquals("No image", NftMediaPolicy.label(NftMediaState.NO_IMAGE))
    }

    @Test
    fun unsupportedForDataUrisAndSvgAndHtml() {
        assertEquals(
            NftMediaState.UNSUPPORTED,
            NftMediaPolicy.classify("data:image/svg+xml;base64,PHN2Zy8+"),
        )
        assertEquals(
            NftMediaState.UNSUPPORTED,
            NftMediaPolicy.classify("https://md.namefi.io/svg/vitalik.cloud/image.svg"),
        )
        assertEquals(
            NftMediaState.UNSUPPORTED,
            NftMediaPolicy.classify("https://example.com/art.HTML?x=1"),
        )
        assertEquals("Unsupported media", NftMediaPolicy.label(NftMediaState.UNSUPPORTED))
    }

    @Test
    fun remoteForOrdinaryUrls() {
        assertEquals(NftMediaState.REMOTE, NftMediaPolicy.classify("https://example.com/a.png"))
        assertEquals(NftMediaState.REMOTE, NftMediaPolicy.classify("ipfs://QmV4s7/1.png"))
        assertEquals("Couldn’t load", NftMediaPolicy.label(NftMediaState.REMOTE))
    }

    @Test
    fun placeholderInitialComesFromTheDisplayName() {
        // QA-009: "cloud #1" (token id 777) — the placeholder
        // must agree with the title, so it shows the name's
        // initial, never the token id.
        val named = NftItem(
            chainId = 534352, contract = "0x0f27", tokenId = "777", name = "cloud #1",
            imageUrl = "https://example.com/a.jpg", collectionName = "Launchpad",
            collectionSymbol = null, tokenType = "ERC-721", description = null,
            attributes = emptyList(),
        )
        assertEquals("C", NftMediaPolicy.placeholderInitial(named))
        // Unnamed items fall back to the collection-derived
        // display name ("Collectible #9" → "C").
        assertEquals(
            "C",
            NftMediaPolicy.placeholderInitial(
                named.copy(name = null, collectionName = null, tokenId = "9"),
            ),
        )
        assertEquals(
            "#",
            NftMediaPolicy.placeholderInitial(named.copy(name = "✦✦", collectionName = null)),
        )
    }

    @Test
    fun videoBadgeNeedsAnimationAndShownPoster() {
        val base = NftItem(
            chainId = 1, contract = "0x1", tokenId = "1", name = "A",
            imageUrl = "https://example.com/a.png", collectionName = "C",
            collectionSymbol = "C", tokenType = "ERC-721", description = null,
            attributes = emptyList(), animationUrl = "https://example.com/a.mp4",
        )
        assertTrue(NftMediaPolicy.hasVideoBadge(base))
        assertFalse(NftMediaPolicy.hasVideoBadge(base.copy(animationUrl = null)))
        // No poster (or an unsupported one) → no badge.
        assertFalse(NftMediaPolicy.hasVideoBadge(base.copy(imageUrl = null)))
        assertFalse(NftMediaPolicy.hasVideoBadge(base.copy(imageUrl = "data:image/svg+xml;base64,PHN2Zy8+")))
    }
}

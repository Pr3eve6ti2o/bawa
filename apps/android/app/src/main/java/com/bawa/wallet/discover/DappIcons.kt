package com.bawa.wallet.discover

/**
 * Website icons for the Browser directory.
 *
 * Root cause of the missing-icons defect (14 Dec 2026):
 * the row disc rendered only a coloured monogram — no icon
 * URL existed in the catalogue and no image load was ever
 * attempted, so there was nothing to display.
 *
 * Fix: each entry's primary icon is the site's OWN icon
 * (its apple-touch/app icon on its own host or its own
 * CDN), verified decodable on-device for all 27 entries
 * (dapps-icons/shots/probe-probe.txt). No third-party icon
 * CDN, no tracker, no backend: Coil fetches the site's own
 * file once and disk-caches it; offline or on failure the
 * monogram disc remains, honestly, as the fallback.
 *
 * Pendle note: only favicon.ico decodes (root + app
 * host); logo.png is a wide wordmark that renders as a
 * dot at disc size, so the favicon is primary.
 * 1inch note: 1inch.com declares its icons with a missing
 * slash (https://1inch.comfavicon/…) and its root icon
 * paths do not serve a decodable image; its own CDN logo
 * (cdn.1inch.io/logo.png) is the verified primary.
 */
object DappIcons {

    /** Verified primary icon per catalogue id (own host/CDN). */
    private val PRIMARY: Map<String, String> = mapOf(
        "uniswap" to "https://cdn.app.uniswap.org/images/192x192_App_Icon.png",
        "jumper" to "https://jumper.xyz/apple-touch-icon-180x180.png",
        "aave" to "https://app.aave.com/apple-touch-icon.png",
        "compound" to "https://app.compound.xyz/images/compound-512.png",
        "lido" to "https://stake.lido.fi/apple-touch-icon.png",
        "curve" to "https://www.curve.finance/apple-touch-icon.png",
        "1inch" to "https://cdn.1inch.io/logo.png",
        "opensea" to "https://opensea.io/apple-touch-icon.png",
        "ens" to "https://app.ens.domains/apple-icon-180x180.png",
        "pancake" to "https://pancake.xyz/logo.png",
        "cow" to "https://swap.cow.fi/apple-touch-icon.png",
        "sushi" to "https://www.sushi.com/apple-touch-icon.png",
        "aerodrome" to "https://aerodrome.finance/images/AERO/apple-touch-icon.png",
        "gmx" to "https://app.gmx.io/favicon/apple-icon-180x180.png",
        "morpho" to "https://cdn.morpho.org/v2/assets/images/favicon-192x192.png",
        "spark" to "https://app.spark.finance/apple-touch-icon.png",
        "venus" to "https://venus.io/apple-touch-icon.png",
        "across" to "https://across.to/logo-small.png",
        "stargate" to "https://stargate.finance/static/favicons/favicon-196x196.png",
        "rocketpool" to "https://app.rocketpool.net/favicon-180x180.png",
        "safe" to "https://app.safe.global/favicons/apple-touch-icon.png",
        "snapshot" to "https://snapshot.box/apple-touch-icon.png",
        "pendle" to "https://pendle.finance/favicon.ico",
        "ethena" to "https://app.ethena.fi/shared/apple-touch-icon.png",
        "yearn" to "https://yearn.fi/favicons/apple-icon-180x180.png",
        "polymarket" to "https://polymarket.com/icons/apple-touch-icon.png",
        "revoke" to "https://revoke.cash/icon.png",
    )

    /**
     * Logos that are not full-bleed square app icons: render
     * fitted with padding on white instead of cropped, so
     * the mark is never cut.
     */
    val FIT_IDS: Set<String> = setOf("1inch", "pancake", "across", "revoke")

    fun primary(entry: DappEntry): String? = PRIMARY[entry.id]

    /**
     * Ordered candidates: verified primary first, then the
     * site's own standard icon paths on its canonical host.
     * Distinct, HTTPS only.
     */
    fun candidates(entry: DappEntry): List<String> {
        val standard = listOf(
            "/apple-touch-icon.png",
            "/favicon-192x192.png",
            "/android-chrome-192x192.png",
            "/favicon-96x96.png",
            "/favicon-32x32.png",
            "/favicon.png",
            "/favicon.ico",
        ).map { "https://${entry.host}$it" }
        return (listOfNotNull(PRIMARY[entry.id]) + standard).distinct()
    }

    /** Stage after [stage] fails: next candidate, or -1 = monogram. */
    fun nextStage(stage: Int, candidateCount: Int): Int =
        if (stage + 1 < candidateCount) stage + 1 else -1

    /**
     * RETEST10H VA-24: the monogram letter painted on the
     * identity disc from the first frame, before (and unless)
     * the site icon loads — the disc is never a blank circle.
     * First letter/digit of the name, uppercased; "?" only
     * for a name with no letter or digit at all.
     */
    fun monogram(name: String): String =
        name.firstOrNull { it.isLetterOrDigit() }
            ?.uppercaseChar()?.toString() ?: "?"

    /**
     * RETEST10H VA-24: which disc layer the user sees. The
     * monogram is the visible layer until the icon has
     * actually decoded ([logoReady]); a loading, failed or
     * exhausted candidate chain (stage -1) keeps the
     * monogram. The icon fades in over it, never replaces
     * it with an empty white disc while in flight.
     */
    fun monogramVisible(logoReady: Boolean): Boolean = !logoReady
}

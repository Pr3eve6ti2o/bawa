package com.bawa.wallet.swap

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Batch 3 (minor12h item 3): the swap route, shown properly
 * where it is routed through — on the surface, not buried
 * one tap deep, and never mislabelled.
 *
 * Rules (audit B §2.3):
 *  - Only `type == "swap"` legs are hops. LI.FI protocol /
 *    fee-collection steps are fees, never a trading hop
 *    (the old path read `ETH ─[Integrator Fee]→ ETH`).
 *  - Split legs (percent stated, more than one leg sharing
 *    a hop) render as shares `Orca 60% · Raydium 40%`,
 *    never as a sequential `Orca → Raydium` path.
 *  - Unknown venues are never invented: no swap legs =
 *    the aggregator/tool name alone; no tool = "Not stated".
 *  - Remote venue strings are sanitised by the caller
 *    (TokenText.sanitize) — [prettyVenue] only maps known
 *    slugs to their display names.
 *
 * Pure and unit-tested; the screens supply symbols they
 * know (from/to) and format amounts with house formatters.
 */
object RouteDisplayPolicy {

    /** Trading hops only — fee/protocol steps excluded. */
    fun hops(steps: List<RouteStep>): List<RouteStep> =
        steps.filter { it.type.equals("swap", ignoreCase = true) }

    /** True when any hop carries a split share < 100%. */
    fun isSplit(steps: List<RouteStep>): Boolean =
        hops(steps).any { (it.percent ?: BigDecimal(100)) < BigDecimal(100) }

    private val VENUE_NAMES = mapOf(
        "uniswapv2" to "Uniswap v2",
        "uniswapv3" to "Uniswap v3",
        "uniswapv4" to "Uniswap v4",
        "pancakeswap" to "PancakeSwap",
        "pancakeswapv2" to "PancakeSwap v2",
        "pancakeswapv3" to "PancakeSwap v3",
        "sushiswap" to "SushiSwap",
        "curve" to "Curve",
        "balancer" to "Balancer",
        "balancer-v2" to "Balancer v2",
        "aerodrome" to "Aerodrome",
        "aerodrome-slipstream" to "Aerodrome Slipstream",
        "velodrome" to "Velodrome",
        "camelot" to "Camelot",
        "quickswap" to "QuickSwap",
        "traderjoe" to "Trader Joe",
        "lfj" to "LFJ",
        "kyberswap" to "KyberSwap",
        "kyber" to "KyberSwap",
        "relay" to "Relay",
        "gas.zip" to "gas.zip",
        "gaszip" to "gas.zip",
        "ston.fi" to "STON.fi",
        "stonfi" to "STON.fi",
        "across" to "Across",
        "stargate" to "Stargate",
        "hop" to "Hop",
        "connext" to "Connext",
        "squid" to "Squid",
        "mayan" to "Mayan",
        "debridge" to "deBridge",
        "paraswap" to "ParaSwap",
        "1inch" to "1inch",
        "okx" to "OKX",
        "fly" to "Fly",
        "nordstern" to "Nordstern",
        "bitget" to "Bitget",
        "openocean" to "OpenOcean",
        "odos" to "Odos",
        "dodo" to "DODO",
        "woofi" to "WOOFi",
        "maverick" to "Maverick",
        "ambient" to "Ambient",
        "syncswap" to "SyncSwap",
        "iziswap" to "iZiSwap",
        "baseswap" to "BaseSwap",
        "swapbased" to "SwapBased",
        "thena" to "THENA",
        "ramses" to "Ramses",
        "grail" to "Grail",
        "linea" to "Linea",
    )

    /** Display name for a venue slug/label. */
    fun prettyVenue(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return trimmed
        VENUE_NAMES[trimmed.lowercase()]?.let { return it }
        // Already-human labels (LI.FI toolDetails.name,
        // Jupiter labels) pass through; bare slugs get
        // separators spaced, never title-cased into a
        // different brand.
        return trimmed.replace('-', ' ').replace('_', ' ')
    }

    fun percentText(percent: BigDecimal): String =
        percent.setScale(
            if (percent.stripTrailingZeros().scale() <= 0) 0 else 1,
            RoundingMode.HALF_UP,
        ).stripTrailingZeros().toPlainString() + "%"

    /**
     * The token path `ETH → WETH → USDC` from hop symbols.
     * Null when any hop symbol is unknown (Kyber states
     * addresses only) — the caller falls back to
     * `from → to`, never an invented intermediate symbol.
     */
    fun tokenPath(steps: List<RouteStep>): String? {
        val hops = hops(steps)
        if (hops.isEmpty() || isSplit(steps)) return null
        val first = hops.first().fromSymbol ?: return null
        val parts = mutableListOf(first)
        for (hop in hops) {
            parts += hop.toSymbol ?: return null
        }
        return parts.joinToString(" → ")
    }

    /**
     * The venue line: `Fly`, `Uniswap v3 → Curve`,
     * `Orca 60% · Raydium 40%` (split). Null when no swap
     * legs are stated.
     */
    fun viaLine(steps: List<RouteStep>): String? {
        val hops = hops(steps)
        if (hops.isEmpty()) return null
        return if (isSplit(steps)) {
            hops.joinToString(" · ") { hop ->
                val venue = prettyVenue(hop.toolName.ifBlank { hop.toolKey })
                hop.percent?.let { "$venue ${percentText(it)}" } ?: venue
            }
        } else {
            hops.joinToString(" → ") {
                prettyVenue(it.toolName.ifBlank { it.toolKey })
            }
        }
    }

    /** Hop count label, or null for a split (shares speak). */
    fun hopCountText(steps: List<RouteStep>): String? {
        val hops = hops(steps)
        if (hops.isEmpty() || isSplit(steps)) return null
        return if (hops.size == 1) "1 hop" else "${hops.size} hops"
    }

    /**
     * Full path with venue per hop for the Fees & route
     * sheet: `ETH ─ Uniswap v3 → WETH ─ Curve → USDC`.
     * Falls back to the venue line when symbols are
     * unknown, and to null when nothing is stated.
     */
    fun sheetPath(steps: List<RouteStep>): String? {
        val hops = hops(steps)
        if (hops.isEmpty()) return null
        if (isSplit(steps)) return viaLine(steps)
        val first = hops.first().fromSymbol ?: return viaLine(steps)
        val sb = StringBuilder(first)
        for (hop in hops) {
            val to = hop.toSymbol ?: return viaLine(steps)
            sb.append(" ─ ")
                .append(prettyVenue(hop.toolName.ifBlank { hop.toolKey }))
                .append(" → ")
                .append(to)
        }
        return sb.toString()
    }

    /**
     * Jupiter legs → the same grammar. Percent 100 on a
     * single leg is not a split; percents on multiple
     * legs are shares only when they sum to ~100 and at
     * least one is below 100 (sequential hops each state
     * 100 in Jupiter's plan).
     */
    fun jupiterViaLine(steps: List<JupiterClient.JupiterRouteStep>): String? {
        if (steps.isEmpty()) return null
        val percents = steps.mapNotNull { it.percent }
        val split = steps.size > 1 && percents.size == steps.size &&
            percents.any { it < BigDecimal(100) } &&
            percents.fold(BigDecimal.ZERO) { a, b -> a + b }
                .subtract(BigDecimal(100)).abs() <= BigDecimal(2)
        return if (split) {
            steps.joinToString(" · ") {
                "${prettyVenue(it.label)} ${percentText(it.percent!!)}"
            }
        } else {
            steps.joinToString(" → ") { prettyVenue(it.label) }
        }
    }

    fun jupiterHopCountText(
        steps: List<JupiterClient.JupiterRouteStep>,
    ): String? {
        if (steps.isEmpty()) return null
        val via = jupiterViaLine(steps) ?: return null
        if (" · " in via) return null
        return if (steps.size == 1) "1 hop" else "${steps.size} hops"
    }
}

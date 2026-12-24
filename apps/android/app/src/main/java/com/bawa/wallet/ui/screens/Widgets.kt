package com.bawa.wallet.ui.screens

import com.bawa.wallet.ui.theme.SizeTokens


import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.bawa.wallet.ui.SceneTintPolicy
import com.bawa.wallet.ui.theme.BrandColors
import com.bawa.wallet.ui.theme.ChainColors
import com.bawa.wallet.ui.theme.SceneTintColors
import com.bawa.wallet.ui.theme.SemanticColors
import com.bawa.wallet.ui.theme.Spacing

/** Small filled dot in the chain's brand colour. */
@Composable
fun ChainDot(chainId: Long, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(Spacing.sm)
            .clip(CircleShape)
            .background(ChainColors.forChain(chainId)),
    )
}

/**
 * Trust Wallet assets paths per chain, for real token icons (B20).
 *
 * RP2-1/RP2-2 (audit 2026-12): two cause-level fixes live here.
 * (1) The contract is EIP-55-checksummed at this boundary —
 * the DB keys contracts lowercase and the repo paths are
 * checksummed and case-sensitive, so the verbatim lowercase
 * interpolation 404'd for 20 of 23 tokens. Every caller
 * (DB-fed, registry-fed, custom) is fixed by checksumming
 * here, and the DB keying is untouched. (2) The folder map
 * now covers all twelve built-in chains with the folders the
 * RP2 investigation measured as serving; the B25 six
 * previously built no URL at all. Four registry tokens have
 * no Trust Wallet asset at any folder or casing (zkSync
 * WETH, Mantle USDC, Gnosis WXDAI and USDC — measured) —
 * those fall through to the [TokenIconPolicy] fallback chain.
 */
object TokenIcons {
    /**
     * RECHECK F3 (CORE-391): folder map extended to every
     * built-in chain whose Trust Wallet folder was probed
     * serving (HTTP 200) from the build machine on 10 Dec 2026, plus
     * the non-EVM sentinel ids (-4…-26) on the same evidence.
     * Chains with no serving folder (World Chain, Berachain,
     * Unichain, Ink, Abstract, X Layer, Stable, Tempo; INJ,
     * SEI-Cosmos, CACAO) are deliberately absent — their rows
     * keep the initials-avatar fallback, and no logo is
     * invented. Full table: CHAIN-LOGO-MAPPING.md.
     * BTC (-1) / SOL (-2) are bundled brand marks and never
     * reach this map; -3 is the SPL badge sentinel.
     */
    private val CHAIN_PATHS = mapOf(
        1L to "ethereum", 8453L to "base", 42161L to "arbitrum",
        10L to "optimism", 137L to "polygon", 56L to "smartchain",
        43114L to "avalanchec", 59144L to "linea", 324L to "zksync",
        534352L to "scroll", 5000L to "mantle", 100L to "xdai",
        // UPSTREAM-era EVM chains with a serving folder (F3 probe).
        1329L to "sei", 42220L to "celo", 146L to "sonic",
        143L to "monad", 9745L to "plasma", 169L to "manta",
        204L to "opbnb", 250L to "fantom", 5042L to "arc",
        999L to "hyperevm", 4663L to "robinhoodchain",
        // Non-EVM sentinels (F3 probe): UTXO, Cosmos, TON,
        // Tron, Sui, Aptos, singles.
        -4L to "bitcoincash", -5L to "litecoin", -6L to "doge",
        -7L to "dash", -8L to "zcash",
        -9L to "cosmos", -10L to "osmosis", -11L to "tia",
        -14L to "thorchain", -16L to "noble",
        -17L to "ton", -18L to "tron", -19L to "sui",
        -20L to "aptos",
        -21L to "ripple", -22L to "near", -23L to "stellar",
        -24L to "algorand", -25L to "polkadot", -26L to "cardano",
    )

    /** Whether a logo URL exists for [chainId] (test/diagnostic surface). */
    fun hasLogoPath(chainId: Long): Boolean = chainId in CHAIN_PATHS

    // Makeover V: remote icon URLs are pinned to audited
    // commits (token-icons-research.md) — a mutable branch
    // could swap a logo under a contract address.
    const val TRUST_WALLET_PIN = "04e1900b79acf8cfd753b89d8f8122f6e8051500"
    const val SMOL_PIN = "7a083308bbbf3299439826e3c6be7df7b7d0989d"

    /** Icon URL for a token, or the chain's own logo for the native asset. */
    fun url(chainId: Long, contract: String?): String? {
        val path = CHAIN_PATHS[chainId] ?: return null
        return if (contract == null || chainId < 0) {
            "https://raw.githubusercontent.com/trustwallet/assets/$TRUST_WALLET_PIN/blockchains/$path/info/logo.png"
        } else {
            val checksummed = com.bawa.wallet.chains.Eip55.checksum(contract)
            "https://raw.githubusercontent.com/trustwallet/assets/$TRUST_WALLET_PIN/blockchains/$path/assets/$checksummed/logo.png"
        }
    }

    /** SmolDapp tokenAssets (MIT) contract-keyed fallback, pinned. */
    fun smolUrl(chainId: Long, contract: String?): String? {
        if (contract == null || chainId < 0) return null
        if (com.bawa.wallet.chains.Chain.ALL.none { it.chainId == chainId }) return null
        return "https://raw.githubusercontent.com/smoldapp/tokenAssets/$SMOL_PIN" +
            "/tokens/$chainId/${contract.lowercase()}/logo-128.png"
    }
}

/**
 * RP2-3: the icon fallback chain as an explicit, testable
 * policy — Trust Wallet first, then the DexScreener pair
 * image the price/market payloads already carry (wired in
 * through PriceService/MarketService), then the initials
 * avatar. The composable's stage IS the recorded miss state:
 * a failure advances the stage instead of being swallowed,
 * so "no logo anywhere" and "the first source missed" are
 * different, inspectable states — and no address is ever
 * logged to manufacture that visibility.
 */
object TokenIconPolicy {
    /** Ordered remote candidates for one token; empty = avatar only. */
    fun candidates(chainId: Long, contract: String?, dexImageUrl: String?): List<String> =
        listOfNotNull(
            TokenIcons.url(chainId, contract),
            TokenIcons.smolUrl(chainId, contract),
            dexImageUrl?.takeIf { it.isNotBlank() },
        )

    /** The stage after [stage] fails: the next candidate's index, or -1 for the avatar. */
    fun nextStage(stage: Int, candidateCount: Int): Int =
        if (stage + 1 < candidateCount) stage + 1 else -1

    /**
     * QA-020: the avatar monogram's font size (sp) for a badge
     * of [avatarSizeDp] dp. The monogram used to render at one
     * fixed label size whatever the badge: a 4-letter symbol
     * ("USDC") fit the 40 dp badge but clipped at the circle's
     * edge in smaller ones (the search badge was the register's
     * case). Bold capitals run ≈0.62 em wide; the fit keeps
     * the string inside 82% of the badge's diameter, capped at
     * the shipped 11 sp so the standard badge is unchanged.
     */
    /**
     * Makeover round 2: fallback discs differ by token, not
     * only by chain — a stable per-symbol palette slot, so
     * a picker list is not a wall of identical discs. The
     * chain ring still carries the network.
     */
    fun discPaletteIndex(symbol: String, paletteSize: Int): Int {
        if (paletteSize <= 0) return 0
        var h = 0
        for (c in symbol.uppercase()) h = h * 31 + c.code
        return (h % paletteSize + paletteSize) % paletteSize
    }

    fun monogramSp(symbol: String, avatarSizeDp: Float): Float {
        val chars = symbol.take(2).length.coerceAtLeast(1) // B3: never clipped ticker
        val fit = avatarSizeDp * 0.82f / (chars * 0.62f)
        return fit.coerceIn(8f, 14f)
    }
}

/** Bundled brand marks for the non-EVM tracks (S6). */
enum class BrandMark { BTC, SOL, BCH, LTC, DOGE, DASH, ZEC, ATOM, OSMO, TIA, INJ, SEI, RUNE, NOBLE, TON, TRX, SUI, APT, XRP, NEAR, XLM, ALGO, DOT, ADA }

/**
 * S6: sentinel chainIds for the non-EVM rows (-1 BTC, -2 SOL, the
 * values Portfolio passes) map to bundled brand marks. The Trust
 * Wallet CDN is keyed by EVM chainId and cannot serve these, so
 * the marks ship as resources — the official logo PNGs from the
 * Trust Wallet assets repo itself (blockchains/bitcoin and
 * blockchains/solana, each info/logo.png), bundled byte-for-byte
 * in res/drawable-nodpi/ic_brand_*.png (wave-4 correction,
 * 3 Dec 2026: they replace the hand-constructed vector drawables
 * S6 originally shipped). Offline, no new network source. Pure
 * mapping, unit-tested; anything else returns null and keeps the
 * CDN/avatar behaviour.
 */
object BrandIcons {
    fun markFor(chainId: Long): BrandMark? = when (chainId) {
        -1L -> BrandMark.BTC
        -2L -> BrandMark.SOL
        -4L -> BrandMark.BCH
        -5L -> BrandMark.LTC
        -6L -> BrandMark.DOGE
        -7L -> BrandMark.DASH
        -8L -> BrandMark.ZEC
        -9L -> BrandMark.ATOM
        -10L -> BrandMark.OSMO
        -11L -> BrandMark.TIA
        -12L -> BrandMark.INJ
        -13L -> BrandMark.SEI
        -14L -> BrandMark.RUNE
        -16L -> BrandMark.NOBLE
        -17L -> BrandMark.TON
        -18L -> BrandMark.TRX
        -19L -> BrandMark.SUI
        -20L -> BrandMark.APT
        -21L -> BrandMark.XRP
        -22L -> BrandMark.NEAR
        -23L -> BrandMark.XLM
        -24L -> BrandMark.ALGO
        -25L -> BrandMark.DOT
        -26L -> BrandMark.ADA
        // -15 CACAO: no permissive source, avatar stays.
        else -> null
    }
}

/** Official chain logos for the built-in networks (V13). */
enum class ChainLogo {
    ETHEREUM, BASE, ARBITRUM, OPTIMISM, POLYGON, BNB,
    AVALANCHE, LINEA, ZKSYNC, SCROLL, MANTLE, GNOSIS,
    SEI, CELO, WORLD, SONIC, BERACHAIN, UNICHAIN, MONAD, INK,
    ABSTRACT, XLAYER, PLASMA, MANTA, OPBNB, FANTOM, ARC,
    ROBINHOOD, STABLE, TEMPO, HYPEREVM,
}

/**
 * V13: every built-in chain maps to its official logo, bundled
 * byte-for-byte from the Trust Wallet assets repo (each chain's
 * info/logo.png) in res/drawable-nodpi/ic_chain_*.png —
 * provenance in CHAIN-LOGO-MAPPING.md. Before V13 the native
 * asset of a B25 chain (Avalanche, Linea, zkSync, Scroll,
 * Mantle, Gnosis) had no icon at all: TokenIcons.CHAIN_PATHS
 * at the time covered only the original six chains, so those
 * rows silently fell back to initials avatars. (DL-265: that
 * was then — CHAIN_PATHS now maps all twelve built-in chains,
 * per the RP2 fix in TokenIcons above.) The bundled files are
 * the very PNGs the CDN serves for the original six, so native rows now
 * render the same official mark offline and identically on all
 * twelve chains. Pure mapping, unit-tested; custom networks and
 * anything unknown return null and keep the CDN/avatar
 * behaviour — no logo exists for a custom network, and none is
 * invented.
 */
object ChainIcons {
    fun logoFor(chainId: Long): ChainLogo? = when (chainId) {
        1L -> ChainLogo.ETHEREUM
        8453L -> ChainLogo.BASE
        42161L -> ChainLogo.ARBITRUM
        10L -> ChainLogo.OPTIMISM
        137L -> ChainLogo.POLYGON
        56L -> ChainLogo.BNB
        43114L -> ChainLogo.AVALANCHE
        59144L -> ChainLogo.LINEA
        324L -> ChainLogo.ZKSYNC
        534352L -> ChainLogo.SCROLL
        5000L -> ChainLogo.MANTLE
        100L -> ChainLogo.GNOSIS
        1329L -> ChainLogo.SEI
        42220L -> ChainLogo.CELO
        480L -> ChainLogo.WORLD
        146L -> ChainLogo.SONIC
        80094L -> ChainLogo.BERACHAIN
        130L -> ChainLogo.UNICHAIN
        143L -> ChainLogo.MONAD
        57073L -> ChainLogo.INK
        2741L -> ChainLogo.ABSTRACT
        196L -> ChainLogo.XLAYER
        9745L -> ChainLogo.PLASMA
        169L -> ChainLogo.MANTA
        204L -> ChainLogo.OPBNB
        250L -> ChainLogo.FANTOM
        5042L -> ChainLogo.ARC
        4663L -> ChainLogo.ROBINHOOD
        988L -> ChainLogo.STABLE
        4217L -> ChainLogo.TEMPO
        999L -> ChainLogo.HYPEREVM
        else -> null
    }
}

/** How one bundled chain logo is seated in its disc (VR-3). */
enum class ChainLogoPresentation { TINT_DISC, FULL_BLEED }

/**
 * VR-3 (visual redesign spec section 3.2): the mixed
 * presentation the logo inventory (CHAIN-LOGO-MAPPING.md)
 * warns about, made a policy. The twelve assets are of two
 * kinds. Seven are marks on transparency (Ethereum, Arbitrum,
 * Optimism, Polygon, BNB, Avalanche, zkSync): they sit on a
 * disc of their own chain accent at [TINT_ALPHA], so the
 * glyph's ground is its chain's colour rather than whatever
 * surface happens to sit behind the row. Five are full-bleed
 * squares with their ground baked in (Base's blue square on
 * white, Gnosis's green mark on white, Scroll's cream field,
 * Linea and Mantle's near-black squares): they render
 * full-bleed inside the disc's circle clip, so no square edge
 * shows and no second ground is added under theirs. Pure
 * mapping, JVM-tested.
 */
object ChainLogoPolicy {

    /** The accent-disc alpha for transparent marks (spec section 3.2: 12 percent). */
    const val TINT_ALPHA: Float = 0.12f

    fun presentationFor(logo: ChainLogo): ChainLogoPresentation = when (logo) {
        ChainLogo.ETHEREUM, ChainLogo.ARBITRUM, ChainLogo.OPTIMISM,
        ChainLogo.POLYGON, ChainLogo.BNB, ChainLogo.AVALANCHE,
        ChainLogo.ZKSYNC, ChainLogo.ARC, ChainLogo.FANTOM,
        ChainLogo.HYPEREVM, ChainLogo.MANTA, ChainLogo.OPBNB,
        ChainLogo.PLASMA, ChainLogo.SEI, ChainLogo.SONIC ->
            ChainLogoPresentation.TINT_DISC
        ChainLogo.BASE, ChainLogo.GNOSIS, ChainLogo.SCROLL,
        ChainLogo.LINEA, ChainLogo.MANTLE, ChainLogo.CELO,
        ChainLogo.WORLD, ChainLogo.BERACHAIN, ChainLogo.UNICHAIN,
        ChainLogo.MONAD, ChainLogo.INK, ChainLogo.ABSTRACT,
        ChainLogo.XLAYER, ChainLogo.ROBINHOOD, ChainLogo.STABLE,
        ChainLogo.TEMPO -> ChainLogoPresentation.FULL_BLEED
    }
}

/** Bundled brand drawable per mark (Makeover V core). */
fun brandResource(mark: BrandMark): Int = when (mark) {
    BrandMark.BTC -> com.bawa.wallet.R.drawable.ic_brand_btc
    BrandMark.SOL -> com.bawa.wallet.R.drawable.ic_brand_sol
    BrandMark.BCH -> com.bawa.wallet.R.drawable.ic_brand_bch
    BrandMark.LTC -> com.bawa.wallet.R.drawable.ic_brand_ltc
    BrandMark.DOGE -> com.bawa.wallet.R.drawable.ic_brand_doge
    BrandMark.DASH -> com.bawa.wallet.R.drawable.ic_brand_dash
    BrandMark.ZEC -> com.bawa.wallet.R.drawable.ic_brand_zec
    BrandMark.ATOM -> com.bawa.wallet.R.drawable.ic_brand_atom
    BrandMark.OSMO -> com.bawa.wallet.R.drawable.ic_brand_osmo
    BrandMark.TIA -> com.bawa.wallet.R.drawable.ic_brand_tia
    BrandMark.INJ -> com.bawa.wallet.R.drawable.ic_brand_inj
    BrandMark.SEI -> com.bawa.wallet.R.drawable.ic_brand_sei
    BrandMark.RUNE -> com.bawa.wallet.R.drawable.ic_brand_rune
    BrandMark.NOBLE -> com.bawa.wallet.R.drawable.ic_brand_noble
    BrandMark.TON -> com.bawa.wallet.R.drawable.ic_brand_ton
    BrandMark.TRX -> com.bawa.wallet.R.drawable.ic_brand_trx
    BrandMark.SUI -> com.bawa.wallet.R.drawable.ic_brand_sui
    BrandMark.APT -> com.bawa.wallet.R.drawable.ic_brand_apt
    BrandMark.XRP -> com.bawa.wallet.R.drawable.ic_brand_xrp
    BrandMark.NEAR -> com.bawa.wallet.R.drawable.ic_brand_near
    BrandMark.XLM -> com.bawa.wallet.R.drawable.ic_brand_xlm
    BrandMark.ALGO -> com.bawa.wallet.R.drawable.ic_brand_algo
    BrandMark.DOT -> com.bawa.wallet.R.drawable.ic_brand_dot
    BrandMark.ADA -> com.bawa.wallet.R.drawable.ic_brand_ada
}

/** Bundled registry-family drawable (contract-keyed, Makeover V). */
fun familyResource(family: com.bawa.wallet.tokens.BundledTokenIcons.TokenFamily): Int =
    when (family) {
        com.bawa.wallet.tokens.BundledTokenIcons.TokenFamily.USDC ->
            com.bawa.wallet.R.drawable.ic_brand_usdc
        com.bawa.wallet.tokens.BundledTokenIcons.TokenFamily.USDT ->
            com.bawa.wallet.R.drawable.ic_brand_usdt
        com.bawa.wallet.tokens.BundledTokenIcons.TokenFamily.DAI ->
            com.bawa.wallet.R.drawable.ic_brand_dai
        com.bawa.wallet.tokens.BundledTokenIcons.TokenFamily.WBTC ->
            com.bawa.wallet.R.drawable.ic_brand_wbtc
        com.bawa.wallet.tokens.BundledTokenIcons.TokenFamily.ARB ->
            com.bawa.wallet.R.drawable.ic_brand_arb
        com.bawa.wallet.tokens.BundledTokenIcons.TokenFamily.OP ->
            com.bawa.wallet.R.drawable.ic_brand_op
    }

@Composable
private fun FamilyIconTile(
    family: com.bawa.wallet.tokens.BundledTokenIcons.TokenFamily,
    iconSize: androidx.compose.ui.unit.Dp,
) {
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(familyResource(family)),
        contentDescription = null,
        modifier = Modifier.size(iconSize).clip(CircleShape),
    )
}

/**
 * One bundled chain logo at the same size/shape as a CDN
 * icon, seated per [ChainLogoPolicy]: full-bleed squares
 * clipped into the disc (the V13 rendering), transparent
 * marks over their chain-accent tint disc. V13 rendered all
 * twelve full-bleed with no seating surface; VR-3 supersedes
 * that treatment for the transparent seven, per the spec —
 * the marks themselves are the same byte-verified PNGs,
 * unredrawn.
 */
/** Bundled chain drawable per logo (QR centre + tiles). */
fun chainResource(logo: ChainLogo): Int = when (logo) {
    ChainLogo.ETHEREUM -> com.bawa.wallet.R.drawable.ic_chain_ethereum
    ChainLogo.BASE -> com.bawa.wallet.R.drawable.ic_chain_base
    ChainLogo.ARBITRUM -> com.bawa.wallet.R.drawable.ic_chain_arbitrum
    ChainLogo.OPTIMISM -> com.bawa.wallet.R.drawable.ic_chain_optimism
    ChainLogo.POLYGON -> com.bawa.wallet.R.drawable.ic_chain_polygon
    ChainLogo.BNB -> com.bawa.wallet.R.drawable.ic_chain_bnb
    ChainLogo.AVALANCHE -> com.bawa.wallet.R.drawable.ic_chain_avalanche
    ChainLogo.LINEA -> com.bawa.wallet.R.drawable.ic_chain_linea
    ChainLogo.ZKSYNC -> com.bawa.wallet.R.drawable.ic_chain_zksync
    ChainLogo.SCROLL -> com.bawa.wallet.R.drawable.ic_chain_scroll
    ChainLogo.MANTLE -> com.bawa.wallet.R.drawable.ic_chain_mantle
    ChainLogo.GNOSIS -> com.bawa.wallet.R.drawable.ic_chain_gnosis
    ChainLogo.SEI -> com.bawa.wallet.R.drawable.ic_chain_sei
    ChainLogo.CELO -> com.bawa.wallet.R.drawable.ic_chain_celo
    ChainLogo.WORLD -> com.bawa.wallet.R.drawable.ic_chain_world
    ChainLogo.SONIC -> com.bawa.wallet.R.drawable.ic_chain_sonic
    ChainLogo.BERACHAIN -> com.bawa.wallet.R.drawable.ic_chain_berachain
    ChainLogo.UNICHAIN -> com.bawa.wallet.R.drawable.ic_chain_unichain
    ChainLogo.MONAD -> com.bawa.wallet.R.drawable.ic_chain_monad
    ChainLogo.INK -> com.bawa.wallet.R.drawable.ic_chain_ink
    ChainLogo.ABSTRACT -> com.bawa.wallet.R.drawable.ic_chain_abstract
    ChainLogo.XLAYER -> com.bawa.wallet.R.drawable.ic_chain_xlayer
    ChainLogo.PLASMA -> com.bawa.wallet.R.drawable.ic_chain_plasma
    ChainLogo.MANTA -> com.bawa.wallet.R.drawable.ic_chain_manta
    ChainLogo.OPBNB -> com.bawa.wallet.R.drawable.ic_chain_opbnb
    ChainLogo.FANTOM -> com.bawa.wallet.R.drawable.ic_chain_fantom
    ChainLogo.ARC -> com.bawa.wallet.R.drawable.ic_chain_arc
    ChainLogo.ROBINHOOD -> com.bawa.wallet.R.drawable.ic_chain_robinhood
    ChainLogo.STABLE -> com.bawa.wallet.R.drawable.ic_chain_stable
    ChainLogo.TEMPO -> com.bawa.wallet.R.drawable.ic_chain_tempo
    ChainLogo.HYPEREVM -> com.bawa.wallet.R.drawable.ic_chain_hyperevm
}

@Composable
private fun ChainLogoTile(logo: ChainLogo, chainId: Long, iconSize: androidx.compose.ui.unit.Dp) {
    val resource = when (logo) {
        ChainLogo.ETHEREUM -> com.bawa.wallet.R.drawable.ic_chain_ethereum
        ChainLogo.BASE -> com.bawa.wallet.R.drawable.ic_chain_base
        ChainLogo.ARBITRUM -> com.bawa.wallet.R.drawable.ic_chain_arbitrum
        ChainLogo.OPTIMISM -> com.bawa.wallet.R.drawable.ic_chain_optimism
        ChainLogo.POLYGON -> com.bawa.wallet.R.drawable.ic_chain_polygon
        ChainLogo.BNB -> com.bawa.wallet.R.drawable.ic_chain_bnb
        ChainLogo.AVALANCHE -> com.bawa.wallet.R.drawable.ic_chain_avalanche
        ChainLogo.LINEA -> com.bawa.wallet.R.drawable.ic_chain_linea
        ChainLogo.ZKSYNC -> com.bawa.wallet.R.drawable.ic_chain_zksync
        ChainLogo.SCROLL -> com.bawa.wallet.R.drawable.ic_chain_scroll
        ChainLogo.MANTLE -> com.bawa.wallet.R.drawable.ic_chain_mantle
        ChainLogo.GNOSIS -> com.bawa.wallet.R.drawable.ic_chain_gnosis
        ChainLogo.SEI -> com.bawa.wallet.R.drawable.ic_chain_sei
        ChainLogo.CELO -> com.bawa.wallet.R.drawable.ic_chain_celo
        ChainLogo.WORLD -> com.bawa.wallet.R.drawable.ic_chain_world
        ChainLogo.SONIC -> com.bawa.wallet.R.drawable.ic_chain_sonic
        ChainLogo.BERACHAIN -> com.bawa.wallet.R.drawable.ic_chain_berachain
        ChainLogo.UNICHAIN -> com.bawa.wallet.R.drawable.ic_chain_unichain
        ChainLogo.MONAD -> com.bawa.wallet.R.drawable.ic_chain_monad
        ChainLogo.INK -> com.bawa.wallet.R.drawable.ic_chain_ink
        ChainLogo.ABSTRACT -> com.bawa.wallet.R.drawable.ic_chain_abstract
        ChainLogo.XLAYER -> com.bawa.wallet.R.drawable.ic_chain_xlayer
        ChainLogo.PLASMA -> com.bawa.wallet.R.drawable.ic_chain_plasma
        ChainLogo.MANTA -> com.bawa.wallet.R.drawable.ic_chain_manta
        ChainLogo.OPBNB -> com.bawa.wallet.R.drawable.ic_chain_opbnb
        ChainLogo.FANTOM -> com.bawa.wallet.R.drawable.ic_chain_fantom
        ChainLogo.ARC -> com.bawa.wallet.R.drawable.ic_chain_arc
        ChainLogo.ROBINHOOD -> com.bawa.wallet.R.drawable.ic_chain_robinhood
        ChainLogo.STABLE -> com.bawa.wallet.R.drawable.ic_chain_stable
        ChainLogo.TEMPO -> com.bawa.wallet.R.drawable.ic_chain_tempo
        ChainLogo.HYPEREVM -> com.bawa.wallet.R.drawable.ic_chain_hyperevm
    }
    when (ChainLogoPolicy.presentationFor(logo)) {
        ChainLogoPresentation.TINT_DISC -> Box(
            modifier = Modifier
                .size(iconSize)
                .clip(CircleShape)
                .background(
                    ChainColors.forChain(chainId).copy(alpha = ChainLogoPolicy.TINT_ALPHA),
                ),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(resource),
                contentDescription = null,
                modifier = Modifier.size(iconSize),
            )
        }
        ChainLogoPresentation.FULL_BLEED -> androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(resource),
            contentDescription = null,
            // Round 3 seating: Base/Scroll assets carry
            // their mark inset on a pale ground (Base mark
            // = central 51% of canvas) and read as a small
            // square in a white disc. Scale seats the mark
            // in the disc; pixels unredrawn, corners clip.
            modifier = Modifier.size(iconSize).clip(CircleShape)
                .graphicsLayer {
                    val seat = when (logo) {
                        ChainLogo.BASE -> 1.6f
                        ChainLogo.SCROLL -> 1.25f
                        else -> 1f
                    }
                    scaleX = seat; scaleY = seat
                },
        )
    }
}

/**
 * One bundled brand tile at the same size/shape as a CDN icon.
 * Both marks are the official repo PNGs, byte-for-byte, and each
 * is self-contained: BTC's is the orange disc on transparency,
 * SOL's is the gradient bars on the official black square. Both
 * therefore render full-bleed inside the tile's circle clip, in
 * both themes, with no seating surface of our own (the dark
 * circle S6 originally seated SOL on is gone — the official
 * asset carries its own background).
 */
@Composable
private fun BrandIconTile(mark: BrandMark, iconSize: androidx.compose.ui.unit.Dp) {
    val resource = brandResource(mark)
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(resource),
        contentDescription = null,
        modifier = Modifier.size(iconSize).clip(CircleShape),
    )
}

/**
 * Real token icon (B20): the Trust Wallet assets logo when it exists,
 * the initials avatar when it doesn't (custom tokens, unknown chains,
 * no network). The avatar sits underneath while the logo loads, so
 * the row never shows a blank gap; the fallback is the design, not
 * an error state. BTC/SOL rows (sentinel chainIds) render their
 * bundled brand marks instead (S6). Native assets of built-in
 * chains render the bundled official chain logo instead (V13) —
 * the same PNG the CDN path below would fetch for the original
 * six chains, so the mark is unchanged, only its source; ERC-20
 * tokens keep the CDN-over-initials path untouched.
 *
 * RP2-3: ERC-20s walk the [TokenIconPolicy] fallback chain —
 * Trust Wallet, then [dexImageUrl] (the DexScreener pair image
 * the price/market models surface for this token, when they
 * have one), then the avatar. The stage advances on each
 * error and is remembered per candidate set: a miss is a
 * recorded state in the chain, never a silent swallow.
 */
@Composable
fun TokenIcon(
    symbol: String,
    chainId: Long,
    contract: String?,
    iconSize: androidx.compose.ui.unit.Dp = SizeTokens.TokenDisc,
    dexImageUrl: String? = null,
    // D11: set by TokenIconWithBadge — the monogram shifts
    // clear of the corner badge instead of sitting under it.
    badgeClearance: Boolean = false,
) {
    BrandIcons.markFor(chainId)?.let { mark ->
        BrandIconTile(mark, iconSize)
        return
    }
    if (contract == null) {
        ChainIcons.logoFor(chainId)?.let { logo ->
            ChainLogoTile(logo, chainId, iconSize)
            return
        }
    }
    // Makeover V: registry family logo, contract-keyed.
    com.bawa.wallet.tokens.BundledTokenIcons.familyFor(chainId, contract)
        ?.let { family ->
            FamilyIconTile(family, iconSize)
            return
        }
    // CORE-065: wrapped-native tokens use the bundled chain
    // mark (offline, no CDN); everything else is cache-first.
    com.bawa.wallet.tokens.BundledTokenIcons.bundledChainLogoFor(symbol, chainId)
        ?.let { logoChain ->
            ChainIcons.logoFor(logoChain)?.let { logo ->
                ChainLogoTile(logo, logoChain, iconSize)
                return
            }
        }
    // D6 perf: candidates + request are remembered, and the
    // decode is bounded like the NFT path (QA-009). The disc
    // is at most 48dp, so 160px covers 3x density; an
    // unbounded request decoded the CDN original (512px+)
    // for every row and rebuilt the request object on every
    // recomposition, restarting Coil's comparison each time.
    val candidates = remember(chainId, contract, dexImageUrl) {
        TokenIconPolicy.candidates(chainId, contract, dexImageUrl)
    }
    var stage by remember(candidates) { mutableStateOf(0) }
    Box(modifier = Modifier.size(iconSize), contentAlignment = Alignment.Center) {
        val current = candidates.getOrNull(stage)
        var logoReady by remember(current) { mutableStateOf(false) }
        // Transparent parts of a loaded logo should never reveal the initials.
        if (!logoReady) {
            TokenAvatar(symbol, chainId, avatarSize = iconSize, badgeClearance = badgeClearance)
        }
        if (current != null) {
            val context = androidx.compose.ui.platform.LocalContext.current
            val request = remember(current) {
                coil.request.ImageRequest.Builder(context)
                    .data(current)
                    .size(coil.size.Size(160, 160))
                    .precision(coil.size.Precision.INEXACT)
                    .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                    .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                    .networkCachePolicy(coil.request.CachePolicy.ENABLED)
                    .build()
            }
            coil.compose.AsyncImage(
                // CORE-065 cache-first: a disk/memory-cached
                // icon is served without network revalidation;
                // the network is only for a first fetch.
                model = request,
                contentDescription = null,
                modifier = Modifier.size(iconSize).clip(CircleShape),
                onSuccess = { logoReady = true },
                onError = { stage = TokenIconPolicy.nextStage(stage, candidates.size) },
            )
        }
    }
}

/**
 * G1: [TokenIcon] with the network badge at bottom-end, a
 * surface ring around the chain colour — never an invented
 * logo. The BTC/SOL brand tiles carry no badge: the tile IS
 * the network mark, and badging it would double-mark the row.
 *
 * VR-3 (visual redesign spec section 3.2): a native asset on
 * a logo chain carries no badge either — [TokenIcon] renders
 * the chain's official mark itself as the row's disc, and the
 * badge would print the same mark a second time at the
 * corner. One mark per row: the badge remains for what it
 * exists for, telling the network of a token whose own icon
 * is not the network's mark (ERC-20s, and natives of chains
 * with no bundled logo).
 */
@Composable
fun TokenIconWithBadge(
    symbol: String,
    chainId: Long,
    contract: String?,
    iconSize: androidx.compose.ui.unit.Dp = SizeTokens.TokenDisc,
    dexImageUrl: String? = null,
) {
    if (BrandIcons.markFor(chainId) != null) {
        TokenIcon(symbol, chainId, contract, iconSize, dexImageUrl)
        return
    }
    if (contract == null && ChainIcons.logoFor(chainId) != null) {
        TokenIcon(symbol, chainId, contract, iconSize, dexImageUrl)
        return
    }
    Box(modifier = Modifier.size(iconSize)) {
        TokenIcon(symbol, chainId, contract, iconSize, dexImageUrl, badgeClearance = true)
        Box(
            modifier = Modifier
                .size(minOf(SizeTokens.TokenBadge, iconSize / 2))
                .align(Alignment.BottomEnd)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface)
                .testTag("token-icon-badge"),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize().padding(SizeTokens.RingStroke)
                    .clip(CircleShape)
                    .background(
                    ChainColors.forChain(chainId).let {
                        if (it == com.bawa.wallet.ui.theme.SemanticColors.Muted) {
                            BrandColors.HeroMid
                        } else {
                            it
                        }
                    },
                ),
            )
        }
    }
}

/**
 * Token avatar: symbol initials on a SOLID identity disc —
 * the last resort of the TokenIconPolicy fallback chain, for
 * tokens no source has a logo for.
 *
 * Step 4 round 2: the pale tint disc + chain ring (VR-3
 * form) read washed in populated captures — the swap
 * picker's "US" disc was the register case. The disc is
 * now the per-symbol palette slot at full strength (the
 * stablecoins take their published brand colour), the
 * monogram is DiscColors.onDisc (measured >=4.5:1 on
 * every fill), and the ring is gone (border budget).
 * Network identity stays where it already lived: the
 * corner badge dot and the row's network name.
 */
@Composable
fun TokenAvatar(
    symbol: String,
    chainId: Long,
    avatarSize: androidx.compose.ui.unit.Dp = SizeTokens.TokenDisc,
    badgeClearance: Boolean = false,
) {
    val fill = com.bawa.wallet.ui.theme.TokenAccentColors
        .forSymbol(symbol)
        ?: com.bawa.wallet.ui.theme.AllocationColors.Palette[
            TokenIconPolicy.discPaletteIndex(
                symbol,
                com.bawa.wallet.ui.theme.AllocationColors.Palette.size,
            ),
        ]
    // This is artwork inside a fixed-size disc, not a second ticker label.
    // Bound the glyphs in physical space even when the row text scales up.
    val glyphSize = with(LocalDensity.current) {
        val width = if (badgeClearance) avatarSize - Spacing.xs else avatarSize
        minOf(TokenIconPolicy.monogramSp(symbol, avatarSize.value), (width / 2.25f).toSp().value).sp
    }
    Box(
        modifier = Modifier
            .size(avatarSize)
            // Test pin only: the disc's presence is assertable
            // without resurrecting the monogram as a label.
            // The tag must live INSIDE the clear block: a
            // .testTag after clearAndSetSemantics is a
            // descendant semantics node and the clear wipes
            // it from the merged tree (VR3 counted 0 of 4).
            .clearAndSetSemantics {
                this[SemanticsProperties.TestTag] = "token-avatar"
            }
            .clip(CircleShape)
            .background(fill),
        contentAlignment = Alignment.Center,
    ) {
        // Wave30: Box ground content ink explicit.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides com.bawa.wallet.ui.theme.DiscColors.onDisc(fill),
        ) {
        Text(
            symbol.take(2).uppercase(),
            // QA-020: the monogram scales to its badge
            // (TokenIconPolicy.monogramSp) and never wraps.
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = glyphSize,
                lineHeight = glyphSize * 1.2f,
            ),
            fontWeight = FontWeight.Bold,
            // D11: with a corner badge the second initial
            // sat under the badge dot (Monad "MO", Search
            // capture); shift the monogram up-left clear.
            modifier = if (badgeClearance) {
                Modifier.padding(end = Spacing.xs, bottom = Spacing.xs)
            } else {
                Modifier
            },
            maxLines = 1,
            softWrap = false,
            color = com.bawa.wallet.ui.theme.DiscColors.onDisc(fill),
        )
        }
    }
}

/**
 * F0 wrappers: implementations moved to HouseKit (the one
 * kit home) — WarningBanner→HouseBanner, InfoRow→
 * HouseInfoRow, SectionLabel→HouseSectionLabel,
 * StatusChip→HouseStatusPill (ChipTone moved with it,
 * same package/name), PickerField→HousePickerField.
 * Signatures kept so callers migrate section by section;
 * no duplicate implementation remains here for these five.
 * What stays implemented in this file is separate
 * vocabulary: chain/token identity art, mascot devices,
 * empty-state art (recorded in f0-foundation.md).
 */
// B7: the ONLY wrappers left in Widgets — frozen
// Defense.kt (verify.sh stage 0) still calls SectionLabel,
// StatusChip and the legacy TextButton (same-package
// resolution, no import in the frozen file), so they
// cannot be deleted without touching a frozen file.
// Everything else migrated to HouseKit; UiKit2.kt deleted.
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) =
    HouseSectionLabel(text, modifier)

@Composable
fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier.heightIn(
        min = com.bawa.wallet.ui.theme.SizeTokens.TouchTarget,
    ),
    content: @Composable () -> Unit,
) {
    // F0: frozen Defense's back/action rows take the house
    // text-action species (primary ink, control radius).
    androidx.compose.material3.TextButton(
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
            contentColor = MaterialTheme.colorScheme.primary,
        ),
        content = { content() },
    )
}

@Composable
fun StatusChip(
    text: String,
    tone: ChipTone = ChipTone.NEUTRAL,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) = HouseStatusPill(text, tone, modifier, onClick)

/**
 * VR-6: the hero gradient as a brush — the three specced
 * stops (visual redesign spec section 2.4), shared by the
 * brand-moment devices below. The hero itself and the
 * Receive frame build their own instances of the same
 * stops; this helper is the mascot devices' single source.
 */
fun heroGradientBrush(): Brush = Brush.linearGradient(
    // F0: controlled indigo-violet hero gradient with a
    // diagonal light fall; white text clears 4.5:1 on
    // every stop (ChainAccentTest). Brand moments only,
    // never signing/safety surfaces.
    colors = listOf(BrandColors.HeroStart, BrandColors.HeroMid, BrandColors.HeroEnd),
    start = androidx.compose.ui.geometry.Offset.Zero,
    end = androidx.compose.ui.geometry.Offset.Infinite,
)

/**
 * The wallet mark (ICON-QR: drawn wallet replaces the owl).
 * Art ships on white, so it always sits in a white rounded card —
 * deliberate on both themes. Per DESIGN.md the mascot appears on
 * Persuade/empty/success surfaces only, never inside send/swap
 * review or seed-handling flows.
 */
@Composable
fun Mascot(
    size: androidx.compose.ui.unit.Dp = SizeTokens.MascotArt,
    // BH-S22: decorative inside a labelled merged tile
    // (app-icon picker) — variant name is the label.
    decorative: Boolean = false,
) {
    // The drawn face whole on transparent ground
    // (wallet_splash, clean alpha); no white card.
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(
            com.bawa.wallet.R.drawable.wallet_splash,
        ),
        contentDescription = if (decorative) null
            else stringResource(R.string.widgets_wallet_logo),
        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        modifier = Modifier.size(width = size, height = size), // ICON-QR wallet art, square
    )
}

/**
 * MK-2 (teardown move 6): the animated wallet-mark moment — the same
 * [Mascot] card with a Compose-native entrance (scale + fade on
 * the V1 Motion tokens) settling into a gentle idle bob.
 * Reduced motion (animator scale 0, the V1 rule) renders the
 * static final state: full size, full alpha, no bob — the
 * Animatable starts AT its final value and the infinite
 * transition's bob value is never applied (the transition
 * itself is hoisted unconditionally, F-02). Used at Unlock, the onboarding
 * welcome and the result screen's CONFIRMED state; never inside
 * a signing or seed surface (the Phase-2 mascot rule stands).
 *
 * VR-6 (spec section 3.7): [medallion] seats the mascot card
 * in the hero-gradient ring — the StyledQr v2 medallion's
 * device (a 2 dp gradient rim in the card's own shape, the
 * VR-4 frame construction) — so the ring is part of the
 * animated content and scales, fades and bobs with the mark
 * as one emblem. It is opt-in per call site: the default
 * renders the shipped plain card byte-identically, and only
 * the brand-moment sites (Welcome, Unlock) pass it.
 */
@Composable
fun AnimatedMascot(
    size: androidx.compose.ui.unit.Dp = SizeTokens.MascotArt,
    medallion: Boolean = false,
) {
    val animatorScale = com.bawa.wallet.ui.LocalAnimatorScale.current
    val reduced = com.bawa.wallet.ui.Motion.isReduced(animatorScale)
    val scale = remember { androidx.compose.animation.core.Animatable(if (reduced) 1f else 0.86f) }
    val alpha = remember { androidx.compose.animation.core.Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) {
        if (!reduced) {
            launch {
                scale.animateTo(
                    1f,
                    androidx.compose.animation.core.tween(
                        durationMillis = com.bawa.wallet.ui.Motion.effectiveMs(
                            com.bawa.wallet.ui.Motion.CONTENT_MS, animatorScale,
                        ),
                        easing = com.bawa.wallet.ui.Motion.EnterEasing,
                    ),
                )
            }
            launch {
                alpha.animateTo(
                    1f,
                    androidx.compose.animation.core.tween(
                        durationMillis = com.bawa.wallet.ui.Motion.effectiveMs(
                            com.bawa.wallet.ui.Motion.CONTENT_MS, animatorScale,
                        ),
                        easing = com.bawa.wallet.ui.Motion.EnterEasing,
                    ),
                )
            }
        }
    }
    // F-02 (deep-level ui-screens-LZ): the infinite transition
    // is hoisted UNCONDITIONALLY — Compose requires an identical
    // hook sequence per composition, and calling
    // rememberInfiniteTransition only on the non-reduced branch
    // meant an animator-scale flip while this mascot was
    // composed (Welcome, Unlock, result CONFIRMED) mismatched
    // the slot table and could crash composition. Only the
    // transition's USE is gated: under reduced motion the bob
    // value is never applied, so both modes render exactly as
    // before (full size, full alpha, no bob when reduced).
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "mascot-bob")
    val bobValue by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(
                durationMillis = com.bawa.wallet.ui.Motion.effectiveMs(
                    com.bawa.wallet.ui.Motion.BRAND_MS, animatorScale,
                ),
                easing = com.bawa.wallet.ui.Motion.EnterEasing,
            ),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "mascot-bob-value",
    )
    val bob = if (reduced) 0f else bobValue
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .graphicsLayer {
                scaleX = if (reduced) 1f else scale.value
                scaleY = if (reduced) 1f else scale.value
                this.alpha = if (reduced) 1f else alpha.value
                translationY = -bob * (Spacing.md / 2).toPx()
                // ICON-QR: gentle wallet tilt, video-like but
                // subtle; static under reduced motion.
                rotationZ = if (reduced) 0f else (bob - 0.5f) * 2.4f
            },
    ) {
        Mascot(size)
        if (!reduced) {
            // Sparkle layer: three 4-point stars twinkling
            // out of phase around the wallet (Compose-drawn,
            // no video file). Decorative only.
            val sparkle = com.bawa.wallet.ui.theme.MascotColors.Sparkle
            androidx.compose.foundation.Canvas(
                modifier = Modifier.size(size * 1.18f),
            ) {
                val spots = listOf(
                    Triple(0.08f, 0.18f, 0.055f),
                    Triple(0.93f, 0.30f, 0.045f),
                    Triple(0.86f, 0.88f, 0.06f),
                )
                spots.forEachIndexed { i, (fx, fy, fr) ->
                    val phase = ((bobValue + i * 0.33f) % 1f)
                    val tw = kotlin.math.sin(phase * Math.PI).toFloat()
                    val r = this.size.width * fr * (0.55f + 0.45f * tw)
                    val cx = this.size.width * fx
                    val cy = this.size.height * fy
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(cx, cy - r)
                        quadraticTo(cx, cy, cx + r, cy)
                        quadraticTo(cx, cy, cx, cy + r)
                        quadraticTo(cx, cy, cx - r, cy)
                        quadraticTo(cx, cy, cx, cy - r)
                        close()
                    }
                    val twinkle = 0.25f + 0.75f * tw
                    drawPath(path, sparkle, alpha = twinkle)
                }
            }
        }
    }
}

/**
 * VR-6 (spec sections 2.4 and 3.7): the CONFIRMED result
 * beat — the animated mascot seated on the hero gradient
 * itself, a gradient disc behind the white card (the
 * proportions of the unlock medallion VU5 shipped: the
 * disc is the card plus 24 dp). This is the one result
 * state that gets the brand backing; PENDING and FAILED
 * never compose it, so their flat rendering is structural,
 * not a call-site discipline. The success chime is not
 * part of this device — it stays with the result screen's
 * own SuccessBeat wiring, untouched.
 */
@Composable
fun GradientBackedMascot(size: androidx.compose.ui.unit.Dp = SizeTokens.MascotArtSmall) {
    Box(
        modifier = Modifier
            .size(size + Spacing.xl)
            .clip(CircleShape)
            .background(heroGradientBrush())
            .testTag("mascot-gradient-backing"),
        contentAlignment = Alignment.Center,
    ) {
        // Wave30: Box ground content ink explicit.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides com.bawa.wallet.ui.theme.OverlayColors.OnBrand,
        ) {
        AnimatedMascot(size)
        }
    }
}

/**
 * MK-2 (teardown move 7): the from→to arrow for review
 * surfaces — a plain drawn arrow between two discs (a token
 * medallion, an address identicon). Drawn, not an icon font
 * glyph, so it carries no semantics of its own: the words and
 * the AddressBlock beside it carry the meaning.
 */
@Composable
fun FromToArrow() {
    // Wave17: direction arrow full ink identity.
    val color = MaterialTheme.colorScheme.onSurface
    androidx.compose.foundation.Canvas(modifier = Modifier.size(width = SizeTokens.ArrowWidth, height = SizeTokens.ArrowHeight)) {
        val midY = size.height / 2f
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(1f, midY),
            end = androidx.compose.ui.geometry.Offset(size.width - 5f, midY),
            strokeWidth = 2.5f,
        )
        val head = 5.5f
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(size.width - 5f - head, midY - head),
            end = androidx.compose.ui.geometry.Offset(size.width - 1f, midY),
            strokeWidth = 2.5f,
        )
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(size.width - 5f - head, midY + head),
            end = androidx.compose.ui.geometry.Offset(size.width - 1f, midY),
            strokeWidth = 2.5f,
        )
    }
}

/** MK-2 (teardown move 5): the bespoke empty-state scenes. */
enum class EmptyScene {
    ACTIVITY, SEARCH, POSITIONS, APPROVALS, WATCH,
    // RSRCH-227 set completion: appended so existing
    // SceneTint cycle assignments are unchanged.
    CONTACTS, COLLECTIBLES, ALERTS, ASSETS,
    // R3 (gap #6): the three contexts the set never
    // covered — no balance, offline, error. Appended so
    // existing SceneTint cycle assignments are unchanged.
    BALANCE, OFFLINE, ERROR,
}

/** Decorative empty-state art. Only the tinted ground is circular;
 * the wallet mark must fit whole inside it. */
@Composable
fun EmptyStateArt(scene: EmptyScene, size: androidx.compose.ui.unit.Dp = SizeTokens.MascotArtSmall) {
    // ICON-QR: drawn wallet mark — the old glossy scene
    // rasters retire; tint disc + words carry context.
    val res = when (scene) {
        EmptyScene.ACTIVITY, EmptyScene.SEARCH,
        EmptyScene.POSITIONS, EmptyScene.APPROVALS,
        EmptyScene.WATCH -> com.bawa.wallet.R.drawable.wallet_splash
        // RSRCH-227: drawn duotone scenes, no raster.
        EmptyScene.CONTACTS, EmptyScene.COLLECTIBLES,
        EmptyScene.ALERTS, EmptyScene.ASSETS,
        EmptyScene.BALANCE, EmptyScene.OFFLINE,
        EmptyScene.ERROR -> null
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(SceneTintColors.groundFor(SceneTintPolicy.tintFor(scene)))
            .testTag("empty-state-disc"),
        contentAlignment = Alignment.Center,
    ) {
        // Wave30: Box ground content ink explicit.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface,
        ) {
        if (res == null) {
            EmptySceneGlyph(scene, size - Spacing.md)
            return@CompositionLocalProvider
        }
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(res),
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            modifier = Modifier.size(size - Spacing.md),
        )
        }
    }
}

/**
 * RSRCH-227: duotone empty scenes drawn in house style
 * (primary + primaryContainer, token colours only) for
 * surfaces the raster set never covered. Decorative:
 * words beside it carry the meaning.
 */
@Composable
private fun EmptySceneGlyph(scene: EmptyScene, size: androidx.compose.ui.unit.Dp) {
    val primary = MaterialTheme.colorScheme.primary
    val soft = MaterialTheme.colorScheme.primaryContainer
    androidx.compose.foundation.Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val cx = w / 2f; val cy = h / 2f; val u = w / 100f
        when (scene) {
            EmptyScene.CONTACTS -> {
                drawCircle(soft, 26f * u, androidx.compose.ui.geometry.Offset(cx, cy - 14f * u))
                drawCircle(primary, 13f * u, androidx.compose.ui.geometry.Offset(cx, cy - 14f * u))
                drawArc(primary, 180f, 180f, true,
                    androidx.compose.ui.geometry.Offset(cx - 24f * u, cy + 2f * u),
                    androidx.compose.ui.geometry.Size(48f * u, 40f * u))
            }
            EmptyScene.COLLECTIBLES -> {
                drawRoundRect(soft, androidx.compose.ui.geometry.Offset(cx - 28f * u, cy - 28f * u),
                    androidx.compose.ui.geometry.Size(56f * u, 56f * u),
                    androidx.compose.ui.geometry.CornerRadius(10f * u))
                drawCircle(primary, 10f * u, androidx.compose.ui.geometry.Offset(cx - 10f * u, cy - 10f * u))
                drawLine(primary, androidx.compose.ui.geometry.Offset(cx - 24f * u, cy + 22f * u),
                    androidx.compose.ui.geometry.Offset(cx - 4f * u, cy + 2f * u), 6f * u)
                drawLine(primary, androidx.compose.ui.geometry.Offset(cx - 4f * u, cy + 2f * u),
                    androidx.compose.ui.geometry.Offset(cx + 12f * u, cy + 16f * u), 6f * u)
                drawLine(primary, androidx.compose.ui.geometry.Offset(cx + 12f * u, cy + 16f * u),
                    androidx.compose.ui.geometry.Offset(cx + 24f * u, cy + 4f * u), 6f * u)
            }
            EmptyScene.ALERTS -> {
                drawArc(primary, 180f, 180f, true,
                    androidx.compose.ui.geometry.Offset(cx - 22f * u, cy - 30f * u),
                    androidx.compose.ui.geometry.Size(44f * u, 52f * u))
                drawRect(primary, androidx.compose.ui.geometry.Offset(cx - 26f * u, cy + 8f * u),
                    androidx.compose.ui.geometry.Size(52f * u, 7f * u))
                drawCircle(soft, 8f * u, androidx.compose.ui.geometry.Offset(cx, cy + 26f * u))
                drawCircle(primary, 5f * u, androidx.compose.ui.geometry.Offset(cx, cy - 34f * u))
            }
            EmptyScene.BALANCE, EmptyScene.OFFLINE, EmptyScene.ERROR -> {
                // R3 (gap #6): the mascot's spectacles — two
                // rings, bridge, pupils — over one context
                // object. One hand with the drawn set above:
                // primary + primaryContainer, token colours,
                // transparent ground (the tint disc is the
                // caller's, as every scene).
                val ring = 15f * u
                val eyeY = cy - 18f * u
                listOf(cx - 17f * u, cx + 17f * u).forEach { ex ->
                    drawCircle(soft, ring, androidx.compose.ui.geometry.Offset(ex, eyeY))
                    drawCircle(
                        primary, ring,
                        androidx.compose.ui.geometry.Offset(ex, eyeY),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(5f * u),
                    )
                    drawCircle(primary, 5f * u, androidx.compose.ui.geometry.Offset(ex, eyeY))
                }
                drawLine(
                    primary,
                    androidx.compose.ui.geometry.Offset(cx - 2f * u, eyeY),
                    androidx.compose.ui.geometry.Offset(cx + 2f * u, eyeY),
                    5f * u,
                )
                when (scene) {
                    EmptyScene.BALANCE -> {
                        // An empty coin: ring, no fill figure.
                        drawCircle(
                            primary, 13f * u,
                            androidx.compose.ui.geometry.Offset(cx, cy + 24f * u),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(5f * u),
                        )
                        drawCircle(soft, 5f * u, androidx.compose.ui.geometry.Offset(cx, cy + 24f * u))
                    }
                    EmptyScene.OFFLINE -> {
                        // Signal arcs, struck through.
                        listOf(20f, 12f).forEach { r ->
                            drawArc(
                                primary, 215f, 110f, false,
                                androidx.compose.ui.geometry.Offset(cx - r * u, cy + 26f * u - r * u),
                                androidx.compose.ui.geometry.Size(2 * r * u, 2 * r * u),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(5f * u),
                            )
                        }
                        drawCircle(primary, 4f * u, androidx.compose.ui.geometry.Offset(cx, cy + 28f * u))
                        drawLine(
                            primary,
                            androidx.compose.ui.geometry.Offset(cx - 20f * u, cy + 8f * u),
                            androidx.compose.ui.geometry.Offset(cx + 20f * u, cy + 36f * u),
                            5f * u,
                        )
                    }
                    else -> {
                        // Error: a warning disc + exclamation.
                        drawCircle(soft, 14f * u, androidx.compose.ui.geometry.Offset(cx, cy + 24f * u))
                        drawLine(
                            primary,
                            androidx.compose.ui.geometry.Offset(cx, cy + 15f * u),
                            androidx.compose.ui.geometry.Offset(cx, cy + 27f * u),
                            6f * u,
                        )
                        drawCircle(primary, 3.5f * u, androidx.compose.ui.geometry.Offset(cx, cy + 33f * u))
                    }
                }
            }
            else -> { // ASSETS: stacked coins
                drawCircle(soft, 24f * u, androidx.compose.ui.geometry.Offset(cx - 12f * u, cy + 10f * u))
                drawCircle(primary, 24f * u, androidx.compose.ui.geometry.Offset(cx + 12f * u, cy - 10f * u))
                drawCircle(soft, 11f * u, androidx.compose.ui.geometry.Offset(cx + 12f * u, cy - 10f * u))
            }
        }
    }
}

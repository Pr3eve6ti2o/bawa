package com.bawa.wallet.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.bawa.wallet.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Bawa wallet design tokens (B13, from the top-wallet research:
 * Rainbow's semantic-token discipline + MetaMask's one-component-per-role).
 * Components use MaterialTheme roles or the semantic colours below —
 * never raw hex outside this file.
 *
 * Makeover IV F0 — "ink, light, figures" (makeover4/PLAN.md
 * §3): the lavender outline-box system is replaced, not
 * recoloured. Light = warm porcelain page, pure-white filled
 * groups, deep warm ink. Dark = deep ink-navy page, lifted
 * blue-grey groups. Fill separates groups; borders survive
 * only on fields, selection, QR and safety emphasis. Indigo
 * is the brand/hero colour, asset colour is content, and
 * onSurfaceVariant is a darker metadata ink, not the default
 * grey voice. Template drivers: Forma C1 token/structure
 * discipline, Whollet/Otto/BlueWallet crypto patterns,
 * Pekwerike/Faiz hero energy (idea-only). No template code,
 * brand or assets lifted.
 */

private val LightScheme = lightColorScheme(
    primary = Color(0xFF111111), // anatomy: black primary pill
    onPrimary = Color.White,
    // Makeover II: containers are quiet selection grounds,
    // not lavender decoration. Explicit roles stop Material
    // defaults reintroducing the old pastel system.
    primaryContainer = Color(0xFFE9E9E9),
    onPrimaryContainer = Color(0xFF111111),
    secondaryContainer = Color(0xFFEFEFEF),
    onSecondaryContainer = Color(0xFF111111),
    tertiaryContainer = Color(0xFFEFEFEF),
    onTertiaryContainer = Color(0xFF111111),
    // MK-3: the light ladder — the dark ladder's mirror. The
    // grounds step DOWN from white in the same indigo hue
    // (page → raised → row → sheet → hairline), tinted rather
    // than neutral grey, so both themes are one system.
    background = DepthColors.PageLight,
    surface = DepthColors.RaisedLight,
    surfaceVariant = Color(0xFFDEDEDE), // REDO C1 ground >=1.35:1 vs page
    onSurface = Color(0xFF0A0A0A),
    onSurfaceVariant = Color(0xFF595959),
    outline = Color(0xFFC9C9C9),
    error = Color(0xFFB3261E),
    // R1: alert-chip ground (HouseStatusChip) — was M3 default pink, off-ladder.
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    // G6 (GPT-06 §3): a real divider role, not the
    // surfaceVariant hairline — plus surfaceContainer for
    // sheets/dialogs and the prescribed 40% scrim. (Hexes
    // re-stepped by MK-3; the roles are G6's.)
    outlineVariant = DepthColors.HairlineLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = DepthColors.SheetLight,
    surfaceContainerHigh = Color(0xFFF0F0F0),
    surfaceContainerHighest = Color(0xFFE9E9E9),
    inverseSurface = Color(0xFF111111),
    inverseOnSurface = Color(0xFFFFFFFF),
    inversePrimary = Color(0xFFFFFFFF),
    scrim = DepthColors.ScrimLight,
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFFFFFFF), // anatomy dark: white primary
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF2A2A2A),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF1E1E1E),
    onSecondaryContainer = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF1E1E1E),
    onTertiaryContainer = Color(0xFFFFFFFF),
    // MK-3: the one-hue tonal ladder. Every ground is a
    // lightness step in the brand indigo hue (~243°) — the
    // step STRUCTURE is the reference deep teardown's R1 input
    // (deepest step = splash; card/row separation by tone
    // step, the widget-proven pair), the hexes are ours.
    // Steps: splash #06060E → page #0B0B17 → raised #12121F
    // → row #1B1B2B → sheet #242438 → hairline #30304C.
    background = DepthColors.PageDark,
    surface = DepthColors.RaisedDark,
    surfaceVariant = Color(0xFF2A2A44), // REDO C1 ground
    onSurface = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFF9A9A9A),
    outline = Color(0xFF3A3A3A),
    error = Color(0xFFF2B8B5),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    // G6 (GPT-06 §3): a real divider role (the surfaceVariant
    // hairline was borderline invisible) and surfaceContainer
    // for sheets/dialogs; scrim 70% black. (Hexes re-stepped
    // by MK-3; the roles are G6's.)
    outlineVariant = DepthColors.HairlineDark,
    surfaceContainerLowest = DepthColors.PageDark,
    surfaceContainerLow = DepthColors.RaisedDark,
    surfaceContainer = DepthColors.SheetDark,
    surfaceContainerHigh = Color(0xFF242438),
    surfaceContainerHighest = Color(0xFF2A2A2A),
    inverseSurface = Color(0xFFFFFFFF),
    inverseOnSurface = Color(0xFF000000),
    inversePrimary = Color(0xFF111111),
    scrim = DepthColors.ScrimDark,
)

/** Night: true-black OLED scheme (Bawa, 15 Dec 2026) —
 * page and surface are pure black, separation by hairline and
 * near-black containers only. Text roles keep >=4.5:1 on black. */
private val NightScheme = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF1A1A1A),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF111111),
    onSecondaryContainer = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF111111),
    onTertiaryContainer = Color(0xFFFFFFFF),
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceVariant = Color(0xFF262626), // REDO C1 ground
    onSurface = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFFB3B3B3),
    outline = Color(0xFF333333),
    error = Color(0xFFF2B8B5),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outlineVariant = Color(0xFF1F1F1F),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF050505),
    surfaceContainer = Color(0xFF0A0A0A),
    surfaceContainerHigh = Color(0xFF111111),
    surfaceContainerHighest = Color(0xFF1A1A1A),
    inverseSurface = Color(0xFFFFFFFF),
    inverseOnSurface = Color(0xFF000000),
    inversePrimary = Color(0xFF111111),
    scrim = Color(0xCC000000),
)

/**
 * DU-0 (deep-UI rebuild, spec §4.1): the four-rung depth ladder.
 * Depth is a closed scale named by role — never a per-screen
 * mood. Rung 0 is the page and its data rows; rung 1 is the one
 * widget a screen may carry (hero, QR card, position card);
 * rung 2 is anything that floats above the page (sheets,
 * dialogs, menus); rung 3 is the scrim behind rung 2. Rows are
 * separated by the hairline token (outlineVariant), never by a
 * filled grey box; in dark, depth is carried by these tone
 * steps, never by black shadow on near-black.
 *
 * The constants below pin the ladder's raw values — the
 * schemes above are built FROM them (DEEP-FIX DL-236: one
 * literal copy, not two), and DesignTokenTest pins the
 * ladder itself. Screens read depth
 * through the Material roles (background / surface /
 * surfaceContainer / scrim) or [depthColor]; the constants are
 * the contract, not a second palette.
 */
enum class Depth { FLAT, RAISED, SHEET, SCRIM }

object DepthColors {
    val PageLight = Color(0xFFFFFFFF)
    val PageDark = Color(0xFF0B0B17) // RETEST10H VA-04 indigo ladder (was pure black = Night)
    val PageNight = Color(0xFF000000)
    val RaisedNight = Color(0xFF000000)
    val SheetNight = Color(0xFF0A0A0A)
    val RaisedLight = Color(0xFFFFFFFF)
    val RaisedDark = Color(0xFF141422)
    val SheetLight = Color(0xFFF5F5F5)
    val SheetDark = Color(0xFF1E1E30)
    val HairlineLight = Color(0xFFE3E3E3)
    val HairlineDark = Color(0xFF2C2C44)
    val ScrimLight = Color(0x66000000)
    val ScrimDark = Color(0xB3000000)

    /**
     * MK-3 (teardown R7): the ladder's deepest step — the
     * native splash background, exactly. One value in both
     * themes: the splash is a brand moment, not a themed
     * surface (reference's LaunchTheme does the same, day and
     * night). values-v31/themes.xml carries this hex; this
     * constant is the contract the splash is checked against.
     */
    val Splash = Color(0xFF000000)
}

/** The current theme's surface colour for a ladder rung. */
@Composable
fun depthColor(depth: Depth): Color = when (depth) {
    Depth.FLAT -> MaterialTheme.colorScheme.background
    Depth.RAISED -> MaterialTheme.colorScheme.surface
    Depth.SHEET -> MaterialTheme.colorScheme.surfaceContainer
    Depth.SCRIM -> MaterialTheme.colorScheme.scrim
}

/**
 * Brand gradient stops for hero surfaces (U1; VU1 adds the mid
 * stop). VR-1 (visual redesign spec section 2.4): the stops are
 * now the specced three-stop family — deep indigo, indigo,
 * violet — with no magenta terminus (Bawa approved the
 * recommended defaults on 6 Dec 2026). White text clears
 * 4.5:1 on every stop (measured 11.42 / 6.29 / 5.70, pinned by
 * ChainAccentTest), and body-size hero text still sits on the
 * two darker stops per the existing hero text rule. Gradients
 * live at brand moments only, never on a signing or review
 * surface (spec section 2.4 hard rule). Token values only —
 * the consumers (hero, unlock) are unchanged.
 */
/**
 * Anatomy loop 3: segmented inactive label grey.
 * White pill + black active label in both themes;
 * inactive is grey on the grey track (BH-S24: track is
 * surfaceVariant #DEDEDE since REDO C1, so light ink is
 * #595959 = 5.21:1 on it; #666 measured 4.27:1. Dark
 * #9A9A9A on #2A2A44 = 4.93:1).
 * A named token, not onSurfaceVariant, so the OSV
 * share pin is not inflated by segment labels.
 */
object SegmentColors {
    val InactiveLight = Color(0xFF595959)
    val InactiveDark = Color(0xFF9A9A9A)
    // RETEST10H VA-15: the active segment pill pair, named
    // (was Color.White/Black re-typed at call sites).
    // Continuation VA-15: this pair is for the TRACKED
    // sliding control (white pill visible on the grey
    // track). HouseCompactSegment has no track, so its
    // active pill uses onSurface/surface — a white pill
    // there was invisible on the white page (loop3 eye
    // verdict). Two anatomies, each token-sourced; do not
    // force one pair onto both.
    val ActivePill = Color.White
    val OnActivePill = Color.Black
}

@Composable
fun segmentInactiveColor(): Color =
    // B13-01: the EFFECTIVE dark flag (LocalDarkTheme, the
    // VU4 pattern every sibling accessor uses), not the
    // system flag — forced Light on a dark system measured
    // 2.38:1 and forced Dark/Night on a light system
    // 2.90:1, under the 4.5:1 floor in both directions.
    if (LocalDarkTheme.current ?: isSystemInDarkTheme()) {
        SegmentColors.InactiveDark
    } else {
        SegmentColors.InactiveLight
    }

object BrandColors {
    val HeroStart = Color(0xFF312E81) // shipped QR/brand stop; doorway starts black in Onboarding
    val HeroMid = Color(0xFF4F46E5)
    val HeroEnd = Color(0xFF7C3AED)
    // Midnight launcher ground — mirrors
    // res/drawable/ic_launcher_background_midnight.xml
    // exactly, so the icon picker preview is the real icon.
    val MidnightGround = Color(0xFF0B0B17)
    // ICON-QR wallet-icon mint grounds (mirror launcher bg).
    val MintGround = Color(0xFFBFE3DA)
    val MintDeep = Color(0xFFA8D8CF)
}

/** Semantic colours that sit outside the Material scheme. */
object SemanticColors {
    /**
     * The original bright success green. MK-3: state surfaces
     * (CONFIRMED words, the result check, status chips) now
     * read the muted [SuccessColors] through [successColor];
     * this raw value remains only where it was already paired
     * as a chart movement colour in PriceChart — a G6-domain
     * leftover recorded in the MK-3 branch file, not a state
     * surface. New code must not take success from here.
     */
    @Deprecated(
        "State surfaces use successColor(); price movement uses " +
            "priceGainColor(); the hero P&L tint is SuccessOnBrand. " +
            "DL-238: the prohibition is in the API, not only prose.",
    )
    val Success = Color(0xFF2FBF71)

    /** The bright success green's one surviving job: text/tint
     *  on the indigo hero gradient, where the muted state green
     *  and the light gain green both fail contrast. Same value
     *  the deprecated [Success] carried. */
    val SuccessOnBrand = Color(0xFF2FBF71)
    val Warning = Color(0xFFE8A33D)
    val Muted = Color(0xFF8A8F98)
}

/**
 * MK-3 (reference deep teardown R3): the muted success green.
 * reference's widget-proven #5C8678 is the character reference —
 * desaturated, calm, a state colour that doesn't shout — but
 * the raw hex fails our floor as text on its own 14% chip
 * composite in dark (4.19:1) and everywhere in light
 * (3.83:1), so each theme takes a sibling in the same hue
 * family (~157–163°): light deepened to #3E6B57, dark
 * lightened to #679C85. Both clear 4.5:1 as text on page,
 * raised, and their StatusChip composites — pinned with the
 * ratios by DesignTokenTest. This token is for success
 * STATES and accents; price movement stays [PriceColors]
 * (the G6 split is untouched).
 */
object SuccessColors {
    val SuccessLight = Color(0xFF3A6652)
    val SuccessDark = Color(0xFF77B39B)
}

/**
 * QA2-006: the warning amber as TEXT. The raw
 * [SemanticColors.Warning] (#E8A33D) is the banner's tint and
 * icon colour, but as text on its own 16%-alpha composite it
 * measured 1.5–1.9:1 in the light theme — far under the
 * 4.5:1 floor — while passing in dark (5.2–7.1:1). Following
 * the SuccessColors pattern, each theme takes its own value
 * in the same hue family (~37°): light deepened to #7C4D03
 * (6.06:1 page / 6.38:1 raised / 5.01:1 sheet, on the
 * Warning@16% composites), dark keeps the raw amber
 * unchanged, so dark rendering is byte-identical to before.
 * DesignTokenTest pins both. The banner's background tint
 * and wording are untouched — only its text colour resolves
 * through [warningColor].
 */
object WarningColors {
    val WarningLight = Color(0xFF7C4D03)
    val WarningDark = Color(0xFFE8A33D)
}

/**
 * G6 (GPT-06 §3): price-movement colours, split from the state
 * colours. Gain/loss describe market movement only — they are
 * never used for confirmed/failed states (that's [SemanticColors.Success]
 * and the scheme error), and success/error are never used for
 * price movement (the ChangePill borrowed the error red for
 * losses until this split). Values differ per theme, so screens
 * read them through the composable accessors below, never the
 * raw constants.
 */
object PriceColors {
    // Light variants darkened 3 Dec 2026 (G6 addendum): the
    // GPT-06 §3 hexes (#1FA87A / #D93A4E) measured 2.57:1 /
    // 3.66:1 against the ChangePill's own 12%-alpha composite
    // in light theme — below the 4.5:1 floor. Same hues
    // (159.9° / 352.5°), lower lightness: #157454 measures
    // 4.67:1 and #C02539 4.66:1 on that composite (worst of the
    // background/surface grounds). Dark values are unchanged —
    // they already pass (6.31:1 / 4.50:1 on the dark pill
    // composite). DesignTokenTest pins all four + the ratios.
    val GainLight = Color(0xFF157454)
    val GainDark = Color(0xFF20C080)
    val LossLight = Color(0xFFC02539)
    val LossDark = Color(0xFFF05060)
}

/**
 * VU4: the EFFECTIVE dark flag for the composition — the user's
 * appearance choice already resolved against the system setting
 * by the theme. Null outside BawaWalletTheme (fixture
 * harnesses that read the price colours without the theme keep
 * the pre-VU4 system behaviour via the fallback in the
 * accessors below).
 */
val LocalDarkTheme = androidx.compose.runtime.compositionLocalOf<Boolean?> { null }

/** Anatomy package (VH-501): Night is distinct from Dark
 *  for per-theme pressed grounds; BawaWalletTheme
 *  provides it beside [LocalDarkTheme]. */
val LocalNightTheme = androidx.compose.runtime.compositionLocalOf<Boolean> { false }

/** The current theme's gain colour (price up). */
@Composable
fun priceGainColor(): Color =
    if (LocalDarkTheme.current ?: isSystemInDarkTheme()) PriceColors.GainDark else PriceColors.GainLight

/** The current theme's loss colour (price down). */
@Composable
fun priceLossColor(): Color =
    if (LocalDarkTheme.current ?: isSystemInDarkTheme()) PriceColors.LossDark else PriceColors.LossLight

/** The current theme's muted success colour (MK-3 states). */
@Composable
fun successColor(): Color =
    if (LocalDarkTheme.current ?: isSystemInDarkTheme()) SuccessColors.SuccessDark else SuccessColors.SuccessLight

/** The current theme's warning colour for TEXT (QA2-006). */
@Composable
fun warningColor(): Color =
    if (LocalDarkTheme.current ?: isSystemInDarkTheme()) WarningColors.WarningDark else WarningColors.WarningLight

/**
 * Per-chain brand accents (Rainbow pattern: chain identity by
 * colour). VR-1 (visual redesign spec section 2.2) completes
 * the set to all 14 networks: the six shipped EVM accents, the
 * published Avalanche / Bitcoin / Solana brand colours, and
 * the five candidates the spec left to verify at build —
 * pinned by sampling the byte-verified official logo PNGs in
 * res/drawable-nodpi (SHA-256 inventory in
 * CHAIN-LOGO-MAPPING.md; sampling evidence in
 * branches/VR-1-accents.md):
 *
 * - Gnosis: the mark is a green glyph on white; its flat
 *   colour samples to exactly #04795C (the shipped candidate
 *   #04795B was one blue unit off and is corrected).
 * - zkSync Era: the mark is two flat tones, #4E529A and
 *   #8C8DFC. The dominant tone #4E529A is the accent (a
 *   chain-colour registry independently pairs the two sampled
 *   tones as the chain base and light values); the shipped
 *   candidate had taken the light tone as the accent.
 * - Scroll: a dark mark on a cream parchment field; the only
 *   saturated colour in the artwork samples to #EBC28E. Per
 *   the spec it is a FILL colour only, never a text colour —
 *   [textFor] returns null for Scroll in both themes. The old
 *   #E8A33D was the SemanticColors.Warning value standing in
 *   as a placeholder and is retired.
 * - Linea and Mantle: both marks sample as pure greyscale
 *   (mean saturation 0.000 — no colour exists in the artwork
 *   to sample), so per the spec procedure the published
 *   accents stand: Linea #61DFFF (the chain's own brand
 *   token, corroborated by its docs design tokens and the
 *   brand kit token square) and Mantle #65B3AE (the mint-teal
 *   accent of the chain's published identity; an aggregator
 *   scrape listing a steel blue for the marketing site was
 *   weighed and not followed — recorded in the branch file).
 *
 * The non-EVM tracks key by the AssetKeys sentinels (-1 BTC,
 * -2 SOL — the same keys BrandIcons.markFor uses), so every
 * existing forChain consumer now resolves all 14 networks.
 * Unknown and custom chainIds keep the Muted fallback: no
 * brand colour is invented for a network that has none.
 */

/**
 * Makeover III F0: the closed alpha scale. The audit found
 * 18 ad-hoc alpha values across screens; tint strength is
 * now a token decision, not a call-site decision. TintSoft
 * for resting identity discs, Tint for status/identity
 * grounds (== ChainColors.TintAlpha, the pinned 14%
 * composite), TintStrong for pressed/selected emphasis,
 * Disabled for disabled glyphs/fills (text itself stays a
 * readable role colour — never alpha-faded into grey-on-
 * grey). Scrims stay in DepthColors. No other alphas in
 * kit code; screens migrate batch by batch.
 */
object AlphaTokens {
    const val TintSoft: Float = 0.08f
    const val Tint: Float = 0.14f
    const val TintStrong: Float = 0.24f
    const val Disabled: Float = 0.38f
    const val MutedText: Float = 0.6f
    // B3: scrim over imagery (NFT tile/detail badges and
    // name gradient) — the one image-scrim strength, was
    // re-typed 0.62 at three Collectibles call sites.
    const val ImageScrim: Float = 0.62f
    // B7: data/motion surfaces keep their proven strengths,
    // named instead of re-typed (chart area fills, swipe
    // track/fill). UI tints use the closed scale above.
    const val ChartFill: Float = 0.28f
    const val ChartFillSoft: Float = 0.20f
    const val ChartGrid: Float = 0.35f
    // Connect3h: skeleton shimmer strength, named.
    const val Skeleton: Float = 0.32f
    // RETEST10H VA-16: dashed bridge over <=4-bucket holes.
    const val ChartBridge: Float = 0.55f
    const val SwipeTrack: Float = 0.55f
    const val SwipeFill: Float = 0.22f
    // Disabled token-disc tint (pinned 0.5, TokenAccentPolicyTest).
    const val DiscTintDisabled: Float = 0.5f
}

/**
 * D4 (motion + copy pass): motion tokens live with the
 * other design tokens. Durations/easings are values only;
 * ui/Motion.kt builds the specs and owns reduced-motion
 * scaling (system animator scale + in-app toggle, read
 * once at AppRoot). Exits faster than entrances; no bounce.
 */
object MotionTokens {
    const val FeedbackMs = 150
    const val ContentMs = 200
    const val OverlayMs = 300
    const val OverlaySheetMs = 250
    const val ExitMs = 150
    const val NavIconMs = 300
    const val BrandMs = 2000
    /** Copy-settle check dwell (connect3h: was delay(2000) x8). */
    const val SettleMs = 2000L
    const val NumberMs = 300
    const val SegmentMs = 200
    /** P&L flash settle (was NUMBER_MS + 200 inline, unscaled). */
    const val FlashMs = 300
    /** Press settle: buttons 0.98, keypad keys 0.96. */
    const val PressScale = 0.98f
    const val KeypadPressScale = 0.96f
    val EnterEasing: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    val EaseInOut: Easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
    val ExitEasing: Easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)
}

object ChainColors {

    /** Solana official brand gradient stops (spec section
     * 2.2). The solid accent below is the gradient start,
     * used wherever one colour is required. */
    val SolanaGradientStart = Color(0xFF9945FF)
    val SolanaGradientEnd = Color(0xFF14F195)

    /**
     * The dark ink approved as text on the accents whose fill
     * takes dark text (spec section 2.2 table: this ink on the
     * BNB fill measures 9.84:1). A neutral near-black, not a
     * ladder ground.
     */
    val OnAccentInk = Color(0xFF101828)

    /**
     * The tint alpha for accent-tinted grounds (spec sections
     * 2.2 / 2.3: fallback avatars sit on the chain accent at
     * 14 percent over the ground; tint backgrounds stay at or
     * under 16 percent). The text that sits on such a tint is
     * the [textFor] variant, never the raw accent.
     */
    const val TintAlpha: Float = AlphaTokens.Tint

    /**
     * D1 deepening: allocation-strip segment colour. Known
     * chains keep their brand accent; unknown/custom/testnet
     * chains take a rank slot from the allocation palette
     * instead of all collapsing to the same Muted grey (the
     * dark-home strip rendered mostly grey, segments
     * indistinguishable). Rank colour is a chart slot, not a
     * brand claim — forChain/textFor stay Muted/null.
     */
    fun allocationFor(chainId: Long, rank: Int): Color =
        if (isKnown(chainId)) forChain(chainId)
        else AllocationColors.Palette[
            ((rank % AllocationColors.Palette.size) +
                AllocationColors.Palette.size) %
                AllocationColors.Palette.size
        ]

    /** Chains with a brand accent in [forChain]. */
    fun isKnown(chainId: Long): Boolean = chainId in setOf(
        1L, 8453L, 42161L, 10L, 137L, 56L, 43114L, 59144L,
        324L, 534352L, 5000L, 100L, -1L, -2L,
    )

    /** The raw brand accent: fills, dots, rings, chart lines. */
    fun forChain(chainId: Long): Color = when (chainId) {
        1L -> Color(0xFF627EEA) // Ethereum
        8453L -> Color(0xFF0052FF) // Base
        42161L -> Color(0xFF28A0F0) // Arbitrum
        10L -> Color(0xFFFF0420) // Optimism
        137L -> Color(0xFF8247E5) // Polygon
        56L -> Color(0xFFF0B90B) // BNB Chain
        43114L -> Color(0xFFE84142) // Avalanche
        59144L -> Color(0xFF61DFFF) // Linea
        324L -> Color(0xFF4E529A) // zkSync Era
        534352L -> Color(0xFFEBC28E) // Scroll — fill only, see textFor
        5000L -> Color(0xFF65B3AE) // Mantle
        100L -> Color(0xFF04795C) // Gnosis
        -1L -> Color(0xFFF7931A) // Bitcoin (AssetKeys.BTC_CHAIN_ID)
        -2L -> SolanaGradientStart // Solana (AssetKeys.SOL_CHAIN_ID)
        else -> SemanticColors.Muted
    }

    /**
     * VR-1: the per-theme TEXT variant of a chain accent —
     * the only form of an accent that may render as text.
     * Computed per the spec section 2.2 rule (Rainbow computed
     * variant approach): where the raw accent already clears
     * 4.5:1 the variant IS the accent; otherwise the accent is
     * stepped in HSL lightness (down in the light theme, up in
     * the dark theme, 0.01 steps) until it clears 4.5:1 on
     * every ground it can sit on — the theme page, raised and
     * sheet ladder grounds plus its own raw-accent tint
     * composite (at [TintAlpha]) over page and raised, which
     * is the fallback-avatar and network-chip pairing. The
     * results are pinned as constants here and re-proven by
     * ChainAccentTest. Null means the accent has no text form:
     * Scroll (fill-only by spec decision) and any unknown or
     * custom chainId.
     */
    fun textFor(chainId: Long, darkTheme: Boolean): Color? = when (chainId) {
        1L -> if (darkTheme) Color(0xFF7890ED) else Color(0xFF2D51E2) // Ethereum
        8453L -> if (darkTheme) Color(0xFF578CFF) else Color(0xFF004BEB) // Base
        42161L -> if (darkTheme) Color(0xFF28A0F0) else Color(0xFF0B65A2) // Arbitrum
        10L -> if (darkTheme) Color(0xFFFF5064) else Color(0xFFBC0014) // Optimism
        137L -> if (darkTheme) Color(0xFFA67CED) else Color(0xFF7332E1) // Polygon
        56L -> if (darkTheme) Color(0xFFF0B90B) else Color(0xFF7B5F06) // BNB Chain
        43114L -> if (darkTheme) Color(0xFFED6667) else Color(0xFFC01718) // Avalanche
        59144L -> if (darkTheme) Color(0xFF61DFFF) else Color(0xFF006A85) // Linea
        324L -> if (darkTheme) Color(0xFF8A8DC4) else Color(0xFF4E529A) // zkSync Era
        5000L -> if (darkTheme) Color(0xFF65B3AE) else Color(0xFF346A66) // Mantle
        100L -> if (darkTheme) Color(0xFF05A57E) else Color(0xFF046A50) // Gnosis
        -1L -> if (darkTheme) Color(0xFFF7931A) else Color(0xFF925205) // Bitcoin
        -2L -> if (darkTheme) Color(0xFFB373FF) else Color(0xFF7A0DFF) // Solana
        else -> null // Scroll (534352) is fill-only; unknown chains have no text variant
    }

    /**
     * VR-1: the text colour approved to sit ON a raw accent
     * fill (filled network chips, VR-4) — white or
     * [OnAccentInk], whichever measures at least 4.5:1 on the
     * accent, pinned by ChainAccentTest. Null where neither
     * clears the floor: the Optimism and Avalanche reds take
     * no filled text chip at body size, and unknown chains
     * take none either.
     */
    fun onAccentFor(chainId: Long): Color? = when (chainId) {
        8453L, 137L, 324L, 100L, -2L -> Color.White // Base, Polygon, zkSync, Gnosis, Solana
        1L, 42161L, 56L, 59144L, 534352L, 5000L, -1L -> OnAccentInk
        else -> null // Optimism, Avalanche, unknown chains
    }
}

/** The current theme chain-accent text colour (VR-1); null
 * where the accent is fill-only — callers fall back to their
 * onSurface role. Mirrors the [priceGainColor] accessor
 * pattern over the VU4 effective-dark flag. */
@Composable
fun chainTextColor(chainId: Long): Color? =
    ChainColors.textFor(chainId, LocalDarkTheme.current ?: isSystemInDarkTheme())

/**
 * VR-5 (visual redesign spec section 3.6): the Settings hub's
 * per-section tint slots — a small fixed set of neutral hues,
 * every one already in the app: the indigo family (the brand
 * primary and the hero gradient's violet stop), one slate
 * (SemanticColors.Muted, the app's neutral grey) and one teal
 * (the SuccessColors family base — the MK-3 character
 * reference its per-theme siblings derive from). No hue
 * enters the app through this set; the set only assigns
 * existing hues to hub sections (SettingsHubPolicy.tintFor).
 */
enum class HubTint { INDIGO, VIOLET, SLATE, TEAL }

object HubTintColors {

    /** The slot's raw hue — the disc tint's source colour. */
    fun baseFor(tint: HubTint): Color = when (tint) {
        HubTint.INDIGO -> Color(0xFF4F46E5)
        HubTint.VIOLET -> Color(0xFF7C3AED)
        HubTint.SLATE -> Color(0xFF8A8F98)
        HubTint.TEAL -> Color(0xFF5C8678)
    }

    /** Step 4 round 2: the SOLID identity-disc fill. TEAL's
     *  base (#5C8678) clears 4.5:1 with neither white (4.09)
     *  nor ink (4.46), so its solid form is the measured
     *  darker step #47685C (white 6.17:1); other slots are
     *  their base. Tint discs keep [discFor]. */
    fun solidFor(tint: HubTint): Color = when (tint) {
        HubTint.TEAL -> Color(0xFF47685C)
        else -> baseFor(tint)
    }

    /** The hub icon disc's fill: the slot hue at the app's
     *  tint alpha (ChainColors.TintAlpha) over the ground. */
    fun discFor(tint: HubTint): Color =
        baseFor(tint).copy(alpha = ChainColors.TintAlpha)

    /**
     * The glyph colour on the disc — a per-theme text
     * variant of the slot hue, computed by VR-1's method
     * (HSL lightness stepping, 0.01 steps, quantised, WCAG
     * measured) against the disc composite over the page
     * and raised ladder grounds of the theme, first step
     * clearing 4.5:1 on both. Where the raw hue already
     * clears both composites it is its own variant (light
     * INDIGO is the primary itself; dark SLATE is Muted
     * itself). The pins and the floor property are
     * re-proven by HubTintTest.
     */
    fun glyphFor(tint: HubTint, darkTheme: Boolean): Color = when (tint) {
        HubTint.INDIGO -> if (darkTheme) Color(0xFF8B84EE) else Color(0xFF4B42E4)
        HubTint.VIOLET -> if (darkTheme) Color(0xFFA477F2) else Color(0xFF732BED)
        HubTint.SLATE -> if (darkTheme) Color(0xFF92979F) else Color(0xFF60646C)
        HubTint.TEAL -> if (darkTheme) Color(0xFF6E9C8D) else Color(0xFF47685C)
    }
}


/**
 * VR-6 (visual redesign spec section 3.7): the empty-state
 * scenes' fixed palette — three slots, every hue already in
 * the app: the hero gradient's indigo and violet stops and
 * the success teal (the SuccessColors family base, the same
 * value the hub's TEAL slot carries). The palette is fixed
 * by the spec; which scene takes which slot is
 * SceneTintPolicy's cycle, and the ground a scene sits on
 * is its slot hue at the app's tint alpha — decoration
 * only: the scenes are illustrations beside words, and no
 * scene colour ever carries state.
 */
enum class SceneTint { INDIGO, VIOLET, TEAL }

object SceneTintColors {

    /** The slot's raw hue — the ground tint's source colour. */
    fun baseFor(tint: SceneTint): Color = when (tint) {
        SceneTint.INDIGO -> BrandColors.HeroMid
        SceneTint.VIOLET -> BrandColors.HeroEnd
        SceneTint.TEAL -> Color(0xFF5C8678)
    }

    /** The ground disc's fill: the slot hue at the app's
     *  tint alpha (ChainColors.TintAlpha) over the ground —
     *  the HubTintColors.discFor idiom. */
    fun groundFor(tint: SceneTint): Color =
        baseFor(tint).copy(alpha = AlphaTokens.TintStrong)
}

/**
 * Closed spacing scale — layout containers own spacing, leaf
 * components don't. Values as shipped (Golden+, batch H):
 * xs 4, sm 8, md 12, lg 16 (= the page
 * margin), xl 24, xxl 32.
 */
object Spacing {
    val hairline = 1.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

/** Makeover round 2: the size decisions screens used to
 *  re-make per file (CTA height, row floor, icon disc,
 *  page margin, keypad key) as named tokens. */
object SizeTokens {
    val ButtonHeight = 54.dp
    val RowMinHeight = 64.dp
    // Golden+ (batch H): Home/token action pill decoupled
    // from RowMinHeight (was 68 = row floor, +22% vs golden).
    val ActionPillHeight = 56.dp
    val IconDisc = 44.dp
    val IconGlyph = 26.dp
    val PageMargin = 16.dp
    // D7: 52 -> 48 (the TouchTarget floor). At font 1.3
    // the Swap tolerance row and at 320dp width the Send
    // fee line were clipped behind the pinned CTA at rest;
    // four key rows at the floor return 16dp to the form
    // without dropping any key below the 48dp rule.
    val KeypadKeyHeight = 48.dp
    // Makeover III F0: the kit actually references these
    // (audit: 0 uses, 52dp re-typed 119x). TouchTarget is
    // the 48dp floor every interactive kit component
    // enforces; GlyphSmall is the chevron/badge glyph;
    // BadgeDisc the count badge; Hairline the 1dp edge
    // (the one dp literal class rebuilt sections may keep).
    val TouchTarget = 48.dp
    val GlyphSmall = 23.dp
    val BadgeDisc = 20.dp
    val Hairline = 1.dp
    // B7 §38: sheet/dialog radius (extraLarge 28), named.
    val SheetRadius = 28.dp
    // B3 (activity/assets): empty-state art sizes and the
    // thumbnail row height, named instead of re-typed
    // 72/96/64dp literals across the four section files.
    val EmptyArtSmall = 72.dp
    val EmptyArt = 112.dp
    val ThumbRowHeight = 68.dp
    // B4 (connect/people): identity discs, scan geometry
    // and the permission-state mascot, named instead of
    // re-typed literals across the seven section files.
    val DiscSmall = 36.dp
    val MascotSmall = 140.dp
    val ScanPreviewHeight = 340.dp
    val ScanFrame = 280.dp
    val ScanCornerStroke = 5.dp
    val ScanCornerStrokeInner = 3.dp
    val RingStroke = 2.dp
    // B5 (chains/extras): QR display size (shipped 256dp,
    // unchanged), result stepper geometry and the Solana
    // stake arc, named instead of re-typed literals.
    val QrDisplay = 256.dp
    val StepColumn = 80.dp
    val StepNode = 30.dp
    val ResultCheckStroke = 5.dp
    val ArcSmall = 22.dp
    val ArcStroke = 2.5.dp
    // B6 (settings): theme-morph glyph + About label column,
    // named instead of re-typed 28/130dp literals.
    val ThemeGlyph = 28.dp
    val AboutLabelWidth = 130.dp
    // D3 (§39): card radius named; the shape scale below
    // reads tokens only, no re-typed dp literals.
    val CardRadius = 20.dp // retest8h: mainstream panel radius
    // D3 (§39): skeleton bar geometry — three heights
    // replace the per-call 10/11/13/14/16/18dp re-types.
    val SkeletonBarSmall = 10.dp
    val SkeletonBar = 13.dp
    val SkeletonBarLarge = 18.dp
    val SkeletonChartHeight = 200.dp // VA-07: matches ChartHeight, no jump
    // Makeover IV F0: nav glyph + action-tile disc,
    // distinct silhouettes (tile > row disc > badge).
    // Anatomy package (W7a §3, VH-128): NavGlyph 28 -> 26
    // inside the 68dp bar; the 13sp label is never shrunk.
    val NavGlyph = 26.dp
    val ActionTile = 52.dp
    // Anatomy package (W7a §3): bottom-nav bar 80 -> 68
    // (system inset rides below it, AppRoot), quick-action
    // tile 80 total = 48 disc/pill + xs spacer + 20 label
    // line + xs vertical padding, menu species: title-only
    // RowMinHeight 64, network/currency 60 (disc 44 + sm
    // padding), subtitled toggle / About 74. Hero marks:
    // Welcome 256 -> 192, Unlock 224 -> 160, Ready 192 ->
    // 144, watch disc 140 -> 112 (VH-601).
    val NavBarHeight = 68.dp
    val QuickTileHeight = 80.dp
    val QuickTileDisc = 48.dp
    val MenuNetworkRowHeight = 60.dp
    // Anatomy: Home change line lives in the 26dp dead
    // air (22 line + xs gap to allocation, VH-104);
    // figures column reserved/capped so a long quantity
    // truncates before the identity column (VH-107/703).
    val HomeChangeLineHeight = 22.dp
    val HomeFiguresMaxWidth = 168.dp
    val MenuSubtitledRowHeight = 74.dp
    val HeroMarkWelcome = 192.dp
    val HeroMarkUnlock = 160.dp
    val HeroMarkReady = 144.dp
    val HeroMarkWatch = 112.dp
    // Step 4 round 2: token disc + chart height named
    // (40/180 were re-typed across Receive/Widgets/chart).
    val TokenDisc = 44.dp
    // Connect3h visual B3: network badge on the token
    // disc — 16dp was 40% of the disc and covered the
    // mark; 14dp still reads at row size.
    val TokenBadge = 18.dp
    val ChartHeight = 200.dp // Golden+: held; clamped by viewport below
    val ChartHeightMin = 168.dp
    /** Golden+ chart clamp: 24% of viewport height,
     *  floored at 168, capped at the 200 token. Short
     *  viewports keep actions above the fold; Nord
     *  (914dp) gets the full 200. */
    fun chartHeightFor(viewportHeightDp: Float): androidx.compose.ui.unit.Dp =
        (viewportHeightDp * 0.24f).coerceIn(ChartHeightMin.value, ChartHeight.value).dp
    // RETEST10H SA-27: chart canvas geometry + Learn thumb,
    // named instead of re-typed literals (values unchanged).
    val ChartLineStroke = 2.dp
    val ChartLineStrokeThin = 1.5.dp
    val ChartMarkerRadius = 3.5.dp
    val ChartPointRadius = 3.dp
    val ChartHaloRadius = 4.dp
    val ChartDash = 6.dp
    val LearnThumb = 56.dp
    val ArticleHeroHeight = 200.dp
    // RETEST10H VA-01/03/14/15: mainstream density tokens.
    // SegmentPillHeight is the VISUAL pill inside a 48dp
    // touch row (range/Line-Candles read as a 56dp slab);
    // AllocationStripHeight lifts the 4dp strip to a
    // legible 6dp; ContentMaxWidth caps the home column
    // in landscape/tablet so actions/rows stop stretching
    // full-width (VA-03).
    val SegmentPillHeight = 40.dp
    val AllocationStripHeight = 6.dp
    val ContentMaxWidth = 640.dp
    // Wave34: menu min width (identity options whole).
    val MenuMinWidth = 192.dp
    // Wave35: skeleton bar widths named (were dp
    // literals/computed dp at every skeleton site).
    val SkeletonHeroWidth = 144.dp
    val SkeletonPillWidth = 180.dp
    val SkeletonLabelWidth = 70.dp
    val SkeletonValueWidth = 90.dp
    val SkeletonWideWidth = 110.dp
    val SkeletonLineWidth = 150.dp
    val SkeletonStatLabelWidths = listOf(84.dp, 108.dp, 132.dp)
    val SkeletonStatValueWidths = listOf(56.dp, 84.dp)
    val SkeletonLineWidths = listOf(110.dp, 140.dp, 170.dp)
    // Wave36: mascot/art + arrow + gate geometry
    // named (were dp literals in Widgets/ScamGate).
    val MascotArt = 160.dp
    val MascotArtSmall = 96.dp
    val ArrowWidth = 30.dp
    val ArrowHeight = 12.dp
    val GateButtonHeight = 52.dp
    // Wave37: sweep-arc defaults named (were dp
    // literals in DataShapes).
    val ArcDefault = 36.dp
    val ArcStrokeDefault = 3.5.dp
    // REDO C2 Swap anatomy (A6 I1-I12 / A18 X1)
    val SwapDisc = 52.dp
    val SwapBadge = 22.dp
    val SwapFlip = 48.dp
    val SwapCardRadius = 24.dp
    val ChainDiscSmall = 20.dp
    val BuyPillHeight = 40.dp
    // REDO C6 NFT
    val NftMinTile = 160.dp
}

/** Makeover round 2: fixed colours for content that sits
 *  on brand gradient / camera / NFT imagery, where a
 *  theme role would invert wrongly. Screens use these
 *  instead of raw Color.White/Black/Gray. */
object OverlayColors {
    val OnBrand = Color.White
    val OnImage = Color.White
    val ImageScrim = Color.Black
    val CameraDim = Color.Black
}

/**
 * Type scale, Golden+ (batch H, one step down from Arm
 * Bold, ~6% above golden 0.10.5): headlineLarge 36/42,
 * headlineMedium 30/36, headlineSmall 20/26 (anatomy
 * package, VH-608: below titleLarge 21, above title 18),
 * titleLarge
 * 21/27, titleMedium 18/24, titleSmall 15/20, bodyLarge
 * 17/24, bodyMedium 16/22 (the 16sp primary floor),
 * bodySmall 15/20, labelLarge 15/20; labelMedium 13/17
 * and labelSmall 12/16 are label-only rungs (chips/nav),
 * never body copy. bodySmall/titleSmall are secondary
 * rungs (DESIGN.md floor is primary text) — reverting
 * the 16/21 raise that flattened the hierarchy.
 * Deliberate weight hierarchy —
 * amounts and screen titles are SemiBold/Bold, everything
 * else Normal/Medium; secondary text earns its muting
 * from colour roles, never from shrinking below bodySmall.
 * The style is shared, so the token page's price headline
 * takes headlineLarge's size too.
 */
/**
 * V11: Inter, bundled (res/font, official rsms/inter v4.1 statics,
 * SIL OFL 1.1 — licence in assets/licences/Inter-OFL-1.1.txt).
 * Applied per-style across the whole type scale below; any glyph
 * Inter lacks still falls back to the platform chain (Roboto/
 * system) through Android's text layout, so emoji/CJK rendering
 * is untouched. Sizes, weights and the tnum feature settings are
 * exactly the pre-V11 values — only the family changed.
 */
private val InterFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

/**
 * MK-1 (reference teardown move 1): JetBrains Mono, bundled
 * (res/font, official JetBrains/JetBrainsMono repo statics, SIL
 * OFL 1.1 — licence in assets/licences/JetBrainsMono-OFL-1.1.txt,
 * provenance + hashes in app/libs/FONT-PROVENANCE.md). The mono
 * ROLE for money data — amounts, addresses, hashes — applied at
 * call sites via [asMono]; body text stays Inter. A role, not a
 * restyle: sizes come from the style it is applied to.
 *
 * MK-3 (deep teardown R6): the role is SINGLE-WEIGHT. reference
 * ships Geist Mono in 400 only — data never gets bold — so
 * every weight a style asks for resolves to the Regular file.
 * The Medium/SemiBold files stay bundled (unused by this
 * family) rather than being deleted under the role change.
 */
val MonoFamily = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_regular, FontWeight.Medium),
    Font(R.font.jetbrains_mono_regular, FontWeight.SemiBold),
    Font(R.font.jetbrains_mono_regular, FontWeight.Bold),
)

/**
 * MK-2 (reference teardown move 12): Poppins, bundled (res/font,
 * official google/fonts ofl/poppins statics, SIL OFL 1.1 —
 * licence in assets/licences/Poppins-OFL-1.1.txt, provenance +
 * hashes in app/libs/FONT-PROVENANCE.md). The DISPLAY role,
 * applied via [asDisplay] to the DoorwayHero headlines ONLY
 * (Welcome/Unlock/Ready — VA-27: onboarding step titles are
 * Inter headlineSmall via HouseTopBar, one face per flow
 * level; see [asDisplay]: hero/amount figures are Inter
 * tnum). headlineLarge itself stays Inter — the token page
 * shares that style and is not a display surface.
 */
val DisplayFamily = FontFamily(
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold),
)

/** Mono role: addresses and hashes ONLY (RETEST10H VA-06:
 * mono money beside Inter labels read as inconsistent
 * fonts on the phone — money is Inter tabular figures). */
fun TextStyle.asMono(): TextStyle = copy(fontFamily = MonoFamily)

/** Figures role: Inter with tabular numbers — all money. */
fun TextStyle.asFigures(): TextStyle =
    copy(fontFamily = InterFamily, fontFeatureSettings = "tnum")

/** Display role: DoorwayHero headlines ONLY (VA-27 — Welcome/
 * Unlock/Ready; onboarding step titles stay Inter headlineSmall).
 * Retest8h phone verdict: Poppins figures fell back to system
 * glyphs for subscripts/arrows and made hero figures a different
 * font from every other figure. Hero/amount figures are Inter
 * tnum like all other figures. */
fun TextStyle.asDisplay(): TextStyle = copy(fontFamily = DisplayFamily)

/** ADJ / QA-022: this style rendered in the heading role
 * (a NAME, not a figure). The title scale carries
 * `fontFeatureSettings = "tnum"` for its stat values, and
 * Inter's tnum feature substitutes U+002D HYPHEN-MINUS with
 * the tabular hyphen glyph — advance 0.648 em against the
 * plain hyphen's 0.462 em in Inter Medium (HarfBuzz-shaped
 * and hmtx-verified, ADJ batch) — so a compound heading
 * ("Price-impact ceiling") reads as if it had spaces around
 * the hyphen. A heading carries no figures for tnum to
 * align, so the heading role drops the feature and keeps
 * everything else about the style: the copy is untouched,
 * only the glyph returns to the font's own hyphen. Applied
 * at the row-title components (DefenseToggleRow,
 * ImpactCeilingRow); the scale itself keeps tnum, because
 * titleMedium also renders stat values (DESIGN type
 * scale), whose digits are figures first. */
fun TextStyle.asHeading(): TextStyle =
    if (fontFeatureSettings == null) this else copy(fontFeatureSettings = "")

/**
 * VA-20: headline/title carry tnum; body/label deliberately
 * do NOT. Blanket tnum would give every hyphenated body
 * sentence the wide tabular hyphen (see [asHeading] — the
 * measured 0.648em vs 0.462em defect). Money rendered in
 * body/label styles takes [asFigures] at the component or
 * call site instead (HouseRow/HouseInfoRow value columns,
 * account balance, home quantity/metadata, position fiat,
 * search value), so figures align without prose paying.
 */
private val AppTypography = Typography(
    headlineLarge = TextStyle(fontFamily = InterFamily, fontFeatureSettings = "tnum", fontSize = 36.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontFamily = InterFamily, fontFeatureSettings = "tnum", fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(fontFamily = InterFamily, fontFeatureSettings = "tnum", fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontFamily = InterFamily, fontFeatureSettings = "tnum", fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontFamily = InterFamily, fontFeatureSettings = "tnum", fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontFamily = InterFamily, fontFeatureSettings = "tnum", fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontFamily = InterFamily, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontFamily = InterFamily, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontFamily = InterFamily, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontFamily = InterFamily, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontFamily = InterFamily, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontFamily = InterFamily, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

/**
 * Shape grammar: chip (extraSmall), control (small —
 * fields, banners, menu discs), card (medium — group
 * cards, selectors, menus), panel (large — hero/state/
 * search pill), sheet (extraLarge — sheets, dialogs,
 * pill CTAs/chips). The ONE kit (HouseKit) owns shape
 * per component kind; screens pass none. Values live in
 * [RadiusTokens] below.
 */
/**
 * Connect3h visual B1: the radius hierarchy, named by
 * component kind so no screen re-decides it. Values are
 * the shipped anatomy (VA-01 density): chip 10, control
 * 16, card 20, panel 28, sheet 28. Panel and sheet share
 * the large-surface radius deliberately — both are the
 * biggest filled surface on their screen; the hierarchy
 * that matters is chip < control < card < panel/sheet.
 * Earlier comments claiming 8/12/18/24/28 or 22/32 were
 * stale prose, never shipped values.
 */
object RadiusTokens {
    val Chip = 10.dp
    val Control = 16.dp
    val Card = SizeTokens.CardRadius
    val Panel = 28.dp
    val Sheet = SizeTokens.SheetRadius
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(RadiusTokens.Chip),
    small = RoundedCornerShape(RadiusTokens.Control),
    medium = RoundedCornerShape(RadiusTokens.Card),
    large = RoundedCornerShape(RadiusTokens.Panel),
    extraLarge = RoundedCornerShape(RadiusTokens.Sheet),
)

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun BawaWalletTheme(
    // VU4: the effective dark flag — AppRoot passes the user's
    // appearance choice resolved against the system setting.
    // The default keeps every existing call site (and harness)
    // on the pre-VU4 system behaviour.
    darkTheme: Boolean = isSystemInDarkTheme(),
    nightTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    val scheme = if (nightTheme) NightScheme else if (darkTheme) DarkScheme else LightScheme
    // Wave31: selection + overscroll house ink, not
    // library defaults — primary handle/glow and a
    // primary-tint selection ground per scheme
    // (light/dark/night); resting visuals unchanged.
    val overscroll = androidx.compose.foundation.OverscrollConfiguration(
        glowColor = scheme.primary,
    )
    androidx.compose.runtime.CompositionLocalProvider(
        LocalDarkTheme provides darkTheme,
        LocalNightTheme provides nightTheme,
        androidx.compose.foundation.text.selection.LocalTextSelectionColors provides
            androidx.compose.foundation.text.selection.TextSelectionColors(
                handleColor = scheme.primary,
                backgroundColor = scheme.primary.copy(
                    alpha = AlphaTokens.TintStrong,
                ),
            ),
        androidx.compose.foundation.LocalOverscrollConfiguration provides overscroll,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}

/**
 * DSGN-039 (RECHECK F1): colour values that lived as raw hex
 * outside Theme, moved here with values identical — allocation
 * donut rank palette (Portfolio), the Receive QR-card ink, and
 * the pinned USDC/USDT token accents (TokenPagePolicy). Theme
 * is the one place raw hex may live.
 */
object AllocationColors {
    val Palette: List<Color> = listOf(
        Color(0xFF4F46E5), // indigo (brand)
        Color(0xFF7C3AED), // violet (brand)
        Color(0xFF0891B2), // cyan
        Color(0xFF0F766E), // teal
        Color(0xFFD97706), // amber
        Color(0xFFDB2777), // pink
        Color(0xFF65A30D), // lime
    )
}

object TokenAccentColors {
    /** Circle's published USDC brand blue (spec section 2.3). */
    val Usdc = Color(0xFF2775CA)

    /** Tether's published USDT brand green (spec section 2.3). */
    val Usdt = Color(0xFF26A17B)

    /** Step 4 round 2: stablecoins carry their published
     *  brand colour on the fallback disc, so a logo miss
     *  still reads as the asset — never a pale letter disc.
     *  The monogram stays letters; no logo is invented. */
    fun forSymbol(symbol: String): Color? = when (symbol.uppercase()) {
        "USDC" -> Usdc
        "USDT" -> Usdt
        else -> null
    }
}

/**
 * Step 4 round 2 — identity discs are SOLID colour with a
 * contrast-chosen monogram, replacing the pale-tint disc
 * species (TintStrong wash + ink letter) that read washed
 * in every populated capture (swap "US" disc, positions,
 * networks, accounts, DApps, hub). The fill
 * is a chart/brand slot, never a brand claim; [onDisc]
 * picks white or ink by measured WCAG contrast so every
 * palette/hub/stablecoin fill clears 4.5:1 for its letter
 * (pinned in Makeover4Step4R2Test). Same fill both themes:
 * colour identifies, it does not invert.
 */
object DiscColors {
    val Ink = Color(0xFF171512)

    private fun luminance(c: Color): Double {
        fun lin(v: Float): Double {
            val d = v.toDouble()
            return if (d <= 0.03928) d / 12.92
            else Math.pow((d + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * lin(c.red) + 0.7152 * lin(c.green) +
            0.0722 * lin(c.blue)
    }

    fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    /** Monogram/glyph colour on a solid identity fill. */
    fun onDisc(fill: Color): Color =
        if (contrast(Color.White, fill) >= contrast(Ink, fill)) {
            Color.White
        } else {
            Ink
        }
}

object QrCardColors {
    /** Fixed dark ink for text on the white QR card (both themes). */
    val Ink = Color(0xFF3A3B41)
    /** Anatomy loop 6: flat grey panel on the white QR card. */
    val Panel = Color(0xFFECECEC)
    /** HouseQr gradient ink stops (module ink, both themes —
     *  the QR always stands on the white card). Values moved
     *  verbatim from HouseQrStyle; raw hex lives only here. */
    val InkStart = Color(0xFF17172E)
    val InkEnd = Color(0xFF3730A3)
}

/** Decorative mascot sparkle gold (Widgets animated wallet).
 *  Value moved verbatim from the Widgets call site. */
object MascotColors {
    val Sparkle = Color(0xFFF2C94C)
}


/** REDO C2: named Swap green role (A18 X2, not sampled brand). */
object SwapColors {
    val ContinueLight = Color(0xFF1F6B3A); val OnContinueLight = Color.White
    // BH-S24: white on #2E8B57 was 4.25:1; #257A4B = 5.30:1.
    val ContinueDark = Color(0xFF257A4B); val OnContinueDark = Color.White
    val BuyGroundLight = Color(0xFFD9EEDD); val BuyTextLight = Color(0xFF14532D)
    val BuyGroundDark = Color(0xFF123524); val BuyTextDark = Color(0xFF7EE2A8)
}
@Composable fun swapContinueColor(): Color =
    if (LocalDarkTheme.current ?: isSystemInDarkTheme()) SwapColors.ContinueDark else SwapColors.ContinueLight
@Composable fun swapBuyGround(): Color =
    if (LocalDarkTheme.current ?: isSystemInDarkTheme()) SwapColors.BuyGroundDark else SwapColors.BuyGroundLight
@Composable fun swapBuyText(): Color =
    if (LocalDarkTheme.current ?: isSystemInDarkTheme()) SwapColors.BuyTextDark else SwapColors.BuyTextLight
/** REDO C5 homepage pressed grounds: >=1.4:1 step from Bold rest, ink >=4.5:1. */
object HomePressedColors {
    val Light = Color(0xFFB8B8B8); val Dark = Color(0xFF3D3D5C); val Night = Color(0xFF3A3A3A)
    val RestLight = Color(0xFFDEDEDE); val RestDark = Color(0xFF2A2A44); val RestNight = Color(0xFF262626)
    // VH-501: the onSurface ink each pressed ground is
    // paired with (Light #0A0A0A, Dark/Night white).
    // Muted/inactive ink on these grounds fails 4.5:1 in
    // Light/Dark (3.53/3.69) and must not be used pressed.
    val InkLight = Color(0xFF0A0A0A); val InkDark = Color.White; val InkNight = Color.White
}

/**
 * VH-501 (S1): homepage-only strong tap, resolved per
 * theme. Every consumer used [HomePressedColors.Light]
 * in all themes, so Dark/Night white glyph/text sat on
 * #B8B8B8 at 1.98:1. Resolve like [segmentInactiveColor]:
 * Night first, then the effective dark flag. Paired ink
 * is onSurface (9.98 / 10.39 / 11.37:1, pinned by
 * AnatomyPackageBatchATest).
 */
@Composable
fun homePressedColor(): Color = when {
    LocalNightTheme.current -> HomePressedColors.Night
    LocalDarkTheme.current ?: isSystemInDarkTheme() -> HomePressedColors.Dark
    else -> HomePressedColors.Light
}

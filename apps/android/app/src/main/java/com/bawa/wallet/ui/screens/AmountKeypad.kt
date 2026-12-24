package com.bawa.wallet.ui.screens

import androidx.compose.runtime.getValue
import com.bawa.wallet.ui.icons.AppIcons

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.size // Integration2: wave6 backspace glyph Modifier.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import com.bawa.wallet.ui.LocalAnimatorScale
import com.bawa.wallet.ui.Motion
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import com.bawa.wallet.ui.theme.SizeTokens
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.AmountEntryPolicy
import com.bawa.wallet.ui.AmountEntryState
import com.bawa.wallet.ui.AmountMode
import com.bawa.wallet.ui.theme.Spacing

/**
 * G13 (GPT-03 §2): the wallet's own keypad — 3×4, 56 dp keys,
 * no system IME (the Send amount is entered without leaving
 * the screen, and the IME can never cover the CTA). All entry
 * rules live in [AmountEntryPolicy]; this file only renders.
 */
/**
 * Anatomy B (W7b G8/G9, VH-705): keys are the 48dp touch
 * floor on every viewport/font — the 56dp tall-viewport
 * keys ate 32dp that pushed Swap's % chips under the
 * scroll fold and squeezed Send's bottom row. Shared by
 * Swap and Send, so both get the 48dp reservation.
 */
object KeypadPolicy {
    fun keyHeightDp(screenHeightDp: Int, fontScale: Float): Int = 48

    /** BH-308/401: the keypad's total height — four rows at
     *  the policy height plus spacing. The height is NEVER
     *  floored at the digit line-height: at font 2.0 that
     *  floor made keys 56dp and pushed rows below the fold. */
    fun totalHeightDp(screenHeightDp: Int, fontScale: Float): Int =
        keyHeightDp(screenHeightDp, fontScale) * 4 + 24
}

@Composable
fun WalletKeypad(
    onDigit: (Char) -> Unit,
    onDot: () -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    // BH-308: no line-height floor (see KeypadPolicy) — the
    // digit style steps down at large fonts instead (KeypadKey).
    val keyHeight = KeypadPolicy.keyHeightDp(
        config.screenHeightDp,
        density.fontScale,
    ).dp
    // BH-013/802: landscape reflows to two wide rows — the
    // full keypad fits the short axis at 48dp targets
    // instead of pushing rows/CTA below the fold.
    val landscape = config.screenWidthDp > config.screenHeightDp
    val rows: List<List<String>> = if (landscape) {
        listOf(
            listOf("1", "2", "3", "4", "5", "6"),
            listOf("7", "8", "9", ".", "0", "back"),
        )
    } else {
        listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf(".", "0", "back"),
        )
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                row.forEach { key ->
                    when (key) {
                        "back" -> KeypadBackKey(
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                            keyHeight = keyHeight,
                            onBackspace = onBackspace,
                        )
                        "." -> KeypadKey(
                            label = ".",
                            tag = "keypad-dot",
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                            keyHeight = keyHeight,
                        ) { onDot() }
                        else -> KeypadKey(
                            label = key,
                            tag = "keypad-$key",
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                            keyHeight = keyHeight,
                        ) { onDigit(key[0]) }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeypadBackKey(
    enabled: Boolean,
    modifier: Modifier,
    keyHeight: androidx.compose.ui.unit.Dp,
    onBackspace: () -> Unit,
) {
    // Makeover round 2: flat keys — the amount is
    // the screen, keys serve it (no lavender slabs).
    val backInteraction = remember { MutableInteractionSource() }
    val backPressed by backInteraction.collectIsPressedAsState()
    val animatorScale = LocalAnimatorScale.current
    val backTint by animateColorAsState(
        targetValue = if (backPressed) {
            MaterialTheme.colorScheme.surfaceVariant
        } else {
            androidx.compose.ui.graphics.Color.Transparent
        },
        animationSpec = Motion.pressSpec(animatorScale),
        label = "keypad-back-tint",
    )
    val backScale by animateFloatAsState(
        targetValue = Motion.pressScale(backPressed, animatorScale, keypad = true),
        animationSpec = Motion.pressSpec(animatorScale),
        label = "keypad-back-scale",
    )
    Surface(
        shape = MaterialTheme.shapes.small,
        color = backTint,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .height(keyHeight)
            .graphicsLayer { scaleX = backScale; scaleY = backScale }
            .clickable(
                interactionSource = backInteraction,
                indication = null,
                enabled = enabled,
                role = androidx.compose.ui.semantics.Role.Button,
            ) { onBackspace() }
            .testTag("keypad-back"),
    ) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.fillMaxWidth()
                .height(keyHeight),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                AppIcons.BackspaceOutline,
                contentDescription = stringResource(R.string.keypad_backspace),
                tint = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(SizeTokens.IconGlyph),
            )
        }
    }
}

@Composable
private fun KeypadKey(
    label: String,
    tag: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    keyHeight: androidx.compose.ui.unit.Dp =
        com.bawa.wallet.ui.theme.SizeTokens.KeypadKeyHeight,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val animatorScale = LocalAnimatorScale.current
    val tint by animateColorAsState(
        targetValue = if (pressed) {
            MaterialTheme.colorScheme.surfaceVariant
        } else {
            androidx.compose.ui.graphics.Color.Transparent
        },
        animationSpec = Motion.pressSpec(animatorScale),
        label = "keypad-tint",
    )
    val scale by animateFloatAsState(
        targetValue = Motion.pressScale(pressed, animatorScale, keypad = true),
        animationSpec = Motion.pressSpec(animatorScale),
        label = "keypad-scale",
    )
    // SA-01: hoisted — semantics lambda is not composable.
    val decimalPointLabel = stringResource(R.string.keypad_decimal_point)
    Surface(
        shape = MaterialTheme.shapes.small,
        color = tint,
        // Wave29: keypad key surface content ink explicit.
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .height(keyHeight)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = androidx.compose.ui.semantics.Role.Button,
            ) { onClick() }
            .then(
                // D5 a11y: "." alone reads as punctuation.
                if (label == ".") {
                    Modifier.semantics {
                        contentDescription = decimalPointLabel
                    }
                } else {
                    Modifier
                },
            )
            .testTag(tag),
    ) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.fillMaxWidth()
                .height(keyHeight),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                // BH-308: at font 2.0 titleLarge digits overflow
                // a 48dp key; step the style down, keep the key.
                style = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) {
                    MaterialTheme.typography.titleMedium
                } else {
                    MaterialTheme.typography.titleLarge
                },
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Shared Send/Swap readout. Fit the actual glyphs, including the unit,
 * then wrap at the reading floor rather than dropping significant digits. */
@Composable
internal fun MoneyFigure(
    figure: String,
    muted: Boolean,
    modifier: Modifier = Modifier,
    unit: String = "",
    textAlign: TextAlign = TextAlign.Start,
    swapAmount: Boolean = false,
) {
    val type = MaterialTheme.typography
    val ink = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(
        Modifier.fillMaxWidth().heightIn(min = SizeTokens.TouchTarget),
        contentAlignment = Alignment.CenterStart,
    ) {
        val text = buildAnnotatedString {
            append(figure)
            if (unit.isNotEmpty()) {
                // Wave15: unit identity full ink
                withStyle(type.titleMedium.toSpanStyle().copy(color = ink.onSurface)) {
                    append(" $unit")
                }
            }
        }
        // Wave16: ladder continues below bodyLarge, and an
        // extreme unit stacks whole under the figure rather
        // than breaking mid-unit (wave15 leftover,
        // 320dp/font2.0). Digits never drop or split.
        val style = listOf(
            if (swapAmount) type.headlineMedium.copy(fontSize = androidx.compose.ui.unit.TextUnit(26f, androidx.compose.ui.unit.TextUnitType.Sp), lineHeight = androidx.compose.ui.unit.TextUnit(32f, androidx.compose.ui.unit.TextUnitType.Sp)) else type.headlineLarge,
            type.headlineMedium, type.titleLarge,
            type.bodyLarge, type.titleMedium, type.bodyMedium,
        ).firstOrNull { measurer.measure(text, it, softWrap = false).size.width <= constraints.maxWidth }
        if (style != null) {
            Text(
                text,
                style = style,
                color = if (muted) ink.onSurfaceVariant else ink.onSurface,
                textAlign = textAlign,
                // Wave43: money figure uncapped explicit.
                maxLines = Int.MAX_VALUE,
                modifier = modifier.fillMaxWidth(),
            )
        } else {
            val figureStyle = listOf(
                type.headlineLarge, type.headlineMedium, type.titleLarge,
                type.bodyLarge, type.titleMedium, type.bodyMedium,
            ).firstOrNull {
                measurer.measure(figure, it, softWrap = false).size.width <= constraints.maxWidth
            } ?: type.bodyMedium
            androidx.compose.foundation.layout.Column {
                Text(
                    figure,
                    style = figureStyle,
                    color = if (muted) ink.onSurfaceVariant else ink.onSurface,
                    textAlign = textAlign,
                    // Wave43: stacked money figure uncapped.
                    maxLines = Int.MAX_VALUE,
                    modifier = modifier.fillMaxWidth(),
                )
                // Wave16 batch2 (capture): stacked unit
                // itself fitted whole — titleMedium at
                // font2.0 still broke VERYLONGMEMEC/OIN.
                if (unit.isNotEmpty()) HouseFittedToken(
                    text = unit,
                    style = type.titleMedium,
                    color = ink.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * The Send form's amount area: hero figure (the displayed
 * mode's buffer, or its derived estimate), the other
 * denomination as an "≈" line beneath, the denomination
 * toggle, and the keypad. In [locked] mode (a scanned import
 * supplied the amount) it is a display only — no toggle, no
 * keypad.
 *
 * The toggle is disabled for fiat when the asset has no price:
 * an unpriced asset has no honest fiat rate, so fiat entry is
 * unavailable with a note — never a fabricated rate.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AmountEntryArea(
    state: AmountEntryState,
    symbol: String,
    fiatCurrencyCode: String,
    // BH-011: hero shows the currency symbol ($), chip the code.
    fiatSymbol: String = fiatCurrencyCode,
    displayText: String,
    secondaryText: String?,
    fiatAvailable: Boolean,
    locked: Boolean,
    onDigit: (Char) -> Unit,
    onDot: () -> Unit,
    onBackspace: () -> Unit,
    onToggle: (AmountMode) -> Unit,
    modifier: Modifier = Modifier,
    // B1: MAX rides the denomination row (was a floating pill
    // under the keypad). Null = no MAX (locked/other hosts).
    onMax: (() -> Unit)? = null,
    maxEnabled: Boolean = true,
    // C1: Send's gas pill slot — directly under the amount/
    // fiat hero, above the denomination row and keypad, so
    // the fee is in the primary view, never below the pad.
    feeContent: (@Composable () -> Unit)? = null,
    // BH-308/401/403: hosts pin the keypad below the scroll
    // column (always fully visible); the area then renders
    // hero/denomination only.
    showKeypad: Boolean = true,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        val displayUnit = if (state.mode == AmountMode.FIAT) fiatSymbol else symbol
        // SA-01: hoisted — semantics lambda is not composable.
        val amountDescription = stringResource(
            R.string.keypad_amount_value,
            displayText.ifEmpty { "0" } +
                if (displayUnit.isNotEmpty()) " $displayUnit" else "",
        )
        MoneyFigure(
            figure = displayText.ifEmpty { "0" },
            unit = displayUnit,
            muted = displayText.isEmpty(),
            modifier = Modifier.testTag("amount-hero")
                // D5 a11y: figure + unit, announced as the
                // keypad changes it (was a bare number).
                .semantics {
                    contentDescription = amountDescription
                    liveRegion = LiveRegionMode.Polite
                },
            textAlign = TextAlign.Center,
        )
        // BH-107 + anatomy VH-203: the secondary line's slot
        // is RESERVED — composing it only once a digit lands
        // shifted the fee/chips/keypad mid-entry. The reserve
        // is one bodyMedium line at the CURRENT font scale
        // (floor TouchTarget/2 = 24dp): at font 1.3/2.0 the
        // old fixed 24dp was shorter than the line itself
        // and the shift came back.
        val secondaryLineHeight = with(
            androidx.compose.ui.platform.LocalDensity.current,
        ) {
            MaterialTheme.typography.bodyMedium.lineHeight.toDp()
        }
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxWidth()
                .heightIn(
                    min = maxOf(
                        SizeTokens.TouchTarget / 2,
                        secondaryLineHeight,
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
        if (secondaryText != null) {
            Text(
                secondaryText,
                style = MaterialTheme.typography.bodyMedium,
                // Wave15: secondary figure full ink.
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                // Wave43: secondary figure uncapped.
                maxLines = Int.MAX_VALUE,
            )
        }
        }
        if (feeContent != null) {
            Spacer(Modifier.height(Spacing.sm))
            feeContent()
        }
        if (!locked) {
            Spacer(Modifier.height(Spacing.sm))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                modifier = Modifier.fillMaxWidth().testTag("amount-denom-toggle"),
            ) {
                DenomChip(
                    label = symbol,
                    selected = state.mode == AmountMode.TOKEN,
                    enabled = true,
                ) { onToggle(AmountMode.TOKEN) }
                DenomChip(
                    label = fiatCurrencyCode,
                    selected = state.mode == AmountMode.FIAT,
                    enabled = fiatAvailable,
                ) { onToggle(AmountMode.FIAT) }
                if (onMax != null) {
                    DenomChip(
                        label = stringResource(R.string.keypad_max),
                        selected = false,
                        enabled = maxEnabled,
                        testTag = "amount-max",
                        selectable = false,
                    ) { onMax() }
                }
            }
            if (!fiatAvailable && symbol.isNotEmpty()) {
                Text(
                    // Wave14: no-price disclosure full ink.
                    stringResource(R.string.keypad_no_price),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
                    textAlign = TextAlign.Center,
                    // Wave43: no-price disclosure uncapped.
                    maxLines = Int.MAX_VALUE,
                )
            }
            if (showKeypad) {
                Spacer(Modifier.height(Spacing.sm))
                WalletKeypad(
                    onDigit = onDigit,
                    onDot = onDot,
                    onBackspace = onBackspace,
                )
            }
        }
    }
}

@Composable
private fun DenomChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    testTag: String? = null,
    selectable: Boolean = true,
    onClick: () -> Unit,
) {
    // B1: chip radius, tint-selected, no border slab; 48dp floor.
    // D5 a11y: button role + selected state (MAX is a plain
    // action, not a selection); selected also semibold so
    // state is never colour alone.
    var m = Modifier.sizeIn(minWidth = SizeTokens.TouchTarget, minHeight = SizeTokens.TouchTarget)
        // Wave30: ripple clipped to pill + paired ink
        // (selected primary / resting variant ground).
        .clip(MaterialTheme.shapes.large)
        .clickable(
            interactionSource = null,
            indication = androidx.compose.material3.ripple(
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            ),
            enabled = enabled,
            role = androidx.compose.ui.semantics.Role.Button,
        ) { onClick() }
        .semantics(mergeDescendants = true) {
            if (selectable) this.selected = selected
        }
    testTag?.let { m = m.testTag(it) }
    // F0: denom/MAX are filled pills; selected = brand
    // container, resting = warm fill (never bare text).
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        // Wave29: denom chip surface content ink explicit.
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        modifier = m,
    ) {
        androidx.compose.foundation.layout.Box(
            contentAlignment = Alignment.Center,
            // Wave35: denom label vertical padding —
            // wrapped label touched the pill edges.
            modifier = Modifier.padding(
                horizontal = Spacing.lg, vertical = Spacing.sm,
            ),
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) {
                        androidx.compose.ui.text.font.FontWeight.SemiBold
                    } else {
                        androidx.compose.ui.text.font.FontWeight.Medium
                    },
                ),
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                    selected -> MaterialTheme.colorScheme.onPrimary
                    else -> MaterialTheme.colorScheme.onSurface
                },
                // Wave35: denom label wraps whole,
                // centred in its pill.
                maxLines = Int.MAX_VALUE,
                textAlign = androidx.compose.ui.text.style
                    .TextAlign.Center,
            )
        }
    }
}

/**
 * Convenience: the hero/secondary strings for [state] against
 * one asset, computed through the policy (single source).
 * [fiatFormat] renders a USD value in the display currency
 * (the caller's usdText/FiatDisplay plumbing); [fiatExactFormat]
 * renders a value already in display-currency units (the
 * user's own fiat entry, shown as the secondary line while the
 * token estimate is on the hero).
 */
fun amountDisplayTexts(
    state: AmountEntryState,
    decimals: Int,
    usdPrice: java.math.BigDecimal?,
    fxRate: java.math.BigDecimal,
    symbol: String,
    fiatFormat: (java.math.BigDecimal) -> String,
    fiatExactFormat: (java.math.BigDecimal) -> String,
): Pair<String, String?> {
    // BH-306: hero figure grouped ("1,234,567.89", never a
    // bare digit run); the buffer itself stays ungrouped.
    val display = com.bawa.wallet.ui.MoneyScreensPolicy.groupPlain(
        AmountEntryPolicy.displayText(state, decimals, usdPrice, fxRate),
    )
    val secondary = when {
        // The displayed mode is not the entry: the secondary
        // line is the exact entry itself, in its denomination.
        state.mode != state.authoritative -> when (state.authoritative) {
            AmountMode.TOKEN -> state.tokenText.takeIf { it.isNotEmpty() }
                ?.let {
                    "${com.bawa.wallet.ui.MoneyScreensPolicy.groupPlain(it)} $symbol"
                }
            AmountMode.FIAT -> state.fiatText.takeIf { it.isNotEmpty() }
                // F-03: same plain-decimal gate as submission —
                // a restored "1e3" buffer must not display as
                // $1,000 on the secondary line while
                // submissionRaw refuses it.
                ?.let { com.bawa.wallet.qr.PlainDecimal.parse(it) }
                ?.let { fiatExactFormat(it) }
        }
        // The displayed mode is the entry: the secondary line
        // is its estimate in the other denomination.
        else -> AmountEntryPolicy.secondaryEstimate(state, decimals, usdPrice, fxRate)
            ?.let { est ->
                when (state.authoritative) {
                    AmountMode.TOKEN -> "≈ " + fiatFormat(est)
                    AmountMode.FIAT -> "≈ " + com.bawa.wallet.ui
                        .MoneyScreensPolicy.groupPlain(
                            est.setScale(8, java.math.RoundingMode.DOWN)
                                .stripTrailingZeros().toPlainString(),
                        ) + " " + symbol
                }
            }
    }
    return display to secondary
}

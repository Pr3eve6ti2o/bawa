package com.bawa.wallet.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import com.bawa.wallet.ui.LocalAnimatorScale
import com.bawa.wallet.ui.Motion
import com.bawa.wallet.ui.WorkingButtonContent
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.theme.AlphaTokens
import com.bawa.wallet.ui.theme.SemanticColors
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.asFigures
import com.bawa.wallet.ui.theme.asMono
import com.bawa.wallet.ui.theme.successColor
import com.bawa.wallet.ui.theme.warningColor
import com.bawa.wallet.ui.theme.segmentInactiveColor

/**
 * Makeover III F0: the ONE kit home. The audit found three
 * kits (HouseKit 5 call sites, UiKit2, Widgets) and 436 raw
 * Material buttons re-deciding height/shape/colour/disabled
 * look per screen. From F0 every shared component lives
 * here. B7 (final consolidation): UiKit2.kt is deleted —
 * StripRow/nav icon moved here verbatim; Widgets
 * keeps only token/mascot/empty-art plus the two wrappers
 * (SectionLabel/StatusChip) the frozen Defense.kt still
 * calls, recorded in makeover3/fragments/b7-whole-app.md.
 *
 * Grammar (PLAN.md §3; compose-unstyled drives primitive
 * semantics — behaviour/accessibility first, our tokens own
 * every pixel; nowinandroid drives thin-wrapper discipline):
 * - Makeover IV F0 "ink, light, figures": fill separates,
 *   borders only on fields/selection/QR/safety. Shape is
 *   owned by component kind, never passed by screens:
 *   chip 10, field/control 16, group card 20, hero panel
 *   28, sheet/dialog 28 (RadiusTokens); CTA is a solid thumb pill,
 *   secondary a tonal fill, chips pills, rows live inside
 *   filled groups with internal hairlines.
 * - Sizes come from SizeTokens; spacing from Spacing;
 *   alpha from AlphaTokens. No dp literals except through
 *   tokens (Hairline included).
 * - Text defaults to onSurface; onSurfaceVariant is
 *   metadata only (subtitle, fact label, placeholder).
 * - Every interactive component is ≥48dp; disabled states
 *   stay readable (role colours, never grey-on-grey) and
 *   blocker labels are ≤3 words naming the missing step.
 * - Title-only rows; a subtitle survives only when it
 *   carries glanceable state.
 */

// ---------------------------------------------------------------- buttons


/**
 * D4 press feedback: settle scale on Motion's feedback
 * tier; M3 ripple remains the indication. Reduced motion
 * (animator scale 0 / in-app toggle) = no scale.
 */
@Composable
private fun rememberPressScale(
    interaction: MutableInteractionSource,
    enabled: Boolean,
): Float {
    val pressed by interaction.collectIsPressedAsState()
    val animatorScale = LocalAnimatorScale.current
    val scale by animateFloatAsState(
        targetValue = Motion.pressScale(pressed && enabled, animatorScale),
        animationSpec = Motion.pressSpec(animatorScale),
        label = "house-press",
    )
    return scale
}

private fun Modifier.pressScale(scale: Float): Modifier =
    graphicsLayer { scaleX = scale; scaleY = scale }

/**
 * The primary CTA. When [enabled] is false the button
 * shows [blockerLabel] — the missing step, in ≤3 words —
 * instead of its verb, so a disabled button explains
 * itself. Disabled colours stay readable: surface ground,
 * onSurfaceVariant text, hairline edge.
 * [working] keeps the DS-4 spinner-over-label discipline.
 */
@Composable
fun HousePrimaryButton(
    label: String,
    blockerLabel: String? = null,
    enabled: Boolean = true,
    working: Boolean = false,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    // B1: optional content slot (copy-settle crossfade) — the
    // label/blocker discipline above still governs enablement.
    content: (@Composable () -> Unit)? = null,
    fillWidth: Boolean = true,
    // B7 §38: destructive confirm (dialog Remove / Use
    // unverified token) is a filled error CTA, never red
    // text — emphasis follows consequence (C1 FormaUI
    // dialog idea). Words still carry the meaning.
    destructive: Boolean = false,
    containerColor: androidx.compose.ui.graphics.Color? = null,
    contentColor: androidx.compose.ui.graphics.Color? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val press = rememberPressScale(interaction, enabled && !working)
    var m = (if (fillWidth) modifier.fillMaxWidth() else modifier)
        .heightIn(min = SizeTokens.ButtonHeight).pressScale(press)
    testTag?.let { m = m.testTag(it) }
    Button(
        onClick = onClick,
        interactionSource = interaction,
        enabled = enabled && !working,
        modifier = m,
        // F0: solid thumb CTA — group-card radius, tonal
        // elevation, no outline in any state. Disabled is a
        // warm fill with readable ink naming the blocker.
        shape = MaterialTheme.shapes.extraLarge,
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = Spacing.hairline * 2,
            pressedElevation = Spacing.hairline * 2,
            disabledElevation = Spacing.xs * 0,
        ),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor ?: if (destructive) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.primary
            },
            contentColor = contentColor ?: if (destructive) {
                MaterialTheme.colorScheme.onError
            } else {
                MaterialTheme.colorScheme.onPrimary
            },
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        // Wave33: primary padding on the house xl margin
        // (secondary already pinned it; primary took the
        // library 24dp, so stacked CTAs misaligned).
        contentPadding = PaddingValues(horizontal = Spacing.xl),
    ) {
        WorkingButtonContent(working) {
            if (content != null && enabled) {
                content()
            } else {
                Text(
                    if (enabled || blockerLabel == null) label else blockerLabel,
                    style = MaterialTheme.typography.titleMedium,
                    // Wave26: button verb explicit ink
                    // (the colours this button declares).
                    color = if (!enabled || working) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else if (destructive) {
                        MaterialTheme.colorScheme.onError
                    } else {
                        MaterialTheme.colorScheme.onPrimary
                    },
                    // Wave33: long blocker verb wraps
                    // whole, centred (was start-aligned
                    // ragged lines inside the pill).
                    maxLines = Int.MAX_VALUE,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * The secondary action: tonal-filled, same height/blocker
 * discipline as the primary, quieter ground. One species
 * replaces the 106 raw OutlinedButtons that each re-decided
 * this. Does not fill width by default — the caller owns
 * placement; pass fillMaxWidth in [modifier] for a stacked
 * secondary.
 */
@Composable
fun HouseSecondaryButton(
    label: String,
    blockerLabel: String? = null,
    enabled: Boolean = true,
    working: Boolean = false,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    content: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val press = rememberPressScale(interaction, enabled && !working)
    var m = modifier.heightIn(min = SizeTokens.ButtonHeight).pressScale(press)
    testTag?.let { m = m.testTag(it) }
    // F0: secondary is a tonal fill, never an outlined twin
    // of the primary (outline-box disease). Same height and
    // blocker discipline; quieter ground, ink text.
    Button(
        onClick = onClick,
        interactionSource = interaction,
        enabled = enabled && !working,
        modifier = m,
        shape = MaterialTheme.shapes.extraLarge,
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = Spacing.xs * 0,
            pressedElevation = Spacing.xs * 0,
            disabledElevation = Spacing.xs * 0,
        ),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        contentPadding = PaddingValues(horizontal = Spacing.xl),
    ) {
        WorkingButtonContent(working) {
            if (content != null && enabled) {
                content()
            } else {
                Text(
                    if (enabled || blockerLabel == null) label else blockerLabel,
                    style = MaterialTheme.typography.titleMedium,
                    // Wave26: button verb explicit ink.
                    color = if (!enabled || working) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme
                            .onSecondaryContainer
                    },
                    // Wave33: verb wraps whole, centred.
                    maxLines = Int.MAX_VALUE,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * The text action: no ground, primary ink, 48dp floor.
 * Replaces raw TextButtons (188 call sites) whose heights
 * and disabled looks drifted per screen. Disabled stays
 * onSurfaceVariant — readable, not faded primary.
 */
@Composable
fun HouseTextButton(
    label: String,
    blockerLabel: String? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    // B7 §38: destructive dialog actions read red — the
    // consequence colour, never colour alone (the verb and
    // the dialog body carry the meaning in words).
    destructive: Boolean = false,
    // D6 polish: edge-aligned callers (home sort / Add
    // token) pass true so the label sits on the page
    // margin like every other row's text, not 12dp in.
    edgeAligned: Boolean = false,
    edgeAlignEnd: Boolean = false,
    // RETEST10H VA-07: standalone actions (Export CSV, Copy
    // payment link) get a tonal pill ground so they read as
    // buttons, not plain text. Dialog/inline actions keep
    // the bare text form.
    pill: Boolean = false,
    // Wave33: opt-in bodyMedium verb (banner/safety
    // action species); default labelLarge keeps
    // home/Activity callers unchanged.
    strongLabel: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val press = rememberPressScale(interaction, enabled)
    var m = modifier.heightIn(min = SizeTokens.TouchTarget).pressScale(press)
    // D6: the M3 58dp min width centres a short label
    // ("Value") ~10dp off the margin even at zero padding;
    // edge-aligned buttons take the 48dp floor and align
    // the label to their edge instead.
    if (edgeAligned) m = m.widthIn(min = SizeTokens.TouchTarget)
    testTag?.let { m = m.testTag(it) }
    TextButton(
        onClick = onClick,
        interactionSource = interaction,
        enabled = enabled,
        modifier = m,
        shape = if (pill) MaterialTheme.shapes.extraLarge else MaterialTheme.shapes.small,
        colors = ButtonDefaults.textButtonColors(
            containerColor = if (pill) {
                MaterialTheme.colorScheme.surfaceVariant
            } else {
                Color.Transparent
            },
            disabledContainerColor = if (pill) {
                MaterialTheme.colorScheme.surfaceVariant
            } else {
                Color.Transparent
            },
            contentColor = if (destructive) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.primary
            },
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        contentPadding = PaddingValues(horizontal = if (edgeAligned) Spacing.xs * 0 else Spacing.md),
    ) {
        Text(
            if (enabled || blockerLabel == null) label else blockerLabel,
            style = if (strongLabel) {
                MaterialTheme.typography.bodyMedium
            } else {
                MaterialTheme.typography.labelLarge
            },
            // Wave26: button verb explicit ink.
            color = if (!enabled) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else if (destructive) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.primary
            },
            // D7: NO fillMaxWidth here. In a Row with a
            // weight spacer (home Value / Add token) the
            // fill made the button claim the whole row and
            // pushed "Add token" offscreen — invisible and
            // untappable in every D6/D7 home capture. The
            // button wraps its label; zero padding puts the
            // label on the margin.
            // Wave34: pill verb wraps whole, centred
            // (standalone pill species; bare/edge forms
            // keep their start/end alignment).
            maxLines = Int.MAX_VALUE,
            textAlign = if (pill) {
                TextAlign.Center
            } else if (edgeAlignEnd) {
                TextAlign.End
            } else {
                TextAlign.Start
            },
        )
    }
}

/**
 * Icon-only action on the 48dp floor. [contentDescription]
 * is required — an ambiguous icon is labelled, never bare.
 * Disabled glyph takes the Disabled alpha over
 * onSurfaceVariant; the target never shrinks.
 */
@Composable
fun HouseIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    tint: Color? = null,
    homePressed: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val press = rememberPressScale(interaction, enabled)
    val pressedState by interaction.collectIsPressedAsState()
    // VH-501: per-theme pressed ground (was Light in all
    // themes = 1.98:1 in Dark/Night); glyph ink onSurface.
    val pressedGround = com.bawa.wallet.ui.theme.homePressedColor()
    val discColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (homePressed && pressedState && enabled)
            pressedGround
        else MaterialTheme.colorScheme.surfaceVariant, label = contentDescription)
    // BH-016: requiredSize — a squeezed parent column must
    // not shrink the target below the 48dp floor.
    var m = modifier.requiredSize(SizeTokens.TouchTarget).pressScale(press)
    testTag?.let { m = m.testTag(it) }
    // Anatomy: grey circle behind the glyph.
    IconButton(
        onClick = onClick, enabled = enabled,
        // Wave32: disc ripple clipped to the circle.
        modifier = m.clip(CircleShape).background(discColor, CircleShape),
        interactionSource = interaction,
        // Wave28: icon-button explicit house colours,
        // not library defaults (glyph tint below).
        colors = androidx.compose.material3
            .IconButtonDefaults.iconButtonColors(
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = MaterialTheme.colorScheme
                    .onSurfaceVariant,
            ),
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = tint ?: if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
                    .copy(alpha = AlphaTokens.Disabled)
            },
            modifier = Modifier.size(SizeTokens.IconGlyph),
        )
    }
}

// ---------------------------------------------------------------- top bar

/**
 * The one header: back + title + optional actions. Replaces
 * the hand-built header/back row every screen improvised
 * (TopAppBar ×0 in the audit). Title ≤5 words, one line;
 * the container owns page margin, the bar owns the 48dp
 * floor and thumb-side back target.
 */
@Composable
fun HouseTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    // SA-01 batch12: null resolves the localised
    // house_back default inside the composable.
    backContentDescription: String? = null,
    // B13-04: titles wrap by default — the one-line cap
    // ellipsised fixed headings at fontScale 2.0 / in ES
    // whenever a bar also carried actions. A caller may
    // still opt back into the single-line layout.
    wrapTitle: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val backLabel = backContentDescription
        ?: stringResource(R.string.house_back)
    Row(
        // Wave35: header back/actions align with the
        // first title line when it wraps tall at large
        // font; normal font unchanged.
        verticalAlignment = if (
            androidx.compose.ui.platform.LocalDensity
                .current.fontScale > 1.15f
        ) {
            Alignment.Top
        } else {
            Alignment.CenterVertically
        },
        modifier = modifier.fillMaxWidth().heightIn(min = SizeTokens.TouchTarget),
    ) {
        if (onBack != null) {
            HouseIconButton(
                icon = AppIcons.ChevronLeftOutline,
                contentDescription = backLabel,
                onClick = onBack,
            )
            Spacer(Modifier.width(Spacing.xs))
        }
        Text(
            title,
            // VA-01: top-bar title steps down 26sp Bold ->
            // headlineSmall 22sp SemiBold (mainstream range);
            // headlineMedium stays for in-page figures/titles.
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = if (wrapTitle) Int.MAX_VALUE else 1,
            overflow = TextOverflow.Ellipsis,
            // D5 a11y: screen title is a TalkBack heading.
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        actions()
    }
}

/**
 * Connect3h visual B1: the menu-disc species, once.
 * Icon-container grammar app-wide: identity = circle 40
 * (token/dapp/account/contact/activity/positions),
 * menu = squircle 40 (this, shapes.small tint + ink
 * glyph 24), action = grey circle/pill (HouseIconButton,
 * HouseQuickAction), status = circle 28 (StripIconDisc).
 * Settings/More/Doorway hand-copied this disc three
 * times; they delegate here now. Decorative: the row
 * title names the destination.
 */
@Composable
fun HouseMenuDisc(
    icon: ImageVector,
    discColor: Color,
    size: Dp = SizeTokens.IconDisc,
    // Doorway rows sit on the flat grey ground instead
    // of a family tint; same silhouette and glyph.
    tinted: Boolean = true,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size)
            .background(
                if (tinted) {
                    discColor.copy(
                        alpha = com.bawa.wallet.ui.theme.AlphaTokens.Tint,
                    )
                } else {
                    discColor
                },
                MaterialTheme.shapes.small,
            ),
    ) {
        // Wave30: disc ground content ink explicit.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides
                MaterialTheme.colorScheme.onSurface,
        ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(
                if (size == SizeTokens.IconDisc) {
                    SizeTokens.IconGlyph
                } else {
                    SizeTokens.GlyphSmall
                },
            ),
        )
        }
    }
}

/**
 * Connect3h visual B1: the big-title header species,
 * once. Two header species exist by design: this one
 * for tab/money roots (headlineMedium title, optional
 * text Back above it) and [HouseTopBar] for sub-screens
 * (headlineSmall + grey-circle chevron). Send/Swap/
 * Receive hand-rolled this x6 with drifting spacing;
 * the anatomy (words, order, heading semantics) is
 * unchanged, only the container is shared. No back
 * affordance at a tab root — callers pass onBack only
 * when the screen is not the root (QA2-007).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun HouseBigTitleHeader(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    // Receive: the account line rides the title row's
    // trailing edge and wraps under it at large fonts.
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (onBack != null) {
            HouseTextButton(
                label = stringResource(R.string.common_back),
                // Edge-aligned with the title below.
                edgeAligned = true,
                onClick = onBack,
            )
        }
        if (trailing == null) {
            Text(
                title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
                    .semantics { heading() },
            )
        } else {
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(end = Spacing.sm)
                        .semantics { heading() },
                )
                // Wave35: big-title trailing aligns with
                // the first title line at large font.
                Box(
                    modifier = Modifier.align(
                        if (
                            androidx.compose.ui.platform
                                .LocalDensity.current
                                .fontScale > 1.15f
                        ) {
                            Alignment.Top
                        } else {
                            Alignment.CenterVertically
                        },
                    ),
                ) {
                    trailing()
                }
            }
        }
    }
}

/**
 * Connect3h visual B3: hero-figure size, once. Home
 * total, unified total and token price all step down
 * by chars x fontScale (HeroPricePolicy) instead of
 * clipping mid-figure; each had (or lacked) its own
 * copy of the ladder.
 */
@Composable
fun heroFigureStyle(text: String): androidx.compose.ui.text.TextStyle {
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    return when (com.bawa.wallet.ui.HeroPricePolicy.size(text, fontScale)) {
        com.bawa.wallet.ui.HeroPricePolicy.Size.LARGE ->
            MaterialTheme.typography.headlineLarge
        com.bawa.wallet.ui.HeroPricePolicy.Size.MEDIUM ->
            MaterialTheme.typography.headlineMedium
        com.bawa.wallet.ui.HeroPricePolicy.Size.TITLE ->
            MaterialTheme.typography.titleLarge
        com.bawa.wallet.ui.HeroPricePolicy.Size.COMPACT ->
            MaterialTheme.typography.titleMedium
        com.bawa.wallet.ui.HeroPricePolicy.Size.SMALL ->
            MaterialTheme.typography.titleSmall
    }
}

// ---------------------------------------------------------------- rows

/**
 * The one row: optional leading visual, title-only by
 * default, optional state subtitle (metadata), optional
 * end value, optional chevron. Navigating rows merge
 * semantics into one node and stand on the RowMinHeight
 * floor; static rows keep the same rhythm. The container
 * owns horizontal margin; the row owns vertical rhythm.
 */
// Anatomy Batch A: menu-species params (minHeight/
// verticalPadding) pushed the one shared row over detekt's
// length/parameter thresholds; splitting the house row
// would fork the species the package just unified.
// Suppressed at the site, like SwapSheets.
@Suppress("LongParameterList", "LongMethod")
@Composable
fun HouseRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    valueMono: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    chevron: Boolean = false,
    showDivider: Boolean = false,
    enabled: Boolean = true,
    minHeight: Dp = SizeTokens.RowMinHeight,
    // Anatomy package (VH-402/403): the default row IS the
    // menu species — floor 64, vpad sm, disc 44. The old md
    // default made default callers (contacts) a taller
    // 68-70dp species beside More's 64dp rows.
    verticalPadding: Dp = Spacing.sm,
    testTag: String? = null,
    // VA-10: the title is the row's identity — it gets two
    // lines before ellipsis; the subtitle (metadata) is the
    // one capped below. Callers may still pass 1/MAX_VALUE.
    titleMaxLines: Int = 2,
    // Stacked live values (Settings hub) render at value
    // strength — bodyMedium/onSurface — not metadata strength.
    subtitleStrong: Boolean = false,
    // Wave12: mono identity subtitle (xpub short
    // address) — smaller mono species so the token
    // stays whole instead of wrapping mid-address.
    subtitleMono: Boolean = false,
    // Wave32: opt-in row state (choice/expander rows);
    // defaults keep home + every other caller unchanged.
    selected: Boolean? = null,
    stateText: String? = null,
    chevronExpanded: Boolean? = null,
    role: Role = Role.Button,
    onClick: (() -> Unit)? = null,
) {
    var outer = modifier
    testTag?.let { outer = outer.testTag(it) }
    // Wave14: at large fonts the side value column
    // (weight 0.82) squeezed the title into mid-word
    // breaks at 320dp/font2.0 (wave13 leftover). The
    // value stacks under title/subtitle in reading
    // order; normal-font rows are byte-identical.
    val stackedValue = value != null &&
        androidx.compose.ui.platform.LocalDensity.current
            .fontScale > 1.15f
    Column(modifier = outer) {
        var row = Modifier.fillMaxWidth().heightIn(min = minHeight)
        if (onClick != null) {
            // Connect3h: ripple clipped to the card radius
            // (square ripple corners showed over group cards).
            row = row.clip(MaterialTheme.shapes.large)
                // Wave34: row ripple paired onSurface ink,
                // not ambient (clip already house radius).
                .clickable(
                    interactionSource = null,
                    indication = androidx.compose.material3.ripple(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    enabled = enabled, role = role,
                ) { onClick() }
                .semantics(mergeDescendants = true) {
                    // Wave32: spoken choice/expander state.
                    if (selected != null) this.selected = selected
                    if (stateText != null) stateDescription = stateText
                }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = row.padding(vertical = verticalPadding),
        ) {
            if (leading != null) {
                leading()
                Spacer(Modifier.width(Spacing.md))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = titleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null && subtitleStrong &&
                    subtitle.split(' ', '·').any { it.length > 12 }
                ) {
                    // Wave17 capture: a long-token strong
                    // subtitle (VERYLONGMEMECOIN · Wrapped)
                    // broke mid-token at 320dp/font2.0 —
                    // fitted whole, house species. Plain
                    // sentences keep wrapping whole words;
                    // non-strong (home) rows unchanged.
                    HouseFittedToken(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                } else if (subtitle != null) {
                    Text(
                        subtitle,
                        style = if (subtitleMono) {
                            // Wave30: mono address identity at
                            // body strength (was bodySmall).
                            MaterialTheme.typography.bodyMedium
                                .asMono()
                        } else if (subtitleStrong) {
                            MaterialTheme.typography.bodyMedium
                        } else {
                            MaterialTheme.typography.bodySmall
                        },
                        color = if (subtitleStrong || subtitleMono) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        // VA-10: metadata caps at two lines.
                        // subtitleStrong is a stacked live
                        // value (money) — never ellipsised.
                        // Wave21: mono subtitle is address
                        // identity (xpub) — uncapped too.
                        maxLines = if (subtitleStrong || subtitleMono) {
                            Int.MAX_VALUE
                        } else {
                            2
                        },
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (stackedValue) {
                    Text(
                        value.orEmpty(),
                        style = MaterialTheme.typography
                            .bodyMedium.asFigures(),
                        color = MaterialTheme.colorScheme
                            .onSurface,
                    )
                }
            }
            if (value != null && !stackedValue) {
                Spacer(Modifier.width(Spacing.md))
                Text(
                    value,
                    // VA-20: the value column is figures by
                    // design — tabular always (valueMono kept
                    // as a legacy opt-in; renaming it would
                    // churn every caller incl. NonEvm).
                    style = MaterialTheme.typography.bodyMedium
                        .asFigures(),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.End,
                    // VA-10: cap the value at ~45% of the
                    // title/value space (1 : 0.82) so a long
                    // value wraps instead of squeezing the
                    // title column to nothing. Connect3h
                    // capture: fill=false left short values
                    // floating mid-row; fill=true + End
                    // keeps values at the right edge.
                    modifier = Modifier.weight(0.82f),
                )
            }
            if (chevron) {
                Spacer(Modifier.width(Spacing.xs))
                Icon(
                    // Wave32: expander chevron follows state.
                    when (chevronExpanded) {
                        true -> AppIcons.ChevronUpOutline
                        false -> AppIcons.ChevronDownOutline
                        null -> AppIcons.ChevronRightOutline
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(SizeTokens.GlyphSmall),
                )
            }
        }
        if (showDivider) {
            // Visual1h: divider starts at the text column,
            // never running under the leading disc.
            HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = if (leading != null) {
                    Modifier.padding(
                        start = SizeTokens.IconDisc + Spacing.md,
                    )
                } else {
                    Modifier
                },
            )
        }
    }
}

/**
 * The one selector row: a filled control naming what is
 * chosen and its current value, chevron says it opens.
 * Replaces the five asset-selector languages' row species
 * and PickerField's improvised button; the sheet/menu it
 * opens stays the caller's.
 */
@Composable
fun HouseSelectorRow(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    testTag: String? = null,
    onClick: () -> Unit,
) {
    var m = modifier.fillMaxWidth()
    testTag?.let { m = m.testTag(it) }
    // Filled selector at card radius (20), the same
    // silhouette as the group card it sits inside.
    // Anatomy loop 2: flat grey selector panel.
    Surface(
        shape = MaterialTheme.shapes.medium,
        // Visual1h: surface ground so the control stays
        // visible inside a surfaceVariant group card.
        color = MaterialTheme.colorScheme.surface,
        // Wave28: selector surface content ink explicit.
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = Spacing.xs * 0,
        modifier = m,
    ) {
        Row(
            // Wave35: selector disc/chevron align with
            // the first identity line at large font.
            verticalAlignment = if (
            androidx.compose.ui.platform.LocalDensity
                .current.fontScale > 1.15f
        ) {
            Alignment.Top
        } else {
            Alignment.CenterVertically
        },
            modifier = Modifier
                // Wave30: ripple clipped to selector
                // silhouette + paired onSurface ink.
                .clip(MaterialTheme.shapes.medium)
                .clickable(
                    interactionSource = null,
                    indication = androidx.compose.material3.ripple(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    enabled = enabled, role = Role.Button,
                ) { onClick() }
                .semantics(mergeDescendants = true) {}
                .heightIn(min = SizeTokens.ButtonHeight)
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        ) {
            if (leading != null) {
                leading()
                Spacer(Modifier.width(Spacing.md))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    // Wave16: selector field identity body strength.
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    // B13-04: selector label is field identity.
                    // Wave20: selector identity uncapped.
                    maxLines = Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!value.contains(' ')) {
                    // Wave14: single-token value (symbol)
                    // measured-fit whole, never mid-word.
                    HouseFittedToken(
                        text = value,
                        style = MaterialTheme.typography
                            .titleMedium,
                        color = if (enabled) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme
                                .onSurfaceVariant
                        },
                    )
                } else Text(
                    value,
                    // Wave14: step down at large font so a
                    // long symbol stays whole instead of
                    // breaking mid-word (320dp/font2.0
                    // capture: VERYLONGME/MECOIN).
                    style = if (
                        androidx.compose.ui.platform.LocalDensity
                            .current.fontScale > 1.15f
                    ) {
                        MaterialTheme.typography.titleSmall
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    // D7: wrap, never truncate. At font 2.0
                    // Receive's "Send on Ethereum only" —
                    // the network-safety line — ellipsised
                    // to "Send on Ethereu…". B13-04: the
                    // two-line cap still cut it at narrow
                    // width + font 2.0; the value is
                    // uncapped and the row height grows
                    // (heightIn min).
                    maxLines = Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    // Wave14: selector subtitle is the
                    // chosen thing's identity (network /
                    // account), not metadata.
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(Modifier.width(Spacing.sm))
            Icon(
                AppIcons.ChevronDownOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(SizeTokens.GlyphSmall),
            )
        }
    }
}

/**
 * Option picker: selector row + dropdown menu. The
 * PickerField species, now on the one selector grammar.
 */
@Composable
fun HousePickerField(
    label: String,
    value: String,
    options: List<String>,
    onSelect: (Int) -> Unit,
    // Wave25: opt-in menu option bodyMedium full ink
    // (identity/money options, not library labelLarge);
    // default off keeps Activity caller unchanged.
    strongMenuOption: Boolean = false,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        HouseSelectorRow(
            title = label,
            value = value,
            onClick = { expanded = true },
        )
        HouseMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEachIndexed { index, option ->
                // BH-201: the current choice is marked and
                // announced selected — every option used to
                // expose sel=0, including the active value.
                val isCurrent = option == value
                HouseMenuItem(
                    modifier = Modifier.semantics { selected = isCurrent },
                    trailingIcon = if (isCurrent) {
                        {
                            Icon(
                                AppIcons.CheckOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(SizeTokens.IconGlyph),
                            )
                        }
                    } else {
                        null
                    },
                    text = {
                        // Wave25: menu option identity
                        // bodyMedium full ink when opted in.
                        if (strongMenuOption) {
                            Text(
                                option,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        } else {
                            // Wave36: menu option explicit
                            // labelLarge + stated ink,
                            // uncapped (was bare Text).
                            Text(
                                option,
                                style = MaterialTheme.typography.labelLarge,
                                color = androidx.compose.material3.LocalContentColor.current,
                                maxLines = Int.MAX_VALUE,
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelect(index)
                    },
                    // Wave26: menu colours follow the
                    // strong option opt-in.
                    strongColors = strongMenuOption,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- search

/**
 * The one search field: leading glyph, placeholder as
 * metadata, clear action on the 48dp floor once text
 * exists, IME search action. Replaces the four search
 * fields / three behaviours the audit found; callers keep
 * their filtering, the field owns look and targets.
 */
@Composable
fun HouseSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    testTag: String? = null,
    onSearch: (() -> Unit)? = null,
    // BH-406: search surfaces opened by an explicit Search tap
    // focus immediately (keyboard up, no second tap).
    autoFocus: Boolean = false,
) {
    val focusRequester = androidx.compose.runtime.remember {
        androidx.compose.ui.focus.FocusRequester()
    }
    androidx.compose.runtime.LaunchedEffect(autoFocus) {
        if (autoFocus) {
            // Let the surface settle before raising the IME.
            kotlinx.coroutines.delay(80)
            runCatching { focusRequester.requestFocus() }
        }
    }
    // B3: the tag rides the text field itself, so a test (or
    // a11y focus) addressing the tag reaches the editable
    // node, not the decorative surface around it.
    // F0: filled search pill (distinct silhouette), no outline.
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant,
        // Wave28: search surface content ink explicit.
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            // Wave36: search glyph/clear align with
            // the first placeholder line at large
            // font (placeholder wraps tall).
            verticalAlignment = if (
                androidx.compose.ui.platform.LocalDensity
                    .current.fontScale > 1.15f
            ) {
                Alignment.Top
            } else {
                Alignment.CenterVertically
            },
            modifier = Modifier.heightIn(min = SizeTokens.ButtonHeight)
                .padding(
                    start = Spacing.lg, end = Spacing.xs,
                    top = if (
                        androidx.compose.ui.platform.LocalDensity
                            .current.fontScale > 1.15f
                    ) Spacing.sm else Spacing.xs * 0,
                    bottom = if (
                        androidx.compose.ui.platform.LocalDensity
                            .current.fontScale > 1.15f
                    ) Spacing.sm else Spacing.xs * 0,
                ),
        ) {
            Icon(
                AppIcons.SearchOutline,
                contentDescription = null,
                // Wave34: disabled search glyph muted ink.
                tint = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(SizeTokens.IconGlyph),
            )
            Spacer(Modifier.width(Spacing.md))
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                // Connect3h: typed text matches the
                // placeholder's bodyMedium — no 1sp size
                // jump on first keystroke (VA-11 kept the
                // placeholder small for fit; now both fit).
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    // Wave34: disabled search text muted ink.
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme
                            .onSurfaceVariant
                    },
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
                modifier = Modifier.weight(1f)
                    .focusRequester(focusRequester)
                    // D5 a11y: the placeholder is the field's
                    // label for TalkBack (BasicTextField has
                    // no label slot of its own).
                    .semantics { contentDescription = placeholder }
                    .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
                decorationBox = { inner ->
                    if (value.isEmpty()) {
                        // Placeholder = typed size (above),
                        // muted colour only.
                        Text(
                            placeholder,
                            // Wave16: placeholder steps down at
                            // large font, whole not ellipsised
                            // (320dp/font2.0 picker capture).
                            style = if (
                                androidx.compose.ui.platform.LocalDensity
                                    .current.fontScale > 1.3f
                            ) {
                                MaterialTheme.typography.labelLarge
                            } else {
                                MaterialTheme.typography.bodyMedium
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            // Wave16 batch2 (capture): at
                            // font2.0 even stepped-down
                            // placeholder ellipsised
                            // ("Search toke…") — wrap whole
                            // words instead.
                            // Wave22: placeholder uncapped —
                            // the 2-line cap still ellipsised
                            // long scope placeholders at
                            // 320dp/font2.0; the row grows.
                            maxLines = Int.MAX_VALUE,
                            overflow = TextOverflow.Ellipsis,
                            // BH-806: the field node already
                            // carries the placeholder as its
                            // contentDescription; the visible
                            // placeholder text must not be a
                            // second identical a11y stop.
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                    }
                    inner()
                },
            )
            // Wave34: clear gated on enabled (a disabled
            // field's clear stayed tappable).
            if (value.isNotEmpty() && enabled) {
                HouseIconButton(
                    icon = AppIcons.CloseOutline,
                    contentDescription = stringResource(R.string.house_clear_search),
                    onClick = { onValueChange("") },
                )
            }
        }
    }
}

// ---------------------------------------------------------------- banner

enum class HouseBannerTone { NEUTRAL, CAUTION, DANGER }

/** B1: the one ScreenLevel→tone mapping (was Widgets.WarningBanner). */
fun com.bawa.wallet.send.ScreenLevel.toHouseBannerTone(): HouseBannerTone = when (this) {
    com.bawa.wallet.send.ScreenLevel.DANGER -> HouseBannerTone.DANGER
    com.bawa.wallet.send.ScreenLevel.CAUTION -> HouseBannerTone.CAUTION
    else -> HouseBannerTone.NEUTRAL
}

/**
 * Consequence-first banner: the caller's text leads with
 * what happens, colour and icon follow the word, at most
 * one action. CAUTION/DANGER keep their contrast-pinned
 * container pairings (warning tint now AlphaTokens.Tint;
 * the lighter composite only raises the pinned ratio);
 * NEUTRAL is raised surface + hairline, not a
 * surfaceVariant slab. Safety wording is the caller's,
 * verbatim — the banner never edits it.
 */
@Composable
fun HouseBanner(
    text: String,
    modifier: Modifier = Modifier,
    tone: HouseBannerTone = HouseBannerTone.NEUTRAL,
    actionLabel: String? = null,
    actionTestTag: String? = null,
    testTag: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val (bg, fg) = when (tone) {
        HouseBannerTone.DANGER ->
            MaterialTheme.colorScheme.errorContainer to
                MaterialTheme.colorScheme.onErrorContainer
        HouseBannerTone.CAUTION ->
            SemanticColors.Warning.copy(alpha = AlphaTokens.Tint) to warningColor()
        HouseBannerTone.NEUTRAL ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurface
    }
    var m = modifier.fillMaxWidth()
    testTag?.let { m = m.testTag(it) }
    // D5 a11y: a banner that appears (wrong password,
    // gate warning) announces itself; danger interrupts,
    // caution queues politely, neutral stays silent.
    m = when (tone) {
        HouseBannerTone.DANGER ->
            m.semantics { liveRegion = LiveRegionMode.Assertive }
        HouseBannerTone.CAUTION ->
            m.semantics { liveRegion = LiveRegionMode.Polite }
        HouseBannerTone.NEUTRAL -> m
    }
    // F0/B7 §39: filled banner in every tone at control
    // radius (16); safety emphasis is the tone fill + icon
    // + words, never an outline box.
    Surface(
        color = bg,
        // Wave28: banner surface content ink explicit.
        contentColor = fg,
        shape = MaterialTheme.shapes.small,
        modifier = m,
    ) {
        // Wave33 capture: at large font the inline action
        // squeezed banner words into mid-word breaks at
        // 320dp/font2.0 — action stacks under the text
        // whole; normal font keeps the inline row.
        val stackedAction = actionLabel != null &&
            onAction != null &&
            androidx.compose.ui.platform.LocalDensity.current
                .fontScale > 1.15f
        Column(
            modifier = Modifier.padding(
                start = Spacing.lg,
                end = if (actionLabel != null && onAction != null &&
                    !stackedAction
                ) Spacing.xs else Spacing.lg,
                top = Spacing.sm,
                bottom = Spacing.sm,
            ),
        ) {
        Row(
            // B2 coordinator critique: icon aligns with the
            // first line of the text block, not its centre.
            verticalAlignment = Alignment.Top,
        ) {
            if (tone != HouseBannerTone.NEUTRAL) {
                Icon(
                    AppIcons.AlertOutline,
                    contentDescription = null,
                    tint = fg,
                    // Connect3h: 22dp glyph = bodyMedium's
                    // 22sp line, so icon and first text line
                    // share a centre (was 24 + text xs pad).
                    modifier = Modifier.size(SizeTokens.GlyphSmall),
                )
                Spacer(Modifier.width(Spacing.md))
            }
            Text(
                text,
                color = fg,
                style = MaterialTheme.typography.bodyMedium
                    .copy(fontWeight = FontWeight.Medium),
                modifier = Modifier.weight(1f),
            )
            if (actionLabel != null && onAction != null &&
                !stackedAction
            ) {
                HouseTextButton(
                    label = actionLabel,
                    testTag = actionTestTag,
                    // Wave33: banner action verb bodyMedium.
                    strongLabel = true,
                    onClick = onAction,
                )
            }
        }
        if (stackedAction) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                HouseTextButton(
                    label = actionLabel.orEmpty(),
                    testTag = actionTestTag,
                    strongLabel = true,
                    onClick = { onAction?.invoke() },
                )
            }
        }
        }
    }
}

// ---------------------------------------------------------------- states

/**
 * Empty / error / filtered-empty state: art slot, a
 * heading of at most three words, at most one short
 * detail line, one action. Detail is for a consequence
 * the heading cannot carry, never a paragraph.
 */
@Composable
fun HouseStateBlock(
    heading: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    headingTestTag: String? = null,
    detail: String? = null,
    detailTestTag: String? = null,
    actionLabel: String? = null,
    actionTestTag: String? = null,
    onAction: (() -> Unit)? = null,
    art: (@Composable () -> Unit)? = null,
) {
    // F0: a state is a composed filled panel in the content
    // area — art, verdict, one filled action — never small
    // centred text floating in a void.
    // Anatomy loop 3: flat state on page ground —
    // reference empty states are sparse text/art, not
    // a giant grey card. Same words/action/tags.
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.background,
        // Wave28: state surface content ink explicit.
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = Spacing.xs * 0,
        modifier = modifier.fillMaxWidth(),
    ) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
            .padding(
                horizontal = Spacing.xl,
                vertical = if (compact) Spacing.lg else Spacing.xl,
            ),
    ) {
        // B7 §38: every state panel carries art + verdict +
        // one filled action. Callers that pass no scene get
        // the spectacles default instead of bare text.
        if (art != null) {
            art()
        } else {
            EmptyStateArt(
                EmptyScene.BALANCE,
                size = if (compact) {
                    SizeTokens.IconDisc
                } else {
                    SizeTokens.EmptyArtSmall
                },
            )
        }
        Spacer(Modifier.height(Spacing.md))
        var hm: Modifier = Modifier.semantics { heading() }
        headingTestTag?.let { hm = hm.testTag(it) }
        Text(
            heading,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = hm,
        )
        if (detail != null) {
            Spacer(Modifier.height(Spacing.xs))
            var dm: Modifier = Modifier.padding(horizontal = Spacing.lg)
            detailTestTag?.let { dm = dm.testTag(it) }
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = dm,
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(Spacing.md))
            HousePrimaryButton(
                label = actionLabel,
                testTag = actionTestTag,
                fillWidth = false,
                onClick = onAction,
            )
        }
    }
    }
}

// ---------------------------------------------------------------- chips

/**
 * One actionable status, as a chip: icon + short label +
 * chevron. Renders only when something needs the user; a
 * calm state shows nothing. Alert chips take the error
 * role in words and colour together, never colour alone.
 * Pill silhouette per the shape grammar.
 */
@Composable
fun HouseStatusChip(
    label: String,
    icon: ImageVector,
    alert: Boolean = false,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    onClick: () -> Unit,
) {
    // Wave34: status-chip ripple clipped to the pill
    // + paired ink (was square over the silhouette).
    var m = modifier
        .clip(MaterialTheme.shapes.large)
        .clickable(
            interactionSource = null,
            indication = androidx.compose.material3.ripple(
                color = if (alert) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme
                        .onPrimaryContainer
                },
            ),
            role = Role.Button,
        ) { onClick() }
        .semantics(mergeDescendants = true) {}
    testTag?.let { m = m.testTag(it) }
    // F0: filled status pill; calm takes the brand
    // container fill. B1: alert is a caution, not a danger
    // verdict — amber warning tint, never the pink/red
    // error container (that read as a dev alarm on Home).
    Surface(
        shape = MaterialTheme.shapes.large,
        // Anatomy loop 3: grey banner panel like the
        // reference backup banner; warning icon+words
        // keep the caution meaning, not beige fill.
        color = if (alert) {
            MaterialTheme.colorScheme.surfaceVariant
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
        // Wave28: status-chip surface content ink explicit.
        contentColor = if (alert) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        },
        modifier = m,
    ) {
        Row(
            // Wave35: status-chip glyphs align with the
            // first label line at large font.
            verticalAlignment = if (
            androidx.compose.ui.platform.LocalDensity
                .current.fontScale > 1.15f
        ) {
            Alignment.Top
        } else {
            Alignment.CenterVertically
        },
            modifier = Modifier.heightIn(min = SizeTokens.TouchTarget)
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (alert) {
                    warningColor()
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                },
                modifier = Modifier.size(SizeTokens.GlyphSmall),
            )
            Spacer(Modifier.width(Spacing.sm))
            Text(
                label,
                // Batch-1/2+3 review: fill=false so the chip hugs
                // its label in a wrap-content parent instead of
                // stretching to the full available width; in the
                // full-width home notice the chevron still pins
                // to the edge via the weighted label slot.
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.labelLarge,
                color = if (alert) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                },
            )
            Spacer(Modifier.width(Spacing.xs))
            Icon(
                AppIcons.ChevronRightOutline,
                // D5: merged row label already says it.
                contentDescription = null,
                // Wave35: status-chip chevron paired ink
                // (calm ground is primaryContainer, not
                // the page the onSurface chevron assumed).
                tint = if (alert) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme
                        .onPrimaryContainer
                },
                modifier = Modifier.size(SizeTokens.GlyphSmall),
            )
        }
    }
}


/**
 * B3: the one selection chip (chain filters in Collectibles
 * and Approvals were raw Button/OutlinedButton pairs at
 * control radius). Selection pill (card radius on the
 * 48dp floor), selected =
 * primary fill + selected semantics; unselected = raised
 * surface + hairline, optionally carrying an identity tint
 * (chain colour) that never outranks the selection state.
 */
@Composable
fun HouseSelectChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    dotColor: Color? = null,
    // Wave21: opt-in wrap for long identity labels
    // (chain/source/market names clip at font2.0);
    // default one-line chip unchanged.
    wrapLabel: Boolean = false,
    onClick: () -> Unit,
) {
    // Wave30: wrapLabel opt-in also clips the ripple
    // to the pill + pairs its ink with the ground
    // (selected primary / unselected container);
    // default chip (yielded callers) unchanged.
    var m = if (wrapLabel) {
        modifier
            .clip(MaterialTheme.shapes.large)
            .clickable(
                interactionSource = null,
                indication = androidx.compose.material3.ripple(
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        segmentInactiveColor()
                    },
                ),
                role = Role.Button,
            ) { onClick() }
    } else {
        // Wave34: default select-chip ripple clipped
        // to the pill + paired ink (wrapLabel already
        // was; rest unchanged for yielded callers).
        modifier
            .clip(MaterialTheme.shapes.large)
            .clickable(
                interactionSource = null,
                indication = androidx.compose.material3.ripple(
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        segmentInactiveColor()
                    },
                ),
                role = Role.Button,
            ) { onClick() }
    }
    m = m.semantics(mergeDescendants = true) { this.selected = selected }
    testTag?.let { m = m.testTag(it) }
    // F0: selection pill — selected is the one bordered/
    // filled emphasis; unselected is a quiet fill.
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            // BUG-017 (Makeover VI): surfaceVariant vanished on
            // surfaceVariant group cards (Paper sweep);
            // secondaryContainer fill reads on both grounds
            // (fill-not-outline law stands).
            MaterialTheme.colorScheme.secondaryContainer
        },
        // Wave28: select-chip surface content ink explicit.
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            segmentInactiveColor()
        },
        modifier = m,
    ) {
        Row(
            // Wave35: select-chip dot aligns with the
            // first label line at large font.
            verticalAlignment = if (
            androidx.compose.ui.platform.LocalDensity
                .current.fontScale > 1.15f
        ) {
            Alignment.Top
        } else {
            Alignment.CenterVertically
        },
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier.heightIn(min = SizeTokens.TouchTarget)
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        ) {
            if (dotColor != null) {
                Box(
                    Modifier.size(Spacing.sm)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(dotColor),
                )
            }
            Text(
                label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    segmentInactiveColor()
                },
                // Wave21: wrapped identity label whole,
                // chip grows; default stays one line.
                // Wave35: default ellipsises, never
                // hard-clips mid-glyph.
                maxLines = if (wrapLabel) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Chips in one wrapping row, left-aligned, house spacing. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun HouseChipRow(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        modifier = modifier.fillMaxWidth(),
    ) { content() }
}

enum class ChipTone { NEUTRAL, OK, WARNING, FAILED }

/**
 * The state pill: tinted ground, labelLarge word, colour
 * always paired with the word itself. With [onClick] it
 * is the door to the details that carry the full text,
 * and stands on the 48dp floor; a static pill stays
 * compact. [wrapLabel] is explicit opt-in for long or
 * variable labels that would otherwise clip silently
 * (unlimited count, partial/coverage lines, trait
 * values); the default pill never wraps. Tints are
 * AlphaTokens.Tint (PARTIAL was an ad-hoc 0.16; the
 * lighter composite raises its pinned contrast ratio,
 * re-proven in DesignTokenTest).
 */
@Composable
fun HouseStatusPill(
    text: String,
    tone: ChipTone = ChipTone.NEUTRAL,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    wrapLabel: Boolean = false,
) {
    val (bg, fg) = when (tone) {
        ChipTone.NEUTRAL ->
            MaterialTheme.colorScheme.surfaceVariant to
                MaterialTheme.colorScheme.onSurface
        ChipTone.OK ->
            successColor().copy(alpha = AlphaTokens.Tint) to successColor()
        ChipTone.WARNING ->
            SemanticColors.Warning.copy(alpha = AlphaTokens.Tint) to warningColor()
        ChipTone.FAILED ->
            MaterialTheme.colorScheme.errorContainer to
                MaterialTheme.colorScheme.onErrorContainer
    }
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = bg,
        // Wave28: status-pill surface content ink explicit.
        contentColor = fg,
        modifier = if (onClick != null) {
            // Wave31: pill ripple clipped to silhouette
            // + paired tone ink (fg), not ambient.
            modifier.clip(MaterialTheme.shapes.extraLarge)
                .clickable(
                    interactionSource = null,
                    indication = androidx.compose.material3.ripple(
                        color = fg,
                    ),
                    role = Role.Button,
                ) { onClick() }
                .semantics(mergeDescendants = true) {}
        } else {
            modifier
        },
    ) {
        Row(
            // Wave35: pill chevron aligns with the
            // first label line at large font.
            verticalAlignment = if (
            androidx.compose.ui.platform.LocalDensity
                .current.fontScale > 1.15f
        ) {
            Alignment.Top
        } else {
            Alignment.CenterVertically
        },
            modifier = Modifier
                .then(
                    if (onClick != null) {
                        Modifier.heightIn(min = SizeTokens.TouchTarget)
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = Spacing.md, vertical = Spacing.xs),
        ) {
            Text(
                text, style = MaterialTheme.typography.labelLarge, color = fg,
                // Wave35: default pill ellipsises, never
                // hard-clips mid-glyph.
                maxLines = if (wrapLabel) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (wrapLabel && onClick != null) Modifier.weight(1f, fill = false) else Modifier,
            )
            if (onClick != null) {
                Spacer(Modifier.width(Spacing.xs))
                Icon(
                    AppIcons.ChevronRightOutline,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(SizeTokens.GlyphSmall),
                )
            }
        }
    }
}

/**
 * One button + active-count badge, opening the filter
 * sheet. The badge appears only while filters are active,
 * and the count is the number of active facets, never an
 * invented figure.
 */
@Composable
fun HouseFilterButton(
    activeCount: Int,
    modifier: Modifier = Modifier,
    // SA-01 batch12: null resolves house_filters.
    label: String? = null,
    testTag: String? = null,
    onClick: () -> Unit,
) {
    val resolvedLabel = label ?: stringResource(R.string.house_filters)
    // Wave34: filter ripple clipped to the pill +
    // paired onSurface ink (was square corners).
    var m = modifier
        .clip(MaterialTheme.shapes.large)
        .clickable(
            interactionSource = null,
            indication = androidx.compose.material3.ripple(
                color = MaterialTheme.colorScheme.onSurface,
            ),
            role = Role.Button,
        ) { onClick() }
        .semantics(mergeDescendants = true) {}
    testTag?.let { m = m.testTag(it) }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant,
        // Wave28: filter surface content ink explicit.
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = m,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.heightIn(min = SizeTokens.TouchTarget)
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        ) {
            Icon(
                AppIcons.FilterOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(SizeTokens.GlyphSmall),
            )
            Spacer(Modifier.width(Spacing.sm))
            Text(
                resolvedLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                // Wave18 capture: button verb never
                // breaks mid-word when squeezed.
                maxLines = 1,
                softWrap = false,
            )
            if (activeCount > 0) {
                Spacer(Modifier.width(Spacing.sm))
                Box(
                    modifier = Modifier
                        // Wave18 capture: fixed 20dp disc
                        // clipped "99" at font2.0 — pill
                        // grows with the figure, disc is
                        // the minimum only.
                        .heightIn(min = SizeTokens.BadgeDisc)
                        .widthIn(min = SizeTokens.BadgeDisc)
                        .clip(MaterialTheme.shapes.extraLarge)
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = Spacing.xs),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        activeCount.toString(),
                        // Wave18: filter count figure
                        // labelMedium, not labelSmall.
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- groups/facts

/**
 * The group card: one filled raised container (radius 22)
 * for rows that already belong together — never a card
 * per row. Fill separates it from the page; rows inside
 * keep their own grammar on the raised ground.
 */
@Composable
fun HouseGroupCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.md),
    fillContent: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    // F0: the filled group — pure raised fill + tonal shadow
    // on the porcelain/ink page; rows inside separated by
    // internal hairlines only, never each row boxed.
    // Anatomy (reference): flat grey panel, no shadow.
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        // Makeover V: row titles inside groups are ink, not
        // the variant grey Surface would default to.
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = Spacing.xs * 0,
    ) {
        Column(
            modifier = Modifier.padding(contentPadding)
                .then(if (fillContent) Modifier.fillMaxSize() else Modifier),
            content = content,
        )
    }
}

/**
 * Section heading inside cards and settings. Renders
 * exactly as written (call sites own casing). F0: ink is
 * onSurface — a heading is not metadata, and muted grey
 * was the app's default voice (53% of colour refs).
 */
@Composable
fun HouseSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurface,
        // D5 a11y: section labels are TalkBack headings.
        modifier = modifier.semantics { heading() },
    )
}

/** Measure both sides once at their natural width. If a figure or status
 * won't fit beside the label, give it the full next line, still end-aligned. */
@Composable
internal fun HouseValuePair(
    modifier: Modifier = Modifier,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
) {
    androidx.compose.ui.layout.Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            Box { leading() }
            Box { trailing() }
        },
    ) { children, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val start = children[0].measure(loose)
        val end = children[1].measure(loose)
        val needed = start.width + Spacing.sm.roundToPx() + end.width
        val width = constraints.constrainWidth(needed)
        val stacked = needed > width && start.width > 0 && end.width > 0
        val endY = if (stacked) start.height + Spacing.xs.roundToPx() else 0
        layout(width, constraints.constrainHeight(maxOf(start.height, endY + end.height))) {
            start.placeRelative(0, 0)
            // Never place at a negative x (batch-2+3 review):
            // an over-wide trailing child pins to the start
            // edge instead of clipping off-screen. Callers
            // pass bounded width (fillMaxWidth).
            // Wave11: stacked trailing aligns start, in
            // reading order — right-aligned it orphaned
            // (Approvals Rescan / UNLIMITED at 320/font2).
            end.placeRelative(
                if (stacked) 0 else maxOf(0, width - end.width),
                endY,
            )
        }
    }
}

/** Keep the formatted figure and its unit together down to body size. */
@Composable
internal fun HouseMonoFigure(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val type = MaterialTheme.typography
        // Batch-2+3 review: step DOWN from the caller's style
        // only — never pick a larger style than requested.
        // VA-30: the ladder now reaches titleSmall (15sp) —
        // bodyLarge (17sp) was the floor, so a long grouped
        // total at fontScale 2.0 still wrapped mid-figure.
        val candidates = listOf(style) + listOf(
            type.headlineMedium,
            type.titleLarge.asFigures(),
            type.bodyLarge.asFigures(),
            type.bodyMedium.asFigures(),
            type.titleSmall.asFigures(),
            // Wave34: money figure ladder reaches
            // bodySmall before ellipsis (long grouped
            // total clipped at the titleSmall floor).
            type.bodySmall.asFigures(),
        ).filter { it.fontSize < style.fontSize }
        val fitted = candidates
            .firstOrNull { measurer.measure(text, it, softWrap = false).size.width <= constraints.maxWidth }
            ?: candidates.last()
        // VA-30: one line, ellipsis as the last resort —
        // a figure never wraps; semantics carry it in full.
        Text(
            text,
            style = fitted,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier.semantics { contentDescription = text },
        )
    }
}

/**
 * Wave14: measured-fit single-token text (long memecoin
 * symbol) — shrinks just enough to stay whole on one
 * line instead of breaking mid-symbol at 320dp/font2.0,
 * floored at 7sp base (14sp effective at font2.0).
 * Multi-word text never routes here; it wraps.
 */
@Composable
internal fun HouseFittedToken(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    // No fillMaxWidth: box wraps the fitted text so a
    // value-pair can still sit it beside the figure;
    // constraints.maxWidth is the available width.
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = modifier,
    ) {
        val measured = measurer.measure(
            text, style, softWrap = false,
        ).size.width
        val scale = if (measured > 0) {
            (constraints.maxWidth.toFloat() / measured)
                .coerceAtMost(1f)
        } else {
            1f
        }
        // 0.82: rendered Inter is wider than the
        // measurer's metrics (VA-12 capture lesson).
        val fittedSp = if (scale >= 1f) {
            style.fontSize.value
        } else {
            (style.fontSize.value * scale * 0.82f)
                .coerceAtLeast(7f)
        }
        Text(
            text,
            style = style.copy(
                fontSize = androidx.compose.ui.unit.TextUnit(
                    fittedSp,
                    androidx.compose.ui.unit.TextUnitType.Sp,
                ),
            ),
            color = color,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics {
                contentDescription = text
            },
        )
    }
}

/**
 * One label/value fact row: metadata label left, value
 * end-aligned in onSurface. Money-data values render in
 * the mono role; an alert value takes the error role.
 */
@Composable
fun HouseInfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueStrong: Boolean = false,
    valueMono: Boolean = false,
    valueAlert: Boolean = false,
    reflow: Boolean = false,
) {
    // VA-20: fact values are figures/addresses — tabular
    // always; valueMono stays as a legacy opt-in parameter
    // (renaming churns every caller incl. NonEvm).
    val valueStyle = (if (valueStrong) {
        MaterialTheme.typography.titleMedium
    } else {
        MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
    }).asFigures()
    val ink = MaterialTheme.colorScheme
    val valueColor = if (valueAlert) ink.error else ink.onSurface
    // D5 a11y: one fact, one TalkBack stop.
    val fact = modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
    if (reflow) {
        HouseValuePair(
            modifier = fact,
            leading = { Text(label, style = MaterialTheme.typography.bodyMedium, color = ink.onSurface) },
            trailing = { Text(value, style = valueStyle, color = valueColor, textAlign = TextAlign.End) },
        )
        return
    }
    Row(
        modifier = fact,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            // Step 4 round 2 font-1.3 proof: the label
            // wraps before the value clips (a fee row once
            // lost its ETH unit at the card edge).
            // Connect3h Market capture: 1:1 weights wrapped
            // "Liquidity / market cap" beside a short value.
            // Label takes the larger share; value fills its
            // share and ends at the right edge.
            modifier = Modifier.weight(1.4f).padding(end = Spacing.lg),
        )
        Text(
            // BH-507: never a blank stat value.
            com.bawa.wallet.ui.BatchGPolicy.statValue(value),
            style = valueStyle,
            color = valueColor,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End,
        )
    }
}

/**
 * A "Details" row that expands in place — technical facts
 * folded one tap from a surface that leads with plain
 * words. The expanded content is the caller's; the
 * expander owns only the fold.
 */
@Composable
fun HouseDetailsExpander(
    modifier: Modifier = Modifier,
    // SA-01 batch12: null resolves house_details.
    title: String? = null,
    testTag: String? = null,
    initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    val resolvedTitle = title ?: stringResource(R.string.house_details)
    // SA-01 batch12: hoisted — the semantics lambda is
    // not composable.
    val expandedLabel = stringResource(R.string.house_expanded)
    val collapsedLabel = stringResource(R.string.house_collapsed)
    var m: Modifier = Modifier
        // Wave31: expander ripple clipped to card
        // radius + paired onSurface ink.
        .clip(MaterialTheme.shapes.medium)
        .clickable(
            interactionSource = null,
            indication = androidx.compose.material3.ripple(
                color = MaterialTheme.colorScheme.onSurface,
            ),
            role = Role.Button,
        ) { expanded = !expanded }
        .semantics(mergeDescendants = true) {
            stateDescription = if (expanded) expandedLabel else collapsedLabel
        }
    testTag?.let { tag -> m = m.testTag(tag) }
    Column(modifier = modifier) {
        Row(
            // Wave35: expander chevron aligns with the
            // first title line at large font.
            verticalAlignment = if (
            androidx.compose.ui.platform.LocalDensity
                .current.fontScale > 1.15f
        ) {
            Alignment.Top
        } else {
            Alignment.CenterVertically
        },
            modifier = m
                .fillMaxWidth()
                .heightIn(min = SizeTokens.TouchTarget)
                .padding(vertical = Spacing.md),
        ) {
            Text(
                resolvedTitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                // DEEPTEST C: long expander titles (Security &
                // Privacy) wrap inside the row instead of
                // pushing the chevron off the card edge.
                modifier = Modifier.weight(1f).padding(end = Spacing.sm),
            )
            Icon(
                if (expanded) AppIcons.ChevronUpOutline else AppIcons.ChevronDownOutline,
                // D5: title + Expanded/Collapsed state say it.
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                // Connect3h: chevrons are GlyphSmall
                // everywhere (rows/selectors/expander).
                modifier = Modifier.size(SizeTokens.GlyphSmall),
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(content = content)
        }
    }
}

/**
 * Round icon+label action (token page / NonEVM detail
 * species): tint disc, glyph, label beneath, one merged
 * semantics node so the label carries click + enabled
 * state. [enabled] is required — a caller can never
 * render an action whose availability it hasn't decided.
 * Disabled: surface disc, glyph at AlphaTokens.Disabled,
 * label stays readable onSurfaceVariant.
 */
@Composable
fun HouseQuickAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    tinted: Boolean = false,
    discSize: androidx.compose.ui.unit.Dp = SizeTokens.ActionTile,
    widePill: Boolean = false,
    homePressed: Boolean = false,
) {
    // Step 4: pressed state like house buttons (scale +
    // ripple); reduced motion = no scale.
    val interaction = remember { MutableInteractionSource() }
    val press = rememberPressScale(interaction, enabled)
    val pressed by interaction.collectIsPressedAsState()
    // C1: pressed tint lives on the pill/disc only (below).
    // VH-501: per-theme pressed ground; glyph ink onSurface.
    val pressedGround = com.bawa.wallet.ui.theme.homePressedColor()
    val pillColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (pressed && enabled) {
            if (homePressed) pressedGround
            else MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        label = "quick-action-pill",
    )
    // VA-12: measure the label against its real slot — the
    // capped size alone was width-blind and a long label
    // ellipsised where a slight shrink shows the whole
    // word (LabelScalePolicy.fittedSp; never larger than
    // the proven cap, floored at 0.82×). The caller's
    // modifier (the weighted slot) sizes this box; the
    // testTag stays on the clickable column below, as
    // shipped, so tagged-node clicks keep their target.
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = modifier,
    ) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val baseStyle = MaterialTheme.typography.labelLarge.copy(
            fontSize = androidx.compose.ui.unit.TextUnit(
                15f,
                androidx.compose.ui.unit.TextUnitType.Sp,
            ),
        )
        // Connect3h capture: Deposit clipped at 320dp +
        // fontScale 1.3 — the measurer's width already
        // carried the font scale, so dividing by it again
        // under-measured and the fit never shrank. Measure
        // at fontScale 1: width at effective base 15sp,
        // exactly what the policy expects.
        val measuredDp = with(density) {
            measurer.measure(
                androidx.compose.ui.text.AnnotatedString(label),
                baseStyle,
                softWrap = false,
                density = androidx.compose.ui.unit.Density(
                    density.density,
                    1f,
                ),
            ).size.width.toDp().value
        }
        val labelSp = com.bawa.wallet.ui.LabelScalePolicy.fittedSp(
            baseSp = 15f,
            fontScale = density.fontScale,
            // 0.88 safety: rendered Inter is ~8% wider
            // than the measurer's fallback metrics
            // (connect3h capture, Deposit clipped).
            slotWidthDp = maxWidth.value * 0.88f,
            textWidthDpAtBase = measuredDp,
            floorFactor = 0.72f,
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
                .then(
                    if (testTag != null) {
                        Modifier.testTag(testTag)
                    } else {
                        Modifier
                    },
                )
                // VA-25: width floor inside the kit — a narrow
                // caller can never make a sub-48dp target.
                .widthIn(min = SizeTokens.TouchTarget)
                .heightIn(min = SizeTokens.TouchTarget)
                .semantics(mergeDescendants = true) {}
                // C1 (Bawa: pressed indication shifts below
                // the button; Phase B label bounds moved): the
                // clickable column is the touch target ONLY —
                // no pressScale (scaling about the column
                // centre pulled the pill down and the label
                // up) and no ripple (its rect covered the
                // label slot below the pill). Indication is
                // the pill's own scale + tint, centred on the
                // pill; the label never moves. Anatomy, sizes
                // and order are the 0.10.5 homepage's, intact.
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = enabled, role = Role.Button,
                ) { onClick() }
                .padding(vertical = Spacing.xs),
        ) {
            // COMPLETE-TEST (Bawa phone verdict): Home
            // restores the 0.10.5 wide grey pill; other
            // surfaces keep the fixed disc + label anatomy.
            Box(
                modifier = (if (widePill) {
                    Modifier.fillMaxWidth().height(discSize)
                } else {
                    Modifier.size(discSize)
                })
                    // C1: scale about the pill's own centre.
                    .pressScale(press)
                    .clip(CircleShape)
                    .background(pillColor)
                    .then(
                        if (testTag != null) {
                            Modifier.testTag("$testTag-pill")
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                            .copy(alpha = AlphaTokens.Disabled)
                    },
                    modifier = Modifier.size(SizeTokens.IconGlyph),
                )
            }
            Spacer(Modifier.height(Spacing.xs))
            Text(
                label,
                // DEEPENING D1 + VA-12: damped, slot-measured
                // label size so Deposit/Receive (and long
                // translations) fit whole at font_scale 2.0.
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = androidx.compose.ui.unit.TextUnit(
                        labelSp,
                        androidx.compose.ui.unit.TextUnitType.Sp,
                    ),
                ),
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                // Step 3: one line at font 2.0 / narrow width
                // (was Receiv/e mid-word wrap); icon + nav
                // label carry the full word.
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

/**
 * RETEST10H VA-15/17: compact segmented control for the
 * token page's chart range + Line/Candles. Each item's
 * touch box stays 48dp tall while the visual pill is
 * SegmentPillHeight (44dp, mainstream) centred inside it
 * — the anatomy the sliding tracked control converged
 * on in batch 6 (VA-15). No track here, so the active
 * pill is onSurface/surface (a white pill was invisible
 * on the white page, loop3 eye verdict); inactive items
 * sit on the grey track colour.
 */
@Composable
fun HouseCompactSegment(
    items: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    equalWeight: Boolean = false,
    testTag: String? = null,
) {
    var m = modifier
    testTag?.let { m = m.testTag(it) }
    Row(
        modifier = m,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val active = item == selected
            // C1: same pressed class as HouseQuickAction — the
            // 48dp touch box's ripple extended above/below the
            // 44dp pill. Indication is now the pill's tint.
            val segInteraction = remember(item) { MutableInteractionSource() }
            val segPressed by segInteraction.collectIsPressedAsState()
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .heightIn(min = SizeTokens.TouchTarget)
                    .then(if (equalWeight) Modifier.weight(1f) else Modifier)
                    .clickable(
                        interactionSource = segInteraction,
                        indication = null,
                        role = Role.Tab,
                    ) { if (!active) onSelect(item) }
                    .semantics(mergeDescendants = true) { this.selected = active },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        // Wave19: pill grows at large font —
                        // fixed 44dp clipped labelLarge
                        // glyphs at font2.0 (40sp line).
                        .heightIn(min = SizeTokens.SegmentPillHeight)
                        .then(if (equalWeight) Modifier.fillMaxWidth() else Modifier)
                        .clip(MaterialTheme.shapes.extraLarge)
                        .background(
                            when {
                                segPressed && !active ->
                                    MaterialTheme.colorScheme
                                        .secondaryContainer
                                active -> {
                                    // Loop3 eye: white active pill was
                                    // invisible on white page.
                                    MaterialTheme.colorScheme.onSurface
                                }
                                else ->
                                    MaterialTheme.colorScheme.surfaceVariant
                            },
                        )
                        .padding(horizontal = Spacing.md, vertical = Spacing.xs),
                ) {
                    // Wave19 capture: equal-weight labels
                    // clipped H/D at 320dp/font2.0 —
                    // fitted whole inside the pill.
                    HouseFittedToken(
                        text = item,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            segmentInactiveColor()
                        },
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- strip/nav (B7: moved from UiKit2, deleted)

/** One cell of a [StripRow]: a label over its value. */
data class StripCell(
    val label: String,
    val value: String,
    /** Alert values render in the error role (colour + word, never colour alone). */
    val alert: Boolean = false,
    val testTag: String? = null,
    val onClick: (() -> Unit)? = null,
    /**
     * VR-2: the cell's 28 dp icon-disc glyph (visual redesign
     * spec section 3.1). Null keeps the text-only cell — the
     * shipped form every existing caller renders.
     */
    val icon: ImageVector? = null,
    /**
     * VR-2: the disc takes the success tint. Set only where
     * the cell's own wording already asserts the clear state —
     * the word stays, colour follows the word, never leads it.
     */
    val iconSuccess: Boolean = false,
)

/**
 * A hairline-divided strip of 1–3 text cells — the status
 * strip's v2 form (the Home status cards' replacement: the
 * facts stay, the grey boxes go). Hairlines above, below and
 * between cells; each cell is its own tap target when it has
 * somewhere to go.
 */
@Composable
fun StripRow(
    cells: List<StripCell>,
    modifier: Modifier = Modifier,
) {
    // F0: status strip is one filled group; internal
    // hairlines only, no ruled box around it.
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        // Wave28: strip surface content ink explicit.
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = Spacing.hairline * 2,
        modifier = modifier.fillMaxWidth(),
    ) {
    // Wave20 capture: side-by-side cells broke long
    // words mid-word at 320dp/font2.0 — cells stack
    // full-width at large font (HouseRow stacked-value
    // species); normal-font strip byte-identical.
    if (androidx.compose.ui.platform.LocalDensity.current
            .fontScale > 1.15f && cells.size > 1
    ) {
        Column {
            cells.forEachIndexed { index, cell ->
                if (index > 0) {
                    HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,
                        color = MaterialTheme.colorScheme
                            .outlineVariant,
                    )
                }
                StripCellContent(cell, Modifier.fillMaxWidth())
            }
        }
    } else Column {
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        ) {
            cells.forEachIndexed { index, cell ->
                if (index > 0) {
                    VerticalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,
                        modifier = Modifier.fillMaxHeight(),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
                StripCellContent(cell, Modifier.weight(1f))
            }
        }
    }
    }
}

@Composable
private fun StripCellContent(cell: StripCell, modifier: Modifier = Modifier) {
    var m = modifier
    // DEEP-FIX (DL-252): merged accessibility node.
    cell.onClick?.let { action ->
        // VA-25: clickable cells floor at the touch target
        // in width too (height already floors below).
        m = m.widthIn(min = SizeTokens.TouchTarget)
            // Wave34: strip cell ripple clipped to the
            // group radius + paired onSurface ink.
            .clip(MaterialTheme.shapes.medium)
            .clickable(
                interactionSource = null,
                indication = androidx.compose.material3.ripple(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                role = Role.Button,
            ) { action() }
            .semantics(mergeDescendants = true) {}
    }
    cell.testTag?.let { tag -> m = m.testTag(tag) }
    val icon = cell.icon
    if (icon != null) {
        // VR-2: the disc form — a 28 dp icon disc beside the
        // same label-over-value stack. The disc is shorter
        // than the two text lines, so the row's height is the
        // text's, exactly as in the text-only form.
        Row(
            // Wave35: strip disc/chevron align with
            // the first status line at large font.
            verticalAlignment = if (
            androidx.compose.ui.platform.LocalDensity
                .current.fontScale > 1.15f
        ) {
            Alignment.Top
        } else {
            Alignment.CenterVertically
        },
            modifier = m.heightIn(min = SizeTokens.TouchTarget).padding(horizontal = Spacing.md, vertical = Spacing.md),
        ) {
            StripIconDisc(icon = icon, success = cell.iconSuccess)
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                StripCellTexts(cell)
            }
            // B3: a tappable status cell says so — chevron.
            if (cell.onClick != null) {
                Icon(
                    AppIcons.ChevronRightOutline,
                    contentDescription = null, // D5: merged label
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(SizeTokens.GlyphSmall),
                )
            }
        }
    } else {
        Row(
            // Wave35: strip disc/chevron align with
            // the first status line at large font.
            verticalAlignment = if (
            androidx.compose.ui.platform.LocalDensity
                .current.fontScale > 1.15f
        ) {
            Alignment.Top
        } else {
            Alignment.CenterVertically
        },
            modifier = m.heightIn(min = SizeTokens.TouchTarget).padding(horizontal = Spacing.md, vertical = Spacing.md),
        ) {
            Column(modifier = Modifier.weight(1f)) { StripCellTexts(cell) }
            if (cell.onClick != null) {
                Icon(
                    AppIcons.ChevronRightOutline,
                    contentDescription = null, // D5: merged label
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(SizeTokens.GlyphSmall),
                )
            }
        }
    }
}

@Composable
private fun StripCellTexts(cell: StripCell) {
    // QA-012: a label never wraps (the strip's labels are
    // single short words by policy now); a value may take
    // two lines, breaking where its compact form put the
    // break — at the phrase's own separator.
    // B3: plain status lines may wrap to two lines; an empty
    // value renders nothing (the label is the whole status).
    // Wave14: strip label/value are status facts at
    // body strength, not small print.
    // Wave20 capture: strip cells broke mid-word at
    // 320dp/font2.0 — step down at large font (effective
    // size stays above normal bodyMedium, SimulationCard
    // species); normal-font rows byte-identical.
    val stripStyle = if (
        androidx.compose.ui.platform.LocalDensity.current
            .fontScale > 1.15f
    ) {
        MaterialTheme.typography.bodySmall
    } else {
        MaterialTheme.typography.bodyMedium
    }
    Text(
        cell.label,
        style = stripStyle,
        // Wave20: strip status label uncapped.
        maxLines = Int.MAX_VALUE,
        color = if (cell.alert) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurface
        },
    )
    if (cell.value.isNotEmpty()) Text(
        cell.value,
        style = stripStyle,
        // Wave20: strip status value uncapped.
        maxLines = Int.MAX_VALUE,
        color = if (cell.alert) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurface
        },
    )
}

/**
 * VR-2: a strip cell's icon disc — 28 dp, neutral tint by
 * default; the success tint (the theme's muted success on its
 * own 14% composite, the StatusChip pairing) only when the
 * cell's state already asserts it in words.
 */
@Composable
private fun StripIconDisc(icon: ImageVector, success: Boolean) {
    val successTint = com.bawa.wallet.ui.theme.successColor()
    Box(
        modifier = Modifier
            .size(SizeTokens.BadgeDisc + Spacing.sm) // 28dp strip disc
            .clip(CircleShape)
            .background(
                if (success) {
                    successTint.copy(alpha = com.bawa.wallet.ui.theme.ChainColors.TintAlpha)
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (success) {
                successTint
            } else {
                MaterialTheme.colorScheme.onPrimaryContainer
            },
            modifier = Modifier.size(Spacing.lg), // 16dp strip glyph
        )
    }
}

/**
 * Nav-icons (Bawa, 15 Dec 2026): the bottom-nav tab icon
 * stays the SAME when selected — one outline glyph, one tint,
 * no solid swap, no scale pop (supersedes MK-3's matched
 * outline/solid pair + settle pop; the Browser globe read as
 * a different icon when filled). There is deliberately no
 * `selected` parameter: nothing here can change with state.
 * Selection is shown by the pill ground and label emphasis
 * in AppRoot's NavigationBarItem colours.
 */
@Composable
fun NavTabIcon(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        // Wave35: nav glyph tint stated — the nav
        // item's declared ink, same in both states.
        tint = androidx.compose.material3
            .LocalContentColor.current,
        modifier = modifier.size(SizeTokens.NavGlyph),
    )
}

// ---------------------------------------------------------------- dialogs/snackbars (B7 §38)

/**
 * The one dialog grammar: sheet radius (extraLarge 28),
 * raised container, title onSurface, body ink. B7 §38:
 * the confirm is a FILLED HousePrimaryButton (destructive
 * = filled error), cancel stays a HouseTextButton —
 * emphasis follows consequence, never inverted. Callers
 * keep copy, gates and dismissal
 * behaviour byte-for-byte; only the container species is
 * unified. Entrance motion stays the caller's modifier
 * (dialogMotion), exactly as before.
 */
@Composable
fun HouseDialog(
    onDismissRequest: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    text: (@Composable () -> Unit)? = null,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        // Wave33: dialog pane title spoken on open
        // (paneTitle was 0 app-wide; heading alone is
        // only found by swiping to it).
        modifier = modifier.semantics { paneTitle = title },
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        // Wave32: no library tonal wash over house surface.
        tonalElevation = Spacing.xs * 0,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        // Wave28: dialog icon ink explicit.
        iconContentColor = MaterialTheme.colorScheme.onSurface,
        title = {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                // Wave26: dialog title explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
        },
        text = text,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
    )
}

/**
 * The one snackbar grammar (B7 §38): inverse pill — the
 * same species as CopyToast — check glyph, one line + at
 * most one action (Undo). Replaces three hand-rolled
 * SnackbarHost call sites that each took library defaults.
 */
@Composable
fun HouseSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    // Wave24: opt-in bodyMedium status message (the
    // banner fact species); default labelLarge keeps
    // home/Activity callers unchanged.
    strongMessage: Boolean = false,
) {
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        // Wave34 capture: at large font the inline
        // action+dismiss squeezed the strong message
        // into mid-word breaks at 320dp/font2.0 —
        // action stacks under the message whole
        // (banner species); default home/Activity
        // snackbar unchanged.
        val stackedAction = strongMessage &&
            data.visuals.actionLabel != null &&
            androidx.compose.ui.platform.LocalDensity
                .current.fontScale > 1.15f
        Snackbar(
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            actionContentColor = MaterialTheme.colorScheme.inversePrimary,
            // Wave28: snackbar dismiss ink explicit.
            dismissActionContentColor = MaterialTheme.colorScheme
                .inverseOnSurface,
            // Wave32: dismiss slot rendered when asked.
            dismissAction = if (data.visuals.withDismissAction) {
                {
                    IconButton(
                        onClick = { data.dismiss() },
                        // Wave33: dismiss ripple clipped
                        // to the circle (disc species).
                        modifier = Modifier
                            .size(SizeTokens.TouchTarget)
                            .clip(CircleShape),
                        colors = androidx.compose.material3
                            .IconButtonDefaults.iconButtonColors(
                                contentColor = MaterialTheme
                                    .colorScheme.inverseOnSurface,
                            ),
                    ) {
                        Icon(
                            AppIcons.CloseOutline,
                            contentDescription = stringResource(
                                R.string.accounts_close,
                            ),
                            tint = MaterialTheme.colorScheme
                                .inverseOnSurface,
                            modifier = Modifier.size(
                                SizeTokens.GlyphSmall,
                            ),
                        )
                    }
                }
            } else {
                null
            },
            action = if (stackedAction) {
                null
            } else {
                data.visuals.actionLabel?.let { label ->
                {
                    TextButton(
                        onClick = { data.performAction() },
                        modifier = Modifier.heightIn(
                            min = SizeTokens.TouchTarget,
                        ),
                        // Wave34: snackbar action house
                        // padding, not library inset.
                        contentPadding = PaddingValues(
                            horizontal = Spacing.md,
                        ),
                        // Wave33: snackbar action pill
                        // silhouette, not small-corner.
                        shape = MaterialTheme.shapes.extraLarge,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme
                                .colorScheme.inversePrimary,
                        ),
                    ) {
                        Text(
                            label,
                            // Wave26: strong snackbar action
                            // bodyMedium explicit inverse ink;
                            // default keeps home/Activity.
                            style = if (strongMessage) {
                                MaterialTheme.typography.bodyMedium
                            } else {
                                MaterialTheme.typography.labelLarge
                            },
                            color = MaterialTheme.colorScheme
                                .inversePrimary,
                            // Wave34: snackbar verb wraps
                            // whole, centred in its pill.
                            maxLines = Int.MAX_VALUE,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                }
            },
        ) {
            Column {
            // Wave33: check aligns with the first
            // message line when it wraps whole.
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    AppIcons.CheckOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.inversePrimary,
                    // Wave35: check glyph sits on the
                    // first message line's optical centre.
                    modifier = Modifier
                        .padding(top = Spacing.xs)
                        .size(SizeTokens.GlyphSmall),
                )
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    data.visuals.message,
                    // Wave24: strong message bodyMedium.
                    // Wave26: explicit inverse ink.
                    style = if (strongMessage) {
                        MaterialTheme.typography.bodyMedium
                    } else {
                        MaterialTheme.typography.labelLarge
                    },
                    color = MaterialTheme.colorScheme
                        .inverseOnSurface,
                )
            }
            if (stackedAction) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = { data.performAction() },
                        modifier = Modifier.heightIn(
                            min = SizeTokens.TouchTarget,
                        ),
                        contentPadding = PaddingValues(
                            horizontal = Spacing.md,
                        ),
                        shape = MaterialTheme.shapes.extraLarge,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme
                                .colorScheme.inversePrimary,
                        ),
                    ) {
                        Text(
                            data.visuals.actionLabel.orEmpty(),
                            style = MaterialTheme.typography
                                .bodyMedium,
                            color = MaterialTheme.colorScheme
                                .inversePrimary,
                            maxLines = Int.MAX_VALUE,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            }
        }
    }
}

/**
 * C1: direct-action Undo bar — same inverse-pill species as
 * HouseSnackbarHost, but Undo is a plain onClick, not a
 * snackbar-result coroutine. Phase B: tapping Undo on the
 * hide snackbar dismissed it without restoring the row
 * (PB-03); a direct handler cannot lose that race.
 */
@Composable
fun HouseUndoBar(
    message: String,
    undoLabel: String,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null,
) {
    var m = modifier.fillMaxWidth()
    testTag?.let { m = m.testTag(it) }
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        modifier = m,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(
                start = Spacing.lg, end = Spacing.sm,
                top = Spacing.xs, bottom = Spacing.xs,
            ),
        ) {
            Icon(
                AppIcons.CheckOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.inversePrimary,
                modifier = Modifier.size(SizeTokens.GlyphSmall),
            )
            Spacer(Modifier.width(Spacing.sm))
            Text(
                message,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onUndo,
                modifier = Modifier.heightIn(min = SizeTokens.TouchTarget)
                    .testTag("house-undo-action"),
                shape = MaterialTheme.shapes.extraLarge,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.inversePrimary,
                ),
            ) {
                Text(
                    undoLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.inversePrimary,
                )
            }
        }
    }
}

/**
 * The one menu grammar (B7 §38/§39): raised surface at
 * group radius, no tonal wash — the same filled-group
 * species as every other container. Raw DropdownMenu took
 * library shape/colour at 7 sites; all now route here.
 * Semantics, tags and handlers stay the caller's.
 */
@Composable
fun HouseMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        // Wave34: menu min width house token (library
        // narrow menu wrapped identity options tall
        // at font2.0).
        modifier = modifier.widthIn(
            min = SizeTokens.MenuMinWidth,
        ),
        shape = MaterialTheme.shapes.medium,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = Spacing.xs * 0,
        shadowElevation = Spacing.sm,
        content = content,
    )
}

/** Menu row: title only, 48dp floor, house type. */
@Composable
fun HouseMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    // Wave26: opt-in full-ink menu colours (text +
    // glyphs, not library grey); default off keeps
    // home/Activity callers unchanged.
    strongColors: Boolean = false,
) {
    DropdownMenuItem(
        text = text,
        onClick = onClick,
        modifier = modifier.heightIn(min = SizeTokens.TouchTarget),
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        // Wave32: menu text on the house lg margin.
        // Wave35: menu item vertical padding sm —
        // xs cramped wrapped identity options.
        contentPadding = PaddingValues(
            horizontal = Spacing.lg, vertical = Spacing.sm,
        ),
        colors = if (strongColors) {
            MenuDefaults.itemColors(
                textColor = MaterialTheme.colorScheme.onSurface,
                leadingIconColor = MaterialTheme.colorScheme
                    .onSurface,
                trailingIconColor = MaterialTheme.colorScheme
                    .onSurface,
                disabledTextColor = MaterialTheme.colorScheme
                    .onSurfaceVariant,
                disabledLeadingIconColor = MaterialTheme
                    .colorScheme.onSurfaceVariant,
                disabledTrailingIconColor = MaterialTheme
                    .colorScheme.onSurfaceVariant,
            )
        } else {
            MenuDefaults.itemColors()
        },
    )
}

/**
 * Sheet title row (§38): title ≤5 words onSurface, optional
 * trailing action on the 48dp floor. Sheets keep their own
 * content; the heading species is one.
 */
@Composable
fun HouseSheetTitle(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        // Wave35: sheet trailing aligns with the
        // first title line at large font.
        verticalAlignment = if (
            androidx.compose.ui.platform.LocalDensity
                .current.fontScale > 1.15f
        ) {
            Alignment.Top
        } else {
            Alignment.CenterVertically
        },
        // Wave33: sheet pane title spoken on open.
        modifier = modifier.fillMaxWidth()
            .semantics { paneTitle = title },
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            // B13-04: sheet headings wrap in full (the
            // approvals-for-symbol title carries user
            // content); ellipsis hid the subject.
            maxLines = Int.MAX_VALUE,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (trailing != null) trailing()
    }
}


/**
 * D3 (§24/§39): form scaffold with the primary action
 * PINNED in thumb reach. Content scrolls in the weighted
 * region; the footer (CTA + quiet back/change) never
 * scrolls away and never floats mid-screen over a void —
 * the Non-EVM send forms' B5 remain. Gates/enablement live
 * in the caller's footer buttons, unchanged.
 */
@Composable
fun HouseFormScaffold(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
    footer: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            content = content,
        )
        Spacer(Modifier.height(Spacing.md))
        footer()
    }
}

/**
 * D5 a11y: the one acknowledgement row. Before D5 every
 * gate hand-built Row(clickable) + Checkbox(onCheckedChange)
 * + label Text: three TalkBack stops, the checkbox itself
 * an unlabelled 24dp target, its state detached from the
 * words it attests. This is the backup-ack pattern (the
 * one correct site) as a component: one toggleable node,
 * Role.Checkbox, label + state together, 48dp floor.
 * Copy/gates are the caller's, verbatim; only the
 * semantics species is unified. [testTag] rides the row,
 * so existing tag clicks/assertIsOn keep working.
 */
@Composable
fun HouseAckRow(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    testTag: String? = null,
    textStyle: androidx.compose.ui.text.TextStyle =
        MaterialTheme.typography.bodyMedium,
) {
    var m = modifier.fillMaxWidth()
        .heightIn(min = SizeTokens.TouchTarget)
        // Wave31: safety ack ripple clipped to card
        // radius + paired onSurface ink.
        .clip(MaterialTheme.shapes.medium)
        .toggleable(
            value = checked,
            interactionSource = null,
            indication = androidx.compose.material3.ripple(
                color = MaterialTheme.colorScheme.onSurface,
            ),
            enabled = enabled,
            role = Role.Checkbox,
            onValueChange = onCheckedChange,
        )
        // BH-S20: label + checked state one TalkBack node.
        .semantics(mergeDescendants = true) {}
    testTag?.let { m = m.testTag(it) }
    Row(
        // Wave34: ack checkbox aligns with the first
        // safety line when the text wraps tall at
        // large font; normal font unchanged.
        verticalAlignment = if (
            androidx.compose.ui.platform.LocalDensity
                .current.fontScale > 1.15f
        ) {
            Alignment.Top
        } else {
            Alignment.CenterVertically
        },
        modifier = m.padding(vertical = Spacing.xs),
    ) {
        // Wave27: safety ack checkbox explicit house
        // colours, not library defaults.
        androidx.compose.material3.Checkbox(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = androidx.compose.material3.CheckboxDefaults.colors(
                checkedColor = MaterialTheme.colorScheme.primary,
                checkmarkColor = MaterialTheme.colorScheme.onPrimary,
                uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledCheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledUncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledIndeterminateColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        )
        Text(
            text,
            style = textStyle,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            // Wave36: ack label wraps in the width
            // left of the checkbox, never squeezes it.
            modifier = Modifier.weight(1f)
                .padding(start = Spacing.sm),
        )
    }
}


package com.bawa.wallet.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation

/**
 * DS-3 (X6) — the house form field.
 *
 * COSS's Field (coss-CATALOGUE §B) is a composition, not a
 * control: label, control, description and error as four
 * distinct slots around one input, the error living in the
 * same slot the description occupies so its arrival never
 * displaces the layout around it. The shipped tree had
 * fifty Material-default fields, each assembling that
 * composition by hand or not at all — most form errors
 * were free-floating lines above or below the form,
 * appearing and vanishing with everything beneath them
 * shifting to make room. This file is the composition,
 * once: [HouseField] for the fields, [FieldCompositionPolicy]
 * for its decisions.
 *
 * What the house field owns — and the only things it owns:
 * the slot decision (which of error / description /
 * reserved-empty / nothing sits under the control), the
 * chrome tokens (one colour set for every field in the
 * app, where before there were none — every field took
 * the library default), and the focus treatment (border
 * and label travel to the focused value on the feedback
 * tier via [Motion.fieldFocusSpec], the mapping's X6
 * term). What it never touches: a field's value, its
 * validation, its screening, its copy, its testTag. Every
 * adopted call site passes the same strings it rendered
 * before; the batch's attestation is the proof.
 *
 * The OJO 8-state audit (component-recipe.md) against the
 * shipped fields, for the record: default, focus and
 * filled are Material's own presentations, now on house
 * colours; error is this file's slot; disabled exists on
 * no field in the tree (audited — no call site passes an
 * enabled flag); loading and success are states no field
 * carries (they belong to buttons, DS-4's territory);
 * hover has no touch counterpart. Read-only is a real
 * shipped state (the scanned-import locks on the BTC/SOL
 * forms) and keeps its shipped presentation — the lock
 * note beside the field, not a chrome change.
 */
object FieldCompositionPolicy {

    /** Which content occupies the slot under the control. */
    enum class SupportingSlot {
        /** The field's error — replaces the description in the same slot. */
        ERROR,

        /** The field's helper/description line. */
        DESCRIPTION,

        /** A description-styled line carrying a failure (a load failure, not a field error). */
        DESCRIPTION_ERROR,

        /** An empty slot, held open so a future error's arrival moves nothing. */
        RESERVED,

        /** No slot at all — the field's layout is the control alone. */
        NONE,
    }

    /**
     * The slot decision (COSS Field): an error outranks a
     * description because the two share the slot — that
     * sharing is what makes the error's arrival free of
     * displacement. A field that can carry an error but
     * currently has neither error nor description holds
     * the slot open ([SupportingSlot.RESERVED]); a field
     * with nothing to say and nothing that can go wrong
     * on it gets no slot and no extra height.
     */
    fun supportingSlot(
        error: String?,
        description: String?,
        descriptionIsError: Boolean,
        reserveSupportingSlot: Boolean,
    ): SupportingSlot = when {
        error != null -> SupportingSlot.ERROR
        description != null && descriptionIsError -> SupportingSlot.DESCRIPTION_ERROR
        description != null -> SupportingSlot.DESCRIPTION
        reserveSupportingSlot -> SupportingSlot.RESERVED
        else -> SupportingSlot.NONE
    }

    /** The chrome emphasis the field's colours answer to. */
    enum class ChromeState {
        /** An error is showing — its colour outranks focus. */
        ERROR,

        /** Disabled — the library's own disabled tokens (never overridden here). */
        DISABLED,

        /** Focused — border and label at the primary value. */
        FOCUSED,

        /** Neither — border and label at their resting values. */
        RESTING,
    }

    /**
     * The chrome decision: error first (a field in error
     * keeps its error colour even while the user is in it
     * fixing the value), then disabled, then focus.
     */
    fun chromeState(isError: Boolean, enabled: Boolean, focused: Boolean): ChromeState = when {
        isError -> ChromeState.ERROR
        !enabled -> ChromeState.DISABLED
        focused -> ChromeState.FOCUSED
        else -> ChromeState.RESTING
    }

    /** The focus treatment's duration at [animatorScale] — the feedback tier, via Motion. */
    fun focusDurationMs(animatorScale: Float): Int =
        Motion.effectiveMs(Motion.FEEDBACK_MS, animatorScale)
}

/**
 * The house form field — a filled TextField wearing the
 * [FieldCompositionPolicy] composition. Every parameter a
 * shipped call site used is passed through untouched;
 * [error], [description] and [reserveSupportingSlot] are
 * the composition's own inputs and default to the
 * chrome-only adoption (no slot, no layout change).
 *
 * [errorTextModifier] exists for the two error lines that
 * carry a testTag of their own (the watch form's message,
 * the receive amount's error): the tag moves with the
 * text into the slot, unchanged.
 *
 * [labelContent] (DS-7) replaces the label slot's plain
 * text when a caller needs a living label — the search
 * field's rotating hint. It defaults to null, which is
 * every shipped call site's behaviour: the slot renders
 * [label] exactly as before.
 */
@Composable
fun HouseField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = false,
    minLines: Int = 1,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
    labelContent: (@Composable () -> Unit)? = null,
    error: String? = null,
    errorTextModifier: Modifier = Modifier,
    description: String? = null,
    descriptionIsError: Boolean = false,
    reserveSupportingSlot: Boolean = false,
    // B0-CRASH-HARDENING (password-step audit H-P4): a real
    // password field for the IME/autofill — KeyboardType
    // .Password and single line. Masking used to be visual
    // only; the IME saw plain multiline text. (A platform
    // autofill content-type hint is internal API in this
    // Compose version, so KeyboardType.Password is the
    // signal the IME/autofill service gets.) Callers opt
    // in; every other field is unchanged.
    passwordField: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    // BH-022: every password field carries a show/hide toggle
    // (feedback only — masking policy and gates unchanged).
    // A caller-supplied trailing icon still wins.
    var passwordVisible by remember { mutableStateOf(false) }
    val chrome = FieldCompositionPolicy.chromeState(
        isError = error != null,
        enabled = enabled,
        focused = focused,
    )
    val focusSpec = Motion.fieldFocusSpec(LocalAnimatorScale.current)
    // Makeover IV F0: filled field. Resting = warm fill, no
    // edge (fill separates); the indicator appears only for
    // focus (primary) and error — borders belong to fields
    // and safety, nowhere else in the kit.
    val borderTarget = when (chrome) {
        FieldCompositionPolicy.ChromeState.ERROR -> scheme.error
        FieldCompositionPolicy.ChromeState.FOCUSED -> scheme.primary
        else -> androidx.compose.ui.graphics.Color.Transparent
    }
    val borderColor by animateColorAsState(borderTarget, focusSpec)
    val labelTarget = when (chrome) {
        FieldCompositionPolicy.ChromeState.ERROR -> scheme.error
        FieldCompositionPolicy.ChromeState.FOCUSED -> scheme.primary
        // Wave34: resting field label full ink (field
        // identity, not grey); disabled stays variant.
        FieldCompositionPolicy.ChromeState.DISABLED ->
            scheme.onSurfaceVariant
        FieldCompositionPolicy.ChromeState.RESTING ->
            scheme.onSurface
    }
    val labelColor by animateColorAsState(labelTarget, focusSpec)
    // Wave8: reserved slot is one supporting line at the
    // real font scale, not a fixed 16dp — an error's
    // arrival moved the form at font 1.3+.
    // Wave22: supporting slot is bodyMedium (below), so
    // the reserved line follows bodyMedium line height.
    val reservedHeight = with(
        androidx.compose.ui.platform.LocalDensity.current,
    ) {
        MaterialTheme.typography.bodyMedium.lineHeight.toDp()
    }
    val slot = FieldCompositionPolicy.supportingSlot(
        error = error,
        description = description,
        descriptionIsError = descriptionIsError,
        reserveSupportingSlot = reserveSupportingSlot,
    )
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = {
            if (labelContent != null) labelContent() else Text(
                label,
                // Wave26: field label explicit ink.
                // Wave28: field label bodyMedium fitted
                // whole, not bare inherited style.
                style = MaterialTheme.typography.bodyMedium,
                color = labelColor,
            )
        },
        modifier = Modifier.onFocusChanged { focused = it.isFocused }.then(modifier),
        enabled = enabled,
        readOnly = readOnly,
        singleLine = singleLine || passwordField,
        minLines = minLines,
        keyboardOptions = if (passwordField) {
            KeyboardOptions(keyboardType = KeyboardType.Password)
        } else {
            keyboardOptions
        },
        visualTransformation = if (passwordField && passwordVisible) {
            VisualTransformation.None
        } else {
            visualTransformation
        },
        trailingIcon = trailingIcon ?: if (passwordField) {
            {
                androidx.compose.material3.IconButton(
                    onClick = { passwordVisible = !passwordVisible },
                    modifier = Modifier
                        .size(com.bawa.wallet.ui.theme.SizeTokens.TouchTarget)
                        .testTag("password-visibility-toggle"),
                ) {
                    androidx.compose.material3.Icon(
                        if (passwordVisible) {
                            com.bawa.wallet.ui.icons.AppIcons.EyeOffOutline
                        } else {
                            com.bawa.wallet.ui.icons.AppIcons.Eye
                        },
                        contentDescription = androidx.compose.ui.res.stringResource(
                            if (passwordVisible) {
                                com.bawa.wallet.R.string.common_hide_password
                            } else {
                                com.bawa.wallet.R.string.common_show_password
                            },
                        ),
                        tint = scheme.onSurface,
                    )
                }
            }
        } else {
            null
        },
        // F0: field silhouette = control radius 16, filled
        // surfaceVariant ground, ink text at bodyLarge.
        shape = androidx.compose.material3.MaterialTheme.shapes.medium, // anatomy: grey pill field
        isError = error != null,
        textStyle = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = scheme.surfaceVariant,
            unfocusedContainerColor = scheme.surfaceVariant,
            disabledContainerColor = scheme.surfaceVariant,
            errorContainerColor = scheme.errorContainer,
            focusedIndicatorColor = borderColor,
            unfocusedIndicatorColor = borderColor,
            disabledIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            errorIndicatorColor = borderColor,
            focusedTextColor = scheme.onSurface,
            unfocusedTextColor = scheme.onSurface,
            disabledTextColor = scheme.onSurfaceVariant,
            // Wave8: disabled label/supporting keep house
            // muted ink, not the library alpha fade.
            disabledLabelColor = scheme.onSurfaceVariant,
            disabledSupportingTextColor = scheme.onSurfaceVariant,
            errorTextColor = scheme.onErrorContainer,
            focusedLabelColor = labelColor,
            unfocusedLabelColor = labelColor,
            errorLabelColor = labelColor,
            cursorColor = scheme.primary,
            errorCursorColor = scheme.error,
            // Wave28: field icon/placeholder/supporting
            // explicit house ink, not library defaults.
            focusedLeadingIconColor = scheme.onSurface,
            unfocusedLeadingIconColor = scheme.onSurface,
            disabledLeadingIconColor = scheme.onSurfaceVariant,
            errorLeadingIconColor = scheme.error,
            focusedTrailingIconColor = scheme.onSurface,
            unfocusedTrailingIconColor = scheme.onSurface,
            disabledTrailingIconColor = scheme.onSurfaceVariant,
            errorTrailingIconColor = scheme.error,
            focusedPlaceholderColor = scheme.onSurfaceVariant,
            unfocusedPlaceholderColor = scheme.onSurfaceVariant,
            disabledPlaceholderColor = scheme.onSurfaceVariant,
            errorPlaceholderColor = scheme.onSurfaceVariant,
            focusedSupportingTextColor = scheme.onSurface,
            unfocusedSupportingTextColor = scheme.onSurface,
            errorSupportingTextColor = scheme.error,
        ),
        supportingText = when (slot) {
            FieldCompositionPolicy.SupportingSlot.ERROR -> {
                {
                    // D5 a11y: a field error announces itself.
                    // SA-06: slot==ERROR proves error
                    // non-null; orEmpty keeps that proof
                    // crash-free under refactor (the empty
                    // branch is unreachable by policy).
                    Text(
                        error.orEmpty(),
                        // Wave22: field error is a safety
                        // verdict at bodyMedium, not the
                        // library bodySmall supporting size.
                        style = MaterialTheme.typography.bodyMedium,
                        // Wave25: field error explicit
                        // error ink (sibling pins it).
                        color = scheme.error,
                        modifier = errorTextModifier.semantics {
                            liveRegion = LiveRegionMode.Assertive
                        },
                    )
                }
            }
            FieldCompositionPolicy.SupportingSlot.DESCRIPTION -> {
                {
                    Text(
                        description.orEmpty(),
                        // Wave22: description carries fee/
                        // balance money facts — bodyMedium
                        // full ink, not bodySmall grey.
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurface,
                    )
                }
            }
            FieldCompositionPolicy.SupportingSlot.DESCRIPTION_ERROR -> {
                {
                    Text(
                        description.orEmpty(),
                        // Wave22: description-error bodyMedium.
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.error,
                        modifier = Modifier.semantics {
                            liveRegion = LiveRegionMode.Assertive
                        },
                    )
                }
            }
            FieldCompositionPolicy.SupportingSlot.RESERVED -> {
                { Box(Modifier.height(reservedHeight)) {} }
            }
            FieldCompositionPolicy.SupportingSlot.NONE -> null
        },
    )
}

/**
 * Spec 23 Dec (Bawa Send image): the smooth send field —
 * label ABOVE, outlined rounded field, placeholder inside,
 * trailing actions inside the outline. One species for the
 * recipient and amount fields on every send form (EVM and
 * non-EVM), so Send reads the same for every token.
 * [description] keeps the COSS slot under the field (fee/
 * balance facts); the caller owns value/validation/copy.
 */
@Composable
fun SendFieldLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Suppress("LongParameterList") // field composition slots, HouseField precedent
@Composable
fun HouseOutlinedField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    trailingIcon: (@Composable () -> Unit)? = null,
    description: String? = null,
    isError: Boolean = false,
    onFocusChange: ((Boolean) -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val chrome = FieldCompositionPolicy.chromeState(
        isError = isError, enabled = enabled, focused = focused,
    )
    val focusSpec = Motion.fieldFocusSpec(LocalAnimatorScale.current)
    val borderTarget = when (chrome) {
        FieldCompositionPolicy.ChromeState.ERROR -> scheme.error
        FieldCompositionPolicy.ChromeState.FOCUSED -> scheme.primary
        else -> scheme.outline
    }
    val borderColor by animateColorAsState(borderTarget, focusSpec)
    androidx.compose.material3.OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = {
            Text(
                placeholder,
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
            )
        },
        modifier = Modifier.onFocusChanged {
            focused = it.isFocused
            onFocusChange?.invoke(it.isFocused)
        }.then(modifier),
        enabled = enabled,
        readOnly = readOnly,
        singleLine = singleLine,
        keyboardOptions = keyboardOptions,
        trailingIcon = trailingIcon,
        shape = MaterialTheme.shapes.large,
        isError = isError,
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedBorderColor = borderColor,
            unfocusedBorderColor = borderColor,
            disabledBorderColor = scheme.outlineVariant,
            errorBorderColor = borderColor,
            focusedTextColor = scheme.onSurface,
            unfocusedTextColor = scheme.onSurface,
            disabledTextColor = scheme.onSurfaceVariant,
            errorTextColor = scheme.onErrorContainer,
            cursorColor = scheme.primary,
            errorCursorColor = scheme.error,
            focusedPlaceholderColor = scheme.onSurfaceVariant,
            unfocusedPlaceholderColor = scheme.onSurfaceVariant,
            disabledPlaceholderColor = scheme.onSurfaceVariant,
            errorPlaceholderColor = scheme.onSurfaceVariant,
            focusedTrailingIconColor = scheme.onSurface,
            unfocusedTrailingIconColor = scheme.onSurface,
            disabledTrailingIconColor = scheme.onSurfaceVariant,
            errorTrailingIconColor = scheme.error,
            focusedSupportingTextColor = scheme.onSurface,
            unfocusedSupportingTextColor = scheme.onSurface,
            errorSupportingTextColor = scheme.error,
        ),
        supportingText = description?.let {
            {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface,
                )
            }
        },
    )
}

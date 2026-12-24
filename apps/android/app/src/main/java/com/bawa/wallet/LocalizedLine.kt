package com.bawa.wallet

import android.content.Context
import androidx.annotation.StringRes

/**
 * SA-01 batch 13: one policy-fed user line, not yet rendered.
 *
 * The error/impact policies (SendErrorPresentation,
 * CleanErrors, ImpactPolicy) classify failures in pure
 * Kotlin and must not carry English display copy — but they
 * also have no Context to read resources with. So they
 * return this: either a string resource plus its format
 * arguments, resolved by the caller against the current
 * locale, or [Authored] text that is already final.
 *
 * [Authored] is only for copy that is not a policy line:
 * the wallet's own allowlisted refusal text passed through
 * by SendErrorPresentation (its prefixes are classification
 * keys and stay verbatim in code), and CleanErrors.details'
 * scrubbed diagnostic remainder. Policy-authored sentences
 * always ride as [Resource] so EN/ES parity covers them.
 */
sealed interface LocalizedLine {

    /** Render against [context]'s current locale. */
    fun resolve(context: Context): String

    data class Resource(
        @StringRes val resId: Int,
        val args: List<String> = emptyList(),
    ) : LocalizedLine {
        override fun resolve(context: Context): String =
            context.getString(resId, *args.toTypedArray())
    }

    data class Authored(val text: String) : LocalizedLine {
        override fun resolve(context: Context): String = text
    }
}

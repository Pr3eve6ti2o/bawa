package com.bawa.wallet.ui

import com.bawa.wallet.qr.AddressValidation
import com.bawa.wallet.send.ChainQualifiedAddress
import com.bawa.wallet.send.NameServices

/**
 * DEEPENING D4: recipient shape feedback BEFORE Review.
 * The form knew "not-an-address" could never resolve, yet
 * the CTA only named the amount/shortfall — the user was
 * told to fix the wrong field first. This policy mirrors
 * the review-time routing (chain-qualified parse, name
 * services, EVM address) as a pure shape check, with
 * in-progress exemptions so typing is never scolded:
 * a partial 0x hex prefix, a bare name label that could
 * still gain ".eth", and a trailing-dot name are all
 * "not yet", not "wrong". Anything else that cannot
 * route is flagged on the CTA ("Check recipient") and
 * Review stays disabled — the gate itself is unchanged.
 */
object RecipientShapePolicy {

    /** True when [raw] cannot route and is not mid-typing. */
    fun isClearlyInvalid(raw: String, amountAboveZero: Boolean = false): Boolean {
        val input = raw.trim()
        if (input.isEmpty()) return false
        val target = when (val parsed = ChainQualifiedAddress.parse(input)) {
            is ChainQualifiedAddress.Parsed.Invalid -> return true
            is ChainQualifiedAddress.Parsed.Qualified -> parsed.target
            is ChainQualifiedAddress.Parsed.Plain -> parsed.target
        }
        // BH-002/305: the zero address is well-formed but can
        // never receive — diagnose it on the form, not only at
        // Review (the signing backstop stays).
        if (AddressValidation.isZeroAddress(target)) return true
        if (AddressValidation.isValidEvmAddress(target)) return false
        if (NameServices.isName(target)) return false
        // In-progress: partial 0x hex address. BH-002: the
        // exemption expires once an amount is entered — the
        // form is otherwise complete, so "0x123" must be
        // named as the blocker (the bare-label rule below).
        if (target.startsWith("0x", ignoreCase = true) &&
            target.length <= 42 &&
            target.drop(2).all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
        ) {
            return amountAboveZero
        }
        // In-progress: bare label / trailing dot could still
        // become a name (vitalik -> vitalik.eth).
        val label = target.removeSuffix(".")
        if (label.isNotEmpty() &&
            !label.startsWith("0x", ignoreCase = true) &&
            label.all { it.isLetterOrDigit() || it == '-' } &&
            !label.startsWith("-") && !label.endsWith("-")
        ) {
            // A bare label could still gain a TLD while the
            // amount is untouched; once an amount is entered
            // the recipient must be complete, so a bare
            // label ("not-an-address") is flagged then.
            return amountAboveZero
        }
        return true
    }

    /**
     * BH-002 residual (fix-all close-out): a non-EVM form
     * must diagnose a foreign-shaped recipient AT ENTRY,
     * like the EVM form — the XRP form accepted "0xF278"
     * silently until an amount was entered (the invalid
     * check was amount-gated). A 0x-prefixed value can
     * never become a valid address on a non-0x family
     * (Sui/Aptos are the 0x-native exceptions), and an
     * interior space can never be part of any address,
     * so both are named immediately. A plausible partial
     * of the family's own shape is still "not yet", never
     * scolded mid-typing; the amount-gated check remains
     * the backstop for those.
     */
    fun nonEvmClearlyInvalid(kind: String, raw: String): Boolean {
        val input = raw.trim()
        if (input.isEmpty()) return false
        if (input.any { it.isWhitespace() }) return true
        if (input.startsWith("0x", ignoreCase = true) &&
            kind != "SUI" && kind != "APT"
        ) {
            return true
        }
        return false
    }

    /** BH-002/305/512: which recipient problem to name. */
    enum class Diagnosis { NONE, INVALID, ZERO_ADDRESS, OWN_ADDRESS }

    fun diagnosis(
        raw: String,
        amountAboveZero: Boolean = false,
        ownAddress: String? = null,
    ): Diagnosis {
        val input = raw.trim()
        if (input.isEmpty()) return Diagnosis.NONE
        val target = when (val parsed = ChainQualifiedAddress.parse(input)) {
            is ChainQualifiedAddress.Parsed.Invalid -> return Diagnosis.INVALID
            is ChainQualifiedAddress.Parsed.Qualified -> parsed.target
            is ChainQualifiedAddress.Parsed.Plain -> parsed.target
        }
        if (AddressValidation.isZeroAddress(target)) return Diagnosis.ZERO_ADDRESS
        if (ownAddress != null &&
            AddressValidation.isValidEvmAddress(target) &&
            target.equals(ownAddress, ignoreCase = true)
        ) {
            return Diagnosis.OWN_ADDRESS
        }
        return if (isClearlyInvalid(raw, amountAboveZero)) {
            Diagnosis.INVALID
        } else {
            Diagnosis.NONE
        }
    }
}

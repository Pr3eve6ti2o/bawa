package com.bawa.wallet.ui

/**
 * UI2-4 (AUD-093): the Send recipient field's paste policy —
 * the pure half of the paste affordance. The other half is a
 * single assignment in SendScreen: the tapped paste writes
 * the value this policy returns into the SAME `recipient`
 * state the field's own `onValueChange` writes, so every
 * downstream consumer of that state — the live one-end
 * poisoning classification on the form, ENS resolution,
 * RecipientProbe, the Review path's both-ends poisoning
 * takeover, the W2C2 allowlist gate and Defense recording —
 * sees pasted input exactly as it sees typed input. There is
 * no clipboard-specific path around any check, by
 * construction: the checks never learn where the text came
 * from.
 *
 * The policy itself is deliberately tiny. It decides only
 * whether a paste happens at all and what string lands:
 *
 *  - A null or blank clipboard is a NO-OP (null return): an
 *    accidental tap with an empty clipboard must not clear
 *    a recipient the user already typed.
 *  - Any other content is trimmed and returned as-is. The
 *    trim matches what every read site of `recipient`
 *    already does (`recipient.trim()` in the form's live
 *    classification and in the Review handler), and
 *    clipboard content routinely carries a trailing newline
 *    its owner never typed. Nothing else is normalised:
 *    no URI-prefix stripping, no case folding, no address
 *    extraction from surrounding prose — a pasted
 *    "ethereum:0x…" or a sentence containing an address
 *    fails the form's existing validation exactly as typing
 *    it would. Extracting an address out of arbitrary
 *    clipboard text would be a second, quieter input path
 *    with its own poisoning surface; the Scan screen owns
 *    URI payloads, deliberately.
 */
object PastePolicy {

    /**
     * The recipient state a paste of [clipboardText]
     * produces, or null when the paste must not touch the
     * state (null/blank clipboard).
     */
    fun pastedRecipient(clipboardText: String?): String? =
        clipboardText?.trim()?.takeIf { it.isNotEmpty() }
}

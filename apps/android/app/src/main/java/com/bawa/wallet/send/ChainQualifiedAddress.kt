package com.bawa.wallet.send

/**
 * IMPORTEDB8 (R10/WB #26): ERC-7828 chain-qualified addresses —
 * `<target>@eip155:<chainId>`, e.g. `vitalik.eth@eip155:1` or
 * `0x…@eip155:8453`.
 *
 * Pure parser only: it splits the qualifier from the target
 * and validates the qualifier's shape. It never resolves
 * anything and never retargets a send — the caller checks
 * the qualifier against the send chain and refuses on a
 * mismatch with a named reason (see [chainMismatchReason]).
 * A qualified name is still resolved through the normal
 * name-service routing for its TLD; the qualifier only pins
 * WHICH chain the send must be on.
 *
 * The target is returned verbatim: an address target is
 * validated by the caller's [com.bawa.wallet.qr.
 * AddressValidation] (EIP-55), a name target by the name
 * routing. The parser itself only requires the target to be
 * non-empty, free of spaces and of a second '@'.
 */
object ChainQualifiedAddress {

    sealed interface Parsed {
        /** No qualifier — the input is a plain target. */
        data class Plain(val target: String) : Parsed

        /** A well-formed qualifier with its target. */
        data class Qualified(val target: String, val chainId: Long) : Parsed

        /** Malformed input, with the human reason the UI shows. */
        data class Invalid(val reason: String) : Parsed
    }

    fun parse(input: String): Parsed {
        val text = input.trim()
        if (text.isEmpty()) return Parsed.Invalid("Enter a recipient.")
        if (text.contains(" ")) return Parsed.Invalid("The recipient contains a space.")
        val atCount = text.count { it == '@' }
        if (atCount == 0) return Parsed.Plain(text)
        if (atCount > 1) {
            return Parsed.Invalid("The recipient has more than one '@'. A chain-qualified address has exactly one, as in 0x…@eip155:8453.")
        }
        val target = text.substringBefore("@")
        val qualifier = text.substringAfter("@")
        if (target.isEmpty()) {
            return Parsed.Invalid("The address before '@' is empty.")
        }
        if (qualifier.isEmpty()) {
            return Parsed.Invalid("The chain qualifier after '@' is empty — use the form 0x…@eip155:8453.")
        }
        val parts = qualifier.split(":")
        if (parts.size != 2) {
            return Parsed.Invalid("The chain qualifier must be eip155:<chain id>, as in 0x…@eip155:8453.")
        }
        if (parts[0].lowercase() != "eip155") {
            return Parsed.Invalid("Only the eip155 chain qualifier is supported — use the form 0x…@eip155:8453.")
        }
        val idText = parts[1]
        if (idText.isEmpty() || !idText.all { it.isDigit() }) {
            return Parsed.Invalid("The chain id after eip155: must be a decimal number.")
        }
        val chainId = idText.toLongOrNull()
            ?: return Parsed.Invalid("The chain id after eip155: is too large.")
        if (chainId <= 0) {
            return Parsed.Invalid("The chain id after eip155: must be above zero.")
        }
        return Parsed.Qualified(target, chainId)
    }

    /**
     * The refusal for a qualified address whose chain is not
     * the send chain. The send is never retargeted to the
     * qualifier's chain — the user must switch networks
     * explicitly and re-enter the recipient.
     */
    fun chainMismatchReason(qualifiedChainId: Long, sendChainId: Long, sendChainName: String): String =
        "This address is for chain $qualifiedChainId, but you are sending on $sendChainName " +
            "(chain $sendChainId). Switch networks to send to it — the send is never moved to another chain on its own."
}

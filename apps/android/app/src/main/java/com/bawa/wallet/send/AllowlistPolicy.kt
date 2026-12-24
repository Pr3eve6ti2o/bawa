package com.bawa.wallet.send

/**
 * W2C2 — the trusted-address allowlist mode's pure core.
 *
 * Trust is exact-address equality against a locally derived
 * set, and nothing else: no name, no prefix, no similarity
 * score ever confers trust. The set is derived at send time
 * from three on-device sources (design §3):
 *
 *  1. Contacts — chain scope honoured from the contact record
 *     itself: an address scoped to one chain is trusted only
 *     on that chain; an unscoped address on every EVM chain.
 *  2. The user's own derived accounts (all indices). Watch-only
 *     addresses are NOT in this source in v1 (Q3): observation
 *     is not ownership.
 *  3. Previously confirmed recipients on the send's chain —
 *     the G14 poisoning corpus's history component, reused not
 *     rebuilt (confirmed OUT counterparties only; a pending or
 *     failed attempt confers nothing).
 *
 * Failure direction is always toward friction (§5.3): a source
 * that could not be read is passed as null, the verdict is
 * UNCHECKED, and the gate fires with neutral wording — a failed
 * read never degrades into a silent pass, and never fabricates
 * the specific claim ("not in your contacts") either.
 */
object AllowlistPolicy {

    /** One contact address with its chain scope (null = all
     *  EVM chains), as the contact record states it. */
    data class ContactTrust(
        val address: String,
        val chainId: Long? = null,
    )

    enum class Verdict {
        /** Exact match in a trust source: the mode is silent. */
        TRUSTED,

        /** All sources read; no exact match anywhere. */
        UNTRUSTED,

        /** A source could not be read: not established. The
         *  gate fires with the neutral wording (§5.3). */
        UNCHECKED,
    }

    /**
     * Derives the verdict for [recipient] on [chainId]. A null
     * [contacts] or [confirmedOut] marks that source unread —
     * the verdict is UNCHECKED unless another source already
     * establishes trust (an exact own-account match needs no
     * other read to be true).
     */
    fun evaluate(
        recipient: String,
        chainId: Long,
        contacts: List<ContactTrust>?,
        ownAccounts: Collection<String>,
        confirmedOut: Set<String>?,
    ): Verdict {
        val target = recipient.trim().lowercase()
        if (target.isEmpty()) return Verdict.UNTRUSTED
        // Own accounts: always readable (ViewModel state).
        if (ownAccounts.any { it.trim().lowercase() == target }) {
            return Verdict.TRUSTED
        }
        if (contacts != null && contacts.any { contact ->
                contact.address.trim().lowercase() == target &&
                    (contact.chainId == null || contact.chainId == chainId)
            }
        ) {
            return Verdict.TRUSTED
        }
        if (confirmedOut != null && confirmedOut.any { it.trim().lowercase() == target }) {
            return Verdict.TRUSTED
        }
        // No source established trust. If any source that could
        // have established it went unread, the honest verdict is
        // UNCHECKED — the gate fires, with neutral wording.
        return if (contacts == null || confirmedOut == null) {
            Verdict.UNCHECKED
        } else {
            Verdict.UNTRUSTED
        }
    }

    /** Whether the gate block presents at all: the mode is on
     *  and the recipient is not established as trusted. */
    fun gateFires(modeOn: Boolean, verdict: Verdict): Boolean =
        modeOn && verdict != Verdict.TRUSTED

    /** Whether this send may proceed past the gate: trusted
     *  sends never see it; untrusted ones need the per-send
     *  acknowledgement (§2 — per-send, never per-address). */
    fun satisfied(modeOn: Boolean, verdict: Verdict, acknowledged: Boolean): Boolean =
        !gateFires(modeOn, verdict) || acknowledged
}

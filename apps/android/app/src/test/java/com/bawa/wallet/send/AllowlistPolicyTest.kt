package com.bawa.wallet.send

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W2C2 JVM pins: trust is exact-address equality only, derived
 * from contacts (chain scope honoured), own accounts and the
 * confirmed-OUT corpus. A lookalike of a trusted address is
 * NEVER trusted; a name is never trust; a failed read fires
 * the gate (UNCHECKED), never a silent pass.
 */
class AllowlistPolicyTest {

    private val contact = "0x1234567890abcdef1234567890abcdef12345678"
    private val own = "0xf278cf59f82edcf871d630f28ecc8056f25c1cdb"
    private val stranger = "0x9999999999999999999999999999999999999999"

    private fun trust(address: String, chainId: Long? = null) =
        AllowlistPolicy.ContactTrust(address, chainId)

    @Test
    fun unscopedContactIsTrustedOnEveryChain() {
        val verdict = AllowlistPolicy.evaluate(
            contact, 8453,
            contacts = listOf(trust(contact)),
            ownAccounts = emptyList(),
            confirmedOut = emptySet(),
        )
        assertEquals(AllowlistPolicy.Verdict.TRUSTED, verdict)
    }

    @Test
    fun scopedContactIsTrustedOnlyOnItsChain() {
        val contacts = listOf(trust(contact, chainId = 8453))
        assertEquals(
            AllowlistPolicy.Verdict.TRUSTED,
            AllowlistPolicy.evaluate(contact, 8453, contacts, emptyList(), emptySet()),
        )
        // The same address on another chain is a first payment
        // there — the contact's own stated scope is the limit.
        assertEquals(
            AllowlistPolicy.Verdict.UNTRUSTED,
            AllowlistPolicy.evaluate(contact, 1, contacts, emptyList(), emptySet()),
        )
    }

    @Test
    fun ownAccountIsTrusted() {
        assertEquals(
            AllowlistPolicy.Verdict.TRUSTED,
            AllowlistPolicy.evaluate(own, 1, emptyList(), listOf(own), emptySet()),
        )
    }

    @Test
    fun confirmedRecipientIsTrustedOnItsChainCorpus() {
        assertEquals(
            AllowlistPolicy.Verdict.TRUSTED,
            AllowlistPolicy.evaluate(stranger, 1, emptyList(), emptyList(), setOf(stranger)),
        )
        assertEquals(
            AllowlistPolicy.Verdict.UNTRUSTED,
            AllowlistPolicy.evaluate(stranger, 1, emptyList(), emptyList(), emptySet()),
        )
    }

    @Test
    fun lookalikeOfAContactIsNeverTrusted() {
        // Same first 4 and last 4 as the contact, different
        // middle — the poisoning shape. Exact equality or
        // nothing.
        val lookalike = "0x1234567890abcdef1234567890abcdef12345678"
            .replaceRange(10, 12, "ff")
        assertFalse(lookalike.equals(contact, ignoreCase = true))
        assertEquals(
            AllowlistPolicy.Verdict.UNTRUSTED,
            AllowlistPolicy.evaluate(
                lookalike, 1,
                contacts = listOf(trust(contact)),
                ownAccounts = emptyList(),
                confirmedOut = setOf(contact),
            ),
        )
    }

    @Test
    fun aNameIsNeverTrust() {
        // Trust attaches to the resolved address; an ENS name
        // string matches no source.
        assertEquals(
            AllowlistPolicy.Verdict.UNTRUSTED,
            AllowlistPolicy.evaluate(
                "vitalik.eth", 1,
                contacts = listOf(trust(contact)),
                ownAccounts = listOf(own),
                confirmedOut = setOf(contact),
            ),
        )
    }

    @Test
    fun matchingIsCaseInsensitiveOnTheHex() {
        assertEquals(
            AllowlistPolicy.Verdict.TRUSTED,
            AllowlistPolicy.evaluate(
                contact.uppercase().replace("0X", "0x"), 1,
                contacts = listOf(trust(contact)),
                ownAccounts = emptyList(),
                confirmedOut = emptySet(),
            ),
        )
    }

    @Test
    fun failedReadsFireTheGateNeverASilentPass() {
        // Contacts unread: UNCHECKED (fires, neutral wording).
        assertEquals(
            AllowlistPolicy.Verdict.UNCHECKED,
            AllowlistPolicy.evaluate(stranger, 1, null, emptyList(), emptySet()),
        )
        // Corpus unread: UNCHECKED.
        assertEquals(
            AllowlistPolicy.Verdict.UNCHECKED,
            AllowlistPolicy.evaluate(stranger, 1, emptyList(), emptyList(), null),
        )
        // But an exact own-account match needs no other read.
        assertEquals(
            AllowlistPolicy.Verdict.TRUSTED,
            AllowlistPolicy.evaluate(own, 1, null, listOf(own), null),
        )
    }

    @Test
    fun gateFiresAndSatisfactionTruthTable() {
        // Mode off: never fires, whatever the verdict.
        assertFalse(AllowlistPolicy.gateFires(false, AllowlistPolicy.Verdict.UNTRUSTED))
        assertFalse(AllowlistPolicy.gateFires(false, AllowlistPolicy.Verdict.UNCHECKED))
        // Mode on: fires for anything not established trusted.
        assertTrue(AllowlistPolicy.gateFires(true, AllowlistPolicy.Verdict.UNTRUSTED))
        assertTrue(AllowlistPolicy.gateFires(true, AllowlistPolicy.Verdict.UNCHECKED))
        assertFalse(AllowlistPolicy.gateFires(true, AllowlistPolicy.Verdict.TRUSTED))
        // Satisfaction: trusted needs nothing; untrusted needs
        // the per-send ack; the ack alone (mode off) is moot.
        assertTrue(AllowlistPolicy.satisfied(true, AllowlistPolicy.Verdict.TRUSTED, false))
        assertFalse(AllowlistPolicy.satisfied(true, AllowlistPolicy.Verdict.UNTRUSTED, false))
        assertTrue(AllowlistPolicy.satisfied(true, AllowlistPolicy.Verdict.UNTRUSTED, true))
        assertTrue(AllowlistPolicy.satisfied(false, AllowlistPolicy.Verdict.UNTRUSTED, false))
    }
}

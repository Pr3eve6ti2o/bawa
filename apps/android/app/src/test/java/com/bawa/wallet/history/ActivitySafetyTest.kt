package com.bawa.wallet.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G18: the suspicious-activity provenance rules (GPT-05 §2.1) —
 * every confident rule, every ambiguous rule, and every
 * never-flag case, plus the pending-intent elapsed formatter.
 */
class ActivitySafetyTest {

    private val own = "0x1234567890abcdef1234567890abcdef12345678"
    private val contact = "0xaaaa1111bbbb2222cccc3333dddd4444eeee5555"
    private val stranger = "0x9999888877776666555544443333222211110000"
    private val sentTo = "0x555544443333222211110000ffffeeeecccc9999"

    // Both ends of `own`: body first-4 "1234", last-4 "5678".
    private val bothEndsOfOwn = "0x1234" + "9".repeat(32) + "5678"
    // First-4 of `own` only.
    private val firstEndOfOwn = "0x1234" + "8".repeat(32) + "0000"
    // Last-4 of the confirmed-sent-to address ("9999") only.
    private val lastEndOfSentTo = "0x7777" + "6".repeat(32) + "9999"
    // Both ends of the saved contact.
    private val bothEndsOfContact = "0xaaaa" + "7".repeat(32) + "5555"

    private val usdcBase = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
    private val unknownToken = "0x00000000000000000000000000000000deadbeef"

    private val tracked = mapOf(8453L to setOf(usdcBase.lowercase()))

    private fun item(
        direction: Direction = Direction.IN,
        counterparty: String? = stranger,
        valueRaw: String = "1000000000000000000",
        tokenContract: String? = null,
        tokenSymbol: String? = null,
        tokenDecimals: Int? = null,
        pending: Boolean = false,
    ) = historyItemFixture(
        direction = direction,
        counterparty = counterparty,
        valueRaw = valueRaw,
        isTokenTransfer = tokenContract != null,
        tokenContract = tokenContract,
        tokenSymbol = tokenSymbol,
        tokenDecimals = tokenDecimals,
        pending = pending,
    )

    private fun assess(item: HistoryItem) = ActivitySafety.assess(
        item,
        ownAddress = own,
        contactAddresses = setOf(contact),
        confirmedSentTo = setOf(sentTo),
        trackedContracts = tracked,
    )

    // ---------- confident (auto-hidden) ----------

    @Test
    fun bothEndsLookalikeOfOwnAddressIsConfident() {
        assertEquals(
            ActivitySafety.Flag.CONFIDENT_LOOKALIKE,
            assess(item(counterparty = bothEndsOfOwn)),
        )
    }

    @Test
    fun bothEndsLookalikeOfConfirmedSentToIsConfident() {
        val bothEndsOfSentTo = "0x5555" + "1".repeat(32) + "9999"
        assertEquals(
            ActivitySafety.Flag.CONFIDENT_LOOKALIKE,
            assess(item(counterparty = bothEndsOfSentTo)),
        )
    }

    @Test
    fun zeroValueInboundOfUntrackedTokenIsConfident() {
        assertEquals(
            ActivitySafety.Flag.CONFIDENT_ZERO_UNTRACKED,
            assess(
                item(
                    counterparty = stranger,
                    valueRaw = "0",
                    tokenContract = unknownToken,
                    tokenSymbol = "SCAM",
                    tokenDecimals = 18,
                ),
            ),
        )
    }

    // DEEP-FIX (DL-028): an UNPARSEABLE value is not zero-value.
    // Before the unification this leg classified the transfer
    // CONFIDENT_ZERO_UNTRACKED and auto-hid it on evidence the
    // feed itself calls unreadable; now it is the visible
    // UNKNOWN_TOKEN badge, never hidden.
    @Test
    fun unparseableValueInboundOfUntrackedTokenIsUnknownTokenNotHidden() {
        val flag = assess(
            item(
                counterparty = stranger,
                valueRaw = "not-a-number",
                tokenContract = unknownToken,
                tokenSymbol = "SCAM",
                tokenDecimals = 18,
            ),
        )
        assertEquals(ActivitySafety.Flag.UNKNOWN_TOKEN, flag)
        assertFalse(flag.autoHidden)
    }

    @Test
    fun emptyValueInboundOfUntrackedTokenIsUnknownTokenNotHidden() {
        val flag = assess(
            item(
                counterparty = stranger,
                valueRaw = "",
                tokenContract = unknownToken,
                tokenSymbol = "SCAM",
                tokenDecimals = 18,
            ),
        )
        assertEquals(ActivitySafety.Flag.UNKNOWN_TOKEN, flag)
        assertFalse(flag.autoHidden)
    }

    @Test
    fun lookalikeBeatsZeroUntrackedWhenBothApply() {
        // Both-ends lookalike sending a zero-value untracked
        // token: still hidden, with the lookalike provenance.
        assertEquals(
            ActivitySafety.Flag.CONFIDENT_LOOKALIKE,
            assess(
                item(
                    counterparty = bothEndsOfOwn,
                    valueRaw = "0",
                    tokenContract = unknownToken,
                    tokenSymbol = "SCAM",
                    tokenDecimals = 18,
                ),
            ),
        )
    }

    // ---------- ambiguous (visible, badged) ----------

    @Test
    fun oneEndLookalikeIsSuspiciousTransfer() {
        assertEquals(
            ActivitySafety.Flag.SUSPICIOUS_TRANSFER,
            assess(item(counterparty = firstEndOfOwn)),
        )
        assertEquals(
            ActivitySafety.Flag.SUSPICIOUS_TRANSFER,
            assess(item(counterparty = lastEndOfSentTo)),
        )
    }

    @Test
    fun nonzeroInboundOfUntrackedTokenIsUnknownToken() {
        assertEquals(
            ActivitySafety.Flag.UNKNOWN_TOKEN,
            assess(
                item(
                    counterparty = stranger,
                    valueRaw = "500",
                    tokenContract = unknownToken,
                    tokenSymbol = "MYST",
                    tokenDecimals = 18,
                ),
            ),
        )
    }

    @Test
    fun oneEndLookalikeBadgeWinsOverUnknownToken() {
        assertEquals(
            ActivitySafety.Flag.SUSPICIOUS_TRANSFER,
            assess(
                item(
                    counterparty = firstEndOfOwn,
                    valueRaw = "500",
                    tokenContract = unknownToken,
                    tokenSymbol = "MYST",
                    tokenDecimals = 18,
                ),
            ),
        )
    }

    // ---------- never flagged ----------

    @Test
    fun exactContactMatchIsNeverFlagged() {
        // Even a zero-value untracked token from the contact
        // itself: the exact match short-circuits everything.
        assertEquals(
            ActivitySafety.Flag.NONE,
            assess(
                item(
                    counterparty = contact,
                    valueRaw = "0",
                    tokenContract = unknownToken,
                    tokenSymbol = "SCAM",
                    tokenDecimals = 18,
                ),
            ),
        )
    }

    @Test
    fun outboundAndSelfAreNeverFlagged() {
        assertEquals(
            ActivitySafety.Flag.NONE,
            assess(item(direction = Direction.OUT, counterparty = bothEndsOfOwn)),
        )
        assertEquals(
            ActivitySafety.Flag.NONE,
            assess(item(direction = Direction.SELF, counterparty = bothEndsOfOwn)),
        )
    }

    @Test
    fun pendingIntentsAreNeverFlagged() {
        assertEquals(
            ActivitySafety.Flag.NONE,
            assess(item(counterparty = bothEndsOfOwn, pending = true)),
        )
    }

    @Test
    fun ordinaryInboundNativeTransferIsClean() {
        assertEquals(ActivitySafety.Flag.NONE, assess(item(counterparty = stranger)))
    }

    @Test
    fun zeroValueInboundOfTrackedTokenIsClean() {
        // Zero value alone never flags: a tracked token's
        // zero-value transfer stays visible and unbadged.
        assertEquals(
            ActivitySafety.Flag.NONE,
            assess(
                item(
                    counterparty = stranger,
                    valueRaw = "0",
                    tokenContract = usdcBase,
                    tokenSymbol = "USDC",
                    tokenDecimals = 6,
                ),
            ),
        )
    }

    @Test
    fun nonzeroTrackedTokenFromStrangerIsClean() {
        assertEquals(
            ActivitySafety.Flag.NONE,
            assess(
                item(
                    counterparty = stranger,
                    valueRaw = "250000000",
                    tokenContract = usdcBase,
                    tokenSymbol = "USDC",
                    tokenDecimals = 6,
                ),
            ),
        )
    }

    @Test
    fun missingCounterpartyIsUnknownNotSuspicious() {
        assertEquals(ActivitySafety.Flag.NONE, assess(item(counterparty = null)))
    }

    @Test
    fun ownAddressItselfIsNotALookalike() {
        // A transfer from the user's own address (e.g. another
        // wallet of theirs) is an exact match, not an ends match.
        assertEquals(ActivitySafety.Flag.NONE, assess(item(counterparty = own)))
    }

    // ---------- ends match + contact lookalike ----------

    @Test
    fun endsMatchClassification() {
        assertEquals(
            ActivitySafety.EndsMatch.BOTH,
            ActivitySafety.endsMatch(bothEndsOfOwn, own),
        )
        assertEquals(
            ActivitySafety.EndsMatch.FIRST_ONLY,
            ActivitySafety.endsMatch(firstEndOfOwn, own),
        )
        assertEquals(
            ActivitySafety.EndsMatch.LAST_ONLY,
            ActivitySafety.endsMatch(lastEndOfSentTo, sentTo),
        )
        assertEquals(
            ActivitySafety.EndsMatch.NONE,
            ActivitySafety.endsMatch(stranger, own),
        )
        // Identical full address: not a lookalike.
        assertEquals(
            ActivitySafety.EndsMatch.NONE,
            ActivitySafety.endsMatch(own, own),
        )
        // Case-insensitive on the canonical body.
        assertEquals(
            ActivitySafety.EndsMatch.BOTH,
            ActivitySafety.endsMatch(bothEndsOfOwn.uppercase(), own),
        )
    }

    @Test
    fun lookalikeOfContactDetection() {
        assertTrue(ActivitySafety.isLookalikeOfContact(bothEndsOfContact, setOf(contact)))
        assertFalse(ActivitySafety.isLookalikeOfContact(contact, setOf(contact)))
        assertFalse(ActivitySafety.isLookalikeOfContact(stranger, setOf(contact)))
    }

    // ---------- pending intent elapsed formatter ----------

    private val t0 = 1_700_000_000_000L

    @Test
    fun intentLabelUnderAMinute() {
        assertEquals("Submitted just now", PendingIntentFormat.label(t0, t0))
        assertEquals("Submitted just now", PendingIntentFormat.label(t0, t0 + 59_000))
        // A clock skew backwards never produces a negative age.
        assertEquals("Submitted just now", PendingIntentFormat.label(t0, t0 - 5_000))
    }

    @Test
    fun intentLabelMinutes() {
        assertEquals("Submitted 1m ago", PendingIntentFormat.label(t0, t0 + 60_000))
        assertEquals("Submitted 3m ago", PendingIntentFormat.label(t0, t0 + 3 * 60_000))
        assertEquals("Submitted 59m ago", PendingIntentFormat.label(t0, t0 + 59 * 60_000))
    }

    @Test
    fun intentLabelHours() {
        assertEquals("Submitted 1h ago", PendingIntentFormat.label(t0, t0 + 3_600_000))
        assertEquals("Submitted 23h ago", PendingIntentFormat.label(t0, t0 + 23 * 3_600_000))
    }

    @Test
    fun intentLabelAbsoluteAtADay() {
        val label = PendingIntentFormat.label(t0, t0 + 86_400_000)
        assertTrue(label.startsWith("Submitted "))
        assertFalse(label.contains("ago"))
        assertTrue(label.contains(":"))
    }
}

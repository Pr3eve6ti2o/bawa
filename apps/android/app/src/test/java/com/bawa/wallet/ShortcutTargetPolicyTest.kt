package com.bawa.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * MFT-02 (DEEP-LEVEL Job 5, Wave 3B): the shortcut_target
 * validation policy. MainActivity is exported, so the extra is
 * untrusted input from any installed app. The policy must pass
 * the four legitimate shortcut targets through unchanged (so
 * every real shortcut behaves identically) and ignore
 * everything else (null = no navigation). Each ignore case
 * fails against the pre-fix code, which stored the raw extra
 * unvalidated.
 */
class ShortcutTargetPolicyTest {

    @Test
    fun knownTargetsPassThroughUnchanged() {
        assertEquals("send", ShortcutTargetPolicy.validated("send"))
        assertEquals("receive", ShortcutTargetPolicy.validated("receive"))
        assertEquals("swap", ShortcutTargetPolicy.validated("swap"))
        assertEquals("scan", ShortcutTargetPolicy.validated("scan"))
    }

    @Test
    fun knownSetIsExactlyTheFourShortcutTargets() {
        // Exactly the values res/xml/shortcuts.xml declares —
        // no more (a wider set re-opens the hole), no fewer
        // (a narrower set breaks a real shortcut).
        assertEquals(
            setOf("send", "receive", "swap", "scan"),
            ShortcutTargetPolicy.KNOWN_TARGETS,
        )
        assertEquals(4, ShortcutTargetPolicy.KNOWN_TARGETS.size)
    }

    @Test
    fun nullIsIgnored() {
        assertNull(ShortcutTargetPolicy.validated(null))
    }

    @Test
    fun emptyAndBlankAreIgnored() {
        assertNull(ShortcutTargetPolicy.validated(""))
        assertNull(ShortcutTargetPolicy.validated(" "))
        assertNull(ShortcutTargetPolicy.validated("\t\n"))
    }

    @Test
    fun unknownDestinationsAreIgnored() {
        // Plausible in-app destinations that are NOT shortcut
        // targets must not become reachable through the extra.
        for (raw in listOf(
            "settings", "portfolio", "home", "accounts", "contacts",
            "walletconnect", "approvals", "discover", "activity",
            "sendReceive", "sending", "scanner", "receive2",
        )) {
            assertNull("expected <$raw> to be ignored", ShortcutTargetPolicy.validated(raw))
        }
    }

    @Test
    fun caseVariantsAreIgnored() {
        // Exact match only — no case folding, so a lookalike
        // cannot ride a normalisation the consumer doesn't do.
        for (raw in listOf("SEND", "Send", "sEnd", "RECEIVE", "Swap", "SCAN")) {
            assertNull("expected <$raw> to be ignored", ShortcutTargetPolicy.validated(raw))
        }
    }

    @Test
    fun whitespacePaddedVariantsAreIgnored() {
        // No trimming either: " send" is not the send target.
        for (raw in listOf(" send", "send ", " send ", "\tscan", "swap\n")) {
            assertNull("expected <$raw> to be ignored", ShortcutTargetPolicy.validated(raw))
        }
    }

    @Test
    fun garbageIsIgnored() {
        for (raw in listOf(
            "../send", "send/../receive", "send;receive", "send,receive",
            "send\u0000", "sénd", "📤", "a".repeat(4096),
            "com.bawa.wallet.action.SHORTCUT", "shortcut_target",
        )) {
            assertNull("expected garbage to be ignored", ShortcutTargetPolicy.validated(raw))
        }
    }
}

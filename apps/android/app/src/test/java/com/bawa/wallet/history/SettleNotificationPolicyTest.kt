package com.bawa.wallet.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PR-6 (pipeline plan 4.8): the settle-notification dedup.
 * A settlement posts only when it is tracked and has never
 * been announced; the notified set after a pass holds exactly
 * the still-tracked entries plus what just posted — so a
 * settlement announces once, an untracked settlement (another
 * account's, observed by a shared read) never announces, and
 * the set cannot grow without bound.
 */
class SettleNotificationPolicyTest {

    private val settledA = SettleNotificationPolicy.Settled(1L, "0xAAA", confirmed = true)
    private val settledB = SettleNotificationPolicy.Settled(8453L, "0xBBB", confirmed = false)
    private val keyA = SettleNotificationPolicy.key(1L, "0xaaa")
    private val keyB = SettleNotificationPolicy.key(8453L, "0xbbb")

    @Test
    fun keysAreChainScopedAndCaseFolded() {
        assertEquals("1:0xaaa", keyA)
        assertEquals(keyA, SettleNotificationPolicy.key(1L, "0xAAA"))
        assertTrue(keyA != SettleNotificationPolicy.key(8453L, "0xaaa"))
    }

    @Test
    fun toNotifyRequiresTrackedAndNeverAnnounced() {
        val tracked = setOf(keyA, keyB)
        // Both tracked, none announced: both post — the
        // reverted settlement (B) included, as a failure.
        assertEquals(
            listOf(settledA, settledB),
            SettleNotificationPolicy.toNotify(tracked, listOf(settledA, settledB), emptySet()),
        )
        // A already announced: only B posts.
        assertEquals(
            listOf(settledB),
            SettleNotificationPolicy.toNotify(tracked, listOf(settledA, settledB), setOf(keyA)),
        )
        // A settlement for a hash the wallet is not tracking
        // (another account's, in a shared read) never posts.
        assertEquals(
            emptyList<SettleNotificationPolicy.Settled>(),
            SettleNotificationPolicy.toNotify(setOf(keyB), listOf(settledA), emptySet()),
        )
    }

    @Test
    fun toNotifyDeduplicatesWithinASinglePass() {
        // DL-137 pin: the same (chainId, hash) listed twice in
        // ONE pass (case variants included — the key is
        // case-folded) posts exactly once; the documented
        // "exactly ONCE" contract is not only a cross-pass one.
        val duplicate = SettleNotificationPolicy.Settled(1L, "0xaaa", confirmed = true)
        assertEquals(
            listOf(settledA),
            SettleNotificationPolicy.toNotify(
                setOf(keyA), listOf(settledA, duplicate), emptySet(),
            ),
        )
    }

    @Test
    fun nextNotifiedPrunesToTrackedAndKeepsWhatJustPosted() {
        // A settled and posted; B still pending. The stale
        // entry for a long-retired hash retires in the pass.
        val stale = SettleNotificationPolicy.key(1L, "0xold")
        val next = SettleNotificationPolicy.nextNotified(
            alreadyNotified = setOf(stale, keyB),
            trackedKeys = setOf(keyA, keyB),
            notifiedNow = listOf(settledA),
        )
        assertEquals(setOf(keyA, keyB), next)
        // And the pass after: A is announced and (once the
        // app's own pruning retires it from tracking) its
        // notified entry retires too — nothing lingers.
        val after = SettleNotificationPolicy.nextNotified(
            alreadyNotified = next,
            trackedKeys = setOf(keyB),
            notifiedNow = emptyList(),
        )
        assertEquals(setOf(keyB), after)
    }

    @Test
    fun prefsKeysAreAccountScopedLikeThePendingRecord() {
        // Error-fix 2026-12-25: the observer read the unscoped
        // key, which notePendingHash never writes.
        assertEquals(
            "pending_hashes_1_0xabc",
            SettleNotificationPolicy.pendingHashesKey(1L, "0xABC"),
        )
        assertEquals(
            "settle_notified_keys_0xabc",
            SettleNotificationPolicy.notifiedKey("0xABC"),
        )
        assertTrue(
            SettleNotificationPolicy.pendingHashesKey(1L, "0xabc") !=
                SettleNotificationPolicy.pendingHashesKey(1L, "0xdef"),
        )
    }

    @Test
    fun permissionAsksOnceOnlyOnApi33PlusWhenNotGranted() {
        assertTrue(SettleNotificationPolicy.shouldRequestPermission(33, granted = false, alreadyAsked = false))
        assertTrue(SettleNotificationPolicy.shouldRequestPermission(36, granted = false, alreadyAsked = false))
        // Below 33 the permission does not exist; granted or
        // already-asked never re-prompts.
        assertTrue(!SettleNotificationPolicy.shouldRequestPermission(32, granted = false, alreadyAsked = false))
        assertTrue(!SettleNotificationPolicy.shouldRequestPermission(36, granted = true, alreadyAsked = false))
        assertTrue(!SettleNotificationPolicy.shouldRequestPermission(36, granted = false, alreadyAsked = true))
    }

    // DEEP-FIX (DL-125): the notification id is the strong
    // mix — deterministic, chain-sensitive, case-insensitive
    // on the hash, and NOT String.hashCode of the key.
    @Test
    fun notificationIdIsTheStrongMix() {
        val hash = "0xabcdefabcdefabcdefabcdefabcdefabcdefabcdefabcdefabcdefabcdefabcd"
        val id = SettleNotificationPolicy.notificationId(8453, hash)
        assertEquals(id, SettleNotificationPolicy.notificationId(8453, hash.uppercase()))
        assertTrue(id != SettleNotificationPolicy.key(8453, hash).hashCode())
        assertTrue(id != SettleNotificationPolicy.notificationId(1, hash))
        // Neighbouring hashes (the poisoning shape: shared
        // prefix/suffix) must not systematically collide.
        val ids = (0 until 64).map { i ->
            SettleNotificationPolicy.notificationId(
                8453, "0xabcdef%062x".format(i),
            )
        }
        assertEquals(64, ids.toSet().size)
    }
}

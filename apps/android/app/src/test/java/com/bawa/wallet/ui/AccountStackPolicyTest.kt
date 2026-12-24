package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DS-7 (S19): the Accounts card stack's decisions — the
 * front card, the cycle order, the peek count, the swipe
 * target, and the Portfolio chip's mini stack
 * (ui/AccountStackPolicy.kt). Aceternity's Card Stack is
 * a cycle; these pins hold the cycle's shape and the
 * selection mapping (a swipe resolves to a BIP-44 index,
 * the same index the management list's rows select).
 */
class AccountStackPolicyTest {

    private val three = listOf(
        AccountUi(0, "Account 1", "0xAAA"),
        AccountUi(1, "Trading", "0xBBB"),
        AccountUi(2, "Savings", "0xCCC"),
    )

    @Test
    fun frontPositionFindsTheSelectedAccount() {
        assertEquals(0, AccountStackPolicy.frontPosition(three, 0))
        assertEquals(1, AccountStackPolicy.frontPosition(three, 1))
        assertEquals(2, AccountStackPolicy.frontPosition(three, 2))
    }

    @Test
    fun frontPositionFallsBackToFirstForAStaleIndex() {
        assertEquals(0, AccountStackPolicy.frontPosition(three, 99))
        assertEquals(0, AccountStackPolicy.frontPosition(emptyList(), 0))
    }

    @Test
    fun stackOrderStartsAtTheSelectedAccount() {
        assertEquals(
            listOf(1, 2, 0),
            AccountStackPolicy.stackOrder(three, 1).map { it.index },
        )
    }

    @Test
    fun stackOrderWrapsAroundTheListEnd() {
        assertEquals(
            listOf(2, 0, 1),
            AccountStackPolicy.stackOrder(three, 2).map { it.index },
        )
    }

    @Test
    fun stackOrderOfOneIsItself() {
        val one = listOf(AccountUi(4, "Only", "0xDDD"))
        assertEquals(one, AccountStackPolicy.stackOrder(one, 4))
        assertTrue(AccountStackPolicy.stackOrder(emptyList(), 0).isEmpty())
    }

    @Test
    fun peekCountCapsAtTwo() {
        assertEquals(0, AccountStackPolicy.peekCount(0))
        assertEquals(0, AccountStackPolicy.peekCount(1))
        assertEquals(1, AccountStackPolicy.peekCount(2))
        assertEquals(2, AccountStackPolicy.peekCount(3))
        assertEquals(2, AccountStackPolicy.peekCount(9))
    }

    @Test
    fun targetIndexCyclesForwardAndWraps() {
        assertEquals(
            1,
            AccountStackPolicy.targetIndex(three, 0, AccountStackPolicy.Direction.NEXT),
        )
        assertEquals(
            0,
            AccountStackPolicy.targetIndex(three, 2, AccountStackPolicy.Direction.NEXT),
        )
    }

    @Test
    fun targetIndexCyclesBackwardAndWraps() {
        assertEquals(
            2,
            AccountStackPolicy.targetIndex(three, 0, AccountStackPolicy.Direction.PREVIOUS),
        )
        assertEquals(
            1,
            AccountStackPolicy.targetIndex(three, 2, AccountStackPolicy.Direction.PREVIOUS),
        )
    }

    @Test
    fun targetIndexIsNullBelowTwoAccounts() {
        val one = listOf(AccountUi(4, "Only", "0xDDD"))
        assertNull(
            AccountStackPolicy.targetIndex(one, 4, AccountStackPolicy.Direction.NEXT),
        )
        assertNull(
            AccountStackPolicy.targetIndex(
                emptyList(), 0, AccountStackPolicy.Direction.PREVIOUS,
            ),
        )
    }

    @Test
    fun directionForNeedsTheThreshold() {
        val threshold = 56f
        assertEquals(
            AccountStackPolicy.Direction.NEXT,
            AccountStackPolicy.directionFor(-56f, threshold),
        )
        assertEquals(
            AccountStackPolicy.Direction.PREVIOUS,
            AccountStackPolicy.directionFor(56f, threshold),
        )
        assertNull(AccountStackPolicy.directionFor(-55f, threshold))
        assertNull(AccountStackPolicy.directionFor(55f, threshold))
        assertNull(AccountStackPolicy.directionFor(0f, threshold))
    }

    @Test
    fun swipeTargetComposesDirectionAndCycle() {
        // A full leftward swipe from the last account wraps
        // to the first; a short drag selects nothing.
        assertEquals(0, AccountStackPolicy.swipeTarget(three, 2, -100f, 56f))
        assertEquals(2, AccountStackPolicy.swipeTarget(three, 0, 100f, 56f))
        assertNull(AccountStackPolicy.swipeTarget(three, 2, 10f, 56f))
        assertNull(
            AccountStackPolicy.swipeTarget(
                listOf(AccountUi(4, "Only", "0xDDD")), 4, -100f, 56f,
            ),
        )
    }

    @Test
    fun miniStackShowsTheNextAccountsInCycleOrder() {
        assertEquals(
            listOf(1, 2),
            AccountStackPolicy.miniStack(three, 0).map { it.index },
        )
        assertEquals(
            listOf(0, 1),
            AccountStackPolicy.miniStack(three, 2).map { it.index },
        )
    }

    @Test
    fun miniStackIsEmptyForALoneAccount() {
        val one = listOf(AccountUi(4, "Only", "0xDDD"))
        assertTrue(AccountStackPolicy.miniStack(one, 4).isEmpty())
        val two = listOf(AccountUi(0, "A", "0xA"), AccountUi(1, "B", "0xB"))
        assertEquals(
            listOf(1),
            AccountStackPolicy.miniStack(two, 0).map { it.index },
        )
    }

    @Test
    fun chipMoreCountCountsOnlyUnrepresentedAccounts() {
        fun accounts(n: Int) = (0 until n).map { AccountUi(it, "A$it", "0x$it") }
        assertEquals(0, AccountStackPolicy.chipMoreCount(accounts(1), 0))
        assertEquals(0, AccountStackPolicy.chipMoreCount(accounts(2), 0))
        assertEquals(0, AccountStackPolicy.chipMoreCount(accounts(3), 0))
        assertEquals(1, AccountStackPolicy.chipMoreCount(accounts(4), 0))
        assertEquals(2, AccountStackPolicy.chipMoreCount(accounts(5), 0))
    }
}

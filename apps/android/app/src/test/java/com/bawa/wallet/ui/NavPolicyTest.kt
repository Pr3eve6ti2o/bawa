package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class NavPolicyTest {
    @Test fun `Browser is the fourth slot`() {
        assertEquals(
            listOf(NavSlot.HOME, NavSlot.SEND, NavSlot.SWAP, NavSlot.BROWSER, NavSlot.MORE),
            NavPolicy.items(),
        )
    }

    @Test fun `bar never exceeds five items`() {
        assertEquals(5, NavPolicy.items().size)
    }
}

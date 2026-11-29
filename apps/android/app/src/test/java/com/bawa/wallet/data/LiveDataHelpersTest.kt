package com.bawa.wallet.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Parsing helpers for the live repositories: no provider answers, no network. */
class LiveDataHelpersTest {

    @Test
    fun base58ToHexAllOnesIsOneZeroByte() {
        // A zero value contributes no hex digits of its own: "1" is a
        // single leading zero byte, not two.
        assertEquals("00", base58ToHex("1"))
        assertEquals("0000", base58ToHex("11"))
        assertEquals("00000001", base58ToHex("1112"))
    }

    @Test
    fun base58ToHexRejectsBadInput() {
        assertNull(base58ToHex(""))
        assertNull(base58ToHex("0")) // '0' is not in the alphabet
        assertNull(base58ToHex("l")) // 'l' is not in the alphabet
    }

    @Test
    fun base64ToHexDecodes() {
        // 32 zero bytes, base64 (TonCenter transaction-hash form).
        assertEquals("00".repeat(32), base64ToHex("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="))
        assertNull(base64ToHex("not base64!!!"))
    }
}

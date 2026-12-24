package com.bawa.wallet.ui

import com.bawa.wallet.ui.screens.InAppBrowserPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigInteger

/**
 * RETEST10H fix batch 1 (16 Dec 2026): SA-01 browser
 * userinfo/local-host phishing gate, SA-02 exact review
 * amounts, SA-03 password-change re-wrap (source pin;
 * device proof in programme ledger).
 */
class Retest10hFixesTest {

    private fun mainRoot(): File {
        val a = File("src/main")
        val b = File("app/src/main")
        return if (a.exists()) a else b
    }

    @Test
    fun browserGateRejectsUserinfoAndLocalHosts() {
        assertFalse(InAppBrowserPolicy.allowed("https://uniswap.org@evil.example/"))
        assertFalse(InAppBrowserPolicy.allowed("https://user:pass@app.uniswap.org/"))
        assertFalse(InAppBrowserPolicy.allowed("https://127.0.0.1/admin"))
        assertFalse(InAppBrowserPolicy.allowed("https://192.168.1.1/"))
        assertFalse(InAppBrowserPolicy.allowed("https://localhost./"))
        assertFalse(InAppBrowserPolicy.allowed("https://router.local/"))
        assertFalse(InAppBrowserPolicy.allowed("http://app.uniswap.org/"))
        assertFalse(InAppBrowserPolicy.allowed("https://nodot/"))
        assertTrue(InAppBrowserPolicy.allowed("https://app.uniswap.org/swap"))
        assertTrue(InAppBrowserPolicy.allowed("HTTPS://app.uniswap.org/swap"))
        assertTrue(InAppBrowserPolicy.allowed("https://aerodrome.finance:443/swap"))
        assertEquals("app.uniswap.org", InAppBrowserPolicy.hostOf("https://app.uniswap.org/swap?x=1"))
        assertEquals("evil.example", InAppBrowserPolicy.hostOf("https://uniswap.org@evil.example/"))
    }

    @Test
    fun exactAmountNeverTruncates() {
        assertEquals(
            "0.123456789 ETH",
            formatTokenAmountExact(BigInteger("123456789000000000"), 18, "ETH"),
        )
        assertEquals(
            "1,234.500000001 USDC",
            formatTokenAmountExact(BigInteger("1234500000001"), 9, "USDC"),
        )
        assertEquals("0 ETH", formatTokenAmountExact(BigInteger.ZERO, 18, "ETH"))
        assertEquals(
            "0.000000000000000001 ETH",
            formatTokenAmountExact(BigInteger.ONE, 18, "ETH"),
        )
        // List shape unchanged (6dp) for rows.
        assertEquals(
            "0.123456 ETH",
            formatTokenAmount(BigInteger("123456789000000000"), 18, "ETH"),
        )
    }

    @Test
    fun sendReviewUsesExactAmounts() {
        val send = File(
            mainRoot(),
            "java/com/bawa/wallet/ui/screens/Send.kt",
        ).readText()
        assertTrue(send.contains("formatTokenAmountExact(raw, a.decimals, a.symbol)"))
        assertTrue(send.contains("formatTokenAmountExact(s.rawAmount + feeRaw"))
    }

    @Test
    fun changePasswordRewrapsWhenPasswordOff() {
        val vm = File(
            mainRoot(),
            "java/com/bawa/wallet/ui/WalletViewModel.kt",
        ).readText()
        val start = vm.indexOf("fun changePassword(newPassword: CharArray)")
        assertTrue(start >= 0)
        val body = vm.substring(start, start + 900)
        assertTrue(body.contains("wrapPasswordForOpen(copy)"))
        assertTrue(body.contains("_passwordUnlockRequired"))
    }
}

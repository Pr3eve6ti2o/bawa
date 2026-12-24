package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test

/** DEEPENING D2: offline/online cycle. Harness toggles
 * airplane mode between the two instrument runs; prefix arg
 * is d2-offline / d2-online. Clean-error audit: no raw HTTP
 * codes, hostnames or exception names may show openly. */
@OptIn(ExperimentalTestApi::class)
class DeepenOfflineTest : RtBase() {
    private val prefix: String =
        InstrumentationRegistry.getArguments().getString("prefix") ?: "d2"

    private fun cleanErrors() {
        val bad = allTexts().filter {
            it.contains("HTTP ") || it.contains("Exception") ||
                it.contains("geckoterminal") || it.contains("dexscreener") ||
                it.contains("UnknownHost") || it.contains("SocketTimeout")
        }
        check(bad.isEmpty(), "raw errors shown openly: $bad")
    }

    @Test fun cycle() {
        Thread.sleep(3_000); ensureUnlocked()
        leg("$prefix-home") {
            tapBottomNav(rule, "Home"); Thread.sleep(8_000); ensureUnlocked()
            saveRootCapture(rule, "$prefix-home.png"); dump("$prefix-home")
            cleanErrors()
            check(has("Home") && has("Balance"), "home broken")
            "home clean texts=${allTexts().size}"
        }
        leg("$prefix-eth") {
            check(openHomeToken("ETH"), "ETH row not found")
            Thread.sleep(10_000); ensureUnlocked()
            saveRootCapture(rule, "$prefix-eth.png"); dump("$prefix-eth")
            cleanErrors()
            check(has("ETH"), "eth detail broken")
            val state = allTexts().filter {
                it.contains("didn't load") || it.contains("rough") ||
                    it.contains("Retry") || it.contains("Low $")
            }
            "eth state=$state"
        }
        back()
        leg("$prefix-browser") {
            tapBottomNav(rule, "Browser"); Thread.sleep(6_000); ensureUnlocked()
            saveRootCapture(rule, "$prefix-browser.png"); dump("$prefix-browser")
            cleanErrors()
            check(has("Browser"), "browser broken")
            "browser clean"
        }
        leg("$prefix-swap") {
            tapBottomNav(rule, "Swap"); Thread.sleep(5_000); ensureUnlocked()
            saveRootCapture(rule, "$prefix-swap.png"); dump("$prefix-swap")
            cleanErrors()
            "swap clean texts=${allTexts().size}"
        }
        finish(prefix)
    }
}

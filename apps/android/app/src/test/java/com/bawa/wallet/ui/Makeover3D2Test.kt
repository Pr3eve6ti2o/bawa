package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MAKEOVER III Step 4 D2 deepening pins (activity/connect
 * second critique): Refresh glyph weight, per-dapp disc
 * identity, terminal Tx spine de-duplication, collectible
 * placeholder shape, skeleton variance, capture-fixture
 * auto-lock workaround (test code only).
 */
class Makeover3D2Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun refreshGlyphHeavierAndDappDiscsDistinct() {
        val icons = read("ui/icons/AppIcons.kt")
        // D11: 2.0 merged heads+arcs at 24dp; 1.75 keeps
        // the heavier-than-family read without the blob.
        assertTrue(icons.contains("outlineIcon(\"RefreshOutline\", strokeWidth = 1.9f)"))
        // Makeover IV F0: family stroke 1.5 -> 1.9 (stronger weight).
        assertTrue(icons.contains("strokeWidth: Float = 1.9f"))
        val discover = read("ui/screens/Discover.kt")
        assertTrue(discover.contains("entry.host.hashCode()"))
        // Step 4 round 2: solid identity disc supersedes tint.
        assertTrue(discover.contains("DiscColors.onDisc(identity)"))
        // Chain-tint disc (every disc navy) is gone.
        assertEquals(0, Regex("DappDisc[\\s\\S]{0,600}forChain").findAll(discover).count())
    }

    @Test fun txSpinePendingOnlyAndCollectiblePlaceholder() {
        val activity = read("ui/screens/Activity.kt")
        assertTrue(activity.contains("if (item.pending) {\n            TxLifecycleSpine"))
        val collectibles = read("ui/screens/Collectibles.kt")
        assertTrue(
            collectibles.contains(
                "aspectRatio(if (mediaState in setOf(NftMediaState.REMOTE, NftMediaState.DATA_IMAGE)) 1f else 16f / 10f)",
            ),
        )
        val skeleton = read("ui/screens/Skeleton.kt")
        assertTrue(skeleton.contains("repeat(count) { i ->"))
    }

    @Test fun captureFixtureAutoLock() {
        val rel = "src/androidTest/java/com/bawa/wallet/ui/" +
            "Makeover3BeforeCaptureTest.kt"
        val text = listOf(File(rel), File("app/$rel"))
            .first { it.exists() }.readText()
        assertTrue(text.contains("AutoLock.PREF_KEY_MINUTES, 30"))
        // Shipped default stays 1 minute — fixture only.
        val autoLock = read("vault/AutoLock.kt")
        assertTrue(autoLock.contains("const val DEFAULT_MINUTES = 1"))
        // RETEST10H R-07: the five empty-state webps had zero
        // references and were removed as dead resources; the
        // alpha assertion that pinned one of them went with it.
    }
}

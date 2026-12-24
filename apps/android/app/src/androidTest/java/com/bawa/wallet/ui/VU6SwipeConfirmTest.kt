package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.ui.screens.NftDetailContent
import com.bawa.wallet.ui.screens.SwipeToConfirm
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger

/**
 * VU6 evidence: the swipe-to-confirm track (Bawa's
 * override, 4 Dec 2026). The contract under test:
 *
 *  - an ARMED track executes its action exactly once on a
 *    full (>= 90%) drag, and latches until it is disarmed and
 *    re-armed (the production busy cycle);
 *  - a partial drag executes nothing and the track stays
 *    usable;
 *  - a DISARMED track is inert — the drag does nothing, the
 *    grab haptic never fires — and announces "Locked" to
 *    accessibility services, "Ready to swipe" when armed;
 *  - the NFT transfer swipe is locked in exactly the state
 *    where the Send NFT button is disabled (no Ready
 *    preflight). The Ready-preflight swipe execution rides
 *    the same harness-proven component path and is on the VM
 *    checklist in branches/VU6-swipe-to-confirm.md.
 */
class VU6SwipeConfirmTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun stateDescription(tag: String): String? =
        rule.onNodeWithTag(tag).fetchSemanticsNode()
            .config[SemanticsProperties.StateDescription]

    /**
     * Drags the thumb of the track [trackTag] across
     * [fraction] of its travel in stepped moves, mirroring a
     * real finger. Fraction > 1 overshoots (the offset clamps
     * at the end of the track, like a thumb hitting the edge).
     */
    private fun dragThumb(trackTag: String, thumbTag: String, fraction: Float, scroll: Boolean = false) {
        if (scroll) {
            rule.onNodeWithTag(trackTag).performScrollTo()
            rule.waitForIdle()
        }
        val track = rule.onNodeWithTag(trackTag).fetchSemanticsNode().boundsInRoot
        val thumbNode = rule.onNodeWithTag(thumbTag)
        val thumb = thumbNode.fetchSemanticsNode().boundsInRoot
        val travel = (track.width - thumb.width) * fraction
        thumbNode.performTouchInput {
            down(Offset(thumb.width / 2f, thumb.height / 2f))
            val steps = 6
            repeat(steps) { moveBy(Offset(travel / steps, 0f)) }
            up()
        }
        rule.waitForIdle()
    }

    private fun harness(
        armedState: androidx.compose.runtime.MutableState<Boolean>,
        confirms: AtomicInteger,
        grabs: AtomicInteger,
    ) {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 160.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        SwipeToConfirm(
                            label = "Swipe to send 0.25 ETH",
                            armed = armedState.value,
                            onDragStart = { grabs.incrementAndGet() },
                            onConfirm = { confirms.incrementAndGet() },
                            testTagPrefix = "harness-swipe",
                        )
                    }
                }
            }
        }
    }

    @Test
    fun armedFullSwipeExecutesOnceAndLatches() {
        val confirms = AtomicInteger(0)
        val grabs = AtomicInteger(0)
        harness(mutableStateOf(true), confirms, grabs)
        rule.onNodeWithTag("harness-swipe").assertIsDisplayed()
        assertEquals("Ready to swipe", stateDescription("harness-swipe"))
        dragThumb("harness-swipe", "harness-swipe-thumb", 1.15f)
        assertEquals(1, confirms.get())
        assertEquals(1, grabs.get())
        save("vu6-swipe-harness.png")
        // The latch: without a disarm/re-arm cycle a second
        // full drag cannot fire the action again.
        dragThumb("harness-swipe", "harness-swipe-thumb", 1.15f)
        assertEquals(1, confirms.get())
    }

    @Test
    fun partialSwipeSpringsBackAndStaysUsable() {
        val confirms = AtomicInteger(0)
        val grabs = AtomicInteger(0)
        harness(mutableStateOf(true), confirms, grabs)
        // 40% of travel: a brush, not a confirmation.
        dragThumb("harness-swipe", "harness-swipe-thumb", 0.4f)
        assertEquals(0, confirms.get())
        // The track is unharmed: a full swipe still executes.
        dragThumb("harness-swipe", "harness-swipe-thumb", 1.15f)
        assertEquals(1, confirms.get())
    }

    @Test
    fun disarmedSwipeIsInertAndAnnouncesLocked() {
        val confirms = AtomicInteger(0)
        val grabs = AtomicInteger(0)
        harness(mutableStateOf(false), confirms, grabs)
        rule.onNodeWithTag("harness-swipe").assertIsDisplayed()
        assertEquals("Locked", stateDescription("harness-swipe"))
        dragThumb("harness-swipe", "harness-swipe-thumb", 1.15f)
        assertEquals(0, confirms.get())
        // Not even the grab haptic: a locked track has no
        // gesture detector attached at all.
        assertEquals(0, grabs.get())
    }

    @Test
    fun rearmAfterDisarmCycleAllowsAnotherSwipe() {
        val confirms = AtomicInteger(0)
        val grabs = AtomicInteger(0)
        val armedState = mutableStateOf(true)
        harness(armedState, confirms, grabs)
        dragThumb("harness-swipe", "harness-swipe-thumb", 1.15f)
        assertEquals(1, confirms.get())
        // The production cycle: execution disarms (busy), then
        // the review re-arms — the latch clears and the thumb
        // is home for the next deliberate swipe.
        armedState.value = false
        rule.waitForIdle()
        armedState.value = true
        rule.waitForIdle()
        dragThumb("harness-swipe", "harness-swipe-thumb", 1.15f)
        assertEquals(2, confirms.get())
    }

    @Test
    fun nftSwipeLockedBeforePreflightReady() {
        val transfers = AtomicInteger(0)
        val item = NftItem(
            chainId = 1,
            contract = "0x1111111111111111111111111111111111111111",
            tokenId = "7",
            name = "Seal #7",
            imageUrl = null,
            collectionName = "Harbour Seals",
            collectionSymbol = "SEAL",
            tokenType = "ERC-721",
            description = null,
            attributes = emptyList(),
        )
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    NftDetailContent(
                        item = item,
                        chain = Chain.ETHEREUM,
                        transferState = WalletViewModel.NftTransferState.Idle,
                        onTransfer = { _, _ -> transfers.incrementAndGet() },
                        onBack = {},
                        ownerAddress = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
                    )
                }
            }
        }
        // Same state, same verdict: the button is disabled
        // (no Ready preflight) and the swipe is locked.
        rule.onNodeWithTag("nft-transfer-confirm").performScrollTo().assertIsNotEnabled()
        rule.onNodeWithTag("nft-swipe-confirm").performScrollTo().assertIsDisplayed()
        assertEquals("Locked", stateDescription("nft-swipe-confirm"))
        dragThumb("nft-swipe-confirm", "nft-swipe-confirm-thumb", 1.15f, scroll = true)
        assertEquals(0, transfers.get())
        save("vu6-nft-swipe-locked.png")
    }
}

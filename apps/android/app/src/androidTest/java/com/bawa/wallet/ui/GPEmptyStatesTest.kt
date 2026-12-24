package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.ChainFeedSection
import com.bawa.wallet.history.ChainLoadStatus
import com.bawa.wallet.positions.PositionsSnapshot
import com.bawa.wallet.positions.ProtocolOutcome
import com.bawa.wallet.ui.screens.ActivityFeedContent
import com.bawa.wallet.ui.screens.ApprovalsContent
import com.bawa.wallet.ui.screens.PositionsContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * GP-A verification (gap pass GP-3, §3.23): the three owl
 * scenes that rendered art + line and no action now carry
 * their one resolving button on the existing callbacks —
 * Activity empty → Receive, Positions empty → Refresh (the
 * host's onRetry), Approvals all-clear → Rescan. Harness
 * level: each button exists in its scene and fires the real
 * callback handed to the content; the Approvals
 * PARTIAL_EMPTY state must NOT grow the all-clear action.
 */
class GPEmptyStatesTest {
    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    @Test
    fun activityEmptyShowsReceiveAndFires() {
        var receives = 0
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = androidx.compose.ui.Modifier.size(360.dp, 780.dp)) {
                    ActivityFeedContent(
                        sections = listOf(
                            ChainFeedSection(Chain.BASE, ChainLoadStatus.LOADED, emptyList()),
                        ),
                        prices = emptyMap(),
                        notes = emptyMap(),
                        onOpen = {},
                        onBack = {},
                        onReceive = { receives++ },
                    )
                }
            }
        }
        rule.onNodeWithTag("activity-empty-receive").assertExists()
        save("gp-activity-empty.png")
        rule.onNodeWithTag("activity-empty-receive").performClick()
        assertEquals(1, receives)
    }

    @Test
    fun positionsEmptyShowsRefreshAndFires() {
        var retries = 0
        val snapshot = PositionsSnapshot(
            blockNumber = 21_000_000,
            readAtMillis = System.currentTimeMillis(),
            aave = ProtocolOutcome.Empty,
            lido = ProtocolOutcome.Empty,
            uniswap = ProtocolOutcome.Empty,
            trackedWrappers = emptyList(),
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = androidx.compose.ui.Modifier.size(360.dp, 1200.dp)) {
                    PositionsContent(
                        snapshot = snapshot,
                        loading = false,
                        hideBalances = false,
                        fiatDisplay = FiatDisplay.USD_ONLY,
                        onBack = {},
                        onRetry = { retries++ },
                    )
                }
            }
        }
        rule.onNodeWithTag("positions-empty-refresh").assertExists()
        save("gp-positions-empty.png")
        rule.onNodeWithTag("positions-empty-refresh").performClick()
        assertEquals(1, retries)
    }

    @Test
    fun approvalsAllClearShowsRescanAndFires() {
        var rescans = 0
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = androidx.compose.ui.Modifier.size(360.dp, 780.dp)) {
                    ApprovalsContent(
                        chain = Chain.BASE,
                        entries = emptyList(),
                        failedTokens = emptyList(),
                        scanning = false,
                        confirming = null,
                        busy = false,
                        message = null,
                        onChain = {},
                        onAskRevoke = {},
                        onCancelRevoke = {},
                        onConfirmRevoke = {},
                        onRescan = { rescans++ },
                        onBack = {},
                    )
                }
            }
        }
        rule.onNodeWithTag("approvals-empty-rescan").assertExists()
        save("gp-approvals-allclear.png")
        rule.onNodeWithTag("approvals-empty-rescan").performClick()
        assertEquals(1, rescans)
    }

    @Test
    fun approvalsPartialEmptyHasNoAllClearRescan() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = androidx.compose.ui.Modifier.size(360.dp, 780.dp)) {
                    ApprovalsContent(
                        chain = Chain.BASE,
                        entries = emptyList(),
                        failedTokens = listOf("DAI"),
                        scanning = false,
                        confirming = null,
                        busy = false,
                        message = null,
                        onChain = {},
                        onAskRevoke = {},
                        onCancelRevoke = {},
                        onConfirmRevoke = {},
                        onRescan = {},
                        onBack = {},
                    )
                }
            }
        }
        rule.onNodeWithTag("approvals-empty-rescan").assertDoesNotExist()
    }
}

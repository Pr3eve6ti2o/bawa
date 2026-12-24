package com.bawa.wallet.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.bawa.wallet.approvals.ApprovalEntry
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.nft.NftAttribute
import com.bawa.wallet.nft.NftCollection
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.positions.AaveAssetRow
import com.bawa.wallet.positions.AavePosition
import com.bawa.wallet.positions.LidoPosition
import com.bawa.wallet.positions.PositionsSnapshot
import com.bawa.wallet.positions.ProtocolOutcome
import com.bawa.wallet.positions.UniPosition
import com.bawa.wallet.positions.UniPositions
import com.bawa.wallet.ui.screens.ActivityDetailContent
import com.bawa.wallet.ui.screens.ApprovalsContent
import com.bawa.wallet.ui.screens.CollectiblesSegmentContent
import com.bawa.wallet.ui.screens.NftDetailContent
import com.bawa.wallet.ui.screens.PositionsContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger
import java.time.LocalDate
import java.time.ZoneId

/**
 * MAKEOVER III B3 activity/assets captures (test code only).
 * Real-app tour: Collectibles segment, Activity, Positions,
 * Approvals, Defense (frozen screen, surroundings only) —
 * light, then dark Activity + Approvals. Prefix from
 * instrumentation arg "b3prefix" (after-b3-loop1 / after-b3).
 * Run after pm clear; public test mnemonic only.
 * FLAG_SECURE-safe via captureToImage.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3B3CaptureTest : Makeover3CaptureBase() {

    private fun prefix(): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("b3prefix") ?: "after-b3"

    private fun hasTagNow(tag: String): Boolean =
        runCatching {
            rule.onAllNodes(
                androidx.compose.ui.test.hasTestTag(tag),
            ).fetchSemanticsNodes().isNotEmpty()
        }.getOrDefault(false)

    private fun backChevron() {
        // Activity's back names its destination ("Portfolio");
        // the other B3 overlays use the kit's "Back".
        val desc = listOf("Back", "Portfolio").firstOrNull {
            rule.onAllNodes(
                androidx.compose.ui.test.hasContentDescription(it),
            ).fetchSemanticsNodes().isNotEmpty()
        }
        if (desc != null) {
            rule.onNodeWithContentDescription(desc).performClick()
        } else {
            backKey()
        }
        Thread.sleep(1_500)
    }

    @Test
    fun captureActivityAssets() {
        val p = prefix()
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        Thread.sleep(3_000)

        // §17 Collectibles segment (live state, whatever it is).
        clickText("Collectibles")
        Thread.sleep(15_000)
        save("$p-collectibles.png"); log("OK $p-collectibles")
        clickText("Assets")
        Thread.sleep(1_500)

        // §15 Activity feed.
        openActivity()
        Thread.sleep(15_000)
        save("$p-activity.png"); log("OK $p-activity")
        backChevron()

        // §19 Positions.
        clickTag("positions-open")
        Thread.sleep(8_000)
        unlockIfNeeded()
        if (!hasTextNow("Cosmos staking") && hasTagNow("positions-open")) {
            clickTag("positions-open")
            Thread.sleep(8_000)
        }
        save("$p-positions.png"); log("OK $p-positions")
        backChevron()

        // §20 Approvals via More (current IA).
        recover()
        openMoreRow("more-approvals")
        Thread.sleep(12_000)
        unlockIfNeeded()
        save("$p-approvals.png"); log("OK $p-approvals")
        backChevron()

        // §20 Defense report (frozen) via Security.
        runCatching {
            clickTag("settings-hub-security")
            Thread.sleep(1_500)
            repeat(3) {
                if (!hasTextNow("Safety report")) {
                    rule.onRoot().performTouchInput { swipeUp() }
                    Thread.sleep(700)
                }
            }
            clickText("Safety report")
            Thread.sleep(2_500)
            save("$p-defense.png"); log("OK $p-defense")
            clickText("Back")
        }.onFailure { log("FAIL defense: $it") }
        Thread.sleep(1_000)

        // Dark: Activity + Approvals (cheap via Appearance).
        runCatching {
            clickText("Settings")
            Thread.sleep(1_000)
            clickTag("settings-hub-appearance")
            clickText("Dark")
            back()
            clickText("Portfolio")
            Thread.sleep(2_000)
            openActivity()
            Thread.sleep(4_000)
            save("$p-activity-dark.png"); log("OK $p-activity-dark")
            backChevron()
            openMoreRow("more-approvals")
            Thread.sleep(6_000)
            unlockIfNeeded()
            if (!hasTextNow("Token approvals")) {
                openMoreRow("more-approvals"); Thread.sleep(6_000)
            }
            save("$p-approvals-dark.png"); log("OK $p-approvals-dark")
        }.onFailure { log("FAIL dark: $it") }
        log("DONE b3")
    }
}

/**
 * B3 harness captures at phone size for states live data may
 * not reach on the test account: Tx detail (§16), collectible
 * grid + detail/transfer (§17/§18), approvals entries incl.
 * UNLIMITED (§20), populated Positions (§19). Fixture data is
 * public/example only — no real holdings claimed.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3B3HarnessCaptureTest {
    @get:Rule
    val rule = createComposeRule()

    private fun prefix(): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("b3prefix") ?: "after-b3"

    private fun phone(content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(412.dp, 915.dp)) { content() }
            }
        }
    }

    @Test
    fun captureTxDetail() {
        val entry = FeedEntry(
            HistoryItem(
                chainId = 8453,
                hash = "0x" + "bb".repeat(32),
                timestampMillis = LocalDate.now().atTime(9, 0)
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                direction = Direction.OUT,
                counterparty = "0x1234567890abcdef1234567890abcdef12345678",
                valueRaw = "500000000000000000",
                feeWei = "120000000000000",
                status = "ok",
                method = null,
                isTokenTransfer = false,
                tokenContract = null,
                tokenSymbol = null,
                tokenDecimals = null,
                pending = false,
            ),
            Chain.BASE,
            BigDecimal("1500"),
        )
        phone {
            ActivityDetailContent(
                entry = entry,
                note = null,
                onSave = { _, _ -> },
                onBack = {},
            )
        }
        Thread.sleep(1_500)
        saveRootCapture(rule, "${prefix()}-tx-detail.png")
        rule.onNodeWithTag("activity-details").performScrollTo().performClick()
        Thread.sleep(1_000)
        saveRootCapture(rule, "${prefix()}-tx-detail-open.png")
    }

    private fun nft(id: String) = NftItem(
        chainId = 1,
        contract = "0x1111111111111111111111111111111111111111",
        tokenId = id,
        name = "Seal #$id",
        imageUrl = null,
        collectionName = "Harbour Seals",
        collectionSymbol = "SEAL",
        tokenType = "ERC-721",
        description = "A harbour seal, example fixture.",
        attributes = listOf(
            NftAttribute("Background", "Harbour"),
            NftAttribute("Mood", "Calm"),
            NftAttribute("Scarf", "Indigo"),
        ),
    )

    @Test
    fun captureCollectiblesGridAndDetail() {
        phone {
            CollectiblesSegmentContent(
                sections = listOf(
                    Chain.ETHEREUM to WalletViewModel.NftUiState(
                        chainId = 1,
                        collections = NftService.group(
                            listOf(nft("7"), nft("8"), nft("9"), nft("10")),
                        ),
                    ),
                ),
                query = "",
                onQuery = {},
                onOpenItem = { _, _ -> },
            )
        }
        Thread.sleep(1_500)
        saveRootCapture(rule, "${prefix()}-collectibles-grid.png")
    }

    @Test
    fun captureCollectibleDetail() {
        phone {
            NftDetailContent(
                item = nft("7"),
                chain = Chain.ETHEREUM,
                transferState = WalletViewModel.NftTransferState.Idle,
                onTransfer = { _, _ -> },
                onBack = {},
                ownerAddress = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
            )
        }
        Thread.sleep(1_500)
        saveRootCapture(rule, "${prefix()}-collectible-detail.png")
        rule.onNodeWithText("Send this collectible").performScrollTo()
        Thread.sleep(1_000)
        saveRootCapture(rule, "${prefix()}-collectible-transfer.png")
    }

    @Test
    fun captureApprovalsEntries() {
        val unlimited = ApprovalEntry(
            chainId = 1,
            tokenContract = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
            tokenName = "USD Coin",
            tokenSymbol = "USDC",
            tokenDecimals = 6,
            spender = "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE",
            spenderLabel = "LI.FI Diamond",
            allowance = BigInteger("115792089237316195423570985008687907853269984665640564039457584007913129639935"),
            unlimited = true,
        )
        val capped = ApprovalEntry(
            chainId = 1,
            tokenContract = "0x6B175474E89094C44Da98b954EedeAC495271d0F",
            tokenName = "Dai Stablecoin",
            tokenSymbol = "DAI",
            tokenDecimals = 18,
            spender = "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45",
            spenderLabel = null,
            allowance = BigInteger("250000000000000000000"),
            unlimited = false,
        )
        phone {
            ApprovalsContent(
                chain = Chain.ETHEREUM,
                entries = listOf(unlimited, capped),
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
        Thread.sleep(1_500)
        saveRootCapture(rule, "${prefix()}-approvals-entries.png")
    }

    @Test
    fun capturePositionsFull() {
        val snapshot = PositionsSnapshot(
            blockNumber = 21_000_000,
            readAtMillis = System.currentTimeMillis(),
            aave = ProtocolOutcome.Ok(
                AavePosition(
                    collateralUsd = BigDecimal("5000"),
                    debtUsd = BigDecimal("1000"),
                    healthFactorRaw = BigInteger("1830000000000000000"),
                    hasDebt = true,
                    assets = listOf(
                        AaveAssetRow(
                            contract = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
                            symbol = "USDC",
                            name = "USD Coin",
                            decimals = 6,
                            suppliedRaw = BigInteger("5000000000"),
                            borrowedRaw = BigInteger.ZERO,
                            suppliedUsd = BigDecimal("5000"),
                            borrowedUsd = null,
                            supplyRateRay = BigInteger("32100000000000000000000000"),
                            borrowRateRay = BigInteger("50200000000000000000000000"),
                            collateral = true,
                        ),
                    ),
                    assetsKnown = true,
                    claimable = emptyList(),
                    claimAssets = emptyList(),
                ),
            ),
            lido = ProtocolOutcome.Ok(
                LidoPosition(
                    stEthRaw = BigInteger("2500000000000000000"),
                    wstEthRaw = BigInteger.ZERO,
                    stEthPerWstEthRaw = null,
                    stEthUsd = BigDecimal("7500"),
                    wstEthUsd = null,
                ),
            ),
            uniswap = ProtocolOutcome.Ok(
                UniPositions(
                    positions = listOf(
                        UniPosition(
                            tokenId = BigInteger.valueOf(42),
                            token0Contract = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
                            token1Contract = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
                            token0Symbol = "WETH",
                            token1Symbol = "USDC",
                            feeText = "0.3%",
                            hasLiquidity = true,
                            amount0Units = BigDecimal("0.05"),
                            amount1Units = BigDecimal("150"),
                            inRange = true,
                            owed0Units = BigDecimal.ZERO,
                            owed1Units = BigDecimal.ZERO,
                            usdValue = BigDecimal("250"),
                            unpriced = false,
                        ),
                    ),
                    truncated = false,
                ),
            ),
            trackedWrappers = emptyList(),
        )
        phone {
            PositionsContent(
                snapshot = snapshot,
                loading = false,
                hideBalances = false,
                fiatDisplay = FiatDisplay.USD_ONLY,
                onBack = {},
                onRetry = {},
            )
        }
        Thread.sleep(1_500)
        saveRootCapture(rule, "${prefix()}-positions-full.png")
    }
}

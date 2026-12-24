package com.bawa.wallet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.bawa.wallet.approvals.ApprovalEntry
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.ChainFeedSection
import com.bawa.wallet.history.ChainLoadStatus
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.history.PriceKey
import com.bawa.wallet.nft.NftAttribute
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
import com.bawa.wallet.ui.screens.ActivityFeedContent
import com.bawa.wallet.ui.screens.ApprovalsContent
import com.bawa.wallet.ui.screens.CollectiblesSegmentContent
import com.bawa.wallet.ui.screens.NftDetailContent
import com.bawa.wallet.ui.screens.PositionsContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger
import java.time.LocalDate
import java.time.ZoneId

/**
 * MAKEOVER IV B3 activity/assets captures (test code only).
 * Real-app tour: Collectibles segment, Activity, Positions,
 * Approvals, Defense (frozen, surroundings only) — light,
 * then dark via Appearance. Prefix arg (before-b3 /
 * after-b3-loop1 / after-b3). Run after pm clear; public
 * test mnemonic only. FLAG_SECURE-safe via captureToImage.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover4B3CaptureTest : Makeover3CaptureBase() {

    private fun prefix(): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("prefix") ?: "after-b3"

    private fun backChevron() {
        val desc = listOf("Back", "Portfolio").firstOrNull {
            rule.onAllNodes(
                androidx.compose.ui.test.hasContentDescription(it),
            ).fetchSemanticsNodes().isNotEmpty()
        }
        if (desc != null) {
            rule.onNodeWithContentDescription(desc).performClick()
            Thread.sleep(1_500)
        } else {
            backKey()
        }
    }

    private fun unlockB3() {
        if (hasTextNow("Welcome back")) {
            rule.onNode(androidx.compose.ui.test.hasSetTextAction())
                .performTextInput(password)
            clickText("Unlock")
            rule.waitUntilExactlyOneExists(hasText("Portfolio"), 30_000)
            Thread.sleep(1_500)
        }
    }

    private fun tour(suffix: String) {
        val p = prefix()
        unlockB3()
        clickText("Portfolio")
        Thread.sleep(3_000)

        section("collectibles$suffix") {
            clickText("Collectibles")
            Thread.sleep(25_000)
            save("$p-collectibles$suffix.png")
            log("OK $p-collectibles$suffix")
            clickText("Assets")
            Thread.sleep(1_500)
        }
        section("activity$suffix") {
            openActivity()
            Thread.sleep(25_000)
            save("$p-activity$suffix.png")
            log("OK $p-activity$suffix")
            backChevron()
        }
        section("positions$suffix") {
            clickTag("positions-open")
            Thread.sleep(20_000)
            unlockB3()
            save("$p-positions$suffix.png")
            log("OK $p-positions$suffix")
            backChevron()
        }
        section("approvals$suffix") {
            openMoreRow("more-approvals")
            Thread.sleep(25_000)
            unlockB3()
            save("$p-approvals$suffix.png")
            log("OK $p-approvals$suffix")
            backChevron()
        }
        section("defense$suffix") {
            clickText("Settings")
            Thread.sleep(1_500)
            clickTag("settings-hub-security")
            Thread.sleep(1_500)
            repeat(4) {
                if (!hasTextNow("Safety report")) {
                    rule.onRoot().performTouchInput { swipeUp() }
                    Thread.sleep(700)
                }
            }
            clickText("Safety report")
            Thread.sleep(2_500)
            save("$p-defense$suffix.png")
            log("OK $p-defense$suffix")
            clickText("Back")
        }
    }

    @Test
    fun captureActivityAssetsLightAndDark() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        // Own import (historical: base importWallet once
        // waited on the retired "Total · USD" caption the
        // B1 hero replaced; batch R moved it to the
        // hero-total sentinel — this own-import drive is
        // kept as-is).
        runCatching {
            val ctx = androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().targetContext
            ctx.getSharedPreferences(
                com.bawa.wallet.SettingsPrefs.NAME,
                android.content.Context.MODE_PRIVATE,
            ).edit().putInt(
                com.bawa.wallet.vault.AutoLock.PREF_KEY_MINUTES, 30,
            ).commit()
        }
        clickText("Import recovery phrase")
        rule.waitUntilExactlyOneExists(
            androidx.compose.ui.test.hasSetTextAction(), 10_000,
        )
        rule.onNode(androidx.compose.ui.test.hasSetTextAction())
            .performTextInput(mnemonic)
        clickText("Continue")
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val inputs = rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())
        inputs[0].performTextInput(password)
        inputs[1].performTextInput(password)
        clickText("Create wallet")
        rule.waitUntilExactlyOneExists(
            androidx.compose.ui.test.hasTestTag("ready-skip"), 15_000,
        )
        clickTag("ready-skip")
        rule.waitUntilExactlyOneExists(hasText("Portfolio"), 30_000)
        Thread.sleep(5_000)
        tour("")
        openSettingsHub()
        clickTag("settings-hub-appearance")
        clickText("Dark")
        back()
        tour("-dark")
        log("DONE ${prefix()}")
    }
}

/**
 * B3 harness captures at phone size for populated and
 * empty/loading/error/partial states live data may not
 * reach on the test account (§15–§20). Fixture data is
 * public/example only — no real holdings claimed; artwork
 * URLs are seeded placeholder photos for the grid proof.
 * Suffix arg "" or "-dark" selects the theme.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover4B3HarnessCaptureTest {
    @get:Rule
    val rule = createComposeRule()

    private fun arg(name: String, fallback: String): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString(name) ?: fallback

    private fun at(dayOffset: Long, hour: Int): Long =
        LocalDate.now().minusDays(dayOffset).atTime(hour, 5)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun item(
        chainId: Long = 8453,
        hashSeed: String,
        dayOffset: Long = 0,
        hour: Int = 9,
        direction: Direction = Direction.OUT,
        valueRaw: String = "500000000000000000",
        status: String = "ok",
        pending: Boolean = false,
        tokenSymbol: String? = null,
    ) = HistoryItem(
        chainId = chainId,
        hash = "0x" + hashSeed.repeat(32),
        timestampMillis = at(dayOffset, hour),
        direction = direction,
        counterparty = "0x1234567890abcdef1234567890abcdef12345678",
        valueRaw = valueRaw,
        feeWei = "120000000000000",
        status = status,
        method = null,
        isTokenTransfer = tokenSymbol != null,
        tokenContract = if (tokenSymbol != null) {
            "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
        } else {
            null
        },
        tokenSymbol = tokenSymbol,
        tokenDecimals = if (tokenSymbol != null) 6 else null,
        pending = pending,
    )

    // Fixture artwork files (test-only abstract art): the
    // grid proof needs artwork that loads deterministically;
    // remote placeholder photos load in detail but not in
    // parallel grid tiles on this emulator.
    private fun artFile(id: String): String {
        val ctx = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext
        val dir = ctx.getExternalFilesDir(null)!!.apply { mkdirs() }
        val file = java.io.File(dir, "b3-art-$id.png")
        if (!file.exists()) {
            val bmp = android.graphics.Bitmap.createBitmap(
                480, 480, android.graphics.Bitmap.Config.ARGB_8888,
            )
            val canvas = android.graphics.Canvas(bmp)
            val seed = id.toIntOrNull() ?: 7
            val hues = listOf(
                intArrayOf(0xFF4F46E5.toInt(), 0xFF7C3AED.toInt()),
                intArrayOf(0xFF0E7490.toInt(), 0xFF5C8678.toInt()),
                intArrayOf(0xFFB45309.toInt(), 0xFFDC2626.toInt()),
                intArrayOf(0xFF1D4ED8.toInt(), 0xFF0E7490.toInt()),
            )
            val pair = hues[seed % hues.size]
            val paint = android.graphics.Paint()
            paint.shader = android.graphics.LinearGradient(
                0f, 0f, 480f, 480f, pair[0], pair[1],
                android.graphics.Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, 480f, 480f, paint)
            paint.shader = null
            paint.color = android.graphics.Color.argb(102,255,255,255)
            canvas.drawCircle(150f + seed * 20f, 170f, 110f, paint)
            paint.color = android.graphics.Color.argb(68,0,0,0)
            canvas.drawCircle(350f, 360f, 140f, paint)
            paint.color = android.graphics.Color.argb(136,255,255,255)
            canvas.drawCircle(330f, 130f, 55f, paint)
            java.io.FileOutputStream(file).use {
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        return "file://" + file.absolutePath
    }

    private fun nft(id: String, image: Boolean = true) = NftItem(
        chainId = 1,
        contract = "0x1111111111111111111111111111111111111111",
        tokenId = id,
        name = "Harbour Seal #$id",
        imageUrl = if (image) artFile(id) else null,
        collectionName = "Harbour Seals",
        collectionSymbol = "SEAL",
        tokenType = "ERC-721",
        description = "A harbour seal, example fixture.",
        attributes = listOf(
            NftAttribute("Background", "Harbour"),
            NftAttribute("Mood", "Calm"),
            NftAttribute("Scarf", "Indigo"),
            NftAttribute("Eyes", "Bright"),
        ),
    )

    private fun approvalsEntries() = listOf(
        ApprovalEntry(
            chainId = 1,
            tokenContract = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
            tokenName = "USD Coin",
            tokenSymbol = "USDC",
            tokenDecimals = 6,
            spender = "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE",
            spenderLabel = "LI.FI Diamond",
            allowance = BigInteger(
                "115792089237316195423570985008687907853269984665640564039457584007913129639935",
            ),
            unlimited = true,
        ),
        ApprovalEntry(
            chainId = 1,
            tokenContract = "0x6B175474E89094C44Da98b954EedeAC495271d0F",
            tokenName = "Dai Stablecoin",
            tokenSymbol = "DAI",
            tokenDecimals = 18,
            spender = "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45",
            spenderLabel = null,
            allowance = BigInteger("250000000000000000000"),
            unlimited = false,
        ),
    )

    private fun positionsSnapshot() = PositionsSnapshot(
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

    @Test
    fun captureHarnessStates() {
        val prefix = arg("prefix", "after-b3")
        val suffix = arg("suffix", "").let { if (it == "light") "" else it }
        var state by mutableStateOf("activity-populated")
        val prices = mapOf(
            PriceKey(8453, "native") to BigDecimal("3000"),
            PriceKey(1, "native") to BigDecimal("3000"),
        )
        rule.setContent {
            BawaWalletTheme(darkTheme = suffix == "-dark") {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(modifier = Modifier.padding(Spacing.lg)) {
                        when (state) {
                            "activity-populated" -> ActivityFeedContent(
                                sections = listOf(
                                    ChainFeedSection(
                                        Chain.BASE, ChainLoadStatus.LOADED,
                                        listOf(
                                            item(
                                                hashSeed = "aa", hour = 11,
                                                direction = Direction.IN,
                                                valueRaw = "250000000000000000",
                                            ),
                                            item(hashSeed = "bb", hour = 9),
                                            item(
                                                hashSeed = "cc", dayOffset = 1,
                                                valueRaw = "120000000",
                                                tokenSymbol = "USDC",
                                            ),
                                            item(
                                                hashSeed = "dd", dayOffset = 1, hour = 8,
                                                status = "error",
                                                valueRaw = "100000000000000000",
                                            ),
                                            item(
                                                hashSeed = "ee", dayOffset = 1, hour = 7,
                                                valueRaw = "0",
                                                direction = Direction.IN,
                                            ),
                                            item(
                                                hashSeed = "ff", dayOffset = 1, hour = 6,
                                                valueRaw = "0",
                                                direction = Direction.IN,
                                            ),
                                        ),
                                    ),
                                    ChainFeedSection(
                                        Chain.ETHEREUM, ChainLoadStatus.LOADED,
                                        listOf(
                                            item(
                                                chainId = 1, hashSeed = "ab",
                                                pending = true,
                                                valueRaw = "100000000000000000",
                                            ),
                                        ),
                                    ),
                                ),
                                prices = prices,
                                notes = emptyMap(),
                                onOpen = {},
                                onBack = {},
                            )
                            "activity-empty" -> ActivityFeedContent(
                                sections = listOf(
                                    ChainFeedSection(Chain.BASE, ChainLoadStatus.LOADED),
                                    ChainFeedSection(Chain.ETHEREUM, ChainLoadStatus.LOADED),
                                ),
                                prices = prices,
                                notes = emptyMap(),
                                onOpen = {},
                                onBack = {},
                            )
                            "activity-partial" -> ActivityFeedContent(
                                sections = listOf(
                                    ChainFeedSection(Chain.BASE, ChainLoadStatus.LOADED),
                                    ChainFeedSection(Chain.ETHEREUM, ChainLoadStatus.FAILED),
                                ),
                                prices = prices,
                                notes = emptyMap(),
                                onOpen = {},
                                onBack = {},
                            )
                            "activity-loading" -> ActivityFeedContent(
                                sections = listOf(
                                    ChainFeedSection(Chain.BASE, ChainLoadStatus.LOADING),
                                ),
                                prices = prices,
                                notes = emptyMap(),
                                onOpen = {},
                                onBack = {},
                            )
                            "tx-detail", "tx-detail-open" -> ActivityDetailContent(
                                entry = FeedEntry(
                                    item(hashSeed = "bb"),
                                    Chain.BASE,
                                    BigDecimal("1500"),
                                ),
                                note = null,
                                onSave = { _, _ -> },
                                onBack = {},
                            )
                            "tx-pending" -> ActivityDetailContent(
                                entry = FeedEntry(
                                    item(
                                        chainId = 1, hashSeed = "ab",
                                        pending = true,
                                        valueRaw = "100000000000000000",
                                    ),
                                    Chain.ETHEREUM,
                                    BigDecimal("300"),
                                ),
                                note = null,
                                onSave = { _, _ -> },
                                onBack = {},
                            )
                            "collectibles-grid" -> CollectiblesSegmentContent(
                                sections = listOf(
                                    Chain.ETHEREUM to WalletViewModel.NftUiState(
                                        chainId = 1,
                                        collections = NftService.group(
                                            listOf(
                                                nft("7"), nft("8"), nft("9"),
                                                nft("10"), nft("11", image = false),
                                            ),
                                        ),
                                    ),
                                    Chain.BASE to WalletViewModel.NftUiState(chainId = 8453),
                                ),
                                query = "",
                                onQuery = {},
                                onOpenItem = { _, _ -> },
                            )
                            "collectibles-empty" -> CollectiblesSegmentContent(
                                sections = listOf(
                                    Chain.ETHEREUM to WalletViewModel.NftUiState(chainId = 1),
                                    Chain.BASE to WalletViewModel.NftUiState(chainId = 8453),
                                ),
                                query = "",
                                onQuery = {},
                                onOpenItem = { _, _ -> },
                            )
                            "collectibles-error" -> CollectiblesSegmentContent(
                                sections = listOf(
                                    Chain.ETHEREUM to WalletViewModel.NftUiState(
                                        chainId = 1,
                                        error = "Network unreachable",
                                    ),
                                    Chain.BASE to WalletViewModel.NftUiState(chainId = 8453),
                                ),
                                query = "",
                                onQuery = {},
                                onOpenItem = { _, _ -> },
                            )
                            "collectibles-loading" -> CollectiblesSegmentContent(
                                sections = listOf(
                                    Chain.ETHEREUM to WalletViewModel.NftUiState(
                                        chainId = 1, loading = true,
                                    ),
                                ),
                                query = "",
                                onQuery = {},
                                onOpenItem = { _, _ -> },
                            )
                            "collectible-detail", "collectible-transfer" -> NftDetailContent(
                                item = nft("7"),
                                chain = Chain.ETHEREUM,
                                transferState = WalletViewModel.NftTransferState.Idle,
                                onTransfer = { _, _ -> },
                                onBack = {},
                                ownerAddress = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
                            )
                            "positions-full" -> PositionsContent(
                                snapshot = positionsSnapshot(),
                                loading = false,
                                hideBalances = false,
                                fiatDisplay = FiatDisplay.USD_ONLY,
                                onBack = {},
                                onRetry = {},
                            )
                            "positions-empty" -> PositionsContent(
                                snapshot = PositionsSnapshot(
                                    blockNumber = 21_000_000,
                                    readAtMillis = System.currentTimeMillis(),
                                    aave = ProtocolOutcome.Empty,
                                    lido = ProtocolOutcome.Empty,
                                    uniswap = ProtocolOutcome.Empty,
                                    trackedWrappers = emptyList(),
                                ),
                                loading = false,
                                hideBalances = false,
                                fiatDisplay = FiatDisplay.USD_ONLY,
                                onBack = {},
                                onRetry = {},
                            )
                            "positions-error" -> PositionsContent(
                                snapshot = null,
                                loading = false,
                                hideBalances = false,
                                fiatDisplay = FiatDisplay.USD_ONLY,
                                onBack = {},
                                onRetry = {},
                            )
                            "positions-loading" -> PositionsContent(
                                snapshot = null,
                                loading = true,
                                hideBalances = false,
                                fiatDisplay = FiatDisplay.USD_ONLY,
                                onBack = {},
                                onRetry = {},
                            )
                            "approvals-entries" -> ApprovalsContent(
                                chain = Chain.ETHEREUM,
                                entries = approvalsEntries(),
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
                            "approvals-confirm" -> ApprovalsContent(
                                chain = Chain.ETHEREUM,
                                entries = approvalsEntries(),
                                scanning = false,
                                confirming = approvalsEntries().first(),
                                busy = false,
                                message = null,
                                revokeFeeText = "0.00042 ETH",
                                onChain = {},
                                onAskRevoke = {},
                                onCancelRevoke = {},
                                onConfirmRevoke = {},
                                onRescan = {},
                                onBack = {},
                            )
                            "approvals-empty" -> ApprovalsContent(
                                chain = Chain.ETHEREUM,
                                entries = emptyList(),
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
                            "approvals-scanning" -> ApprovalsContent(
                                chain = Chain.ETHEREUM,
                                entries = emptyList(),
                                scanning = true,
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
                            else -> Unit
                        }
                    }
                }
            }
        }
        fun shot(name: String, waitMs: Long = 1_500) {
            state = name
            Thread.sleep(waitMs)
            rule.waitForIdle()
            rule.onRoot().fetchSemanticsNode()
            rule.waitForIdle()
            Thread.sleep(800)
            // Device screenshot: captureToImage misses
            // lazy-grid artwork (Coil success, blank tile).
            val ctx = androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().targetContext
            val dir = ctx.getExternalFilesDir(null)!!.apply { mkdirs() }
            val file = java.io.File(dir, "$prefix-$name$suffix.png")
            val bmp = androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().uiAutomation.takeScreenshot()
            java.io.FileOutputStream(file).use {
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        shot("activity-populated", 2_500)
        shot("activity-empty")
        shot("activity-partial")
        shot("activity-loading")
        shot("tx-detail", 3_000)
        // Open the facts expander in place for the open state.
        runCatching {
            rule.onNodeWithTag("activity-details").performScrollTo().performClick()
            Thread.sleep(1_000)
        }
        saveRootCapture(rule, "$prefix-tx-detail-open$suffix.png")
        shot("tx-pending", 2_000)
        shot("collectibles-grid", 12_000)
        shot("collectibles-empty")
        shot("collectibles-error")
        shot("collectibles-loading")
        shot("collectible-detail", 6_000)
        runCatching {
            rule.onNodeWithText("Send this collectible").performScrollTo()
            Thread.sleep(1_000)
        }
        saveRootCapture(rule, "$prefix-collectible-transfer$suffix.png")
        shot("positions-full", 2_500)
        shot("positions-empty")
        shot("positions-error")
        shot("positions-loading")
        shot("approvals-entries", 2_000)
        shot("approvals-confirm")
        shot("approvals-empty")
        shot("approvals-scanning")
    }
}

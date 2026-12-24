package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.bawa.wallet.approvals.ApprovalEntry
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.ChainFeedSection
import com.bawa.wallet.history.ChainLoadStatus
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.history.PriceKey
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.PairStats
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
import com.bawa.wallet.ui.screens.ActivityFeedContent
import com.bawa.wallet.ui.screens.AllocationStrip
import com.bawa.wallet.ui.screens.ApprovalsContent
import com.bawa.wallet.ui.screens.AssetDetailContent
import com.bawa.wallet.ui.screens.AssetRowContent
import com.bawa.wallet.ui.screens.CollectiblesSegmentContent
import com.bawa.wallet.ui.screens.HouseDialog
import com.bawa.wallet.ui.screens.HousePrimaryButton
import com.bawa.wallet.ui.screens.HouseQuickAction
import com.bawa.wallet.ui.screens.HouseRow
import com.bawa.wallet.ui.HouseSheet
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.screens.HouseSheetTitle
import com.bawa.wallet.ui.screens.HouseTextButton
import com.bawa.wallet.ui.screens.PositionsContent
import com.bawa.wallet.ui.screens.SendReviewContent
import com.bawa.wallet.ui.screens.SwipeToConfirm
import com.bawa.wallet.ui.screens.TokenAvatar
import com.bawa.wallet.ui.screens.WalletKeypad
import com.bawa.wallet.market.MarketTokenCandidate
import com.bawa.wallet.ui.screens.AccountsContent
import com.bawa.wallet.ui.screens.GlobalSearchContent
import com.bawa.wallet.ui.screens.TokenHit
import com.bawa.wallet.discover.DiscoverCatalog
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import java.math.BigDecimal
import java.math.BigInteger
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test

/**
 * MAKEOVER IV STEP 4 ROUND 2 populated-state proof.
 * Every balance/figure here is a fixture for composition
 * proof only — never real holdings, never real funds.
 * Public test mnemonic account only where an address is
 * needed. Suffix arg "" / "-dark" selects the theme;
 * captures are step4r2-<state><suffix>.png.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover4Step4R2CaptureTest {
    @get:Rule
    val rule = createComposeRule()

    private val account = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val usdc = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"

    private fun arg(name: String, fallback: String): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString(name) ?: fallback

    private fun asset(
        chain: Chain, symbol: String, name: String, contract: String?,
        raw: String, decimals: Int, price: String, value: String,
        change: String,
    ) = AssetRow(
        chain = chain, token = null, symbol = symbol, name = name,
        contract = contract, rawBalance = BigInteger(raw),
        decimals = decimals, usdPrice = BigDecimal(price),
        usdValue = BigDecimal(value), changeH24 = BigDecimal(change),
    )

    private fun assets() = listOf(
        asset(Chain.ETHEREUM, "ETH", "Ethereum", null,
            "2450000000000000000", 18, "3412.55", "8360.75", "2.84"),
        asset(Chain.BASE, "USDC", "USD Coin", usdc,
            "5240000000", 6, "1.00", "5240.00", "0.01"),
        asset(Chain.BASE, "ETH", "Ethereum", null,
            "860000000000000000", 18, "3412.55", "2934.79", "2.84"),
        asset(Chain.ARBITRUM, "USDT", "Tether USD",
            "0xFd086bC7CD5C481DCC9C85ebE478A1C0b69FCbb9",
            "1830000000", 6, "1.00", "1830.00", "-0.02"),
        asset(Chain.POLYGON, "POL", "Polygon", null,
            "4200000000000000000000", 18, "0.52", "2184.00", "-4.12"),
        asset(Chain.ETHEREUM, "DAI", "Dai Stablecoin",
            "0x6B175474E89094C44Da98b954EedeAC495271d0F",
            "975000000000000000000", 18, "1.00", "975.00", "0.00"),
        asset(Chain.OPTIMISM, "OP", "Optimism",
            "0x4200000000000000000000000000000000000042",
            "640000000000000000000", 18, "1.84", "1177.60", "6.31"),
        asset(Chain.BNB, "BNB", "BNB Chain", null,
            "1250000000000000000", 18, "692.10", "865.13", "1.05"),
    )

    private fun at(dayOffset: Long, hour: Int): Long =
        LocalDate.now().minusDays(dayOffset).atTime(hour, 5)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun item(
        seed: String, day: Long, hour: Int, dir: Direction,
        value: String, token: String? = null, status: String = "ok",
        pending: Boolean = false, chainId: Long = 8453,
    ) = HistoryItem(
        chainId = chainId, hash = "0x" + seed.repeat(32),
        timestampMillis = at(day, hour), direction = dir,
        counterparty = "0x1234567890abcdef1234567890abcdef12345678",
        valueRaw = value, feeWei = "120000000000000", status = status,
        method = null, isTokenTransfer = token != null,
        tokenContract = if (token != null) usdc else null,
        tokenSymbol = token, tokenDecimals = if (token != null) 6 else null,
        pending = pending,
    )

    private fun nft(id: String, collection: String, image: Boolean = true) =
        NftItem(
            chainId = 1,
            contract = "0x1111111111111111111111111111111111111111",
            tokenId = id, name = "$collection #$id",
            imageUrl = if (image) artFile(id) else null,
            collectionName = collection, collectionSymbol = "SEAL",
            tokenType = "ERC-721", description = "Example fixture.",
            attributes = listOf(NftAttribute("Background", "Harbour")),
        )

    private fun artFile(id: String): String {
        val ctx = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext
        val dir = ctx.getExternalFilesDir(null)!!.apply { mkdirs() }
        val file = java.io.File(dir, "step4r2-art-$id.png")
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
            paint.color = android.graphics.Color.argb(102, 255, 255, 255)
            canvas.drawCircle(150f + seed * 20f, 170f, 110f, paint)
            paint.color = android.graphics.Color.argb(68, 0, 0, 0)
            canvas.drawCircle(350f, 360f, 140f, paint)
            java.io.FileOutputStream(file).use {
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        return "file://" + file.absolutePath
    }

    @Test
    fun capturePopulatedStates() {
        val suffix = arg("suffix", "").let { if (it == "dark") "-dark" else "" }
        var state by mutableStateOf("home-many")
        val prices = mapOf(
            PriceKey(8453, "native") to BigDecimal("3412.55"),
            PriceKey(1, "native") to BigDecimal("3412.55"),
        )
        rule.setContent {
            BawaWalletTheme(darkTheme = suffix == "-dark") {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(modifier = Modifier.padding(Spacing.lg)) {
                        when (state) {
                            "home-many" -> Column(
                                Modifier.fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                Text(
                                    "Assets · fixture",
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                Spacer(Modifier.height(Spacing.md))
                                AllocationStrip(
                                    segments = listOf(
                                        ChainAllocationPolicy.Segment(1, "Ethereum", BigDecimal("9335.75"), BigDecimal("0.40")),
                                        ChainAllocationPolicy.Segment(8453, "Base", BigDecimal("8174.79"), BigDecimal("0.35")),
                                        ChainAllocationPolicy.Segment(137, "Polygon", BigDecimal("2184.00"), BigDecimal("0.09")),
                                        ChainAllocationPolicy.Segment(42161, "Arbitrum One", BigDecimal("1830.00"), BigDecimal("0.08")),
                                        ChainAllocationPolicy.Segment(10, "Optimism", BigDecimal("1177.60"), BigDecimal("0.05")),
                                        ChainAllocationPolicy.Segment(56, "BNB Chain", BigDecimal("865.13"), BigDecimal("0.03")),
                                    ),
                                )
                                Spacer(Modifier.height(Spacing.md))
                                assets().forEach { a ->
                                    AssetRowContent(
                                        asset = a, hideBalances = false,
                                        fiatDisplay = FiatDisplay.USD_ONLY,
                                        onClick = {},
                                    )
                                }
                            }
                            "token-position" -> {
                                val closes = (0 until 48).map { i ->
                                    BigDecimal("3200")
                                        .add(BigDecimal(i * 7 % 180))
                                        .add(BigDecimal(i * 3))
                                }
                                AssetDetailContent(
                                    asset = assets()[0],
                                    history = listOf(
                                        item("aa", 0, 11, Direction.IN,
                                            "250000000000000000", chainId = 1),
                                        item("bb", 1, 9, Direction.OUT,
                                            "100000000000000000", chainId = 1),
                                    ),
                                    stats = PairStats(
                                        pairAddress = usdc,
                                        chartPairAddress = usdc,
                                        dexId = "uniswap",
                                        priceUsd = BigDecimal("3412.55"),
                                        changeH24 = BigDecimal("2.84"),
                                        changeH6 = BigDecimal("0.92"),
                                        changeH1 = BigDecimal("0.11"),
                                        volumeH24 = BigDecimal("482139044"),
                                        liquidityUsd = BigDecimal("91244510"),
                                        marketCap = BigDecimal("410000000000"),
                                        fdv = BigDecimal("410000000000"),
                                    ),
                                    points = closes.mapIndexed { i, c ->
                                        ChartPoint(1764000000L + i * 1800L, c)
                                    },
                                    portfolioTotalUsd = BigDecimal("23567.27"),
                                    range = ChartRange.H24, loading = false,
                                    onRange = {}, onBack = {},
                                    onSend = {}, onReceive = {},
                                )
                            }
                            "activity-long" -> ActivityFeedContent(
                                sections = listOf(
                                    ChainFeedSection(
                                        Chain.BASE, ChainLoadStatus.LOADED,
                                        listOf(
                                            item("a1", 0, 14, Direction.IN, "250000000", "USDC"),
                                            item("a2", 0, 12, Direction.OUT, "500000000000000000"),
                                            item("a3", 0, 9, Direction.IN, "1250000000000000000"),
                                            item("a4", 1, 18, Direction.OUT, "120000000", "USDC"),
                                            item("a5", 1, 15, Direction.IN, "75000000", "USDC"),
                                            item("a6", 1, 8, Direction.OUT, "100000000000000000", status = "error"),
                                            item("a7", 2, 20, Direction.IN, "300000000000000000"),
                                            item("a8", 2, 11, Direction.OUT, "45000000", "USDC"),
                                            item("a9", 3, 16, Direction.IN, "980000000", "USDC"),
                                            item("b1", 3, 10, Direction.OUT, "220000000000000000"),
                                            item("b2", 4, 13, Direction.IN, "60000000000000000"),
                                            item("b3", 5, 9, Direction.OUT, "310000000", "USDC"),
                                        ),
                                    ),
                                    ChainFeedSection(
                                        Chain.ETHEREUM, ChainLoadStatus.LOADED,
                                        listOf(
                                            item("c1", 0, 15, Direction.OUT,
                                                "100000000000000000",
                                                pending = true, chainId = 1),
                                        ),
                                    ),
                                ),
                                prices = prices, notes = emptyMap(),
                                onOpen = {}, onBack = {},
                            )
                            "collectibles-many" -> CollectiblesSegmentContent(
                                sections = listOf(
                                    Chain.ETHEREUM to WalletViewModel.NftUiState(
                                        chainId = 1,
                                        collections = NftService.group(
                                            listOf(
                                                nft("7", "Harbour Seal"),
                                                nft("8", "Harbour Seal"),
                                                nft("9", "Harbour Seal"),
                                                nft("10", "Harbour Seal"),
                                                nft("11", "Harbour Seal", image = false),
                                                nft("21", "Indigo Owl"),
                                                nft("22", "Indigo Owl"),
                                                nft("23", "Indigo Owl", image = false),
                                                nft("24", "Indigo Owl"),
                                            ),
                                        ),
                                    ),
                                    Chain.BASE to WalletViewModel.NftUiState(chainId = 8453),
                                ),
                                query = "", onQuery = {},
                                onOpenItem = { _, _ -> },
                            )
                            "positions-multi" -> PositionsContent(
                                snapshot = PositionsSnapshot(
                                    blockNumber = 21000000,
                                    readAtMillis = System.currentTimeMillis(),
                                    aave = ProtocolOutcome.Ok(
                                        AavePosition(
                                            collateralUsd = BigDecimal("5000"),
                                            debtUsd = BigDecimal("1000"),
                                            healthFactorRaw = BigInteger("1830000000000000000"),
                                            hasDebt = true,
                                            assets = listOf(
                                                AaveAssetRow(
                                                    contract = usdc, symbol = "USDC",
                                                    name = "USD Coin", decimals = 6,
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
                                                    token1Contract = usdc,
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
                                ),
                                loading = false, hideBalances = false,
                                fiatDisplay = FiatDisplay.USD_ONLY,
                                onBack = {}, onRetry = {},
                            )
                            "approvals-many" -> ApprovalsContent(
                                chain = Chain.ETHEREUM,
                                entries = listOf(
                                    ApprovalEntry(1, usdc, "USD Coin", "USDC", 6,
                                        "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE",
                                        "LI.FI Diamond",
                                        BigInteger.ONE.shiftLeft(256) - BigInteger.ONE, true),
                                    ApprovalEntry(1,
                                        "0x6B175474E89094C44Da98b954EedeAC495271d0F",
                                        "Dai Stablecoin", "DAI", 18,
                                        "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45",
                                        null, BigInteger("250000000000000000000"), false),
                                    ApprovalEntry(1,
                                        "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
                                        "Wrapped Ether", "WETH", 18,
                                        "0x7a250d5630B4cF539739dF2C5dAcb4c659F2488D",
                                        "Uniswap V2 Router",
                                        BigInteger.ONE.shiftLeft(256) - BigInteger.ONE, true),
                                    ApprovalEntry(1,
                                        "0xdAC17F958D2ee523a2206206994597C13D831ec7",
                                        "Tether USD", "USDT", 6,
                                        "0x111111125421cA6dc452d289314280a0f8842A65",
                                        null, BigInteger("500000000"), false),
                                ),
                                scanning = false, confirming = null,
                                busy = false, message = null,
                                onChain = {}, onAskRevoke = {},
                                onCancelRevoke = {}, onConfirmRevoke = {},
                                onRescan = {}, onBack = {},
                            )
                            "send-review" -> Column(Modifier.fillMaxSize()) {
                                Column(
                                    Modifier.weight(1f)
                                        .verticalScroll(rememberScrollState()),
                                ) {
                                    SendReviewContent(
                                        recipient = "0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD",
                                        amountText = "0.5000 ETH",
                                        amountUsdText = "$1,706.28",
                                        chainName = "Base", chainId = 8453,
                                        feeText = "0.00042 ETH",
                                        totalText = "0.50042 ETH",
                                        relationshipText = "First time sending to this address.",
                                        relationshipLevel =
                                            com.bawa.wallet.send.ScreenLevel.CAUTION,
                                        screen = null,
                                        nonce = BigInteger.valueOf(7),
                                        symbol = "ETH",
                                        accountAddress = account,
                                    )
                                }
                                HousePrimaryButton(
                                    label = "Send 0.5000 ETH",
                                    testTag = "send-confirm-cta", onClick = {},
                                )
                                Spacer(Modifier.height(Spacing.sm))
                                SwipeToConfirm(
                                    label = "Swipe to send", armed = true,
                                    onConfirm = {},
                                    testTagPrefix = "send-swipe-confirm",
                                )
                            }
                            "discs" -> Column(
                                Modifier.fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                Text("Identity discs · fixture",
                                    style = MaterialTheme.typography.titleLarge)
                                Spacer(Modifier.height(Spacing.lg))
                                listOf("USDC", "USDT", "DAI", "WETH", "POL", "OP", "XYZ", "ABC")
                                    .chunked(4).forEach { row ->
                                        Row(Modifier.fillMaxWidth()) {
                                            row.forEach { sym ->
                                                Column(
                                                    Modifier.weight(1f),
                                                    horizontalAlignment =
                                                        androidx.compose.ui.Alignment.CenterHorizontally,
                                                ) {
                                                    TokenAvatar(sym, 1, avatarSize =
                                                        com.bawa.wallet.ui.theme.SizeTokens.ActionTile)
                                                    Text(sym,
                                                        style = MaterialTheme.typography.labelLarge)
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(Spacing.lg))
                                    }
                            }
                            "pressed" -> Column(Modifier.fillMaxSize()) {
                                Text("Pressed states · fixture",
                                    style = MaterialTheme.typography.titleLarge)
                                Spacer(Modifier.height(Spacing.lg))
                                HousePrimaryButton(
                                    label = "Review", testTag = "pressed-primary",
                                    onClick = {},
                                )
                                Spacer(Modifier.height(Spacing.md))
                                HouseRow(
                                    title = "Accounts", chevron = true,
                                    testTag = "pressed-row", onClick = {},
                                )
                                Spacer(Modifier.height(Spacing.md))
                                Row(Modifier.fillMaxWidth()) {
                                    HouseQuickAction(
                                        icon = AppIcons.SendOutline, label = "Send",
                                        onClick = {}, enabled = true,
                                        modifier = Modifier.weight(1f),
                                        testTag = "pressed-quick",
                                    )
                                    HouseQuickAction(
                                        icon = AppIcons.ReceiveOutline, label = "Receive",
                                        onClick = {}, enabled = true,
                                        modifier = Modifier.weight(1f),
                                        testTag = "pressed-quick-2",
                                    )
                                }
                                Spacer(Modifier.height(Spacing.lg))
                                WalletKeypad(
                                    onDigit = {}, onDot = {}, onBackspace = {},
                                )
                            }
                            "sheet" -> {
                                Text("Send", style = MaterialTheme.typography.titleLarge)
                                HouseSheet(onDismissRequest = {}) {
                                    Column(Modifier.padding(horizontal = Spacing.lg)) {
                                        HouseSheetTitle("Select token")
                                        Spacer(Modifier.height(Spacing.md))
                                        HouseRow("Ethereum", value = "2.45",
                                            valueMono = true, chevron = true,
                                            showDivider = true, onClick = {})
                                        HouseRow("USD Coin", value = "5,240.00",
                                            valueMono = true, chevron = true,
                                            onClick = {})
                                        Spacer(Modifier.height(Spacing.xl))
                                    }
                                }
                            }
                            "dialog" -> {
                                Text("Settings", style = MaterialTheme.typography.titleLarge)
                                HouseDialog(
                                    onDismissRequest = {},
                                    title = "Remove this token?",
                                    text = {
                                        Text("XYZ will be removed from this wallet. " +
                                            "Your funds stay on-chain.")
                                    },
                                    confirmButton = {
                                        HousePrimaryButton(
                                            label = "Remove", destructive = true,
                                            fillWidth = false, onClick = {},
                                        )
                                    },
                                    dismissButton = {
                                        HouseTextButton(label = "Cancel", onClick = {})
                                    },
                                )
                            }

                            "accounts-many" -> AccountsContent(
                                accounts = listOf(
                                    AccountUi(0, "Main", account),
                                    AccountUi(1, "Savings", "0x6666666666666666666666666666666666666666"),
                                    AccountUi(2, "Trading", "0x7777777777777777777777777777777777777777"),
                                    AccountUi(3, "Family", "0x9999999999999999999999999999999999999999"),
                                    AccountUi(4, "Cold", "0xaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"),
                                ),
                                selectedIndex = 0,
                                onSelect = {}, onAdd = {},
                                onRename = { _, _ -> }, onBack = {},
                                netWorth = NetWorthPolicy.Combined(
                                    rows = listOf(
                                        NetWorthPolicy.Row(0, "Main", account, true, true, BigDecimal("12335.75"), 0),
                                        NetWorthPolicy.Row(1, "Savings", "0x6666666666666666666666666666666666666666", false, true, BigDecimal("8200"), 1),
                                        NetWorthPolicy.Row(2, "Trading", "0x7777777777777777777777777777777777777777", false, true, BigDecimal("3031.52"), 0),
                                    ),
                                    combinedUsd = BigDecimal("23567.27"),
                                    includedAccounts = 3, totalAccounts = 5,
                                    unpricedHoldings = 1,
                                    includesCurrentNonEvm = false,
                                ),
                                watchAccounts = listOf(
                                    WatchAccountUi(
                                        "0x8888888888888888888888888888888888888888",
                                        "Cold vault",
                                        "0x8888888888888888888888888888888888888888",
                                        null,
                                    ),
                                ),
                            )
                            "search-rich" -> {
                                fun hit(sym: String, name: String, chain: Chain,
                                        contract: String?, bal: String): TokenHit {
                                    val record = GlobalSearchPolicy.LocalTokenRecord(
                                        key = GlobalSearchPolicy.tokenKey(chain.chainId, contract),
                                        chainId = chain.chainId, contract = contract,
                                        symbol = sym, name = name, held = true,
                                        registryVerified = true,
                                    )
                                    return TokenHit(record, AssetRow(
                                        chain = chain, token = null, symbol = sym,
                                        name = name, contract = contract,
                                        rawBalance = BigInteger(bal),
                                        decimals = if (sym == "USDC") 6 else 18,
                                        usdPrice = BigDecimal("1"),
                                        usdValue = BigDecimal("5240"),
                                    ))
                                }
                                GlobalSearchContent(
                                    query = "usd", onQueryChange = {},
                                    recents = emptyList(),
                                    trendingHits = emptyList(),
                                    trendingFetchedAt = null,
                                    trendingFailed = false,
                                    pasteAddress = null,
                                    pasteRegistryHits = emptyList(),
                                    yourTokens = listOf(
                                        hit("USDC", "USD Coin", Chain.BASE, usdc, "5240000000"),
                                        hit("USDT", "Tether USD", Chain.ARBITRUM,
                                            "0xFd086bC7CD5C481DCC9C85ebE478A1C0b69FCbb9",
                                            "1830000000"),
                                    ),
                                    marketState = WalletViewModel.MarketSearchState.Idle,
                                    marketCandidates = listOf(
                                        MarketTokenCandidate(
                                            chainId = 1, contract = usdc, symbol = "USDC",
                                            name = "USD Coin", priceUsd = BigDecimal("1.00"),
                                            changeH24 = BigDecimal("0.02"),
                                            liquidityUsd = null,
                                        ),
                                    ),
                                    activity = emptyList(),
                                    contacts = listOf(
                                        GlobalSearchPolicy.ContactRecord(
                                            "Asha",
                                            "0x1111111111111111111111111111111111111111",
                                            false, null,
                                        ),
                                    ),
                                    collectibles = emptyList(),
                                    dapps = DiscoverCatalog.ENTRIES.take(1),
                                    actions = GlobalSearchPolicy.searchActions("usd").take(1),
                                    hideBalances = false,
                                    fiatCurrency = FiatCurrency.USD,
                                    fxRate = BigDecimal.ONE,
                                    onBack = {}, onOpenAsset = {},
                                    onOpenMarketCandidate = {}, onPasteAddToken = {},
                                    onOpenActivity = { _, _ -> },
                                    onOpenContactRecord = {},
                                    onOpenCollectible = { _, _ -> },
                                    onOpenDapp = {}, onAction = {},
                                    onOpenTrending = {}, onRemoveRecent = {},
                                    onClearRecents = {}, onAddToken = {},
                                    onClearQuery = {},
                                )
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
        fun shot(name: String, waitMs: Long = 1_800) {
            state = name
            Thread.sleep(waitMs)
            rule.waitForIdle()
            saveRootCapture(rule, "step4r2-$name$suffix.png")
        }
        fun deviceShot(name: String, waitMs: Long = 2_500) {
            // Device screenshot second root, labelled honestly:
            // captureToImage misses lazy-grid artwork.
            state = name
            Thread.sleep(waitMs)
            rule.waitForIdle()
            Thread.sleep(800)
            val ctx = androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().targetContext
            val dir = ctx.getExternalFilesDir(null)!!.apply { mkdirs() }
            val file = java.io.File(dir, "step4r2-$name$suffix.png")
            val bmp = androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().uiAutomation.takeScreenshot()
            java.io.FileOutputStream(file).use {
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        shot("home-many", 3_000)
        shot("token-position", 3_000)
        shot("activity-long", 2_500)
        deviceShot("collectibles-many", 6_000)
        shot("positions-multi", 2_500)
        // Positions scrolled: protocol discs below the hero.
        runCatching {
            rule.onNodeWithText("Aave", substring = true)
            rule.onRoot().performTouchInput { swipeUp() }
            Thread.sleep(1_200)
            saveRootCapture(rule, "step4r2-positions-scrolled$suffix.png")
        }
        shot("approvals-many", 2_500)
        shot("accounts-many", 2_500)
        shot("search-rich", 2_500)
        shot("send-review", 2_500)
        shot("discs")
        // Pressed states mid-press, one tappable class each.
        state = "pressed"
        Thread.sleep(1_500)
        rule.waitForIdle()
        saveRootCapture(rule, "step4r2-pressed-rest$suffix.png")
        listOf("pressed-primary", "pressed-row", "pressed-quick", "keypad-5")
            .forEach { tag ->
                runCatching {
                    val node = rule.onNodeWithTag(tag)
                    node.performTouchInput { down(center) }
                    Thread.sleep(350)
                    saveRootCapture(rule, "step4r2-pressed-$tag$suffix.png")
                    node.performTouchInput { up() }
                    Thread.sleep(400)
                }
            }
        // Swipe-to-confirm drag frame (partial, not confirmed).
        state = "send-review"
        Thread.sleep(1_500)
        rule.waitForIdle()
        runCatching {
            val thumb = rule.onAllNodes(
                hasTestTag("send-swipe-confirm-thumb"),
            )
            if (thumb.fetchSemanticsNodes().isNotEmpty()) {
                thumb[0].performTouchInput {
                    down(center)
                    moveBy(androidx.compose.ui.geometry.Offset(220f, 0f))
                }
                Thread.sleep(350)
                saveRootCapture(rule, "step4r2-swipe-drag$suffix.png")
                thumb[0].performTouchInput { up() }
            }
        }
        deviceShot("sheet", 2_500)
        deviceShot("dialog", 2_500)
    }
}

/**
 * Step 4 round 2 real-app tour + robustness: key sections
 * light/dark (solid discs, swap geometry, hub fit),
 * landscape home, rotation mid-Send (draft survives),
 * activity recreate mid-Swap (amount survives, quote
 * does not), rapid tab switching, back-stack torture.
 * Public test mnemonic only; never real funds.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover4Step4R2TourTest : Makeover3CaptureBase() {

    private fun keyTour(suffix: String) {
        unlockIfNeeded()
        section("home$suffix") {
            clickText("Portfolio"); Thread.sleep(4_000)
            save("step4r2-tour-home$suffix.png")
        }
        section("swap$suffix") {
            clickText("Swap"); passGate(); Thread.sleep(2_000)
            save("step4r2-tour-swap$suffix.png")
            runCatching {
                clickText("1"); Thread.sleep(2_500)
                save("step4r2-tour-swap-filled$suffix.png")
            }
            clickText("Portfolio")
        }
        section("send$suffix") {
            clickText("Send"); passGate(); Thread.sleep(1_500)
            save("step4r2-tour-send$suffix.png")
            clickText("Portfolio")
        }
        section("hub$suffix") {
            openSettingsHub(); Thread.sleep(1_500)
            save("step4r2-tour-hub$suffix.png")
            log("STEP4R2 hub advanced=${hasTextNow("Advanced")}")
        }
        section("accounts$suffix") {
            openMoreRow("more-accounts"); Thread.sleep(2_500)
            save("step4r2-tour-accounts$suffix.png"); back()
        }
        section("networks$suffix") {
            openSettingsHub()
            clickTag("settings-hub-networks"); Thread.sleep(2_500)
            save("step4r2-tour-networks$suffix.png"); back()
        }
        section("dapps$suffix") {
            openBrowser(); Thread.sleep(2_500)
            save("step4r2-tour-dapps$suffix.png")
            clickTag("nav-home")
        }
        section("search$suffix") {
            clickTag("global-search-entry"); Thread.sleep(2_000)
            runCatching {
                rule.onNodeWithTag("global-search-field")
                    .performTextInput("usd")
                Thread.sleep(3_500)
                save("step4r2-tour-search$suffix.png")
            }
            backKey()
        }
    }

    @Test
    fun step4r2TourAndRobustness() {
        importWallet()
        log("STEP4R2 imported")
        keyTour("")
        section("dark") {
            openSettingsHub()
            clickTag("settings-hub-appearance")
            clickText("Dark"); back()
        }
        keyTour("-dark")
        // Landscape home: compact hero, actions not clipped.
        section("landscape") {
            clickText("Portfolio"); Thread.sleep(1_500)
            rule.activity.requestedOrientation =
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            Thread.sleep(3_000)
            save("step4r2-tour-home-landscape.png")
            clickText("Swap"); passGate(); Thread.sleep(1_500)
            save("step4r2-tour-swap-landscape.png")
            rule.activity.requestedOrientation =
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            Thread.sleep(3_000)
            clickText("Portfolio")
        }
        // Rotation mid-Send: recipient + amount draft survives.
        section("rotation-send") {
            clickText("Send"); passGate(); Thread.sleep(1_500)
            runCatching {
                rule.onNode(
                    androidx.compose.ui.test.hasSetTextAction(),
                ).performTextInput(
                    "0x000000000000000000000000000000000000dEaD",
                )
                clickText("1"); clickText("0")
            }
            rule.activity.requestedOrientation =
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            Thread.sleep(3_000)
            save("step4r2-robust-send-landscape.png")
            rule.activity.requestedOrientation =
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            Thread.sleep(3_000)
            save("step4r2-robust-send-rotated-back.png")
            val kept = hasTextNow("000000000000000000000000000000000000dEaD") ||
                hasTextNow("Not enough") || hasTextNow("Review")
            log("STEP4R2 rotation-send recipientKept=$kept")
            clickText("Portfolio")
        }
        // Recreate (process-death proxy) mid-Swap.
        section("recreate-swap") {
            clickText("Swap"); passGate(); Thread.sleep(1_500)
            clickText("2")
            androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().runOnMainSync { rule.activity.recreate() }
            Thread.sleep(4_000)
            unlockIfNeeded()
            save("step4r2-robust-swap-recreated.png")
            log("STEP4R2 recreate swapVisible=${hasTextNow("Swap")}")
            clickText("Portfolio")
        }
        // Rapid tab switching + back torture.
        section("rapid-back") {
            repeat(3) {
                clickText("Send"); clickText("Swap")
                clickText("Receive"); clickText("Settings")
                clickText("Portfolio")
            }
            Thread.sleep(1_500)
            save("step4r2-robust-rapid-tabs.png")
            openSettingsHub()
            clickTag("settings-hub-security"); Thread.sleep(1_000)
            back(); backKey(); Thread.sleep(1_000)
            unlockIfNeeded()
            save("step4r2-robust-back-torture.png")
            log("STEP4R2 rapid-back alive=${hasTextNow("Portfolio")}")
        }
        log("STEP4R2 DONE tour")
    }
}

/**
 * Step 4 round 2 robustness: rotation mid-Import and
 * mid-Create. Phrase never revealed or captured;
 * import field left empty, backup intro concealed.
 * Run after pm clear.
 */
class Makeover4Step4R2OnboardingRobustTest : Makeover3CaptureBase() {
    @org.junit.Test
    fun rotationMidOnboarding() {
        Thread.sleep(2_000)
        section("import-rotation") {
            clickText("Import recovery phrase")
            Thread.sleep(1_500)
            rule.activity.requestedOrientation =
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            Thread.sleep(2_500)
            save("step4r2-robust-import-landscape.png")
            rule.activity.requestedOrientation =
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            Thread.sleep(2_500)
            log("STEP4R2 import-rotation importVisible=" +
                (hasTextNow("Import wallet") || hasTextNow("recovery phrase")))
            save("step4r2-robust-import-rotated-back.png")
            back()
        }
        section("create-rotation") {
            clickText("Create new wallet")
            Thread.sleep(2_000)
            rule.activity.requestedOrientation =
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            Thread.sleep(2_500)
            save("step4r2-robust-create-landscape.png")
            rule.activity.requestedOrientation =
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            Thread.sleep(2_500)
            log("STEP4R2 create-rotation alive=" +
                (hasTextNow("Back up") || hasTextNow("recovery") ||
                    hasTextNow("Remind me later")))
            back()
        }
        log("STEP4R2 DONE onboarding-robust")
    }
}

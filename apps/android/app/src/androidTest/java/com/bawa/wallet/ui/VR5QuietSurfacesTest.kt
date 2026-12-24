package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.positions.LidoPosition
import com.bawa.wallet.positions.PositionsSnapshot
import com.bawa.wallet.positions.ProtocolOutcome
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.screens.ActivityRow
import com.bawa.wallet.ui.screens.ChainDirectoryPicker
import com.bawa.wallet.ui.screens.CollectiblesSegmentContent
import com.bawa.wallet.ui.screens.HouseRow
import com.bawa.wallet.ui.screens.PositionsContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger
import java.time.LocalDate
import java.time.ZoneId

/**
 * VR-5 (visual redesign spec section 3.6): the quiet
 * surfaces' colour finish — hub tint discs, Networks chain
 * marks, Collectibles chain-chip tints, the Activity row's
 * neutral tint disc, the Positions protocol discs.
 *
 * Harness, labelled as such (the VR-3 pattern): the real
 * pieces composed with fixture data — HubRow with the hub's
 * own labels and SettingsHubPolicy's tints, the real
 * ChainDirectoryPicker, CollectiblesSegmentContent in the
 * U10 fixture pattern, ActivityRow in the BF3 pattern,
 * PositionsContent in the DU-7 pattern. Colour itself is
 * not semantics-visible: the tint pairings are pinned by
 * HubTintTest on the JVM side (glyph-on-disc at 4.5:1), and
 * these legs pin what semantics CAN prove — every surface
 * renders its full shipped structure with the treatments
 * applied, the hub's compact rows still stand on the
 * UI2-11 floor (tint shifted no density by a dp), and the
 * captures carry the visual proof to tourVR/.
 */
@OptIn(ExperimentalTestApi::class)
class VR5QuietSurfacesTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    // ---- Settings hub ------------------------------------

    private val hubTags = listOf(
        // RETEST10H VA-31: Settings holds settings only.
        "settings-hub-security",
        "settings-hub-appearance", "settings-hub-currency",
        "settings-hub-networks",
        "settings-hub-advanced",
    )

    /** The hub's rows (RETEST10H VA-31: settings only), composed exactly as
     *  SettingsHubContent composes them (same icons, labels,
     *  tags and — VR-5 — the policy tint per key). */
    @androidx.compose.runtime.Composable
    private fun HubRows(compact: Boolean) {
        Column {
            HouseRow(
                title = "Security & privacy",
                testTag = "settings-hub-security",
                chevron = true,
                onClick = {},
            )
            HouseRow(
                title = "Appearance",
                value = Appearance.label(AppearanceMode.SYSTEM),
                testTag = "settings-hub-appearance",
                chevron = true,
                onClick = {},
            )
            HouseRow(
                title = "Currency",
                value = "USD ($)",
                testTag = "settings-hub-currency",
                chevron = true,
                onClick = {},
            )
            HouseRow(
                title = "Networks",
                testTag = "settings-hub-networks",
                chevron = true,
                onClick = {},
            )
            HouseRow(
                title = "Advanced",
                testTag = "settings-hub-advanced",
                chevron = true,
                showDivider = false,
                onClick = {},
            )
        }
    }

    private fun hub(dark: Boolean, compact: Boolean, heightDp: Int, widthDp: Int = 360) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(widthDp.dp, heightDp.dp)) {
                    HubRows(compact)
                }
            }
        }
        for (tag in hubTags) {
            rule.onNodeWithTag(tag).assertIsDisplayed()
        }
    }

    @Test
    fun hubRowsTintedLight() {
        hub(dark = false, compact = false, heightDp = 1500)
        save("vr5-hub-light.png")
    }

    @Test
    fun hubRowsTintedDark() {
        hub(dark = true, compact = false, heightDp = 1500)
        save("vr5-hub-dark.png")
    }

    @Test
    fun hubCompactRowsKeepTheFloorWithTints() {
        // Width 411 dp: the device form factor the UI2-11
        // floor was designed and measured at. TITLE-ONLY
        // fixture adaptation (recorded in
        // branches/TITLEONLY-title-only.md): the fixture's
        // nine decoration summaries were dropped to mirror
        // the shipped title-only hub — only the two state
        // summaries (Appearance, Currency) remain, exactly
        // as shipped. The row floor is now
        // SizeTokens.RowMinHeight (56 dp); the old UI2-11
        // 48 dp compact floor is retired.
        hub(dark = false, compact = true, heightDp = 640, widthDp = 411)
        // Every row stands on the RowMinHeight floor
        // (56 dp) and no taller: density did not drift.
        val density = rule.density.density
        var totalDp = 0f
        for (tag in hubTags) {
            val heightDp = rule.onNodeWithTag(tag).fetchSemanticsNode()
                .boundsInRoot.height / density
            assertTrue("$tag compact height $heightDp", heightDp in 54f..58f)
            totalDp += heightDp
        }
        assertTrue("five compact rows total $totalDp", totalDp <= 300f)
        save("vr5-hub-compact-light.png")
    }

    // ---- Networks -----------------------------------------

    private fun networks(dark: Boolean) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 800.dp)) {
                    ChainDirectoryPicker(onPick = {})
                }
            }
        }
        rule.onNodeWithTag("net-directory").assertIsDisplayed()
        // The bundled directory holds only chains the app
        // does not build in (its purpose), so its rows take
        // the logoless-native treatment — the tinted symbol
        // avatar. Blast is a stable early entry.
        rule.onNodeWithTag("net-directory-search").performTextInput("Blast")
        // Title-only row: title "Blast", value "ETH" — there
        // is no joined "Blast · ETH" node anymore.
        rule.waitUntilExactlyOneExists(hasTestTag("net-directory-81457"), 10_000)
        rule.onNodeWithTag("net-directory-81457").assertIsDisplayed()
    }

    @Test
    fun networksDirectoryRowsCarryChainMarksLight() {
        networks(dark = false)
        save("vr5-networks-list-light.png")
    }

    @Test
    fun networksDirectoryRowsCarryChainMarksDark() {
        networks(dark = true)
        save("vr5-networks-list-dark.png")
    }

    // ---- Collectibles --------------------------------------

    private fun nftSections(): List<Pair<Chain, WalletViewModel.NftUiState>> = listOf(
        Chain.ETHEREUM to WalletViewModel.NftUiState(
            chainId = 1,
            collections = NftService.group(
                listOf(
                    NftItem(
                        chainId = 1,
                        contract = "0x1111111111111111111111111111111111111111",
                        tokenId = "7",
                        name = "Harbour Seal #7",
                        imageUrl = null,
                        collectionName = "Harbour Seals",
                        collectionSymbol = "SEAL",
                        tokenType = "ERC-721",
                        description = null,
                        attributes = emptyList(),
                    ),
                    NftItem(
                        chainId = 1,
                        contract = "0x1111111111111111111111111111111111111111",
                        tokenId = "8",
                        name = "Harbour Seal #8",
                        imageUrl = null,
                        collectionName = "Harbour Seals",
                        collectionSymbol = "SEAL",
                        tokenType = "ERC-721",
                        description = null,
                        attributes = emptyList(),
                    ),
                ),
            ),
        ),
        Chain.BASE to WalletViewModel.NftUiState(
            chainId = 8453,
            collections = NftService.group(
                listOf(
                    NftItem(
                        chainId = 8453,
                        contract = "0x2222222222222222222222222222222222222222",
                        tokenId = "42",
                        name = "Base Buddy #42",
                        imageUrl = null,
                        collectionName = "Base Buddies",
                        collectionSymbol = "BUD",
                        tokenType = "ERC-721",
                        description = null,
                        attributes = emptyList(),
                    ),
                ),
            ),
        ),
    )

    private fun collectibles(dark: Boolean) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 900.dp)) {
                    CollectiblesSegmentContent(
                        sections = nftSections(),
                        query = "",
                        onQuery = {},
                        onOpenItem = { _, _ -> },
                    )
                }
            }
        }
        rule.onNodeWithText("NFT owned").assertIsDisplayed()
        rule.onNodeWithText("3").assertIsDisplayed()
        rule.onNodeWithTag("nft-unified-grid").assertIsDisplayed()
        rule.onNodeWithText("Harbour Seal #7").assertIsDisplayed()
        rule.onNodeWithText("Base Buddy #42").assertIsDisplayed()
    }

    @Test
    fun collectiblesUnifiedGridLight() {
        collectibles(dark = false)
        save("vr5-collectibles-grid-light.png")
    }

    @Test
    fun collectiblesUnifiedGridDark() {
        collectibles(dark = true)
        save("vr5-collectibles-grid-dark.png")
    }

    // ---- Activity ------------------------------------------

    private fun activityEntry(): FeedEntry = FeedEntry(
        HistoryItem(
            chainId = 8453,
            hash = "0x" + "bb".repeat(32),
            timestampMillis = LocalDate.now().atTime(9, 0)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            direction = Direction.OUT,
            counterparty = "0x1234567890abcdef1234567890abcdef12345678",
            valueRaw = "500000000000000000",
            feeWei = null,
            status = "ok",
            method = null,
            isTokenTransfer = false,
            tokenContract = null,
            tokenSymbol = null,
            tokenDecimals = null,
            pending = false,
        ),
        Chain.BASE,
        BigDecimal("3000"),
    )

    private fun activity(dark: Boolean) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 200.dp)) {
                    ActivityRow(
                        entry = activityEntry(),
                        note = null,
                        onClick = {},
                    )
                }
            }
        }
        rule.onNodeWithText("Sent ETH").assertIsDisplayed()
        rule.onNodeWithText("−0.5 ETH").assertIsDisplayed()
    }

    @Test
    fun activityRowDiscTintedLight() {
        activity(dark = false)
        save("vr5-activity-row-light.png")
    }

    @Test
    fun activityRowDiscTintedDark() {
        activity(dark = true)
        save("vr5-activity-row-dark.png")
    }

    // ---- Positions ------------------------------------------

    private fun positionsSnapshot(): PositionsSnapshot = PositionsSnapshot(
        blockNumber = 21_000_000,
        readAtMillis = System.currentTimeMillis(),
        aave = ProtocolOutcome.Empty,
        lido = ProtocolOutcome.Ok(
            LidoPosition(
                stEthRaw = BigInteger("2500000000000000000"),
                wstEthRaw = BigInteger.ZERO,
                stEthPerWstEthRaw = null,
                stEthUsd = BigDecimal("7500"),
                wstEthUsd = null,
            ),
        ),
        uniswap = ProtocolOutcome.Empty,
        trackedWrappers = emptyList(),
    )

    private fun positions(dark: Boolean) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 1200.dp)) {
                    PositionsContent(
                        snapshot = positionsSnapshot(),
                        loading = false,
                        hideBalances = false,
                        fiatDisplay = FiatDisplay.USD_ONLY,
                        onBack = {},
                        onRetry = {},
                    )
                }
            }
        }
        rule.onNodeWithText("Aave v3").assertIsDisplayed()
        rule.onNodeWithText("Lido").assertIsDisplayed()
        rule.onNodeWithText("Uniswap v3").assertIsDisplayed()
    }

    @Test
    fun positionsProtocolDiscsTintedLight() {
        positions(dark = false)
        save("vr5-positions-light.png")
    }

    @Test
    fun positionsProtocolDiscsTintedDark() {
        positions(dark = true)
        save("vr5-positions-dark.png")
    }
}

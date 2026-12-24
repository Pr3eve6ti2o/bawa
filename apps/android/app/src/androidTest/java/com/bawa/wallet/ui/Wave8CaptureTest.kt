package com.bawa.wallet.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.screens.AboutScreen
import com.bawa.wallet.ui.screens.HouseQuickAction
import com.bawa.wallet.ui.screens.ScanScreen
import com.bawa.wallet.ui.screens.SkeletonApprovalCards
import com.bawa.wallet.ui.screens.SkeletonAssetRows
import com.bawa.wallet.ui.screens.SkeletonChart
import com.bawa.wallet.ui.screens.SkeletonHistoryRows
import com.bawa.wallet.ui.screens.SkeletonLines
import com.bawa.wallet.ui.screens.SkeletonPositionCards
import com.bawa.wallet.ui.screens.SkeletonQuoteBlock
import com.bawa.wallet.ui.screens.SkeletonStatsGrid
import com.bawa.wallet.ui.screens.SkeletonTileGrid
import com.bawa.wallet.ui.screens.WatchBadge
import com.bawa.wallet.ui.screens.WatchOnlyNoticeContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave8 visual captures (mega 18h): About / More quick
 * actions / watch-only / skeletons / fields / segmented /
 * QR / Scan across 320/360/Nord-412/600/landscape,
 * font 1.0-2.0, light/dark/night. Fixtures only,
 * homepage untouched.
 */
class Wave8CaptureTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun phone(
        dark: Boolean = false,
        night: Boolean = false,
        width: Int = 412,
        height: Int = 915,
        fontScale: Float = 1f,
        content: @Composable () -> Unit,
    ) {
        rule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(2f, fontScale),
                LocalAnimatorScale provides 1f,
            ) {
                BawaWalletTheme(
                    darkTheme = dark,
                    nightTheme = night,
                ) {
                    Surface(
                        modifier = Modifier.size(width.dp, height.dp),
                    ) { content() }
                }
            }
        }
    }

    @Composable
    private fun padded(content: @Composable () -> Unit) {
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(Spacing.lg)
                .verticalScroll(rememberScrollState()),
        ) { content() }
    }

    @Test
    fun aboutNordLight() {
        phone { AboutScreen(onBack = {}, onSecurity = {}, onLicences = {}) }
        save("wave8-about-nord-light.png")
    }

    @Test
    fun aboutDark320Font20() {
        phone(dark = true, width = 320, height = 900, fontScale = 2f) {
            AboutScreen(onBack = {}, onSecurity = {}, onLicences = {})
        }
        save("wave8-about-dark-320-font20.png")
    }

    @Test
    fun aboutNight600() {
        phone(dark = true, night = true, width = 600, height = 960) {
            AboutScreen(onBack = {}, onSecurity = {}, onLicences = {})
        }
        save("wave8-about-night-600.png")
    }

    @Test
    fun moreQuickActions320Font13() {
        phone(width = 320, height = 700, fontScale = 1.3f) {
            padded {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    HouseQuickAction(
                        AppIcons.ReceiveOutline, "Receive", {},
                        enabled = true, modifier = Modifier.weight(1f),
                    )
                    HouseQuickAction(
                        AppIcons.QrCode, "Scan", {},
                        enabled = true, modifier = Modifier.weight(1f),
                    )
                    HouseQuickAction(
                        AppIcons.Clock, "Activity", {},
                        enabled = true, modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        save("wave8-more-quick-320-font13.png")
    }

    @Test
    fun watchOnlyDark360Font13() {
        phone(dark = true, width = 360, height = 800, fontScale = 1.3f) {
            padded {
                Row {
                    Text(
                        "Account 2",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.size(Spacing.sm))
                    WatchBadge()
                }
                Spacer(Modifier.height(Spacing.lg))
                WatchOnlyNoticeContent("Account 2")
            }
        }
        save("wave8-watch-dark-360-font13.png")
    }

    @Test
    fun skeletonRows320Light() {
        phone(width = 320, height = 900) {
            padded {
                SkeletonAssetRows(count = 3)
                Spacer(Modifier.height(Spacing.lg))
                SkeletonHistoryRows(count = 3)
            }
        }
        save("wave8-skeleton-rows-320-light.png")
    }

    @Test
    fun skeletonTilesChartDark600() {
        phone(dark = true, width = 600, height = 960) {
            padded {
                SkeletonChart()
                Spacer(Modifier.height(Spacing.lg))
                SkeletonTileGrid(count = 3)
            }
        }
        save("wave8-skeleton-tiles-dark-600.png")
    }

    @Test
    fun skeletonCardsNight360() {
        phone(dark = true, night = true, width = 360, height = 900) {
            padded {
                SkeletonStatsGrid()
                Spacer(Modifier.height(Spacing.lg))
                SkeletonQuoteBlock()
                Spacer(Modifier.height(Spacing.lg))
                SkeletonLines(count = 3)
                Spacer(Modifier.height(Spacing.lg))
                SkeletonApprovalCards(count = 1)
                Spacer(Modifier.height(Spacing.lg))
                SkeletonPositionCards(count = 1)
            }
        }
        save("wave8-skeleton-cards-night-360.png")
    }

    @Test
    fun fields320Font20Dark() {
        phone(dark = true, width = 320, height = 900, fontScale = 2f) {
            padded {
                HouseField(
                    value = "0x1234",
                    onValueChange = {},
                    label = "Recipient",
                    error = "Check this address",
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(Spacing.lg))
                HouseField(
                    value = "",
                    onValueChange = {},
                    label = "Amount",
                    reserveSupportingSlot = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(Spacing.lg))
                HouseField(
                    value = "Locked",
                    onValueChange = {},
                    label = "Network",
                    enabled = false,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        save("wave8-fields-dark-320-font20.png")
    }

    @Test
    fun segmentedScrollable320() {
        val networks = listOf(
            "Ethereum", "Base", "Arbitrum", "Optimism",
            "Polygon", "BNB Chain", "Avalanche", "Solana",
        )
        phone(width = 320, height = 700) {
            padded {
                SlidingSegmentedControl(
                    items = networks,
                    selected = "Avalanche",
                    onSelect = {},
                    scrollable = true,
                    modifier = Modifier.fillMaxWidth(),
                ) { item, active ->
                    Text(
                        item,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(
                            horizontal = Spacing.md,
                            vertical = Spacing.sm,
                        ),
                    )
                }
            }
        }
        save("wave8-segmented-320.png")
    }

    @Test
    fun houseQrNordLight() {
        val mark = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        Canvas(mark).drawCircle(
            100f, 100f, 90f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(98, 126, 234)
            },
        )
        phone {
            padded {
                HouseQr(
                    payload = "ethereum:0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
                    mark = mark,
                    contentDescription = "Receive QR code",
                    modifier = Modifier.size(256.dp),
                )
            }
        }
        save("wave8-qr-nord-light.png")
    }

    @Test
    fun scanLandscapeNight() {
        phone(dark = true, night = true, width = 800, height = 360) {
            ScanScreen(onScanned = {}, onBack = {})
        }
        save("wave8-scan-landscape-night.png")
    }
}

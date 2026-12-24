package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.ui.screens.PriceChart
import com.bawa.wallet.ui.screens.ScrubbableChart
import com.bawa.wallet.ui.screens.SkeletonChart
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

/**
 * Mega token-chart captures: sparse CELO-like series (dashed
 * bridges, no floating dots), young 2-point pump series
 * (full-width span), dense series, loading skeleton anatomy.
 * Nord geometry, light + dark.
 */
class TokenChartCaptureTest {

    @get:Rule
    val rule = createComposeRule()

    private fun phone(dark: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, 1f)) {
                BawaWalletTheme(darkTheme = dark) {
                    Surface(modifier = Modifier.size(412.dp, 915.dp)) {
                        Column(modifier = Modifier.padding(Spacing.lg)) {
                            content()
                        }
                    }
                }
            }
        }
    }

    private fun sparseCelo(): List<ChartPoint> {
        val t0 = 1_700_000_000L
        val offsets = listOf(
            0L, 900, 1800, 2700, 18000, 18900, 43200, 44100,
            45000, 72000, 72900, 73800, 74700, 75600,
        )
        val prices = listOf(
            "0.047", "0.048", "0.0475", "0.049", "0.050", "0.0495",
            "0.048", "0.047", "0.0485", "0.0505", "0.050", "0.049",
            "0.0502", "0.0507",
        )
        return offsets.zip(prices).map { (o, p) ->
            ChartPoint(t0 + o, BigDecimal(p))
        }
    }

    @Test
    fun captureSparseCeloDashedBridges() {
        phone {
            Text("CELO 24h sparse")
            PriceChart(
                points = sparseCelo(),
                timeWeighted = true,
                gapAware = true,
                bucketStepSeconds = 900L,
                spanSeconds = sparseCelo().last().epochSeconds -
                    sparseCelo().first().epochSeconds,
            )
            Spacer(Modifier.height(Spacing.lg))
            Text("Young pump token, 2 points")
            ScrubbableChart(
                points = listOf(
                    ChartPoint(1_700_000_000L, BigDecimal("0.00000035")),
                    ChartPoint(1_700_000_060L, BigDecimal("0.00000070")),
                ),
                candles = emptyList(),
                showCandles = false,
                range = ChartRange.H24,
                fiatCurrency = FiatCurrency.USD,
                fxRate = BigDecimal.ONE,
            )
            Spacer(Modifier.height(Spacing.lg))
            Text("Loading")
            SkeletonChart()
        }
        saveRootCapture(rule, "token-chart-sparse-young-skeleton-light.png")
    }

    @Test
    fun captureSparseCeloDark() {
        phone(dark = true) {
            Text("CELO 24h sparse")
            ScrubbableChart(
                points = sparseCelo(),
                candles = emptyList(),
                showCandles = false,
                range = ChartRange.H24,
                fiatCurrency = FiatCurrency.USD,
                fxRate = BigDecimal.ONE,
            )
        }
        saveRootCapture(rule, "token-chart-sparse-dark.png")
    }
}

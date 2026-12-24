package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.engine.SeedMaterial
import com.bawa.wallet.nonevm.TonStonSwap
import com.bawa.wallet.nonevm.TonWalletSigner
import com.bawa.wallet.nonevm.TonWalletVersion
import com.bawa.wallet.swap.CrossQuote
import com.bawa.wallet.swap.CrossSource
import com.bawa.wallet.swap.ImpactLevel
import com.bawa.wallet.swap.StonFiClient
import com.bawa.wallet.ui.screens.HousePrimaryButton
import com.bawa.wallet.ui.screens.SwapQuoteBanners
import com.bawa.wallet.ui.screens.SwapRouteRow
import com.bawa.wallet.ui.screens.SwipeToConfirm
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Executable-autoroutes captures + STON.fi sign-test.
 * Real components: cross route rows (gas.zip Best,
 * Relay, LI.FI), estimate banner + ack gate, tap +
 * swipe. Sign-test: public test mnemonic only, locally
 * built STON.fi body signed via WalletCore
 * customPayload and decode-back verified. Nothing
 * broadcast, no real funds.
 */
class AutoroutesCaptureTest {
    @get:Rule val rule = createComposeRule()
    private fun save(name: String) = saveRootCapture(rule, name)

    private fun phone(
        dark: Boolean = false, night: Boolean = false,
        width: Int = 412, height: Int = 915, fontScale: Float = 1f,
        content: @Composable () -> Unit,
    ) {
        rule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(2f, fontScale),
                LocalAnimatorScale provides 1f,
            ) {
                BawaWalletTheme(darkTheme = dark, nightTheme = night) {
                    Surface(modifier = Modifier.size(width.dp, height.dp)) {
                        content()
                    }
                }
            }
        }
    }

    @Composable private fun routes() {
        Column(
            modifier = Modifier.fillMaxSize().padding(Spacing.lg)
                .verticalScroll(rememberScrollState()),
        ) {
            SwapRouteRow(
                toolName = "gas.zip", receiveText = "0.009989 ETH",
                viaText = "Base → Arbitrum · estimate",
                usdText = "$15.62", best = true, selected = true,
                tag = "autoroute-gaszip",
            ) {}
            Spacer(Modifier.height(Spacing.sm))
            SwapRouteRow(
                toolName = "Relay", receiveText = "0.009984 ETH",
                viaText = "Base → Arbitrum",
                usdText = "$15.61", best = false, selected = false,
                tag = "autoroute-relay",
            ) {}
            Spacer(Modifier.height(Spacing.sm))
            SwapRouteRow(
                toolName = "LI.FI", receiveText = "0.009966 ETH",
                viaText = "Base → Arbitrum",
                usdText = "$15.52", best = false, selected = false,
                tag = "autoroute-lifi",
            ) {}
            Spacer(Modifier.height(Spacing.lg))
            SwapQuoteBanners(
                impactText = null, impactLevel = ImpactLevel.NONE,
                ceilingText = null, feeShareText = null,
                severeAck = false, onSevereAck = {},
                estimateOnly = true, estimateAck = false,
                onEstimateAck = {},
            )
            Spacer(Modifier.height(Spacing.lg))
            HousePrimaryButton(
                label = "Confirm swap", enabled = false,
                testTag = "autoroute-confirm",
            ) {}
            Spacer(Modifier.height(Spacing.sm))
            SwipeToConfirm(
                label = "Swipe to confirm swap", armed = false,
                onConfirm = {}, testTagPrefix = "autoroute-swipe",
            )
        }
    }

    @Test fun routesNordLight() {
        phone { routes() }; save("autoroutes-routes-nord-light.png")
    }
    @Test fun routesDark320Font13() {
        phone(dark = true, width = 320, height = 1000, fontScale = 1.3f) {
            routes()
        }; save("autoroutes-routes-dark-320-font13.png")
    }
    @Test fun routesDark320Font20() {
        phone(dark = true, width = 320, height = 1200, fontScale = 2f) {
            routes()
        }; save("autoroutes-routes-dark-320-font20.png")
    }
    @Test fun routesNight360Font13() {
        phone(dark = true, night = true, width = 360, fontScale = 1.3f) {
            routes()
        }; save("autoroutes-routes-night-360-font13.png")
    }
    @Test fun routesLandscapeLight() {
        phone(width = 800, height = 500) { routes() }
        save("autoroutes-routes-landscape-light.png")
    }
    @Test fun routesLight600Font20() {
        phone(width = 600, height = 1100, fontScale = 2f) { routes() }
        save("autoroutes-routes-light-600-font20.png")
    }

    @Test fun stonSignTestDecodeBack() {
        val mnemonic = SeedMaterial(
            List(23) { "abandon" }.joinToString(" ") + " art", "",
        )
        val owner = KeyEngine.tonAddress(mnemonic, 0)
        val router = "EQB3ncyBUTjZUA5EnFKR5_EnOMI9V1tTEAAPaiU71gc4TiUt"
        val ptonWallet =
            "EQARULUYsmJq1RiZ-YiH-IJLcAZUVkVff-KBPwEmmaQGH6aC"
        val askWallet =
            "EQBO7JIbnU1WoNlGdgFtScJrObHXkBp-FT5mAz8UagiG9KQR"
        val cross = CrossQuote(
            source = CrossSource.STONFI, fromChainId = null,
            toChainId = null, fromNetwork = "TON", toNetwork = "TON",
            fromSymbol = "TON", toSymbol = "USDT",
            fromAmount = BigInteger("1000000000"),
            toAmount = BigInteger("762125"),
            toAmountMin = BigInteger("754503"),
            toAmountUsd = null, gasCostUsd = null,
            feesOnTopUsd = BigDecimal.ZERO, via = "STON.fi",
            executable = true,
        )
        val quote = StonFiClient.Quote(
            cross = cross, routerAddress = router, poolAddress = null,
            feePercent = BigDecimal("0.003"),
            priceImpact = BigDecimal("0.000001"),
            forwardGasNano = BigInteger("185000000"),
            estimatedGasNano = BigInteger("45000000"),
            routerMajor = 1, routerMinor = 0,
            routerType = "ConstantProduct", routerLocked = false,
            ptonWalletAddress = ptonWallet,
            offerJettonWallet = ptonWallet,
            askJettonWallet = askWallet,
            gasBudgetNano = BigInteger("300000000"),
        )
        val plan = TonStonSwap.buildPlan(
            quote, owner, offerIsNative = true, askIsNative = false,
            userOfferWallet = null, verifiedAskWallet = askWallet,
            queryId = 424242L,
            nowSec = System.currentTimeMillis() / 1000,
        )
        val signed = TonWalletSigner.signCustomBody(
            mnemonic = mnemonic, accountIndex = 0,
            version = TonWalletVersion.V4R2,
            destAddress = plan.destAddress,
            amountNano = plan.attachedNano,
            bodyBocBase64 = plan.bodyBocBase64,
            sequenceNumber = 0,
            expireAt = System.currentTimeMillis() / 1000 + 60,
        )
        assertEquals(owner, signed.fromAddress)
        assertTrue(signed.txHash.isNotBlank())
        // Decode-back: exactly one internal message with
        // the planned dest/value/body inside the signed
        // external message.
        TonStonSwap.verifySigned(signed.signedBocBase64, owner, plan)
        println(
            "STON sign-test owner=$owner hash=${signed.txHash} " +
                "dest=${plan.destAddress} attached=${plan.attachedNano}",
        )
    }
}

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
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.swap.PickerOption
import com.bawa.wallet.swap.SwapTokenKey
import com.bawa.wallet.ui.screens.HouseSelectorRow
import com.bawa.wallet.ui.screens.LicenceDetailSheetContent
import com.bawa.wallet.ui.screens.MoneyFigure
import com.bawa.wallet.ui.screens.SwapTokenPickerContent
import com.bawa.wallet.ui.screens.WatchAddFormContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import java.math.BigDecimal
import java.math.BigInteger
import org.junit.Rule
import org.junit.Test

/**
 * Wave16 visual captures (mega 18h): picker chips wrap +
 * placeholder, MoneyFigure extreme unit stack, selector/
 * watch/licence body strength — Nord light, dark 320dp
 * font1.3/2.0, night 360dp, landscape, 600dp font2.0.
 * Fixtures only, homepage untouched. Licence fixture is
 * NOT nested in a scroll column (wave14 crash lesson).
 */
class Wave16CaptureTest {
    @get:Rule val rule = createComposeRule()
    private fun save(name: String) = saveRootCapture(rule, name)
    private fun phone(dark: Boolean = false, night: Boolean = false,
        width: Int = 412, height: Int = 915, fontScale: Float = 1f,
        content: @Composable () -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, fontScale),
                LocalAnimatorScale provides 1f) {
                BawaWalletTheme(darkTheme = dark, nightTheme = night) {
                    Surface(modifier = Modifier.size(width.dp, height.dp)) { content() }
                }
            }
        }
    }
    @Composable private fun padded(content: @Composable () -> Unit) {
        Column(modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .verticalScroll(rememberScrollState())) { content() }
    }
    @Composable private fun picker() {
        padded {
            SwapTokenPickerContent(
                options = listOf(1L, 8453L, 42161L, 10L, 137L, 56L).map { id ->
                    PickerOption(SwapTokenKey(id, null), "ETH", "Ethereum", 18, true,
                        BigInteger("1500000000000000000"), BigDecimal("4500.00"))
                } + PickerOption(SwapTokenKey(1, "0x000000000000000000000000000000000000dEaD"),
                    "VERYLONGMEMECOIN", "Very Long Meme Coin", 18, false,
                    BigInteger("123456789000000000000000"), null),
                addressChain = Chain.ETHEREUM, allowAddressEntry = true,
                onPick = {}, onPickAddress = { _, _ -> },
            )
        }
    }
    @Composable private fun figures() {
        padded {
            MoneyFigure(figure = "1,234,567.89", muted = false, unit = "VERYLONGMEMECOIN")
            Spacer(Modifier.height(Spacing.lg))
            MoneyFigure(figure = "0.000000123456", muted = false, unit = "VERYLONGMEMECOIN")
            Spacer(Modifier.height(Spacing.lg))
            HouseSelectorRow(title = "Network", value = "Send on Ethereum only") {}
            Spacer(Modifier.height(Spacing.lg))
            WatchAddFormContent(input = "0xF278", name = "",
                message = "That address is already watched on this device.",
                onInputChange = {}, onNameChange = {}, onAdd = {})
        }
    }
    @Composable private fun licence() {
        LicenceDetailSheetContent(
            entry = LicencesPolicy.ENTRIES.first(),
            text = "Permission is hereby granted, free of charge, to any person " +
                "obtaining a copy of this software and associated documentation " +
                "files, to deal in the software without restriction.",
        )
    }
    @Test fun pickerNordLight() { phone { picker() }; save("wave16-picker-nord-light.png") }
    @Test fun pickerDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){picker()}; save("wave16-picker-dark-320-font20.png") }
    @Test fun pickerNight360Font13() { phone(dark=true,night=true,width=360,fontScale=1.3f){picker()}; save("wave16-picker-night-360-font13.png") }
    @Test fun figuresNordLight() { phone { figures() }; save("wave16-figures-nord-light.png") }
    @Test fun figuresDark320Font13() { phone(dark=true,width=320,height=1000,fontScale=1.3f){figures()}; save("wave16-figures-dark-320-font13.png") }
    @Test fun figuresDark320Font20() { phone(dark=true,width=320,height=1100,fontScale=2f){figures()}; save("wave16-figures-dark-320-font20.png") }
    @Test fun figuresNight600Font20() { phone(dark=true,night=true,width=600,height=1000,fontScale=2f){figures()}; save("wave16-figures-night-600-font20.png") }
    @Test fun licenceLandscapeNight() { phone(dark=true,night=true,width=800,height=420){licence()}; save("wave16-licence-landscape-night.png") }
    @Test fun pickerLandscapeLight() { phone(width=800,height=420){picker()}; save("wave16-picker-landscape-light.png") }
}

package com.bawa.wallet.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.theme.HubTint
import com.bawa.wallet.ui.theme.HubTintColors
import com.bawa.wallet.ui.theme.Spacing

/**
 * C2 (Bawa, 20 Dec 2026): Additional features holds ONLY
 * the Mini features sub-section — Send to many, News,
 * Positions and NFTs, each on/off, all on by default. The
 * other extras removed on 15 Dec stay removed; nothing else
 * belongs on this screen. Title-only rows; the switch is the
 * state and announces on/off.
 */
@Composable
fun AdditionalFeaturesScreen(
    vm: WalletViewModel,
    onBack: () -> Unit,
) {
    val features by vm.miniFeatures.collectAsState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg, vertical = Spacing.lg)
            .testTag("additional-features-screen"),
    ) {
        HouseTopBar(
            title = stringResource(R.string.more_additional_features),
            onBack = onBack,
        )
        Spacer(Modifier.height(Spacing.md))
        HouseSectionLabel(stringResource(R.string.mini_features))
        Spacer(Modifier.height(Spacing.sm))
        HouseGroupCard {
            DefenseToggleRow(
                title = stringResource(R.string.send_to_many),
                checked = features.sendToMany,
                tag = "mini-send-to-many",
                icon = AppIcons.SendOutline,
                iconColor = HubTintColors.baseFor(HubTint.INDIGO),
            ) { vm.setMiniSendToMany(it) }
            DefenseToggleRow(
                title = stringResource(R.string.discover_learn),
                checked = features.news,
                tag = "mini-news",
                icon = AppIcons.ExploreOutline,
                iconColor = HubTintColors.baseFor(HubTint.TEAL),
            ) { vm.setMiniNews(it) }
            DefenseToggleRow(
                title = stringResource(R.string.common_positions),
                checked = features.positions,
                tag = "mini-positions",
                icon = AppIcons.ChartBar,
                iconColor = HubTintColors.baseFor(HubTint.INDIGO),
            ) { vm.setMiniPositions(it) }
            DefenseToggleRow(
                title = stringResource(R.string.nav_nfts),
                checked = features.nfts,
                tag = "mini-nfts",
                divider = false,
                icon = AppIcons.Collectibles,
                iconColor = HubTintColors.baseFor(HubTint.VIOLET),
            ) { vm.setMiniNfts(it) }
        }
        Spacer(Modifier.height(Spacing.xl))
    }
}

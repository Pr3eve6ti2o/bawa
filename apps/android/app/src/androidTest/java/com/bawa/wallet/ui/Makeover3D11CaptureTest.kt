package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.ChainDirectoryPicker
import com.bawa.wallet.ui.screens.HouseGroupCard
import com.bawa.wallet.ui.screens.HouseQuickAction
import com.bawa.wallet.ui.screens.HouseRow
import com.bawa.wallet.ui.screens.HouseSearchField
import com.bawa.wallet.ui.screens.HouseSelectChip
import com.bawa.wallet.ui.screens.HouseSelectorRow
import com.bawa.wallet.ui.screens.HouseTopBar
import com.bawa.wallet.ui.screens.PositionsContent
import com.bawa.wallet.ui.screens.SettingsScreen
import com.bawa.wallet.ui.screens.SkeletonApprovalCards
import com.bawa.wallet.ui.screens.SkeletonTileGrid
import com.bawa.wallet.ui.screens.SwapReceiveFigure
import com.bawa.wallet.ui.screens.TokenIconWithBadge
import com.bawa.wallet.ui.theme.Spacing
import java.io.File
import org.junit.Rule
import org.junit.Test

/**
 * MAKEOVER III Step 4 D11: final-polish recapture.
 *
 * The real-app tour is blocked honestly: the emulator
 * reverted to an older snapshot wallet (D10 rehearsal
 * note) whose password neither fixture knows, and D11
 * does not clear the wallet, create/import a wallet, or
 * use any mnemonic to get past it. These are therefore
 * labelled fixture captures of the real composables at
 * phone size (the D7 fixture pattern), light theme, with
 * public/example data only. Nothing broadcast, no keys.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3D11CaptureTest {
    @get:Rule
    val rule = androidx.compose.ui.test.junit4.createComposeRule()

    private fun save(name: String) {
        val ctx = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext
        val dir = ctx.getExternalFilesDir(null) ?: return
        val roots = rule.onAllNodes(isRoot())
        val bitmap = roots[0].captureToImage()
        File(dir, name).outputStream().use { out ->
            bitmap.asAndroidBitmap()
                .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
        android.util.Log.i("M3D11", "SAVED $name")
    }

    private fun phone(
        content: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        rule.setContent {
            com.bawa.wallet.ui.theme.BawaWalletTheme(
                darkTheme = false,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) { content() }
            }
        }
        rule.waitForIdle()
        Thread.sleep(900)
    }

    private fun vm(): WalletViewModel = WalletViewModel(
        androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext.applicationContext
            as com.bawa.wallet.WalletApplication,
    )

    @Test fun capturePositions() {
        fun chain(kind: String, name: String, symbol: String) =
            CosmosStakingChainUi(
                kind = kind, name = name, symbol = symbol,
                decimals = 6, delegations = emptyList(),
                rewardsRaw = java.math.BigDecimal.ZERO,
                failed = false,
            )
        phone {
            PositionsContent(
                snapshot = com.bawa.wallet.positions.PositionsSnapshot(
                    blockNumber = 21_483_902L,
                    readAtMillis = System.currentTimeMillis(),
                    aave = com.bawa.wallet.positions.ProtocolOutcome.Empty,
                    lido = com.bawa.wallet.positions.ProtocolOutcome.Empty,
                    uniswap = com.bawa.wallet.positions.ProtocolOutcome.Empty,
                    trackedWrappers = emptyList(),
                ),
                loading = false,
                hideBalances = false,
                fiatDisplay = FiatDisplay.USD_ONLY,
                onBack = {},
                onRetry = {},
                cosmosStaking = CosmosStakingUi(
                    accountIndex = 0,
                    loading = false,
                    chains = listOf(
                        chain("ATOM", "Cosmos Hub", "ATOM"),
                        chain("OSMO", "Osmosis", "OSMO"),
                        chain("TIA", "Celestia", "TIA"),
                        chain("INJ", "Injective", "INJ"),
                        chain("SEI", "Sei (Cosmos)", "SEI"),
                    ),
                ),
                cosmosActionsEnabled = true,
            )
        }
        save("after-d11-positions.png")
    }

    @Test fun captureSettingsHub() {
        phone { SettingsScreen(vm = vm(), onBack = {}) }
        save("after-d11-settings-hub.png")
    }

    @Test fun captureNetworks() {
        phone {
            Column(
                modifier = Modifier.fillMaxSize()
                    .padding(horizontal = Spacing.lg)
                    .verticalScroll(rememberScrollState()),
            ) {
                HouseTopBar(title = "Networks", onBack = {})
                Text(
                    "Add network",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(Spacing.sm))
                ChainDirectoryPicker(onPick = {})
            }
        }
        save("after-d11-settings-networks.png")
    }

    @Test fun captureSearchDiscs() {
        phone {
            Column(
                modifier = Modifier.fillMaxSize()
                    .padding(horizontal = Spacing.lg),
            ) {
                HouseTopBar(title = "Search", onBack = {})
                HouseSearchField(
                    value = "",
                    onValueChange = {},
                    placeholder = "Search tokens, activity, contacts…",
                )
                Spacer(Modifier.height(Spacing.lg))
                Text(
                    "Your tokens",
                    style = MaterialTheme.typography.titleMedium,
                )
                HouseRow(
                    title = "Unichain", value = "0 ETH", valueMono = true,
                    showDivider = true,
                    leading = {
                        TokenIconWithBadge("ETH", 130L, null)
                    },
                )
                HouseRow(
                    title = "Monad", value = "0 MON", valueMono = true,
                    showDivider = true,
                    leading = {
                        TokenIconWithBadge("MON", 143L, null)
                    },
                )
                HouseRow(
                    title = "Sonic", value = "0 S", valueMono = true,
                    showDivider = true,
                    leading = {
                        TokenIconWithBadge("S", 146L, null)
                    },
                )
            }
        }
        save("after-d11-search.png")
    }

    @Test fun captureTokenActions() {
        phone {
            Column(
                modifier = Modifier.fillMaxSize()
                    .padding(horizontal = Spacing.lg),
            ) {
                HouseTopBar(title = "Ethereum", onBack = {})
                Spacer(Modifier.height(Spacing.xl))
                HouseGroupCard {
                    Text(
                        "Your position  0 ETH",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Spacer(Modifier.height(Spacing.lg))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    HouseQuickAction(
                        icon = com.bawa.wallet.ui.icons.AppIcons.SendOutline,
                        label = "Send", onClick = {}, enabled = false,
                        modifier = Modifier.weight(1f),
                    )
                    HouseQuickAction(
                        icon = com.bawa.wallet.ui.icons.AppIcons.SwapOutline,
                        label = "Swap", onClick = {}, enabled = true,
                        modifier = Modifier.weight(1f),
                    )
                    HouseQuickAction(
                        icon = com.bawa.wallet.ui.icons.AppIcons.ReceiveOutline,
                        label = "Receive", onClick = {}, enabled = true,
                        modifier = Modifier.weight(1f),
                    )
                    HouseQuickAction(
                        icon = com.bawa.wallet.ui.icons.AppIcons.MoreVertOutline,
                        label = "More", onClick = {}, enabled = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    "No balance to send",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        save("after-d11-token.png")
    }

    @Test fun captureSwap() {
        phone {
            Column(
                modifier = Modifier.fillMaxSize()
                    .padding(horizontal = Spacing.lg),
            ) {
                Text(
                    "Swap",
                    style = MaterialTheme.typography.headlineMedium,
                )
                Spacer(Modifier.height(Spacing.lg))
                HouseGroupCard {
                    Text(
                        "You receive",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    HouseSelectorRow(
                        title = "USDC",
                        value = "USDC · Ethereum",
                        onClick = {},
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    SwapReceiveFigure(
                        formattedFigure = null,
                        freshness = com.bawa.wallet.swap
                            .QuoteFreshness.State.FRESH,
                    )
                }
            }
        }
        save("after-d11-swap.png")
    }



    @Test fun captureApprovalsSkeleton() {
        phone {
            Column(
                modifier = Modifier.fillMaxSize()
                    .padding(horizontal = Spacing.lg),
            ) {
                HouseTopBar(title = "Token approvals", onBack = {})
                Text(
                    "Checking Ethereum…",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(Spacing.md))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    HouseSelectChip(
                        label = "Ethereum", selected = true, onClick = {},
                    )
                    HouseSelectChip(
                        label = "Base", selected = false, onClick = {},
                    )
                    HouseSelectChip(
                        label = "Arbitrum One", selected = false,
                        onClick = {},
                    )
                }
                Spacer(Modifier.height(Spacing.md))
                SkeletonApprovalCards()
            }
        }
        save("after-d11-settings-approvals.png")
    }

    @Test fun captureCollectiblesSkeleton() {
        phone {
            Column(
                modifier = Modifier.fillMaxSize()
                    .padding(horizontal = Spacing.lg),
            ) {
                HouseTopBar(title = "Collectibles", onBack = {})
                HouseSearchField(
                    value = "",
                    onValueChange = {},
                    placeholder = "Search collectibles",
                )
                Spacer(Modifier.height(Spacing.lg))
                SkeletonTileGrid()
            }
        }
        save("after-d11-collectibles.png")
    }

    @Test fun captureAccounts() {
        phone {
            com.bawa.wallet.ui.screens.AccountsContent(
                accounts = listOf(
                    AccountUi(
                        index = 0, name = "Account 1",
                        address = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
                    ),
                ),
                selectedIndex = 0,
                onSelect = {},
                onAdd = {},
                onRename = { _, _ -> },
                onBack = {},
                watchAccounts = listOf(
                    WatchAccountUi(
                        id = "watch-1", name = "Cold storage",
                        address = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
                        ensName = null,
                    ),
                ),
            )
        }
        save("after-d11-accounts.png")
    }
}

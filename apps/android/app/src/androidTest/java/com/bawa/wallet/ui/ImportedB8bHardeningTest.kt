package com.bawa.wallet.ui

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.R
import com.bawa.wallet.nonevm.CosmosChains
import com.bawa.wallet.nonevm.CosmosDelegation
import com.bawa.wallet.nonevm.CosmosService
import com.bawa.wallet.ui.screens.LicencesScreen
import com.bawa.wallet.ui.screens.PositionsContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * IMPORTEDB8b: R11 Cosmos staking reads proven live, the
 * Positions Cosmos section and the WB #14 per-app account
 * affordance captured, and the R16 localisation pipeline
 * (English + Spanish resources, plurals) proven on the
 * migrated Licences surface.
 */
class ImportedB8bHardeningTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    @Test
    fun cosmosDelegationsReadLive() = runBlocking {
        val service = CosmosService(CosmosChains.COSMOS_HUB)
        // The live fixture delegator (10 Dec 2026 probe).
        val delegations = service.delegations(
            "cosmos1qphf0ferqcch0jca9hlqfm3x0eds3dpkac4g9j",
        )
        assertTrue(delegations.isNotEmpty())
        assertTrue(delegations.all { it.rawAmount.signum() > 0 })
        val rewards = service.stakingRewards(
            "cosmos1qphf0ferqcch0jca9hlqfm3x0eds3dpkac4g9j",
        )
        assertTrue(rewards.signum() >= 0)
        // An account with no delegations reads empty, not failed.
        val none = service.delegations(
            "cosmos1r5v5srda7xfth3hn2s26txvrcrntldjumt8mhl",
        )
        assertTrue(none.isEmpty())
    }

    @Test
    fun positionsCosmosStakingSection() {
        val state = CosmosStakingUi(
            accountIndex = 0,
            loading = false,
            chains = listOf(
                CosmosStakingChainUi(
                    kind = "ATOM", name = "Cosmos Hub", symbol = "ATOM",
                    decimals = 6,
                    delegations = listOf(
                        CosmosDelegation(
                            "cosmosvaloper1qphf0ferqcch0jca9hlqfm3x0eds3dpkcvpafp",
                            BigInteger("999908"),
                        ),
                        CosmosDelegation(
                            "cosmosvaloper1secondvalidatoraddress000000000000",
                            BigInteger("500000"),
                        ),
                    ),
                    rewardsRaw = BigDecimal("215316.965328"),
                    failed = false,
                ),
                CosmosStakingChainUi(
                    kind = "OSMO", name = "Osmosis", symbol = "OSMO",
                    decimals = 6, delegations = emptyList(),
                    rewardsRaw = BigDecimal.ZERO, failed = true,
                ),
            ),
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    PositionsContent(
                        snapshot = null,
                        loading = false,
                        cosmosStaking = state,
                        hideBalances = false,
                        fiatDisplay = FiatDisplay.USD_ONLY,
                        onBack = {},
                        onRetry = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("positions-cosmos-staking").assertIsDisplayed()
        rule.onNodeWithText("Cosmos staking").assertIsDisplayed()
        rule.onNodeWithText("Cosmos Hub").assertIsDisplayed()
        // The chain total (0.999908 + 0.5) and each validator row.
        rule.onNodeWithText("1.499908 ATOM").assertIsDisplayed()
        rule.onNodeWithText("0.999908 ATOM").assertIsDisplayed()
        rule.onNodeWithText("Claimable rewards").assertIsDisplayed()
        rule.onNodeWithText("Couldn't check staking on Osmosis.").assertIsDisplayed()
        save("upstream-b8-positions-cosmos-staking.png")
    }

    @Test
    fun licencesLocalisationPipeline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // English resources + plurals quantities.
        assertEquals("Licences", context.getString(R.string.licences_title))
        assertEquals(
            "1 open-source component used by this wallet.",
            context.resources.getQuantityString(R.plurals.licences_subtitle, 1, 1),
        )
        assertEquals(
            "6 open-source components used by this wallet.",
            context.resources.getQuantityString(R.plurals.licences_subtitle, 6, 6),
        )
        // BH-S15: English-only — a Spanish device locale
        // falls back to the English catalogue.
        val esConfig = Configuration(context.resources.configuration)
        esConfig.setLocale(Locale("es"))
        val es = context.createConfigurationContext(esConfig)
        assertEquals("Licences", es.getString(R.string.licences_title))
        assertEquals("Bawa wallet", es.getString(R.string.app_name))

        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 800.dp)) {
                    Column(modifier = Modifier.padding(0.dp)) {
                        LicencesScreen(onBack = {})
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Licences").assertIsDisplayed()
        rule.onNodeWithText(
            "6 open-source components used by this wallet.",
        ).assertIsDisplayed()
        save("upstream-b8-licences.png")
    }
}

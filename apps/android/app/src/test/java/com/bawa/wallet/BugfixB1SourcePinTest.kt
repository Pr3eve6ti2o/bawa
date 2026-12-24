package com.bawa.wallet

import com.bawa.wallet.ui.DataRecipientsPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * BUGFIX B1 source pins for the items whose behaviour is a
 * composition/source property rather than a pure function:
 * settings draft persistence (RSRCH-265), the removed
 * generic API-key form (CORE-054/059/159), and the
 * data-recipients reconciliation (CORE-062).
 */
class BugfixB1SourcePinTest {

    private fun mainFile(relative: String): String = listOf(
        File("app/src/main/java/com/bawa/wallet/$relative"),
        File("src/main/java/com/bawa/wallet/$relative"),
    ).first { it.isFile }.readText()

    @Test
    fun rpcImportDraftSurvivesBackNavigationSecretsDoNot() {
        val settings = mainFile("ui/screens/Settings.kt")
        // SA-18: RPC import text can embed provider keys — plain remember only.
        assertTrue(settings.contains("var importText by remember {"))
        assertFalse(settings.contains("var importText by rememberSaveable"))
        assertTrue(settings.contains("var showImport by rememberSaveable"))
        assertTrue(settings.contains("var bookName by rememberSaveable"))
        assertTrue(settings.contains("var netName by rememberSaveable"))
        // Credential fields stay plain remember — a saved-state
        // bundle must never carry a password or phrase draft.
        for (secret in listOf(
            "currentPassword", "newPassword", "revealPassword",
            "backupPassword", "walletPassword", "confirmPassword",
        )) {
            assertFalse(
                "$secret must not be rememberSaveable",
                settings.contains("var $secret by rememberSaveable"),
            )
        }
    }

    @Test
    fun genericApiKeyFormIsGone() {
        val settings = mainFile("ui/screens/Settings.kt")
        assertFalse(settings.contains("Save key"))
        assertFalse(settings.contains("Service name (e.g. Etherscan)"))
        assertFalse(settings.contains("settings_no_api_keys_needed"))
        // No consumed key remains anywhere in the ViewModel.
        val vm = mainFile("ui/WalletViewModel.kt")
        assertFalse(vm.contains("PROJECT_ID_KEY"))
    }

    @Test
    fun dataRecipientsNameEveryContactedCategory() {
        val titles = DataRecipientsPolicy.RECIPIENTS.map { it.title }
        for (title in listOf(
            "No developer server", "Blockchain RPC operators",
            "Block explorers and indexers", "Price and market sources",
            "Swap aggregators", "Address screening", "Name services",
            "Token icons",
            "Currency exchange rates", "Collectible images and metadata",
            "News articles", "DApp icons", "Links you open",
        )) {
            assertTrue(title, titles.contains(title))
        }
        val all = DataRecipientsPolicy.RECIPIENTS.joinToString(" ") { it.detail }
        // Hosts/categories found by grepping app/src/main
        // (CORE-062) that were previously unnamed.
        for (named in listOf(
            // CMP-02: the second swap source is named too.
            "aggregator-api.kyberswap.com",
            "open.er-api.com", "ipfs.io", "arweave.net",
            "raw.githubusercontent.com", "Stellar Horizon",
            "CoinDesk", "Cointelegraph", "Ethereum Foundation",
            "wallet's browser",
            "Algonode", "XRPL", "NEAR", "Polkadot",
        )) {
            assertTrue(named, all.contains(named))
        }
    }
}

package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MAKEOVER IV B5 chains/extras pins (§24 Non-EVM, §25
 * history/Solana, §10 send extras, §14 result/replacement):
 * hero/group composition mechanisms so the flat layout
 * cannot relapse. Gates, warnings, acks, swipe arming,
 * tags and handlers unchanged; presentation only.
 */
class Makeover4B5Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun nonEvmDetailHeroActionsQr() {
        val nonEvm = read("ui/screens/NonEvm.kt")
        // Balance figure hero + grouped actions + gradient QR
        // ground (renderer/payload/size untouched).
        assertTrue(nonEvm.contains("heroFigureStyle(balanceText)")) // connect3h hero step-down
        assertTrue(nonEvm.contains("\"nonevm-send-open\""))
        // ICON-QR unified Receive: gradient slab retired, white QR card.
        assertTrue(nonEvm.contains("OverlayColors.OnImage"))
        assertTrue(nonEvm.contains("HouseQr("))
        // Network warning verbatim, non-dismissible (SA-01
        // batch 6: copy lives in EN resources, key wired here).
        assertTrue(nonEvm.contains("R.string.nonevm_warn_btc"))
        val enStrings = File("src/main/res/values/strings.xml")
            .takeIf { it.exists() }
            ?: File("app/src/main/res/values/strings.xml")
        assertTrue(
            enStrings.readText().contains(
                "Send BTC on Bitcoin Mainnet only. This is an on-chain address, not a Lightning invoice.",
            ),
        )
        assertTrue(nonEvm.contains("\"nonevm-network-warning\""))
    }

    @Test fun nonEvmSendAmountHeroEveryFamily() {
        val nonEvm = read("ui/screens/NonEvm.kt")
        // One display-only amount hero mirrored by every
        // family form (SOL/UTXO/Cosmos/TON/Tron/Sui/Aptos/
        // XRP/NEAR/Stellar/Algorand/Polkadot/Cardano = 13).
        // Wave19: internal so capture drives real hero.
        assertTrue(nonEvm.contains("internal fun NonEvmAmountHero"))
        // Spec 23 Dec: amount hero retired, smooth amount
        // field mirrored by every family form (13).
        assertTrue(
            nonEvm.split("SendAmountField(").size - 1 >= 13,
        )
        assertTrue(nonEvm.contains("\"nonevm-amount\""))
        // Confirm tags/gates unchanged.
        assertTrue(nonEvm.contains("\"nonevm-send-confirm\""))
        assertTrue(nonEvm.contains("MoneyScreensPolicy.sendFormCtaLabel"))
    }

    @Test fun historyAndSolanaGroupedRows() {
        val history = read("ui/screens/NonEvmHistory.kt")
        assertTrue(history.contains("\"nonevm-history-list\""))
        assertTrue(history.contains("HouseGroupCard(modifier = Modifier.testTag(\"nonevm-history-list\"))"))
        // Honest states distinct, retry kept.
        assertTrue(history.contains("\"nonevm-history-loading\""))
        assertTrue(history.contains("\"nonevm-history-empty\""))
        assertTrue(history.contains("\"nonevm-history-retry\""))
        val solana = read("ui/screens/SolanaExtras.kt")
        assertTrue(solana.contains("\"sol-staking-section\""))
        assertTrue(
            solana.contains("R.string.solana_native_staking_note"),
        )
        assertTrue(solana.contains("\"sol-swap-open\""))
    }

    @Test fun sendExtrasReviewFeeContactsBatch() {
        val send = read("ui/screens/Send.kt")
        // Relationship warning verbatim on the surface.
        assertTrue(send.contains("HouseBanner(text = relationshipText"))
        assertTrue(send.contains("\"send-review-details\""))
        assertTrue(send.contains("\"send-fee-tier-"))
        assertTrue(send.contains("\"send-contact-search\""))
        val batch = read("ui/screens/BatchSend.kt")
        assertTrue(batch.contains("titleLarge"))
        assertTrue(batch.contains("\"batch-start\""))
        assertTrue(batch.contains("R.string.batch_one_separate_transaction")) // SA-01
    }

    @Test fun resultAmountHeroAndStepper() {
        val result = read("ui/screens/ResultScreen.kt")
        assertTrue(result.contains("\"tx-result-amount-hero\""))
        assertTrue(result.contains("\"tx-result-headline\""))
        assertTrue(result.contains("\"tx-result-stepper\""))
        assertTrue(result.contains("\"tx-result-done\""))
        assertTrue(result.contains("\"tx-result-speed-up\""))
        // Success beat logic is frozen-file territory; the
        // result screen only renders its state.
        assertTrue(result.contains("TxFinalityPolicy.headline(state)"))
    }

    @Test fun replacementFeeHeroAndSwipeGate() {
        val replacement = read("ui/screens/ReplacementReview.kt")
        assertTrue(replacement.contains("\"replacement-new-fee-hero\""))
        // SA-01 batch10: key wired, EN copy verbatim in resources.
        assertTrue(replacement.contains("R.string.replacement_speed_up_body"))
        // One enablement for tap + swipe, verbatim race copy.
        assertTrue(replacement.contains("val confirmEnabled = !busy && sufficiencyError == null"))
        assertTrue(replacement.contains("armed = confirmEnabled"))
        assertTrue(replacement.contains("\"replacement-confirm\""))
        assertTrue(replacement.contains("\"replacement-cancelled-headline\""))
    }
}

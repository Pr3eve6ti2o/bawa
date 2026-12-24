package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MAKEOVER III B5 chains/extras pins: one-kit migration in
 * the section files, send/replacement gates and consequence
 * copy verbatim, QR renderer/payload untouched, swipe armed
 * by the same enablement as its tap alternative.
 */
class Makeover3B5Test {

    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }

    private val sectionFiles = listOf(
        "ui/screens/NonEvm.kt", "ui/screens/NonEvmHistory.kt",
        "ui/screens/SolanaExtras.kt", "ui/screens/BatchSend.kt",
        "ui/screens/ResultScreen.kt",
        "ui/screens/ReplacementReview.kt",
        "ui/screens/Send.kt", "ui/screens/SimulationCard.kt",
    )

    @Test fun sectionsHaveNoRawButtonsWrappersDpOrAlphaLiterals() {
        val raw = Regex("""(?<![A-Za-z.])(Button|TextButton|OutlinedButton|IconButton|FilterChip)\(""")
        val wrapper = Regex(
            """(?<![A-Za-z])(InfoRow|SectionLabel|WarningBanner|DetailsExpander|""" +
                """HubRow|SheetFact|PickerField|QuickAction|StatusChip|GroupCard|FilterButton)\(""",
        )
        sectionFiles.forEach { f ->
            val src = read(f)
            assertEquals("$f raw buttons", 0, raw.findAll(src).count())
            assertEquals("$f wrapper call sites", 0, wrapper.findAll(src).count())
            assertEquals("$f dp literals", 0, Regex("""\d+\.dp""").findAll(src).count())
            assertEquals(
                "$f alpha literals", 0,
                Regex("""alpha = 0\.""").findAll(src).count(),
            )
        }
        // One header/row/chip grammar across the batch.
        assertTrue(read("ui/screens/NonEvm.kt").contains("HouseIconButton(")) // mega unified header disc+name (was HouseTopBar)
        assertTrue(read("ui/screens/BatchSend.kt").contains("HouseTopBar("))
        assertTrue(read("ui/screens/ReplacementReview.kt").contains("HouseTopBar("))
        assertTrue(read("ui/screens/NonEvmHistory.kt").contains("HouseRow("))
        assertTrue(read("ui/screens/SolanaExtras.kt").contains("HouseSelectChip("))
        assertTrue(read("ui/screens/Send.kt").contains("send-contact-search"))
        // QR frame/beam retired like B1 Receive; renderer stays.
        val nonEvm = read("ui/screens/NonEvm.kt")
        assertFalse(nonEvm.contains("qrBorderBeam"))
        assertTrue(nonEvm.contains("HouseQr("))
        assertTrue(nonEvm.contains("SizeTokens.QrDisplay"))
    }

    @Test fun sendAndBatchGatesStayVerbatim() {
        val send = read("ui/screens/Send.kt")
        // Review acks + defense route + simulation honesty.
        assertTrue(send.contains("\"token-contract-ack\""))
        assertTrue(send.contains("\"screen-failure-ack\""))
        assertTrue(send.contains("R.string.send_defense_report")) // SA-01
        assertTrue(send.contains("R.string.send_simulation_not_guarantee")) // SA-01: EN verbatim in I18nSliceTest
        assertTrue(send.contains("AllowlistGateBlock("))
        val batch = read("ui/screens/BatchSend.kt")
        // Per-leg gates, blockers and execution semantics.
        assertTrue(batch.contains("R.string.batch_one_separate_transaction")) // SA-01
        assertTrue(batch.contains("R.string.batch_fees_requoted"))
        assertTrue(batch.contains("R.string.batch_confirm_warnings_above"))
        assertTrue(batch.contains("batch-token-ack-"))
        assertTrue(batch.contains("batch-screen-ack-"))
        assertTrue(batch.contains("batch-recipient-screen-ack-"))
        assertTrue(batch.contains("batch-leg-poisoning-"))
        assertTrue(batch.contains("blockerLabel = startBlocker"))
        val sol = read("ui/screens/SolanaExtras.kt")
        // Jupiter impact gates + severe ack intact.
        assertTrue(sol.contains("\"jupiter-severe-ack\""))
        assertTrue(sol.contains("ImpactLevel.FORBIDDEN"))
        assertTrue(sol.contains("UNKNOWN_BANNER_RES"))
        val hist = read("ui/screens/NonEvmHistory.kt")
        // Jetton/Sui swipe armed by the same canBroadcast/canSign.
        assertTrue(hist.contains("armed = canBroadcast"))
        assertTrue(hist.contains("armed = canSign"))
        assertTrue(hist.contains("R.string.history_unverified_jetton"))
    }

    @Test fun resultAndReplacementRulesStayVerbatim() {
        val result = read("ui/screens/ResultScreen.kt")
        // Finality presentation only; frozen policy untouched.
        assertTrue(result.contains("TxFinalityPolicy.headline(state)"))
        assertTrue(result.contains("TxFinalityPolicy.supportingLine(state, networkText)"))
        assertTrue(result.contains("\"tx-result-speed-up\""))
        assertTrue(result.contains("\"tx-result-attempt-cancel\""))
        assertTrue(result.contains("showsRetry(state, observation)"))
        val repl = read("ui/screens/ReplacementReview.kt")
        // Race consequence + one enablement for tap and swipe.
        // SA-01 batch10: key wired, EN copy verbatim in resources.
        assertTrue(repl.contains("R.string.replacement_speed_up_body"))
        assertTrue(repl.contains("R.string.replacement_cancel_body"))
        assertTrue(repl.contains("val confirmEnabled = !busy && sufficiencyError == null"))
        assertTrue(repl.contains("armed = confirmEnabled"))
        assertTrue(repl.contains("replacement underpriced"))
        assertTrue(repl.contains("nonce too low"))
        // Non-EVM network warnings verbatim (consequence-first;
        // SA-01 batch 6: copy in EN resources, key wired here).
        val nonEvm = read("ui/screens/NonEvm.kt")
        assertTrue(nonEvm.contains("R.string.nonevm_warn_btc"))
        val enStrings = File("src/main/res/values/strings.xml")
            .takeIf { it.exists() }
            ?: File("app/src/main/res/values/strings.xml")
        val en = enStrings.readText()
        assertTrue(en.contains("Send BTC on Bitcoin Mainnet only."))
        assertTrue(en.contains("not a Lightning invoice"))
        assertTrue(nonEvm.contains("\"nonevm-network-warning\""))
        assertTrue(nonEvm.contains("\"nonevm-send-confirm\""))
    }
}

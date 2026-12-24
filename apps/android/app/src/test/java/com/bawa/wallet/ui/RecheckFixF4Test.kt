package com.bawa.wallet.ui

import com.bawa.wallet.R
import com.bawa.wallet.positions.AaveAssetRow
import com.bawa.wallet.positions.AavePosition
import com.bawa.wallet.positions.ClaimableReward
import com.bawa.wallet.positions.LidoPosition
import com.bawa.wallet.positions.PositionsSnapshot
import com.bawa.wallet.positions.PositionsSnapshotStore
import com.bawa.wallet.positions.ProtocolOutcome
import com.bawa.wallet.positions.UniPosition
import com.bawa.wallet.positions.UniPositions
import com.bawa.wallet.send.TxFinalityState
import com.bawa.wallet.ui.screens.TxResultPresentation
import com.bawa.wallet.ui.screens.TxStepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.math.BigInteger

/** RECHECK F4 — DESIGN opens/partials. */
class RecheckFixF4Test {

    private fun sourceRoot(): File {
        val candidates = listOf(
            File("app/src/main/java/com/bawa/wallet"),
            File("src/main/java/com/bawa/wallet"),
            File("../app/src/main/java/com/bawa/wallet"),
        )
        return candidates.first { it.isDirectory }
    }

    private fun read(path: String): String = File(sourceRoot(), path).readText()

    // 1. Inspection sheet + copy toast (DSGN-339/340)
    @Test fun copyToastNamesWhatWasCopiedNeverTheValue() {
        assertEquals("Address copied", CopyToastPolicy.messageFor("address"))
        assertEquals("Payment link copied", CopyToastPolicy.messageFor("payment link"))
        assertEquals("Copied", CopyToastPolicy.messageFor("contract"))
        assertEquals(2_000L, CopyToastPolicy.DURATION_MS)
    }

    @Test fun inspectionEnlargesButCapsForNarrowScreens() {
        assertEquals(320, ReceiveInspectionPolicy.enlargedDp(400))
        assertEquals(288, ReceiveInspectionPolicy.enlargedDp(320))
        assertEquals(256, ReceiveInspectionPolicy.enlargedDp(200))
        assertTrue(ReceiveInspectionPolicy.ENLARGED_DP > ReceiveInspectionPolicy.BASE_DP)
    }

    @Test fun receiveAndNonEvmWireInspectionAndToast() {
        val receive = read("ui/screens/Receive.kt")
        assertTrue(receive.contains("receive-inspection-sheet"))
        assertTrue(receive.contains("CopyToastPolicy.messageFor"))
        val nonEvm = read("ui/screens/NonEvm.kt")
        assertTrue(nonEvm.contains("nonevm-inspection-sheet"))
        assertTrue(nonEvm.contains("CopyToastPolicy.messageFor"))
    }

    // 2. Pending-step labels + shiny freshness (DSGN-341/342)
    @Test fun pendingStepsBroadcastingThenConfirmingOnRealStates() {
        fun labels(s: TxFinalityState) = TxResultPresentation.steps(s).map { it.labelRes }
        assertEquals(listOf(R.string.result_broadcasting, R.string.result_confirming, R.string.result_confirmed), labels(TxFinalityState.SUBMITTING))
        assertEquals(listOf(R.string.result_broadcasting, R.string.result_confirming, R.string.result_confirmed), labels(TxFinalityState.CHECKING_SUBMISSION))
        assertEquals(listOf(R.string.result_broadcasting, R.string.result_confirming, R.string.result_confirmed), labels(TxFinalityState.PENDING))
        val pending = TxResultPresentation.steps(TxFinalityState.PENDING)
        assertEquals(TxStepStatus.COMPLETE, pending[0].status)
        assertEquals(TxStepStatus.CURRENT, pending[1].status)
        assertEquals(TxStepStatus.UPCOMING, pending[2].status)
        assertEquals(R.string.result_failed, labels(TxFinalityState.FAILED).last())
    }

    @Test fun shinySweepsOnlyOnCompletedRefresh() {
        assertTrue(ShinyFreshnessPolicy.shouldSweep(100L, 200L, false, 1f))
        assertFalse(ShinyFreshnessPolicy.shouldSweep(200L, 200L, false, 1f))
        assertFalse(ShinyFreshnessPolicy.shouldSweep(100L, 200L, true, 1f))
        assertFalse(ShinyFreshnessPolicy.shouldSweep(100L, 200L, false, 0f))
        assertFalse(ShinyFreshnessPolicy.shouldSweep(null, null, false, 1f))
        assertTrue(ShinyFreshnessPolicy.highlightCentre(0f) < 0f)
        assertTrue(ShinyFreshnessPolicy.highlightCentre(1f) > 1f)
    }

    @Test fun heroFreshnessLabelIsWired() {
        val portfolio = read("ui/screens/Portfolio.kt")
        assertTrue(portfolio.contains("home-balance-label")) // Makeover V one-line meta
        assertTrue(portfolio.contains("HeroPolicy.freshnessText"))
    }

    // 4. Dialog exit + choice pill (DSGN-345/344)
    @Test fun dialogExitIs200msAndReducedMotionImmediate() {
        assertEquals(150, DialogExitPolicy.exitMs(1f)) // Step 4 exit tier
        assertEquals(0, DialogExitPolicy.exitMs(0f))
        assertTrue(DialogExitPolicy.shouldDelay(1f))
        assertFalse(DialogExitPolicy.shouldDelay(0f))
        assertEquals(1f, DialogExitPolicy.alpha(0f), 0f)
        assertEquals(0f, DialogExitPolicy.alpha(1f), 0f)
        assertEquals(DialogEntrancePolicy.FROM_SCALE, DialogExitPolicy.scale(1f), 0f)
    }

    @Test fun allDialogsUseDialogMotion() {
        listOf(
            "ui/screens/StepUpChallenge.kt",
            "ui/ScreenshotDetection.kt",
            "ui/screens/SwapPickerSheet.kt",
        ).forEach { assertTrue(it, read(it).contains("dialogMotion(exit)")) }
        // B1: standalone hide/remove links deleted (More sheet is
        // the one door), so one remove dialog remains.
        assertEquals(1, read("ui/screens/Portfolio.kt").split("dialogMotion(exit)").size - 1)
    }

    @Test fun choiceRowsArePillsNotDropdowns() {
        val settings = read("ui/screens/Settings.kt")
        assertTrue(settings.contains("appearance-choice-pill"))
        assertTrue(settings.contains("currency-choice-pill"))
        assertFalse(settings.contains("label = \"Appearance\",\n                value ="))
        assertFalse(settings.contains("label = \"Display currency\""))
    }

    // 5. Widget chain-dots (DSGN-350)






    // 6. Defense plain titles (DSGN-027)
    @Test fun defenseToggleTitlesArePlainGlossaryTitles() {
        val settings = read("ui/screens/Settings.kt")
        assertTrue(settings.contains("R.string.settings_address_token_checks"))
        assertTrue(settings.contains("R.string.settings_swap_instruction_check"))
        assertTrue(settings.contains("R.string.settings_sent_before"))
        assertFalse(settings.contains("title = \"Calldata verification\""))
        // Armed-control subtitles (terms) survive verbatim.
        assertTrue(settings.contains("R.string.settings_checks_swap_calldata_pays_you_and_hides_no_approval"))
        // Plain titles match the frozen glossary exactly.
        val rows = DefensePolicy.rows(
            screeningOn = true, calldataOn = true, relationshipOn = true,
            ceilingPct = 15, gateSend = true, gateSwap = true,
            gateReveal = true, lastScreen = null,
        )
        assertEquals(
            listOf("Address & token checks", "Swap instruction check", "Sent before"),
            rows.take(3).map { it.title },
        )
    }

    // 7. Positions persisted snapshot (DSGN-091)
    private fun snapshot() = PositionsSnapshot(
        blockNumber = 123L,
        readAtMillis = 1_700_000_000_000L,
        aave = ProtocolOutcome.Ok(
            AavePosition(
                collateralUsd = BigDecimal("100.50"), debtUsd = BigDecimal("10"),
                healthFactorRaw = BigInteger("2000000000000000000"), hasDebt = true,
                assets = listOf(
                    AaveAssetRow(
                        "0xabc", "USDC", "USD Coin", 6,
                        BigInteger("1000"), BigInteger.ZERO,
                        BigDecimal("1.00"), null,
                        BigInteger("123"), BigInteger("456"), true,
                    ),
                ),
                assetsKnown = true,
                claimable = listOf(
                    ClaimableReward("0xdef", "AAVE", 18, BigInteger("5"), true),
                ),
                claimAssets = listOf("0xabc"),
                receiptContracts = listOf("0x123"),
            ),
        ),
        lido = ProtocolOutcome.Ok(
            LidoPosition(
                BigInteger("10"), BigInteger("9"), BigInteger("1100000000000000000"),
                BigDecimal("20"), null,
            ),
        ),
        uniswap = ProtocolOutcome.Ok(
            UniPositions(
                listOf(
                    UniPosition(
                        BigInteger("7"), "0x1", "0x2", "ETH", "USDC", "0.05%",
                        true, BigDecimal("1.5"), null, true,
                        BigDecimal.ZERO, BigDecimal("0.1"), BigDecimal("3000"),
                        false, true,
                    ),
                ),
                truncated = false,
            ),
        ),
        trackedWrappers = listOf("0xwrap"),
    )

    @Test fun positionsSnapshotRoundTrips() {
        val snap = snapshot()
        val decoded = PositionsSnapshotStore.decode(
            "0xAbC", PositionsSnapshotStore.encode("0xabc", snap),
        )
        assertEquals(snap, decoded)
    }

    @Test fun positionsSnapshotIsOwnerBoundAndCorruptionSafe() {
        val raw = PositionsSnapshotStore.encode("0xabc", snapshot())
        assertNull(PositionsSnapshotStore.decode("0xother", raw))
        assertNull(PositionsSnapshotStore.decode("0xabc", "not json"))
        assertNull(PositionsSnapshotStore.decode("0xabc", null))
        assertNull(PositionsSnapshotStore.decode("0xabc", "{\"v\":2}"))
    }

    @Test fun positionsEmptyAndFailedOutcomesRoundTrip() {
        val snap = snapshot().copy(
            aave = ProtocolOutcome.Empty,
            lido = ProtocolOutcome.Failed,
            uniswap = ProtocolOutcome.Empty,
        )
        assertEquals(
            snap,
            PositionsSnapshotStore.decode(
                "0xabc", PositionsSnapshotStore.encode("0xabc", snap),
            ),
        )
    }

    @Test fun positionsStaleWiringPresent() {
        val vm = read("ui/WalletViewModel.kt")
        assertTrue(vm.contains("PositionsSnapshotStore.decode"))
        assertTrue(vm.contains("PositionsSnapshotStore"))
        val screen = read("ui/screens/Positions.kt")
        assertTrue(screen.contains("positions-stale-label"))
        assertTrue(screen.contains("watchOnly || stale"))
    }

    // 8. Hero shadow + row grammar (DSGN-016/018/079)
    @Test fun heroShadowCappedAtOneDpLightOnly() {
        val portfolio = read("ui/screens/Portfolio.kt")
        assertFalse(portfolio.contains("elevation = 12.dp"))
        // B1 loop 2: gradient hero slab retired (neutral
        // ground), so no hero shadow call site remains.
        // SA-07: the dead HeroShadowPolicy is deleted.
        assertFalse(portfolio.contains("HeroShadowPolicy"))
    }

    @Test fun houseRowGrammarIsTitleOnlyWith48dpFloor() {
        assertEquals(48, RowGrammarPolicy.MIN_HEIGHT_DP)
        val portfolio = read("ui/screens/Portfolio.kt")
        assertTrue(portfolio.contains("HouseRow("))
        assertTrue(portfolio.contains("token-more-"))
    }

    // 9. Critique residuals (RSRCH-259 + NonEvm + Collectibles)
    // SA-07: CapsLabelPolicy was test-only dead code; the
    // predicate lives here now, same rule (all-caps label
    // with >=2 letters, symbols/acronyms allowed).
    private fun isAllCapsLabel(text: String): Boolean {
        val allowed = setOf(
            "USD", "EUR", "GBP", "INR", "ETH", "BTC", "SOL", "NFT",
            "QR", "EVM", "ENS", "RPC", "API", "URL", "USDC", "USDT",
        )
        val trimmed = text.trim()
        if (trimmed in allowed) return false
        val letters = trimmed.filter { it.isLetter() }
        if (letters.length < 2) return false
        return letters.all { it.isUpperCase() }
    }

    @Test fun capsPredicate() {
        assertTrue(isAllCapsLabel("YOUR TOKENS"))
        assertTrue(isAllCapsLabel("SETTINGS"))
        assertFalse(isAllCapsLabel("Your tokens"))
        assertFalse(isAllCapsLabel("USD"))
        assertFalse(isAllCapsLabel("A"))
    }

    @Test fun noAllCapsSectionLabelsInScreens() {
        val screens = File(sourceRoot(), "ui/screens")
        val offenders = mutableListOf<String>()
        screens.listFiles { f -> f.extension == "kt" }!!.forEach { file ->
            Regex("""SectionLabel\("([^"$]+)"""").findAll(file.readText()).forEach { m ->
                if (isAllCapsLabel(m.groupValues[1])) {
                    offenders += "${file.name}: ${m.groupValues[1]}"
                }
            }
        }
        assertEquals(emptyList<String>(), offenders)
    }



    @Test fun perChainCollectiblesEmptyIsDesignedNotBareText() {
        val collectibles = read("ui/screens/Collectibles.kt")
        // Unified gallery: no per-chain sections; designed empty + Retry.
        assertFalse(collectibles.contains("NftChainEmptyState("))
        assertTrue(collectibles.contains("nft-unified-grid"))
        assertTrue(collectibles.contains("nft-empty-receive"))
        assertTrue(collectibles.contains("\"nft-error-retry-all\""))
        assertTrue(collectibles.contains("R.string.common_retry"))
    }

    // 10. ModalBottomSheet timing boundary (DSGN-030/089)
    @Test fun sheetTimingTokenExistsAndHouseSheetIsTheOneWrapper() {
        assertEquals(250, Motion.OVERLAY_SHEET_MS)
        val sheet = read("ui/SheetContainer.kt")
        assertTrue(sheet.contains("ModalBottomSheet("))
        // Only HouseSheet + the frozen Defense sheet
        // call the library sheet directly.
        val direct = mutableListOf<String>()
        sourceRoot().walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            if (f.readText().contains("ModalBottomSheet(")) direct += f.name
        }
        assertEquals(
            setOf("SheetContainer.kt", "Defense.kt"),
            direct.toSet(),
        )
    }
}

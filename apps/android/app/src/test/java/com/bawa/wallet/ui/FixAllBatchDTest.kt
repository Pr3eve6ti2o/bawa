package com.bawa.wallet.ui

import com.bawa.wallet.vault.AutoLock
import com.bawa.wallet.vault.Vault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Fix-all Batch D regressions (bughunt6h onboarding / lock /
 * settings clusters): BH-003/019, BH-004/104, BH-201,
 * BH-301/118, BH-601, BH-602/704/221, BH-603, BH-604,
 * BH-606, BH-607, BH-609, BH-204, BH-208, BH-209, BH-210.
 * Behaviour where the logic is pure; source pins where the
 * fix is Compose wiring that only a device can render.
 */
class FixAllBatchDTest {

    private fun src(relative: String): String {
        val f = listOf(
            File("app/src/main/java/com/bawa/wallet/$relative"),
            File("src/main/java/com/bawa/wallet/$relative"),
        ).first { it.exists() }
        return f.readText()
    }

    private fun unlockedVault(): Vault {
        val dir = Files.createTempDirectory("batchd-test").toFile()
        return Vault.create(
            File(dir, "vault.json"), "pw123456".toCharArray(),
            "payload".toByteArray(), deviceKey = null,
        )
    }

    // ---------- BH-201: reconfigure applies immediately ----------

    @Test
    fun reconfigureToImmediatelyLocksOnNextBackground() {
        val vault = unlockedVault()
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            var lockedCallbacks = 0
            val autoLock = AutoLock(
                vault, scope, AutoLock.timeoutMillisForMinutes(30),
                onLocked = { lockedCallbacks++ },
            )
            autoLock.onActivity()
            autoLock.onBackgrounded()
            assertTrue("timed option ignores backgrounding", vault.isUnlocked)
            // The Settings change, applied to the running timer.
            autoLock.reconfigure(AutoLock.timeoutMillisForMinutes(0))
            assertTrue("reconfigure itself never locks", vault.isUnlocked)
            autoLock.onBackgrounded()
            assertFalse(
                "Immediately must lock on backgrounding without a re-unlock",
                vault.isUnlocked,
            )
            assertEquals("gate callback fires synchronously", 1, lockedCallbacks)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun reconfigureToTimedRearmsCountdown() {
        val vault = unlockedVault()
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            val autoLock = AutoLock(vault, scope, 0L)
            autoLock.onActivity()
            autoLock.reconfigure(60L)
            val deadline = System.currentTimeMillis() + 5_000
            while (vault.isUnlocked && System.currentTimeMillis() < deadline) {
                Thread.sleep(10)
            }
            assertFalse("new timed value counts from reconfigure", vault.isUnlocked)
        } finally {
            scope.cancel()
        }
    }

    // ---------- BH-004: warning before the lock ----------

    @Test
    fun warningLeadIsQuarterCappedAt15s() {
        assertEquals(15_000L, AutoLock.warningLeadMillis(60_000L))
        assertEquals(15_000L, AutoLock.warningLeadMillis(1_800_000L))
        assertEquals(0L, AutoLock.warningLeadMillis(0L))
        assertTrue(AutoLock.warningLeadMillis(40_000L) in 1 until 40_000L)
    }

    @Test
    fun warningFiresBeforeLockAndActivityCancelsIt() {
        val vault = unlockedVault()
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            var warnings = 0
            val autoLock = AutoLock(
                vault, scope, 4_000L,
                onWarning = { warnings++ },
            )
            autoLock.onActivity()
            // Lead is 1s; warning at ~3s, lock at 4s. Poll for
            // the warning instead of sleeping a fixed span: the
            // old 200ms timeout left 30ms margins on both sides
            // of the sleep, so a loaded CI runner that woke the
            // test thread late saw the vault already locked
            // (Android unit job red on c967e72 with no Android
            // change since the previous green run). Margins are
            // now ~1s, and the assertions are unchanged.
            val warnDeadline = System.currentTimeMillis() + 10_000
            while (warnings == 0 && System.currentTimeMillis() < warnDeadline) {
                Thread.sleep(25)
            }
            assertEquals(1, warnings)
            assertTrue("still unlocked during the warning", vault.isUnlocked)
            autoLock.onActivity() // the tap that stays unlocked
            // Past the old deadline (at most 1s away), well
            // before the re-armed warning at ~3s.
            Thread.sleep(2_000)
            assertEquals(1, warnings)
            assertTrue("activity re-arms past the old deadline", vault.isUnlocked)
            autoLock.stop()
        } finally {
            scope.cancel()
        }
    }

    // ---------- BH-301/118: resume deadline check ----------

    @Test
    fun resumePastDeadlineLocksSynchronously() {
        val vault = unlockedVault()
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            var now = 1_000_000L
            var lockedCallbacks = 0
            val autoLock = AutoLock(
                vault, scope, 60_000L,
                onLocked = { lockedCallbacks++ },
                clock = { now },
            )
            autoLock.onActivity()
            now += 30_000L
            assertFalse(autoLock.checkDeadlineOnResume())
            assertTrue(vault.isUnlocked)
            // Frozen past the deadline, then resumed.
            now += 31_000L
            assertTrue(autoLock.checkDeadlineOnResume())
            assertFalse(vault.isUnlocked)
            assertEquals(1, lockedCallbacks)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun resumeCheckNeverLocksImmediatelyOption() {
        val vault = unlockedVault()
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            var now = 0L
            val autoLock = AutoLock(vault, scope, 0L, clock = { now })
            autoLock.onActivity()
            now += 10_000_000L
            assertFalse(autoLock.checkDeadlineOnResume())
            assertTrue(vault.isUnlocked)
        } finally {
            scope.cancel()
        }
    }

    // ---------- BH-601: quiz failure is explicit, oracle capped ----------

    @Test
    fun quizClearsAllAfterRepeatedFailures() {
        assertFalse(QuizPolicy.clearsAllPicks(1))
        assertFalse(QuizPolicy.clearsAllPicks(2))
        assertTrue(QuizPolicy.clearsAllPicks(3))
        assertTrue(QuizPolicy.clearAllMessage().contains("cleared"))
        val onboarding = src("ui/screens/Onboarding.kt")
        assertTrue(onboarding.contains("quiz-wrong-banner"))
        assertTrue(onboarding.contains("? ✕"))
    }

    // ---------- BH-603: unknown-word wall capped ----------

    @Test
    fun unknownWordMessageNamesAtMostThree() {
        val diagnosis = MnemonicDiagnosis.UnknownWords(
            positions = (1..12).toList(),
            words = List(12) { "zzzz" },
        )
        val message = MnemonicDiagnoser.message(diagnosis)
        assertTrue(message.contains("word 1"))
        assertTrue(message.contains("and 9 more"))
        assertFalse("no 12-word wall", message.contains("word 12"))
        assertTrue(message.length < 220)
    }

    @Test
    fun singleUnknownWordStillNamedExactly() {
        val message = MnemonicDiagnoser.message(
            MnemonicDiagnosis.UnknownWords(listOf(12), listOf("zzzz")),
        )
        assertTrue(message.contains("word 12"))
        assertFalse(message.contains("more"))
    }

    // ---------- BH-606/607: watch identity ----------

    @Test
    fun unnamedWatchTitleIsShortAddressAlone() {
        val address = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"
        val stored = WatchAccountRules.defaultName(address)
        val title = WatchAccountRules.heroChipLabel(stored, address)
        assertFalse("title must not repeat the Watch prefix", title.startsWith("Watch "))
        assertTrue(title.length < stored.length)
        val accounts = src("ui/screens/Accounts.kt")
        assertTrue(accounts.contains("heroChipLabel(watch.name, watch.address)"))
    }

    // ---------- source pins: Compose wiring ----------

    @Test
    fun revealButtonIsInPinnedFooterNotScrollColumn() {
        val onboarding = src("ui/screens/Onboarding.kt")
        val gridEnd = onboarding.indexOf("WordGrid(cells = List(words.size)")
        val reveal = onboarding.indexOf("backup-reveal")
        val footerNote = onboarding.indexOf("BH-003/BH-019")
        assertTrue(gridEnd in 0 until footerNote)
        assertTrue(footerNote in 0 until reveal)
    }

    @Test
    fun staleErrorsClearOnEdit() {
        val onboarding = src("ui/screens/Onboarding.kt")
        assertTrue(onboarding.contains("onValueChange = { imported = it; error = null }"))
        val contacts = src("ui/screens/Contacts.kt")
        assertTrue(contacts.contains("fun clearMessage()"))
        val settings = src("ui/screens/Settings.kt")
        assertTrue(settings.contains("vm.clearCustomNetMessage()"))
        assertTrue(settings.contains("vm.clearRpcOverrideMessage()"))
        assertTrue(settings.contains("bookMessage = null"))
        val unlock = src("ui/screens/Unlock.kt")
        assertTrue(unlock.contains("password = it; error = null"))
    }

    @Test
    fun importCtaSaysRestoreNotCreate() {
        val onboarding = src("ui/screens/Onboarding.kt")
        assertTrue(onboarding.contains("onboarding_restore_wallet"))
        assertTrue(onboarding.contains("createPath = createPath"))
    }

    @Test
    fun autoLockAppliesLiveWithOnScreenConfirmation() {
        val settings = src("ui/screens/Settings.kt")
        assertTrue(settings.contains("vm.applyAutoLockMinutes(minutes)"))
        assertTrue(settings.contains("auto-lock-applied"))
        val vm = src("ui/WalletViewModel.kt")
        assertTrue(vm.contains("fun applyAutoLockMinutes"))
        assertTrue(vm.contains("fun onAppResumed"))
        assertTrue(vm.contains("lockWarningDeadline"))
        val main = src("MainActivity.kt")
        assertTrue(main.contains("vm.onAppResumed()"))
        val root = src("ui/AppRoot.kt")
        assertTrue(root.contains("lock-warning"))
        // No fade-through into the lock (unlocked flash).
        assertTrue(root.contains("targetState == Gate.LOCKED"))
        // Navigation preserved across the lock.
        assertTrue(root.contains("preservedNavTab"))
    }

    @Test
    fun pickerMarksCurrentChoiceSelected() {
        val kit = src("ui/screens/HouseKit.kt")
        assertTrue(kit.contains("selected = isCurrent"))
    }

    @Test
    fun watchFormClosesAndPinnedCtaYields() {
        val accounts = src("ui/screens/Accounts.kt")
        assertTrue(accounts.contains("watchFormOpen = false"))
        assertTrue(accounts.contains("if (!watchFormOpen) Box"))
        assertTrue(accounts.contains("bringIntoViewRequester(watchFormInView)"))
    }

    @Test
    fun settingsIdentityFollowsWatchSelection() {
        val settings = src("ui/screens/Settings.kt")
        assertTrue(settings.contains("hubWatching"))
        assertTrue(settings.contains("WatchBadge(strong = true)"))
    }

    @Test
    fun fingerprintRowAlwaysDiscoverable() {
        val settings = src("ui/screens/Settings.kt")
        assertTrue(settings.contains("fingerprint-status"))
        assertTrue(settings.contains("settings_fingerprint_unavailable"))
        assertTrue(settings.contains("fingerprint-turn-on"))
        // Enabling goes through password verify + reseal path.
        assertTrue(settings.contains("vm.verifyPassword"))
        assertTrue(settings.contains("vm.resealDeviceWrap(cipher)"))
    }

    @Test
    fun renameCapVisibleSelectAllAutofocus() {
        val accounts = src("ui/screens/Accounts.kt")
        assertTrue(accounts.contains("accounts_name_max"))
        assertTrue(accounts.contains("TextRange(0, draft.take(maxLength).length)"))
        assertTrue(accounts.contains("focusRequester.requestFocus()"))
        assertEquals(24, WatchAccountRules.MAX_NAME_LENGTH)
    }

    @Test
    fun appIconChangeWarnsBeforeRestart() {
        val settings = src("ui/screens/Settings.kt")
        assertTrue(settings.contains("app-icon-confirm"))
        assertTrue(settings.contains("settings_app_icon_restart_body"))
        // Apply only happens from the confirm button.
        val applyAt = settings.indexOf("LauncherIcons.apply(context, icon)")
        val confirmAt = settings.indexOf("app-icon-confirm-change")
        assertTrue(confirmAt in 0 until applyAt)
    }

    @Test
    fun safetyReportBackReturnsToSecurityAndNavConsistent() {
        val root = src("ui/AppRoot.kt")
        assertTrue(root.contains("defenseFromSettings"))
        assertTrue(root.contains("settingsSubScreenOpen"))
        val settings = src("ui/screens/Settings.kt")
        assertTrue(settings.contains("onSubScreenOpenChange(subScreen != null)"))
        // BH-210: Lock no longer pinned below a void.
        assertFalse(settings.contains("Lock pinned below"))
    }
}

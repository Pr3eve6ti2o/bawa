package com.bawa.wallet.ui

import android.content.SharedPreferences
import androidx.work.ListenableWorker
import com.bawa.wallet.chains.CustomChains
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcOverrides
import com.bawa.wallet.data.PortfolioRefreshRunner
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.safeGetBoolean
import com.bawa.wallet.safeGetInt
import com.bawa.wallet.safeGetLong
import com.bawa.wallet.safeGetString
import com.bawa.wallet.safeGetStringSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.math.BigInteger

/**
 * B0-CRASH-HARDENING regression pins: each test names a
 * chain that used to kill the process on a real device and
 * now settles as a plain, recoverable error. The root cause
 * of the 3367752e device crash is still unproven (no phone
 * logcat) — these pin the amplifiers' removal, not a
 * root-cause claim.
 */
class CrashHardeningTest {

    @Test
    fun accountCountIsBoundedBeforeNativeDerivation() {
        assertEquals(1, CrashHardeningPolicy.boundedAccountCount(0))
        assertEquals(1, CrashHardeningPolicy.boundedAccountCount(-50))
        assertEquals(3, CrashHardeningPolicy.boundedAccountCount(3))
        assertEquals(
            CrashHardeningPolicy.MAX_ACCOUNTS,
            CrashHardeningPolicy.boundedAccountCount(Int.MAX_VALUE),
        )
    }

    @Test
    fun corruptBalanceRowParsesToNullNotCrash() {
        assertEquals(BigInteger("12345"), CrashHardeningPolicy.parseBalanceRaw("12345"))
        assertEquals(BigInteger.ZERO, CrashHardeningPolicy.parseBalanceRaw("0"))
        assertNull(CrashHardeningPolicy.parseBalanceRaw("not-a-number"))
        assertNull(CrashHardeningPolicy.parseBalanceRaw(""))
        assertNull(CrashHardeningPolicy.parseBalanceRaw("1.5"))
        assertNull(CrashHardeningPolicy.parseBalanceRaw("0x10"))
    }

    @Test
    fun plainCopySaysWhatHappenedAndWhatToDo() {
        // Database: funds safe + Retry named.
        assertTrue(CrashHardeningPolicy.DATABASE_ERROR.contains("funds are safe"))
        assertTrue(CrashHardeningPolicy.DATABASE_ERROR.contains("Retry"))
        // Vault/setup failures never blame the password.
        assertTrue(CrashHardeningPolicy.VAULT_UNREADABLE.contains("not a wrong password"))
        assertTrue(CrashHardeningPolicy.UNLOCK_FAILED.contains("not a wrong password"))
        assertTrue(CrashHardeningPolicy.CREATED_BUT_LOCKED.contains("created and saved"))
        // Key-engine failure gets its own words at create/unlock.
        assertEquals(
            CrashHardeningPolicy.KEY_ENGINE_UNAVAILABLE,
            CrashHardeningPolicy.messageFor(
                KeyEngine.KeyEngineUnavailable("load failed", null),
                CrashHardeningPolicy.UNLOCK_FAILED,
            ),
        )
        assertEquals(
            CrashHardeningPolicy.UNLOCK_FAILED,
            CrashHardeningPolicy.messageFor(
                IllegalStateException("boom"), CrashHardeningPolicy.UNLOCK_FAILED,
            ),
        )
    }

    @Test
    fun boundedReadSettlesErrorAsFailureNotProcessDeath() = runBlocking {
        val result = LoadDeadlinePolicy.bounded<String>(5_000L) {
            throw LinkageError("native library missing")
        }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is LinkageError)
    }

    @Test
    fun boundedReadStillPropagatesCallerCancellation() = runBlocking {
        // SA-23: inner CE with caller active settles as failure;
        // caller cancellation propagates.
        val inner = LoadDeadlinePolicy.bounded<String>(5_000L) {
            throw CancellationException("inner")
        }
        assertTrue(inner.isFailure)
        val job = async {
            LoadDeadlinePolicy.bounded<String>(5_000L) {
                kotlinx.coroutines.delay(10_000L); "never"
            }
        }
        job.cancel()
        try { job.await(); fail("cancellation must propagate") }
        catch (e: CancellationException) { /* expected */ }
    }

    @Test
    fun abandonedReadsAreCapped() = runBlocking {
        // Fill the orphan cap with non-cooperative reads that
        // outlive their deadlines, then prove the next bounded
        // read settles as failed at once instead of piling on.
        val jobs = (1..LoadDeadlinePolicy.MAX_ABANDONED_READS).map {
            async {
                LoadDeadlinePolicy.bounded(20L) {
                    Thread.sleep(900L)
                    "never"
                }
            }
        }
        jobs.forEach { assertTrue(it.await().isFailure) }
        assertTrue(LoadDeadlinePolicy.abandonedCount() > 0)
        val started = System.currentTimeMillis()
        val refused = LoadDeadlinePolicy.bounded(5_000L) { "ok" }
        assertTrue(refused.isFailure)
        assertTrue(
            refused.exceptionOrNull()!!.message!!.contains("still waiting"),
        )
        assertTrue(System.currentTimeMillis() - started < 500L)
        // Drain so later tests see a clean cap.
        val drainDeadline = System.currentTimeMillis() + 5_000L
        while (LoadDeadlinePolicy.abandonedCount() > 0 &&
            System.currentTimeMillis() < drainDeadline
        ) {
            delay(50L)
        }
        assertEquals(0, LoadDeadlinePolicy.abandonedCount())
    }

    /** SharedPreferences with Android's cast semantics: a
     *  value stored under another type throws ClassCast. */
    private class DriftPrefs(
        private val values: Map<String, Any>,
    ) : SharedPreferences {
        override fun getAll(): Map<String, *> = values
        override fun getString(key: String, defValue: String?): String? =
            values[key] as String? ?: defValue
        override fun getStringSet(
            key: String,
            defValues: Set<String>?,
        ): Set<String>? {
            @Suppress("UNCHECKED_CAST")
            return values[key] as Set<String>? ?: defValues
        }
        override fun getInt(key: String, defValue: Int): Int =
            values[key] as Int? ?: defValue
        override fun getLong(key: String, defValue: Long): Long =
            values[key] as Long? ?: defValue
        override fun getFloat(key: String, defValue: Float): Float =
            values[key] as Float? ?: defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean =
            values[key] as Boolean? ?: defValue
        override fun contains(key: String): Boolean = values.containsKey(key)
        override fun edit(): SharedPreferences.Editor =
            throw UnsupportedOperationException()
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
    }

    @Test
    fun typeDriftedPrefsReadAsAbsentNotCrash() {
        val prefs = DriftPrefs(
            mapOf(
                "s" to 42,
                "i" to "seven",
                "l" to true,
                "b" to "yes",
                "set" to "not-a-set",
                "ok" to "fine",
            ),
        )
        assertNull(prefs.safeGetString("s", null))
        assertEquals(1, prefs.safeGetInt("i", 1))
        assertEquals(9L, prefs.safeGetLong("l", 9L))
        assertFalse(prefs.safeGetBoolean("b", false))
        assertEquals(emptySet<String>(), prefs.safeGetStringSet("set", emptySet()))
        assertEquals("fine", prefs.safeGetString("ok", null))
    }

    @Test
    fun startupPrefsLoadersSurviveTypeDrift() {
        // CustomChains / RpcOverrides / WatchAccounts read at
        // Application/ViewModel construction: a same-named key
        // stored under another type used to crash cold start.
        val prefs = DriftPrefs(
            mapOf(
                "custom_chains" to 7,
                "rpc_override_1" to false,
                "watch_accounts" to 3.5f,
            ),
        )
        assertTrue(CustomChains.load(prefs).chains.isEmpty())
        assertTrue(RpcOverrides.load(prefs, allowCleartextLocal = false).isEmpty())
        assertTrue(WatchAccounts.load(prefs).isEmpty())
    }

    @Test
    fun exactLongMatchesLongValueExactContractOnEveryApi() {
        assertEquals(0L, Hex.exactLong(BigInteger.ZERO))
        assertEquals(Long.MAX_VALUE, Hex.exactLong(BigInteger.valueOf(Long.MAX_VALUE)))
        assertEquals(Long.MIN_VALUE, Hex.exactLong(BigInteger.valueOf(Long.MIN_VALUE)))
        assertEquals(1L, Hex.parseLong("0x1"))
        for (tooBig in listOf(
            BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.ONE),
            BigInteger.valueOf(Long.MIN_VALUE).subtract(BigInteger.ONE),
        )) {
            try {
                Hex.exactLong(tooBig)
                fail("overflow must throw, never wrap: $tooBig")
            } catch (e: ArithmeticException) {
                // expected
            }
        }
        try {
            Hex.parseLong("0x10000000000000001")
            fail("wrapped chainId must never parse")
        } catch (e: ArithmeticException) {
            // expected
        }
    }

    @Test
    fun backgroundWorkerNeverThrows() = runBlocking {
        val seen = mutableListOf<Throwable>()
        assertTrue(
            PortfolioRefreshRunner.guarded({ seen += it }) {
                ListenableWorker.Result.success()
            } is ListenableWorker.Result.Success,
        )
        assertTrue(
            PortfolioRefreshRunner.guarded({ seen += it }) {
                throw IllegalStateException("database gone")
            } is ListenableWorker.Result.Retry,
        )
        assertTrue(
            PortfolioRefreshRunner.guarded({ seen += it }) {
                throw LinkageError("native gone")
            } is ListenableWorker.Result.Failure,
        )
        assertEquals(2, seen.size)
        try {
            PortfolioRefreshRunner.guarded({ seen += it }) {
                throw CancellationException("stopped")
            }
            fail("cancellation must propagate")
        } catch (e: CancellationException) {
            assertEquals("stopped", e.message)
        }
    }

    private fun mainFile(relative: String): String = listOf(
        File("app/src/main/java/com/bawa/wallet/$relative"),
        File("src/main/java/com/bawa/wallet/$relative"),
    ).first { it.isFile }.readText()

    @Test
    fun guardedChainsStayGuardedSourcePins() {
        val vm = mainFile("ui/WalletViewModel.kt")
        // observeBalances + tx-notes collects are caught.
        assertTrue(vm.contains("noteDatabaseFailure(e)"))
        assertTrue(vm.contains("fun retryDatabaseReads()"))
        // afterUnlock re-locks on failure (amplifier killer).
        assertTrue(vm.contains("relockAfterFailure(e)"))
        assertTrue(vm.contains("boundedAccountCount("))
        // Startup prefs reads are type-drift safe.
        assertFalse(vm.contains("app.prefs.getBoolean(BalancePrivacy"))
        assertFalse(vm.contains("app.prefs.getString(Appearance"))
        val main = mainFile("MainActivity.kt")
        assertTrue(main.contains("runCatching {\n            BiometricManager.from(this)"))
        val clipboard = mainFile("ui/ClipboardGuard.kt")
        assertTrue(clipboard.contains("copySensitiveGuarded"))
        assertTrue(clipboard.contains("auto-clear failed"))
        // No API-33/31 BigInteger leftovers in the fixed sites.
        for (file in listOf(
            "send/FeeOracle.kt", "nonevm/SolanaTx.kt",
            "chains/Hex.kt",
        )) {
            val text = mainFile(file)
            assertFalse("$file BigInteger.TWO", text.contains("BigInteger.TWO"))
            assertFalse(
                "$file BigInteger longValueExact",
                text.contains(".longValueExact()") &&
                    !text.contains("movePointRight"),
            )
        }
        // Decision (item 12): NO global uncaught-exception
        // handler — it would mask funds-safety failures and
        // cannot show a recovery screen without a process
        // restart anyway. Recorded in CRASH-INVESTIGATION.md.
        // Password-step audit: submit off main thread with
        // busy/disable, prompt authenticate guarded, real
        // password fields, pendingHashes type-drift safe.
        assertTrue(vm.contains("fun createWalletAsync("))
        assertTrue(vm.contains("fun unlockWithPasswordAsync("))
        assertTrue(vm.contains("withContext(Dispatchers.IO)"))
        assertTrue(vm.contains("account_visible_indices")) // C3 hide/restore visible set
        assertTrue(main.contains("biometric prompt failed"))
        val onboarding = mainFile("ui/screens/Onboarding.kt")
        assertTrue(onboarding.contains("createWalletAsync("))
        assertTrue(onboarding.contains("passwordField = true"))
        assertTrue(onboarding.contains("passwordCtaEnabled(password, confirm, busy)"))
        assertTrue(onboarding.contains("working = busy"))
        val unlock = mainFile("ui/screens/Unlock.kt")
        assertTrue(unlock.contains("unlockWithPasswordAsync("))
        assertTrue(unlock.contains("passwordField = true"))
        val app = mainFile("WalletApplication.kt")
        assertFalse(app.contains("setDefaultUncaughtExceptionHandler"))
        assertFalse(main.contains("setDefaultUncaughtExceptionHandler"))
    }

    @Test
    fun versionInstallsOverCrashingBuild() {
        val props = listOf(
            File("version.properties"),
            File("../version.properties"),
        ).first { it.isFile }.readText()
        // 60 / 0.10.38 (ClickTour expansion) installs over
        // 21 / 0.9.9 and therefore,
        // monotonically, over the crashing v2 build this
        // test guards. Code only ever moves up (F5 scheme).
        assertTrue(props.contains("versionCode=65"))
        assertTrue(props.contains("versionName=0.10.43"))
    }
}

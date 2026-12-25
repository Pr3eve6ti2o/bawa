package com.bawa.wallet.data

import android.content.Context
import androidx.room.Room
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.bawa.wallet.tokens.TokenRepository
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Background portfolio refresh (SPEC.md: 15-minute WorkManager cadence).
 * Refreshes native balances AND the account's tracked tokens: the
 * tracked set comes from [TokenRepository.trackedRefs] — the same
 * source the foreground refresh (WalletViewModel.refreshAll) passes
 * to BalanceService — so a background pass updates exactly what a
 * foreground pass would. (DEEP-LEVEL data/engine F1: this worker
 * previously called refresh with the default empty token set, so
 * token balances only ever moved in the foreground.)
 */
class PortfolioRefreshWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result =
        // B0-CRASH-HARDENING: a database/network fault in the
        // background pass must return retry/failure — an
        // uncaught throw crashed the whole process every
        // 15 minutes. Cancellation still propagates.
        PortfolioRefreshRunner.guarded { doWorkGuarded() }

    private suspend fun doWorkGuarded(): Result {
        val account = inputData.getString(KEY_ACCOUNT) ?: return Result.failure()
        // AUD-047: prefer the application's shared database.
        // This worker used to build (and close) a SECOND Room
        // instance over the same file while the app was alive —
        // two instances over one file race, and closing ours
        // invalidated shared state. The private builder remains
        // only for when the shared instance is unavailable, and
        // only that instance is closed.
        val app = applicationContext as? com.bawa.wallet.WalletApplication
        val shared = app?.let { runCatching { it.db }.getOrNull() }
        val repository = app?.let { runCatching { it.tokenRepository }.getOrNull() }
        if (shared != null && repository != null) {
            val outcomes = PortfolioRefreshRunner.refresh(
                account,
                trackedRefs = { repository.trackedRefs() },
                refresh = { acct, refs -> BalanceService(shared).refresh(acct, refs) },
            )
            checkSettlements(shared, account)
            // DL-120 (documented semantics, behaviour unchanged):
            // success means AT LEAST ONE chain refreshed — a
            // mostly-failed pass is not retried with backoff,
            // because the 15-minute cadence is itself the retry
            // and per-chain failures keep their cached values;
            // only a total failure (no chain refreshed) earns
            // Result.retry().
            return if (outcomes.values.any { it }) Result.success() else Result.retry()
        }
        // Same migration chain as WalletApplication — without it this
        // builder cannot open a database file from an older schema
        // version at all (the chain is now 1->9; the gap predates it).
        val db = Room.databaseBuilder(applicationContext, AppDatabase::class.java, AppDatabase.NAME)
            .addMigrations(*ALL_MIGRATIONS)
            .build()
        try {
            val outcomes = PortfolioRefreshRunner.refresh(
                account,
                trackedRefs = { TokenRepository(db).trackedRefs() },
                refresh = { acct, refs -> BalanceService(db).refresh(acct, refs) },
            )
            checkSettlements(db, account)
            // Any-single-chain success counts as success (DL-120,
            // see the shared-instance branch above).
            return if (outcomes.values.any { it }) Result.success() else Result.retry()
        } finally {
            db.close()
        }
    }

    // PR-6 (plan 4.8): the same pass observes tracked pending
    // transactions for settlements. Its outcome never decides the
    // job's result — a settle read that fails is retried by the
    // next cadence, like every other read here. DEEP-LEVEL
    // data/engine F3: a failure here now leaves a log trace
    // instead of vanishing into the runCatching.
    private suspend fun checkSettlements(db: AppDatabase, account: String) {
        runCatching { SettleObserver.check(applicationContext, db, account) }
            .onFailure {
                // JOB5-WAVE4A: cancellation is not a settle-check
                // failure — it propagates (house pattern).
                if (it is CancellationException) throw it
                android.util.Log.w(
                    "PortfolioRefreshWorker",
                    "settle check failed: ${it.javaClass.simpleName}",
                )
            }
    }

    companion object {
        const val KEY_ACCOUNT = "account"
        private const val WORK_NAME = "portfolio-refresh"

        fun schedule(context: Context, account: String) {
            val request = PeriodicWorkRequestBuilder<PortfolioRefreshWorker>(15, TimeUnit.MINUTES)
                .setInputData(workDataOf(KEY_ACCOUNT to account))
                // Error-fix 2026-12-25: every read in this
                // worker is a network read; without the
                // constraint it woke offline, failed every
                // chain and earned a backoff retry.
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            // B0: scheduling is best-effort background work; a
            // WorkManager fault must not crash the send path
            // that asked for it.
            runCatching {
                WorkManager.getInstance(context)
                    .enqueueUniquePeriodicWork(
                        WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request,
                    )
            }.onFailure {
                android.util.Log.w(
                    "PortfolioRefreshWorker",
                    "schedule failed: ${it.javaClass.simpleName}",
                )
            }
        }

        /**
         * Error-fix 2026-12-25: the worker exists while there
         * is something to check (notePendingHash schedules it).
         * When the last pending hash settles/prunes, or the
         * wallet is replaced, it must stop — previously it ran
         * every 15 minutes for the old account forever.
         * Best-effort like schedule(): never crashes a caller.
         */
        fun cancel(context: Context) {
            runCatching {
                WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
            }.onFailure {
                android.util.Log.w(
                    "PortfolioRefreshWorker",
                    "cancel failed: ${it.javaClass.simpleName}",
                )
            }
        }
    }
}

/**
 * The background refresh's wiring, extracted so it is unit-testable
 * without WorkManager: the tracked-token source is consulted and
 * its result is handed to the refresh verbatim — the pre-F1 worker
 * never consulted a source at all and let BalanceService's empty
 * default stand. An account that tracks no tokens passes an empty
 * list through unchanged (BalanceService's AUD-023 eviction guard
 * already treats an empty set as "no tracked set", never as
 * "evict everything").
 */
internal object PortfolioRefreshRunner {
    /**
     * B0-CRASH-HARDENING: the worker's never-throw shell.
     * Ordinary failures earn Result.retry() (the 15-minute
     * cadence plus backoff is the recovery); an Error earns
     * Result.failure() rather than a retry loop. Both are
     * logged — nothing is silently swallowed.
     */
    suspend fun guarded(
        onFailure: (Throwable) -> Unit = { e ->
            android.util.Log.w(
                "PortfolioRefreshWorker",
                "background refresh failed: ${e.javaClass.simpleName}",
            )
        },
        block: suspend () -> androidx.work.ListenableWorker.Result,
    ): androidx.work.ListenableWorker.Result =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onFailure(e)
            androidx.work.ListenableWorker.Result.retry()
        } catch (e: Throwable) {
            onFailure(e)
            androidx.work.ListenableWorker.Result.failure()
        }

    suspend fun refresh(
        account: String,
        trackedRefs: suspend () -> List<TokenRef>,
        refresh: suspend (String, List<TokenRef>) -> Map<Long, Boolean>,
    ): Map<Long, Boolean> = refresh(account, trackedRefs())
}

package com.bawa.wallet.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.bawa.wallet.MainActivity
import com.bawa.wallet.R
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.HistoryService
import com.bawa.wallet.history.SettleNotificationPolicy
import kotlinx.coroutines.CancellationException

/**
 * PR-6 (pipeline plan 4.8): the background settle observer.
 * Runs inside the existing WorkManager refresh
 * (PortfolioRefreshWorker): for every chain still carrying
 * tracked pending hashes, it re-reads history and notes which
 * tracked hashes now stand in history as mined items — those
 * have settled. SettleNotificationPolicy decides which of
 * them may post (tracked + never notified); this object is
 * the Android glue: prefs, the history read, the persisted
 * notified set, and the notification post (own channel,
 * permission-checked, never a request).
 *
 * Permission discipline (W23, corrected error-fix
 * 2026-12-25): this observer NEVER asks for the notification
 * permission and never shows priming — the one ask happens in
 * the foreground (AppRoot, wallet unlocked with a transaction
 * pending; SettleNotificationPolicy.shouldRequestPermission).
 * On API 33+ a post happens only when the permission already
 * stands granted. Without it the settlement is NOT recorded
 * as notified: the old code marked it notified anyway, so a
 * later grant could never announce it. It stays eligible and
 * posts on the first pass after a grant, while still tracked.
 *
 * Scope honesty: the pending record is the wallet's EVM
 * intent record (notePendingHash). BTC/SOL sends are not in
 * it — their sends complete synchronously in their forms —
 * so settlements observed here are EVM settlements.
 */
object SettleObserver {

    const val CHANNEL_ID = "transaction-updates"

    suspend fun check(context: Context, db: AppDatabase, account: String) {
        val appContext = context.applicationContext
        val prefs = (appContext as? WalletApplication)?.prefs
            ?: appContext.getSharedPreferences(com.bawa.wallet.SettingsPrefs.NAME, Context.MODE_PRIVATE)
        // The tracked set across all chains first: the
        // policy's pruning is judged against the whole set,
        // not per chain.
        val pendingByChain = Chain.ALL.map { chain ->
            chain to (prefs.getStringSet(SettleNotificationPolicy.pendingHashesKey(chain.chainId, account), emptySet())
                ?.map { it.lowercase() }?.toSet() ?: emptySet())
        }
        val trackedKeys = pendingByChain.flatMap { (chain, hashes) ->
            hashes.map { SettleNotificationPolicy.key(chain.chainId, it) }
        }.toSet()
        if (trackedKeys.isEmpty()) return
        val historyService = HistoryService(db)
        val settled = mutableListOf<SettleNotificationPolicy.Settled>()
        for ((chain, pending) in pendingByChain) {
            if (pending.isEmpty()) continue
            // A failed read observes nothing for this chain —
            // its hashes stay tracked and unannounced, to be
            // seen (or not) at the next cadence. Never a
            // failure of the refresh itself. DEEP-LEVEL
            // data/engine F3: the failure now leaves a log
            // trace instead of vanishing with the discarded
            // result; cancellation still propagates.
            val items = runCatching {
                historyService.history(chain, account, pending)
            }.onFailure {
                if (it is CancellationException) throw it
                android.util.Log.w(
                    "SettleObserver",
                    "settle history read failed for chain ${chain.name} (${chain.chainId}): ${it.javaClass.simpleName}",
                )
            }.getOrNull() ?: continue
            items.filter { !it.pending && it.hash.lowercase() in pending }.forEach { item ->
                settled += SettleNotificationPolicy.Settled(
                    chainId = chain.chainId,
                    hash = item.hash,
                    confirmed = item.status.equals("ok", ignoreCase = true),
                )
            }
        }
        val notifiedKey = SettleNotificationPolicy.notifiedKey(account)
        val alreadyNotified = prefs.getStringSet(notifiedKey, emptySet())?.toSet() ?: emptySet()
        val toNotify = SettleNotificationPolicy.toNotify(trackedKeys, settled, alreadyNotified)
        // Only settlements that actually posted join the
        // notified set (error-fix 2026-12-25): a permission-
        // denied or notifications-off pass leaves them
        // eligible for the first pass after a grant.
        val posted = toNotify.filter { post(appContext, it) }
        // Persist in the same pass that posts: a settlement
        // can never be announced twice, and entries for
        // hashes the app has since pruned retire here.
        val next = SettleNotificationPolicy.nextNotified(alreadyNotified, trackedKeys, posted)
        if (next != alreadyNotified) {
            prefs.edit().putStringSet(notifiedKey, next).apply()
        }
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Transaction updates",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply { description = "Local notifications when a transaction settles" },
            )
        }
    }

    private fun post(context: Context, settled: SettleNotificationPolicy.Settled): Boolean {
        return runCatching {
            ensureChannel(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                // No permission: nothing honest to post, and
                // NOT marked notified (see the class doc).
                return@runCatching false
            }
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                // Notifications switched off for the app: a
                // post would be silently dropped, so it does
                // not count as announced either.
                return@runCatching false
            }
            val chainName = Chain.ALL.firstOrNull { it.chainId == settled.chainId }?.name
                ?: "the network"
            val notification = if (settled.confirmed) {
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setContentTitle("Transaction confirmed")
                    .setContentText("A transaction on $chainName has confirmed.")
            } else {
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setContentTitle("Transaction failed")
                    .setContentText(
                        "A transaction on $chainName failed. Its network fee was still charged.",
                    )
            }
                .setSmallIcon(R.drawable.ic_notification_wallet)
                .setColor(ContextCompat.getColor(context, R.color.brand_primary))
                .setContentIntent(
                    PendingIntent.getActivity(
                        context, 0,
                        Intent(context, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(
                // DL-125: the strong-mix id, not String.hashCode.
                SettleNotificationPolicy.notificationId(settled.chainId, settled.hash),
                notification,
            )
            true
        }.onFailure {
            // DEEP-LEVEL data/engine F3: a failed post (channel,
            // icon, notification manager) was previously dropped
            // silently with the runCatching result. The
            // settlement stays un-notified and eligible next
            // pass — the never-fail contract is unchanged —
            // but the failure now leaves a trace.
            android.util.Log.w(
                "SettleObserver",
                "settle notification post failed for chain ${settled.chainId}: ${it.javaClass.simpleName}",
            )
        }.getOrDefault(false)
    }
}

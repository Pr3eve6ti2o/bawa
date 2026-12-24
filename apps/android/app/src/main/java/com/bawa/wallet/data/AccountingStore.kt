package com.bawa.wallet.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.bawa.wallet.accounting.AccountingEvent
import com.bawa.wallet.accounting.EventKind
import com.bawa.wallet.accounting.Family
import com.bawa.wallet.accounting.PriceTier
import com.bawa.wallet.accounting.Provenance
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G30 storage (design §7.1). Three tables:
 *
 *  - [AccountingEventEntity] — the append-only event journal. The unit of
 *    truth: rows are never mutated in place except the two sanctioned data
 *    events of §4.3/§7.2 — an UNKNOWN price upgraded to ESTIMATED when a
 *    daily candle lands, and a journal event's fee fields filled from the
 *    history corpus once the transaction is indexed (the fee actually paid
 *    is only knowable after the fact; the journal writes value legs at
 *    broadcast time, when only the worst-case fee exists).
 *  - [CostLotEntity] / [CostMatchEntity] — DERIVED tables, wiped and rebuilt
 *    per pool by the FIFO engine (rebuild-don't-mutate, §7.1). Their ids are
 *    the event ids of the accounting events that created them, which are
 *    deterministic (see [accountingEventKey]), so a rebuild reproduces the
 *    same derived rows for the same event stream.
 *
 * All quantities are raw-unit decimal strings and all money is USD decimal
 * strings — the PriceEntity/BalanceEntity precedent; no floating point is
 * ever stored.
 */
@Entity(
    tableName = "accounting_events",
    primaryKeys = ["account", "chainId", "txHash", "legIndex", "kind"],
)
data class AccountingEventEntity(
    /** Account address, lowercase (EVM address / BTC address / SOL pubkey). */
    val account: String,
    /** One of Family.name — EVM / BTC / SOL. */
    val family: String,
    /** EVM chain id, or the family sentinel (-1 BTC, -2 SOL). */
    val chainId: Long,
    /** Lowercase tx hash (or the family's tx id). */
    val txHash: String,
    /** Position of this leg within its transaction (AccountingEvents). */
    val legIndex: Int,
    val timestampMillis: Long,
    /** One of EventKind.name. */
    val kind: String,
    /** "chainId:contract" or "chainId:native" (AssetKeys). */
    val assetKey: String,
    /** Raw units moved, decimal string. */
    val amountRaw: String,
    /** USD price of one whole unit at the event; null = unknown. */
    val unitPriceUsd: String?,
    /** One of PriceTier.name. */
    val priceTier: String,
    /** One of Provenance.name. */
    val provenance: String,
    val feeAssetKey: String?,
    val feeAmountRaw: String?,
    val feeUsd: String?,
)

/** A derived lot (design §7.1 cost_lots). PK = the acquisition event's key. */
@Entity(tableName = "cost_lots", primaryKeys = ["account", "assetKey", "acquiredEventKey"])
data class CostLotEntity(
    val account: String,
    val assetKey: String,
    /** accountingEventKey of the ACQUIRE / OWN_TRANSFER_IN / REWARD event. */
    val acquiredEventKey: String,
    val acquiredAtMillis: Long,
    /** Remaining raw quantity in this lot after the rebuild. */
    val amountRaw: String,
    val unitCostUsd: String?,
    val priceTier: String,
)

/** A derived disposal↔lot match (design §7.1 cost_matches). */
@Entity(tableName = "cost_matches", primaryKeys = ["account", "assetKey", "disposalEventKey", "lotEventKey"])
data class CostMatchEntity(
    val account: String,
    val assetKey: String,
    /** accountingEventKey of the disposing event; synthetic disposals use a
     *  "synthetic:..." key (fee micro-disposals point at the event that
     *  carried the fee; reconciliation's invented disposal uses
     *  "synthetic:unrecorded"). */
    val disposalEventKey: String,
    val lotEventKey: String,
    val amountRaw: String,
    /** Null = this slice's gain is uncomputable (unknown basis/proceeds). */
    val realisedGainUsd: String?,
)

@Dao
interface AccountingDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEvent(event: AccountingEventEntity): Long

    /** Used only when a JOURNAL event supersedes a backfill event for the
     *  same natural key (the journal is authoritative for its own
     *  executions, design §7.2). */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replaceEvent(event: AccountingEventEntity)

    @Query("SELECT * FROM accounting_events WHERE account = :account AND chainId = :chainId AND txHash = :txHash AND legIndex = :legIndex AND kind = :kind")
    suspend fun event(
        account: String, chainId: Long, txHash: String, legIndex: Int, kind: String,
    ): AccountingEventEntity?

    // AUD-046: the full (timestamp, leg, hash, kind) order is
    // the FIFO rebuild's input order — with only (timestamp,
    // leg) the order of same-millisecond events was whatever
    // SQLite felt like, so two rebuilds could pair lots
    // differently.
    @Query("SELECT * FROM accounting_events WHERE account = :account AND chainId = :chainId ORDER BY timestampMillis ASC, legIndex ASC, txHash ASC, kind ASC")
    suspend fun eventsForAccountChain(account: String, chainId: Long): List<AccountingEventEntity>

    @Query("SELECT * FROM accounting_events WHERE account = :account AND chainId = :chainId AND txHash = :txHash ORDER BY legIndex ASC")
    suspend fun eventsForTx(account: String, chainId: Long, txHash: String): List<AccountingEventEntity>

    /** The §4.3 sanctioned upgrade: UNKNOWN -> ESTIMATED when a candle lands. */
    @Query("UPDATE accounting_events SET unitPriceUsd = :unitPriceUsd, priceTier = 'ESTIMATED' WHERE account = :account AND chainId = :chainId AND txHash = :txHash AND legIndex = :legIndex AND kind = :kind AND priceTier = 'UNKNOWN'")
    suspend fun upgradeEventPrice(
        account: String, chainId: Long, txHash: String, legIndex: Int, kind: String, unitPriceUsd: String,
    )

    /** The §7.2 fee fill: a journal event learns its transaction's actual fee
     *  from the history corpus. Only fills fields that are still null. */
    @Query("UPDATE accounting_events SET feeAssetKey = :feeAssetKey, feeAmountRaw = :feeAmountRaw, feeUsd = :feeUsd WHERE account = :account AND chainId = :chainId AND txHash = :txHash AND legIndex = :legIndex AND kind = :kind AND feeAmountRaw IS NULL")
    suspend fun fillEventFee(
        account: String, chainId: Long, txHash: String, legIndex: Int, kind: String,
        feeAssetKey: String, feeAmountRaw: String, feeUsd: String?,
    )

    @Query("DELETE FROM cost_lots WHERE account = :account AND assetKey = :assetKey")
    suspend fun deleteLotsForPool(account: String, assetKey: String)

    @Query("DELETE FROM cost_matches WHERE account = :account AND assetKey = :assetKey")
    suspend fun deleteMatchesForPool(account: String, assetKey: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLots(lots: List<CostLotEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMatches(matches: List<CostMatchEntity>)

    @Query("SELECT * FROM cost_lots WHERE account = :account AND assetKey = :assetKey ORDER BY acquiredAtMillis ASC")
    suspend fun lotsForPool(account: String, assetKey: String): List<CostLotEntity>

    @Query("SELECT COUNT(*) FROM accounting_events WHERE account = :account")
    suspend fun eventCount(account: String): Int

    /** The failed-broadcast correction: when the chain proves a transaction
     *  reverted, its journal value legs (written at broadcast time, §7.2)
     *  are removed — the chain is the arbiter of what actually moved. The
     *  backfill pass re-inserts the FEE_ONLY event for the same hash. */
    @Query("DELETE FROM accounting_events WHERE account = :account AND chainId = :chainId AND txHash = :txHash")
    suspend fun deleteEventsForTx(account: String, chainId: Long, txHash: String)
}

/**
 * The deterministic storage identity of an event, derived from its natural
 * key. Lots and matches reference events by this key, so derived rows are
 * stable across rebuilds (the design's `acquiredEventId`/`disposalEventId`,
 * realised as the natural key because accounting_events' primary key is the
 * natural key itself, §7.1).
 */
fun accountingEventKey(account: String, chainId: Long, txHash: String, legIndex: Int, kind: String): String =
    "${account.lowercase()}|$chainId|${txHash.lowercase()}|$legIndex|$kind"

fun accountingEventKey(event: AccountingEvent): String =
    accountingEventKey(event.account, event.chainId, event.txHash, event.legIndex, event.kind.name)

fun AccountingEvent.toEntity(): AccountingEventEntity = AccountingEventEntity(
    account = account.lowercase(),
    family = family.name,
    chainId = chainId,
    txHash = txHash.lowercase(),
    legIndex = legIndex,
    timestampMillis = timestampMillis,
    kind = kind.name,
    assetKey = assetKey,
    amountRaw = amountRaw.toString(),
    unitPriceUsd = unitPriceUsd?.toPlainString(),
    priceTier = priceTier.name,
    provenance = provenance.name,
    feeAssetKey = feeAssetKey,
    feeAmountRaw = feeAmountRaw?.toString(),
    feeUsd = feeUsd?.toPlainString(),
)

/**
 * DEEP-FIX (DL-112): the defensive decode. A stored row whose
 * enum or number strings this build cannot read (schema drift
 * across an upgrade, a corrupt write) decodes to null and is
 * SKIPPED by pool reads — the strict [toDomain] threw, and one
 * bad row took down the account's whole accounting read.
 */
fun AccountingEventEntity.toDomainOrNull(id: Long): AccountingEvent? =
    runCatching { toDomain(id) }.getOrNull()

fun AccountingEventEntity.toDomain(id: Long): AccountingEvent = AccountingEvent(
    id = id,
    account = account,
    family = Family.valueOf(family),
    chainId = chainId,
    txHash = txHash,
    legIndex = legIndex,
    timestampMillis = timestampMillis,
    kind = EventKind.valueOf(kind),
    assetKey = assetKey,
    amountRaw = BigInteger(amountRaw),
    unitPriceUsd = unitPriceUsd?.let { BigDecimal(it) },
    priceTier = PriceTier.valueOf(priceTier),
    provenance = Provenance.valueOf(provenance),
    feeAssetKey = feeAssetKey,
    feeAmountRaw = feeAmountRaw?.let { BigInteger(it) },
    feeUsd = feeUsd?.let { BigDecimal(it) },
)

// Numeric ids inside one rebuild are assigned sequentially by
// AccountingService over the pool's resolved event list (they only link
// lots and matches within that rebuild); the persisted link is the string
// key above. (Plain comment, not KDoc: this block sits at end of file and
// documents no single declaration — JOB5-WAVE4A, DL-113.)

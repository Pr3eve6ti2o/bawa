package com.bawa.wallet.data

import androidx.room.Database
import androidx.room.RoomDatabase

// DEEP-FIX (DL-116): split out of BalanceStore.kt — contents identical, same package.
@Database(
    entities = [BalanceEntity::class, CustomTokenEntity::class, HistoryEntity::class, PriceEntity::class, PortfolioSnapshotEntity::class, TxNoteEntity::class, ContactEntity::class, ContactAddressEntity::class, AccountingEventEntity::class, CostLotEntity::class, CostMatchEntity::class],
    version = 9,
    // JOB5-PRACTICES #34: schemas are exported to app/schemas (the
    // room.schemaLocation KSP arg in app/build.gradle.kts). Only
    // 9.json is checked in (error-fix 2026-12-25 honesty note):
    // schemas 1-8 were never exported, so migrations 1->9 CANNOT
    // be test-verified against real old-version schema fixtures —
    // do not claim otherwise. Future versions export beside 9.json.
    // The JSON is generated at build time, never edited by hand.
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun balanceDao(): BalanceDao
    abstract fun customTokenDao(): CustomTokenDao
    abstract fun historyDao(): HistoryDao
    abstract fun priceDao(): PriceDao
    abstract fun portfolioSnapshotDao(): PortfolioSnapshotDao
    abstract fun txNoteDao(): TxNoteDao
    abstract fun contactDao(): ContactDao
    abstract fun accountingDao(): AccountingDao

    companion object {
        const val NAME = "bawa-wallet.db"
    }
}

package com.example.mobilepos.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        Category::class, Product::class, StockMovement::class, Party::class, Sale::class, SaleItem::class,
        Purchase::class, PurchaseItem::class, Payment::class, RepairJob::class, RepairPart::class, Expense::class,
    ],
    version = 2,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): ShopDao

    companion object {
        const val NAME = "shop.db"

        // TRUNCATE journal keeps everything in one file, so backup = copy that file.
        fun open(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .setJournalMode(JournalMode.TRUNCATE)
                .addMigrations(MIGRATION_1_2)
                .build()

        /** v2: customers/suppliers can be deleted (hidden) without losing their history. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Party ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}

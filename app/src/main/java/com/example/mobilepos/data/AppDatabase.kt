package com.example.mobilepos.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        Category::class, Product::class, StockMovement::class, Party::class, Sale::class, SaleItem::class,
        Purchase::class, PurchaseItem::class, Payment::class, RepairJob::class, RepairPart::class, Expense::class,
    ],
    version = 1,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): ShopDao

    companion object {
        const val NAME = "shop.db"

        // TRUNCATE journal keeps everything in one file, so backup = copy that file.
        fun open(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .setJournalMode(JournalMode.TRUNCATE)
                .build()
    }
}

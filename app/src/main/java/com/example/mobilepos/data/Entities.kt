package com.example.mobilepos.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// Money is whole PKR rupees (Long). Dates are epoch millis.

@Entity
data class Category(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String)

@Entity(indices = [Index(value = ["barcode"], unique = true), Index("name")])
data class Product(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val categoryId: Long? = null,
    val brand: String = "",
    val model: String = "",      // compatible phone model, e.g. "iPhone 13"
    val color: String = "",
    val barcode: String? = null, // manufacturer barcode; null for loose items
    val shelf: String = "",      // free text, e.g. "Rack A-3"
    val costPrice: Long = 0,
    val salePrice: Long = 0,
    val qty: Int = 0,
    val minQty: Int = 0,
    val isPart: Boolean = false, // repair part vs accessory
    val archived: Boolean = false,
) {
    /** Shop code for items without a barcode; searchable as "MP00012". */
    val code: String get() = barcode ?: "MP%05d".format(id)
    val lowStock: Boolean get() = qty <= minQty
    val title: String get() = listOf(name, model, color).filter { it.isNotBlank() }.joinToString(" · ")
}

object MoveType {
    const val PURCHASE = "PURCHASE"
    const val SALE = "SALE"
    const val SALE_RETURN = "SALE_RETURN"
    const val ADJUST = "ADJUST"
    const val REPAIR = "REPAIR"
}

@Entity(indices = [Index("productId")])
data class StockMovement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val delta: Int,
    val type: String,
    val refId: Long? = null,
    val date: Long = System.currentTimeMillis(),
    val note: String = "",
)

/** Customers and suppliers share one table, told apart by [type]. */
@Entity
data class Party(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String, // PartyType.CUSTOMER / SUPPLIER
    val name: String,
    val phone: String = "",
    val note: String = "",
    /** Deleted from the lists; kept so past bills and repairs still show the name. */
    val archived: Boolean = false,
)

object PartyType {
    const val CUSTOMER = "C"
    const val SUPPLIER = "S"
}

/**
 * A sale. A return is also a Sale row with negative quantities/total and [returnOf] set,
 * so totals, profit and udhaar balances net out with no special cases.
 */
@Entity(indices = [Index("customerId"), Index("date")])
data class Sale(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long? = null,
    val date: Long = System.currentTimeMillis(),
    val subtotal: Long,
    val discount: Long = 0,
    val total: Long,
    val paid: Long,
    val method: String = "Cash",
    val returnOf: Long? = null,
    val note: String = "",
)

@Entity(indices = [Index("saleId"), Index("productId")])
data class SaleItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val saleId: Long = 0,
    val productId: Long,
    val name: String,
    val qty: Int,
    val unitPrice: Long,
    val unitCost: Long,
)

@Entity(indices = [Index("supplierId"), Index("date")])
data class Purchase(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val supplierId: Long? = null,
    val date: Long = System.currentTimeMillis(),
    val total: Long,
    val paid: Long,
    val note: String = "",
)

@Entity(indices = [Index("purchaseId")])
data class PurchaseItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val purchaseId: Long = 0,
    val productId: Long,
    val name: String,
    val qty: Int,
    val unitCost: Long,
)

/**
 * A manual khata entry. Positive = money received from a customer / paid to a supplier
 * (balance goes down). Negative = udhaar given to a customer / bill or charge from a supplier
 * (balance goes up).
 */
@Entity(indices = [Index("partyId")])
data class Payment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val partyId: Long,
    val amount: Long,
    val date: Long = System.currentTimeMillis(),
    val note: String = "",
)

object RepairStatus {
    const val RECEIVED = "RECEIVED"
    const val IN_PROGRESS = "IN_PROGRESS"
    const val READY = "READY"
    const val DELIVERED = "DELIVERED"
    const val CANCELLED = "CANCELLED"
    val open = listOf(RECEIVED, IN_PROGRESS, READY)
}

/** [total]/[paid] are set on delivery; only DELIVERED jobs count toward balances and income. */
@Entity(indices = [Index("customerId"), Index("status")])
data class RepairJob(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long,
    val device: String,
    val imei: String = "",
    val problem: String,
    val status: String = RepairStatus.RECEIVED,
    val estimate: Long = 0,
    val advance: Long = 0,
    val labour: Long = 0,
    val total: Long = 0,
    val paid: Long = 0,
    val receivedAt: Long = System.currentTimeMillis(),
    val deliveredAt: Long? = null,
    val note: String = "",
)

@Entity(indices = [Index("jobId")])
data class RepairPart(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val jobId: Long,
    val productId: Long,
    val name: String,
    val qty: Int,
    val unitCost: Long,
    val unitPrice: Long,
)

@Entity(indices = [Index("date")])
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: Long = System.currentTimeMillis(),
    val category: String,
    val amount: Long,
    val note: String = "",
)

// ---- Query result shapes ----

data class PartyWithBalance(@Embedded val party: Party, val balance: Long)

/** One line in a customer/supplier ledger. balance effect = amount - paid. */
data class LedgerRow(val date: Long, val kind: String, val ref: Long, val amount: Long, val paid: Long, val note: String)

data class ProductQty(val productId: Long, val qty: Int)

data class TopProduct(val name: String, val qty: Int, val amount: Long)

data class SaleWithName(@Embedded val sale: Sale, val customerName: String?)

data class PurchaseWithName(@Embedded val purchase: Purchase, val supplierName: String?)

data class RepairWithName(@Embedded val job: RepairJob, val customerName: String, val customerPhone: String)

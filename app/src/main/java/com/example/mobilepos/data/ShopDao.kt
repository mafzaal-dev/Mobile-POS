package com.example.mobilepos.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * All shop data access. Every stock change goes through [moveStock] so Product.qty and the
 * StockMovement ledger never disagree.
 */
@Dao
abstract class ShopDao {

    // ---------- Categories ----------
    @Query("SELECT * FROM Category ORDER BY name")
    abstract fun categories(): Flow<List<Category>>

    @Upsert protected abstract suspend fun upsertCategory(c: Category): Long

    @Query("SELECT id FROM Category WHERE name = :name COLLATE NOCASE LIMIT 1")
    protected abstract suspend fun categoryId(name: String): Long?

    /** Adds a category, or returns the existing one with the same name (ignoring case). */
    @Transaction
    open suspend fun saveCategory(c: Category): Long = categoryId(c.name.trim()) ?: upsertCategory(c.copy(name = c.name.trim()))

    // ---------- Products ----------
    @Query(
        """SELECT * FROM Product WHERE archived = 0
           AND (:q = '' OR name LIKE '%' || :q || '%' OR model LIKE '%' || :q || '%'
                OR brand LIKE '%' || :q || '%' OR color LIKE '%' || :q || '%' OR shelf LIKE '%' || :q || '%'
                OR barcode LIKE '%' || :q || '%' OR id = :codeId)
           AND (:categoryId IS NULL OR categoryId = :categoryId)
           AND (:lowOnly = 0 OR qty <= minQty)
           ORDER BY name"""
    )
    abstract fun products(q: String, codeId: Long, categoryId: Long?, lowOnly: Boolean): Flow<List<Product>>

    @Query("SELECT * FROM Product WHERE id = :id")
    abstract suspend fun product(id: Long): Product?

    @Query("SELECT * FROM Product WHERE id = :id")
    abstract fun productFlow(id: Long): Flow<Product?>

    @Query("SELECT * FROM Product WHERE barcode = :code AND archived = 0 LIMIT 1")
    abstract suspend fun productByBarcode(code: String): Product?

    @Insert abstract suspend fun insertProduct(p: Product): Long

    @Query(
        """UPDATE Product SET name=:name, categoryId=:categoryId, brand=:brand, model=:model, color=:color,
           barcode=:barcode, shelf=:shelf, costPrice=:costPrice, salePrice=:salePrice, minQty=:minQty,
           isPart=:isPart, archived=:archived WHERE id=:id"""
    )
    protected abstract suspend fun updateProductFields(
        id: Long, name: String, categoryId: Long?, brand: String, model: String, color: String,
        barcode: String?, shelf: String, costPrice: Long, salePrice: Long, minQty: Int,
        isPart: Boolean, archived: Boolean,
    )

    /** Saves product details. Never touches qty: stock only changes through [moveStock]. */
    @Transaction
    open suspend fun saveProduct(p: Product, openingQty: Int = 0): Long {
        if (p.id == 0L) {
            val id = insertProduct(p.copy(qty = 0))
            if (openingQty != 0) moveStock(id, openingQty, MoveType.ADJUST, null, "Opening stock")
            return id
        }
        with(p) {
            updateProductFields(id, name, categoryId, brand, model, color, barcode, shelf, costPrice,
                salePrice, minQty, isPart, archived)
        }
        return p.id
    }

    @Query("UPDATE Product SET qty = qty + :delta WHERE id = :productId")
    protected abstract suspend fun addQty(productId: Long, delta: Int)

    @Insert protected abstract suspend fun insertMovement(m: StockMovement)

    @Transaction
    open suspend fun moveStock(productId: Long, delta: Int, type: String, refId: Long?, note: String = "") {
        addQty(productId, delta)
        insertMovement(StockMovement(productId = productId, delta = delta, type = type, refId = refId, note = note))
    }

    @Query("SELECT * FROM StockMovement WHERE productId = :productId ORDER BY date DESC LIMIT 100")
    abstract fun movements(productId: Long): Flow<List<StockMovement>>

    // ---------- Parties (customers / suppliers) ----------
    @Upsert abstract suspend fun saveParty(p: Party): Long

    @Query("SELECT * FROM Party WHERE id = :id")
    abstract fun partyFlow(id: Long): Flow<Party?>

    @Query("SELECT * FROM Party WHERE id = :id")
    abstract suspend fun party(id: Long): Party?

    /** Positive balance = customer owes the shop / shop owes the supplier. */
    @Query(
        """SELECT p.*, (
             COALESCE((SELECT SUM(total - paid) FROM Sale WHERE customerId = p.id), 0)
           + COALESCE((SELECT SUM(total - paid) FROM RepairJob WHERE customerId = p.id AND status = 'DELIVERED'), 0)
           + COALESCE((SELECT SUM(total - paid) FROM Purchase WHERE supplierId = p.id), 0)
           - COALESCE((SELECT SUM(amount) FROM Payment WHERE partyId = p.id), 0)
           ) AS balance
           FROM Party p WHERE p.type = :type AND p.archived = 0 AND (:q = '' OR p.name LIKE '%' || :q || '%' OR p.phone LIKE '%' || :q || '%')
           ORDER BY balance DESC, p.name"""
    )
    abstract fun parties(type: String, q: String): Flow<List<PartyWithBalance>>

    @Query(
        """SELECT date, 'SALE' AS kind, id AS ref, total AS amount, paid, note FROM Sale WHERE customerId = :id
           UNION ALL SELECT deliveredAt AS date, 'REPAIR' AS kind, id AS ref, total AS amount, paid, device AS note FROM RepairJob
                     WHERE customerId = :id AND status = 'DELIVERED'
           UNION ALL SELECT date, 'PURCHASE' AS kind, id AS ref, total AS amount, paid, note FROM Purchase WHERE supplierId = :id
           UNION ALL SELECT date, 'PAYMENT' AS kind, id AS ref, 0 AS amount, amount AS paid, note FROM Payment WHERE partyId = :id
           ORDER BY date DESC"""
    )
    abstract fun ledger(id: Long): Flow<List<LedgerRow>>

    @Insert abstract suspend fun insertPayment(p: Payment): Long

    @Query("DELETE FROM Payment WHERE id = :id")
    abstract suspend fun deletePayment(id: Long)

    /** Hides a customer/supplier. Their sales, repairs and purchases keep pointing at the row. */
    @Query("UPDATE Party SET archived = 1 WHERE id = :id")
    abstract suspend fun archiveParty(id: Long)

    // ---------- Sales ----------
    @Insert protected abstract suspend fun insertSale(s: Sale): Long
    @Insert protected abstract suspend fun insertSaleItems(items: List<SaleItem>)

    /** Records a sale (or a return, when quantities are negative) and moves stock. */
    @Transaction
    open suspend fun createSale(sale: Sale, items: List<SaleItem>): Long {
        val id = insertSale(sale)
        insertSaleItems(items.map { it.copy(saleId = id) })
        val type = if (sale.returnOf != null) MoveType.SALE_RETURN else MoveType.SALE
        items.forEach { moveStock(it.productId, -it.qty, type, id) }
        return id
    }

    @Query("SELECT * FROM Sale WHERE returnOf = :saleId")
    protected abstract suspend fun returnsOf(saleId: Long): List<Sale>
    @Query("SELECT * FROM Sale WHERE id = :id")
    abstract suspend fun sale(id: Long): Sale?
    @Query("DELETE FROM SaleItem WHERE saleId = :saleId")
    protected abstract suspend fun deleteSaleItems(saleId: Long)
    @Query("DELETE FROM Sale WHERE id = :id")
    protected abstract suspend fun deleteSaleRow(id: Long)

    /**
     * Deletes a wrongly entered sale (and any returns against it): stock goes back, and since
     * balances are calculated from sales, the customer's udhaar corrects itself.
     */
    @Transaction
    open suspend fun deleteSale(id: Long) {
        returnsOf(id).forEach { deleteSale(it.id) }
        val note = "Sale #$id deleted"
        saleItems(id).forEach { moveStock(it.productId, it.qty, MoveType.ADJUST, id, note) }
        deleteSaleItems(id)
        deleteSaleRow(id)
    }

    @Query(
        """SELECT s.*, p.name AS customerName FROM Sale s LEFT JOIN Party p ON p.id = s.customerId
           WHERE s.date BETWEEN :from AND :to ORDER BY s.date DESC"""
    )
    abstract fun sales(from: Long, to: Long): Flow<List<SaleWithName>>

    @Query("SELECT s.*, p.name AS customerName FROM Sale s LEFT JOIN Party p ON p.id = s.customerId WHERE s.id = :id")
    abstract fun saleFlow(id: Long): Flow<SaleWithName?>

    @Query("SELECT * FROM SaleItem WHERE saleId = :saleId")
    abstract fun saleItemsFlow(saleId: Long): Flow<List<SaleItem>>

    @Query("SELECT * FROM SaleItem WHERE saleId = :saleId")
    abstract suspend fun saleItems(saleId: Long): List<SaleItem>

    /** Units of each product already returned against [saleId] (positive numbers). */
    @Query(
        """SELECT i.productId, -SUM(i.qty) AS qty FROM SaleItem i JOIN Sale s ON s.id = i.saleId
           WHERE s.returnOf = :saleId GROUP BY i.productId"""
    )
    protected abstract suspend fun returnedRows(saleId: Long): List<ProductQty>

    suspend fun returnedQty(saleId: Long): Map<Long, Int> = returnedRows(saleId).associate { it.productId to it.qty }

    // ---------- Purchases ----------
    @Insert protected abstract suspend fun insertPurchase(p: Purchase): Long
    @Insert protected abstract suspend fun insertPurchaseItems(items: List<PurchaseItem>)

    @Query("UPDATE Product SET costPrice = :cost WHERE id = :id")
    protected abstract suspend fun setCost(id: Long, cost: Long)

    /** Records a purchase, raises stock and moves cost price to the weighted average. */
    @Transaction
    open suspend fun createPurchase(purchase: Purchase, items: List<PurchaseItem>): Long {
        val id = insertPurchase(purchase)
        insertPurchaseItems(items.map { it.copy(purchaseId = id) })
        for (it in items) {
            val p = product(it.productId) ?: continue
            val oldQty = p.qty.coerceAtLeast(0)
            setCost(p.id, weightedCost(oldQty, p.costPrice, it.qty, it.unitCost))
            moveStock(it.productId, it.qty, MoveType.PURCHASE, id)
        }
        return id
    }

    @Query(
        """SELECT pu.*, p.name AS supplierName FROM Purchase pu LEFT JOIN Party p ON p.id = pu.supplierId
           ORDER BY pu.date DESC LIMIT 300"""
    )
    abstract fun purchases(): Flow<List<PurchaseWithName>>

    @Query("SELECT * FROM PurchaseItem WHERE purchaseId = :id")
    abstract fun purchaseItems(id: Long): Flow<List<PurchaseItem>>

    @Query("SELECT * FROM PurchaseItem WHERE purchaseId = :id")
    abstract suspend fun purchaseItemsList(id: Long): List<PurchaseItem>

    @Query("DELETE FROM PurchaseItem WHERE purchaseId = :id")
    protected abstract suspend fun deletePurchaseItems(id: Long)
    @Query("DELETE FROM Purchase WHERE id = :id")
    protected abstract suspend fun deletePurchaseRow(id: Long)

    /** Deletes a wrongly entered purchase: its stock is taken back off the shelf. Cost price is left as is. */
    @Transaction
    open suspend fun deletePurchase(id: Long) {
        purchaseItemsList(id).forEach { moveStock(it.productId, -it.qty, MoveType.ADJUST, id, "Purchase #$id deleted") }
        deletePurchaseItems(id)
        deletePurchaseRow(id)
    }

    // ---------- Repairs ----------
    @Upsert abstract suspend fun saveRepair(j: RepairJob): Long

    @Query("SELECT * FROM RepairJob WHERE id = :id")
    abstract suspend fun repair(id: Long): RepairJob?

    @Query(
        """SELECT r.*, p.name AS customerName, p.phone AS customerPhone FROM RepairJob r JOIN Party p ON p.id = r.customerId
           WHERE r.id = :id"""
    )
    abstract fun repairFlow(id: Long): Flow<RepairWithName?>

    @Query(
        """SELECT r.*, p.name AS customerName, p.phone AS customerPhone FROM RepairJob r JOIN Party p ON p.id = r.customerId
           WHERE r.status IN (:statuses)
           AND (:q = '' OR p.name LIKE '%' || :q || '%' OR r.device LIKE '%' || :q || '%' OR p.phone LIKE '%' || :q || '%' OR r.id = :q)
           ORDER BY r.receivedAt DESC LIMIT 300"""
    )
    abstract fun repairs(statuses: List<String>, q: String): Flow<List<RepairWithName>>

    @Query("SELECT * FROM RepairPart WHERE jobId = :jobId")
    abstract fun repairPartsFlow(jobId: Long): Flow<List<RepairPart>>

    @Query("SELECT * FROM RepairPart WHERE jobId = :jobId")
    abstract suspend fun repairParts(jobId: Long): List<RepairPart>

    @Insert protected abstract suspend fun insertRepairPart(p: RepairPart): Long
    @Delete protected abstract suspend fun deleteRepairPart(p: RepairPart)

    @Transaction
    open suspend fun addRepairPart(part: RepairPart) {
        insertRepairPart(part)
        moveStock(part.productId, -part.qty, MoveType.REPAIR, part.jobId)
    }

    @Transaction
    open suspend fun removeRepairPart(part: RepairPart) {
        deleteRepairPart(part)
        moveStock(part.productId, part.qty, MoveType.REPAIR, part.jobId, "Part removed")
    }

    /** Bill = labour + parts. Advance + [paidNow] is what the customer paid; the rest becomes udhaar. */
    @Transaction
    open suspend fun deliverRepair(jobId: Long, labour: Long, paidNow: Long) {
        val job = repair(jobId) ?: return
        val parts = repairParts(jobId).sumOf { it.unitPrice * it.qty }
        val total = labour + parts
        // Cash beyond what is due is change handed back, not credit (an advance above the bill stays owed back).
        val paid = job.advance + paidNow.coerceIn(0L, (total - job.advance).coerceAtLeast(0L))
        saveRepair(
            job.copy(status = RepairStatus.DELIVERED, labour = labour, total = total,
                paid = paid, deliveredAt = System.currentTimeMillis())
        )
    }

    @Query("DELETE FROM RepairJob WHERE id = :id")
    protected abstract suspend fun deleteRepairRow(id: Long)

    /** Deletes a wrongly entered repair job; any parts it used go back to stock. */
    @Transaction
    open suspend fun deleteRepair(jobId: Long) {
        repairParts(jobId).forEach { removeRepairPart(it) }
        deleteRepairRow(jobId)
    }

    /** Cancelling puts used parts back on the shelf. The advance is treated as refunded. */
    @Transaction
    open suspend fun cancelRepair(jobId: Long) {
        val job = repair(jobId) ?: return
        repairParts(jobId).forEach { removeRepairPart(it) }
        saveRepair(job.copy(status = RepairStatus.CANCELLED, total = 0, paid = 0))
    }

    // ---------- Expenses ----------
    @Upsert abstract suspend fun saveExpense(e: Expense)
    @Delete abstract suspend fun deleteExpense(e: Expense)

    @Query("SELECT * FROM Expense WHERE date BETWEEN :from AND :to ORDER BY date DESC")
    abstract fun expenses(from: Long, to: Long): Flow<List<Expense>>

    @Query("SELECT DISTINCT category FROM Expense ORDER BY category")
    abstract fun expenseCategories(): Flow<List<String>>

    // ---------- Reports ----------
    @Query("SELECT COALESCE(SUM(total), 0) FROM Sale WHERE date BETWEEN :from AND :to")
    abstract fun salesTotal(from: Long, to: Long): Flow<Long>

    /** Line margin minus discounts. Returns carry negative qty so they subtract. */
    @Query(
        """SELECT COALESCE((SELECT SUM((i.unitPrice - i.unitCost) * i.qty) FROM SaleItem i JOIN Sale s ON s.id = i.saleId
                            WHERE s.date BETWEEN :from AND :to), 0)
                - COALESCE((SELECT SUM(discount) FROM Sale WHERE date BETWEEN :from AND :to), 0)"""
    )
    abstract fun salesProfit(from: Long, to: Long): Flow<Long>

    @Query("SELECT COALESCE(SUM(total), 0) FROM RepairJob WHERE status = 'DELIVERED' AND deliveredAt BETWEEN :from AND :to")
    abstract fun repairIncome(from: Long, to: Long): Flow<Long>

    @Query(
        """SELECT COALESCE(SUM(rp.unitCost * rp.qty), 0) FROM RepairPart rp JOIN RepairJob r ON r.id = rp.jobId
           WHERE r.status = 'DELIVERED' AND r.deliveredAt BETWEEN :from AND :to"""
    )
    abstract fun repairPartsCost(from: Long, to: Long): Flow<Long>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM Expense WHERE date BETWEEN :from AND :to")
    abstract fun expenseTotal(from: Long, to: Long): Flow<Long>

    @Query(
        """SELECT i.name, SUM(i.qty) AS qty, SUM(i.qty * i.unitPrice) AS amount FROM SaleItem i JOIN Sale s ON s.id = i.saleId
           WHERE s.date BETWEEN :from AND :to GROUP BY i.productId HAVING SUM(i.qty) > 0 ORDER BY qty DESC LIMIT 10"""
    )
    abstract fun topProducts(from: Long, to: Long): Flow<List<TopProduct>>

    @Query("SELECT COALESCE(SUM(qty * costPrice), 0) FROM Product WHERE archived = 0 AND qty > 0")
    abstract fun stockValueCost(): Flow<Long>

    @Query("SELECT COALESCE(SUM(qty * salePrice), 0) FROM Product WHERE archived = 0 AND qty > 0")
    abstract fun stockValueSale(): Flow<Long>

    @Query("SELECT COUNT(*) FROM Product WHERE archived = 0 AND qty <= minQty")
    abstract fun lowStockCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM RepairJob WHERE status IN ('RECEIVED','IN_PROGRESS','READY')")
    abstract fun openRepairCount(): Flow<Int>

    /** Total udhaar to collect (customers) or to pay (suppliers): sum of positive balances. */
    @Query(
        """SELECT COALESCE(SUM(b), 0) FROM (SELECT (
             COALESCE((SELECT SUM(total - paid) FROM Sale WHERE customerId = p.id), 0)
           + COALESCE((SELECT SUM(total - paid) FROM RepairJob WHERE customerId = p.id AND status = 'DELIVERED'), 0)
           + COALESCE((SELECT SUM(total - paid) FROM Purchase WHERE supplierId = p.id), 0)
           - COALESCE((SELECT SUM(amount) FROM Payment WHERE partyId = p.id), 0)) AS b
           FROM Party p WHERE p.type = :type) WHERE b > 0"""
    )
    abstract fun outstanding(type: String): Flow<Long>
}

/** Weighted-average cost after buying [addQty] units at [addCost]. */
fun weightedCost(oldQty: Int, oldCost: Long, addQty: Int, addCost: Long): Long {
    val total = oldQty + addQty
    if (total <= 0) return addCost
    return Math.round((oldQty * oldCost + addQty * addCost).toDouble() / total)
}

/**
 * Word-by-word product search: "a54 black" finds a black cover for the Galaxy A54.
 * SQL narrows by the first word; the rest are matched here against all text fields.
 */
fun ShopDao.searchProducts(query: String, categoryId: Long? = null, lowOnly: Boolean = false): Flow<List<Product>> {
    val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val codeId = com.example.mobilepos.util.codeId(words.firstOrNull() ?: "")
    return products(words.firstOrNull() ?: "", codeId, categoryId, lowOnly).map { list ->
        if (words.size <= 1) list
        else list.filter { p ->
            val text = listOf(p.name, p.model, p.brand, p.color, p.shelf, p.code).joinToString(" ")
            words.all { text.contains(it, ignoreCase = true) }
        }
    }
}

package com.example.mobilepos

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mobilepos.data.AppDatabase
import com.example.mobilepos.data.Party
import com.example.mobilepos.data.PartyType
import com.example.mobilepos.data.Payment
import com.example.mobilepos.data.Product
import com.example.mobilepos.data.Purchase
import com.example.mobilepos.data.PurchaseItem
import com.example.mobilepos.data.RepairJob
import com.example.mobilepos.data.RepairPart
import com.example.mobilepos.data.Sale
import com.example.mobilepos.data.SaleItem
import com.example.mobilepos.data.weightedCost
import com.example.mobilepos.util.PhoneModels
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The money and stock rules: if these break, the shop's numbers are wrong. */
@RunWith(AndroidJUnit4::class)
class StockLedgerTest {
    private lateinit var db: AppDatabase
    private val dao get() = db.dao()

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
    }

    @After fun close() = db.close()

    private suspend fun qty(id: Long) = dao.product(id)!!.qty
    private suspend fun balance(partyId: Long) = dao.parties(PartyType.CUSTOMER, "").first().single { it.party.id == partyId }.balance

    @Test fun saleReturnPurchaseAndUdhaar() = runBlocking {
        val cover = dao.saveProduct(Product(name = "Cover", costPrice = 100, salePrice = 300, shelf = "A-1"), openingQty = 10)
        val ali = dao.saveParty(Party(type = PartyType.CUSTOMER, name = "Ali"))
        assertEquals(10, qty(cover))

        // Sell 3 on credit: total 900 - 50 discount = 850, paid 500 -> owes 350.
        val saleId = dao.createSale(
            Sale(customerId = ali, subtotal = 900, discount = 50, total = 850, paid = 500),
            listOf(SaleItem(productId = cover, name = "Cover", qty = 3, unitPrice = 300, unitCost = 100)),
        )
        assertEquals(7, qty(cover))
        assertEquals(350, balance(ali))
        assertEquals(3 * 200 - 50L, dao.salesProfit(0, Long.MAX_VALUE).first())

        // Return 1 against udhaar: stock back, balance down by 300.
        dao.createSale(
            Sale(customerId = ali, subtotal = -300, total = -300, paid = 0, returnOf = saleId),
            listOf(SaleItem(productId = cover, name = "Cover", qty = -1, unitPrice = 300, unitCost = 100)),
        )
        assertEquals(8, qty(cover))
        assertEquals(50, balance(ali))
        assertEquals(mapOf(cover to 1), dao.returnedQty(saleId))

        // Ali pays the rest.
        dao.insertPayment(Payment(partyId = ali, amount = 50))
        assertEquals(0, balance(ali))

        // Buy 8 more at 130: cost moves to weighted average (8*100 + 8*130) / 16 = 115.
        dao.createPurchase(Purchase(total = 1040, paid = 1040), listOf(PurchaseItem(productId = cover, name = "Cover", qty = 8, unitCost = 130)))
        assertEquals(16, qty(cover))
        assertEquals(115, dao.product(cover)!!.costPrice)
        assertEquals(dao.movements(cover).first().sumOf { it.delta }, qty(cover)) // ledger agrees with qty
    }

    @Test fun repairUsesPartsAndCreatesUdhaar() = runBlocking {
        val lcd = dao.saveProduct(Product(name = "LCD", costPrice = 2000, salePrice = 3500, isPart = true), openingQty = 2)
        val sara = dao.saveParty(Party(type = PartyType.CUSTOMER, name = "Sara"))
        val job = dao.saveRepair(RepairJob(customerId = sara, device = "Galaxy A54", problem = "Screen", advance = 1000))
        dao.addRepairPart(RepairPart(jobId = job, productId = lcd, name = "LCD", qty = 1, unitCost = 2000, unitPrice = 3500))
        assertEquals(1, qty(lcd))
        assertEquals(0, balance(sara)) // not delivered yet

        // Bill 500 labour + 3500 part = 4000; paid 1000 advance + 2000 now -> owes 1000.
        dao.deliverRepair(job, labour = 500, paidNow = 2000)
        assertEquals(1000, balance(sara))
        assertEquals(4000, dao.repairIncome(0, Long.MAX_VALUE).first())
        assertEquals(2000, dao.repairPartsCost(0, Long.MAX_VALUE).first())
    }

    @Test fun repairOverpaymentIsChangeNotCredit() = runBlocking {
        val c = dao.saveParty(Party(type = PartyType.CUSTOMER, name = "D"))
        val job = dao.saveRepair(RepairJob(customerId = c, device = "X", problem = "Y", advance = 500))
        dao.deliverRepair(job, labour = 1500, paidNow = 5000) // hands Rs 5000, owes 1000
        assertEquals(0, balance(c))
    }

    @Test fun cancelledRepairReturnsParts() = runBlocking {
        val bat = dao.saveProduct(Product(name = "Battery", isPart = true), openingQty = 3)
        val c = dao.saveParty(Party(type = PartyType.CUSTOMER, name = "C"))
        val job = dao.saveRepair(RepairJob(customerId = c, device = "X", problem = "Y"))
        dao.addRepairPart(RepairPart(jobId = job, productId = bat, name = "Battery", qty = 2, unitCost = 0, unitPrice = 0))
        assertEquals(1, qty(bat))
        dao.cancelRepair(job)
        assertEquals(3, qty(bat))
    }

    @Test fun discountedSaleFullReturnNetsToZero() = runBlocking {
        val p = dao.saveProduct(Product(name = "Glass", costPrice = 100, salePrice = 500), openingQty = 5)
        val c = dao.saveParty(Party(type = PartyType.CUSTOMER, name = "E"))
        val item = SaleItem(productId = p, name = "Glass", qty = 2, unitPrice = 500, unitCost = 100)
        val saleId = dao.createSale(Sale(customerId = c, subtotal = 1000, discount = 100, total = 900, paid = 900), listOf(item))
        val refund = com.example.mobilepos.ui.returnRefund(1000, 1000, 900)
        assertEquals(900, refund) // never more than was paid
        dao.createSale(
            Sale(customerId = c, subtotal = -1000, discount = -(1000 - refund), total = -refund, paid = -refund, returnOf = saleId),
            listOf(item.copy(qty = -2)),
        )
        assertEquals(0, dao.salesTotal(0, Long.MAX_VALUE).first())
        assertEquals(0, dao.salesProfit(0, Long.MAX_VALUE).first())
        assertEquals(0, balance(c))
        assertEquals(5, qty(p))
    }

    @Test fun manualKhataEntriesAndDeletedParty() = runBlocking {
        val c = dao.saveParty(Party(type = PartyType.CUSTOMER, name = "F"))
        dao.insertPayment(Payment(partyId = c, amount = -1000)) // udhaar given
        assertEquals(1000, balance(c))
        val got = dao.insertPayment(Payment(partyId = c, amount = 400)) // payment received
        assertEquals(600, balance(c))
        dao.deletePayment(got)                                   // undo a wrong entry
        assertEquals(1000, balance(c))
        assertEquals(1000, dao.outstanding(PartyType.CUSTOMER).first())

        val s = dao.saveParty(Party(type = PartyType.SUPPLIER, name = "S"))
        dao.insertPayment(Payment(partyId = s, amount = -2500)) // bill / charge from supplier
        dao.insertPayment(Payment(partyId = s, amount = 2500))  // paid it
        assertEquals(0, dao.parties(PartyType.SUPPLIER, "").first().single().balance)

        // Deleting hides the party but keeps their history readable.
        val sale = dao.createSale(Sale(customerId = c, subtotal = 0, total = 0, paid = 0), emptyList())
        dao.archiveParty(c)
        assertEquals(emptyList<Any>(), dao.parties(PartyType.CUSTOMER, "").first())
        assertEquals("F", dao.saleFlow(sale).first()!!.customerName)
    }

    @Test fun deletingWrongTransactionsReversesEverything() = runBlocking {
        val item = dao.saveProduct(Product(name = "Cable", costPrice = 100, salePrice = 300), openingQty = 10)
        val part = dao.saveProduct(Product(name = "LCD", isPart = true), openingQty = 2)
        val c = dao.saveParty(Party(type = PartyType.CUSTOMER, name = "G"))
        val sup = dao.saveParty(Party(type = PartyType.SUPPLIER, name = "H"))

        // Sale on credit + a return against it, then delete the sale.
        val line = SaleItem(productId = item, name = "Cable", qty = 3, unitPrice = 300, unitCost = 100)
        val sale = dao.createSale(Sale(customerId = c, subtotal = 900, total = 900, paid = 0), listOf(line))
        dao.createSale(Sale(customerId = c, subtotal = -300, total = -300, paid = 0, returnOf = sale), listOf(line.copy(qty = -1)))
        assertEquals(8, qty(item)); assertEquals(600, balance(c))
        dao.deleteSale(sale)
        assertEquals(10, qty(item)); assertEquals(0, balance(c))
        assertEquals(0, dao.salesTotal(0, Long.MAX_VALUE).first())

        // Purchase on credit, then delete it.
        val pur = dao.createPurchase(Purchase(supplierId = sup, total = 500, paid = 0), listOf(PurchaseItem(productId = item, name = "Cable", qty = 5, unitCost = 100)))
        assertEquals(15, qty(item))
        dao.deletePurchase(pur)
        assertEquals(10, qty(item))
        assertEquals(0, dao.parties(PartyType.SUPPLIER, "").first().single().balance)

        // Repair using a part, then delete the job.
        val job = dao.saveRepair(RepairJob(customerId = c, device = "X", problem = "Y"))
        dao.addRepairPart(RepairPart(jobId = job, productId = part, name = "LCD", qty = 1, unitCost = 0, unitPrice = 0))
        assertEquals(1, qty(part))
        dao.deleteRepair(job)
        assertEquals(2, qty(part))
        assertNull(dao.repair(job))
        // The stock ledger still adds up after all the reversals.
        assertEquals(dao.movements(item).first().sumOf { it.delta }, qty(item))
    }

    @Test fun weightedCostEdges() {
        assertEquals(130, weightedCost(0, 100, 5, 130))   // empty shelf: new cost
        assertEquals(115, weightedCost(8, 100, 8, 130))
        assertEquals(130, weightedCost(-2, 100, 2, 130))  // never divide by zero
    }

    @Test fun phoneModelListParsing() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val bundled = PhoneModels.parse(ctx.assets.open("phone_models.json").bufferedReader().readText())
        assertNotNull(bundled)
        assert(bundled!!.second.getValue("Samsung").contains("Galaxy A54"))
        assertNull(PhoneModels.parse("<html>404</html>"))          // bad download is ignored
        assertNull(PhoneModels.parse("""{"version":9,"brands":{}}"""))
        assertEquals("Samsung Galaxy A54", PhoneModels.fullName("Samsung", "Galaxy A54"))
        assertEquals("Oppo A57", PhoneModels.fullName("Oppo", "Oppo A57"))
    }
}

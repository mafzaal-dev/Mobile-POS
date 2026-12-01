package com.example.mobilepos

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mobilepos.data.Category
import com.example.mobilepos.data.Expense
import com.example.mobilepos.data.Party
import com.example.mobilepos.data.PartyType
import com.example.mobilepos.data.Payment
import com.example.mobilepos.data.Product
import com.example.mobilepos.data.Purchase
import com.example.mobilepos.data.PurchaseItem
import com.example.mobilepos.data.RepairJob
import com.example.mobilepos.data.RepairPart
import com.example.mobilepos.data.RepairStatus
import com.example.mobilepos.data.Sale
import com.example.mobilepos.data.SaleItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

/**
 * Fills the REAL app database with demo shop data for manual walkthroughs.
 * Skipped in normal test runs; run on purpose with:
 *   adb shell am instrument -w -e seed true -e pin 6346 \
 *     -e class com.example.mobilepos.SeedDemoData com.example.mobilepos.test/androidx.test.runner.AndroidJUnitRunner
 */
@RunWith(AndroidJUnit4::class)
class SeedDemoData {
    private val day = 86_400_000L

    @Test fun seed() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("seed") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as App
        val dao = app.dao
        val now = System.currentTimeMillis()
        val rnd = Random(42)

        app.prefs.apply {
            shopName = "Al-Madina Mobile Zone"
            shopPhone = "0300-1112233"
            shopAddress = "Shop 14, Hafeez Centre, Gulberg, Lahore"
            receiptFooter = "No return or exchange without receipt"
            setPin(args.getString("pin") ?: "6346")
            pinAsked = true
        }

        val cat = listOf("Covers", "Chargers", "Cables", "Handsfree & Earbuds", "Screen Protectors", "Power Banks", "Repair Parts")
            .associateWith { dao.saveCategory(Category(name = it)) }

        // name, category, brand, model, color, barcode, shelf, cost, price, qty, minQty, isPart
        data class P(val n: String, val c: String, val b: String, val m: String, val col: String, val bc: String?, val sh: String,
                     val cost: Long, val price: Long, val q: Int, val min: Int, val part: Boolean = false)
        val ps = listOf(
            P("Silicone Cover", "Covers", "", "Samsung Galaxy A54, Samsung Galaxy A55", "Black", null, "Rack A-1", 180, 450, 14, 3),
            P("Silicone Cover", "Covers", "", "Apple iPhone 15", "Blue", null, "Rack A-1", 220, 600, 9, 3),
            P("Transparent Back Cover", "Covers", "", "Redmi Note 13", "Clear", null, "Rack A-2", 90, 300, 20, 5),
            P("Shockproof Armor Cover", "Covers", "", "Infinix Hot 40", "Black", null, "Rack A-2", 250, 650, 6, 3),
            P("Leather Flip Cover", "Covers", "", "Tecno Spark 20", "Brown", null, "Rack A-3", 300, 800, 2, 3),
            P("MagSafe Clear Case", "Covers", "", "Apple iPhone 14, Apple iPhone 15", "Clear", null, "Rack A-3", 450, 1200, 5, 2),
            P("20W USB-C Fast Charger", "Chargers", "Anker", "", "White", "8941234500017", "Rack B-1", 1600, 2600, 8, 3),
            P("25W Super Fast Charger", "Chargers", "Samsung", "", "Black", "8801643875421", "Rack B-1", 2200, 3500, 4, 2),
            P("33W Turbo Charger", "Chargers", "Xiaomi", "", "White", "6934177734215", "Rack B-2", 1400, 2300, 7, 3),
            P("Car Charger Dual USB", "Chargers", "Faster", "", "Black", "8964000123451", "Rack B-2", 450, 900, 3, 3),
            P("Type-C to Type-C Cable 1m", "Cables", "Anker", "", "White", "8941234500024", "Drawer C-1", 500, 950, 15, 5),
            P("Lightning Cable 1m", "Cables", "Apple", "", "White", "1901986211337", "Drawer C-1", 1800, 3200, 5, 2),
            P("Micro USB Cable", "Cables", "Faster", "", "Black", "8964000123468", "Drawer C-2", 120, 300, 25, 8),
            P("Braided Type-C Cable 2m", "Cables", "Baseus", "", "Grey", "6953156209848", "Drawer C-2", 600, 1200, 1, 4),
            P("Wired Handsfree 3.5mm", "Handsfree & Earbuds", "Audionic", "", "Black", "8964001234012", "Rack D-1", 250, 550, 18, 5),
            P("AirDots Wireless Earbuds", "Handsfree & Earbuds", "Lenovo", "", "Black", "6924891212345", "Rack D-1", 1900, 3200, 6, 2),
            P("Neckband Bluetooth", "Handsfree & Earbuds", "Audionic", "", "Blue", "8964001234029", "Rack D-2", 1100, 1900, 2, 2),
            P("Tempered Glass", "Screen Protectors", "", "Samsung Galaxy A15", "", null, "Drawer E-1", 60, 250, 30, 10),
            P("Tempered Glass", "Screen Protectors", "", "Apple iPhone 15 Pro Max", "", null, "Drawer E-1", 120, 500, 12, 5),
            P("Privacy Glass", "Screen Protectors", "", "Apple iPhone 13", "", null, "Drawer E-1", 200, 700, 4, 3),
            P("Tempered Glass", "Screen Protectors", "", "Infinix Note 40", "", null, "Drawer E-2", 60, 250, 0, 5),
            P("Power Bank 10000mAh", "Power Banks", "Anker", "", "Black", "8941234500031", "Rack F-1", 3800, 5500, 4, 2),
            P("Power Bank 20000mAh", "Power Banks", "Baseus", "", "White", "6953156220011", "Rack F-1", 5200, 7500, 3, 1),
            P("LCD Panel", "Repair Parts", "", "Samsung Galaxy A54", "", null, "Back cabinet 1", 7500, 11000, 3, 1, true),
            P("LCD Panel", "Repair Parts", "", "Infinix Hot 40", "", null, "Back cabinet 1", 3200, 5000, 2, 1, true),
            P("Battery", "Repair Parts", "", "Apple iPhone 11", "", null, "Back cabinet 2", 2500, 4500, 3, 1, true),
            P("Charging Port Flex", "Repair Parts", "", "Redmi Note 12", "", null, "Back cabinet 2", 350, 1000, 6, 2, true),
            P("Back Glass", "Repair Parts", "", "Apple iPhone 12", "Blue", null, "Back cabinet 3", 900, 2500, 1, 1, true),
        )
        val products = ps.map { p ->
            val id = dao.saveProduct(
                Product(name = p.n, categoryId = cat[p.c], brand = p.b, model = p.m, color = p.col, barcode = p.bc, shelf = p.sh,
                    costPrice = p.cost, salePrice = p.price, minQty = p.min, isPart = p.part),
                openingQty = p.q + 10, // extra so the month of sales below leaves roughly p.q
            )
            dao.product(id)!!
        }

        val customers = listOf(
            "Ahmed Raza" to "03001234567", "Bilal Khan" to "03214567890", "Usman Tariq" to "03335558899",
            "Sana Iqbal" to "03454443322", "Hamza Ali" to "03117766554", "Ayesha Malik" to "03026677889",
            "Imran Sheikh" to "03149988776", "Zain Abbas" to "03087654321",
        ).map { (n, ph) -> dao.saveParty(Party(type = PartyType.CUSTOMER, name = n, phone = ph)) }
        val suppliers = listOf(
            Party(type = PartyType.SUPPLIER, name = "Hall Road Wholesale (Rashid)", phone = "03004445566", note = "Covers, glass, cables"),
            Party(type = PartyType.SUPPLIER, name = "Anker Distributor Lahore", phone = "04235761234", note = "Chargers, power banks"),
            Party(type = PartyType.SUPPLIER, name = "Mobile Parts Center", phone = "03226655443", note = "LCDs, batteries, flex"),
        ).map { dao.saveParty(it) }

        // Purchases over the month (one partly unpaid -> payable).
        val accessories = products.filter { !it.isPart }
        val parts = products.filter { it.isPart }
        suspend fun buy(supplier: Long, daysAgo: Int, items: List<Pair<Product, Int>>, paidShare: Double) {
            val lines = items.map { (p, q) -> PurchaseItem(productId = p.id, name = p.title, qty = q, unitCost = p.costPrice) }
            val total = lines.sumOf { it.qty * it.unitCost }
            dao.createPurchase(Purchase(supplierId = supplier, date = now - daysAgo * day, total = total, paid = (total * paidShare).toLong()), lines)
        }
        buy(suppliers[0], 25, accessories.take(6).map { it to 5 }, 1.0)
        buy(suppliers[1], 18, accessories.filter { it.brand == "Anker" }.map { it to 4 }, 0.6)
        buy(suppliers[2], 10, parts.map { it to 2 }, 0.5)

        // ~45 sales over 30 days; some on udhaar.
        repeat(45) { i ->
            val daysAgo = rnd.nextInt(0, 30)
            val time = now - daysAgo * day - rnd.nextLong(0, 8 * 3_600_000L)
            val picks = accessories.shuffled(rnd).take(rnd.nextInt(1, 4))
            val lines = picks.mapNotNull { p ->
                val stock = dao.product(p.id)!!.qty
                if (stock <= 0) null else SaleItem(productId = p.id, name = p.title, qty = minOf(stock, rnd.nextInt(1, 3)), unitPrice = p.salePrice, unitCost = p.costPrice)
            }
            if (lines.isEmpty()) return@repeat
            val subtotal = lines.sumOf { it.qty * it.unitPrice }
            val discount = if (rnd.nextInt(4) == 0) (subtotal / 20 / 10) * 10 else 0
            val total = subtotal - discount
            val credit = i % 6 == 0
            val customer = if (credit || rnd.nextInt(3) == 0) customers[rnd.nextInt(customers.size)] else null
            val paid = if (credit) (total * rnd.nextInt(0, 6) / 10 / 10) * 10 else total
            val method = listOf("Cash", "Cash", "Cash", "JazzCash", "Easypaisa", "Bank")[rnd.nextInt(6)]
            dao.createSale(Sale(customerId = customer, date = time, subtotal = subtotal, discount = discount, total = total, paid = paid, method = method), lines)
        }

        // A return against a recent sale.
        run {
            val last = dao.sales(0, Long.MAX_VALUE).first().firstOrNull { it.sale.returnOf == null && it.sale.customerId != null }
            if (last != null) {
                val item = dao.saleItems(last.sale.id).first()
                dao.createSale(
                    Sale(customerId = last.sale.customerId, date = last.sale.date + 3_600_000, subtotal = -item.unitPrice, total = -item.unitPrice,
                        paid = -item.unitPrice, method = last.sale.method, returnOf = last.sale.id, note = "Defective"),
                    listOf(item.copy(id = 0, saleId = 0, qty = -1)),
                )
            }
        }

        // Udhaar settlements and a supplier payment.
        dao.insertPayment(Payment(partyId = customers[0], amount = 500, date = now - 2 * day, note = "Partial"))
        dao.insertPayment(Payment(partyId = suppliers[2], amount = 3000, date = now - 3 * day))

        // Repairs in every state.
        val a54Lcd = parts.first { it.name == "LCD Panel" && it.model.contains("A54") }
        val flex = parts.first { it.name == "Charging Port Flex" }
        val battery = parts.first { it.name == "Battery" }
        suspend fun job(c: Int, device: String, problem: String, est: Long, adv: Long, daysAgo: Int, imei: String = "") =
            dao.saveRepair(RepairJob(customerId = customers[c], device = device, imei = imei, problem = problem, estimate = est, advance = adv, receivedAt = now - daysAgo * day))
        suspend fun use(jobId: Long, p: Product) =
            dao.addRepairPart(RepairPart(jobId = jobId, productId = p.id, name = p.title, qty = 1, unitCost = p.costPrice, unitPrice = p.salePrice))

        job(1, "Samsung Galaxy A54", "Screen broken, touch not working", 12500, 3000, 0, "356789104512345")
        job(2, "Vivo Y20", "Phone not turning on", 2500, 0, 1).also { dao.saveRepair(dao.repair(it)!!.copy(status = RepairStatus.IN_PROGRESS)) }
        job(3, "Redmi Note 12", "Not charging", 1500, 500, 2).also { id ->
            use(id, flex); dao.saveRepair(dao.repair(id)!!.copy(status = RepairStatus.READY))
        }
        job(4, "Apple iPhone 11", "Battery health 68%, drains fast", 5500, 2000, 6).also { id ->
            use(id, battery); dao.deliverRepair(id, labour = 1000, paidNow = 2500)
        }
        job(5, "Samsung Galaxy A54", "Display lines after drop", 12500, 5000, 9).also { id ->
            use(id, a54Lcd); dao.deliverRepair(id, labour = 1500, paidNow = 4000) // leaves 3500 udhaar
        }
        job(6, "Tecno Spark 10", "Water damage", 3000, 0, 12).also { dao.cancelRepair(it) }

        // Expenses this month and last.
        listOf(
            Triple("Rent", 45000L, 28), Triple("Electricity", 8200L, 15), Triple("Salary", 25000L, 1),
            Triple("Tea / food", 350L, 0), Triple("Tea / food", 400L, 3), Triple("Transport", 600L, 10), Triple("Transport", 450L, 20),
        ).forEach { (c, amt, d) -> dao.saveExpense(Expense(category = c, amount = amt, date = now - d * day)) }
    }
}

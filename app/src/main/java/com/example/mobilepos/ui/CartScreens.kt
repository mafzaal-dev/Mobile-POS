package com.example.mobilepos.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.example.mobilepos.R
import com.example.mobilepos.data.Party
import com.example.mobilepos.data.PartyType
import com.example.mobilepos.data.Product
import com.example.mobilepos.data.Purchase
import com.example.mobilepos.data.PurchaseItem
import com.example.mobilepos.data.Sale
import com.example.mobilepos.data.SaleItem
import com.example.mobilepos.util.codeId
import com.example.mobilepos.util.date
import com.example.mobilepos.util.rs
import com.example.mobilepos.util.toAmount
import kotlinx.coroutines.launch

data class CartLine(val product: Product, val qty: Int, val price: Long)

/**
 * Cart for a sale or a purchase. Lives in a ViewModel so it survives rotation and tab switches.
 * ponytail: cart is lost if Android kills the app in the background; persist it if that bites.
 */
class CartViewModel : ViewModel() {
    val lines = mutableStateListOf<CartLine>()
    var party by mutableStateOf<Party?>(null)
    var discount by mutableStateOf("")
    var paid by mutableStateOf<String?>(null) // null/empty = pays the full total
    var method by mutableStateOf("Cash")

    val subtotal get() = lines.sumOf { it.qty * it.price }
    val total get() = (subtotal - discount.toAmount()).coerceAtLeast(0)
    val paidAmount get() = paid?.toAmount() ?: total

    /** What gets recorded: anything above the total is change handed back, not credit. */
    val paidRecorded get() = minOf(paidAmount, total)

    /** Adds one unit. [limit] caps the quantity (stock on hand when selling). Returns false if capped. */
    fun add(p: Product, price: Long, limit: Int = Int.MAX_VALUE): Boolean {
        val i = lines.indexOfFirst { it.product.id == p.id }
        val newQty = (if (i >= 0) lines[i].qty else 0) + 1
        if (newQty > limit) return false
        if (i >= 0) lines[i] = lines[i].copy(qty = newQty) else lines += CartLine(p, 1, price)
        return true
    }

    fun clear() {
        lines.clear(); party = null; discount = ""; paid = null; method = "Cash"
    }
}

/**
 * Activity-scoped, so a half-built cart survives Back / switching tabs and is only
 * cleared when the sale is saved (screen-scoped VMs died with the screen and lost the cart).
 */
@Composable
private fun cartViewModel(key: String): CartViewModel =
    viewModel(viewModelStoreOwner = LocalActivity.current as androidx.activity.ComponentActivity, key = key)

private val methods = listOf("Cash", "Bank", "JazzCash", "Easypaisa")

@Composable
fun SellScreen(nav: NavController) {
    val vm = cartViewModel("sell")
    val dao = app().dao
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val outOfStock = stringResource(R.string.out_of_stock)
    val notFound = stringResource(R.string.barcode_not_found)
    val needCustomer = stringResource(R.string.udhaar_needs_customer)

    fun addProduct(p: Product) {
        if (!vm.add(p, p.salePrice, limit = p.qty)) scope.launch { snackbar.showSnackbar(outOfStock.format(p.qty)) }
    }

    CartEditor(
        title = stringResource(R.string.new_sale),
        vm = vm,
        partyType = PartyType.CUSTOMER,
        snackbar = snackbar,
        onAdd = ::addProduct,
        onScan = { code ->
            scope.launch {
                val p = dao.productByBarcode(code) ?: codeId(code).takeIf { it > 0 }?.let { dao.product(it) }
                if (p != null) addProduct(p) else snackbar.showSnackbar(notFound.format(code))
            }
        },
        limitFor = { it.qty },
        priceLabel = stringResource(R.string.sale_price),
        onSave = {
            if (vm.paidAmount < vm.total && vm.party == null) {
                scope.launch { snackbar.showSnackbar(needCustomer) }
                return@CartEditor
            }
            scope.launch {
                val items = vm.lines.map {
                    SaleItem(productId = it.product.id, name = it.product.title, qty = it.qty, unitPrice = it.price, unitCost = it.product.costPrice)
                }
                val sale = Sale(
                    customerId = vm.party?.id, subtotal = vm.subtotal, discount = vm.discount.toAmount(),
                    total = vm.total, paid = vm.paidRecorded, method = vm.method,
                )
                val id = dao.createSale(sale, items)
                vm.clear()
                nav.navigate("sale/$id")
            }
        },
    )
}

@Composable
fun PurchaseScreen(onBack: () -> Unit) {
    val vm = cartViewModel("purchase")
    val dao = app().dao
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val notFound = stringResource(R.string.barcode_not_found)
    CartEditor(
        title = stringResource(R.string.new_purchase),
        vm = vm,
        partyType = PartyType.SUPPLIER,
        snackbar = snackbar,
        onBack = onBack,
        onAdd = { vm.add(it, it.costPrice) },
        onScan = { code ->
            scope.launch {
                val p = dao.productByBarcode(code) ?: codeId(code).takeIf { it > 0 }?.let { dao.product(it) }
                if (p != null) vm.add(p, p.costPrice) else snackbar.showSnackbar(notFound.format(code))
            }
        },
        limitFor = { Int.MAX_VALUE },
        priceLabel = stringResource(R.string.cost_price),
        showMethod = false,
        onSave = {
            scope.launch {
                val items = vm.lines.map { PurchaseItem(productId = it.product.id, name = it.product.title, qty = it.qty, unitCost = it.price) }
                dao.createPurchase(Purchase(supplierId = vm.party?.id, total = vm.total, paid = vm.paidRecorded), items)
                vm.clear()
                onBack()
            }
        },
    )
}

@Composable
private fun CartEditor(
    title: String,
    vm: CartViewModel,
    partyType: String,
    snackbar: SnackbarHostState,
    onAdd: (Product) -> Unit,
    onScan: (String) -> Unit,
    limitFor: (Product) -> Int,
    priceLabel: String,
    onSave: () -> Unit,
    onBack: (() -> Unit)? = null,
    showMethod: Boolean = true,
) {
    var picking by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var pickingParty by remember { mutableStateOf(false) }
    var editIndex by remember { mutableStateOf<Int?>(null) }

    if (picking) ProductPickerDialog(onPick = { onAdd(it); picking = false }, onDismiss = { picking = false })
    if (scanning) BarcodeScanner(onResult = { scanning = false; onScan(it) }, onDismiss = { scanning = false })
    if (pickingParty) PartyPickerDialog(partyType, onPick = { vm.party = it; pickingParty = false }, onDismiss = { pickingParty = false })
    editIndex?.let { i ->
        vm.lines.getOrNull(i)?.let { line ->
            LineDialog(line, priceLabel, limitFor(line.product), onDismiss = { editIndex = null }) { qty, price ->
                if (qty <= 0) vm.lines.removeAt(i) else vm.lines[i] = line.copy(qty = qty, price = price)
            }
        }
    }

    Screen(title, onBack = onBack, snackbar = snackbar) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { scanning = true }, Modifier.weight(1f)) {
                    Icon(Icons.Default.QrCodeScanner, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.scan))
                }
                OutlinedButton(onClick = { picking = true }, Modifier.weight(1f)) {
                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.add_item))
                }
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
                if (vm.lines.isEmpty()) item { Empty(stringResource(R.string.cart_empty)) }
                itemsIndexed(vm.lines, key = { _, l -> l.product.id }) { i, l ->
                    ListItem(
                        headlineContent = { Text(l.product.title) },
                        supportingContent = { Text("${rs(l.price)} × ${l.qty} = ${rs(l.price * l.qty)}", fontWeight = FontWeight.Medium) },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { if (l.qty > 1) vm.lines[i] = l.copy(qty = l.qty - 1) else vm.lines.removeAt(i) }) {
                                    Icon(if (l.qty > 1) Icons.Default.Remove else Icons.Default.Close, null)
                                }
                                Text(l.qty.toString(), fontWeight = FontWeight.Bold)
                                IconButton(onClick = { if (l.qty < limitFor(l.product)) vm.lines[i] = l.copy(qty = l.qty + 1) }) {
                                    Icon(Icons.Default.Add, null)
                                }
                            }
                        },
                        modifier = Modifier.clickable { editIndex = i },
                    )
                    HorizontalDivider()
                }
                // Checkout details scroll with the cart so nothing is cut off on short/landscape screens.
                if (vm.lines.isNotEmpty()) item {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        InputChip(
                            selected = vm.party != null,
                            onClick = { pickingParty = true },
                            label = {
                                Text(vm.party?.name ?: stringResource(if (partyType == PartyType.CUSTOMER) R.string.walk_in_customer else R.string.choose_supplier))
                            },
                            leadingIcon = { Icon(Icons.Default.Person, null) },
                            trailingIcon = { if (vm.party != null) Icon(Icons.Default.Close, null, Modifier.clickable { vm.party = null }) },
                        )
                        TotalRow(stringResource(R.string.subtotal), vm.subtotal)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NumberField(stringResource(R.string.discount), vm.discount, { vm.discount = it }, Modifier.weight(1f))
                            // Empty = paid in full; the total shows as a hint.
                            NumberField(stringResource(R.string.paid), vm.paid.orEmpty(), { vm.paid = it.ifEmpty { null } }, Modifier.weight(1f), placeholder = vm.total.toString())
                        }
                        if (showMethod) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            methods.forEach { m -> FilterChip(vm.method == m, { vm.method = m }, { Text(m) }) }
                        }
                    }
                }
            }
            // Only the total and Save stay pinned, so they are always reachable.
            if (vm.lines.isNotEmpty()) Surface(tonalElevation = 3.dp) {
                Row(Modifier.padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.total) + "  " + rs(vm.total), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        val due = vm.total - vm.paidAmount
                        if (due > 0) Text(stringResource(R.string.remaining_udhaar) + "  " + rs(due), color = Negative)
                        if (due < 0) Text(stringResource(R.string.change_to_return) + "  " + rs(-due))
                    }
                    Button(onClick = onSave) { Text(stringResource(R.string.save) + " · " + rs(vm.total)) }
                }
            }
        }
    }
}

/** Edit a cart line: price can be bargained, qty typed directly. */
@Composable
private fun LineDialog(line: CartLine, priceLabel: String, limit: Int, onDismiss: () -> Unit, onDone: (Int, Long) -> Unit) {
    var qty by remember { mutableStateOf(line.qty.toString()) }
    var price by remember { mutableStateOf(line.price.toString()) }
    val q = qty.toIntOrNull() ?: 0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(line.product.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(stringResource(R.string.quantity), qty, { qty = it }, Modifier.fillMaxWidth())
                if (q > limit) Text(stringResource(R.string.out_of_stock).format(limit), color = Negative)
                NumberField(priceLabel, price, { price = it }, Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = q <= limit, onClick = { onDone(q, price.toAmount()); onDismiss() }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = { onDone(0, 0); onDismiss() }) { Text(stringResource(R.string.remove), color = Negative) } },
    )
}

@Composable
fun PurchaseListScreen(nav: NavController) {
    val dao = app().dao
    val list by remember { dao.purchases() }.collectAsStateWithLifecycle(emptyList())
    var open by remember { mutableStateOf<Long?>(null) }
    var deleting by remember { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    deleting?.let { pid ->
        ConfirmDialog(stringResource(R.string.confirm_delete_purchase, pid), onConfirm = {
            scope.launch { dao.deletePurchase(pid); open = null }
        }, onDismiss = { deleting = null })
    }
    Screen(
        stringResource(R.string.purchases), onBack = { nav.popBackStack() },
        fab = {
            Fab(stringResource(R.string.new_purchase), onClick = { nav.navigate("purchase/new") })
        },
    ) { pad ->
        if (list.isEmpty()) Empty(stringResource(R.string.no_purchases))
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 88.dp)) {
            items(list, key = { it.purchase.id }) { row ->
                val p = row.purchase
                ListItem(
                    headlineContent = { Text("#${p.id} · " + (row.supplierName ?: stringResource(R.string.no_supplier))) },
                    supportingContent = {
                        Column {
                            Text(date(p.date))
                            if (open == p.id) {
                                PurchaseItems(p.id)
                                TextButton(onClick = { deleting = p.id }) { Text(stringResource(R.string.delete), color = Negative) }
                            }
                        }
                    },
                    trailingContent = {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(rs(p.total), fontWeight = FontWeight.Bold)
                            if (p.total > p.paid) Text(stringResource(R.string.due_x, rs(p.total - p.paid)), color = Negative)
                        }
                    },
                    modifier = Modifier.clickable { open = if (open == p.id) null else p.id },
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun PurchaseItems(id: Long) {
    val dao = app().dao
    val items by remember(id) { dao.purchaseItems(id) }.collectAsStateWithLifecycle(emptyList())
    items.forEach { Text("• ${it.name}  ${it.qty} × ${rs(it.unitCost)}", style = MaterialTheme.typography.bodySmall) }
}

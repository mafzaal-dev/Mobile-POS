package com.example.mobilepos.ui

import android.database.sqlite.SQLiteConstraintException
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.mutableStateListOf
import com.example.mobilepos.util.PhoneModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.example.mobilepos.R
import com.example.mobilepos.data.Category
import com.example.mobilepos.data.MoveType
import com.example.mobilepos.data.Product
import com.example.mobilepos.data.searchProducts
import com.example.mobilepos.util.codeId
import com.example.mobilepos.util.dateTime
import com.example.mobilepos.util.rs
import com.example.mobilepos.util.toAmount
import com.example.mobilepos.util.toQty
import kotlinx.coroutines.launch

@Composable
fun ProductListScreen(nav: NavController, lowInitially: Boolean) {
    val dao = app().dao
    var q by rememberSaveable { mutableStateOf("") }
    var lowOnly by rememberSaveable { mutableStateOf(lowInitially) }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var scanning by remember { mutableStateOf(false) }
    val categories by remember { dao.categories() }.collectAsStateWithLifecycle(emptyList())
    val list by remember(q, lowOnly, categoryId) { dao.searchProducts(q, categoryId, lowOnly) }
        .collectAsStateWithLifecycle(emptyList())

    if (scanning) BarcodeScanner(onResult = { q = it; scanning = false }, onDismiss = { scanning = false })

    Screen(
        stringResource(R.string.products),
        fab = {
            Fab(stringResource(R.string.add_product), onClick = { nav.navigate("product/0") })
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            SearchField(q, { q = it }, onScan = { scanning = true }, modifier = Modifier.padding(horizontal = 16.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
                item {
                    FilterChip(lowOnly, { lowOnly = !lowOnly }, { Text(stringResource(R.string.low_stock)) })
                }
                items(categories, key = { it.id }) { c ->
                    FilterChip(categoryId == c.id, { categoryId = if (categoryId == c.id) null else c.id }, { Text(c.name) })
                }
            }
            if (list.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.no_products), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // Scanned an unknown barcode: offer to create it.
                    if (q.isNotBlank() && codeId(q) < 0) {
                        TextButton(onClick = { nav.navigate("product/0?barcode=${android.net.Uri.encode(q.trim())}") }) {
                            Text(stringResource(R.string.add_with_barcode, q.trim()))
                        }
                    }
                }
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                items(list, key = { it.id }) { p -> ProductRow(p) { nav.navigate("product/${p.id}") } }
            }
        }
    }
}

@Composable
private fun ProductRow(p: Product, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(p.title, fontWeight = FontWeight.Medium) },
        supportingContent = {
            Column {
                if (p.shelf.isNotBlank()) Text("📍 " + p.shelf, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Text(listOf(p.brand, p.code).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Text(rs(p.salePrice), fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.qty_n, p.qty),
                    color = if (p.lowStock) Negative else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (p.lowStock) FontWeight.Bold else null,
                )
            }
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
    HorizontalDivider()
}

@Composable
fun ProductEditScreen(id: Long, scannedBarcode: String, onBack: () -> Unit) {
    val dao = app().dao
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val categories by remember { dao.categories() }.collectAsStateWithLifecycle(emptyList())
    val live by remember { dao.productFlow(id) }.collectAsStateWithLifecycle(null)
    val movements by remember { dao.movements(id) }.collectAsStateWithLifecycle(emptyList())

    var loaded by rememberSaveable { mutableStateOf(id == 0L) }
    var name by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var brand by rememberSaveable { mutableStateOf("") }
    var model by rememberSaveable { mutableStateOf("") }
    var color by rememberSaveable { mutableStateOf("") }
    var barcode by rememberSaveable { mutableStateOf(scannedBarcode) }
    var shelf by rememberSaveable { mutableStateOf("") }
    var cost by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    var minQty by rememberSaveable { mutableStateOf("2") }
    var openingQty by rememberSaveable { mutableStateOf("") }
    var isPart by rememberSaveable { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var adjusting by remember { mutableStateOf(false) }
    var addingCategory by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var nameError by remember { mutableStateOf(false) }
    var pickingModels by remember { mutableStateOf(false) }

    // Fill the form once from the DB (rememberSaveable keeps edits across rotation).
    LaunchedEffect(live) {
        val p = live ?: return@LaunchedEffect
        if (loaded) return@LaunchedEffect
        name = p.name; categoryId = p.categoryId; brand = p.brand; model = p.model; color = p.color
        barcode = p.barcode.orEmpty(); shelf = p.shelf; cost = p.costPrice.toString(); price = p.salePrice.toString()
        minQty = p.minQty.toString(); isPart = p.isPart; loaded = true
    }

    if (scanning) BarcodeScanner(onResult = { barcode = it; scanning = false }, onDismiss = { scanning = false })
    if (pickingModels) PhoneModelPickerDialog(model, onDone = { model = it }, onDismiss = { pickingModels = false })
    if (adjusting) live?.let { AdjustStockDialog(it) { adjusting = false } }
    if (addingCategory) TextInputDialog(stringResource(R.string.new_category), onDismiss = { addingCategory = false }) { n ->
        scope.launch { categoryId = dao.saveCategory(Category(name = n)) }
    }
    val barcodeTaken = stringResource(R.string.barcode_taken)
    if (confirmDelete) ConfirmDialog(stringResource(R.string.confirm_remove_product), onConfirm = {
        scope.launch { live?.let { dao.saveProduct(it.copy(archived = true)) }; onBack() }
    }, onDismiss = { confirmDelete = false })

    Screen(
        stringResource(if (id == 0L) R.string.add_product else R.string.edit_product),
        onBack = onBack,
        snackbar = snackbar,
        actions = { if (id != 0L) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, stringResource(R.string.remove)) } },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            live?.let { p ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.in_stock_n, p.qty), style = MaterialTheme.typography.headlineSmall,
                            color = if (p.lowStock) Negative else Color.Unspecified, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.code_x, p.code), style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(onClick = { adjusting = true }) { Text(stringResource(R.string.adjust_stock)) }
                }
            }
            Field(stringResource(R.string.name_required), name, { name = it; nameError = false })
            if (nameError) Text(stringResource(R.string.name_needed), color = Negative)
            Text(stringResource(R.string.category), style = MaterialTheme.typography.labelLarge)
            val catRow = rememberLazyListState()
            // Keep the chosen category in view (a new one sorts anywhere in the row).
            LaunchedEffect(categoryId, categories) {
                val i = categories.indexOfFirst { it.id == categoryId }
                if (i >= 0) catRow.animateScrollToItem(i + 1)
            }
            LazyRow(state = catRow, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // "Add" first so it stays visible however many categories exist.
                item { AssistChip({ addingCategory = true }, { Text(stringResource(R.string.add)) }, leadingIcon = { Icon(Icons.Default.Add, null) }) }
                items(categories, key = { it.id }) { c ->
                    FilterChip(categoryId == c.id, { categoryId = if (categoryId == c.id) null else c.id }, { Text(c.name) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(stringResource(R.string.brand), brand, { brand = it }, Modifier.weight(1f))
                Field(stringResource(R.string.color), color, { color = it }, Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(stringResource(R.string.phone_model), model, { model = it }, Modifier.weight(1f))
                IconButton(onClick = { pickingModels = true }) { Icon(Icons.Default.PhoneAndroid, stringResource(R.string.choose_models)) }
            }
            Field(stringResource(R.string.shelf_location), shelf, { shelf = it })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(stringResource(R.string.barcode_optional), barcode, { barcode = it.trim() }, Modifier.weight(1f))
                IconButton(onClick = { scanning = true }) { Icon(Icons.Default.QrCodeScanner, stringResource(R.string.scan)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(stringResource(R.string.cost_price), cost, { cost = it }, Modifier.weight(1f))
                NumberField(stringResource(R.string.sale_price), price, { price = it }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(stringResource(R.string.low_stock_alert_at), minQty, { minQty = it }, Modifier.weight(1f))
                if (id == 0L) NumberField(stringResource(R.string.opening_qty), openingQty, { openingQty = it }, Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.is_repair_part), Modifier.weight(1f))
                Switch(isPart, { isPart = it })
            }
            Button(
                onClick = {
                    if (name.isBlank()) { nameError = true; return@Button }
                    scope.launch {
                        val base = live ?: Product(name = "")
                        val p = base.copy(
                            name = name.trim(), categoryId = categoryId, brand = brand.trim(), model = model.trim(),
                            color = color.trim(), barcode = barcode.trim().ifBlank { null }, shelf = shelf.trim(),
                            costPrice = cost.toAmount(), salePrice = price.toAmount(), minQty = minQty.toQty(), isPart = isPart,
                        )
                        try {
                            dao.saveProduct(p, openingQty.toQty()); onBack()
                        } catch (_: SQLiteConstraintException) {
                            snackbar.showSnackbar(barcodeTaken)
                        }
                    }
                },
                Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.save)) }

            if (movements.isNotEmpty()) {
                Spacer(Modifier.padding(4.dp))
                Text(stringResource(R.string.stock_history), style = MaterialTheme.typography.titleMedium)
                movements.forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(moveLabel(m.type) + (m.refId?.let { " #$it" } ?: ""))
                            Text(dateTime(m.date) + if (m.note.isNotBlank()) " · ${m.note}" else "", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(if (m.delta > 0) "+${m.delta}" else m.delta.toString(), fontWeight = FontWeight.Bold,
                            color = if (m.delta < 0) Negative else MaterialTheme.colorScheme.primary)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun moveLabel(type: String) = stringResource(
    when (type) {
        MoveType.PURCHASE -> R.string.purchase
        MoveType.SALE -> R.string.sale
        MoveType.SALE_RETURN -> R.string.sale_return
        MoveType.REPAIR -> R.string.repair
        else -> R.string.adjustment
    }
)

/** Stock count fix: add or remove units with a reason (damaged, counted, lost...). */
@Composable
private fun AdjustStockDialog(p: Product, onDismiss: () -> Unit) {
    val dao = app().dao
    val scope = rememberCoroutineScope()
    var add by remember { mutableStateOf(true) }
    var qty by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.adjust_stock)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(add, { add = true }, SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(R.string.add_stock)) }
                    SegmentedButton(!add, { add = false }, SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(R.string.remove_stock)) }
                }
                NumberField(stringResource(R.string.quantity), qty, { qty = it }, Modifier.fillMaxWidth())
                Field(stringResource(R.string.reason), reason, { reason = it })
            }
        },
        confirmButton = {
            TextButton(enabled = qty.toQty() > 0, onClick = {
                val n = qty.toQty()
                scope.launch { dao.moveStock(p.id, if (add) n else -n, MoveType.ADJUST, null, reason.trim()); onDismiss() }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun TextInputDialog(title: String, initial: String = "", onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() } // open the keyboard straight away
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Field(title, text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus)) },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onDone(text.trim()); onDismiss() }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Searchable, brand-grouped phone model chooser. Multi-select because one cover often fits
 * several phones. Returns "Samsung Galaxy A54, Samsung Galaxy A55". Typed custom entries are kept.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhoneModelPickerDialog(initial: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    val brands = app().phoneModels.brands
    var q by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf<String?>(null) }
    val selected = remember { mutableStateListOf<String>().apply { addAll(initial.split(",").map { it.trim() }.filter { it.isNotEmpty() }) } }
    val tokens = q.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val groups = brands.filterKeys { brand == null || it == brand }
        .mapValues { (b, ms) -> ms.filter { m -> PhoneModels.fullName(b, m).let { n -> tokens.all { n.contains(it, ignoreCase = true) } } } }
        .filterValues { it.isNotEmpty() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.choose_models)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SearchField(q, { q = it })
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { FilterChip(brand == null, { brand = null }, { Text(stringResource(R.string.all_brands)) }) }
                    items(brands.keys.toList()) { b -> FilterChip(brand == b, { brand = if (brand == b) null else b }, { Text(b) }) }
                }
                if (selected.isNotEmpty()) Text(selected.joinToString(", "), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary, maxLines = 2)
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    groups.forEach { (b, ms) ->
                        stickyHeader(key = "h-$b") {
                            Text(b, Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(8.dp, 6.dp),
                                fontWeight = FontWeight.Bold)
                        }
                        items(ms, key = { "$b/$it" }) { m ->
                            val name = PhoneModels.fullName(b, m)
                            val on = name in selected
                            Row(
                                Modifier.fillMaxWidth().clickable { if (on) selected.remove(name) else selected.add(name) }.padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(on, { if (on) selected.remove(name) else selected.add(name) })
                                Text(m)
                            }
                        }
                    }
                }
                if (groups.isEmpty()) Text(stringResource(R.string.no_models_found), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { onDone(selected.joinToString(", ")); onDismiss() }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

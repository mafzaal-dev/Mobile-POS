package com.example.mobilepos.ui

import androidx.compose.material.icons.filled.Delete
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.example.mobilepos.R
import com.example.mobilepos.data.Sale
import com.example.mobilepos.data.SaleItem
import com.example.mobilepos.data.SaleWithName
import com.example.mobilepos.util.Period
import com.example.mobilepos.util.Prefs
import com.example.mobilepos.util.Receipt
import com.example.mobilepos.util.dateTime
import com.example.mobilepos.util.range
import com.example.mobilepos.util.rs
import com.example.mobilepos.util.shareFile
import kotlinx.coroutines.launch

@Composable
fun SalesHistoryScreen(nav: NavController) {
    val dao = app().dao
    var period by rememberSaveable { mutableStateOf(Period.TODAY) }
    val list by remember(period) { period.range().let { (f, t) -> dao.sales(f, t) } }.collectAsStateWithLifecycle(emptyList())
    Screen(stringResource(R.string.sales_history), onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            PeriodChips(period) { period = it }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.n_sales, list.count { it.sale.returnOf == null }))
                Text(rs(list.sumOf { it.sale.total }), fontWeight = FontWeight.Bold)
            }
            if (list.isEmpty()) Empty(stringResource(R.string.no_sales))
            LazyColumn {
                items(list, key = { it.sale.id }) { row ->
                    val s = row.sale
                    ListItem(
                        headlineContent = {
                            Text(
                                (if (s.returnOf != null) stringResource(R.string.return_of, s.returnOf) else "#${s.id}") +
                                    " · " + (row.customerName ?: stringResource(R.string.walk_in_customer))
                            )
                        },
                        supportingContent = { Text(dateTime(s.date) + " · " + s.method) },
                        trailingContent = {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(rs(s.total), fontWeight = FontWeight.Bold, color = if (s.total < 0) Negative else Color.Unspecified)
                                if (s.total > s.paid) Text(stringResource(R.string.due_x, rs(s.total - s.paid)), color = Negative)
                            }
                        },
                        modifier = Modifier.clickable { nav.navigate("sale/${s.id}") },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
fun SaleDetailScreen(id: Long, nav: NavController) {
    val app = app()
    val dao = app.dao
    val context = LocalContext.current
    val row by remember { dao.saleFlow(id) }.collectAsStateWithLifecycle(null)
    val items by remember { dao.saleItemsFlow(id) }.collectAsStateWithLifecycle(emptyList())
    var returning by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val r = row ?: return Screen("#$id", onBack = { nav.popBackStack() }) {}
    val s = r.sale
    if (deleting) ConfirmDialog(stringResource(R.string.confirm_delete_sale, s.id), onConfirm = {
        scope.launch { dao.deleteSale(s.id); nav.popBackStack() }
    }, onDismiss = { deleting = false })
    if (returning) ReturnDialog(s, items, onDismiss = { returning = false }) { newId -> nav.navigate("sale/$newId") }

    Screen(
        if (s.returnOf != null) stringResource(R.string.return_of, s.returnOf) else stringResource(R.string.sale_n, s.id),
        onBack = { nav.popBackStack() },
        actions = {
            IconButton(onClick = { shareFile(context, receiptPdf(context, app.prefs, r, items)) }) {
                Icon(Icons.Default.Share, stringResource(R.string.share_receipt))
            }
            IconButton(onClick = { deleting = true }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(dateTime(s.date))
            Text(r.customerName ?: stringResource(R.string.walk_in_customer), style = MaterialTheme.typography.titleMedium,
                modifier = if (s.customerId != null) Modifier.clickable { nav.navigate("party/${s.customerId}") } else Modifier)
            HorizontalDivider()
            items.forEach { i ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(i.name)
                        Text("${i.qty} × ${rs(i.unitPrice)}", style = MaterialTheme.typography.bodySmall)
                    }
                    Text(rs(i.qty * i.unitPrice))
                }
            }
            HorizontalDivider()
            TotalRow(stringResource(R.string.subtotal), s.subtotal)
            if (s.discount > 0) TotalRow(stringResource(R.string.discount), -s.discount)
            TotalRow(stringResource(R.string.total), s.total, bold = true)
            TotalRow(stringResource(R.string.paid) + " (${s.method})", s.paid)
            if (s.total > s.paid) TotalRow(stringResource(R.string.remaining_udhaar), s.total - s.paid, color = Negative)
            TotalRow(stringResource(R.string.profit), items.sumOf { (it.unitPrice - it.unitCost) * it.qty } - s.discount)
            Button(onClick = { shareFile(context, receiptPdf(context, app.prefs, r, items)) }, Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Share, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.share_receipt))
            }
            if (s.returnOf == null) OutlinedButton(onClick = { returning = true }, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.return_items))
            }
        }
    }
}

/** Return some items of a sale. Refund as cash, or (for a named customer) reduce their udhaar. */
@Composable
private fun ReturnDialog(sale: Sale, items: List<SaleItem>, onDismiss: () -> Unit, onDone: (Long) -> Unit) {
    val dao = app().dao
    val scope = rememberCoroutineScope()
    val returned = remember { mutableStateMapOf<Long, Int>() }
    val picked = remember { mutableStateMapOf<Long, Int>() }
    var cash by remember { mutableStateOf(true) }
    LaunchedEffect(sale.id) { returned.putAll(dao.returnedQty(sale.id)) }

    val gross = items.sumOf { (picked[it.productId] ?: 0) * it.unitPrice }
    // The sale's discount is shared across its items, so a return gives back what was actually paid.
    val refund = returnRefund(gross, sale.subtotal, sale.total)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.return_items)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items.forEach { i ->
                    val left = i.qty - (returned[i.productId] ?: 0)
                    val n = picked[i.productId] ?: 0
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(i.name + "  (${stringResource(R.string.max_n, left)})", Modifier.weight(1f))
                        TextButton(enabled = n > 0, onClick = { picked[i.productId] = n - 1 }) { Text("−") }
                        Text(n.toString(), fontWeight = FontWeight.Bold)
                        TextButton(enabled = n < left, onClick = { picked[i.productId] = n + 1 }) { Text("+") }
                    }
                }
                if (sale.customerId != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(cash, { cash = true }, { Text(stringResource(R.string.cash_refund)) })
                    FilterChip(!cash, { cash = false }, { Text(stringResource(R.string.reduce_udhaar)) })
                }
                TotalRow(stringResource(R.string.refund), refund, bold = true)
            }
        },
        confirmButton = {
            TextButton(enabled = refund > 0 || picked.values.any { it > 0 }, onClick = {
                scope.launch {
                    val lines = items.filter { (picked[it.productId] ?: 0) > 0 }
                        .map { it.copy(id = 0, saleId = 0, qty = -(picked[it.productId] ?: 0)) }
                    val ret = Sale(
                        customerId = sale.customerId, subtotal = -gross, discount = -(gross - refund), total = -refund,
                        paid = if (cash || sale.customerId == null) -refund else 0, method = sale.method, returnOf = sale.id,
                    )
                    val newId = dao.createSale(ret, lines)
                    onDismiss(); onDone(newId)
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

fun receiptPdf(context: Context, prefs: Prefs, r: SaleWithName, items: List<SaleItem>): android.net.Uri {
    val s = r.sale
    val rc = Receipt()
        .title(prefs.shopName.ifBlank { context.getString(R.string.app_name) })
        .center(prefs.shopAddress).center(prefs.shopPhone).line()
        .row(
            if (s.returnOf != null) context.getString(R.string.return_of, s.returnOf) else context.getString(R.string.receipt_n, s.id),
            dateTime(s.date),
        )
    r.customerName?.let { rc.row(context.getString(R.string.customer) + ": " + it) }
    rc.line()
    items.forEach { rc.row(it.name).row("   ${it.qty} × ${rs(it.unitPrice)}", rs(it.qty * it.unitPrice)) }
    rc.line().row(context.getString(R.string.subtotal), rs(s.subtotal))
    if (s.discount > 0) rc.row(context.getString(R.string.discount), rs(-s.discount))
    rc.row(context.getString(R.string.total), rs(s.total), bold = true)
        .row(context.getString(R.string.paid) + " (${s.method})", rs(s.paid))
    if (s.total > s.paid) rc.row(context.getString(R.string.remaining_udhaar), rs(s.total - s.paid), bold = true)
    rc.line().center(prefs.receiptFooter.ifBlank { context.getString(R.string.thank_you) })
    return rc.save(context, "receipt-${s.id}.pdf")
}

/** Refund for returned goods worth [gross] at list price, scaled by the sale's discount. */
fun returnRefund(gross: Long, subtotal: Long, total: Long): Long =
    if (subtotal <= 0) gross else Math.round(gross.toDouble() * total / subtotal)

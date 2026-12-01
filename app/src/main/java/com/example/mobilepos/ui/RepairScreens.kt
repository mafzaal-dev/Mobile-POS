package com.example.mobilepos.ui

import androidx.compose.material.icons.filled.Delete
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.example.mobilepos.R
import com.example.mobilepos.data.Party
import com.example.mobilepos.data.PartyType
import com.example.mobilepos.data.RepairJob
import com.example.mobilepos.data.RepairPart
import com.example.mobilepos.data.RepairStatus
import com.example.mobilepos.data.RepairWithName
import com.example.mobilepos.util.Prefs
import com.example.mobilepos.util.Receipt
import com.example.mobilepos.util.dateTime
import com.example.mobilepos.util.rs
import com.example.mobilepos.util.shareFile
import com.example.mobilepos.util.toAmount
import com.example.mobilepos.util.whatsApp
import kotlinx.coroutines.launch

@Composable
fun statusLabel(s: String) = stringResource(
    when (s) {
        RepairStatus.RECEIVED -> R.string.status_received
        RepairStatus.IN_PROGRESS -> R.string.status_in_progress
        RepairStatus.READY -> R.string.status_ready
        RepairStatus.DELIVERED -> R.string.status_delivered
        else -> R.string.status_cancelled
    }
)

@Composable
fun RepairListScreen(nav: NavController) {
    val dao = app().dao
    var tab by rememberSaveable { mutableStateOf(0) }
    var q by rememberSaveable { mutableStateOf("") }
    val statuses = when (tab) {
        0 -> RepairStatus.open
        1 -> listOf(RepairStatus.DELIVERED)
        else -> listOf(RepairStatus.CANCELLED)
    }
    val list by remember(tab, q) { dao.repairs(statuses, q.trim()) }.collectAsStateWithLifecycle(emptyList())

    Screen(
        stringResource(R.string.repairs),
        fab = {
            Fab(stringResource(R.string.new_repair), onClick = { nav.navigate("repair/0") })
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            PrimaryTabRow(selectedTabIndex = tab) {
                listOf(R.string.open, R.string.status_delivered, R.string.status_cancelled).forEachIndexed { i, label ->
                    Tab(tab == i, { tab = i }, text = { Text(stringResource(label)) })
                }
            }
            SearchField(q, { q = it }, modifier = Modifier.padding(16.dp, 8.dp))
            if (list.isEmpty()) Empty(stringResource(R.string.nothing_here))
            LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                items(list, key = { it.job.id }) { r ->
                    ListItem(
                        headlineContent = { Text("#${r.job.id} · ${r.job.device}") },
                        supportingContent = { Text("${r.customerName} · ${r.job.problem}", maxLines = 2) },
                        trailingContent = {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(statusLabel(r.job.status), fontWeight = FontWeight.Bold,
                                    color = if (r.job.status == RepairStatus.READY) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(dateTime(r.job.receivedAt).substringBefore(","), style = MaterialTheme.typography.bodySmall)
                            }
                        },
                        modifier = Modifier.clickable { nav.navigate("repair/${r.job.id}") },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
fun RepairScreen(id: Long, nav: NavController) {
    if (id == 0L) NewRepairScreen(nav) else RepairDetailScreen(id, nav)
}

@Composable
private fun NewRepairScreen(nav: NavController) {
    val dao = app().dao
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var customer by remember { mutableStateOf<Party?>(null) }
    var picking by remember { mutableStateOf(false) }
    var device by rememberSaveable { mutableStateOf("") }
    var imei by rememberSaveable { mutableStateOf("") }
    var problem by rememberSaveable { mutableStateOf("") }
    var estimate by rememberSaveable { mutableStateOf("") }
    var advance by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    val missing = stringResource(R.string.repair_missing_fields)

    if (picking) PartyPickerDialog(PartyType.CUSTOMER, onPick = { customer = it; picking = false }, onDismiss = { picking = false })

    Screen(stringResource(R.string.new_repair), onBack = { nav.popBackStack() }, snackbar = snackbar) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            InputChip(
                selected = customer != null, onClick = { picking = true },
                label = { Text(customer?.name ?: stringResource(R.string.choose_customer)) },
                leadingIcon = { Icon(Icons.Default.Person, null) },
            )
            Field(stringResource(R.string.device_required), device, { device = it })
            Field(stringResource(R.string.imei_optional), imei, { imei = it })
            Field(stringResource(R.string.problem_required), problem, { problem = it })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(stringResource(R.string.estimate), estimate, { estimate = it }, Modifier.weight(1f))
                NumberField(stringResource(R.string.advance), advance, { advance = it }, Modifier.weight(1f))
            }
            Field(stringResource(R.string.note), note, { note = it })
            Button(onClick = {
                val c = customer
                if (c == null || device.isBlank() || problem.isBlank()) {
                    scope.launch { snackbar.showSnackbar(missing) }; return@Button
                }
                scope.launch {
                    val newId = dao.saveRepair(RepairJob(customerId = c.id, device = device.trim(), imei = imei.trim(), problem = problem.trim(),
                        estimate = estimate.toAmount(), advance = advance.toAmount(), note = note.trim()))
                    nav.popBackStack()
                    nav.navigate("repair/$newId")
                }
            }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.save)) }
        }
    }
}

@Composable
private fun RepairDetailScreen(id: Long, nav: NavController) {
    val app = app()
    val dao = app.dao
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val row by remember { dao.repairFlow(id) }.collectAsStateWithLifecycle(null)
    val parts by remember { dao.repairPartsFlow(id) }.collectAsStateWithLifecycle(emptyList())
    var addingPart by remember { mutableStateOf(false) }
    var delivering by remember { mutableStateOf(false) }
    var cancelling by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val outOfStock = stringResource(R.string.out_of_stock)

    val r = row ?: return
    val job = r.job
    val open = job.status in RepairStatus.open
    val partsTotal = parts.sumOf { it.unitPrice * it.qty }
    val shop = app.prefs.shopName.ifBlank { stringResource(R.string.app_name) }
    val readyMsg = stringResource(R.string.repair_ready_msg, r.customerName, job.device, shop)

    if (addingPart) ProductPickerDialog(partsFirst = true, onDismiss = { addingPart = false }, onPick = { p ->
        addingPart = false
        if (p.qty < 1) { scope.launch { snackbar.showSnackbar(outOfStock.format(p.qty)) }; return@ProductPickerDialog }
        scope.launch { dao.addRepairPart(RepairPart(jobId = id, productId = p.id, name = p.title, qty = 1, unitCost = p.costPrice, unitPrice = p.salePrice)) }
    })
    if (delivering) DeliverDialog(job, partsTotal, onDismiss = { delivering = false }) { labour, paidNow ->
        scope.launch { dao.deliverRepair(id, labour, paidNow) }
    }
    if (deleting) ConfirmDialog(stringResource(R.string.confirm_delete_repair, id), onConfirm = {
        scope.launch { dao.deleteRepair(id); nav.popBackStack() }
    }, onDismiss = { deleting = false })
    if (cancelling) ConfirmDialog(stringResource(R.string.confirm_cancel_repair), onConfirm = { scope.launch { dao.cancelRepair(id) } }, onDismiss = { cancelling = false })

    Screen(
        stringResource(R.string.repair_n, id), onBack = { nav.popBackStack() }, snackbar = snackbar,
        actions = {
            IconButton(onClick = { shareFile(context, repairSlipPdf(context, app.prefs, r, parts)) }) {
                Icon(Icons.Default.Share, stringResource(R.string.share_slip))
            }
            IconButton(onClick = { deleting = true }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(job.device, style = MaterialTheme.typography.headlineSmall)
            if (job.imei.isNotBlank()) Text("IMEI: ${job.imei}")
            Text(r.customerName + if (r.customerPhone.isNotBlank()) " · ${r.customerPhone}" else "",
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { nav.navigate("party/${job.customerId}") })
            Text(stringResource(R.string.problem) + ": " + job.problem)
            if (job.note.isNotBlank()) Text(job.note, style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.received_on, dateTime(job.receivedAt)), style = MaterialTheme.typography.bodySmall)
            job.deliveredAt?.let { Text(stringResource(R.string.delivered_on, dateTime(it)), style = MaterialTheme.typography.bodySmall) }

            if (open) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RepairStatus.open.forEach { s ->
                    FilterChip(job.status == s, { scope.launch { dao.saveRepair(job.copy(status = s)) } }, { Text(statusLabel(s)) })
                }
            } else Text(statusLabel(job.status), fontWeight = FontWeight.Bold)

            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.parts_used), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (open) TextButton(onClick = { addingPart = true }) { Icon(Icons.Default.Add, null); Text(stringResource(R.string.add_part)) }
            }
            parts.forEach { p ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${p.name}  ×${p.qty}", Modifier.weight(1f))
                    Text(rs(p.unitPrice * p.qty))
                    if (open) IconButton(onClick = { scope.launch { dao.removeRepairPart(p) } }) { Icon(Icons.Default.Close, stringResource(R.string.remove)) }
                }
            }
            HorizontalDivider()
            TotalRow(stringResource(R.string.estimate), job.estimate)
            TotalRow(stringResource(R.string.advance), job.advance)
            if (!open && job.status == RepairStatus.DELIVERED) {
                TotalRow(stringResource(R.string.labour), job.labour)
                TotalRow(stringResource(R.string.parts), partsTotal)
                TotalRow(stringResource(R.string.total), job.total, bold = true)
                TotalRow(stringResource(R.string.paid), job.paid)
                if (job.total > job.paid) TotalRow(stringResource(R.string.remaining_udhaar), job.total - job.paid, color = Negative)
            }
            if (open) {
                Button(onClick = { delivering = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.deliver_and_bill)) }
                if (r.customerPhone.isNotBlank()) OutlinedButton(onClick = { whatsApp(context, r.customerPhone, readyMsg) }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.whatsapp_ready))
                }
                TextButton(onClick = { cancelling = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.cancel_job), color = Negative) }
            }
        }
    }
}

@Composable
private fun DeliverDialog(job: RepairJob, partsTotal: Long, onDismiss: () -> Unit, onDone: (Long, Long) -> Unit) {
    var labour by remember { mutableStateOf((job.estimate - partsTotal).coerceAtLeast(0).toString()) }
    val total = labour.toAmount() + partsTotal
    var paidNow by remember { mutableStateOf("") } // empty = pays the full remaining bill
    val fullDue = (total - job.advance).coerceAtLeast(0)
    val paid = paidNow.ifEmpty { fullDue.toString() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.deliver_and_bill)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(stringResource(R.string.labour), labour, { labour = it }, Modifier.fillMaxWidth())
                TotalRow(stringResource(R.string.parts), partsTotal)
                TotalRow(stringResource(R.string.total), total, bold = true)
                TotalRow(stringResource(R.string.advance), job.advance)
                NumberField(stringResource(R.string.paid_now), paidNow, { paidNow = it }, Modifier.fillMaxWidth(), placeholder = fullDue.toString())
                val due = total - job.advance - paid.toAmount()
                if (due > 0) TotalRow(stringResource(R.string.remaining_udhaar), due, color = Negative)
            }
        },
        confirmButton = { TextButton(onClick = { onDone(labour.toAmount(), paid.toAmount()); onDismiss() }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

fun repairSlipPdf(context: Context, prefs: Prefs, r: RepairWithName, parts: List<RepairPart>): android.net.Uri {
    val j = r.job
    val rc = Receipt()
        .title(prefs.shopName.ifBlank { context.getString(R.string.app_name) })
        .center(prefs.shopAddress).center(prefs.shopPhone).line()
        .row(context.getString(R.string.repair_n, j.id), dateTime(j.receivedAt))
        .row(context.getString(R.string.customer) + ": " + r.customerName)
        .row(context.getString(R.string.device) + ": " + j.device)
    if (j.imei.isNotBlank()) rc.row("IMEI: " + j.imei)
    rc.row(context.getString(R.string.problem) + ": " + j.problem).line()
    if (j.status == RepairStatus.DELIVERED) {
        rc.row(context.getString(R.string.labour), rs(j.labour))
        parts.forEach { rc.row("${it.name} ×${it.qty}", rs(it.unitPrice * it.qty)) }
        rc.line().row(context.getString(R.string.total), rs(j.total), bold = true)
            .row(context.getString(R.string.paid), rs(j.paid))
        if (j.total > j.paid) rc.row(context.getString(R.string.remaining_udhaar), rs(j.total - j.paid), bold = true)
    } else {
        rc.row(context.getString(R.string.estimate), rs(j.estimate)).row(context.getString(R.string.advance), rs(j.advance))
    }
    rc.line().center(prefs.receiptFooter.ifBlank { context.getString(R.string.thank_you) })
    return rc.save(context, "repair-${j.id}.pdf")
}

package com.example.mobilepos.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.text.style.TextAlign
import com.example.mobilepos.data.LedgerRow
import com.example.mobilepos.util.Period
import com.example.mobilepos.util.StatementPdf
import com.example.mobilepos.util.date
import com.example.mobilepos.util.range
import com.example.mobilepos.util.shareFile
import com.example.mobilepos.util.startOfDay
import com.example.mobilepos.util.withTimeOfNow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.example.mobilepos.R
import com.example.mobilepos.data.Party
import com.example.mobilepos.data.PartyType
import com.example.mobilepos.data.Payment
import com.example.mobilepos.util.dateTime
import com.example.mobilepos.util.rs
import com.example.mobilepos.util.toAmount
import com.example.mobilepos.util.whatsApp
import kotlinx.coroutines.launch

@Composable
fun PartyListScreen(type: String, nav: NavController) {
    val dao = app().dao
    var q by rememberSaveable { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    val list by remember(q) { dao.parties(type, q.trim()) }.collectAsStateWithLifecycle(emptyList())
    val isCustomer = type == PartyType.CUSTOMER

    if (adding) PartyDialog(Party(type = type, name = ""), onDismiss = { adding = false })

    Screen(
        stringResource(if (isCustomer) R.string.customers else R.string.suppliers),
        onBack = { nav.popBackStack() },
        fab = { Fab(stringResource(R.string.add), onClick = { adding = true }) },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            SearchField(q, { q = it }, modifier = Modifier.padding(horizontal = 16.dp))
            Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(if (isCustomer) R.string.udhaar_to_collect else R.string.to_pay_suppliers))
                Text(rs(list.sumOf { it.balance.coerceAtLeast(0) }), fontWeight = FontWeight.Bold, color = Negative)
            }
            if (list.isEmpty()) Empty(stringResource(R.string.nothing_here))
            LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                items(list, key = { it.party.id }) { pb ->
                    ListItem(
                        headlineContent = { Text(pb.party.name) },
                        supportingContent = { if (pb.party.phone.isNotBlank()) Text(pb.party.phone) },
                        trailingContent = {
                            if (pb.balance != 0L) Text(rs(pb.balance), fontWeight = FontWeight.Bold,
                                color = if (pb.balance > 0) Negative else MaterialTheme.colorScheme.primary)
                        },
                        modifier = Modifier.clickable { nav.navigate("party/${pb.party.id}") },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun PartyDialog(party: Party, onDismiss: () -> Unit) {
    val dao = app().dao
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(party.name) }
    var phone by remember { mutableStateOf(party.phone) }
    var note by remember { mutableStateOf(party.note) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (party.id == 0L) R.string.add else R.string.edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(stringResource(R.string.name_required), name, { name = it })
                Field(stringResource(R.string.phone), phone, { phone = it }, keyboard = KeyboardType.Phone)
                Field(stringResource(R.string.note), note, { note = it })
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                scope.launch { dao.saveParty(party.copy(name = name.trim(), phone = phone.trim(), note = note.trim())); onDismiss() }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Signed khata entry kinds: GAVE raises the balance, GOT lowers it. */
private enum class Entry { GAVE, GOT }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PartyLedgerScreen(id: Long, nav: NavController) {
    val app = app()
    val dao = app.dao
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val party by remember { dao.partyFlow(id) }.collectAsStateWithLifecycle(null)
    val ledger by remember { dao.ledger(id) }.collectAsStateWithLifecycle(emptyList())
    var editing by remember { mutableStateOf(false) }
    var entry by remember { mutableStateOf<Entry?>(null) }
    var deletingEntry by remember { mutableStateOf<LedgerRow?>(null) }
    var deletingParty by remember { mutableStateOf(false) }
    var statement by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<String>() } // keys of rows picked for a PDF

    val p = party ?: return
    val isCustomer = p.type == PartyType.CUSTOMER
    val balance = ledger.sumOf { it.amount - it.paid }
    val shop = app.prefs.shopName.ifBlank { stringResource(R.string.app_name) }
    val reminder = stringResource(R.string.reminder_msg, p.name, rs(balance), shop)
    val settleFirst = stringResource(R.string.settle_first, p.name, rs(balance))
    val labels = ledgerLabels(isCustomer)

    if (editing) PartyDialog(p, onDismiss = { editing = false })
    entry?.let { kind ->
        EntryDialog(
            title = if (kind == Entry.GAVE) labels.gave else labels.got,
            suggested = if (kind == Entry.GOT && balance > 0) balance else 0,
            onDismiss = { entry = null },
        ) { amount, note, date ->
            dao.insertPayment(Payment(partyId = id, amount = if (kind == Entry.GOT) amount else -amount, note = note, date = date))
        }
    }
    var deletingPurchase by remember { mutableStateOf<Long?>(null) }
    deletingPurchase?.let { pid ->
        ConfirmDialog(stringResource(R.string.confirm_delete_purchase, pid),
            onConfirm = { scope.launch { dao.deletePurchase(pid) } }, onDismiss = { deletingPurchase = null })
    }
    deletingEntry?.let { row ->
        ConfirmDialog(stringResource(R.string.confirm_delete_entry, labels.of(row), rs(kotlin.math.abs(row.paid))),
            onConfirm = { scope.launch { dao.deletePayment(row.ref) } }, onDismiss = { deletingEntry = null })
    }
    if (deletingParty) {
        if (balance != 0L) AlertDialog(
            onDismissRequest = { deletingParty = false },
            text = { Text(settleFirst) },
            confirmButton = { TextButton(onClick = { deletingParty = false }) { Text(stringResource(R.string.ok)) } },
        ) else ConfirmDialog(stringResource(R.string.confirm_delete_party, p.name), onConfirm = {
            scope.launch { dao.archiveParty(id); nav.popBackStack() }
        }, onDismiss = { deletingParty = false })
    }
    if (statement) StatementDialog(onDismiss = { statement = false }) { from, to ->
        scope.launch { shareFile(context, statementPdf(context, app, p, ledger, from, to, null)) }
    }

    val selecting = selected.isNotEmpty()
    Screen(
        if (selecting) stringResource(R.string.n_selected, selected.size) else p.name,
        onBack = { if (selecting) selected.clear() else nav.popBackStack() },
        snackbar = snackbar,
        actions = {
            if (selecting) {
                IconButton(onClick = {
                    val rows = ledger.filter { it.key in selected }
                    scope.launch { shareFile(context, statementPdf(context, app, p, ledger, null, null, rows)); selected.clear() }
                }) { Icon(Icons.Default.Share, stringResource(R.string.share_pdf)) }
            } else {
                IconButton(onClick = { editing = true }) { Icon(Icons.Default.Edit, stringResource(R.string.edit)) }
                IconButton(onClick = { deletingParty = true }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize()) {
            item {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (p.phone.isNotBlank()) Text(p.phone)
                    if (p.note.isNotBlank()) Text(p.note, style = MaterialTheme.typography.bodySmall)
                    StatCard(
                        stringResource(if (isCustomer) R.string.customer_owes else R.string.you_owe),
                        rs(balance), Modifier.fillMaxWidth(), color = if (balance > 0) Negative else MaterialTheme.colorScheme.primary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { entry = Entry.GAVE }, Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        ) { Text(labels.gave, textAlign = TextAlign.Center) }
                        Button(onClick = { entry = Entry.GOT }, Modifier.weight(1f)) { Text(labels.got, textAlign = TextAlign.Center) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { statement = true }, Modifier.weight(1f)) {
                            Icon(Icons.Default.PictureAsPdf, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.statement))
                        }
                        if (isCustomer && p.phone.isNotBlank() && balance > 0) OutlinedButton(onClick = { whatsApp(context, p.phone, reminder) }, Modifier.weight(1f)) {
                            Text(stringResource(R.string.whatsapp_reminder))
                        }
                    }
                    if (ledger.isNotEmpty()) Text(stringResource(R.string.select_hint), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider()
                if (ledger.isEmpty()) Empty(stringResource(R.string.nothing_here))
            }
            items(ledger, key = { it.key }) { row ->
                val isSelected = row.key in selected
                fun toggle() { if (isSelected) selected.remove(row.key) else selected.add(row.key) }
                ListItem(
                    leadingContent = if (selecting) ({ Checkbox(isSelected, { toggle() }) }) else null,
                    headlineContent = { Text(labels.of(row)) },
                    supportingContent = {
                        Text(dateTime(row.date) + (if (row.amount != 0L) " · " + stringResource(R.string.bill_x_paid_y, rs(row.amount), rs(row.paid)) else "") +
                            (if (row.note.isNotBlank()) " · " + row.note else ""))
                    },
                    trailingContent = {
                        val effect = row.amount - row.paid
                        Text(if (effect > 0) "+" + rs(effect) else rs(effect), fontWeight = FontWeight.Bold,
                            color = if (effect > 0) Negative else MaterialTheme.colorScheme.primary)
                    },
                    modifier = Modifier.combinedClickable(
                        onLongClick = { toggle() },
                        onClick = {
                            if (selecting) toggle() else when (row.kind) {
                                "SALE" -> nav.navigate("sale/${row.ref}")
                                "REPAIR" -> nav.navigate("repair/${row.ref}")
                                "PAYMENT" -> deletingEntry = row
                                "PURCHASE" -> deletingPurchase = row.ref
                            }
                        },
                    ),
                )
                HorizontalDivider()
            }
        }
    }
}

private val LedgerRow.key get() = kind + ref

/** Wording for both sides of the khata, so customers and suppliers read naturally. */
private class LedgerLabels(val gave: String, val got: String, private val sale: (Long) -> String, private val ret: String,
                           private val repair: (Long) -> String, private val purchase: String) {
    fun of(r: LedgerRow) = when (r.kind) {
        "SALE" -> if (r.amount < 0) "$ret #${r.ref}" else sale(r.ref)
        "REPAIR" -> repair(r.ref)
        "PURCHASE" -> "$purchase #${r.ref}"
        else -> if (r.paid < 0) gave else got
    }
}

@Composable
private fun ledgerLabels(isCustomer: Boolean): LedgerLabels {
    val ctx = LocalContext.current
    return LedgerLabels(
        gave = stringResource(if (isCustomer) R.string.udhaar_given else R.string.bill_charge),
        got = stringResource(if (isCustomer) R.string.payment_received else R.string.payment_made),
        sale = { ctx.getString(R.string.sale_n, it) }, ret = stringResource(R.string.sale_return),
        repair = { ctx.getString(R.string.repair_n, it) }, purchase = stringResource(R.string.purchase),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntryDialog(title: String, suggested: Long, onDismiss: () -> Unit, onSave: suspend (Long, String, Long) -> Unit) {
    val scope = rememberCoroutineScope()
    // Empty box + hint (not a pre-filled number): typing into a pre-filled box gave wrong amounts.
    var amount by remember { mutableStateOf("") }
    val value = amount.toAmount().takeIf { it > 0 } ?: suggested
    var note by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(System.currentTimeMillis()) }
    var pickingDate by remember { mutableStateOf(false) }
    if (pickingDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date, selectableDates = PastOrToday)
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    // Keep the current time of day so same-day entries stay in order.
                    state.selectedDateMillis?.let { date = withTimeOfNow(it) }
                    pickingDate = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(state) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(stringResource(R.string.amount), amount, { amount = it }, Modifier.fillMaxWidth(),
                    placeholder = suggested.takeIf { it > 0 }?.toString())
                Field(stringResource(R.string.note), note, { note = it })
                OutlinedButton(onClick = { pickingDate = true }, Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.CalendarMonth, null); Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.date_x, date(date)))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = value > 0, onClick = {
                scope.launch { onSave(value, note.trim(), date); onDismiss() }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Picks a period (or custom dates) for a full statement with opening and running balance. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatementDialog(onDismiss: () -> Unit, onShare: (Long, Long) -> Unit) {
    var period by remember { mutableStateOf<Period?>(Period.MONTH) }
    var custom by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var pickingRange by remember { mutableStateOf(false) }
    if (pickingRange) {
        val state = rememberDateRangePickerState(selectableDates = PastOrToday)
        DatePickerDialog(
            onDismissRequest = { pickingRange = false },
            confirmButton = {
                TextButton(enabled = state.selectedStartDateMillis != null, onClick = {
                    val start = startOfDay(state.selectedStartDateMillis!!)
                    val end = startOfDay(state.selectedEndDateMillis ?: state.selectedStartDateMillis!!) + 86_400_000L - 1
                    custom = start to end; period = null; pickingRange = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { pickingRange = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DateRangePicker(state, Modifier.weight(1f)) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.statement)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PeriodChips(period) { period = it; custom = null } // no chip selected while custom dates are chosen
                OutlinedButton(onClick = { pickingRange = true }, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Icon(Icons.Default.DateRange, null); Spacer(Modifier.width(6.dp))
                    Text(custom?.let { stringResource(R.string.period_x, date(it.first), date(it.second)) } ?: stringResource(R.string.custom_range))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val (from, to) = custom ?: period!!.range()
                onShare(from, to); onDismiss()
            }) { Text(stringResource(R.string.share_pdf)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Builds the statement PDF. Either a period ([from]..[to]) with opening, running and closing
 * balance, or just the [picked] rows with their total.
 */
private suspend fun statementPdf(
    context: android.content.Context, app: com.example.mobilepos.App, p: Party, all: List<LedgerRow>,
    from: Long?, to: Long?, picked: List<LedgerRow>?,
): android.net.Uri {
    val dao = app.dao
    val prefs = app.prefs
    val isCustomer = p.type == PartyType.CUSTOMER
    fun str(id: Int, vararg args: Any) = context.getString(id, *args)
    val gave = str(if (isCustomer) R.string.udhaar_given else R.string.bill_charge)
    val got = str(if (isCustomer) R.string.payment_received else R.string.payment_made)
    val asc = all.sortedWith(compareBy({ it.date }, { it.ref }))
    val rows = picked?.sortedWith(compareBy({ it.date }, { it.ref })) ?: asc.filter { it.date in from!!..to!! }
    val showBalance = picked == null

    val pdf = StatementPdf(
        listOf(str(R.string.col_date), str(R.string.col_details), str(R.string.col_debit), str(R.string.col_credit), str(R.string.col_balance)),
        showBalance,
    )
        .title(prefs.shopName.ifBlank { str(R.string.app_name) })
        .info(listOf(prefs.shopAddress, prefs.shopPhone).filter { it.isNotBlank() }.joinToString(" · "))
        .title(str(R.string.account_statement))
        .info(p.name + if (p.phone.isNotBlank()) " · ${p.phone}" else "")
        // "All time" starts at the first entry, not 1970.
        .info(if (picked != null) str(R.string.selected_entries)
            else str(R.string.period_x, date(maxOf(from!!, asc.firstOrNull()?.date ?: from)), date(minOf(to!!, System.currentTimeMillis()))))
        .info(str(R.string.generated_x, dateTime(System.currentTimeMillis())))

    // Debit = what raises the balance (bill, udhaar given, refund paid out); credit = what lowers it.
    fun debitOf(r: LedgerRow) = maxOf(r.amount, 0) + maxOf(-r.paid, 0)
    fun creditOf(r: LedgerRow) = maxOf(r.paid, 0) + maxOf(-r.amount, 0)
    fun money(v: Long) = if (v == 0L) "" else rs(v)

    var running = if (showBalance) asc.filter { it.date < from!! }.sumOf { it.amount - it.paid } else 0L
    if (showBalance) pdf.line(StatementPdf.Line("", str(R.string.opening_balance), "", "", rs(running), bold = true))
    for (r in rows) {
        val title = when (r.kind) {
            "SALE" -> if (r.amount < 0) str(R.string.sale_return) + " #${r.ref}" else str(R.string.sale_n, r.ref)
            "REPAIR" -> str(R.string.repair_n, r.ref)
            "PURCHASE" -> str(R.string.purchase) + " #${r.ref}"
            else -> if (r.paid < 0) gave else got
        }
        val items = when (r.kind) {
            "SALE" -> dao.saleItems(r.ref).joinToString(", ") { "${it.name} ×${kotlin.math.abs(it.qty)}" }
            "PURCHASE" -> dao.purchaseItemsList(r.ref).joinToString(", ") { "${it.name} ×${it.qty}" }
            "REPAIR" -> dao.repair(r.ref)?.let { "${it.device}: ${it.problem}" }.orEmpty()
            else -> ""
        }
        val details = listOf(title, items, r.note.takeIf { r.kind != "REPAIR" }.orEmpty()).filter { it.isNotBlank() }.joinToString("\n")
        running += r.amount - r.paid
        pdf.line(StatementPdf.Line(date(r.date), details, money(debitOf(r)), money(creditOf(r)), if (showBalance) rs(running) else ""))
    }
    pdf.total(str(R.string.col_debit), rs(rows.sumOf { debitOf(it) }))
    pdf.total(str(R.string.col_credit), rs(rows.sumOf { creditOf(it) }))
    if (showBalance) pdf.total(str(R.string.closing_balance) + " (" + str(if (isCustomer) R.string.customer_owes else R.string.you_owe) + ")", rs(running))
    else pdf.total(str(R.string.net_of_selected), rs(rows.sumOf { it.amount - it.paid }))
    val safeName = p.name.filter { it.isLetterOrDigit() }.ifBlank { "party" }
    return pdf.save(context, "statement-$safeName.pdf")
}

/** Khata entries and statements can't be in the future. */
@OptIn(ExperimentalMaterial3Api::class)
private object PastOrToday : SelectableDates {
    override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= System.currentTimeMillis()
    override fun isSelectableYear(year: Int) = year <= java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
}

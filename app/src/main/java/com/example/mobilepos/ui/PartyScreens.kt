package com.example.mobilepos.ui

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

@Composable
fun PartyLedgerScreen(id: Long, nav: NavController) {
    val app = app()
    val dao = app.dao
    val context = LocalContext.current
    val party by remember { dao.partyFlow(id) }.collectAsStateWithLifecycle(null)
    val ledger by remember { dao.ledger(id) }.collectAsStateWithLifecycle(emptyList())
    var editing by remember { mutableStateOf(false) }
    var paying by remember { mutableStateOf(false) }

    val p = party ?: return
    val isCustomer = p.type == PartyType.CUSTOMER
    val balance = ledger.sumOf { it.amount - it.paid }
    val reminder = stringResource(R.string.reminder_msg, p.name, rs(balance), app.prefs.shopName.ifBlank { stringResource(R.string.app_name) })

    if (editing) PartyDialog(p, onDismiss = { editing = false })
    if (paying) PaymentDialog(isCustomer, balance, onDismiss = { paying = false }) { amount, note ->
        dao.insertPayment(Payment(partyId = id, amount = amount, note = note))
    }

    Screen(
        p.name, onBack = { nav.popBackStack() },
        actions = { IconButton(onClick = { editing = true }) { Icon(Icons.Default.Edit, stringResource(R.string.edit)) } },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (p.phone.isNotBlank()) Text(p.phone)
                if (p.note.isNotBlank()) Text(p.note, style = MaterialTheme.typography.bodySmall)
                StatCard(
                    stringResource(if (isCustomer) R.string.customer_owes else R.string.you_owe),
                    rs(balance), Modifier.fillMaxWidth(), color = if (balance > 0) Negative else MaterialTheme.colorScheme.primary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { paying = true }, Modifier.weight(1f)) {
                        Text(stringResource(if (isCustomer) R.string.receive_payment else R.string.pay_supplier))
                    }
                    if (isCustomer && p.phone.isNotBlank() && balance > 0) OutlinedButton(onClick = { whatsApp(context, p.phone, reminder) }, Modifier.weight(1f)) {
                        Text(stringResource(R.string.whatsapp_reminder))
                    }
                }
            }
            HorizontalDivider()
            if (ledger.isEmpty()) Empty(stringResource(R.string.nothing_here))
            LazyColumn {
                items(ledger, key = { it.kind + it.ref }) { row ->
                    val label = when (row.kind) {
                        "SALE" -> if (row.amount < 0) stringResource(R.string.sale_return) + " #${row.ref}" else stringResource(R.string.sale_n, row.ref)
                        "REPAIR" -> stringResource(R.string.repair_n, row.ref)
                        "PURCHASE" -> stringResource(R.string.purchase) + " #${row.ref}"
                        else -> stringResource(R.string.payment)
                    }
                    ListItem(
                        headlineContent = { Text(label) },
                        supportingContent = {
                            Text(dateTime(row.date) + (if (row.amount != 0L) " · " + stringResource(R.string.bill_x_paid_y, rs(row.amount), rs(row.paid)) else "") +
                                (if (row.note.isNotBlank()) " · " + row.note else ""))
                        },
                        trailingContent = {
                            val effect = row.amount - row.paid
                            Text(if (effect > 0) "+" + rs(effect) else rs(effect), fontWeight = FontWeight.Bold,
                                color = if (effect > 0) Negative else MaterialTheme.colorScheme.primary)
                        },
                        modifier = Modifier.clickable {
                            when (row.kind) {
                                "SALE" -> nav.navigate("sale/${row.ref}")
                                "REPAIR" -> nav.navigate("repair/${row.ref}")
                            }
                        },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun PaymentDialog(isCustomer: Boolean, balance: Long, onDismiss: () -> Unit, onSave: suspend (Long, String) -> Unit) {
    val scope = rememberCoroutineScope()
    var amount by remember { mutableStateOf(if (balance > 0) balance.toString() else "") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (isCustomer) R.string.receive_payment else R.string.pay_supplier)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(stringResource(R.string.amount), amount, { amount = it }, Modifier.fillMaxWidth())
                Field(stringResource(R.string.note), note, { note = it })
            }
        },
        confirmButton = {
            TextButton(enabled = amount.toAmount() > 0, onClick = {
                scope.launch { onSave(amount.toAmount(), note.trim()); onDismiss() }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

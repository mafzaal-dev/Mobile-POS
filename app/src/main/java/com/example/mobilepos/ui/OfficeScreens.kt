package com.example.mobilepos.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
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
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mobilepos.R
import com.example.mobilepos.data.Expense
import com.example.mobilepos.util.Backup
import com.example.mobilepos.util.Period
import com.example.mobilepos.util.PhoneModels
import com.example.mobilepos.util.dateTime
import com.example.mobilepos.util.range
import com.example.mobilepos.util.rs
import com.example.mobilepos.util.toAmount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ExpenseScreen(onBack: () -> Unit) {
    val dao = app().dao
    var period by rememberSaveable { mutableStateOf(Period.MONTH) }
    var editing by remember { mutableStateOf<Expense?>(null) }
    val list by remember(period) { period.range().let { (f, t) -> dao.expenses(f, t) } }.collectAsStateWithLifecycle(emptyList())

    editing?.let { ExpenseDialog(it) { editing = null } }

    Screen(
        stringResource(R.string.expenses), onBack = onBack,
        fab = {
            Fab(stringResource(R.string.add_expense), onClick = { editing = Expense(category = "", amount = 0) })
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            PeriodChips(period) { period = it }
            Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp)) {
                Text(stringResource(R.string.total), Modifier.weight(1f))
                Text(rs(list.sumOf { it.amount }), fontWeight = FontWeight.Bold)
            }
            if (list.isEmpty()) Empty(stringResource(R.string.nothing_here))
            LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                items(list, key = { it.id }) { e ->
                    ListItem(
                        headlineContent = { Text(e.category) },
                        supportingContent = { Text(dateTime(e.date) + if (e.note.isNotBlank()) " · ${e.note}" else "") },
                        trailingContent = { Text(rs(e.amount), fontWeight = FontWeight.Bold) },
                        modifier = Modifier.clickable { editing = e },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun ExpenseDialog(e: Expense, onDismiss: () -> Unit) {
    val dao = app().dao
    val scope = rememberCoroutineScope()
    val used by remember { dao.expenseCategories() }.collectAsStateWithLifecycle(emptyList())
    val presets = listOf(stringResource(R.string.exp_rent), stringResource(R.string.exp_electricity), stringResource(R.string.exp_salary),
        stringResource(R.string.exp_tea_food), stringResource(R.string.exp_transport))
    var category by remember { mutableStateOf(e.category) }
    var amount by remember { mutableStateOf(if (e.amount > 0) e.amount.toString() else "") }
    var note by remember { mutableStateOf(e.note) }
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) ConfirmDialog(stringResource(R.string.confirm_delete), { scope.launch { dao.deleteExpense(e); onDismiss() } }, { confirmDelete = false })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (e.id == 0L) R.string.add_expense else R.string.edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(stringResource(R.string.category), category, { category = it })
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items((used + presets).distinct()) { c -> SuggestionChip({ category = c }, { Text(c) }) }
                }
                NumberField(stringResource(R.string.amount), amount, { amount = it }, Modifier.fillMaxWidth())
                Field(stringResource(R.string.note), note, { note = it })
                if (e.id != 0L) TextButton(onClick = { confirmDelete = true }) { Text(stringResource(R.string.remove), color = Negative) }
            }
        },
        confirmButton = {
            TextButton(enabled = category.isNotBlank() && amount.toAmount() > 0, onClick = {
                scope.launch { dao.saveExpense(e.copy(category = category.trim(), amount = amount.toAmount(), note = note.trim())); onDismiss() }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ReportScreen(onBack: () -> Unit) {
    val dao = app().dao
    var period by rememberSaveable { mutableStateOf(Period.MONTH) }
    val (from, to) = remember(period) { period.range() }
    val sales by remember(period) { dao.salesTotal(from, to) }.collectAsStateWithLifecycle(0L)
    val salesProfit by remember(period) { dao.salesProfit(from, to) }.collectAsStateWithLifecycle(0L)
    val repairIncome by remember(period) { dao.repairIncome(from, to) }.collectAsStateWithLifecycle(0L)
    val repairCost by remember(period) { dao.repairPartsCost(from, to) }.collectAsStateWithLifecycle(0L)
    val expenses by remember(period) { dao.expenseTotal(from, to) }.collectAsStateWithLifecycle(0L)
    val top by remember(period) { dao.topProducts(from, to) }.collectAsStateWithLifecycle(emptyList())
    val stockCost by remember { dao.stockValueCost() }.collectAsStateWithLifecycle(0L)
    val stockSale by remember { dao.stockValueSale() }.collectAsStateWithLifecycle(0L)
    val low by remember { dao.products("", -1, null, true) }.collectAsStateWithLifecycle(emptyList())
    val net = salesProfit + repairIncome - repairCost - expenses

    Screen(stringResource(R.string.reports), onBack = onBack) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            PeriodChips(period) { period = it }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TotalRow(stringResource(R.string.sales), sales)
                TotalRow(stringResource(R.string.profit_on_sales), salesProfit)
                TotalRow(stringResource(R.string.repair_income), repairIncome)
                TotalRow(stringResource(R.string.repair_parts_cost), -repairCost)
                TotalRow(stringResource(R.string.expenses), -expenses)
                HorizontalDivider()
                TotalRow(stringResource(R.string.net_profit), net, bold = true, color = if (net < 0) Negative else MaterialTheme.colorScheme.primary)

                Text(stringResource(R.string.top_products), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
                if (top.isEmpty()) Text(stringResource(R.string.nothing_here), color = MaterialTheme.colorScheme.onSurfaceVariant)
                top.forEach { t ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(t.name, Modifier.weight(1f)); Text("×${t.qty}   "); Text(rs(t.amount))
                    }
                }

                Text(stringResource(R.string.stock_value), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
                TotalRow(stringResource(R.string.at_cost_price), stockCost)
                TotalRow(stringResource(R.string.at_sale_price), stockSale)

                Text(stringResource(R.string.low_stock) + " (${low.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
                low.forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(p.title + if (p.shelf.isNotBlank()) "  📍${p.shelf}" else "", Modifier.weight(1f))
                        Text(stringResource(R.string.qty_n, p.qty), color = Negative)
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val app = app()
    val prefs = app.prefs
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var shopName by rememberSaveable { mutableStateOf(prefs.shopName) }
    var shopPhone by rememberSaveable { mutableStateOf(prefs.shopPhone) }
    var shopAddress by rememberSaveable { mutableStateOf(prefs.shopAddress) }
    var footer by rememberSaveable { mutableStateOf(prefs.receiptFooter) }
    var lastBackup by remember { mutableStateOf(prefs.lastBackup) }
    var changingPin by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf<android.net.Uri?>(null) }
    val saved = stringResource(R.string.saved)
    val backupDone = stringResource(R.string.backup_done)
    val failed = stringResource(R.string.something_failed)
    val notBackup = stringResource(R.string.not_a_backup)
    val models = app.phoneModels
    var modelsVersion by remember { mutableStateOf(models.version) }
    var modelsSyncedAt by remember { mutableStateOf(prefs.modelsSyncedAt) }
    var syncing by remember { mutableStateOf(false) }
    val syncMsgs = mapOf(
        PhoneModels.SyncResult.UPDATED to stringResource(R.string.models_updated),
        PhoneModels.SyncResult.UP_TO_DATE to stringResource(R.string.models_up_to_date),
        PhoneModels.SyncResult.FAILED to stringResource(R.string.models_sync_failed),
    )

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val ok = runCatching { withContext(Dispatchers.IO) { Backup.export(context, uri) } }.isSuccess
            lastBackup = prefs.lastBackup
            snackbar.showSnackbar(if (ok) backupDone else failed)
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> confirmRestore = uri }

    confirmRestore?.let { uri ->
        ConfirmDialog(stringResource(R.string.confirm_restore), onConfirm = {
            scope.launch {
                val ok = runCatching { withContext(Dispatchers.IO) { Backup.restore(context, uri) } }.getOrDefault(false)
                if (!ok) snackbar.showSnackbar(notBackup)
            }
        }, onDismiss = { confirmRestore = null })
    }
    if (changingPin) PinDialog(onDismiss = { changingPin = false }) { pin -> prefs.setPin(pin); scope.launch { snackbar.showSnackbar(saved) } }

    Screen(stringResource(R.string.settings), onBack = onBack, snackbar = snackbar) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.shop_details), style = MaterialTheme.typography.titleMedium)
            Field(stringResource(R.string.shop_name), shopName, { shopName = it })
            Field(stringResource(R.string.phone), shopPhone, { shopPhone = it })
            Field(stringResource(R.string.address), shopAddress, { shopAddress = it })
            Field(stringResource(R.string.receipt_footer), footer, { footer = it })
            Button(onClick = {
                prefs.shopName = shopName.trim(); prefs.shopPhone = shopPhone.trim()
                prefs.shopAddress = shopAddress.trim(); prefs.receiptFooter = footer.trim()
                scope.launch { snackbar.showSnackbar(saved) }
            }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.save)) }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(stringResource(R.string.language), style = MaterialTheme.typography.titleMedium)
            val current = AppCompatDelegate.getApplicationLocales().toLanguageTags()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!current.startsWith("ur"), { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en")) }, { Text("English") })
                FilterChip(current.startsWith("ur"), { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ur")) }, { Text("اردو") })
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(stringResource(R.string.backup), style = MaterialTheme.typography.titleMedium)
            Text(
                if (lastBackup == 0L) stringResource(R.string.never_backed_up) else stringResource(R.string.last_backup_x, dateTime(lastBackup)),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(stringResource(R.string.backup_hint), style = MaterialTheme.typography.bodySmall)
            Button(onClick = {
                val stamp = java.text.SimpleDateFormat("yyyy-MM-dd_HHmm", java.util.Locale.US).format(java.util.Date())
                exportLauncher.launch("mobilepos-backup-$stamp.db")
            }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.backup_now)) }
            OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.restore_backup)) }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(stringResource(R.string.phone_models), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.phone_models_info, models.brands.values.sumOf { it.size }, models.brands.size, modelsVersion))
            Text(
                if (modelsSyncedAt == 0L) stringResource(R.string.models_never_checked) else stringResource(R.string.models_last_checked, dateTime(modelsSyncedAt)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(enabled = !syncing, onClick = {
                syncing = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) { models.sync(prefs) }
                    syncing = false; modelsVersion = models.version; modelsSyncedAt = prefs.modelsSyncedAt
                    snackbar.showSnackbar(syncMsgs.getValue(result))
                }
            }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(if (syncing) R.string.syncing else R.string.sync_models)) }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(stringResource(R.string.security), style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = { changingPin = true }, Modifier.fillMaxWidth()) {
                Text(stringResource(if (prefs.hasPin) R.string.change_pin else R.string.set_pin_title))
            }
            if (prefs.hasPin) TextButton(onClick = { prefs.setPin(null); scope.launch { snackbar.showSnackbar(saved) } }) {
                Text(stringResource(R.string.remove_pin), color = Negative)
            }
        }
    }
}

@Composable
private fun PinDialog(onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.change_pin)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(stringResource(R.string.pin), pin, { pin = it.take(8) }, Modifier.fillMaxWidth())
                NumberField(stringResource(R.string.confirm_pin), confirm, { confirm = it.take(8) }, Modifier.fillMaxWidth())
                if (pin.isNotEmpty() && pin.length < 4) Text(stringResource(R.string.pin_too_short), color = Negative)
            }
        },
        confirmButton = {
            TextButton(enabled = pin.length >= 4 && pin == confirm, onClick = { onDone(pin); onDismiss() }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

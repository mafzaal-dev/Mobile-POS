package com.example.mobilepos.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.example.mobilepos.R
import com.example.mobilepos.data.PartyType
import com.example.mobilepos.util.Period
import com.example.mobilepos.util.codeId
import com.example.mobilepos.util.range
import com.example.mobilepos.util.rs

@Composable
fun LockScreen(onUnlocked: () -> Unit) {
    val prefs = app().prefs
    val setup = !prefs.hasPin
    var pin by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    var wait by remember { mutableStateOf(prefs.pinWaitMillis()) }
    LaunchedEffect(wait > 0) {
        while (wait > 0) { kotlinx.coroutines.delay(1000); wait = prefs.pinWaitMillis() }
    }

    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AppLogo(96.dp)
        Spacer(Modifier.height(8.dp))
        Text(app().prefs.shopName.ifBlank { stringResource(R.string.app_name) }, style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(if (setup) R.string.set_pin_title else R.string.enter_pin), style = MaterialTheme.typography.titleLarge)
        if (setup) Text(stringResource(R.string.set_pin_hint), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        PinField(stringResource(R.string.pin), pin) { pin = it; error = null }
        if (setup) PinField(stringResource(R.string.confirm_pin), confirm) { confirm = it; error = null }
        error?.let { Text(stringResource(it), color = Negative) }
        if (wait > 0) Text(stringResource(R.string.pin_wait, (wait + 999) / 1000), color = Negative)
        Spacer(Modifier.height(16.dp))
        Button(enabled = setup || wait == 0L, onClick = {
            if (setup) {
                when {
                    pin.length < 4 -> error = R.string.pin_too_short
                    pin != confirm -> error = R.string.pin_mismatch
                    else -> { prefs.setPin(pin); prefs.pinAsked = true; onUnlocked() }
                }
            } else if (prefs.checkPin(pin)) onUnlocked() else {
                wait = prefs.pinWaitMillis()
                error = if (wait > 0) null else R.string.wrong_pin
                pin = ""
            }
        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(if (setup) R.string.save else R.string.unlock)) }
        if (setup) TextButton(onClick = { prefs.pinAsked = true; onUnlocked() }) { Text(stringResource(R.string.skip_no_pin)) }
    }
}

@Composable
fun PinField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() }.take(8)) },
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun HomeScreen(nav: NavController) {
    val app = app()
    val dao = app.dao
    val (from, to) = remember { Period.TODAY.range() }
    val sales by remember { dao.salesTotal(from, to) }.collectAsStateWithLifecycle(0L)
    val salesProfit by remember { dao.salesProfit(from, to) }.collectAsStateWithLifecycle(0L)
    val repairIncome by remember { dao.repairIncome(from, to) }.collectAsStateWithLifecycle(0L)
    val repairCost by remember { dao.repairPartsCost(from, to) }.collectAsStateWithLifecycle(0L)
    val expenses by remember { dao.expenseTotal(from, to) }.collectAsStateWithLifecycle(0L)
    val receivable by remember { dao.outstanding(PartyType.CUSTOMER) }.collectAsStateWithLifecycle(0L)
    val payable by remember { dao.outstanding(PartyType.SUPPLIER) }.collectAsStateWithLifecycle(0L)
    val low by remember { dao.lowStockCount() }.collectAsStateWithLifecycle(0)
    val openRepairs by remember { dao.openRepairCount() }.collectAsStateWithLifecycle(0)
    var scanning by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf<String?>(null) }

    val daysSinceBackup = remember {
        val last = app.prefs.lastBackup
        if (last == 0L) -1 else ((System.currentTimeMillis() - last) / 86_400_000L).toInt()
    }

    if (scanning) BarcodeScanner(onResult = { scanning = false; scanned = it }, onDismiss = { scanning = false })
    // Home "Scan" = find an item (and its shelf) fast; unknown barcode opens "new product" prefilled.
    scanned?.let { code ->
        LaunchedEffect(code) {
            val p = dao.productByBarcode(code) ?: codeId(code).takeIf { it > 0 }?.let { dao.product(it) }
            scanned = null
            nav.navigate(if (p != null) "product/${p.id}" else "product/0?barcode=${android.net.Uri.encode(code)}")
        }
    }

    val title = app.prefs.shopName.ifBlank { stringResource(R.string.app_name) }
    Screen(title) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (daysSinceBackup == -1 || daysSinceBackup >= 7) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), onClick = { nav.navigate("settings") }) {
                    Text(
                        if (daysSinceBackup == -1) stringResource(R.string.never_backed_up) else stringResource(R.string.backup_days_ago, daysSinceBackup),
                        Modifier.padding(12.dp),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { nav.navigateTab("sell") }, Modifier.weight(1f)) {
                    Icon(Icons.Default.PointOfSale, null); Spacer(Modifier.padding(4.dp)); Text(stringResource(R.string.new_sale))
                }
                FilledTonalButton(onClick = { nav.navigate("repair/0") }, Modifier.weight(1f)) {
                    Icon(Icons.Default.Build, null); Spacer(Modifier.padding(4.dp)); Text(stringResource(R.string.new_repair))
                }
            }
            FilledTonalButton(onClick = { scanning = true }, Modifier.fillMaxWidth()) {
                Icon(Icons.Default.QrCodeScanner, null); Spacer(Modifier.padding(4.dp)); Text(stringResource(R.string.scan_find_item))
            }

            Text(stringResource(R.string.today), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard(stringResource(R.string.sales), rs(sales), Modifier.weight(1f)) { nav.navigate("sales") }
                StatCard(stringResource(R.string.profit), rs(salesProfit + repairIncome - repairCost - expenses), Modifier.weight(1f)) { nav.navigate("reports") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard(stringResource(R.string.repair_income), rs(repairIncome), Modifier.weight(1f)) { nav.navigateTab("repairs") }
                StatCard(stringResource(R.string.expenses), rs(expenses), Modifier.weight(1f)) { nav.navigate("expenses") }
            }
            Text(stringResource(R.string.shop_status), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard(stringResource(R.string.udhaar_to_collect), rs(receivable), Modifier.weight(1f)) { nav.navigate("customers") }
                StatCard(stringResource(R.string.to_pay_suppliers), rs(payable), Modifier.weight(1f)) { nav.navigate("suppliers") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard(stringResource(R.string.low_stock), low.toString(), Modifier.weight(1f), color = if (low > 0) Negative else Color.Unspecified) {
                    nav.navigateTab("products?low=true", restore = false)
                }
                StatCard(stringResource(R.string.open_repairs), openRepairs.toString(), Modifier.weight(1f)) { nav.navigateTab("repairs") }
            }
        }
    }
}

/** The launcher logo (same drawables), drawn as a rounded tile. */
@Composable
fun AppLogo(size: androidx.compose.ui.unit.Dp) {
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground),
        contentDescription = stringResource(R.string.app_name),
        modifier = Modifier.size(size)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(size * 0.24f))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF19B587), Color(0xFF0A5A46))))
            // The art is drawn for a 108dp adaptive-icon canvas; enlarge it to fill the tile.
            .graphicsLayer(scaleX = 1.6f, scaleY = 1.6f),
    )
}

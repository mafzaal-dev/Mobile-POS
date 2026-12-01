package com.example.mobilepos.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mobilepos.App
import com.example.mobilepos.R
import com.example.mobilepos.data.Party
import com.example.mobilepos.data.Product
import com.example.mobilepos.data.searchProducts
import com.example.mobilepos.util.Period
import com.example.mobilepos.util.codeId
import com.example.mobilepos.util.rs
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

@Composable
fun app(): App = LocalContext.current.applicationContext as App

private val Green = Color(0xFF0F7B5F)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    // One green family for buttons, chips and FABs (the defaults are Material purple).
    val colors = if (isSystemInDarkTheme()) darkColorScheme(
        primary = Color(0xFF6FD8B4), onPrimary = Color(0xFF00382A),
        primaryContainer = Color(0xFF00513D), onPrimaryContainer = Color(0xFF8CF5CF),
        secondary = Color(0xFFB1CCC0), secondaryContainer = Color(0xFF334B42), onSecondaryContainer = Color(0xFFCDE9DC),
        tertiaryContainer = Color(0xFF334B42), onTertiaryContainer = Color(0xFFCDE9DC),
    ) else lightColorScheme(
        primary = Green, primaryContainer = Color(0xFFA6F2D2), onPrimaryContainer = Color(0xFF002117),
        secondary = Color(0xFF4B635A), secondaryContainer = Color(0xFFCDE9DC), onSecondaryContainer = Color(0xFF072019),
        tertiaryContainer = Color(0xFFCDE9DC), onTertiaryContainer = Color(0xFF072019),
    )
    MaterialTheme(colorScheme = colors, content = content)
}

/** Red for money owed / low stock; the theme's error colour keeps contrast readable in dark mode. */
val Negative: Color @Composable get() = MaterialTheme.colorScheme.error

/** Screen frame with a title, optional back arrow, actions and FAB. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Screen(
    title: String,
    onBack: (() -> Unit)? = null,
    snackbar: SnackbarHostState? = null,
    actions: @Composable () -> Unit = {},
    fab: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        // Edge-to-edge means the window no longer resizes for the keyboard: pad for it here
        // so checkout fields and forms stay visible while typing.
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
                actions = { actions() },
            )
        },
        floatingActionButton = fab,
        snackbarHost = { snackbar?.let { SnackbarHost(it) } },
        content = content,
    )
}

/** Extended FAB whose label is exposed to TalkBack (the stock one's text was not). */
@Composable
fun Fab(label: String, onClick: () -> Unit) {
    androidx.compose.material3.ExtendedFloatingActionButton(
        onClick = onClick,
        icon = { Icon(Icons.Default.Add, null) },
        text = { Text(label) },
        modifier = Modifier.semantics { contentDescription = label },
    )
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, onScan: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text(stringResource(R.string.search)) },
        leadingIcon = { Icon(Icons.Default.Search, null) },
        trailingIcon = {
            Row {
                if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Default.Clear, stringResource(R.string.clear)) }
                if (onScan != null) IconButton(onClick = onScan) { Icon(Icons.Default.QrCodeScanner, stringResource(R.string.scan)) }
            }
        },
    )
}

/** Numeric text field. Keeps the raw text so the user can clear it while typing. */
@Composable
fun NumberField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String? = null) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() }.take(10)) },
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier.fillMaxWidth(), keyboard: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard), modifier = modifier,
    )
}

@Composable
fun Empty(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun TotalRow(label: String, amount: Long, bold: Boolean = false, color: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontWeight = if (bold) FontWeight.Bold else null)
        Text(rs(amount), fontWeight = if (bold) FontWeight.Bold else null, color = color)
    }
}

@Composable
fun StatCard(label: String, value: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, onClick: (() -> Unit)? = null) {
    Card(modifier.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)) {
        Column(Modifier.padding(14.dp).heightIn(min = 48.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = color)
        }
    }
}

@Composable
fun PeriodChips(selected: Period?, onSelect: (Period) -> Unit) {
    val labels = mapOf(
        Period.TODAY to R.string.today, Period.WEEK to R.string.last_7_days, Period.MONTH to R.string.this_month,
        Period.LAST_MONTH to R.string.last_month, Period.ALL to R.string.all_time,
    )
    // Wraps instead of scrolling so every period is visible at once.
    androidx.compose.foundation.layout.FlowRow(
        Modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Period.entries.forEach { p ->
            FilterChip(selected = p == selected, onClick = { onSelect(p) }, label = { Text(stringResource(labels.getValue(p))) })
        }
    }
}

@Composable
fun ConfirmDialog(text: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(stringResource(R.string.yes)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Search-or-scan product chooser used by Sell, Purchase and Repairs. */
@Composable
fun ProductPickerDialog(onPick: (Product) -> Unit, onDismiss: () -> Unit, partsFirst: Boolean = false) {
    val dao = app().dao
    var q by rememberSaveable { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    val list by remember(q) { dao.searchProducts(q) }.collectAsStateWithLifecycle(emptyList())
    val sorted = if (partsFirst) list.sortedByDescending { it.isPart } else list

    if (scanning) {
        BarcodeScanner(onResult = { q = it; scanning = false }, onDismiss = { scanning = false })
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.choose_product)) },
        text = {
            Column {
                SearchField(q, { q = it }, onScan = { scanning = true })
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(sorted, key = { it.id }) { p ->
                        ListItem(
                            headlineContent = { Text(p.title) },
                            supportingContent = { Text("${rs(p.salePrice)} · ${stringResource(R.string.in_stock_n, p.qty)}" + if (p.shelf.isNotBlank()) " · ${p.shelf}" else "") },
                            modifier = Modifier.clickable { onPick(p) },
                        )
                        HorizontalDivider()
                    }
                }
                if (sorted.isEmpty()) Text(stringResource(R.string.no_products), Modifier.padding(8.dp))
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

/** Choose (or quickly add) a customer/supplier. */
@Composable
fun PartyPickerDialog(type: String, onPick: (Party) -> Unit, onDismiss: () -> Unit) {
    val dao = app().dao
    val scope = rememberCoroutineScope()
    var q by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    val list by remember(q) { dao.parties(type, q.trim()) }.collectAsStateWithLifecycle(emptyList())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (type == "C") R.string.choose_customer else R.string.choose_supplier)) },
        text = {
            Column {
                SearchField(q, { q = it })
                LazyColumn(Modifier.heightIn(max = 300.dp)) {
                    items(list, key = { it.party.id }) { pb ->
                        ListItem(
                            headlineContent = { Text(pb.party.name) },
                            supportingContent = { Text(pb.party.phone) },
                            trailingContent = { if (pb.balance != 0L) Text(rs(pb.balance)) },
                            modifier = Modifier.clickable { onPick(pb.party) },
                        )
                    }
                }
                if (q.isNotBlank() && list.none { it.party.name.equals(q.trim(), true) }) {
                    Spacer(Modifier.padding(4.dp))
                    Field(stringResource(R.string.phone), phone, { phone = it }, keyboard = KeyboardType.Phone)
                    TextButton(onClick = {
                        scope.launch {
                            val p = Party(type = type, name = q.trim(), phone = phone.trim())
                            onPick(p.copy(id = dao.saveParty(p)))
                        }
                    }) {
                        Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.add_new_x, q.trim()))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

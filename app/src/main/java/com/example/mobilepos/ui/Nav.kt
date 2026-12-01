package com.example.mobilepos.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Wallet
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.mobilepos.R
import com.example.mobilepos.data.PartyType

private data class Tab(val route: String, val label: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", R.string.home, Icons.Default.Home),
    Tab("products", R.string.products, Icons.Default.Inventory2),
    Tab("sell", R.string.sell, Icons.Default.PointOfSale),
    Tab("repairs", R.string.repairs, Icons.Default.Build),
    Tab("more", R.string.more, Icons.Default.Menu),
)

@Composable
fun AppRoot() {
    val app = app()
    val prefs = app.prefs
    // Locked on every process start when a PIN is set; first launch offers to set one.
    var unlocked by remember { mutableStateOf(app.unlocked || (!prefs.hasPin && prefs.pinAsked)) }
    if (!unlocked) {
        LockScreen(onUnlocked = { app.unlocked = true; unlocked = true })
        return
    }

    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route?.substringBefore("?")
    // Leaving a form with the keyboard open used to hand focus to the next screen's search box.
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(entry) { focus.clearFocus(); keyboard?.hide() }
    Scaffold(
        bottomBar = {
            if (tabs.any { it.route == current }) NavigationBar {
                tabs.forEach { t ->
                    NavigationBarItem(
                        selected = current == t.route,
                        onClick = { nav.navigateTab(t.route) },
                        icon = { Icon(t.icon, null) },
                        label = { Text(stringResource(t.label)) },
                    )
                }
            }
        },
    ) { pad ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(bottom = pad.calculateBottomPadding())
                .consumeWindowInsets(PaddingValues(bottom = pad.calculateBottomPadding()))) {
            val back: () -> Unit = { nav.popBackStack() }
            composable("home") { HomeScreen(nav) }
            composable("products?low={low}", listOf(navArgument("low") { type = NavType.BoolType; defaultValue = false })) {
                ProductListScreen(nav, it.arguments!!.getBoolean("low"))
            }
            composable(
                "product/{id}?barcode={barcode}",
                listOf(navArgument("id") { type = NavType.LongType }, navArgument("barcode") { type = NavType.StringType; defaultValue = "" }),
            ) { ProductEditScreen(it.arguments!!.getLong("id"), it.arguments!!.getString("barcode").orEmpty(), back) }
            composable("sell") { SellScreen(nav) }
            composable("sales") { SalesHistoryScreen(nav) }
            composable("sale/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                SaleDetailScreen(it.arguments!!.getLong("id"), nav)
            }
            composable("purchases") { PurchaseListScreen(nav) }
            composable("purchase/new") { PurchaseScreen(back) }
            composable("customers") { PartyListScreen(PartyType.CUSTOMER, nav) }
            composable("suppliers") { PartyListScreen(PartyType.SUPPLIER, nav) }
            composable("party/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                PartyLedgerScreen(it.arguments!!.getLong("id"), nav)
            }
            composable("repairs") { RepairListScreen(nav) }
            composable("repair/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                RepairScreen(it.arguments!!.getLong("id"), nav)
            }
            composable("expenses") { ExpenseScreen(back) }
            composable("reports") { ReportScreen(back) }
            composable("settings") { SettingsScreen(back) }
            composable("more") { MoreScreen(nav) }
        }
    }
}

/**
 * Bottom-tab navigation: one copy of each tab, state kept when switching.
 * Home is the start destination, so "going home" is just popping back to it (navigating to the
 * start destination with save/restore state is a no-op in Navigation and left users stuck).
 * [restore] = false opens the tab fresh, e.g. Products pre-filtered to low stock.
 */
fun NavController.navigateTab(route: String, restore: Boolean = true) {
    val start = graph.findStartDestination().id
    if (route == "home") { popBackStack(start, inclusive = false); return }
    navigate(route) {
        popUpTo(start) { saveState = restore }
        launchSingleTop = true
        restoreState = restore
    }
}

@Composable
private fun MoreScreen(nav: NavController) {
    val items = listOf(
        Triple("sales", R.string.sales_history, Icons.AutoMirrored.Filled.ReceiptLong),
        Triple("customers", R.string.customers, Icons.Default.People),
        Triple("suppliers", R.string.suppliers, Icons.Default.LocalShipping),
        Triple("purchases", R.string.purchases, Icons.Default.ShoppingCart),
        Triple("expenses", R.string.expenses, Icons.Default.Wallet),
        Triple("reports", R.string.reports, Icons.Default.Assessment),
        Triple("settings", R.string.settings, Icons.Default.Settings),
    )
    Screen(stringResource(R.string.more)) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize()) {
            items(items) { (route, label, icon) ->
                ListItem(
                    headlineContent = { Text(stringResource(label)) },
                    leadingContent = { Icon(icon, null) },
                    modifier = Modifier.clickable { nav.navigate(route) },
                )
                HorizontalDivider()
            }
        }
    }
}

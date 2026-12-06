package com.glowora.app

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

val periods = listOf("Today", "This month", "Last month", "This year", "All time")

fun periodRange(p: String): Pair<Long, Long> {
    val c = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
    val end = Long.MAX_VALUE
    return when (p) {
        "Today" -> c.timeInMillis to end
        "This month" -> { c.set(Calendar.DAY_OF_MONTH, 1); c.timeInMillis to end }
        "Last month" -> { c.set(Calendar.DAY_OF_MONTH, 1); val e = c.timeInMillis; c.add(Calendar.MONTH, -1); c.timeInMillis to e - 1 }
        "This year" -> { c.set(Calendar.DAY_OF_YEAR, 1); c.timeInMillis to end }
        else -> 0L to end
    }
}

fun allowedTabs(role: String): List<String> = when (role) {
    Roles.SUPER -> listOf("Store", "POS", "Products", "Purchases", "Expenses", "Receivables", "Payables", "Reports", "Statements", "Users", "Account")
    Roles.ADMIN -> listOf("Store", "POS", "Products", "Purchases", "Expenses", "Receivables", "Payables", "Reports", "Statements", "Account")
    Roles.ACCOUNTANT -> listOf("Store", "Purchases", "Expenses", "Receivables", "Payables", "Reports", "Statements", "Account")
    Roles.SALES -> listOf("Store", "POS", "Receivables", "Account")
    else -> listOf("Store", "Account")
}

val noPeriod = listOf("Low stock", "Receivables", "Payables")
val noPeriod2 = listOf("Balance Sheet", "Inventory Valuation")

@Composable
fun Chips(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { FilterChip(selected == it, { onSelect(it) }, label = { Text(it) }) }
    }
}

@Composable
fun RowsView(rows: List<Pair<String, String>>, modifier: Modifier) {
    LazyColumn(modifier) {
        items(rows) { r ->
            val bold = r.first.startsWith("*")
            val w = if (bold) FontWeight.Bold else FontWeight.Normal
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Text(r.first.removePrefix("*"), Modifier.weight(1f), fontWeight = w)
                Text(r.second, fontWeight = w)
            }
        }
    }
}

@Composable
fun ShareButton(title: String, rows: List<Pair<String, String>>) {
    val ctx = LocalContext.current
    OutlinedButton({
        val text = title + "\n\n" + rows.joinToString("\n") { it.first.removePrefix("*") + if (it.second.isEmpty()) "" else ": " + it.second }
        val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
        ctx.startActivity(Intent.createChooser(i, "Share"))
    }, Modifier.fillMaxWidth()) { Text("Share / print") }
}

@Composable
fun Root(db: Db) {
    var user by remember { mutableStateOf<User?>(null) }
    val u = user
    if (u == null) LoginScreen(db) { user = it } else App(db, u) { user = null }
}

@Composable
fun LoginScreen(db: Db, onLogin: (User) -> Unit) {
    var name by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        Header("Sign in")
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Username") }, singleLine = true)
            OutlinedTextField(pw, { pw = it }, Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            err?.let { Text(it, color = Color.Red) }
            Button({
                val u = db.login(name.trim(), pw)
                if (u == null) err = "Wrong username or password" else onLogin(u)
            }, Modifier.fillMaxWidth()) { Text("Sign in") }
        }
    }
}

@Composable
fun App(db: Db, u: User, logout: () -> Unit) {
    val tabs = allowedTabs(u.role)
    var tab by remember { mutableStateOf("Store") }
    var ver by remember { mutableIntStateOf(0) }
    val cart = remember { mutableStateListOf<CartLine>() }
    val canSell = u.role == Roles.SUPER || u.role == Roles.ADMIN || u.role == Roles.SALES
    Scaffold(topBar = {
        Column {
            Header("${u.fullName} - ${u.role}")
            ScrollableTabRow(selectedTabIndex = tabs.indexOf(tab).coerceAtLeast(0)) {
                tabs.forEach { Tab(selected = tab == it, onClick = { tab = it }, text = { Text(it) }) }
            }
        }
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                "Store" -> StoreScreen(db, ver, cart, canSell) { tab = "POS" }
                "POS" -> PosScreen(db, ver, cart, u.username) { ver++ }
                "Products" -> ProductsScreen(db, ver) { ver++ }
                "Expenses" -> ExpensesScreen(db, ver, u) { ver++ }
                "Purchases" -> PurchasesScreen(db, ver, u) { ver++ }
                "Receivables" -> PartyScreen(true, db, ver, u) { ver++ }
                "Payables" -> PartyScreen(false, db, ver, u) { ver++ }
                "Reports" -> ReportsScreen(db, ver)
                "Statements" -> StatementsScreen(db, ver)
                "Users" -> UsersScreen(db, ver, u) { ver++ }
                else -> AccountScreen(db, u, logout)
            }
        }
    }
}

@Composable
fun ReportsScreen(db: Db, ver: Int) {
    val kinds = listOf("Daily sales", "Top products", "By payment", "By cashier", "Expenses", "Receivables", "Payables", "Low stock")
    var kind by remember { mutableStateOf(kinds[0]) }
    var period by remember { mutableStateOf("This month") }
    val rows = remember(kind, period, ver) { val r = periodRange(period); db.report(kind, r.first, r.second) }
    Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Chips(kinds, kind) { kind = it }
        if (kind !in noPeriod) Chips(periods, period) { period = it }
        if (rows.isEmpty()) Text("No data for this selection.")
        RowsView(rows, Modifier.weight(1f))
        ShareButton("Glowora - $kind" + if (kind !in noPeriod) " ($period)" else "", rows)
    }
}

@Composable
fun StatementsScreen(db: Db, ver: Int) {
    val kinds = listOf("Income Statement", "Cash Flow", "Balance Sheet", "Inventory Valuation")
    var kind by remember { mutableStateOf(kinds[0]) }
    var period by remember { mutableStateOf("This month") }
    val rows = remember(kind, period, ver) { val r = periodRange(period); db.statement(kind, r.first, r.second) }
    Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Chips(kinds, kind) { kind = it }
        if (kind !in noPeriod2) Chips(periods, period) { period = it }
        RowsView(rows, Modifier.weight(1f))
        ShareButton("Glowora - $kind" + if (kind !in noPeriod2) " ($period)" else " (today)", rows)
    }
}

@Composable
fun ExpensesScreen(db: Db, ver: Int, u: User, changed: () -> Unit) {
    val cats = listOf("Rent", "Salaries", "Transport", "Utilities", "Marketing", "Supplies", "Other")
    var cat by remember { mutableStateOf(cats[0]) }
    var desc by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    val list = remember(ver) { db.expenses() }
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
    LazyColumn(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("New expense", fontWeight = FontWeight.Bold)
                Chips(cats, cat) { cat = it }
                OutlinedTextField(desc, { desc = it }, Modifier.fillMaxWidth(), label = { Text("Description") }, singleLine = true)
                OutlinedTextField(amount, { amount = it }, Modifier.fillMaxWidth(), label = { Text("Amount (ETB)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(date, { date = it }, Modifier.fillMaxWidth(), label = { Text("Date yyyy-mm-dd (empty = today)") }, singleLine = true)
                err?.let { Text(it, color = Color.Red) }
                Button({
                    val amt = amount.toDoubleOrNull()
                    val time = if (date.isBlank()) System.currentTimeMillis()
                    else try { fmt.apply { isLenient = false }.parse(date.trim())!!.time + 12 * 3600_000L } catch (e: Exception) { -1L }
                    if (amt == null || amt <= 0) err = "Enter a valid amount"
                    else if (time < 0) err = "Date must look like 2026-12-31"
                    else { db.addExpense(time, cat, desc.trim(), amt, u.username); desc = ""; amount = ""; date = ""; err = null; changed() }
                }, Modifier.fillMaxWidth()) { Text("Save expense") }
                Text("Recent expenses", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            }
        }
        items(list) { e ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Row(Modifier.padding(10.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${e.category} - ${money(e.amount)}", fontWeight = FontWeight.SemiBold)
                        Text("${fmt.format(Date(e.time))}  ${e.description}  (${e.by})", fontSize = 12.sp)
                    }
                    TextButton({ db.deleteExpense(e.id); changed() }) { Text("Delete", color = Color.Red) }
                }
            }
        }
    }
}

@Composable
fun UsersScreen(db: Db, ver: Int, me: User, changed: () -> Unit) {
    val list = remember(ver) { db.users() }
    var adding by remember { mutableStateOf(false) }
    var resetFor by remember { mutableStateOf<User?>(null) }
    LazyColumn(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { Button({ adding = true }, Modifier.fillMaxWidth()) { Text("Add user") } }
        items(list) { x ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(10.dp)) {
                    Text("${x.fullName} (${x.username})", fontWeight = FontWeight.SemiBold)
                    Text("${x.role} - ${if (x.active) "Active" else "Disabled"}", fontSize = 12.sp)
                    Row {
                        TextButton({ resetFor = x }) { Text("Reset password") }
                        if (x.id != me.id) TextButton({ db.setActive(x.id, !x.active); changed() }) { Text(if (x.active) "Disable" else "Enable") }
                    }
                }
            }
        }
    }
    if (adding) {
        var un by remember { mutableStateOf("") }; var fn by remember { mutableStateOf("") }
        var pw by remember { mutableStateOf("") }; var role by remember { mutableStateOf(Roles.SALES) }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { adding = false }, title = { Text("New user") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(fn, { fn = it }, label = { Text("Full name") }, singleLine = true)
                    OutlinedTextField(un, { un = it }, label = { Text("Username") }, singleLine = true)
                    OutlinedTextField(pw, { pw = it }, label = { Text("Password (min 6)") }, singleLine = true)
                    Chips(Roles.all, role) { role = it }
                    err?.let { Text(it, color = Color.Red) }
                }
            },
            confirmButton = {
                TextButton({
                    if (un.isBlank() || fn.isBlank() || pw.length < 6) err = "Fill all fields (password 6+ characters)"
                    else if (!db.createUser(un, fn, pw, role)) err = "Username already exists"
                    else { adding = false; changed() }
                }) { Text("Create") }
            },
            dismissButton = { TextButton({ adding = false }) { Text("Cancel") } })
    }
    resetFor?.let { x ->
        var pw by remember(x) { mutableStateOf("") }
        AlertDialog(onDismissRequest = { resetFor = null }, title = { Text("New password for ${x.username}") },
            text = { OutlinedTextField(pw, { pw = it }, label = { Text("New password (min 6)") }, singleLine = true) },
            confirmButton = { TextButton({ if (pw.length >= 6) { db.setPassword(x.id, pw); resetFor = null } }) { Text("Save") } },
            dismissButton = { TextButton({ resetFor = null }) { Text("Cancel") } })
    }
}

@Composable
fun AccountScreen(db: Db, u: User, logout: () -> Unit) {
    val ctx = LocalContext.current
    var oldPw by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var confirmRestore by remember { mutableStateOf(false) }
    var cash by remember { mutableStateOf(db.openingCash().let { if (it == 0.0) "" else it.toString() }) }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) msg = try { ctx.contentResolver.openOutputStream(uri)!!.use { db.backupTo(it) }; "Backup saved." } catch (e: Exception) { "Backup failed: ${e.message}" }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            db.restoreFrom(bytes)
            (ctx as Activity).recreate()
        } catch (e: Exception) { msg = "Restore failed: ${e.message}" }
    }
    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${u.fullName} (${u.username})", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text("Role: ${u.role}")
        Text("Change password", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
        OutlinedTextField(oldPw, { oldPw = it }, Modifier.fillMaxWidth(), label = { Text("Current password") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        OutlinedTextField(newPw, { newPw = it }, Modifier.fillMaxWidth(), label = { Text("New password (min 6)") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        Button({
            msg = if (db.login(u.username, oldPw) == null) "Current password is wrong"
            else if (newPw.length < 6) "New password must be 6+ characters"
            else { db.setPassword(u.id, newPw); oldPw = ""; newPw = ""; "Password changed." }
        }, Modifier.fillMaxWidth()) { Text("Change password") }
        if (u.role == Roles.SUPER || u.role == Roles.ADMIN) {
            Text("Opening cash balance (used in the Balance Sheet)", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                OutlinedTextField(cash, { cash = it }, Modifier.weight(1f), singleLine = true, keyboardOptions = decimal)
                Button({ db.putSetting("opening_cash", (cash.toDoubleOrNull() ?: 0.0).toString()); msg = "Opening cash saved." }) { Text("Save") }
            }
            Text("Data", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ backup.launch("glowora-backup.db") }, Modifier.weight(1f)) { Text("Backup") }
                OutlinedButton({ confirmRestore = true }, Modifier.weight(1f)) { Text("Restore") }
            }
        }
        msg?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        Spacer(Modifier.weight(1f))
        OutlinedButton(logout, Modifier.fillMaxWidth()) { Text("Log out") }
    }
    if (confirmRestore) AlertDialog(onDismissRequest = { confirmRestore = false }, title = { Text("Restore backup?") },
        text = { Text("This replaces ALL current data with the backup file.") },
        confirmButton = { TextButton({ confirmRestore = false; restore.launch(arrayOf("*/*")) }) { Text("Choose file") } },
        dismissButton = { TextButton({ confirmRestore = false }) { Text("Cancel") } })
}

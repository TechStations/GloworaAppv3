package com.glowora.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)

@Composable
fun AddPartyDialog(title: String, onDismiss: () -> Unit, onSave: (String, String, Double) -> Unit) {
    var n by remember { mutableStateOf("") }
    var ph by remember { mutableStateOf("") }
    var op by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(n, { n = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(ph, { ph = it }, label = { Text("Phone (optional)") }, singleLine = true)
                OutlinedTextField(op, { op = it }, label = { Text("Opening balance owed (optional)") }, singleLine = true, keyboardOptions = decimal)
                err?.let { Text(it, color = Color.Red) }
            }
        },
        confirmButton = { TextButton({ if (n.isBlank()) err = "Enter a name" else onSave(n.trim(), ph.trim(), op.toDoubleOrNull() ?: 0.0) }) { Text("Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

/** customer = true: receivables (customers owe us). customer = false: payables (we owe suppliers). */
@Composable
fun PartyScreen(customer: Boolean, db: Db, ver: Int, u: User, changed: () -> Unit) {
    val list = remember(ver) { if (customer) db.customers() else db.suppliers() }
    var adding by remember { mutableStateOf(false) }
    var paying by remember { mutableStateOf<Party?>(null) }
    val total = list.sumOf { it.balance }
    LazyColumn(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(if (customer) "Total receivable (owed to you)" else "Total payable (you owe)")
                    Text(money(total), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        item { Button({ adding = true }, Modifier.fillMaxWidth()) { Text(if (customer) "Add customer" else "Add supplier") } }
        items(list) { p ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontWeight = FontWeight.SemiBold)
                        if (p.phone.isNotEmpty()) Text(p.phone, fontSize = 12.sp)
                        Text("Balance: ${money(p.balance)}")
                    }
                    TextButton({ paying = p }, enabled = p.balance > 0) { Text(if (customer) "Receive" else "Pay") }
                }
            }
        }
    }
    if (adding) AddPartyDialog(if (customer) "New customer" else "New supplier", { adding = false }) { n, ph, op ->
        if (customer) db.addCustomer(n, ph, op) else db.addSupplier(n, ph, op)
        adding = false; changed()
    }
    paying?.let { p ->
        var amount by remember(p) { mutableStateOf(p.balance.toString()) }
        var method by remember(p) { mutableStateOf("Cash") }
        var err by remember(p) { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { paying = null }, title = { Text((if (customer) "Receive from " else "Pay ") + p.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Balance: ${money(p.balance)}")
                    OutlinedTextField(amount, { amount = it }, label = { Text("Amount") }, singleLine = true, keyboardOptions = decimal)
                    Chips(listOf("Cash", "Telebirr", "Bank/Card"), method) { method = it }
                    err?.let { Text(it, color = Color.Red) }
                }
            },
            confirmButton = {
                TextButton({
                    val a = amount.toDoubleOrNull()
                    if (a == null || a <= 0 || a > p.balance + 0.005) err = "Enter an amount up to ${money(p.balance)}"
                    else {
                        if (customer) db.addReceipt(p.id, a, method, u.username) else db.addSupplierPayment(p.id, a, method, u.username)
                        paying = null; changed()
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton({ paying = null }) { Text("Cancel") } })
    }
}

@Composable
fun PurchasesScreen(db: Db, ver: Int, u: User, changed: () -> Unit) {
    var supplier by remember { mutableStateOf<Party?>(null) }
    val lines = remember { mutableStateListOf<PurchaseLine>() }
    var q by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf<Product?>(null) }
    var paid by remember { mutableStateOf("") }
    var addSup by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    var msg by remember { mutableStateOf<String?>(null) }
    val suppliers = remember(ver, tick) { db.suppliers() }
    val results = remember(q, ver) { if (q.isBlank()) emptyList() else db.products(q).take(5) }
    val recent = remember(ver) { db.purchases() }
    val total = lines.sumOf { it.unitCost * it.qty }
    val fmt = remember { SimpleDateFormat("dd MMM", Locale.getDefault()) }
    val cashLabel = "Cash purchase"

    LazyColumn(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("New stock purchase", fontWeight = FontWeight.Bold)
                Chips(listOf(cashLabel) + suppliers.map { it.name }, supplier?.name ?: cashLabel) { n -> supplier = suppliers.firstOrNull { it.name == n } }
                TextButton({ addSup = true }) { Text("+ New supplier") }
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), label = { Text("Find product to restock") }, singleLine = true)
            }
        }
        items(results) { p ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${p.name} (stock ${p.stock}, cost ${money(p.cost)})", Modifier.weight(1f))
                TextButton({ picking = p; q = "" }) { Text("Add") }
            }
        }
        items(lines.toList()) { l ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${l.p.name}: ${l.qty} x ${money(l.unitCost)} = ${money(l.qty * l.unitCost)}", Modifier.weight(1f))
                TextButton({ lines.remove(l) }) { Text("Remove", color = Color.Red) }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Total: ${money(total)}", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                if (supplier != null) OutlinedTextField(paid, { paid = it }, Modifier.fillMaxWidth(), label = { Text("Paid now (empty = all on credit)") }, singleLine = true, keyboardOptions = decimal)
                else Text("Cash purchase is paid in full.", fontSize = 12.sp)
                msg?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                Button({
                    if (lines.isEmpty()) msg = "Add at least one product"
                    else {
                        db.recordPurchase(supplier?.id ?: 0L, lines.toList(), paid.toDoubleOrNull() ?: 0.0, u.username)
                        lines.clear(); paid = ""; msg = "Purchase saved. Stock updated."; changed()
                    }
                }, Modifier.fillMaxWidth(), enabled = lines.isNotEmpty()) { Text("Save purchase") }
                Text("Recent purchases", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            }
        }
        items(recent) { r -> Text("#${r.id} ${fmt.format(Date(r.time))}  ${r.supplier}  ${money(r.total)} (paid ${money(r.paid)})", fontSize = 13.sp) }
    }

    if (addSup) AddPartyDialog("New supplier", { addSup = false }) { n, ph, op -> db.addSupplier(n, ph, op); tick++; addSup = false }
    picking?.let { p ->
        var qty by remember(p) { mutableStateOf("") }
        var cost by remember(p) { mutableStateOf(p.cost.toString()) }
        AlertDialog(onDismissRequest = { picking = null }, title = { Text(p.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(qty, { qty = it }, label = { Text("Quantity bought") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(cost, { cost = it }, label = { Text("Unit cost") }, singleLine = true, keyboardOptions = decimal)
                }
            },
            confirmButton = {
                TextButton({
                    val n = qty.toIntOrNull(); val c = cost.toDoubleOrNull()
                    if (n != null && n > 0 && c != null && c >= 0) { lines.add(PurchaseLine(p, n, c)); picking = null }
                }) { Text("Add") }
            },
            dismissButton = { TextButton({ picking = null }) { Text("Cancel") } })
    }
}

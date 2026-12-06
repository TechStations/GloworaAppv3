package com.glowora.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun money(v: Double) = "ETB %,.2f".format(v)

fun SnapshotStateList<CartLine>.addProduct(p: Product) {
    val i = indexOfFirst { it.p.id == p.id }
    if (i >= 0) { if (this[i].qty < p.stock) this[i] = this[i].copy(qty = this[i].qty + 1) }
    else if (p.stock > 0) add(CartLine(p, 1))
}

@Composable
fun Header(title: String) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary).statusBarsPadding().padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(painterResource(R.drawable.ic_logo), null, Modifier.size(38.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text("Glowora", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text(title, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
        }
    }
}

@Composable
fun StoreScreen(db: Db, ver: Int, cart: SnapshotStateList<CartLine>, canBuy: Boolean, openCart: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val items = remember(q, ver) { db.products(q) }
    Column(Modifier.fillMaxSize().padding(10.dp)) {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), label = { Text("Search products or category") }, singleLine = true)
        Spacer(Modifier.height(8.dp))
        LazyVerticalGrid(GridCells.Fixed(2), Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items) { p ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(p.category, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                        Text(p.name, fontWeight = FontWeight.SemiBold)
                        Text(money(p.price), fontWeight = FontWeight.Bold)
                        Text(if (p.stock > 0) "${p.stock} in stock" else "Out of stock", fontSize = 12.sp)
                        Spacer(Modifier.height(6.dp))
                        if (canBuy) Button({ cart.addProduct(p) }, enabled = p.stock > 0, modifier = Modifier.fillMaxWidth()) { Text("Add") }
                    }
                }
            }
        }
        if (canBuy && cart.isNotEmpty()) {
            Button(openCart, Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("Cart: ${cart.sumOf { it.qty }} items - ${money(cart.sumOf { it.p.price * it.qty })}  >  Checkout")
            }
        }
    }
}

@Composable
fun PosScreen(db: Db, ver: Int, cart: SnapshotStateList<CartLine>, cashier: String, changed: () -> Unit) {
    var q by remember { mutableStateOf("") }
    var payment by remember { mutableStateOf("Cash") }
    var customer by remember { mutableStateOf<Party?>(null) }
    var paidNow by remember { mutableStateOf("") }
    var newCust by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    val customers = remember(ver, tick) { db.customers() }
    var message by remember { mutableStateOf<String?>(null) }
    var receipt by remember { mutableStateOf<String?>(null) }
    val results = remember(q, ver) { if (q.isBlank()) emptyList() else db.products(q).take(5) }
    val total = cart.sumOf { it.p.price * it.qty }

    Column(Modifier.fillMaxSize().padding(10.dp)) {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), label = { Text("Find product to add") }, singleLine = true)
        results.forEach { p ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${p.name}  (${money(p.price)}, ${p.stock} left)", Modifier.weight(1f))
                TextButton({ cart.addProduct(p); q = "" }, enabled = p.stock > 0) { Text("Add") }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Current sale", fontWeight = FontWeight.Bold)
        LazyColumn(Modifier.weight(1f)) {
            items(cart.toList()) { l ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.p.name, fontWeight = FontWeight.SemiBold)
                        Text("${money(l.p.price)} x ${l.qty} = ${money(l.p.price * l.qty)}", fontSize = 12.sp)
                    }
                    OutlinedButton({
                        val i = cart.indexOfFirst { it.p.id == l.p.id }
                        if (l.qty > 1) cart[i] = l.copy(qty = l.qty - 1) else cart.removeAt(i)
                    }) { Text("-") }
                    Text("${l.qty}", Modifier.padding(horizontal = 10.dp))
                    OutlinedButton({ cart.addProduct(l.p) }, enabled = l.qty < l.p.stock) { Text("+") }
                }
            }
        }
        Chips(listOf("Cash", "Telebirr", "Bank/Card", "Credit"), payment) { payment = it }
        if (payment == "Credit") {
            Chips(customers.map { it.name }, customer?.name ?: "") { n -> customer = customers.firstOrNull { c -> c.name == n } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ newCust = true }) { Text("+ New customer") }
                OutlinedTextField(paidNow, { paidNow = it }, Modifier.weight(1f), label = { Text("Paid now (optional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
        }
        Text("Total: ${money(total)}", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 6.dp))
        message?.let { Text(it, color = Color.Red) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ cart.clear() }, Modifier.weight(1f), enabled = cart.isNotEmpty()) { Text("Clear") }
            Button({
                try {
                    val lines = cart.toList()
                    if (payment == "Credit" && customer == null) throw IllegalStateException("Choose a customer for credit sales")
                    val paid = paidNow.toDoubleOrNull() ?: 0.0
                    val id = db.checkout(lines, payment, cashier, if (payment == "Credit") customer!!.id else 0L, paid)
                    val time = SimpleDateFormat("dd MMM yyyy HH:mm", Locale.getDefault()).format(Date())
                    receipt = buildString {
                        append("GLOWORA\nReceipt #$id\n$time\n\n")
                        lines.forEach { append("${it.p.name}\n  ${it.qty} x ${money(it.p.price)} = ${money(it.p.price * it.qty)}\n") }
                        val tot = lines.sumOf { it.p.price * it.qty }
                        append("\nTOTAL: ${money(tot)}\nPaid by: $payment\n")
                        if (payment == "Credit") {
                            val pd = paid.coerceIn(0.0, tot)
                            append("Customer: ${customer!!.name}\nPaid now: ${money(pd)}\nBalance due: ${money(tot - pd)}\n")
                        }
                        append("\nThank you!")
                    }
                    cart.clear(); message = null; paidNow = ""; customer = null; changed()
                } catch (e: Exception) { message = e.message }
            }, Modifier.weight(2f), enabled = cart.isNotEmpty()) { Text("Complete sale") }
        }
    }
    if (newCust) AddPartyDialog("New customer", { newCust = false }) { n, ph, op -> db.addCustomer(n, ph, op); tick++; newCust = false }
    receipt?.let {
        AlertDialog(onDismissRequest = { receipt = null }, confirmButton = { TextButton({ receipt = null }) { Text("Done") } },
            title = { Text("Sale complete") }, text = { Text(it) })
    }
}

@Composable
fun ProductsScreen(db: Db, ver: Int, changed: () -> Unit) {
    var editing by remember { mutableStateOf<Product?>(null) }
    val items = remember(ver) { db.products() }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(items) { p ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.SemiBold)
                            Text("${p.category} | Price ${money(p.price)} | Cost ${money(p.cost)} | Stock ${p.stock}", fontSize = 12.sp)
                        }
                        TextButton({ editing = p }) { Text("Edit") }
                        TextButton({ db.deleteProduct(p.id); changed() }) { Text("Delete", color = Color.Red) }
                    }
                }
            }
            item { Spacer(Modifier.height(72.dp)) }
        }
        FloatingActionButton({ editing = Product(0, "", 0.0, 0.0, 0, "") }, Modifier.align(Alignment.BottomEnd).padding(16.dp)) { Text("+", fontSize = 24.sp) }
    }
    editing?.let { p ->
        var name by remember(p) { mutableStateOf(p.name) }
        var cat by remember(p) { mutableStateOf(p.category) }
        var price by remember(p) { mutableStateOf(if (p.id == 0L) "" else p.price.toString()) }
        var cost by remember(p) { mutableStateOf(if (p.id == 0L) "" else p.cost.toString()) }
        var stock by remember(p) { mutableStateOf(if (p.id == 0L) "" else p.stock.toString()) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (p.id == 0L) "New product" else "Edit product") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(cat, { cat = it }, label = { Text("Category") }, singleLine = true)
                    OutlinedTextField(price, { price = it }, label = { Text("Selling price") }, singleLine = true)
                    OutlinedTextField(cost, { cost = it }, label = { Text("Cost price") }, singleLine = true)
                    OutlinedTextField(stock, { stock = it }, label = { Text("Stock quantity") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton({
                    if (name.isNotBlank()) {
                        db.saveProduct(p.copy(name = name.trim(), category = cat.trim(), price = price.toDoubleOrNull() ?: 0.0,
                            cost = cost.toDoubleOrNull() ?: 0.0, stock = stock.toIntOrNull() ?: 0))
                        editing = null; changed()
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton({ editing = null }) { Text("Cancel") } }
        )
    }
}


package com.glowora.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID

object Roles {
    const val SUPER = "Super Admin"; const val ADMIN = "Admin"; const val ACCOUNTANT = "Accountant"
    const val SALES = "Sales"; const val CUSTOMER = "Customer"
    val all = listOf(SUPER, ADMIN, ACCOUNTANT, SALES, CUSTOMER)
}

data class Product(val id: Long = 0, val name: String, val price: Double, val cost: Double, val stock: Int, val category: String)
data class CartLine(val p: Product, val qty: Int)
data class User(val id: Long, val username: String, val fullName: String, val role: String, val active: Boolean)
data class Expense(val id: Long, val time: Long, val category: String, val description: String, val amount: Double, val by: String)
data class Party(val id: Long, val name: String, val phone: String, val balance: Double)
data class PurchaseLine(val p: Product, val qty: Int, val unitCost: Double)
data class PurchaseRow(val id: Long, val time: Long, val supplier: String, val total: Double, val paid: Double)

private const val DB_NAME = "glowora.db"

class Db(private val appCtx: Context) : SQLiteOpenHelper(appCtx, DB_NAME, null, 3) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE products(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, price REAL NOT NULL, cost REAL NOT NULL DEFAULT 0, stock INTEGER NOT NULL DEFAULT 0, category TEXT NOT NULL DEFAULT '')")
        db.execSQL("CREATE TABLE sales(id INTEGER PRIMARY KEY AUTOINCREMENT, created_at INTEGER NOT NULL, total REAL NOT NULL, payment TEXT NOT NULL, cashier TEXT NOT NULL DEFAULT '', customer_id INTEGER NOT NULL DEFAULT 0, paid REAL NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE sale_items(id INTEGER PRIMARY KEY AUTOINCREMENT, sale_id INTEGER NOT NULL, product_id INTEGER NOT NULL, name TEXT NOT NULL, qty INTEGER NOT NULL, price REAL NOT NULL, cost REAL NOT NULL)")
        createV2(db)
        createV3(db)
        listOf(
            Triple("Rose Face Cream", 450.0, 300.0) to Pair(20, "Skin care"),
            Triple("Matte Lipstick", 280.0, 160.0) to Pair(35, "Makeup"),
            Triple("Argan Hair Oil", 350.0, 220.0) to Pair(15, "Hair care")
        ).forEach { (t, s) ->
            db.insert("products", null, ContentValues().apply {
                put("name", t.first); put("price", t.second); put("cost", t.third); put("stock", s.first); put("category", s.second)
            })
        }
    }

    /** Upgrades keep ALL existing data; they only add new columns and tables. */
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        if (old < 2) {
            db.execSQL("ALTER TABLE sales ADD COLUMN cashier TEXT NOT NULL DEFAULT ''")
            createV2(db)
        }
        if (old < 3) {
            db.execSQL("ALTER TABLE sales ADD COLUMN customer_id INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE sales ADD COLUMN paid REAL NOT NULL DEFAULT 0")
            db.execSQL("UPDATE sales SET paid = total") // all earlier sales were paid in full
            createV3(db)
        }
    }

    private fun createV2(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE users(id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT NOT NULL UNIQUE, full_name TEXT NOT NULL, role TEXT NOT NULL, salt TEXT NOT NULL, pass_hash TEXT NOT NULL, active INTEGER NOT NULL DEFAULT 1)")
        db.execSQL("CREATE TABLE expenses(id INTEGER PRIMARY KEY AUTOINCREMENT, created_at INTEGER NOT NULL, category TEXT NOT NULL, description TEXT NOT NULL DEFAULT '', amount REAL NOT NULL, by_user TEXT NOT NULL DEFAULT '')")
        insertUser(db, "admin", "Administrator", "admin123", Roles.SUPER)
    }

    private fun createV3(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE customers(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, phone TEXT NOT NULL DEFAULT '', opening REAL NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE suppliers(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, phone TEXT NOT NULL DEFAULT '', opening REAL NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE receipts(id INTEGER PRIMARY KEY AUTOINCREMENT, created_at INTEGER NOT NULL, customer_id INTEGER NOT NULL, amount REAL NOT NULL, method TEXT NOT NULL, by_user TEXT NOT NULL DEFAULT '')")
        db.execSQL("CREATE TABLE supplier_payments(id INTEGER PRIMARY KEY AUTOINCREMENT, created_at INTEGER NOT NULL, supplier_id INTEGER NOT NULL, amount REAL NOT NULL, method TEXT NOT NULL, by_user TEXT NOT NULL DEFAULT '')")
        db.execSQL("CREATE TABLE purchases(id INTEGER PRIMARY KEY AUTOINCREMENT, created_at INTEGER NOT NULL, supplier_id INTEGER NOT NULL DEFAULT 0, total REAL NOT NULL, paid REAL NOT NULL, by_user TEXT NOT NULL DEFAULT '')")
        db.execSQL("CREATE TABLE purchase_items(id INTEGER PRIMARY KEY AUTOINCREMENT, purchase_id INTEGER NOT NULL, product_id INTEGER NOT NULL, name TEXT NOT NULL, qty INTEGER NOT NULL, cost REAL NOT NULL)")
        db.execSQL("CREATE TABLE settings(key TEXT PRIMARY KEY, value TEXT NOT NULL)")
    }

    // ---------- settings ----------
    fun setting(key: String, def: String = ""): String =
        readableDatabase.rawQuery("SELECT value FROM settings WHERE key=?", arrayOf(key)).use { if (it.moveToFirst()) it.getString(0) else def }

    fun putSetting(key: String, value: String) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO settings(key,value) VALUES(?,?)", arrayOf(key, value))
    }

    fun openingCash(): Double = setting("opening_cash", "0").toDoubleOrNull() ?: 0.0

    // ---------- users ----------
    private fun hash(pw: String, salt: String): String =
        MessageDigest.getInstance("SHA-256").digest((salt + pw).toByteArray()).joinToString("") { "%02x".format(it) }

    private fun insertUser(db: SQLiteDatabase, username: String, fullName: String, pw: String, role: String): Long {
        val salt = UUID.randomUUID().toString()
        return db.insertOrThrow("users", null, ContentValues().apply {
            put("username", username); put("full_name", fullName); put("role", role)
            put("salt", salt); put("pass_hash", hash(pw, salt)); put("active", 1)
        })
    }

    fun createUser(username: String, fullName: String, pw: String, role: String): Boolean =
        try { insertUser(writableDatabase, username.trim(), fullName.trim(), pw, role); true } catch (e: SQLiteConstraintException) { false }

    fun login(username: String, pw: String): User? {
        readableDatabase.rawQuery("SELECT id,username,full_name,role,salt,pass_hash,active FROM users WHERE username=? COLLATE NOCASE", arrayOf(username)).use { c ->
            if (!c.moveToFirst()) return null
            if (c.getInt(6) != 1 || hash(pw, c.getString(4)) != c.getString(5)) return null
            return User(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), true)
        }
    }

    fun users(): List<User> {
        val out = ArrayList<User>()
        readableDatabase.rawQuery("SELECT id,username,full_name,role,active FROM users ORDER BY id", null)
            .use { c -> while (c.moveToNext()) out.add(User(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getInt(4) == 1)) }
        return out
    }

    fun setActive(id: Long, active: Boolean) {
        writableDatabase.execSQL("UPDATE users SET active=? WHERE id=?", arrayOf(if (active) 1 else 0, id))
    }

    fun setPassword(id: Long, pw: String) {
        val salt = UUID.randomUUID().toString()
        writableDatabase.execSQL("UPDATE users SET salt=?, pass_hash=? WHERE id=?", arrayOf(salt, hash(pw, salt), id))
    }

    // ---------- products ----------
    fun products(q: String = ""): List<Product> {
        val out = ArrayList<Product>()
        readableDatabase.rawQuery(
            "SELECT id,name,price,cost,stock,category FROM products WHERE name LIKE ? OR category LIKE ? ORDER BY name",
            arrayOf("%$q%", "%$q%")
        ).use { c -> while (c.moveToNext()) out.add(Product(c.getLong(0), c.getString(1), c.getDouble(2), c.getDouble(3), c.getInt(4), c.getString(5))) }
        return out
    }

    fun saveProduct(p: Product) {
        val v = ContentValues().apply { put("name", p.name); put("price", p.price); put("cost", p.cost); put("stock", p.stock); put("category", p.category) }
        if (p.id == 0L) writableDatabase.insert("products", null, v)
        else writableDatabase.update("products", v, "id=?", arrayOf(p.id.toString()))
    }

    fun deleteProduct(id: Long) { writableDatabase.delete("products", "id=?", arrayOf(id.toString())) }

    // ---------- sales ----------
    /** Saves sale and reduces stock atomically. payment "Credit" needs a customer; paidNow is the down payment. */
    fun checkout(lines: List<CartLine>, payment: String, cashier: String, customerId: Long, paidNow: Double): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val total = lines.sumOf { it.p.price * it.qty }
            val credit = payment == "Credit"
            if (credit && customerId == 0L) throw IllegalStateException("Choose a customer for credit sales")
            val paid = if (credit) paidNow.coerceIn(0.0, total) else total
            val saleId = db.insert("sales", null, ContentValues().apply {
                put("created_at", System.currentTimeMillis()); put("total", total); put("payment", payment); put("cashier", cashier)
                put("customer_id", if (credit) customerId else 0L); put("paid", paid)
            })
            for (l in lines) {
                db.execSQL("UPDATE products SET stock = stock - ? WHERE id = ? AND stock >= ?", arrayOf(l.qty, l.p.id, l.qty))
                db.rawQuery("SELECT changes()", null).use { c ->
                    c.moveToFirst()
                    if (c.getInt(0) == 0) throw IllegalStateException("Not enough stock: ${l.p.name}")
                }
                db.insert("sale_items", null, ContentValues().apply {
                    put("sale_id", saleId); put("product_id", l.p.id); put("name", l.p.name)
                    put("qty", l.qty); put("price", l.p.price); put("cost", l.p.cost)
                })
            }
            db.setTransactionSuccessful()
            return saleId
        } finally { db.endTransaction() }
    }

    // ---------- expenses ----------
    fun addExpense(time: Long, category: String, description: String, amount: Double, by: String) {
        writableDatabase.insert("expenses", null, ContentValues().apply {
            put("created_at", time); put("category", category); put("description", description); put("amount", amount); put("by_user", by)
        })
    }

    fun deleteExpense(id: Long) { writableDatabase.delete("expenses", "id=?", arrayOf(id.toString())) }

    fun expenses(limit: Int = 100): List<Expense> {
        val out = ArrayList<Expense>()
        readableDatabase.rawQuery("SELECT id,created_at,category,description,amount,by_user FROM expenses ORDER BY created_at DESC LIMIT $limit", null)
            .use { c -> while (c.moveToNext()) out.add(Expense(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3), c.getDouble(4), c.getString(5))) }
        return out
    }

    // ---------- customers (receivables) & suppliers (payables) ----------
    private val none = emptyArray<String>()

    fun customers(): List<Party> =
        q("SELECT c.id, c.name, c.phone, c.opening + COALESCE((SELECT SUM(total-paid) FROM sales WHERE customer_id=c.id),0) - COALESCE((SELECT SUM(amount) FROM receipts WHERE customer_id=c.id),0) FROM customers c ORDER BY c.name", none)
            .map { Party(it[0].toLong(), it[1], it[2], it[3].toDouble()) }

    fun suppliers(): List<Party> =
        q("SELECT c.id, c.name, c.phone, c.opening + COALESCE((SELECT SUM(total-paid) FROM purchases WHERE supplier_id=c.id),0) - COALESCE((SELECT SUM(amount) FROM supplier_payments WHERE supplier_id=c.id),0) FROM suppliers c ORDER BY c.name", none)
            .map { Party(it[0].toLong(), it[1], it[2], it[3].toDouble()) }

    private fun addParty(table: String, name: String, phone: String, opening: Double): Long =
        writableDatabase.insert(table, null, ContentValues().apply { put("name", name); put("phone", phone); put("opening", opening) })

    fun addCustomer(name: String, phone: String, opening: Double) = addParty("customers", name, phone, opening)
    fun addSupplier(name: String, phone: String, opening: Double) = addParty("suppliers", name, phone, opening)

    fun addReceipt(customerId: Long, amount: Double, method: String, by: String) {
        writableDatabase.insert("receipts", null, ContentValues().apply {
            put("created_at", System.currentTimeMillis()); put("customer_id", customerId); put("amount", amount); put("method", method); put("by_user", by)
        })
    }

    fun addSupplierPayment(supplierId: Long, amount: Double, method: String, by: String) {
        writableDatabase.insert("supplier_payments", null, ContentValues().apply {
            put("created_at", System.currentTimeMillis()); put("supplier_id", supplierId); put("amount", amount); put("method", method); put("by_user", by)
        })
    }

    /** Records a stock purchase: stock goes up, cost becomes the weighted average. No supplier = paid in full. */
    fun recordPurchase(supplierId: Long, lines: List<PurchaseLine>, paidIn: Double, by: String): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val total = lines.sumOf { it.unitCost * it.qty }
            val paid = if (supplierId == 0L) total else paidIn.coerceIn(0.0, total)
            val pid = db.insert("purchases", null, ContentValues().apply {
                put("created_at", System.currentTimeMillis()); put("supplier_id", supplierId); put("total", total); put("paid", paid); put("by_user", by)
            })
            for (l in lines) {
                var st = 0; var oc = 0.0
                db.rawQuery("SELECT stock, cost FROM products WHERE id=?", arrayOf(l.p.id.toString())).use { if (it.moveToFirst()) { st = it.getInt(0); oc = it.getDouble(1) } }
                val base = maxOf(st, 0)
                val newCost = (base * oc + l.qty * l.unitCost) / (base + l.qty)
                db.execSQL("UPDATE products SET stock = stock + ?, cost = ? WHERE id = ?", arrayOf(l.qty, newCost, l.p.id))
                db.insert("purchase_items", null, ContentValues().apply {
                    put("purchase_id", pid); put("product_id", l.p.id); put("name", l.p.name); put("qty", l.qty); put("cost", l.unitCost)
                })
            }
            db.setTransactionSuccessful()
            return pid
        } finally { db.endTransaction() }
    }

    fun purchases(): List<PurchaseRow> =
        q("SELECT p.id, p.created_at, COALESCE(su.name,'(cash purchase)'), p.total, p.paid FROM purchases p LEFT JOIN suppliers su ON su.id=p.supplier_id ORDER BY p.id DESC LIMIT 20", none)
            .map { PurchaseRow(it[0].toLong(), it[1].toLong(), it[2], it[3].toDouble(), it[4].toDouble()) }

    // ---------- reports & statements ----------
    private fun q(sql: String, a: Array<String>): List<List<String>> {
        val out = ArrayList<List<String>>()
        readableDatabase.rawQuery(sql, a).use { c ->
            while (c.moveToNext()) out.add((0 until c.columnCount).map { c.getString(it) ?: "0" })
        }
        return out
    }

    private fun scalar(sql: String, a: Array<String>): Double =
        readableDatabase.rawQuery(sql, a).use { it.moveToFirst(); it.getDouble(0) }

    private val S = "s.created_at BETWEEN ? AND ?"

    fun cashBalance(): Double =
        openingCash() +
            scalar("SELECT COALESCE(SUM(paid),0) FROM sales", none) +
            scalar("SELECT COALESCE(SUM(amount),0) FROM receipts", none) -
            scalar("SELECT COALESCE(SUM(amount),0) FROM expenses", none) -
            scalar("SELECT COALESCE(SUM(paid),0) FROM purchases", none) -
            scalar("SELECT COALESCE(SUM(amount),0) FROM supplier_payments", none)

    private fun owed(l: List<Party>, totalLabel: String): List<Pair<String, String>> {
        val rows = l.filter { it.balance != 0.0 }.map { it.name to money(it.balance) }
        return if (rows.isEmpty()) rows else rows + (totalLabel to money(l.sumOf { it.balance }))
    }

    fun report(kind: String, f: Long, t: Long): List<Pair<String, String>> {
        val a = arrayOf(f.toString(), t.toString())
        return when (kind) {
            "Daily sales" -> q("SELECT strftime('%Y-%m-%d', created_at/1000, 'unixepoch', 'localtime') d, COUNT(*), SUM(total) FROM sales s WHERE $S GROUP BY d ORDER BY d DESC", a)
                .map { "${it[0]} (${it[1]} sales)" to money(it[2].toDouble()) }
            "Top products" -> q("SELECT si.name, SUM(si.qty), SUM(si.qty*si.price) FROM sale_items si JOIN sales s ON s.id=si.sale_id WHERE $S GROUP BY si.name ORDER BY 3 DESC LIMIT 20", a)
                .map { "${it[0]} x${it[1]}" to money(it[2].toDouble()) }
            "By payment" -> q("SELECT payment, COUNT(*), SUM(total) FROM sales s WHERE $S GROUP BY payment ORDER BY 3 DESC", a)
                .map { "${it[0]} (${it[1]} sales)" to money(it[2].toDouble()) }
            "By cashier" -> q("SELECT CASE WHEN cashier='' THEN '(before login)' ELSE cashier END c, COUNT(*), SUM(total) FROM sales s WHERE $S GROUP BY c ORDER BY 3 DESC", a)
                .map { "${it[0]} (${it[1]} sales)" to money(it[2].toDouble()) }
            "Expenses" -> {
                val r = q("SELECT category, SUM(amount) FROM expenses s WHERE $S GROUP BY category ORDER BY 2 DESC", a)
                r.map { it[0] to money(it[1].toDouble()) } + if (r.isEmpty()) emptyList() else listOf("*Total" to money(r.sumOf { it[1].toDouble() }))
            }
            "Receivables" -> owed(customers(), "*Total receivable")
            "Payables" -> owed(suppliers(), "*Total payable")
            else -> products().filter { it.stock <= 5 }.map { it.name to "${it.stock} left" }
        }
    }

    fun statement(kind: String, f: Long, t: Long): List<Pair<String, String>> {
        val a = arrayOf(f.toString(), t.toString())
        val out = mutableListOf<Pair<String, String>>()
        val exp = q("SELECT category, SUM(amount) FROM expenses s WHERE $S GROUP BY category ORDER BY 2 DESC", a)
        val totalExp = exp.sumOf { it[1].toDouble() }
        when (kind) {
            "Income Statement" -> {
                val rev = scalar("SELECT COALESCE(SUM(total),0) FROM sales s WHERE $S", a)
                val cogs = scalar("SELECT COALESCE(SUM(si.cost*si.qty),0) FROM sale_items si JOIN sales s ON s.id=si.sale_id WHERE $S", a)
                val gross = rev - cogs
                out += "*Revenue (sales, cash and credit)" to money(rev)
                out += "Less: cost of goods sold" to money(cogs)
                out += "*Gross profit" to money(gross)
                out += "Gross margin" to (if (rev > 0) "%.1f%%".format(gross / rev * 100) else "-")
                out += "*Operating expenses" to ""
                exp.forEach { out += "   ${it[0]}" to money(it[1].toDouble()) }
                out += "*Total operating expenses" to money(totalExp)
                out += "*NET PROFIT / (LOSS)" to money(gross - totalExp)
            }
            "Cash Flow" -> {
                val inn = q("SELECT payment, SUM(paid) FROM sales s WHERE $S GROUP BY payment ORDER BY 2 DESC", a).filter { it[1].toDouble() != 0.0 }
                val coll = scalar("SELECT COALESCE(SUM(amount),0) FROM receipts s WHERE $S", a)
                val totalIn = inn.sumOf { it[1].toDouble() } + coll
                val purch = scalar("SELECT COALESCE(SUM(paid),0) FROM purchases s WHERE $S", a)
                val supp = scalar("SELECT COALESCE(SUM(amount),0) FROM supplier_payments s WHERE $S", a)
                val totalOut = totalExp + purch + supp
                out += "*Cash received" to ""
                inn.forEach { out += "   Sales - ${if (it[0] == "Credit") "credit down payments" else it[0]}" to money(it[1].toDouble()) }
                out += "   Collected from customers" to money(coll)
                out += "*Total cash in" to money(totalIn)
                out += "*Cash paid" to ""
                exp.forEach { out += "   ${it[0]}" to money(it[1].toDouble()) }
                out += "   Stock purchases paid" to money(purch)
                out += "   Payments to suppliers" to money(supp)
                out += "*Total cash out" to money(totalOut)
                out += "*NET CASH FLOW" to money(totalIn - totalOut)
            }
            "Balance Sheet" -> {
                val cash = cashBalance()
                val ar = customers().sumOf { it.balance }
                val inv = products().sumOf { it.stock * it.cost }
                val ap = suppliers().sumOf { it.balance }
                val rev = scalar("SELECT COALESCE(SUM(total),0) FROM sales", none)
                val cogs = scalar("SELECT COALESCE(SUM(cost*qty),0) FROM sale_items", none)
                val exps = scalar("SELECT COALESCE(SUM(amount),0) FROM expenses", none)
                val profit = rev - cogs - exps
                val assets = cash + ar + inv
                val equity = assets - ap
                out += "*ASSETS" to ""
                out += "   Cash and mobile money" to money(cash)
                out += "   Accounts receivable" to money(ar)
                out += "   Inventory at cost" to money(inv)
                out += "*Total assets" to money(assets)
                out += "*LIABILITIES" to ""
                out += "   Accounts payable" to money(ap)
                out += "*Total liabilities" to money(ap)
                out += "*OWNER'S EQUITY" to ""
                out += "   Profit earned (all time)" to money(profit)
                out += "   Opening capital and other" to money(equity - profit)
                out += "*Total equity" to money(equity)
                out += "*Total liabilities + equity" to money(ap + equity)
            }
            else -> {
                val ps = products()
                ps.forEach { out += "${it.name} (${it.stock} x ${money(it.cost)})" to money(it.stock * it.cost) }
                out += "*Total inventory at cost" to money(ps.sumOf { it.stock * it.cost })
                out += "Potential sales value" to money(ps.sumOf { it.stock * it.price })
                out += "*Potential gross profit" to money(ps.sumOf { it.stock * (it.price - it.cost) })
            }
        }
        return out
    }

    // ---------- backup / restore ----------
    fun backupTo(out: OutputStream) { readableDatabase; out.write(File(appCtx.getDatabasePath(DB_NAME).path).readBytes()) }

    fun restoreFrom(bytes: ByteArray) {
        require(bytes.size > 100 && String(bytes, 0, 15) == "SQLite format 3") { "This is not a Glowora backup file" }
        close()
        val f = appCtx.getDatabasePath(DB_NAME)
        File(f.path + "-journal").delete()
        f.writeBytes(bytes)
    }
}

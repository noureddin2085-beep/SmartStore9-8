package com.smartstore.app.data
import com.smartstore.app.R
import com.smartstore.app.AppStrings

import androidx.room.withTransaction
import java.util.Calendar

/** كل عملية مالية تتم داخل Transaction: إما تنجح كاملة أو لا تتغير أي بيانات. */
class StoreRepository(private val db: AppDatabase) {
    private val products = db.productDao()
    private val sales = db.saleDao()
    private val purchases = db.purchaseDao()
    private val users = db.userDao()
    private val expenses = db.expenseDao()
    private val customers = db.customerDao()
    private val cash = db.cashDao()

    suspend fun ensureDefaultUsers() {
        if (users.count() == 0) {
            users.insertAll(
                listOf(
                    UserAccount.defaultsFor(UserRole.ADMIN, "أدمين", "000000"),
                    UserAccount.defaultsFor(UserRole.SELLER, "بائع 1", "111111"),
                    UserAccount.defaultsFor(UserRole.STOCK_MANAGER, "مسؤول المخزون", "222222")
                )
            )
        }
    }

    private suspend fun requireWritableYear(): Long {
        val active = db.appSettingsDao().get()?.activeYearId ?: 1L
        val year = db.financialYearDao().get(active) ?: error(AppStrings.s(R.string.err_year_missing))
        check(!year.isClosed) { AppStrings.s(R.string.repo_year_archived) }
        return active
    }

    suspend fun recordSale(productId: Long, qty: Int, unitPrice: Double, note: String) {
        db.withTransaction {
            requireWritableYear()
            require(qty > 0) { AppStrings.s(R.string.err_qty_positive) }
            val p = products.getById(productId) ?: error(AppStrings.s(R.string.err_product_missing))
            if (qty > p.qty) error(AppStrings.s(R.string.err_stock_only, p.qty))
            products.update(p.copy(qty = p.qty - qty))
            sales.insert(
                Sale(
                    productId = p.id, productName = p.name, qty = qty,
                    unitPrice = unitPrice, unitCost = p.cost,
                    amount = qty * unitPrice, note = note, date = System.currentTimeMillis(), financialYearId = p.financialYearId
                )
            )
        }
    }

    suspend fun recordSaleBatch(lines: List<InvoiceLine>, note: String, customer: Customer? = null, paid: Double? = null, withInvoice: Boolean = false) {
        db.withTransaction {
            requireWritableYear()
            require(lines.isNotEmpty()) { AppStrings.s(R.string.err_invoice_empty_sale) }
            lines.forEach { require(it.qty > 0) { AppStrings.s(R.string.err_qty_positive) } }
            lines.groupBy { it.productId }.forEach { (pid, group) ->
                val p = products.getById(pid) ?: error(AppStrings.s(R.string.err_product_missing))
                val total = group.sumOf { it.qty }
                if (total > p.qty) error(AppStrings.s(R.string.err_stock_only_named, p.name, p.qty))
            }
            val yearId = db.appSettingsDao().get()?.activeYearId ?: 1L
            val invNo: Long? = if (withInvoice) (sales.maxInvoiceNo(yearId) ?: 0L) + 1L else null
            val invoiceTotal = lines.sumOf { it.qty * it.unitPrice }
            val paidAmount = paid ?: invoiceTotal
            require(paidAmount >= 0 && paidAmount <= invoiceTotal) { "المبلغ المدفوع يجب أن يكون بين 0 ومجموع الفاتورة" }
            val dueTotal = invoiceTotal - paidAmount
            require(customer != null || dueTotal == 0.0) { "اختر الزبون لتسجيل البيع بالدين" }
            var allocated = 0.0
            lines.forEachIndexed { idx, line ->
                val p = products.getById(line.productId) ?: error(AppStrings.s(R.string.err_product_missing))
                val lineAmount = line.qty * line.unitPrice
                val lineDebt = if (idx == lines.lastIndex) dueTotal - allocated else if (invoiceTotal > 0) dueTotal * lineAmount / invoiceTotal else 0.0
                allocated += lineDebt
                products.update(p.copy(qty = p.qty - line.qty))
                sales.insert(
                    Sale(
                        productId = p.id, productName = p.name, qty = line.qty,
                        unitPrice = line.unitPrice, unitCost = p.cost,
                        amount = lineAmount, note = note,
                        date = System.currentTimeMillis(), financialYearId = p.financialYearId,
                        customerId = customer?.id, customerName = customer?.name ?: "", debtPart = lineDebt, invoiceNo = invNo
                    )
                )
            }
            if (paidAmount > 0) cash.insert(CashEntry(date = System.currentTimeMillis(), type = "SALE", label = "بيع", amount = paidAmount, financialYearId = yearId))
            if (customer != null && dueTotal > 0) {
                val fresh = customers.getById(customer.id) ?: error("الزبون غير موجود")
                customers.update(fresh.copy(debt = fresh.debt + dueTotal))
            }
        }
    }

    suspend fun cancelSale(sale: Sale) {
        db.withTransaction {
            requireWritableYear()
            val p = sale.productId?.let { products.getById(it) }
            if (p != null) products.update(p.copy(qty = p.qty + sale.qty))
            sales.delete(sale)
            val cashPart = sale.amount - sale.debtPart
            if (cashPart != 0.0) cash.insert(CashEntry(date = System.currentTimeMillis(), type = "CANCEL_SALE", label = "إلغاء بيع: ${sale.productName}", amount = -cashPart, financialYearId = sale.financialYearId))
            // Reverse both ordinary sale debt (positive) and return debt (negative).
            if (sale.debtPart != 0.0) {
                sale.customerId?.let { cid ->
                    customers.getById(cid)?.let { c -> customers.update(c.copy(debt = (c.debt - sale.debtPart).coerceAtLeast(0.0))) }
                }
            }
        }
    }

    /** مرتجع جزئي لبند بيع: يعيد الكمية للمخزون ويخصم المبلغ والدين. */
    suspend fun returnSaleLine(sale: Sale, qty: Int) {
        db.withTransaction {
            requireWritableYear()
            require(qty > 0 && qty <= sale.qty) { "كمية المرتجع يجب أن تكون بين 1 والكمية المباعة" }
            val ratio = qty.toDouble() / sale.qty
            val refundTotal = qty * sale.unitPrice
            val debtCut = (sale.debtPart * ratio).coerceIn(0.0, sale.debtPart)
            val cashRefund = refundTotal - debtCut

            sale.productId?.let { pid ->
                products.getById(pid)?.let { p -> products.update(p.copy(qty = p.qty + qty)) }
            }
            if (sale.customerId != null && debtCut > 0) {
                customers.getById(sale.customerId)?.let { c ->
                    customers.update(c.copy(debt = (c.debt - debtCut).coerceAtLeast(0.0)))
                }
            }
            sales.insert(
                Sale(
                    productId = sale.productId, productName = sale.productName, qty = -qty,
                    unitPrice = sale.unitPrice, unitCost = sale.unitCost,
                    amount = -refundTotal, note = "مرتجع", date = System.currentTimeMillis(),
                    financialYearId = sale.financialYearId,
                    customerId = sale.customerId, customerName = sale.customerName,
                    debtPart = -debtCut, invoiceNo = sale.invoiceNo
                )
            )
            if (cashRefund > 0) {
                cash.insert(
                    CashEntry(
                        date = System.currentTimeMillis(), type = "RETURN",
                        label = "مرتجع بيع: ${sale.productName}", amount = -cashRefund,
                        financialYearId = sale.financialYearId
                    )
                )
            }
        }
    }

    /** بداية الدوام: يسجّل فرق الصندوق بين المتوقع والعدّ الفعلي عند بداية الدوام. */
    suspend fun recordShiftStart(expected: Double, counted: Double) {
        db.withTransaction {
            val yearId = requireWritableYear()
            cash.insert(
                CashEntry(
                    date = System.currentTimeMillis(), type = "DAY_OPEN",
                    label = "بداية الدوام (فرق الصندوق)", amount = counted - expected, financialYearId = yearId
                )
            )
        }
    }

    /** تقفيل اليوم: يسجّل فرق الصندوق بين المتوقع والعدّ الفعلي. */
    suspend fun recordDayClose(expected: Double, counted: Double) {
        db.withTransaction {
            val yearId = requireWritableYear()
            val diff = counted - expected
            cash.insert(
                CashEntry(
                    date = System.currentTimeMillis(), type = "DAY_CLOSE",
                    label = "تقفيل اليوم (فرق الصندوق)", amount = diff, financialYearId = yearId
                )
            )
        }
    }

    suspend fun recordPurchase(productId: Long, qty: Int, unitCost: Double, supplier: String) {
        db.withTransaction {
            requireWritableYear()
            require(qty > 0) { AppStrings.s(R.string.err_qty_positive) }
            val p = products.getById(productId) ?: error(AppStrings.s(R.string.err_product_missing))
            products.update(p.copy(qty = p.qty + qty, cost = unitCost))
            cash.insert(CashEntry(date = System.currentTimeMillis(), type = "PURCHASE", label = "شراء: ${p.name}", amount = -(qty * unitCost), financialYearId = p.financialYearId))
            purchases.insert(
                Purchase(
                    productId = p.id, productName = p.name, qty = qty, unitCost = unitCost,
                    amount = qty * unitCost, supplier = supplier, date = System.currentTimeMillis(), financialYearId = p.financialYearId
                )
            )
        }
    }

    /** إضافة منتج جديد مع تسجيل مشترياته تلقائياً (الكمية × سعر الشراء) */
    suspend fun insertNewProductWithPurchase(p: Product): Long {
        var newId = 0L
        db.withTransaction {
            requireWritableYear()
            newId = products.insert(p)
            if (p.qty > 0) {
                val amount = p.qty * p.cost
                val now = System.currentTimeMillis()
                cash.insert(CashEntry(date = now, type = "PURCHASE", label = "شراء: ${p.name}", amount = -amount, financialYearId = p.financialYearId))
                purchases.insert(
                    Purchase(
                        productId = newId, productName = p.name, qty = p.qty, unitCost = p.cost,
                        amount = amount, supplier = "", date = now, financialYearId = p.financialYearId
                    )
                )
            }
        }
        return newId
    }

    suspend fun recordPurchaseBatch(lines: List<PurchaseLine>, supplier: String, paid: Double? = null) {
        db.withTransaction {
            requireWritableYear()
            require(lines.isNotEmpty()) { AppStrings.s(R.string.err_invoice_empty_purchase) }
            lines.forEach { require(it.qty > 0) { AppStrings.s(R.string.err_qty_positive) } }
            val yearId = db.appSettingsDao().get()?.activeYearId ?: 1L
            val total = lines.sumOf { it.qty * it.unitCost }
            val paidAmount = paid ?: total
            require(paidAmount >= 0 && paidAmount <= total) { "المبلغ المدفوع يجب أن يكون بين 0 ومجموع الفاتورة" }
            val due = total - paidAmount
            var allocated = 0.0
            lines.forEachIndexed { idx, line ->
                val p = products.getById(line.productId) ?: error(AppStrings.s(R.string.err_product_missing))
                val lineAmount = line.qty * line.unitCost
                val lineDebt = if (idx == lines.lastIndex) due - allocated else if (total > 0) due * lineAmount / total else 0.0
                allocated += lineDebt
                products.update(p.copy(qty = p.qty + line.qty, cost = line.unitCost, location = line.location.ifBlank { p.location }))
                purchases.insert(
                    Purchase(
                        productId = p.id, productName = p.name, qty = line.qty, unitCost = line.unitCost,
                        amount = lineAmount, supplier = supplier,
                        date = System.currentTimeMillis(), financialYearId = p.financialYearId, debtPart = lineDebt,
                        location = line.location.ifBlank { p.location }
                    )
                )
            }
            if (paidAmount > 0) cash.insert(CashEntry(date = System.currentTimeMillis(), type = "PURCHASE", label = "شراء من $supplier", amount = -paidAmount, financialYearId = yearId))
            if (due > 0) {
                val sup = db.supplierDao().getByName(supplier.trim(), yearId) ?: error("أضف المورد أولاً ليُسجَّل عليه الدين")
                db.supplierDao().update(sup.copy(debt = sup.debt + due))
            }
        }
    }

    suspend fun cancelPurchase(purchase: Purchase) {
        db.withTransaction {
            requireWritableYear()
            val p = purchase.productId?.let { products.getById(it) }
            if (p != null) {
                if (p.qty < purchase.qty) error(AppStrings.s(R.string.err_cancel_stock))
                products.update(p.copy(qty = p.qty - purchase.qty))
            }
            purchases.delete(purchase)
            val cashPart = purchase.amount - purchase.debtPart
            if (cashPart != 0.0) cash.insert(CashEntry(date = System.currentTimeMillis(), type = "CANCEL_PURCHASE", label = "إلغاء شراء: ${purchase.productName}", amount = cashPart, financialYearId = purchase.financialYearId))
            if (purchase.debtPart > 0) {
                db.supplierDao().getByName(purchase.supplier.trim(), purchase.financialYearId)?.let { sup ->
                    db.supplierDao().update(sup.copy(debt = (sup.debt - purchase.debtPart).coerceAtLeast(0.0)))
                }
            }
        }
    }

    suspend fun recordExpense(title: String, category: String, amount: Double, note: String) {
        db.withTransaction {
            requireWritableYear()
            require(title.isNotBlank()) { AppStrings.s(R.string.err_expense_title) }
            require(amount > 0.0) { AppStrings.s(R.string.err_expense_amount) }
            val yearId = db.appSettingsDao().get()?.activeYearId ?: 1L
            expenses.insert(Expense(title = title.trim(), category = category.trim().ifBlank { "عام" }, amount = amount, note = note.trim(), financialYearId = yearId))
            cash.insert(CashEntry(date = System.currentTimeMillis(), type = "EXPENSE", label = title.trim(), amount = -amount, financialYearId = yearId))
        }
    }

    /** Full backup includes every financial year and its administration metadata. */
    suspend fun snapshot() = Snapshot(
        products = db.productDao().getAllYears(),
        sales = db.saleDao().getAllYears(),
        purchases = db.purchaseDao().getAllYears(),
        users = users.getAll(),
        expenses = db.expenseDao().getAllYears(),
        categories = db.financialYearDao().getAll().flatMap { db.categoryDao().getAllForYear(it.id) },
        suppliers = db.financialYearDao().getAll().flatMap { db.supplierDao().getAllForYear(it.id) },
        customers = db.financialYearDao().getAll().flatMap { db.customerDao().getAllForYear(it.id) },
        cashEntries = db.financialYearDao().getAll().flatMap { cash.getAllForYear(it.id) },
        financialYears = db.financialYearDao().getAll(),
        appSettings = db.appSettingsDao().get() ?: AppSettings(),
        adminAuditLogs = db.adminAuditDao().getAll()
    )

    /** Replaces the complete dataset atomically; original IDs are retained so foreign references stay valid. */
    suspend fun restore(s: Snapshot) {
        require(s.financialYears.isNotEmpty()) { "النسخة الاحتياطية لا تحتوي على سنوات مالية" }
        require(s.users.isNotEmpty() && s.users.any { it.role == UserRole.ADMIN }) {
            "النسخة لا تحتوي على حساب مدير؛ أوقفنا الاستعادة لتجنب قفل التطبيق"
        }
        require(s.users.all { it.id > 0L } && s.users.map { it.id }.toSet().size == s.users.size &&
            s.users.map { it.username.trim().lowercase() }.toSet().size == s.users.size) {
            "حسابات المستخدمين في النسخة غير صالحة أو مكررة"
        }
        val yearIds = s.financialYears.map { it.id }.toSet()
        require(yearIds.size == s.financialYears.size && yearIds.all { it > 0L }) {
            "معرّفات السنوات المالية غير صالحة أو مكررة"
        }
        require(s.appSettings.activeYearId in yearIds) { "السنة النشطة في النسخة غير موجودة" }
        require(s.products.all { it.financialYearId in yearIds } &&
            s.sales.all { it.financialYearId in yearIds } &&
            s.purchases.all { it.financialYearId in yearIds } &&
            s.expenses.all { it.financialYearId in yearIds } &&
            s.categories.all { it.financialYearId in yearIds } &&
            s.suppliers.all { it.financialYearId in yearIds } &&
            s.customers.all { it.financialYearId in yearIds } &&
            s.cashEntries.all { it.financialYearId in yearIds }) { "توجد سجلات مرتبطة بسنة مالية غير موجودة" }
        val productIds = s.products.map { it.id }.toSet()
        val customerIds = s.customers.map { it.id }.toSet()
        require(s.sales.all { it.productId == null || it.productId in productIds } &&
            s.sales.all { it.customerId == null || it.customerId in customerIds } &&
            s.purchases.all { it.productId == null || it.productId in productIds }) {
            "النسخة تحتوي على مراجع منتجات أو زبائن غير صالحة"
        }
        db.withTransaction {
            sales.clear(); purchases.clear(); products.clear(); expenses.clear(); users.clear()
            db.categoryDao().clear(); db.supplierDao().clear(); db.customerDao().clear(); cash.clearAll()
            db.adminAuditDao().clear(); db.financialYearDao().clear()
            db.financialYearDao().insertAll(s.financialYears)
            db.appSettingsDao().save(s.appSettings)
            db.categoryDao().insertAll(s.categories)
            db.supplierDao().insertAll(s.suppliers)
            db.customerDao().insertAll(s.customers)
            cash.insertAll(s.cashEntries)
            products.insertAll(s.products)
            sales.insertAll(s.sales)
            purchases.insertAll(s.purchases)
            s.expenses.forEach { db.expenseDao().insert(it) }
            users.insertAll(s.users.map { it.copy(pin = PinSecurity.hashIfNeeded(it.pin)) })
            if (s.adminAuditLogs.isNotEmpty()) db.adminAuditDao().insertAll(s.adminAuditLogs)
        }
    }
    suspend fun wipeAll() {
        db.withTransaction {
            val settings = db.appSettingsDao().get() ?: AppSettings()
            sales.clear(); purchases.clear(); products.clear(); users.clear(); expenses.clear()
            db.categoryDao().clear(); db.supplierDao().clear(); db.financialYearDao().clear(); db.customerDao().clear(); cash.clearAll()
            val year = Calendar.getInstance().get(Calendar.YEAR)
            val start = Calendar.getInstance().apply { set(year, Calendar.JANUARY, 1, 0, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
            val end = Calendar.getInstance().apply { set(year, Calendar.DECEMBER, 31, 23, 59, 59); set(Calendar.MILLISECOND, 999) }.timeInMillis
            db.financialYearDao().insert(FinancialYear(id = 1, label = "Exercice $year", startAt = start, endAt = end, passwordHash = "", isClosed = false))
            db.appSettingsDao().save(settings.copy(activeYearId = 1))
            users.insertAll(listOf(
                UserAccount.defaultsFor(UserRole.ADMIN, "أدمين", "000000"),
                UserAccount.defaultsFor(UserRole.SELLER, "بائع 1", "111111"),
                UserAccount.defaultsFor(UserRole.STOCK_MANAGER, "مسؤول المخزون", "222222")
            ))
        }
    }

}

data class Snapshot(
    val products: List<Product>,
    val sales: List<Sale>,
    val purchases: List<Purchase>,
    val users: List<UserAccount> = emptyList(),
    val expenses: List<Expense> = emptyList(),
    val categories: List<ProductCategory> = emptyList(),
    val suppliers: List<Supplier> = emptyList(),
    val customers: List<Customer> = emptyList(),
    val cashEntries: List<CashEntry> = emptyList(),
    val financialYears: List<FinancialYear> = emptyList(),
    val appSettings: AppSettings = AppSettings(),
    val adminAuditLogs: List<AdminAuditLog> = emptyList()
)

/** سطر في فاتورة بيع (قائمة السلة) */
data class InvoiceLine(val productId: Long, val productName: String, val qty: Int, val unitPrice: Double)

/** سطر في فاتورة شراء (قائمة السلة) */
data class PurchaseLine(val productId: Long, val productName: String, val qty: Int, val unitCost: Double, val location: String = "")

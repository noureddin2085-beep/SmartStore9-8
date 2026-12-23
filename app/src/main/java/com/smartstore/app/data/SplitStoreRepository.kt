package com.smartstore.app.data
import com.smartstore.app.R
import com.smartstore.app.AppStrings

import android.content.Context
import androidx.room.withTransaction
import java.util.Calendar

/**
 * V6.0 store operations against a single year database via [YearDataSession].
 * Master metadata (users, settings, years, audit) stays in [MasterRepository].
 */
class SplitStoreRepository(
    private val context: Context,
    private val registry: YearDatabaseRegistry,
    private val master: MasterRepository
) {
    private suspend fun activeSession(): YearDataSession = registry.activeSession()

    private suspend fun requireWritable() {
        val settings = master.settings() ?: error(AppStrings.s(R.string.err_year_missing))
        val year = master.financialYear(settings.activeYearId)
            ?: error(AppStrings.s(R.string.err_year_missing))
        check(!year.isClosed) { AppStrings.s(R.string.repo_year_archived) }
    }

    suspend fun recordSale(productId: Long, qty: Int, unitPrice: Double, note: String) {
        requireWritable()
        val session = activeSession()
        session.write {
            require(qty > 0) { AppStrings.s(R.string.err_qty_positive) }
            val p = product(productId) ?: error(AppStrings.s(R.string.err_product_missing))
            if (qty > p.qty) error(AppStrings.s(R.string.err_stock_only, p.qty))
            updateProduct(p.copy(qty = p.qty - qty))
            insertSale(
                Sale(
                    productId = p.id, productName = p.name, qty = qty,
                    unitPrice = unitPrice, unitCost = p.cost,
                    amount = qty * unitPrice, note = note, date = System.currentTimeMillis(),
                    financialYearId = session.yearId
                )
            )
        }
    }

    suspend fun recordSaleBatch(
        lines: List<InvoiceLine>,
        note: String,
        customer: Customer? = null,
        paid: Double? = null,
        withInvoice: Boolean = false
    ) {
        requireWritable()
        val session = activeSession()
        session.write {
            require(lines.isNotEmpty()) { AppStrings.s(R.string.err_invoice_empty_sale) }
            lines.forEach { require(it.qty > 0) { AppStrings.s(R.string.err_qty_positive) } }
            val yearId = session.yearId
            val invoiceNo = if (withInvoice) (maxInvoiceNo(yearId) ?: 0L) + 1L else null
            val invoiceTotal = lines.sumOf { it.qty * it.unitPrice }
            val paidAmount = paid ?: invoiceTotal
            require(paidAmount >= 0.0 && paidAmount <= invoiceTotal) {
                "المبلغ المدفوع يجب أن يكون بين 0 ومجموع الفاتورة"
            }
            val dueTotal = invoiceTotal - paidAmount
            require(customer != null || dueTotal == 0.0) { "اختر الزبون لتسجيل البيع بالدين" }

            var allocatedDebt = 0.0
            lines.forEachIndexed { index, line ->
                val p = product(line.productId) ?: error(AppStrings.s(R.string.err_product_missing))
                if (line.qty > p.qty) error(AppStrings.s(R.string.err_stock_only, p.qty))
                val lineAmount = line.qty * line.unitPrice
                val lineDebt = if (index == lines.lastIndex) {
                    dueTotal - allocatedDebt
                } else if (invoiceTotal > 0.0) {
                    dueTotal * lineAmount / invoiceTotal
                } else 0.0
                allocatedDebt += lineDebt
                updateProduct(p.copy(qty = p.qty - line.qty))
                insertSale(
                    Sale(
                        productId = p.id, productName = p.name, qty = line.qty,
                        unitPrice = line.unitPrice, unitCost = p.cost, amount = lineAmount,
                        note = note, date = System.currentTimeMillis(), financialYearId = yearId,
                        customerId = customer?.id, customerName = customer?.name ?: "",
                        debtPart = lineDebt, invoiceNo = invoiceNo
                    )
                )
            }
            if (paidAmount > 0.0) {
                insertCashEntry(
                    CashEntry(
                        date = System.currentTimeMillis(), type = "SALE", label = "بيع",
                        amount = paidAmount, financialYearId = yearId
                    )
                )
            }
            if (customer != null && dueTotal > 0.0) {
                val freshCustomer = customer(customer.id) ?: error("الزبون غير موجود")
                updateCustomer(freshCustomer.copy(debt = freshCustomer.debt + dueTotal))
            }
        }
    }

    suspend fun cancelSale(sale: Sale) {
        requireWritable()
        val session = activeSession()
        session.write {
            sale.productId?.let { pid ->
                product(pid)?.let { p -> updateProduct(p.copy(qty = p.qty + sale.qty)) }
            }
            deleteSale(sale)
            val cashPart = sale.amount - sale.debtPart
            if (cashPart != 0.0) {
                insertCashEntry(
                    CashEntry(
                        date = System.currentTimeMillis(), type = "CANCEL_SALE",
                        label = "إلغاء بيع: ${sale.productName}", amount = -cashPart,
                        financialYearId = sale.financialYearId
                    )
                )
            }
            if (sale.customerId != null && sale.debtPart != 0.0) {
                customer(sale.customerId)?.let { c ->
                    updateCustomer(c.copy(debt = (c.debt - sale.debtPart).coerceAtLeast(0.0)))
                }
            }
        }
    }

    /** مرتجع جزئي لبند بيع: يعيد الكمية للمخزون ويخصم المبلغ والدين. */
    suspend fun returnSaleLine(sale: Sale, qty: Int) {
        requireWritable()
        require(qty > 0 && qty <= sale.qty) { "كمية المرتجع يجب أن تكون بين 1 و${sale.qty}" }
        val session = activeSession()
        session.write {
            val ratio = qty.toDouble() / sale.qty
            val refundTotal = qty * sale.unitPrice
            val debtCut = (sale.debtPart * ratio).coerceIn(0.0, sale.debtPart)
            val cashRefund = refundTotal - debtCut
            sale.productId?.let { pid ->
                product(pid)?.let { p -> updateProduct(p.copy(qty = p.qty + qty)) }
            }
            if (sale.customerId != null && debtCut > 0) {
                customer(sale.customerId)?.let { c ->
                    updateCustomer(c.copy(debt = (c.debt - debtCut).coerceAtLeast(0.0)))
                }
            }
            insertSale(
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
                insertCashEntry(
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
        requireWritable()
        val session = activeSession()
        session.write {
            insertCashEntry(
                CashEntry(
                    date = System.currentTimeMillis(), type = "DAY_OPEN",
                    label = "بداية الدوام (فرق الصندوق)", amount = counted - expected,
                    financialYearId = session.yearId
                )
            )
        }
    }

    /** تقفيل اليوم: يسجّل فرق الصندوق بين المتوقع والعدّ الفعلي. */
    suspend fun recordDayClose(expected: Double, counted: Double) {
        requireWritable()
        val session = activeSession()
        session.write {
            insertCashEntry(
                CashEntry(
                    date = System.currentTimeMillis(), type = "DAY_CLOSE",
                    label = "تقفيل اليوم (فرق الصندوق)", amount = counted - expected,
                    financialYearId = session.yearId
                )
            )
        }
    }

    suspend fun recordPurchase(productId: Long, qty: Int, unitCost: Double, supplier: String) {
        requireWritable()
        val session = activeSession()
        session.write {
            require(qty > 0) { AppStrings.s(R.string.err_qty_positive) }
            val p = product(productId) ?: error(AppStrings.s(R.string.err_product_missing))
            val amount = qty * unitCost
            updateProduct(p.copy(qty = p.qty + qty, cost = unitCost))
            insertCashEntry(
                CashEntry(
                    date = System.currentTimeMillis(), type = "PURCHASE",
                    label = "شراء: ${p.name}", amount = -amount,
                    financialYearId = session.yearId
                )
            )
            insertPurchase(
                Purchase(
                    productId = p.id, productName = p.name, qty = qty, unitCost = unitCost,
                    amount = amount, supplier = supplier, date = System.currentTimeMillis(),
                    financialYearId = session.yearId
                )
            )
        }
    }

    suspend fun recordPurchaseBatch(lines: List<PurchaseLine>, supplier: String, paid: Double? = null) {
        requireWritable()
        val session = activeSession()
        session.write {
            require(lines.isNotEmpty()) { AppStrings.s(R.string.err_invoice_empty_purchase) }
            lines.forEach { require(it.qty > 0) { AppStrings.s(R.string.err_qty_positive) } }
            val yearId = session.yearId
            val total = lines.sumOf { it.qty * it.unitCost }
            val paidAmount = paid ?: total
            require(paidAmount >= 0.0 && paidAmount <= total) {
                "المبلغ المدفوع يجب أن يكون بين 0 ومجموع الفاتورة"
            }
            val due = total - paidAmount
            if (due > 0.0) {
                require(supplierByName(supplier.trim(), yearId) != null) {
                    "أضف المورد أولاً ليُسجَّل عليه الدين"
                }
            }

            var allocatedDebt = 0.0
            lines.forEachIndexed { index, line ->
                val p = product(line.productId) ?: error(AppStrings.s(R.string.err_product_missing))
                val lineAmount = line.qty * line.unitCost
                val lineDebt = if (index == lines.lastIndex) {
                    due - allocatedDebt
                } else if (total > 0.0) {
                    due * lineAmount / total
                } else 0.0
                allocatedDebt += lineDebt
                updateProduct(p.copy(qty = p.qty + line.qty, cost = line.unitCost, location = line.location.ifBlank { p.location }))
                insertPurchase(
                    Purchase(
                        productId = p.id, productName = p.name, qty = line.qty,
                        unitCost = line.unitCost, amount = lineAmount, supplier = supplier,
                        date = System.currentTimeMillis(), financialYearId = yearId,
                        debtPart = lineDebt, location = line.location.ifBlank { p.location }
                    )
                )
            }
            if (paidAmount > 0.0) {
                insertCashEntry(
                    CashEntry(
                        date = System.currentTimeMillis(), type = "PURCHASE",
                        label = "شراء من $supplier", amount = -paidAmount,
                        financialYearId = yearId
                    )
                )
            }
            if (due > 0.0) {
                val freshSupplier = supplierByName(supplier.trim(), yearId)
                    ?: error("أضف المورد أولاً ليُسجَّل عليه الدين")
                updateSupplier(freshSupplier.copy(debt = freshSupplier.debt + due))
            }
        }
    }

    suspend fun cancelPurchase(purchase: Purchase) {
        requireWritable()
        val session = activeSession()
        session.write {
            purchase.productId?.let { pid ->
                product(pid)?.let { p ->
                    check(p.qty >= purchase.qty) { AppStrings.s(R.string.err_cancel_stock) }
                    updateProduct(p.copy(qty = p.qty - purchase.qty))
                }
            }
            deletePurchase(purchase)
            val cashPart = purchase.amount - purchase.debtPart
            if (cashPart != 0.0) {
                insertCashEntry(
                    CashEntry(
                        date = System.currentTimeMillis(), type = "CANCEL_PURCHASE",
                        label = "إلغاء شراء: ${purchase.productName}", amount = cashPart,
                        financialYearId = purchase.financialYearId
                    )
                )
            }
            if (purchase.debtPart > 0.0) {
                supplierByName(purchase.supplier.trim(), purchase.financialYearId)?.let { sup ->
                    updateSupplier(sup.copy(debt = (sup.debt - purchase.debtPart).coerceAtLeast(0.0)))
                }
            }
        }
    }

    suspend fun recordExpense(title: String, category: String, amount: Double, note: String) {
        requireWritable()
        val session = activeSession()
        session.write {
            require(title.isNotBlank()) { AppStrings.s(R.string.err_expense_title) }
            require(amount > 0.0) { AppStrings.s(R.string.err_expense_amount) }
            insertExpense(
                Expense(
                    title = title.trim(), category = category.trim().ifBlank { "عام" },
                    amount = amount, note = note.trim(), date = System.currentTimeMillis(),
                    financialYearId = session.yearId
                )
            )
            insertCashEntry(
                CashEntry(
                    date = System.currentTimeMillis(), type = "EXPENSE", label = title.trim(),
                    amount = -amount, financialYearId = session.yearId
                )
            )
        }
    }

    suspend fun saveProduct(p: Product) {
        requireWritable()
        val session = activeSession()
        session.write {
            val row = p.copy(financialYearId = session.yearId)
            if (row.id == 0L) insertProduct(row) else updateProduct(row)
        }
    }

    suspend fun deleteProduct(p: Product) {
        requireWritable()
        activeSession().write { deleteProduct(p) }
    }

    suspend fun addCategory(name: String) {
        requireWritable()
        val session = activeSession()
        session.write {
            insertCategory(ProductCategory(name = name.trim(), financialYearId = session.yearId))
        }
    }

    suspend fun addCustomer(name: String, phone: String, address: String, taxId: String, notes: String) {
        requireWritable()
        val session = activeSession()
        session.write {
            insertCustomer(
                Customer(
                    name = name.trim(), phone = phone, address = address,
                    taxId = taxId, notes = notes, financialYearId = session.yearId
                )
            )
        }
    }

    suspend fun updateCustomer(c: Customer) {
        requireWritable()
        activeSession().write { updateCustomer(c) }
    }

    suspend fun addSupplier(name: String, phone: String, address: String, taxId: String = "", notes: String = "") {
        requireWritable()
        val session = activeSession()
        session.write {
            insertSupplier(
                Supplier(
                    name = name.trim(), phone = phone, address = address,
                    taxId = taxId, notes = notes, financialYearId = session.yearId
                )
            )
        }
    }

    suspend fun updateSupplier(s: Supplier) {
        requireWritable()
        activeSession().write { updateSupplier(s) }
    }

    suspend fun setOpeningBalance(amount: Double) {
        requireWritable()
        val session = activeSession()
        session.write {
            insertCashEntry(
                CashEntry(
                    date = System.currentTimeMillis(),
                    type = "OPENING",
                    label = "رصيد افتتاحي",
                    amount = amount,
                    financialYearId = session.yearId
                )
            )
        }
    }

    /** Full snapshot across master + every year file. */
    suspend fun snapshot(): Snapshot {
        val years = master.financialYears()
        val products = mutableListOf<Product>()
        val sales = mutableListOf<Sale>()
        val purchases = mutableListOf<Purchase>()
        val expenses = mutableListOf<Expense>()
        val categories = mutableListOf<ProductCategory>()
        val suppliers = mutableListOf<Supplier>()
        val customers = mutableListOf<Customer>()
        val cashEntries = mutableListOf<CashEntry>()
        for (y in years) {
            val session = registry.session(y.id)
            session.read {
                products += this.products()
                sales += this.sales()
                purchases += this.purchases()
                expenses += this.expenses()
                categories += this.categories()
                suppliers += this.suppliers()
                customers += this.customers()
                cashEntries += this.cashEntries()
            }
        }
        return Snapshot(
            products = products,
            sales = sales,
            purchases = purchases,
            users = master.users(),
            expenses = expenses,
            categories = categories,
            suppliers = suppliers,
            customers = customers,
            cashEntries = cashEntries,
            financialYears = years,
            appSettings = master.settings() ?: AppSettings(),
            adminAuditLogs = master.auditLog()
        )
    }

    suspend fun productBySku(sku: String): Product? =
        activeSession().read { productBySku(sku) }

    suspend fun products(): List<Product> =
        activeSession().read { products() }

    suspend fun customers(): List<Customer> =
        activeSession().read { customers() }

    suspend fun suppliers(): List<Supplier> =
        activeSession().read { suppliers() }

    suspend fun saveProductFull(p: Product): String {
        requireWritable()
        val session = activeSession()
        session.write {
            val exists = products().any { it.name.equals(p.name, true) && it.id != p.id }
            if (exists) error(AppStrings.s(R.string.vm_product_exists))
            val normalizedSku = p.sku.trim()
            if (normalizedSku.isNotEmpty()) {
                val dup = productBySku(normalizedSku)
                if (dup != null && dup.id != p.id) error(AppStrings.s(R.string.vm_sku_used))
            }
            val clean = p.copy(
                name = p.name.trim(),
                sku = normalizedSku,
                category = p.category.trim().ifEmpty { "عام" },
                financialYearId = session.yearId
            )
            if (clean.id == 0L) {
                val newId = insertProduct(clean)
                if (clean.qty > 0) {
                    val amount = clean.qty * clean.cost
                    val now = System.currentTimeMillis()
                    insertCashEntry(CashEntry(date = now, type = "PURCHASE", label = "شراء: ${clean.name}", amount = -amount, financialYearId = session.yearId))
                    insertPurchase(
                        Purchase(
                            productId = newId, productName = clean.name, qty = clean.qty, unitCost = clean.cost,
                            amount = amount, supplier = "", date = now, financialYearId = session.yearId
                        )
                    )
                }
            } else updateProduct(clean)
        }
        return AppStrings.s(R.string.vm_product_saved)
    }

    suspend fun deleteProductFull(p: Product) {
        requireWritable()
        activeSession().write { deleteProduct(p) }
    }

    /**
     * Bulk product import used by Import Center.
     * - Single transaction for the whole batch.
     * - Does NOT create purchase/cash side-effects (stock is set as opening levels).
     * - Updates existing rows by id; inserts when id == 0.
     */
    suspend fun importProductsBatch(items: List<Product>): Int {
        requireWritable()
        if (items.isEmpty()) return 0
        val session = activeSession()
        return session.write {
            var n = 0
            for (p in items) {
                val clean = p.copy(
                    name = p.name.trim(),
                    sku = p.sku.trim(),
                    category = p.category.trim().ifEmpty { "عام" },
                    financialYearId = session.yearId
                )
                if (clean.id == 0L) {
                    insertProduct(clean)
                } else {
                    updateProduct(clean)
                }
                n++
            }
            n
        }
    }

    /** Bulk customers — single transaction. Debt from file overwrites on update. */
    suspend fun importCustomersBatch(items: List<Customer>): Int {
        requireWritable()
        if (items.isEmpty()) return 0
        val session = activeSession()
        return session.write {
            var n = 0
            for (c in items) {
                val clean = c.copy(
                    name = c.name.trim(),
                    phone = c.phone.trim(),
                    address = c.address.trim(),
                    taxId = c.taxId.trim(),
                    notes = c.notes.trim(),
                    financialYearId = session.yearId
                )
                if (clean.id == 0L) insertCustomer(clean) else updateCustomer(clean)
                n++
            }
            n
        }
    }

    /** Bulk suppliers — single transaction. */
    suspend fun importSuppliersBatch(items: List<Supplier>): Int {
        requireWritable()
        if (items.isEmpty()) return 0
        val session = activeSession()
        return session.write {
            var n = 0
            for (s in items) {
                val clean = s.copy(
                    name = s.name.trim(),
                    phone = s.phone.trim(),
                    address = s.address.trim(),
                    taxId = s.taxId.trim(),
                    notes = s.notes.trim(),
                    financialYearId = session.yearId
                )
                if (clean.id == 0L) insertSupplier(clean) else updateSupplier(clean)
                n++
            }
            n
        }
    }


    suspend fun addCategoryFull(name: String): String {
        requireWritable()
        val session = activeSession()
        val id = session.write {
            insertCategoryIgnore(ProductCategory(name = name.trim(), financialYearId = session.yearId))
        }
        return if (id == -1L) AppStrings.s(R.string.vm_cat_exists) else AppStrings.s(R.string.vm_cat_added)
    }

    suspend fun addCustomerFull(name: String, phone: String, address: String, taxId: String, notes: String): String {
        requireWritable()
        val session = activeSession()
        val id = session.write {
            insertCustomer(
                Customer(
                    name = name.trim(), phone = phone.trim(), address = address.trim(),
                    taxId = taxId.trim(), notes = notes.trim(), financialYearId = session.yearId
                )
            )
        }
        return if (id == -1L) "اسم الزبون موجود مسبقاً" else "تمت إضافة الزبون"
    }

    suspend fun updateCustomerFull(id: Long, name: String, phone: String, address: String, taxId: String, notes: String, dueDate: Long): String {
        requireWritable()
        activeSession().write {
            val c = customer(id) ?: error("الزبون غير موجود")
            updateCustomer(
                c.copy(
                    name = name.trim(), phone = phone.trim(), address = address.trim(),
                    taxId = taxId.trim(), notes = notes.trim(), dueDate = dueDate
                )
            )
        }
        return "تم تحديث الزبون"
    }

    suspend fun adjustCustomerDebtFull(id: Long, amount: Double, isPayment: Boolean): String {
        requireWritable()
        require(amount > 0) { "المبلغ يجب أن يكون أكبر من صفر" }
        activeSession().write {
            val c = customer(id) ?: error("الزبون غير موجود")
            val newDebt = if (isPayment) c.debt - amount else c.debt + amount
            updateCustomer(c.copy(debt = newDebt))
            if (isPayment) {
                insertCashEntry(
                    CashEntry(
                        date = System.currentTimeMillis(),
                        type = "CUSTOMER_PAYMENT",
                        label = "تحصيل دين: ${c.name}",
                        amount = amount,
                        financialYearId = c.financialYearId
                    )
                )
            }
        }
        return if (isPayment) "تم تسجيل الدفعة" else "تمت إضافة الدين"
    }

    suspend fun setOpeningBalanceFull(amount: Double): String {
        requireWritable()
        val session = activeSession()
        session.write {
            deleteOpening()
            insertCashEntry(
                CashEntry(
                    date = System.currentTimeMillis(),
                    type = "OPENING",
                    label = "الرصيد الافتتاحي",
                    amount = amount,
                    financialYearId = session.yearId
                )
            )
        }
        return "تم تعيين الرصيد الافتتاحي"
    }

    suspend fun addSupplierFull(name: String, phone: String, address: String, taxId: String, notes: String): String {
        requireWritable()
        val session = activeSession()
        val id = session.write {
            insertSupplier(
                Supplier(
                    name = name.trim(), phone = phone.trim(), address = address.trim(),
                    taxId = taxId.trim(), notes = notes.trim(), financialYearId = session.yearId
                )
            )
        }
        return if (id == -1L) AppStrings.s(R.string.vm_sup_exists) else AppStrings.s(R.string.vm_sup_added)
    }

    suspend fun updateSupplierFull(id: Long, name: String, phone: String, address: String, taxId: String, notes: String, dueDate: Long): String {
        requireWritable()
        activeSession().write {
            val s = supplier(id) ?: error("المورد غير موجود")
            updateSupplier(
                s.copy(
                    name = name.trim(), phone = phone.trim(), address = address.trim(),
                    taxId = taxId.trim(), notes = notes.trim(), dueDate = dueDate
                )
            )
        }
        return "تم تحديث المورد"
    }

    suspend fun adjustSupplierDebtFull(id: Long, amount: Double, isPayment: Boolean): String {
        requireWritable()
        require(amount > 0) { "المبلغ يجب أن يكون أكبر من صفر" }
        activeSession().write {
            val s = supplier(id) ?: error("المورد غير موجود")
            val newDebt = if (isPayment) s.debt - amount else s.debt + amount
            updateSupplier(s.copy(debt = newDebt))
            if (isPayment) {
                insertCashEntry(
                    CashEntry(
                        date = System.currentTimeMillis(),
                        type = "SUPPLIER_PAYMENT",
                        label = "تسديد دين: ${s.name}",
                        amount = -amount,
                        financialYearId = s.financialYearId
                    )
                )
            }
        }
        return if (isPayment) "تم تسجيل الدفعة" else "تمت إضافة الدين"
    }

    /**
     * Crash-safe staged restore. Every year database is fully written and verified
     * under a new immutable filename before master.db atomically switches mappings.
     * Old database files are retained as recovery copies; they are not deleted here.
     */
    suspend fun restoreSplit(s: Snapshot) {
        val years = s.financialYears
        require(years.isNotEmpty()) { "النسخة الاحتياطية لا تحتوي على سنوات مالية" }
        val yearIds = years.map { it.id }
        require(yearIds.all { it > 0L } && yearIds.toSet().size == yearIds.size) {
            "معرّفات السنوات المالية غير صالحة أو مكررة"
        }
        val yearIdSet = yearIds.toSet()
        require(s.appSettings.id == 1 && s.appSettings.activeYearId in yearIdSet) {
            "السنة النشطة في النسخة غير موجودة"
        }
        require(s.users.isNotEmpty() && s.users.any { it.role == UserRole.ADMIN }) {
            "النسخة لا تحتوي على حساب مدير؛ أوقفنا الاستعادة لتجنب قفل التطبيق"
        }
        require(s.users.all { it.id > 0L } && s.users.map { it.id }.toSet().size == s.users.size &&
            s.users.map { it.username.trim().lowercase() }.toSet().size == s.users.size) {
            "حسابات المستخدمين في النسخة غير صالحة أو مكررة"
        }
        require(years.map { it.label.trim().lowercase() }.toSet().size == years.size) {
            "أسماء السنوات المالية في النسخة مكررة"
        }
        require(s.products.all { it.financialYearId in yearIdSet } &&
            s.sales.all { it.financialYearId in yearIdSet } &&
            s.purchases.all { it.financialYearId in yearIdSet } &&
            s.expenses.all { it.financialYearId in yearIdSet } &&
            s.categories.all { it.financialYearId in yearIdSet } &&
            s.suppliers.all { it.financialYearId in yearIdSet } &&
            s.customers.all { it.financialYearId in yearIdSet } &&
            s.cashEntries.all { it.financialYearId in yearIdSet } &&
            s.adminAuditLogs.all { it.financialYearId in yearIdSet }) {
            "توجد سجلات مرتبطة بسنة مالية غير موجودة"
        }

        // Product/customer IDs are local to a year database; validate references
        // against the matching year, not against a global set of IDs.
        val productIdsByYear = s.products.groupBy { it.financialYearId }
            .mapValues { (_, rows) -> rows.map { it.id }.toSet() }
        val customerIdsByYear = s.customers.groupBy { it.financialYearId }
            .mapValues { (_, rows) -> rows.map { it.id }.toSet() }
        require(s.sales.all { sale ->
            (sale.productId == null || sale.productId in productIdsByYear[sale.financialYearId].orEmpty()) &&
                (sale.customerId == null || sale.customerId in customerIdsByYear[sale.financialYearId].orEmpty())
        } && s.purchases.all { purchase ->
            purchase.productId == null || purchase.productId in productIdsByYear[purchase.financialYearId].orEmpty()
        }) {
            "النسخة تحتوي على مراجع منتجات أو زبائن غير صالحة داخل السنة المالية"
        }

        val stagedFiles = mutableListOf<FinancialYearFile>()
        val createdStageNames = mutableListOf<String>()
        var committed = false
        try {
            // Prepare complete year databases without touching the currently active set.
            for (year in years) {
                val token = java.util.UUID.randomUUID().toString().replace("-", "")
                val fileName = "financial_year_${year.id}_restore_$token.db"
                check(!context.getDatabasePath(fileName).exists()) { "ملف استعادة مؤقت موجود مسبقاً" }
                createdStageNames += fileName
                val stagedDb = YearDataDatabase.open(context, fileName)
                try {
                    stagedDb.withTransaction {
                        val dao = stagedDb.data()
                        dao.clearAllYearData()
                        dao.putProducts(s.products.filter { it.financialYearId == year.id })
                        dao.putSales(s.sales.filter { it.financialYearId == year.id })
                        dao.putPurchases(s.purchases.filter { it.financialYearId == year.id })
                        dao.putExpenses(s.expenses.filter { it.financialYearId == year.id })
                        dao.putCategories(s.categories.filter { it.financialYearId == year.id })
                        dao.putSuppliers(s.suppliers.filter { it.financialYearId == year.id })
                        dao.putCustomers(s.customers.filter { it.financialYearId == year.id })
                        dao.putCashEntries(s.cashEntries.filter { it.financialYearId == year.id })
                    }
                    val dao = stagedDb.data()
                    check(dao.productCount() == s.products.count { it.financialYearId == year.id } &&
                        dao.saleCount() == s.sales.count { it.financialYearId == year.id } &&
                        dao.purchaseCount() == s.purchases.count { it.financialYearId == year.id } &&
                        dao.expenseCount() == s.expenses.count { it.financialYearId == year.id } &&
                        dao.categoryCount() == s.categories.count { it.financialYearId == year.id } &&
                        dao.supplierCount() == s.suppliers.count { it.financialYearId == year.id } &&
                        dao.customerCount() == s.customers.count { it.financialYearId == year.id } &&
                        dao.cashEntryCount() == s.cashEntries.count { it.financialYearId == year.id }) {
                        "فشل التحقق من بيانات السنة ${year.label} أثناء الاستعادة"
                    }
                } finally {
                    stagedDb.close()
                }
                stagedFiles += FinancialYearFile(year.id, fileName)
            }

            // Close cached handles before the atomic mapping switch in master.db.
            registry.closeAll()
            val masterDb = MasterDatabase.get(context)
            val masterDao = masterDb.masterDao()
            masterDb.withTransaction {
                masterDao.clearYears()
                masterDao.clearUsers()
                masterDao.clearAudit()
                masterDao.clearFiles()
                masterDao.clearJournal()
                masterDao.putYears(years)
                masterDao.putSettings(s.appSettings)
                masterDao.putUsers(s.users.map { it.copy(pin = PinSecurity.hashIfNeeded(it.pin)) })
                masterDao.putAudit(s.adminAuditLogs)
                masterDao.putFiles(stagedFiles)
                masterDao.putMigrationState(
                    SplitMigrationState(completed = true, completedAt = System.currentTimeMillis())
                )
            }
            committed = true
        } finally {
            if (!committed) {
                createdStageNames.forEach { fileName ->
                    runCatching { context.deleteDatabase(fileName) }
                }
            }
        }
    }

}

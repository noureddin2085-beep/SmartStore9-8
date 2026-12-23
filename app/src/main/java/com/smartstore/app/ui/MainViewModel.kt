package com.smartstore.app.ui
import com.smartstore.app.R
import com.smartstore.app.AppStrings

import com.smartstore.app.data.InvoiceLine
import com.smartstore.app.data.PurchaseLine

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smartstore.app.data.AppDatabase
import com.smartstore.app.data.AppRuntime
import com.smartstore.app.data.MasterRepository
import com.smartstore.app.data.YearDatabaseRegistry
import com.smartstore.app.data.YearDataDatabase
import com.smartstore.app.data.SplitStoreRepository
import com.smartstore.app.data.YearLifecycleCoordinator
import com.smartstore.app.data.FinancialYear
import com.smartstore.app.data.FinancialYearManager
import com.smartstore.app.data.AdminAuditLog
import com.smartstore.app.data.ProductCategory
import com.smartstore.app.data.Expense
import com.smartstore.app.data.Supplier
import com.smartstore.app.data.Customer
import com.smartstore.app.data.CashEntry
import com.smartstore.app.data.FinancialYearSecurity
import com.smartstore.app.data.ExcelExporter
import com.smartstore.app.data.BackupCodec
import com.smartstore.app.data.Product
import com.smartstore.app.data.Purchase
import com.smartstore.app.data.Sale
import com.smartstore.app.data.Snapshot
import com.smartstore.app.data.StoreRepository
import com.smartstore.app.data.UserAccount
import com.smartstore.app.data.UserRole
import com.smartstore.app.data.PinSecurity
import com.smartstore.app.data.AutoBackup
import com.smartstore.app.data.BackupCrypto
import com.smartstore.app.data.DebtAlerts
import com.smartstore.app.data.StockAlerts
import com.smartstore.app.data.AdminSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// HistoricalTotals extracted to ViewModelHelpers.kt

private const val LAST_SHARE_KEY = "last_external_share_ms"

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val runtime = AppRuntime.get(app)
    private val db = runtime.legacyDb
    private val repo = runtime.legacyStore
    private val yearManager = runtime.legacyYearManager
    private val master = runtime.masterRepository
    private val splitStore = runtime.splitStore
    private val lifecycle = runtime.lifecycle
    private val registry = runtime.registry
    private val prefs = app.getSharedPreferences("smartstore", Context.MODE_PRIVATE)
    private var dataBindingJob: Job? = null

    // Observations remain on the legacy database until split cutover completes; after cutover
    // they are rebound to master.db + the active year file (legacy file is never deleted).
    private val _products = MutableStateFlow<List<Product>>(emptyList())
    val products: StateFlow<List<Product>> = _products.asStateFlow()
    private val _sales = MutableStateFlow<List<Sale>>(emptyList())
    val sales: StateFlow<List<Sale>> = _sales.asStateFlow()
    private val _purchases = MutableStateFlow<List<Purchase>>(emptyList())
    val purchases: StateFlow<List<Purchase>> = _purchases.asStateFlow()
    private val _expenses = MutableStateFlow<List<Expense>>(emptyList())
    val expenses: StateFlow<List<Expense>> = _expenses.asStateFlow()
    private val _users = MutableStateFlow<List<UserAccount>>(emptyList())
    val users: StateFlow<List<UserAccount>> = _users.asStateFlow()
    private val _financialYears = MutableStateFlow<List<FinancialYear>>(emptyList())
    val financialYears: StateFlow<List<FinancialYear>> = _financialYears.asStateFlow()
    private val _activeYearId = MutableStateFlow(1L)
    val activeYearId: StateFlow<Long> = _activeYearId.asStateFlow()
    private val _adminAuditLogs = MutableStateFlow<List<AdminAuditLog>>(emptyList())
    val adminAuditLogs: StateFlow<List<AdminAuditLog>> = _adminAuditLogs.asStateFlow()
    private val _categories = MutableStateFlow<List<ProductCategory>>(emptyList())
    val categories: StateFlow<List<ProductCategory>> = _categories.asStateFlow()
    private val _suppliers = MutableStateFlow<List<Supplier>>(emptyList())
    val suppliers: StateFlow<List<Supplier>> = _suppliers.asStateFlow()
    private val _customers = MutableStateFlow<List<Customer>>(emptyList())
    val customers: StateFlow<List<Customer>> = _customers.asStateFlow()
    private val _cashEntries = MutableStateFlow<List<CashEntry>>(emptyList())
    val cashEntries: StateFlow<List<CashEntry>> = _cashEntries.asStateFlow()
    private val _historicalTotals = MutableStateFlow(HistoricalTotals())
    val historicalTotals: StateFlow<HistoricalTotals> = _historicalTotals.asStateFlow()
    private val _passwordManagerUnlocked = MutableStateFlow(false)
    val passwordManagerUnlocked: StateFlow<Boolean> = _passwordManagerUnlocked.asStateFlow()

    private val activeUserId = MutableStateFlow<Long>(prefs.getLong("active_user_id", -1L))

    val activeUser: StateFlow<UserAccount> = combine(users, activeUserId) { list, uid ->
        list.firstOrNull { it.id == uid }
            ?: list.firstOrNull { it.role == UserRole.ADMIN }
            ?: list.firstOrNull()
            ?: UserAccount.defaultsFor(UserRole.ADMIN, "أدمين", "000000")
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UserAccount.defaultsFor(UserRole.ADMIN, "أدمين", "000000"))

    // الجلسة: تبدأ مقفلة. لا يدخل التطبيق قبل اسم حساب وكلمة سر صحيحتين.
    private val _loggedInUserId = MutableStateFlow<Long?>(null)
    private val _loginError = MutableStateFlow<String?>(null)
    val loginError: StateFlow<String?> = _loginError.asStateFlow()

    val loggedInUser: StateFlow<UserAccount?> = combine(users, _loggedInUserId) { list, uid ->
        if (uid == null) null else list.firstOrNull { it.id == uid }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _darkMode = MutableStateFlow<Boolean?>(
        if (prefs.contains("dark")) prefs.getBoolean("dark", false) else null
    )
    val darkMode: StateFlow<Boolean?> = _darkMode.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    private val _autoBackupInfo = MutableStateFlow("")
    val autoBackupInfo: StateFlow<String> = _autoBackupInfo.asStateFlow()

    // False until the storage mode (legacy or split) is final. Login and every write wait for it,
    // so no change lands in the legacy database while the one-time migration is copying it.
    private val _storageReady = MutableStateFlow(false)
    val storageReady: StateFlow<Boolean> = _storageReady.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            repo.ensureDefaultUsers()
            val ready = runtime.ensureReady()
            if (ready) {
                val users = master.users()
                if (users.isEmpty()) {
                    master.saveUser(UserAccount.defaultsFor(UserRole.ADMIN, "أدمين", "000000"))
                    master.saveUser(UserAccount.defaultsFor(UserRole.SELLER, "بائع 1", "111111"))
                    master.saveUser(UserAccount.defaultsFor(UserRole.STOCK_MANAGER, "مسؤول المخزون", "222222"))
                }
            }
            bindDataSources(ready)
            _storageReady.value = true
            if (ready) {
                _messages.tryEmit(runtime.statusMessage.value ?: "تم تفعيل قواعد السنوات المنفصلة (V6.0)")
            } else {
                // Stay on legacy; migration may be retried next launch
                bindDataSources(false)
                runtime.statusMessage.value?.let { _messages.tryEmit(it) }
            }
            runAutoBackupIfDue()
            runCatching { StockAlerts.schedule(getApplication()) }
            runCatching { DebtAlerts.schedule(getApplication()) }
            runCatching { StockAlerts.check(getApplication()) }
        }
    }

    /** يتحقق من اسم الحساب وكلمة السر. النتيجة الخطأ في [loginError]. */
    private var failedLogins = prefs.getInt("failed_logins", 0)
    private var lockedUntilMs = prefs.getLong("locked_until_ms", 0L)

    private val maxBackupBytes = 25 * 1024 * 1024 // 25 MB safety cap

    private fun remainingLockoutSeconds(now: Long = System.currentTimeMillis()): Long =
        if (now < lockedUntilMs) ((lockedUntilMs - now) / 1000).coerceAtLeast(1) else 0L

    private fun recordAuthFailure(now: Long = System.currentTimeMillis()) {
        failedLogins++
        if (failedLogins >= 5) {
            val delaySec = minOf(30L * (1L shl minOf(failedLogins - 5, 6)), 1800L)
            lockedUntilMs = now + delaySec * 1000
        }
        prefs.edit()
            .putInt("failed_logins", failedLogins)
            .putLong("locked_until_ms", lockedUntilMs)
            .apply()
    }

    private fun resetAuthFailure() {
        failedLogins = 0
        lockedUntilMs = 0L
        prefs.edit()
            .putInt("failed_logins", 0)
            .putLong("locked_until_ms", 0L)
            .apply()
    }

    private fun requirePermission(allowed: Boolean, message: String = "ليست لديك صلاحية لتنفيذ هذه العملية") {
        check(allowed) { message }
    }

    private fun requireAdmin() {
        check(activeUser.value.role == UserRole.ADMIN) { "هذه العملية متاحة للمدير فقط" }
    }

    fun login(username: String, pin: String) {
        if (!_storageReady.value) { _loginError.value = "جاري تجهيز البيانات، انتظر لحظة"; return }
        val name = username.trim()
        val candidate = pin.trim()
        if (name.isEmpty()) { _loginError.value = "أدخل اسم الحساب"; return }
        if (candidate.isEmpty()) { _loginError.value = "أدخل كلمة السر"; return }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            if (now < lockedUntilMs) {
                val secs = ((lockedUntilMs - now) / 1000).coerceAtLeast(1)
                _loginError.value = "محاولات كثيرة، حاول بعد $secs ثانية"
                return@launch
            }
            val user = users.value.firstOrNull { it.username.equals(name, true) }
            if (user == null || !verifyUserPin(user, candidate)) {
                failedLogins++
                if (failedLogins >= 5) {
                    val delaySec = minOf(30L * (1L shl minOf(failedLogins - 5, 6)), 1800L)
                    lockedUntilMs = now + delaySec * 1000
                }
                prefs.edit()
                    .putInt("failed_logins", failedLogins)
                    .putLong("locked_until_ms", lockedUntilMs)
                    .apply()
                _loginError.value = "اسم الحساب أو كلمة السر غير صحيحة"
                return@launch
            }
            failedLogins = 0
            lockedUntilMs = 0L
            prefs.edit()
                .putInt("failed_logins", 0)
                .putLong("locked_until_ms", 0L)
                .apply()
            _loginError.value = null
            _passwordManagerUnlocked.value = false
            activeUserId.value = user.id
            prefs.edit().putLong("active_user_id", user.id).apply()
            _loggedInUserId.value = user.id
        }
    }

    fun logout() {
        _loggedInUserId.value = null
        _loginError.value = null
        _passwordManagerUnlocked.value = false
    }

    private suspend fun runAutoBackupIfDue() {
        val ctx = getApplication<Application>()
        runCatching { AutoBackup.schedule(ctx) }
        refreshAutoBackupInfo()
        if (!AutoBackup.isDue(ctx)) return
        runCatching {
            val snap = if (runtime.isSplit()) splitStore.snapshot() else repo.snapshot()
            AutoBackup.run(ctx, snap)
        }
        refreshAutoBackupInfo()
    }

    private val _shareInfo = MutableStateFlow("")
    val shareInfo: StateFlow<String> = _shareInfo.asStateFlow()

    fun markBackupShared() {
        prefs.edit().putLong(LAST_SHARE_KEY, System.currentTimeMillis()).apply()
        refreshShareInfo()
    }

    fun refreshShareInfo() {
        val last = prefs.getLong(LAST_SHARE_KEY, 0L)
        _shareInfo.value = if (last == 0L) {
            tr("لم تُرسل أي نسخة خارج الهاتف بعد")
        } else {
            val days = ((System.currentTimeMillis() - last) / 86_400_000L).toInt()
            if (days >= 7) tr("آخر إرسال خارج الهاتف منذ {0} يوم، أرسل نسخة جديدة", days)
            else tr("آخر إرسال خارج الهاتف منذ {0} يوم", days)
        }
    }

    fun refreshAutoBackupInfo() {
        refreshShareInfo()
        val ctx = getApplication<Application>()
        val at = AutoBackup.lastRunAt(ctx)
        val file = AutoBackup.latest(ctx)
        _autoBackupInfo.value = if (at == 0L || file == null) ""
        else "${dateText(at)} • ${(file.length() / 1024).coerceAtLeast(1)} KB"
    }

    fun runAutoBackupNow() = safe {
        val ctx = getApplication<Application>()
        val snap = if (runtime.isSplit()) splitStore.snapshot() else repo.snapshot()
        AutoBackup.run(ctx, snap)
        refreshAutoBackupInfo()
        tr("تم إنشاء نسخة احتياطية مشفّرة")
    }

    fun restoreLatestAutoBackup() = safe {
        val ctx = getApplication<Application>()
        val file = AutoBackup.latest(ctx) ?: error(tr("لا توجد نسخة تلقائية بعد"))
        val snapshot = withContext(Dispatchers.IO) { AutoBackup.read(ctx, file) }
        if (runtime.isSplit()) {
            dataBindingJob?.cancelAndJoin()
            splitStore.restoreSplit(snapshot)
            _loggedInUserId.value = null
            _passwordManagerUnlocked.value = false
            bindDataSources(true)
        } else {
            requireWritableYear()
            repo.restore(snapshot)
        }
        tr("تمت الاستعادة من النسخة التلقائية")
    }

    private fun bindDataSources(split: Boolean) {
        // Rebinding must cancel the previous observers. In split mode, changing the
        // active financial year also cancels all observers for the previous year.
        dataBindingJob?.cancel()
        dataBindingJob = viewModelScope.launch {
            coroutineScope {
                launch {
                    if (split) master.observeUsers().collect { _users.value = it }
                    else db.userDao().observeAll().collect { _users.value = it }
                }
                launch {
                    if (split) master.observeFinancialYears().collect { _financialYears.value = it }
                    else db.financialYearDao().observeAll().collect { _financialYears.value = it }
                }
                launch {
                    if (split) {
                        master.observeSettings().collect { settings ->
                            _activeYearId.value = settings?.activeYearId ?: 1L
                        }
                    } else {
                        db.appSettingsDao().observeActiveYearId().collect { id ->
                            if (id != null) _activeYearId.value = id
                        }
                    }
                }
                launch {
                    if (split) master.observeAuditLog().collect { _adminAuditLogs.value = it }
                    else db.adminAuditDao().observeAll().collect { _adminAuditLogs.value = it }
                }
                launch {
                    activeYearId.collectLatest { yearId ->
                        coroutineScope {
                            if (split) {
                                try {
                                    val session = registry.session(yearId)
                                    launch { session.observeProducts().collect { _products.value = it } }
                                    launch { session.observeSales().collect { _sales.value = it } }
                                    launch { session.observePurchases().collect { _purchases.value = it } }
                                    launch { session.observeExpenses().collect { _expenses.value = it } }
                                    launch { session.observeCategories().collect { _categories.value = it } }
                                    launch { session.observeSuppliers().collect { _suppliers.value = it } }
                                    launch { session.observeCustomers().collect { _customers.value = it } }
                                    launch { session.observeCashEntries().collect { _cashEntries.value = it } }
                                } catch (e: Exception) {
                                    _messages.tryEmit(e.message ?: "تعذر فتح قاعدة السنة")
                                }
                            } else {
                                launch { db.productDao().observeAll().collect { _products.value = it } }
                                launch { db.saleDao().observeAll().collect { _sales.value = it } }
                                launch { db.purchaseDao().observeAll().collect { _purchases.value = it } }
                                launch { db.expenseDao().observeAll().collect { _expenses.value = it } }
                                launch { db.categoryDao().observeForYear(yearId).collect { _categories.value = it } }
                                launch { db.supplierDao().observeForYear(yearId).collect { _suppliers.value = it } }
                                launch { db.customerDao().observeForYear(yearId).collect { _customers.value = it } }
                                launch { db.cashDao().observeForYear(yearId).collect { _cashEntries.value = it } }
                            }
                        }
                    }
                }
                launch {
                    if (split) {
                        master.observeFinancialYears().flatMapLatest { years ->
                            val yearFlows = years.mapNotNull { year ->
                                runCatching {
                                    val session = registry.session(year.id)
                                    combine(
                                        session.observeSales(),
                                        session.observePurchases(),
                                        session.observeExpenses()
                                    ) { yearSales, yearPurchases, yearExpenses ->
                                        val revenue = yearSales.sumOf { it.amount }
                                        val cost = yearSales.sumOf { it.qty * it.unitCost }
                                        HistoricalTotals(
                                            salesRevenue = revenue,
                                            purchaseTotal = yearPurchases.sumOf { it.amount },
                                            expenseTotal = yearExpenses.sumOf { it.amount },
                                            netProfit = revenue - cost - yearExpenses.sumOf { it.amount }
                                        )
                                    }
                                }.getOrNull()
                            }
                            if (yearFlows.isEmpty()) {
                                flowOf(HistoricalTotals())
                            } else {
                                combine(yearFlows) { totals ->
                                    HistoricalTotals(
                                        salesRevenue = totals.sumOf { it.salesRevenue },
                                        purchaseTotal = totals.sumOf { it.purchaseTotal },
                                        expenseTotal = totals.sumOf { it.expenseTotal },
                                        netProfit = totals.sumOf { it.netProfit }
                                    )
                                }
                            }
                        }.collect { _historicalTotals.value = it }
                    } else {
                        combine(
                            db.saleDao().observeAllYears(),
                            db.purchaseDao().observeAllYears(),
                            db.expenseDao().observeAllYears()
                        ) { salesAll, purchasesAll, expensesAll ->
                            val revenue = salesAll.sumOf { it.amount }
                            val cost = salesAll.sumOf { it.qty * it.unitCost }
                            val expenseTotal = expensesAll.sumOf { it.amount }
                            HistoricalTotals(
                                revenue, purchasesAll.sumOf { it.amount }, expenseTotal,
                                revenue - cost - expenseTotal
                            )
                        }.collect { _historicalTotals.value = it }
                    }
                }
            }
        }
    }


    fun toggleDark(current: Boolean) {
        _darkMode.value = !current
        prefs.edit().putBoolean("dark", !current).apply()
    }

    fun verifyUserPin(user: UserAccount, candidate: String): Boolean {
        val now = System.currentTimeMillis()
        if (remainingLockoutSeconds(now) > 0L) return false
        val valid = PinSecurity.verify(candidate.trim(), user.pin)
        if (!valid) {
            recordAuthFailure(now)
            return false
        }
        resetAuthFailure()
        if (!PinSecurity.isHashed(user.pin)) {
            viewModelScope.launch {
                if (runtime.isSplit()) master.upgradeUserPin(user, candidate)
                else db.userDao().update(user.copy(pin = PinSecurity.hash(candidate.trim())))
            }
        }
        return true
    }

    fun switchUser(user: UserAccount) {
        _passwordManagerUnlocked.value = false
        activeUserId.value = user.id
        prefs.edit().putLong("active_user_id", user.id).apply()
        viewModelScope.launch {
            _messages.emit(AppStrings.s(R.string.vm_switched, user.username, AppStrings.s(user.role.labelRes)))
        }
    }

    private fun safe(block: suspend () -> String) {
        viewModelScope.launch {
            val msg = try { block() } catch (e: Exception) { e.message ?: AppStrings.s(R.string.app_err_unknown) }
            _messages.emit(msg)
        }
    }

    fun saveUser(u: UserAccount) = safe {
        requirePermission(activeUser.value.canManageUsers || activeUser.value.role == UserRole.ADMIN)
        require(u.username.isNotBlank()) { AppStrings.s(R.string.users_err_name) }
        require(u.pin.length >= 6) { AppStrings.s(R.string.users_err_pin) }
        val exists = users.value.any { it.username.equals(u.username.trim(), true) && it.id != u.id }
        if (exists) return@safe AppStrings.s(R.string.vm_user_exists)
        val clean = u.copy(username = u.username.trim(), pin = PinSecurity.hash(u.pin.trim()))
        if (runtime.isSplit()) {
            val newId = master.saveUser(clean)
            if (clean.id == 0L && activeUserId.value == -1L) {
                activeUserId.value = newId
                prefs.edit().putLong("active_user_id", newId).apply()
            }
        } else if (clean.id == 0L) {
            val newId = db.userDao().insert(clean)
            if (activeUserId.value == -1L) {
                activeUserId.value = newId
                prefs.edit().putLong("active_user_id", newId).apply()
            }
        } else {
            db.userDao().update(clean)
        }
        AppStrings.s(R.string.vm_user_saved)
    }

    fun deleteUser(u: UserAccount) = safe {
        requirePermission(activeUser.value.canManageUsers || activeUser.value.role == UserRole.ADMIN)
        val all = users.value
        require(all.size > 1) { AppStrings.s(R.string.err_keep_one_user) }
        if (u.role == UserRole.ADMIN && all.count { it.role == UserRole.ADMIN } <= 1) {
            error(AppStrings.s(R.string.err_last_admin))
        }
        if (runtime.isSplit()) master.deleteUser(u.id) else db.userDao().delete(u)
        if (activeUser.value.id == u.id) {
            val fallback = all.firstOrNull { it.id != u.id }
            if (fallback != null) {
                activeUserId.value = fallback.id
                prefs.edit().putLong("active_user_id", fallback.id).apply()
            }
        }
        AppStrings.s(R.string.vm_user_deleted)
    }

    private suspend fun auditProduct(action: String, p: Product) {
        val entry = AdminAuditLog(
            financialYearId = p.financialYearId,
            username = activeUser.value.username,
            accessMethod = "USER",
            action = "$action: ${p.name} | qté=${p.qty} | prix=${p.price}"
        )
        if (runtime.isSplit()) master.recordAudit(entry) else db.adminAuditDao().insert(entry)
    }

    fun saveProduct(p: Product) = safe {
        if (runtime.isSplit()) {
            val msg = splitStore.saveProductFull(p)
            auditProduct("SAVE_PRODUCT", p)
            return@safe msg
        }
        val writableYearId = requireWritableYear()
        val exists = products.value.any { it.name.equals(p.name, true) && it.id != p.id }
        if (exists) return@safe AppStrings.s(R.string.vm_product_exists)
        val normalizedSku = p.sku.trim()
        if (normalizedSku.isNotEmpty()) {
            val duplicateSku = db.productDao().getBySku(normalizedSku)
            if (duplicateSku != null && duplicateSku.id != p.id) return@safe AppStrings.s(R.string.vm_sku_used)
        }
        val clean = p.copy(name = p.name.trim(), sku = normalizedSku, category = p.category.trim().ifEmpty { "عام" }, financialYearId = writableYearId)
        if (clean.id == 0L) repo.insertNewProductWithPurchase(clean) else db.productDao().update(clean)
        auditProduct("SAVE_PRODUCT", clean)
        AppStrings.s(R.string.vm_product_saved)
    }

    fun deleteProduct(p: Product) = safe {
        if (runtime.isSplit()) {
            splitStore.deleteProductFull(p)
        } else {
            requireWritableYear()
            db.productDao().delete(p)
        }
        auditProduct("DELETE_PRODUCT", p)
        AppStrings.s(R.string.vm_product_deleted)
    }

    /**
     * Import Center — commit mapped product rows.
     * [onDuplicate]: "update" | "skip"
     * Returns a human-readable summary message.
     */
    fun importProductsFromSheet(
        headers: List<String>,
        dataRows: List<List<String>>,
        mapping: com.smartstore.app.data.ProductImportEngine.Mapping,
        onDuplicate: String = "update"
    ) = safe {
        requirePermission(activeUser.value.canAccessBackup || activeUser.value.role == UserRole.ADMIN)
        require(runtime.isSplit()) { "الاستيراد متاح بعد تفعيل قاعدة البيانات المنفصلة" }
        val existing = splitStore.products()
        val byName = existing.associateBy { it.name.trim().lowercase() }
        val bySku = existing.filter { it.sku.isNotBlank() }.associateBy { it.sku.trim().lowercase() }

        val toWrite = mutableListOf<Product>()
        val engine = com.smartstore.app.data.ProductImportEngine
        val result = engine.commit(
            headers, dataRows, mapping, byName, bySku, onDuplicate
        ) { product ->
            toWrite.add(product)
        }
        // Persist in one batch transaction
        if (toWrite.isNotEmpty()) {
            splitStore.importProductsBatch(toWrite)
        }
        // Refresh observers
        /* refresh via existing flows */ Unit
        buildString {
            append("تم الاستيراد: ")
            append("${result.inserted} جديد")
            append("، ${result.updated} محدّث")
            if (result.skipped > 0) append("، ${result.skipped} متجاوز")
            if (result.issues.isNotEmpty()) append(" — ${result.issues.size} تنبيه")
        }
    }


    fun importCustomersFromSheet(
        headers: List<String>,
        dataRows: List<List<String>>,
        mapping: com.smartstore.app.data.ContactImportEngine.Mapping,
        onDuplicate: String = "update"
    ) = safe {
        requirePermission(activeUser.value.canAccessBackup || activeUser.value.role == UserRole.ADMIN)
        require(runtime.isSplit()) { "الاستيراد متاح بعد تفعيل قاعدة البيانات المنفصلة" }
        val existing = splitStore.customers()
        val byName = existing.associate { it.name.trim().lowercase() to (it.id to it.debt) }
        val toWrite = mutableListOf<Customer>()
        val engine = com.smartstore.app.data.ContactImportEngine
        val result = engine.commit(headers, dataRows, mapping, byName, onDuplicate) { id, name, phone, address, taxId, notes, debt ->
            toWrite.add(
                Customer(
                    id = id,
                    name = name,
                    phone = phone,
                    address = address,
                    taxId = taxId,
                    notes = notes,
                    debt = debt
                )
            )
        }
        if (toWrite.isNotEmpty()) splitStore.importCustomersBatch(toWrite)
        buildString {
            append("زبائن: ")
            append("${result.inserted} جديد، ${result.updated} محدّث")
            if (result.skipped > 0) append("، ${result.skipped} متجاوز")
        }
    }

    fun importSuppliersFromSheet(
        headers: List<String>,
        dataRows: List<List<String>>,
        mapping: com.smartstore.app.data.ContactImportEngine.Mapping,
        onDuplicate: String = "update"
    ) = safe {
        requirePermission(activeUser.value.canAccessBackup || activeUser.value.role == UserRole.ADMIN)
        require(runtime.isSplit()) { "الاستيراد متاح بعد تفعيل قاعدة البيانات المنفصلة" }
        val existing = splitStore.suppliers()
        val byName = existing.associate { it.name.trim().lowercase() to (it.id to it.debt) }
        val toWrite = mutableListOf<Supplier>()
        val engine = com.smartstore.app.data.ContactImportEngine
        val result = engine.commit(headers, dataRows, mapping, byName, onDuplicate) { id, name, phone, address, taxId, notes, debt ->
            toWrite.add(
                Supplier(
                    id = id,
                    name = name,
                    phone = phone,
                    address = address,
                    taxId = taxId,
                    notes = notes,
                    debt = debt
                )
            )
        }
        if (toWrite.isNotEmpty()) splitStore.importSuppliersBatch(toWrite)
        buildString {
            append("موردون: ")
            append("${result.inserted} جديد، ${result.updated} محدّث")
            if (result.skipped > 0) append("، ${result.skipped} متجاوز")
        }
    }


    fun recordSale(productId: Long, qty: Int, price: Double, note: String) = safe {
        if (runtime.isSplit()) splitStore.recordSale(productId, qty, price, note)
        else repo.recordSale(productId, qty, price, note)
        AppStrings.s(R.string.vm_sale_done)
    }

    fun cancelSale(s: Sale) = safe {
        if (runtime.isSplit()) splitStore.cancelSale(s) else repo.cancelSale(s)
        AppStrings.s(R.string.vm_sale_cancelled)
    }

    fun recordPurchase(productId: Long, qty: Int, cost: Double, supplier: String) = safe {
        if (runtime.isSplit()) splitStore.recordPurchase(productId, qty, cost, supplier)
        else repo.recordPurchase(productId, qty, cost, supplier)
        AppStrings.s(R.string.vm_purchase_done)
    }

    /** حفظ الفاتورة كاملة؛ تعيد onDone(true) عند النجاح لتفريغ القائمة في الشاشة */
    fun recordSaleBatch(lines: List<InvoiceLine>, note: String, customerId: Long?, paid: Double?, withInvoice: Boolean, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = try {
                if (runtime.isSplit()) {
                    val c = customerId?.let { id ->
                        registry.activeSession().read { customer(id) }
                    }
                    splitStore.recordSaleBatch(lines, note, c, paid, withInvoice)
                } else {
                    val c = customerId?.let { db.customerDao().getById(it) }
                    repo.recordSaleBatch(lines, note, c, paid, withInvoice)
                }
                _messages.emit(AppStrings.s(R.string.vm_sale_batch_done, lines.size))
                true
            } catch (e: Exception) {
                _messages.emit(e.message ?: AppStrings.s(R.string.app_err_unknown))
                false
            }
            onDone(ok)
        }
    }

    fun recordPurchaseBatch(lines: List<PurchaseLine>, supplier: String, paid: Double?, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = try {
                if (runtime.isSplit()) splitStore.recordPurchaseBatch(lines, supplier, paid)
                else repo.recordPurchaseBatch(lines, supplier, paid)
                _messages.emit(AppStrings.s(R.string.vm_purchase_batch_done, lines.size))
                true
            } catch (e: Exception) {
                _messages.emit(e.message ?: AppStrings.s(R.string.app_err_unknown))
                false
            }
            onDone(ok)
        }
    }

    fun cancelPurchase(p: Purchase) = safe {
        if (runtime.isSplit()) splitStore.cancelPurchase(p) else repo.cancelPurchase(p)
        AppStrings.s(R.string.vm_purchase_cancelled)
    }

    fun recordExpense(title: String, category: String, amount: Double, note: String) = safe {
        if (runtime.isSplit()) splitStore.recordExpense(title, category, amount, note)
        else repo.recordExpense(title, category, amount, note)
        AppStrings.s(R.string.vm_expense_done)
    }

    /** تصدير نسخة مشفّرة بكلمة سر يمكن فتحها على هاتف جديد. */
    fun exportEncryptedTo(uri: Uri, password: String) = safe {
        requirePermission(activeUser.value.canAccessBackup || activeUser.value.role == UserRole.ADMIN)
        require(password.length >= BackupCrypto.MIN_PASSPHRASE_LENGTH) { "كلمة السر يجب أن تكون ${BackupCrypto.MIN_PASSPHRASE_LENGTH} أحرف على الأقل" }
        val snap = withContext(Dispatchers.IO) {
            if (runtime.isSplit()) splitStore.snapshot() else repo.snapshot()
        }
        val json = BackupCodec.encode(snap).toByteArray(Charsets.UTF_8)
        val encrypted = withContext(Dispatchers.Default) { BackupCrypto.encryptWithPassphrase(json, password) }
        withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openOutputStream(uri)?.use {
                it.write(encrypted)
            } ?: error(AppStrings.s(R.string.err_file_create))
        }
        AppStrings.s(R.string.vm_backup_exported)
    }

    /** استيراد نسخة محمية بكلمة سر. */
    fun importEncryptedFrom(uri: Uri, password: String) = safe {
        requirePermission(activeUser.value.canAccessBackup || activeUser.value.role == UserRole.ADMIN)
        require(password.isNotEmpty()) { "أدخل كلمة سر النسخة" }
        val snapshot: Snapshot = withContext(Dispatchers.IO) {
            val app = getApplication<Application>()
            val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error(AppStrings.s(R.string.err_file_read))
            require(BackupCrypto.isPassphraseEncrypted(bytes)) { "هذا الملف ليس نسخة محمية بكلمة سر" }
            val plain = BackupCrypto.decryptWithPassphrase(bytes, password)
            BackupCodec.decode(String(plain, Charsets.UTF_8))
        }
        if (runtime.isSplit()) {
            dataBindingJob?.cancelAndJoin()
            splitStore.restoreSplit(snapshot)
            _loggedInUserId.value = null
            _passwordManagerUnlocked.value = false
            bindDataSources(true)
        } else {
            requireWritableYear()
            repo.restore(snapshot)
        }
        AppStrings.s(R.string.vm_restored)
    }

    /** مرتجع جزئي لبند بيع. */
    fun returnSaleLine(sale: Sale, qty: Int, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = try {
                if (runtime.isSplit()) splitStore.returnSaleLine(sale, qty) else repo.returnSaleLine(sale, qty)
                _messages.emit("تم تسجيل المرتجع ($qty قطعة)")
                runCatching { StockAlerts.check(getApplication()) }
                true
            } catch (e: Exception) {
                _messages.emit(e.message ?: AppStrings.s(R.string.app_err_unknown))
                false
            }
            onDone(ok)
        }
    }

    /** بداية الدوام: يسجّل المبلغ المعدود عند البداية ويعدّل الصندوق إليه. */
    fun startShift(expected: Double, counted: Double) = safe {
        if (runtime.isSplit()) splitStore.recordShiftStart(expected, counted)
        else repo.recordShiftStart(expected, counted)
        "تم تسجيل بداية الدوام"
    }

    /** تقفيل اليوم: يسجّل فرق الصندوق. */
    fun closeDay(expected: Double, counted: Double) = safe {
        if (runtime.isSplit()) splitStore.recordDayClose(expected, counted)
        else repo.recordDayClose(expected, counted)
        "تم تقفيل اليوم"
    }

    fun saveSyncSettings(url: String, token: String) {
        AdminSync.save(getApplication(), url, token)
        _messages.tryEmit("تم حفظ إعدادات المزامنة")
    }

    fun syncNow() = safe {
        AdminSync.push(getApplication(), sales.value)
    }

    fun exportTo(uri: Uri) = safe {
        requirePermission(activeUser.value.canAccessBackup || activeUser.value.role == UserRole.ADMIN)
        val snap = if (runtime.isSplit()) splitStore.snapshot() else repo.snapshot()
        val json = BackupCodec.encode(snap)
        withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openOutputStream(uri)?.use {
                it.write(json.toByteArray(Charsets.UTF_8))
            } ?: error(AppStrings.s(R.string.err_file_create))
        }
        AppStrings.s(R.string.vm_backup_exported)
    }

    fun exportExcel(uri: Uri) = safe {
        val snapshot = withContext(Dispatchers.IO) {
            if (runtime.isSplit()) splitStore.snapshot() else repo.snapshot()
        }
        withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openOutputStream(uri)?.use {
                ExcelExporter.write(it, snapshot)
            } ?: error(AppStrings.s(R.string.err_excel_create))
        }
        AppStrings.s(R.string.vm_excel_exported)
    }

    fun importFrom(uri: Uri) = safe {
        requirePermission(activeUser.value.canAccessBackup || activeUser.value.role == UserRole.ADMIN)
        val snapshot: Snapshot = withContext(Dispatchers.IO) {
            val app = getApplication<Application>()
            val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error(AppStrings.s(R.string.err_file_read))
            require(bytes.size <= maxBackupBytes) { "حجم ملف النسخة الاحتياطية كبير جداً" }
            val plain = if (BackupCrypto.isEncrypted(bytes)) BackupCrypto.decrypt(bytes) else bytes
            BackupCodec.decode(String(plain, Charsets.UTF_8))
        }
        if (runtime.isSplit()) {
            dataBindingJob?.cancelAndJoin()
            splitStore.restoreSplit(snapshot)
            _loggedInUserId.value = null
            _passwordManagerUnlocked.value = false
            bindDataSources(true)
        } else {
            requireWritableYear()
            repo.restore(snapshot)
        }
        AppStrings.s(R.string.vm_restored)
    }

    private suspend fun requireWritableYear(): Long {
        if (runtime.isSplit()) {
            val settings = master.settings() ?: error(AppStrings.s(R.string.err_year_missing))
            val year = master.financialYear(settings.activeYearId)
                ?: error(AppStrings.s(R.string.err_year_missing))
            check(!year.isClosed) { AppStrings.s(R.string.err_year_archived) }
            return year.id
        }
        val yearId = db.appSettingsDao().get()?.activeYearId ?: 1L
        val year = db.financialYearDao().get(yearId) ?: error(AppStrings.s(R.string.err_year_missing))
        check(!year.isClosed) { AppStrings.s(R.string.err_year_archived) }
        return yearId
    }

    fun setMasterPassword(password: String) = safe {
        requireAdmin()
        if (runtime.isSplit()) master.setMasterPassword(password, activeUser.value.username)
        else yearManager.setMasterPassword(password, activeUser.value.username)
        AppStrings.s(R.string.vm_master_set)
    }

    fun setYearPassword(yearId: Long, password: String, masterPassword: String) = safe {
        requireAdmin()
        if (runtime.isSplit()) master.setYearPassword(yearId, password, masterPassword, activeUser.value.username)
        else yearManager.setYearPassword(yearId, password, masterPassword, activeUser.value.username)
        AppStrings.s(R.string.vm_year_pwd_set)
    }

    fun openFinancialYear(yearId: Long, password: String) = safe {
        val waitSec = remainingLockoutSeconds()
        check(waitSec == 0L) { "محاولات كثيرة، حاول بعد $waitSec ثانية" }
        try {
            val msg = if (runtime.isSplit()) master.openYear(yearId, password, activeUser.value.username)
            else yearManager.openYear(yearId, password, activeUser.value.username)
            resetAuthFailure()
            msg
        } catch (e: Exception) {
            recordAuthFailure()
            throw e
        }
    }

    fun unlockPasswordManager(masterPassword: String) = safe {
        requireAdmin()
        val waitSec = remainingLockoutSeconds()
        check(waitSec == 0L) { "محاولات كثيرة، حاول بعد $waitSec ثانية" }
        if (runtime.isSplit()) {
            val settings = try {
                master.verifyMasterPassword(masterPassword).also { resetAuthFailure() }
            } catch (e: Exception) {
                recordAuthFailure()
                throw e
            }
            _passwordManagerUnlocked.value = true
            master.recordAudit(
                AdminAuditLog(
                    financialYearId = settings.activeYearId,
                    username = activeUser.value.username,
                    accessMethod = "MASTER_PASSWORD",
                    action = "OPEN_PASSWORD_MANAGER"
                )
            )
        } else {
            val settings = db.appSettingsDao().get() ?: error(AppStrings.s(R.string.err_settings_missing))
            val ok = settings.masterPasswordHash.isNotBlank() && FinancialYearSecurity.verify(masterPassword, settings.masterPasswordHash)
            if (!ok) { recordAuthFailure(); error(AppStrings.s(R.string.err_master_wrong)) }
            resetAuthFailure()
            _passwordManagerUnlocked.value = true
            db.adminAuditDao().insert(AdminAuditLog(
                financialYearId = settings.activeYearId,
                username = activeUser.value.username,
                accessMethod = "MASTER_PASSWORD",
                action = "OPEN_PASSWORD_MANAGER"
            ))
        }
        AppStrings.s(R.string.vm_pm_unlocked)
    }

    fun lockPasswordManager() { _passwordManagerUnlocked.value = false }

    fun renameFinancialYear(yearId: Long, label: String, masterPassword: String) = safe {
        requireAdmin()
        if (runtime.isSplit()) master.renameYear(yearId, label, masterPassword, activeUser.value.username)
        else yearManager.renameYear(yearId, label, masterPassword, activeUser.value.username)
        AppStrings.s(R.string.vm_year_renamed)
    }

    fun resetYearPassword(yearId: Long, newPassword: String, masterPassword: String) = safe {
        requireAdmin()
        if (runtime.isSplit()) master.resetYearPassword(yearId, newPassword, masterPassword, activeUser.value.username)
        else yearManager.resetYearPassword(yearId, newPassword, masterPassword, activeUser.value.username)
        AppStrings.s(R.string.vm_year_pwd_reset)
    }

    fun createNextFinancialYear(masterPassword: String, newYearLabel: String, newYearPassword: String) = safe {
        requireAdmin()
        val id = if (runtime.isSplit()) {
            lifecycle.closeAndCarry(masterPassword, newYearLabel, newYearPassword, activeUser.value.username)
        } else {
            yearManager.closeAndCreateNextYear(masterPassword, newYearLabel, newYearPassword, activeUser.value.username)
        }
        AppStrings.s(R.string.vm_year_closed, financialYears.value.firstOrNull { it.id == id }?.label ?: newYearLabel)
    }

    fun addCategory(name: String) = safe {
        if (runtime.isSplit()) return@safe splitStore.addCategoryFull(name)
        val yearId = requireWritableYear()
        require(name.isNotBlank()) { AppStrings.s(R.string.err_cat_name) }
        val id = db.categoryDao().insert(ProductCategory(name = name.trim(), financialYearId = yearId))
        if (id == -1L) AppStrings.s(R.string.vm_cat_exists) else AppStrings.s(R.string.vm_cat_added)
    }

    fun addCustomer(name: String, phone: String, address: String, taxId: String, notes: String) = safe {
        if (runtime.isSplit()) return@safe splitStore.addCustomerFull(name, phone, address, taxId, notes)
        val yearId = requireWritableYear()
        require(name.isNotBlank()) { "اسم الزبون مطلوب" }
        val id = db.customerDao().insert(Customer(name = name.trim(), phone = phone.trim(), address = address.trim(), taxId = taxId.trim(), notes = notes.trim(), financialYearId = yearId))
        if (id == -1L) "اسم الزبون موجود مسبقاً" else "تمت إضافة الزبون"
    }

    fun updateCustomer(id: Long, name: String, phone: String, address: String, taxId: String, notes: String, dueText: String = "") = safe {
        if (runtime.isSplit()) return@safe splitStore.updateCustomerFull(id, name, phone, address, taxId, notes, parseDue(dueText))
        requireWritableYear()
        require(name.isNotBlank()) { "اسم الزبون مطلوب" }
        val c = db.customerDao().getById(id) ?: error("الزبون غير موجود")
        db.customerDao().update(c.copy(name = name.trim(), phone = phone.trim(), address = address.trim(), taxId = taxId.trim(), notes = notes.trim(), dueDate = parseDue(dueText)))
        "تم تحديث الزبون"
    }

    /** isPayment = true: تسديد دفعة (ينقص الدين)، false: إضافة دين */
    fun adjustCustomerDebt(id: Long, amount: Double, isPayment: Boolean) = safe {
        if (runtime.isSplit()) return@safe splitStore.adjustCustomerDebtFull(id, amount, isPayment)
        requireWritableYear()
        require(amount > 0) { "المبلغ يجب أن يكون أكبر من صفر" }
        val c = db.customerDao().getById(id) ?: error("الزبون غير موجود")
        val newDebt = if (isPayment) c.debt - amount else c.debt + amount
        db.customerDao().update(c.copy(debt = newDebt))
        if (isPayment) db.cashDao().insert(CashEntry(date = System.currentTimeMillis(), type = "CUSTOMER_PAYMENT", label = "تحصيل دين: ${c.name}", amount = amount, financialYearId = c.financialYearId))
        if (isPayment) "تم تسجيل الدفعة" else "تمت إضافة الدين"
    }

    fun setOpeningBalance(amount: Double) = safe {
        if (runtime.isSplit()) return@safe splitStore.setOpeningBalanceFull(amount)
        val yearId = requireWritableYear()
        db.cashDao().deleteOpening(yearId)
        db.cashDao().insert(CashEntry(date = System.currentTimeMillis(), type = "OPENING", label = "الرصيد الافتتاحي", amount = amount, financialYearId = yearId))
        "تم تعيين الرصيد الافتتاحي"
    }

    fun addSupplier(name: String, phone: String, address: String, taxId: String = "", notes: String = "") = safe {
        if (runtime.isSplit()) return@safe splitStore.addSupplierFull(name, phone, address, taxId, notes)
        val yearId = requireWritableYear()
        require(name.isNotBlank()) { AppStrings.s(R.string.err_sup_name) }
        val id = db.supplierDao().insert(Supplier(name = name.trim(), phone = phone.trim(), address = address.trim(), taxId = taxId.trim(), notes = notes.trim(), financialYearId = yearId))
        if (id == -1L) AppStrings.s(R.string.vm_sup_exists) else AppStrings.s(R.string.vm_sup_added)
    }

    fun updateSupplier(id: Long, name: String, phone: String, address: String, taxId: String, notes: String, dueText: String = "") = safe {
        if (runtime.isSplit()) return@safe splitStore.updateSupplierFull(id, name, phone, address, taxId, notes, parseDue(dueText))
        requireWritableYear()
        require(name.isNotBlank()) { AppStrings.s(R.string.err_sup_name) }
        val s = db.supplierDao().getById(id) ?: error("المورد غير موجود")
        db.supplierDao().update(s.copy(name = name.trim(), phone = phone.trim(), address = address.trim(), taxId = taxId.trim(), notes = notes.trim(), dueDate = parseDue(dueText)))
        "تم تحديث المورد"
    }

    /** isPayment = true: تسديد دفعة (ينقص الدين)، false: إضافة دين (يزيد) */
    fun adjustSupplierDebt(id: Long, amount: Double, isPayment: Boolean) = safe {
        if (runtime.isSplit()) return@safe splitStore.adjustSupplierDebtFull(id, amount, isPayment)
        requireWritableYear()
        require(amount > 0) { "المبلغ يجب أن يكون أكبر من صفر" }
        val s = db.supplierDao().getById(id) ?: error("المورد غير موجود")
        val newDebt = if (isPayment) s.debt - amount else s.debt + amount
        db.supplierDao().update(s.copy(debt = newDebt))
        if (isPayment) db.cashDao().insert(CashEntry(date = System.currentTimeMillis(), type = "SUPPLIER_PAYMENT", label = "تسديد دين: ${s.name}", amount = -amount, financialYearId = s.financialYearId))
        if (isPayment) "تم تسجيل الدفعة" else "تمت إضافة الدين"
    }

    fun wipe(password: String) = safe {
        requireAdmin()
        val waitSec = remainingLockoutSeconds()
        check(waitSec == 0L) { "محاولات كثيرة، حاول بعد $waitSec ثانية" }
        if (runtime.isSplit()) {
            val settings = master.verifyMasterPassword(password)
            val existingYears = master.financialYears()
            check(existingYears.isNotEmpty()) { AppStrings.s(R.string.err_year_missing) }
            val oldFiles = master.yearFiles()
            val resetYearId = existingYears.first().id
            val token = java.util.UUID.randomUUID().toString().replace("-", "")
            val stagedFileName = "financial_year_${resetYearId}_restore_$token.db"
            val appContext = getApplication<Application>()
            check(!appContext.getDatabasePath(stagedFileName).exists()) {
                "ملف قاعدة البيانات المؤقت موجود مسبقاً"
            }

            // Prepare an empty replacement database first. The master mapping is switched
            // only after this file exists and all existing database handles are closed.
            val stagedDatabase = YearDataDatabase.open(appContext, stagedFileName)
            stagedDatabase.close()
            var committed = false
            try {
                dataBindingJob?.cancelAndJoin()
                registry.closeAll()
                val calendarYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
                val start = java.util.Calendar.getInstance().apply {
                    set(calendarYear, java.util.Calendar.JANUARY, 1, 0, 0, 0)
                    set(java.util.Calendar.MILLISECOND, 0)
                }.timeInMillis
                val end = java.util.Calendar.getInstance().apply {
                    set(calendarYear, java.util.Calendar.DECEMBER, 31, 23, 59, 59)
                    set(java.util.Calendar.MILLISECOND, 999)
                }.timeInMillis
                val freshYear = FinancialYear(
                    id = resetYearId,
                    label = "Exercice $calendarYear",
                    startAt = start,
                    endAt = end,
                    passwordHash = "",
                    isClosed = false
                )
                val defaults = listOf(
                    UserAccount.defaultsFor(UserRole.ADMIN, "أدمين", "000000"),
                    UserAccount.defaultsFor(UserRole.SELLER, "بائع 1", "111111"),
                    UserAccount.defaultsFor(UserRole.STOCK_MANAGER, "مسؤول المخزون", "222222")
                )
                master.resetStoreAfterWipe(
                    year = freshYear,
                    settings = settings.copy(activeYearId = resetYearId),
                    defaultUsers = defaults,
                    wipeAudit = AdminAuditLog(
                        financialYearId = resetYearId,
                        username = activeUser.value.username,
                        accessMethod = "MASTER_PASSWORD",
                        action = "WIPE_ALL_DATA"
                    ),
                    databaseFileName = stagedFileName
                )
                committed = true
            } finally {
                if (!committed) appContext.deleteDatabase(stagedFileName)
            }

            // The new master mapping is already committed. Delete obsolete year files
            // afterwards; a failed cleanup cannot make old data active again.
            var oldFilesCleaned = true
            oldFiles.map { it.databaseFileName }.distinct()
                .filter { it != stagedFileName }
                .forEach { fileName ->
                    if (!appContext.deleteDatabase(fileName) && appContext.getDatabasePath(fileName).exists()) {
                        oldFilesCleaned = false
                    }
                }
            repo.wipeAll() // clear the inactive legacy database as well
            val resetAdmin = master.users().firstOrNull { it.role == UserRole.ADMIN }
            if (resetAdmin != null) {
                activeUserId.value = resetAdmin.id
                prefs.edit().putLong("active_user_id", resetAdmin.id).apply()
            }
            _loggedInUserId.value = null
            _passwordManagerUnlocked.value = false
            bindDataSources(true)
            if (oldFilesCleaned) AppStrings.s(R.string.vm_wiped)
            else "تم مسح البيانات، لكن تعذر حذف بعض ملفات السنوات القديمة من الجهاز"
        } else {
            val settings = db.appSettingsDao().get() ?: error(AppStrings.s(R.string.err_settings_missing))
            check(settings.masterPasswordHash.isNotBlank() && FinancialYearSecurity.verify(password, settings.masterPasswordHash)) {
                AppStrings.s(R.string.err_master_wrong)
            }
            repo.wipeAll()
            db.adminAuditDao().insert(AdminAuditLog(
                financialYearId = 1L,
                username = activeUser.value.username,
                accessMethod = "MASTER_PASSWORD",
                action = "WIPE_ALL_DATA"
            ))
            AppStrings.s(R.string.vm_wiped)
        }
    }

    private fun parseDue(text: String): Long {
        val t = text.trim()
        if (t.isEmpty()) return 0L
        return try {
            val parts = t.split("-", "/", ".")
            if (parts.size == 3) {
                val y = parts[0].toInt(); val m = parts[1].toInt(); val d = parts[2].toInt()
                java.util.Calendar.getInstance().apply {
                    set(y, m - 1, d, 0, 0, 0); set(java.util.Calendar.MILLISECOND, 0)
                }.timeInMillis
            } else 0L
        } catch (_: Exception) { 0L }
    }
}

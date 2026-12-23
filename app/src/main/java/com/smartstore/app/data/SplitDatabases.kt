package com.smartstore.app.data
import com.smartstore.app.R
import com.smartstore.app.AppStrings

import android.content.Context
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Delete
import androidx.room.Update
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.PrimaryKey
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Metadata and credentials live here. Financial transactions never belong in this database. */
@Entity(tableName = "financial_year_files")
data class FinancialYearFile(
    @PrimaryKey val financialYearId: Long,
    val databaseFileName: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "split_migration_state")
data class SplitMigrationState(
    @PrimaryKey val id: Int = 1,
    val completed: Boolean = false,
    val completedAt: Long? = null,
    val sourceDatabase: String = "smartstore.db",
    val version: Int = 1
)

/**
 * Durable operation journal for cross-database lifecycle work.
 * Stages are idempotent; recovery re-reads state and resumes without duplicating data.
 */
@Entity(tableName = "operation_journal")
data class OperationJournal(
    @PrimaryKey val operationId: String,
    val type: String,                 // CREATE_YEAR | CLOSE_AND_CARRY | RESTORE | ACTIVATE_YEAR
    val status: String,               // PENDING | RUNNING | COMPLETED | FAILED
    val stage: String = "INIT",
    val sourceYearId: Long? = null,
    val targetYearId: Long? = null,
    val payloadJson: String = "",     // non-secret parameters / fingerprints only
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface SplitMasterDao {
    @Query("SELECT * FROM financial_years ORDER BY startAt DESC") fun observeYears(): kotlinx.coroutines.flow.Flow<List<FinancialYear>>
    @Query("SELECT * FROM financial_years ORDER BY startAt DESC") suspend fun years(): List<FinancialYear>
    @Query("SELECT * FROM financial_years WHERE id=:id LIMIT 1") suspend fun year(id: Long): FinancialYear?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putYear(year: FinancialYear)
    @Insert suspend fun insertYear(year: FinancialYear): Long
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putYears(years: List<FinancialYear>)
    @Query("SELECT * FROM app_settings WHERE id=1 LIMIT 1") suspend fun settings(): AppSettings?
    @Query("SELECT * FROM app_settings WHERE id=1 LIMIT 1") fun observeSettings(): kotlinx.coroutines.flow.Flow<AppSettings?>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSettings(settings: AppSettings)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putUsers(users: List<UserAccount>)
    @Insert suspend fun insertUser(user: UserAccount): Long
    @Update suspend fun updateUser(user: UserAccount)
    @Query("SELECT * FROM users ORDER BY id") fun observeUsers(): kotlinx.coroutines.flow.Flow<List<UserAccount>>
    @Query("SELECT * FROM users ORDER BY id") suspend fun users(): List<UserAccount>
    @Query("SELECT * FROM users WHERE id=:id LIMIT 1") suspend fun user(id: Long): UserAccount?
    @Query("DELETE FROM users WHERE id=:id") suspend fun deleteUser(id: Long)
    @Query("DELETE FROM users") suspend fun clearUsers()
    @Query("DELETE FROM financial_years") suspend fun clearYears()
    @Query("DELETE FROM admin_audit_log") suspend fun clearAudit()
    @Query("DELETE FROM financial_year_files") suspend fun clearFiles()
    @Query("DELETE FROM operation_journal") suspend fun clearJournal()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putAudit(logs: List<AdminAuditLog>)
    @Insert suspend fun audit(log: AdminAuditLog)
    @Query("SELECT * FROM admin_audit_log ORDER BY timestamp DESC") fun observeAudit(): kotlinx.coroutines.flow.Flow<List<AdminAuditLog>>
    @Query("SELECT * FROM admin_audit_log ORDER BY timestamp DESC") suspend fun auditSnapshot(): List<AdminAuditLog>
    @Query("SELECT * FROM financial_year_files WHERE financialYearId=:id LIMIT 1") suspend fun file(id: Long): FinancialYearFile?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putFiles(files: List<FinancialYearFile>)
    @Query("SELECT * FROM financial_year_files ORDER BY financialYearId") suspend fun files(): List<FinancialYearFile>
    @Query("SELECT * FROM split_migration_state WHERE id=1 LIMIT 1") suspend fun migrationState(): SplitMigrationState?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putMigrationState(state: SplitMigrationState)

    @Query("SELECT * FROM operation_journal WHERE operationId=:id LIMIT 1") suspend fun journal(id: String): OperationJournal?
    @Query("SELECT * FROM operation_journal WHERE status IN ('PENDING','RUNNING') ORDER BY createdAt") suspend fun openJournalEntries(): List<OperationJournal>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putJournal(entry: OperationJournal)
    @Query("DELETE FROM operation_journal WHERE operationId=:id") suspend fun deleteJournal(id: String)
}

@Database(
    entities = [FinancialYear::class, AppSettings::class, AdminAuditLog::class, UserAccount::class,
        FinancialYearFile::class, SplitMigrationState::class, OperationJournal::class],
    version = 2,
    exportSchema = false
)
abstract class MasterDatabase : RoomDatabase() {
    abstract fun masterDao(): SplitMasterDao
    companion object {
        @Volatile private var instance: MasterDatabase? = null
        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS operation_journal (
                        operationId TEXT NOT NULL PRIMARY KEY,
                        type TEXT NOT NULL,
                        status TEXT NOT NULL,
                        stage TEXT NOT NULL,
                        sourceYearId INTEGER,
                        targetYearId INTEGER,
                        payloadJson TEXT NOT NULL,
                        errorMessage TEXT,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                """.trimIndent())
            }
        }
        fun get(context: Context): MasterDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, MasterDatabase::class.java, "master.db")
                .addMigrations(MIGRATION_1_2)
                .build().also { instance = it }
        }
    }
}

@Dao
interface YearDataDao {
    @Query("SELECT * FROM products ORDER BY name COLLATE NOCASE") fun observeProducts(): kotlinx.coroutines.flow.Flow<List<Product>>
    @Query("SELECT * FROM products") suspend fun products(): List<Product>
    @Query("SELECT * FROM products WHERE id=:id LIMIT 1") suspend fun product(id: Long): Product?
    @Query("SELECT * FROM products WHERE sku=:sku LIMIT 1") suspend fun productBySku(sku: String): Product?
    @Insert suspend fun insertProduct(row: Product): Long
    @Update suspend fun updateProduct(row: Product)
    @Delete suspend fun deleteProduct(row: Product)
    @Query("SELECT * FROM sales ORDER BY date DESC") fun observeSales(): kotlinx.coroutines.flow.Flow<List<Sale>>
    @Query("SELECT * FROM sales") suspend fun sales(): List<Sale>
    @Query("SELECT MAX(invoiceNo) FROM sales WHERE financialYearId=:yearId") suspend fun maxInvoiceNo(yearId: Long): Long?
    @Insert suspend fun insertSale(row: Sale): Long
    @Delete suspend fun deleteSale(row: Sale)
    @Query("SELECT * FROM purchases ORDER BY date DESC") fun observePurchases(): kotlinx.coroutines.flow.Flow<List<Purchase>>
    @Query("SELECT * FROM purchases") suspend fun purchases(): List<Purchase>
    @Insert suspend fun insertPurchase(row: Purchase): Long
    @Delete suspend fun deletePurchase(row: Purchase)
    @Query("SELECT * FROM expenses ORDER BY date DESC") fun observeExpenses(): kotlinx.coroutines.flow.Flow<List<Expense>>
    @Query("SELECT * FROM expenses") suspend fun expenses(): List<Expense>
    @Insert suspend fun insertExpense(row: Expense): Long
    @Query("SELECT * FROM categories ORDER BY name COLLATE NOCASE") fun observeCategories(): kotlinx.coroutines.flow.Flow<List<ProductCategory>>
    @Query("SELECT * FROM categories") suspend fun categories(): List<ProductCategory>
    @Insert suspend fun insertCategory(row: ProductCategory): Long
    @Delete suspend fun deleteCategory(row: ProductCategory)
    @Query("SELECT * FROM suppliers ORDER BY name COLLATE NOCASE") fun observeSuppliers(): kotlinx.coroutines.flow.Flow<List<Supplier>>
    @Query("SELECT * FROM suppliers") suspend fun suppliers(): List<Supplier>
    @Query("SELECT * FROM suppliers WHERE name=:name AND financialYearId=:yearId LIMIT 1") suspend fun supplierByName(name: String, yearId: Long): Supplier?
    @Query("SELECT * FROM suppliers WHERE id=:id LIMIT 1") suspend fun supplier(id: Long): Supplier?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertSupplier(row: Supplier): Long
    @Update suspend fun updateSupplier(row: Supplier)
    @Delete suspend fun deleteSupplier(row: Supplier)
    @Query("SELECT * FROM customers ORDER BY name COLLATE NOCASE") fun observeCustomers(): kotlinx.coroutines.flow.Flow<List<Customer>>
    @Query("SELECT * FROM customers") suspend fun customers(): List<Customer>
    @Query("SELECT * FROM customers WHERE id=:id LIMIT 1") suspend fun customer(id: Long): Customer?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertCustomer(row: Customer): Long
    @Update suspend fun updateCustomer(row: Customer)
    @Delete suspend fun deleteCustomer(row: Customer)
    @Query("SELECT * FROM cash_entries ORDER BY date DESC, id DESC") fun observeCashEntries(): kotlinx.coroutines.flow.Flow<List<CashEntry>>
    @Query("SELECT * FROM cash_entries") suspend fun cashEntries(): List<CashEntry>
    @Insert suspend fun insertCashEntry(row: CashEntry): Long
    @Query("DELETE FROM cash_entries WHERE type = 'OPENING'") suspend fun deleteOpening()
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertCategoryIgnore(row: ProductCategory): Long
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun putProducts(rows: List<Product>)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun putSales(rows: List<Sale>)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun putPurchases(rows: List<Purchase>)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun putExpenses(rows: List<Expense>)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun putCategories(rows: List<ProductCategory>)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun putSuppliers(rows: List<Supplier>)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun putCustomers(rows: List<Customer>)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun putCashEntries(rows: List<CashEntry>)
    @Query("SELECT COUNT(*) FROM products") suspend fun productCount(): Int
    @Query("SELECT COUNT(*) FROM sales") suspend fun saleCount(): Int
    @Query("SELECT COUNT(*) FROM purchases") suspend fun purchaseCount(): Int
    @Query("SELECT COUNT(*) FROM expenses") suspend fun expenseCount(): Int
    @Query("SELECT COUNT(*) FROM categories") suspend fun categoryCount(): Int
    @Query("SELECT COUNT(*) FROM suppliers") suspend fun supplierCount(): Int
    @Query("SELECT COUNT(*) FROM customers") suspend fun customerCount(): Int
    @Query("SELECT COUNT(*) FROM cash_entries") suspend fun cashEntryCount(): Int
    @Query("DELETE FROM products") suspend fun clearProducts()
    @Query("DELETE FROM sales") suspend fun clearSales()
    @Query("DELETE FROM purchases") suspend fun clearPurchases()
    @Query("DELETE FROM expenses") suspend fun clearExpenses()
    @Query("DELETE FROM categories") suspend fun clearCategories()
    @Query("DELETE FROM suppliers") suspend fun clearSuppliers()
    @Query("DELETE FROM customers") suspend fun clearCustomers()
    @Query("DELETE FROM cash_entries") suspend fun clearCashEntries()

    /** Used only by controlled restore/migration paths inside a Room transaction. */
    suspend fun clearAllYearData() {
        clearSales()
        clearPurchases()
        clearExpenses()
        clearCashEntries()
        clearCustomers()
        clearSuppliers()
        clearCategories()
        clearProducts()
    }
}

@Database(
    entities = [
        Product::class, Sale::class, Purchase::class, Expense::class,
        ProductCategory::class, Supplier::class, Customer::class, CashEntry::class
    ],
    version = 3,
    exportSchema = false
)
abstract class YearDataDatabase : RoomDatabase() {
    abstract fun data(): YearDataDao
    companion object {
        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN brand TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE products ADD COLUMN location TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE purchases ADD COLUMN location TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN shopCode TEXT NOT NULL DEFAULT ''")
            }
        }

        fun open(context: Context, fileName: String): YearDataDatabase =
            Room.databaseBuilder(context.applicationContext, YearDataDatabase::class.java, fileName)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
    }
}


/**
 * Runtime registry for the per-year databases created by [LegacySplitMigration].
 * It deliberately fails closed: a year database is never opened until the one-time
 * migration marker, year metadata, and file mapping have all been verified.
 *
 * V6.0: runtime call sites use this registry after [LegacySplitMigration] completes.
 * Pre-migration traffic remains on the legacy AppDatabase.
 */
class YearDatabaseRegistry(context: Context) {
    private val appContext = context.applicationContext
    private val master by lazy { MasterDatabase.get(appContext) }
    private val opened = java.util.concurrent.ConcurrentHashMap<Long, YearDataDatabase>()
    private val yearLocks = java.util.concurrent.ConcurrentHashMap<Long, Mutex>()

    private fun lockFor(yearId: Long): Mutex = yearLocks.getOrPut(yearId) { Mutex() }

    /** Returns a guarded facade, never a raw Room database or DAO handle. */
    suspend fun session(yearId: Long): YearDataSession {
        val dao = master.masterDao()
        check(dao.migrationState()?.completed == true) {
            "لم يكتمل ترحيل قواعد السنوات المالية بعد"
        }
        check(dao.year(yearId) != null) { "السنة المالية غير موجودة" }
        val mapping = dao.file(yearId) ?: error("ملف قاعدة بيانات السنة غير مسجل")
        require(mapping.databaseFileName.matches(Regex("financial_year_[0-9]+(?:_restore_[A-Fa-f0-9]{32})?\\.db"))) {
            "اسم ملف قاعدة بيانات السنة غير صالح"
        }
        val database = opened[yearId] ?: synchronized(opened) {
            opened[yearId] ?: YearDataDatabase.open(appContext, mapping.databaseFileName)
                .also { opened[yearId] = it }
        }
        return YearDataSession(yearId, database, master, lockFor(yearId))
    }

    suspend fun activeSession(): YearDataSession {
        val settings = master.masterDao().settings() ?: error("إعدادات التطبيق غير موجودة")
        return session(settings.activeYearId)
    }

    /** The same per-year lock serializes closing against every guarded write. */
    suspend fun setClosed(yearId: Long, closed: Boolean) {
        lockFor(yearId).withLock {
            master.withTransaction {
                val dao = master.masterDao()
                val year = dao.year(yearId) ?: error("السنة المالية غير موجودة")
                dao.putYear(year.copy(isClosed = closed, closedAt = if (closed) System.currentTimeMillis() else null))
            }
        }
    }

    suspend fun isWritable(yearId: Long): Boolean =
        master.masterDao().year(yearId)?.isClosed == false

    suspend fun close(yearId: Long) {
        lockFor(yearId).withLock {
            opened.remove(yearId)?.close()
        }
    }

    suspend fun closeAll() {
        val ids = opened.keys.toList().sorted()
        for (id in ids) close(id)
    }
}

/**
 * Guarded access to one financial year's data. Write callbacks run inside the year
 * database transaction and re-check the authoritative closed flag while holding
 * the registry's per-year mutex. Do not retain the DAO supplied to a callback.
 */
class YearDataSession internal constructor(
    val yearId: Long,
    private val database: YearDataDatabase,
    private val master: MasterDatabase,
    private val mutex: Mutex
) {
    /** Continuous observation does not hold the write mutex; Room handles concurrent reads. */
    fun observeProducts() = database.data().observeProducts()
    fun observeSales() = database.data().observeSales()
    fun observePurchases() = database.data().observePurchases()
    fun observeExpenses() = database.data().observeExpenses()
    fun observeCategories() = database.data().observeCategories()
    fun observeSuppliers() = database.data().observeSuppliers()
    fun observeCustomers() = database.data().observeCustomers()
    fun observeCashEntries() = database.data().observeCashEntries()

    suspend fun <T> read(block: suspend YearDataDao.() -> T): T = mutex.withLock {
        check(master.masterDao().year(yearId) != null) { "السنة المالية غير موجودة" }
        block(database.data())
    }

    suspend fun <T> write(block: suspend YearDataDao.() -> T): T = mutex.withLock {
        database.withTransaction {
            val year = master.masterDao().year(yearId) ?: error("السنة المالية غير موجودة")
            check(!year.isClosed) { "هذه السنة المالية مغلقة، والبيانات متاحة للقراءة فقط" }
            block(database.data())
        }
    }

    /** Controlled restore/migration only — may write into a closed year file. */
    suspend fun <T> forceWrite(block: suspend YearDataDao.() -> T): T = mutex.withLock {
        database.withTransaction {
            check(master.masterDao().year(yearId) != null) { "السنة المالية غير موجودة" }
            block(database.data())
        }
    }
}


/**
 * One-time, copy-and-verify migration. The legacy database is never deleted or modified.
 * A completion marker is written only after every year file and all master metadata verify.
 */
class LegacySplitMigration(private val context: Context) {
    suspend fun migrate(): String = withContext(Dispatchers.IO) {
        val master = MasterDatabase.get(context)
        val masterDao = master.masterDao()
        if (masterDao.migrationState()?.completed == true) return@withContext AppStrings.s(R.string.split_already)

        val legacy = AppDatabase.get(context)
        val years = legacy.financialYearDao().getAll()
        check(years.isNotEmpty()) { AppStrings.s(R.string.split_no_years) }
        val fileRows = mutableListOf<FinancialYearFile>()
        val copiedDatabases = mutableListOf<YearDataDatabase>()

        try {
            for (year in years) {
                val fileName = "financial_year_${year.id}.db"
                // Only reached while migration is NOT completed. master.db records year files only in the
                // final transaction, so a target file that already exists is a leftover of an interrupted
                // attempt: nothing references it and the legacy database is untouched. Rebuild it from scratch
                // instead of blocking every later launch.
                if (context.getDatabasePath(fileName).exists()) {
                    context.deleteDatabase(fileName)
                }
                val target = YearDataDatabase.open(context, fileName)
                copiedDatabases += target

                val products = legacy.productDao().getAllForYear(year.id)
                val sales = legacy.saleDao().getAllForYear(year.id)
                val purchases = legacy.purchaseDao().getAllForYear(year.id)
                val expenses = legacy.expenseDao().getAllForYear(year.id)
                val categories = legacy.categoryDao().getAllForYear(year.id)
                val suppliers = legacy.supplierDao().getAllForYear(year.id)
                val customers = legacy.customerDao().getAllForYear(year.id)
                val cashEntries = legacy.cashDao().getAllForYear(year.id)
                val productIds = products.map { it.id }.toHashSet()
                val customerIds = customers.map { it.id }.toHashSet()
                check(sales.all { it.productId == null || it.productId in productIds }) { AppStrings.s(R.string.split_bad_sales, year.label) }
                check(sales.all { it.customerId == null || it.customerId in customerIds }) {
                    "بيانات زبائن غير متطابقة في السنة المالية: ${year.label}"
                }
                check(purchases.all { it.productId == null || it.productId in productIds }) { AppStrings.s(R.string.split_bad_purch, year.label) }

                target.withTransaction {
                    target.data().putProducts(products)
                    target.data().putSales(sales)
                    target.data().putPurchases(purchases)
                    target.data().putExpenses(expenses)
                    target.data().putCategories(categories)
                    target.data().putSuppliers(suppliers)
                    target.data().putCustomers(customers)
                    target.data().putCashEntries(cashEntries)
                }
                val dao = target.data()
                check(dao.productCount() == products.size && dao.saleCount() == sales.size &&
                    dao.purchaseCount() == purchases.size && dao.expenseCount() == expenses.size &&
                    dao.categoryCount() == categories.size && dao.supplierCount() == suppliers.size &&
                    dao.customerCount() == customers.size && dao.cashEntryCount() == cashEntries.size) {
                    AppStrings.s(R.string.split_count_fail, year.label)
                }
                fileRows += FinancialYearFile(year.id, fileName)
            }

            val settings = legacy.appSettingsDao().get() ?: AppSettings(activeYearId = years.first().id)
            // Never copy legacy plaintext PINs into master.db. Hash during the one-time copy.
            val users = legacy.userDao().getAll().map { it.copy(pin = PinSecurity.hashIfNeeded(it.pin)) }
            val audit = legacy.adminAuditDao().getAll()
            master.withTransaction {
                masterDao.putYears(years)
                masterDao.putSettings(settings)
                masterDao.putUsers(users)
                masterDao.putAudit(audit)
                masterDao.putFiles(fileRows)
                masterDao.putMigrationState(SplitMigrationState(completed = true, completedAt = System.currentTimeMillis()))
            }
            AppStrings.s(R.string.split_done, years.size)
        } catch (error: Exception) {
            // No completion marker: a later retry can rebuild targets from the untouched legacy database.
            throw IllegalStateException(AppStrings.s(R.string.split_stopped, error.message ?: AppStrings.s(R.string.app_err_unknown)), error)
        } finally {
            copiedDatabases.forEach { try { it.close() } catch (_: Exception) {} }
        }
    }
}

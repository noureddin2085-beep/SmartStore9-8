package com.smartstore.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

@Database(
    entities = [Product::class, Sale::class, Purchase::class, UserAccount::class,
        FinancialYear::class, AppSettings::class, AdminAuditLog::class,
        ProductCategory::class, Supplier::class, Expense::class, Customer::class, CashEntry::class],
    version = 12,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun productDao(): ProductDao
    abstract fun saleDao(): SaleDao
    abstract fun purchaseDao(): PurchaseDao
    abstract fun userDao(): UserDao
    abstract fun financialYearDao(): FinancialYearDao
    abstract fun appSettingsDao(): AppSettingsDao
    abstract fun adminAuditDao(): AdminAuditDao
    abstract fun categoryDao(): CategoryDao
    abstract fun supplierDao(): SupplierDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun customerDao(): CustomerDao
    abstract fun cashDao(): CashDao

    companion object {
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN financialYearId INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE sales ADD COLUMN financialYearId INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE purchases ADD COLUMN financialYearId INTEGER NOT NULL DEFAULT 1")
                db.execSQL("CREATE TABLE IF NOT EXISTS financial_years (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, label TEXT NOT NULL, startAt INTEGER NOT NULL, endAt INTEGER NOT NULL, passwordHash TEXT NOT NULL, isClosed INTEGER NOT NULL, createdAt INTEGER NOT NULL, closedAt INTEGER)")
                db.execSQL("CREATE TABLE IF NOT EXISTS app_settings (id INTEGER NOT NULL PRIMARY KEY, activeYearId INTEGER NOT NULL, masterPasswordHash TEXT NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS admin_audit_log (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, financialYearId INTEGER NOT NULL, username TEXT NOT NULL, accessMethod TEXT NOT NULL, action TEXT NOT NULL, timestamp INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS categories (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, financialYearId INTEGER NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_categories_name_financialYearId ON categories(name, financialYearId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS suppliers (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, phone TEXT NOT NULL, address TEXT NOT NULL, financialYearId INTEGER NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_suppliers_name_financialYearId ON suppliers(name, financialYearId)")
                val year = Calendar.getInstance().get(Calendar.YEAR)
                val start = Calendar.getInstance().apply { set(year, Calendar.JANUARY, 1, 0, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
                val end = Calendar.getInstance().apply { set(year, Calendar.DECEMBER, 31, 23, 59, 59); set(Calendar.MILLISECOND, 999) }.timeInMillis
                db.execSQL("INSERT INTO financial_years(id,label,startAt,endAt,passwordHash,isClosed,createdAt,closedAt) VALUES(1,'Exercice $year',$start,$end,'',0,${System.currentTimeMillis()},NULL)")
                db.execSQL("INSERT INTO app_settings(id,activeYearId,masterPasswordHash) VALUES(1,1,'')")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS expenses (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, category TEXT NOT NULL, amount REAL NOT NULL, note TEXT NOT NULL, date INTEGER NOT NULL, financialYearId INTEGER NOT NULL DEFAULT 1)")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE suppliers ADD COLUMN taxId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE suppliers ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE suppliers ADD COLUMN debt REAL NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS customers (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, phone TEXT NOT NULL, address TEXT NOT NULL, taxId TEXT NOT NULL DEFAULT '', notes TEXT NOT NULL DEFAULT '', debt REAL NOT NULL DEFAULT 0, financialYearId INTEGER NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_customers_name_financialYearId ON customers(name, financialYearId)")
                db.execSQL("ALTER TABLE sales ADD COLUMN customerId INTEGER")
                db.execSQL("ALTER TABLE sales ADD COLUMN customerName TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS cash_entries (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, date INTEGER NOT NULL, type TEXT NOT NULL, label TEXT NOT NULL, amount REAL NOT NULL, financialYearId INTEGER NOT NULL)")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN debtPart REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE purchases ADD COLUMN debtPart REAL NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN invoiceNo INTEGER")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE suppliers ADD COLUMN dueDate INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE customers ADD COLUMN dueDate INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN brand TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE products ADD COLUMN location TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE purchases ADD COLUMN location TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN shopCode TEXT NOT NULL DEFAULT ''")
            }
        }

        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "smartstore.db")
                .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        val year = Calendar.getInstance().get(Calendar.YEAR)
                        val now = System.currentTimeMillis()
                        val start = Calendar.getInstance().apply { set(year, Calendar.JANUARY, 1, 0, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
                        val end = Calendar.getInstance().apply { set(year, Calendar.DECEMBER, 31, 23, 59, 59); set(Calendar.MILLISECOND, 999) }.timeInMillis
                        db.execSQL("INSERT INTO financial_years(id,label,startAt,endAt,passwordHash,isClosed,createdAt,closedAt) VALUES(1,'Exercice $year',$start,$end,'',0,$now,NULL)")
                        db.execSQL("INSERT INTO app_settings(id,activeYearId,masterPasswordHash) VALUES(1,1,'')")
                        CoroutineScope(Dispatchers.IO).launch {
                            get(context).userDao().insertAll(listOf(
                                UserAccount.defaultsFor(UserRole.ADMIN, "أدمين", "000000"),
                                UserAccount.defaultsFor(UserRole.SELLER, "بائع 1", "111111"),
                                UserAccount.defaultsFor(UserRole.STOCK_MANAGER, "مسؤول المخزون", "222222")
                            ))
                        }
                    }
                }).build().also { instance = it }
        }
    }
}

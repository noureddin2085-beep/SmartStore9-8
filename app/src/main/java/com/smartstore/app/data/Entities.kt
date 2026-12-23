package com.smartstore.app.data
import com.smartstore.app.R

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "products")
data class Product(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String = "عام",
    val sku: String = "",
    val cost: Double,
    val price: Double,
    val qty: Int,
    val minQty: Int = 5,
    @ColumnInfo(defaultValue = "1") val financialYearId: Long = 1,
    @ColumnInfo(defaultValue = "") val brand: String = "",
    @ColumnInfo(defaultValue = "") val location: String = "",
    @ColumnInfo(defaultValue = "") val shopCode: String = ""
)

@Entity(tableName = "sales")
data class Sale(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long?,
    val productName: String,
    val qty: Int,
    val unitPrice: Double,
    val unitCost: Double,
    val amount: Double,
    val note: String = "",
    val date: Long,
    @ColumnInfo(defaultValue = "1") val financialYearId: Long = 1,
    val customerId: Long? = null,
    @ColumnInfo(defaultValue = "") val customerName: String = "",
    @ColumnInfo(defaultValue = "0") val debtPart: Double = 0.0,
    val invoiceNo: Long? = null
)

@Entity(tableName = "purchases")
data class Purchase(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long?,
    val productName: String,
    val qty: Int,
    val unitCost: Double,
    val amount: Double,
    val supplier: String = "",
    val date: Long,
    @ColumnInfo(defaultValue = "1") val financialYearId: Long = 1,
    @ColumnInfo(defaultValue = "0") val debtPart: Double = 0.0,
    @ColumnInfo(defaultValue = "") val location: String = ""
)

enum class UserRole(val labelRes: Int) {
    ADMIN(R.string.role_admin),
    SELLER(R.string.role_seller),
    STOCK_MANAGER(R.string.role_stock)
}

@Entity(tableName = "users")
data class UserAccount(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val username: String,
    val pin: String,
    val role: UserRole,
    val canAccessDashboard: Boolean,
    val canAccessStock: Boolean,
    val canEditStock: Boolean,
    val canAccessSales: Boolean,
    val canCancelSale: Boolean,
    val canAccessPurchases: Boolean,
    val canCancelPurchase: Boolean,
    val canAccessReports: Boolean,
    val canAccessBackup: Boolean,
    val canManageUsers: Boolean,
    val canUseBarcode: Boolean = true
) {
    companion object {
        fun defaultsFor(role: UserRole, username: String = "", pin: String = "123456"): UserAccount =
            when (role) {
                UserRole.ADMIN -> UserAccount(
                    username = username.ifBlank { "المدير (أدمين)" },
                    pin = pin,
                    role = UserRole.ADMIN,
                    canAccessDashboard = true,
                    canAccessStock = true,
                    canEditStock = true,
                    canAccessSales = true,
                    canCancelSale = true,
                    canAccessPurchases = true,
                    canCancelPurchase = true,
                    canAccessReports = true,
                    canAccessBackup = true,
                    canManageUsers = true,
                    canUseBarcode = true
                )
                UserRole.SELLER -> UserAccount(
                    username = username.ifBlank { "البائع" },
                    pin = pin,
                    role = UserRole.SELLER,
                    canAccessDashboard = false,
                    canAccessStock = false,
                    canEditStock = false,
                    canAccessSales = true,
                    canCancelSale = false,
                    canAccessPurchases = false,
                    canCancelPurchase = false,
                    canAccessReports = false,
                    canAccessBackup = false,
                    canManageUsers = false,
                    canUseBarcode = true
                )
                UserRole.STOCK_MANAGER -> UserAccount(
                    username = username.ifBlank { "مسؤول المخزون" },
                    pin = pin,
                    role = UserRole.STOCK_MANAGER,
                    canAccessDashboard = true,
                    canAccessStock = true,
                    canEditStock = true,
                    canAccessSales = false,
                    canCancelSale = false,
                    canAccessPurchases = true,
                    canCancelPurchase = true,
                    canAccessReports = false,
                    canAccessBackup = false,
                    canManageUsers = false,
                    canUseBarcode = true
                )
            }
    }
}


@Entity(tableName = "financial_years")
data class FinancialYear(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val startAt: Long,
    val endAt: Long,
    val passwordHash: String,
    val isClosed: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val closedAt: Long? = null
)

@Entity(tableName = "app_settings")
data class AppSettings(
    @PrimaryKey val id: Int = 1,
    val activeYearId: Long = 1,
    val masterPasswordHash: String = ""
)

@Entity(tableName = "admin_audit_log")
data class AdminAuditLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val financialYearId: Long,
    val username: String,
    val accessMethod: String,
    val action: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "categories", indices = [Index(value = ["name", "financialYearId"], unique = true)])
data class ProductCategory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val financialYearId: Long = 1
)

@Entity(tableName = "suppliers", indices = [Index(value = ["name", "financialYearId"], unique = true)])
data class Supplier(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String = "",
    val address: String = "",
    @ColumnInfo(defaultValue = "") val taxId: String = "",
    @ColumnInfo(defaultValue = "") val notes: String = "",
    @ColumnInfo(defaultValue = "0") val debt: Double = 0.0,
    @ColumnInfo(defaultValue = "0") val dueDate: Long = 0L,
    val financialYearId: Long = 1
)

@Entity(tableName = "customers", indices = [Index(value = ["name", "financialYearId"], unique = true)])
data class Customer(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String = "",
    val address: String = "",
    @ColumnInfo(defaultValue = "") val taxId: String = "",
    @ColumnInfo(defaultValue = "") val notes: String = "",
    @ColumnInfo(defaultValue = "0") val debt: Double = 0.0,
    @ColumnInfo(defaultValue = "0") val dueDate: Long = 0L,
    val financialYearId: Long = 1
)

@Entity(tableName = "cash_entries")
data class CashEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: Long,
    val type: String,
    val label: String,
    val amount: Double,
    val financialYearId: Long = 1
)

@Entity(tableName = "expenses")
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val category: String = "عام",
    val amount: Double,
    val note: String = "",
    val date: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "1") val financialYearId: Long = 1
)

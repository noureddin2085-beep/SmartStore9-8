package com.smartstore.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao {
    @Query("SELECT * FROM products WHERE financialYearId = (SELECT activeYearId FROM app_settings WHERE id = 1) ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<Product>>

    @Query("SELECT * FROM products WHERE id = :id AND financialYearId = (SELECT activeYearId FROM app_settings WHERE id = 1)")
    suspend fun getById(id: Long): Product?

    @Query("SELECT * FROM products WHERE sku = :sku AND financialYearId = (SELECT activeYearId FROM app_settings WHERE id = 1) LIMIT 1")
    suspend fun getBySku(sku: String): Product?

    @Query("SELECT * FROM products WHERE financialYearId = (SELECT activeYearId FROM app_settings WHERE id = 1)")
    suspend fun getAll(): List<Product>
    @Query("SELECT * FROM products WHERE financialYearId = :yearId")
    suspend fun getAllForYear(yearId: Long): List<Product>
    @Query("SELECT * FROM products ORDER BY financialYearId, id") suspend fun getAllYears(): List<Product>

    @Insert suspend fun insert(product: Product): Long
    @Update suspend fun update(product: Product)
    @Delete suspend fun delete(product: Product)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<Product>)
    @Query("DELETE FROM products") suspend fun clear()
    @Query("DELETE FROM products WHERE financialYearId = :yearId") suspend fun clearForYear(yearId: Long)
}

@Dao
interface SaleDao {
    @Query("SELECT * FROM sales WHERE financialYearId = (SELECT activeYearId FROM app_settings WHERE id = 1) ORDER BY date DESC")
    fun observeAll(): Flow<List<Sale>>

    @Query("SELECT * FROM sales ORDER BY date DESC")
    fun observeAllYears(): Flow<List<Sale>>

    @Query("SELECT * FROM sales WHERE financialYearId = (SELECT activeYearId FROM app_settings WHERE id = 1)")
    suspend fun getAll(): List<Sale>
    @Query("SELECT * FROM sales WHERE financialYearId = :yearId ORDER BY date DESC")
    suspend fun getAllForYear(yearId: Long): List<Sale>
    @Query("SELECT * FROM sales ORDER BY financialYearId, id") suspend fun getAllYears(): List<Sale>
    @Query("SELECT MAX(invoiceNo) FROM sales WHERE financialYearId = :yearId") suspend fun maxInvoiceNo(yearId: Long): Long?

    @Insert suspend fun insert(sale: Sale): Long
    @Delete suspend fun delete(sale: Sale)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<Sale>)
    @Query("DELETE FROM sales") suspend fun clear()
    @Query("DELETE FROM sales WHERE financialYearId = :yearId") suspend fun clearForYear(yearId: Long)
}

@Dao
interface PurchaseDao {
    @Query("SELECT * FROM purchases WHERE financialYearId = (SELECT activeYearId FROM app_settings WHERE id = 1) ORDER BY date DESC")
    fun observeAll(): Flow<List<Purchase>>

    @Query("SELECT * FROM purchases ORDER BY date DESC")
    fun observeAllYears(): Flow<List<Purchase>>
    @Query("SELECT * FROM purchases WHERE financialYearId = (SELECT activeYearId FROM app_settings WHERE id = 1)")
    suspend fun getAll(): List<Purchase>
    @Query("SELECT * FROM purchases WHERE financialYearId = :yearId ORDER BY date DESC")
    suspend fun getAllForYear(yearId: Long): List<Purchase>
    @Query("SELECT * FROM purchases ORDER BY financialYearId, id") suspend fun getAllYears(): List<Purchase>

    @Insert suspend fun insert(purchase: Purchase): Long
    @Delete suspend fun delete(purchase: Purchase)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<Purchase>)
    @Query("DELETE FROM purchases") suspend fun clear()
    @Query("DELETE FROM purchases WHERE financialYearId = :yearId") suspend fun clearForYear(yearId: Long)
}

@Dao
interface UserDao {
    @Query("SELECT * FROM users ORDER BY id ASC")
    fun observeAll(): Flow<List<UserAccount>>

    @Query("SELECT * FROM users ORDER BY id ASC")
    suspend fun getAll(): List<UserAccount>

    @Query("SELECT COUNT(*) FROM users")
    suspend fun count(): Int

    @Insert suspend fun insert(user: UserAccount): Long
    @Update suspend fun update(user: UserAccount)
    @Delete suspend fun delete(user: UserAccount)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<UserAccount>)
    @Query("DELETE FROM users") suspend fun clear()
}

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses WHERE financialYearId = (SELECT activeYearId FROM app_settings WHERE id = 1) ORDER BY date DESC")
    fun observeAll(): Flow<List<Expense>>
    @Query("SELECT * FROM expenses ORDER BY date DESC")
    fun observeAllYears(): Flow<List<Expense>>
    @Query("SELECT * FROM expenses WHERE financialYearId = (SELECT activeYearId FROM app_settings WHERE id = 1) ORDER BY date DESC")
    suspend fun getAll(): List<Expense>
    @Query("SELECT * FROM expenses WHERE financialYearId = :yearId ORDER BY date DESC") suspend fun getAllForYear(yearId: Long): List<Expense>
    @Query("SELECT * FROM expenses ORDER BY financialYearId, id") suspend fun getAllYears(): List<Expense>
    @Insert suspend fun insert(expense: Expense): Long
    @Query("DELETE FROM expenses WHERE financialYearId = :yearId") suspend fun clearForYear(yearId: Long)
    @Query("DELETE FROM expenses") suspend fun clear()
}

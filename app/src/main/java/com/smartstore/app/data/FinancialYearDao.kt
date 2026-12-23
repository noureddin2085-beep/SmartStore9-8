package com.smartstore.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FinancialYearDao {
    @Query("SELECT * FROM financial_years ORDER BY startAt DESC")
    fun observeAll(): Flow<List<FinancialYear>>
    @Query("SELECT * FROM financial_years")
    suspend fun getAll(): List<FinancialYear>
    @Query("SELECT * FROM financial_years WHERE id = :id LIMIT 1")
    suspend fun get(id: Long): FinancialYear?
    @Insert suspend fun insert(year: FinancialYear): Long
    @Insert suspend fun insertAll(items: List<FinancialYear>)
    @Query("DELETE FROM financial_years") suspend fun clear()
    @Update suspend fun update(year: FinancialYear)
}

@Dao
interface AppSettingsDao {
    @Query("SELECT * FROM app_settings WHERE id = 1 LIMIT 1")
    suspend fun get(): AppSettings?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(settings: AppSettings)
    @Query("SELECT activeYearId FROM app_settings WHERE id = 1")
    fun observeActiveYearId(): Flow<Long?>
}

@Dao
interface AdminAuditDao {
    @Query("SELECT * FROM admin_audit_log ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<AdminAuditLog>>
    @Insert suspend fun insert(log: AdminAuditLog): Long
    @Query("SELECT * FROM admin_audit_log ORDER BY timestamp DESC") suspend fun getAll(): List<AdminAuditLog>
    @Insert suspend fun insertAll(items: List<AdminAuditLog>)
    @Query("DELETE FROM admin_audit_log") suspend fun clear()
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE financialYearId = :yearId ORDER BY name COLLATE NOCASE")
    fun observeForYear(yearId: Long): Flow<List<ProductCategory>>
    @Query("SELECT * FROM categories WHERE financialYearId = :yearId") suspend fun getAllForYear(yearId: Long): List<ProductCategory>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(category: ProductCategory): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertAll(items: List<ProductCategory>)
    @Query("DELETE FROM categories WHERE financialYearId = :yearId") suspend fun clearForYear(yearId: Long)
    @Query("DELETE FROM categories") suspend fun clear()
}

@Dao
interface SupplierDao {
    @Query("SELECT * FROM suppliers WHERE financialYearId = :yearId ORDER BY name COLLATE NOCASE")
    fun observeForYear(yearId: Long): Flow<List<Supplier>>
    @Query("SELECT * FROM suppliers WHERE financialYearId = :yearId") suspend fun getAllForYear(yearId: Long): List<Supplier>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(supplier: Supplier): Long
    @androidx.room.Update suspend fun update(supplier: Supplier)
    @Query("SELECT * FROM suppliers WHERE id = :id LIMIT 1") suspend fun getById(id: Long): Supplier?
    @Query("SELECT * FROM suppliers WHERE name = :name AND financialYearId = :yearId LIMIT 1") suspend fun getByName(name: String, yearId: Long): Supplier?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertAll(items: List<Supplier>)
    @Query("DELETE FROM suppliers WHERE financialYearId = :yearId") suspend fun clearForYear(yearId: Long)
    @Query("DELETE FROM suppliers") suspend fun clear()
}

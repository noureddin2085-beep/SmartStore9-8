package com.smartstore.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers WHERE financialYearId = :yearId ORDER BY name COLLATE NOCASE")
    fun observeForYear(yearId: Long): Flow<List<Customer>>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(customer: Customer): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertAll(items: List<Customer>)
    @Update suspend fun update(customer: Customer)
    @Query("SELECT * FROM customers WHERE id = :id LIMIT 1") suspend fun getById(id: Long): Customer?
    @Query("SELECT * FROM customers WHERE financialYearId = :yearId") suspend fun getAllForYear(yearId: Long): List<Customer>
    @Query("DELETE FROM customers WHERE financialYearId = :yearId") suspend fun clearForYear(yearId: Long)
    @Query("DELETE FROM customers") suspend fun clear()
}

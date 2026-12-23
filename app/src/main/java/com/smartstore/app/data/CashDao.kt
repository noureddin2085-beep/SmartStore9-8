package com.smartstore.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CashDao {
    @Query("SELECT * FROM cash_entries WHERE financialYearId = :yearId ORDER BY date DESC, id DESC")
    fun observeForYear(yearId: Long): Flow<List<CashEntry>>

    @Insert suspend fun insert(entry: CashEntry): Long
    @Insert suspend fun insertAll(items: List<CashEntry>)

    @Query("SELECT * FROM cash_entries WHERE financialYearId = :yearId") suspend fun getAllForYear(yearId: Long): List<CashEntry>
    @Query("DELETE FROM cash_entries WHERE financialYearId = :yearId") suspend fun clearForYear(yearId: Long)
    @Query("DELETE FROM cash_entries") suspend fun clearAll()

    @Query("DELETE FROM cash_entries WHERE financialYearId = :yearId AND type = 'OPENING'")
    suspend fun deleteOpening(yearId: Long)
}

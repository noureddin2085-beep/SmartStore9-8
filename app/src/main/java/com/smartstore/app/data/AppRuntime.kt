package com.smartstore.app.data
import com.smartstore.app.R
import com.smartstore.app.AppStrings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Process-wide runtime gate for V6.0 split-database cutover.
 *
 * On first successful [ensureReady], [LegacySplitMigration] copies data into
 * master.db + per-year files. Subsequent launches resume any open journal
 * operations and treat the split layout as the source of truth for writes.
 *
 * The legacy smartstore.db file is never deleted.
 */
class AppRuntime private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val lock = Mutex()

    val masterRepository = MasterRepository(appContext)
    val registry = YearDatabaseRegistry(appContext)
    val splitStore = SplitStoreRepository(appContext, registry, masterRepository)
    val lifecycle = YearLifecycleCoordinator(appContext)
    val legacyDb = AppDatabase.get(appContext)
    val legacyStore = StoreRepository(legacyDb)
    val legacyYearManager = FinancialYearManager(legacyDb)

    private val _splitReady = MutableStateFlow(false)
    val splitReady: StateFlow<Boolean> = _splitReady.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    suspend fun ensureReady(): Boolean = lock.withLock {
        val state = masterRepository.migrationState()
        if (state?.completed == true) {
            lifecycle.resumeOpenOperations()
            _splitReady.value = true
            _statusMessage.value = null
            return true
        }
        return try {
            val msg = LegacySplitMigration(appContext).migrate()
            lifecycle.resumeOpenOperations()
            _splitReady.value = masterRepository.migrationState()?.completed == true
            _statusMessage.value = msg
            _splitReady.value
        } catch (e: Exception) {
            _splitReady.value = false
            _statusMessage.value = e.message
            false
        }
    }

    fun isSplit(): Boolean = _splitReady.value

    companion object {
        @Volatile private var instance: AppRuntime? = null
        fun get(context: Context): AppRuntime =
            instance ?: synchronized(this) {
                instance ?: AppRuntime(context.applicationContext).also { instance = it }
            }
    }
}

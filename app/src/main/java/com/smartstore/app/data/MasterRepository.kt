package com.smartstore.app.data
import com.smartstore.app.R
import com.smartstore.app.AppStrings

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

/**
 * V6.0 master.db repository: years, settings, users, audit.
 * Source of truth after [AppRuntime.ensureReady] completes migration.
 */
class MasterRepository(context: Context) {
    private val database = MasterDatabase.get(context.applicationContext)
    private val dao = database.masterDao()

    fun observeFinancialYears(): Flow<List<FinancialYear>> = dao.observeYears()
    fun observeUsers(): Flow<List<UserAccount>> = dao.observeUsers()
    fun observeSettings(): Flow<AppSettings?> = dao.observeSettings()
    fun observeAuditLog(): Flow<List<AdminAuditLog>> = dao.observeAudit()

    suspend fun financialYears(): List<FinancialYear> = dao.years()
    suspend fun financialYear(id: Long): FinancialYear? = dao.year(id)
    suspend fun users(): List<UserAccount> = dao.users()
    suspend fun user(id: Long): UserAccount? = dao.user(id)
    suspend fun settings(): AppSettings? = dao.settings()
    suspend fun auditLog(): List<AdminAuditLog> = dao.auditSnapshot()
    suspend fun yearFiles(): List<FinancialYearFile> = dao.files()

    suspend fun saveFinancialYear(year: FinancialYear) {
        database.withTransaction { dao.putYear(year) }
    }

    suspend fun saveFinancialYears(years: List<FinancialYear>) {
        database.withTransaction { dao.putYears(years) }
    }

    suspend fun saveSettings(settings: AppSettings) {
        require(settings.id == 1) { "إعدادات التطبيق غير صالحة" }
        database.withTransaction { dao.putSettings(settings) }
    }

    suspend fun activateYear(yearId: Long) {
        database.withTransaction {
            val year = dao.year(yearId) ?: error("السنة المالية غير موجودة")
            // Opening an archived year for read-only review is allowed as active view
            val current = dao.settings() ?: error("إعدادات التطبيق غير موجودة")
            dao.putSettings(current.copy(activeYearId = yearId))
        }
    }

    suspend fun saveUser(user: UserAccount): Long {
        require(user.username.isNotBlank()) { AppStrings.s(R.string.users_err_name) }
        require(user.pin.isNotBlank()) { AppStrings.s(R.string.users_err_pin) }
        val clean = user.copy(pin = PinSecurity.hashIfNeeded(user.pin))
        return database.withTransaction {
            if (clean.id == 0L) dao.insertUser(clean)
            else {
                dao.updateUser(clean)
                clean.id
            }
        }
    }

    suspend fun deleteUser(id: Long) {
        database.withTransaction { dao.deleteUser(id) }
    }

    suspend fun recordAudit(log: AdminAuditLog) {
        database.withTransaction { dao.audit(log) }
    }

    suspend fun saveAuditLog(logs: List<AdminAuditLog>) {
        database.withTransaction { dao.putAudit(logs) }
    }

    suspend fun migrationState(): SplitMigrationState? = dao.migrationState()

    suspend fun setMasterPassword(password: String, username: String) {
        database.withTransaction {
            val settings = dao.settings() ?: AppSettings()
            check(settings.masterPasswordHash.isBlank()) { AppStrings.s(R.string.fym_master_already) }
            dao.putSettings(settings.copy(masterPasswordHash = FinancialYearSecurity.hash(password)))
            dao.audit(
                AdminAuditLog(
                    financialYearId = settings.activeYearId,
                    username = username,
                    accessMethod = "INITIAL_MASTER_PASSWORD",
                    action = "SET_MASTER_PASSWORD"
                )
            )
        }
    }

    suspend fun setYearPassword(yearId: Long, password: String, masterPassword: String, username: String) {
        database.withTransaction {
            val settings = dao.settings() ?: AppSettings()
            check(
                settings.masterPasswordHash.isNotBlank() &&
                    FinancialYearSecurity.verify(masterPassword, settings.masterPasswordHash)
            ) { AppStrings.s(R.string.err_master_wrong) }
            val year = dao.year(yearId) ?: error(AppStrings.s(R.string.err_year_missing))
            dao.putYear(year.copy(passwordHash = FinancialYearSecurity.hash(password)))
            dao.audit(
                AdminAuditLog(
                    financialYearId = yearId,
                    username = username,
                    accessMethod = "MASTER_PASSWORD",
                    action = "SET_YEAR_PASSWORD"
                )
            )
        }
    }

    suspend fun openYear(yearId: Long, password: String, username: String): String {
        return database.withTransaction {
            val year = dao.year(yearId) ?: error(AppStrings.s(R.string.err_year_missing))
            val settings = dao.settings() ?: AppSettings()
            val masterOk = settings.masterPasswordHash.isNotBlank() &&
                FinancialYearSecurity.verify(password, settings.masterPasswordHash)
            val yearOk = year.passwordHash.isNotBlank() &&
                FinancialYearSecurity.verify(password, year.passwordHash)
            check(masterOk || yearOk) { AppStrings.s(R.string.err_password_wrong) }
            dao.putSettings(settings.copy(activeYearId = year.id))
            dao.audit(
                AdminAuditLog(
                    financialYearId = year.id,
                    username = username,
                    accessMethod = if (masterOk) "MASTER_PASSWORD" else "YEAR_PASSWORD",
                    action = if (year.isClosed) "OPEN_ARCHIVED_READ_ONLY" else "OPEN_YEAR"
                )
            )
            if (year.isClosed) AppStrings.s(R.string.fym_opened_review, year.label)
            else AppStrings.s(R.string.fym_opened, year.label)
        }
    }

    suspend fun renameYear(yearId: Long, label: String, masterPassword: String, username: String) {
        database.withTransaction {
            val settings = dao.settings() ?: AppSettings()
            check(
                settings.masterPasswordHash.isNotBlank() &&
                    FinancialYearSecurity.verify(masterPassword, settings.masterPasswordHash)
            ) { AppStrings.s(R.string.err_master_wrong) }
            val year = dao.year(yearId) ?: error(AppStrings.s(R.string.err_year_missing))
            val trimmed = label.trim()
            require(trimmed.isNotBlank()) { AppStrings.s(R.string.fym_year_label_required) }
            check(dao.years().none { it.id != yearId && it.label.equals(trimmed, true) }) {
                AppStrings.s(R.string.fym_label_used)
            }
            dao.putYear(year.copy(label = trimmed))
            dao.audit(
                AdminAuditLog(
                    financialYearId = yearId,
                    username = username,
                    accessMethod = "MASTER_PASSWORD",
                    action = "RENAME_YEAR"
                )
            )
        }
    }

    suspend fun resetYearPassword(yearId: Long, newPassword: String, masterPassword: String, username: String) {
        database.withTransaction {
            val settings = dao.settings() ?: AppSettings()
            check(
                settings.masterPasswordHash.isNotBlank() &&
                    FinancialYearSecurity.verify(masterPassword, settings.masterPasswordHash)
            ) { AppStrings.s(R.string.err_master_wrong) }
            val year = dao.year(yearId) ?: error(AppStrings.s(R.string.err_year_missing))
            dao.putYear(year.copy(passwordHash = FinancialYearSecurity.hash(newPassword)))
            dao.audit(
                AdminAuditLog(
                    financialYearId = yearId,
                    username = username,
                    accessMethod = "MASTER_PASSWORD",
                    action = "RESET_YEAR_PASSWORD"
                )
            )
        }
    }

    suspend fun verifyMasterPassword(password: String): AppSettings {
        val settings = dao.settings() ?: error(AppStrings.s(R.string.err_settings_missing))
        check(
            settings.masterPasswordHash.isNotBlank() &&
                FinancialYearSecurity.verify(password, settings.masterPasswordHash)
        ) { AppStrings.s(R.string.err_master_wrong) }
        return settings
    }

    suspend fun upgradeUserPin(user: UserAccount, plainPin: String) {
        database.withTransaction {
            dao.updateUser(user.copy(pin = PinSecurity.hash(plainPin.trim())))
        }
    }

    suspend fun resetStoreAfterWipe(
        year: FinancialYear,
        settings: AppSettings,
        defaultUsers: List<UserAccount>,
        wipeAudit: AdminAuditLog,
        databaseFileName: String = "financial_year_${year.id}.db"
    ) {
        require(settings.activeYearId == year.id) { "السنة النشطة غير مطابقة" }
        database.withTransaction {
            dao.clearYears()
            dao.clearUsers()
            dao.clearAudit()
            dao.clearFiles()
            dao.clearJournal()
            dao.putYear(year)
            dao.putSettings(settings)
            dao.putUsers(defaultUsers.map { it.copy(pin = PinSecurity.hashIfNeeded(it.pin)) })
            require(databaseFileName.matches(Regex("financial_year_[0-9]+(?:_restore_[A-Fa-f0-9]{32})?\\.db"))) {
                "اسم ملف قاعدة البيانات غير صالح"
            }
            dao.putFiles(listOf(FinancialYearFile(year.id, databaseFileName)))
            dao.audit(wipeAudit)
        }
    }

    suspend fun registerYearFile(yearId: Long, fileName: String = "financial_year_${yearId}.db") {
        database.withTransaction {
            dao.putFiles(listOf(FinancialYearFile(yearId, fileName)))
        }
    }
}

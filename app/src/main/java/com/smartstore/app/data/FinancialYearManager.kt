package com.smartstore.app.data
import com.smartstore.app.R
import com.smartstore.app.AppStrings

import androidx.room.withTransaction
import java.util.Calendar

class FinancialYearManager(private val db: AppDatabase) {
    suspend fun setMasterPassword(password: String, username: String) {
        val settings = db.appSettingsDao().get() ?: AppSettings()
        check(settings.masterPasswordHash.isBlank()) { AppStrings.s(R.string.fym_master_already) }
        db.appSettingsDao().save(settings.copy(masterPasswordHash = FinancialYearSecurity.hash(password)))
        db.adminAuditDao().insert(AdminAuditLog(financialYearId = settings.activeYearId, username = username, accessMethod = "INITIAL_MASTER_PASSWORD", action = "SET_MASTER_PASSWORD"))
    }

    suspend fun setYearPassword(yearId: Long, password: String, masterPassword: String, username: String) {
        val settings = db.appSettingsDao().get() ?: AppSettings()
        check(settings.masterPasswordHash.isNotBlank() && FinancialYearSecurity.verify(masterPassword, settings.masterPasswordHash)) { AppStrings.s(R.string.err_master_wrong) }
        val year = db.financialYearDao().get(yearId) ?: error(AppStrings.s(R.string.err_year_missing))
        db.financialYearDao().update(year.copy(passwordHash = FinancialYearSecurity.hash(password)))
        db.adminAuditDao().insert(AdminAuditLog(financialYearId = yearId, username = username, accessMethod = "MASTER_PASSWORD", action = "SET_YEAR_PASSWORD"))
    }

    suspend fun openYear(yearId: Long, password: String, username: String): String {
        return db.withTransaction {
            val year = db.financialYearDao().get(yearId) ?: error(AppStrings.s(R.string.err_year_missing))
            val settings = db.appSettingsDao().get() ?: AppSettings()
            val masterOk = settings.masterPasswordHash.isNotBlank() &&
                FinancialYearSecurity.verify(password, settings.masterPasswordHash)
            val yearOk = year.passwordHash.isNotBlank() && FinancialYearSecurity.verify(password, year.passwordHash)
            check(masterOk || yearOk) { AppStrings.s(R.string.err_password_wrong) }
            db.appSettingsDao().save(settings.copy(activeYearId = year.id))
            db.adminAuditDao().insert(AdminAuditLog(
                financialYearId = year.id,
                username = username,
                accessMethod = if (masterOk) "MASTER_PASSWORD" else "YEAR_PASSWORD",
                action = if (year.isClosed) "OPEN_ARCHIVED_READ_ONLY" else "OPEN_ACTIVE_YEAR"
            ))
            if (year.isClosed) AppStrings.s(R.string.fym_opened_review, year.label) else AppStrings.s(R.string.fym_opened, year.label)
        }
    }

    suspend fun renameYear(yearId: Long, newLabel: String, masterPassword: String, username: String) {
        val settings = db.appSettingsDao().get() ?: AppSettings()
        check(settings.masterPasswordHash.isNotBlank() && FinancialYearSecurity.verify(masterPassword, settings.masterPasswordHash)) { AppStrings.s(R.string.err_master_wrong) }
        val label = newLabel.trim()
        require(label.isNotBlank()) { AppStrings.s(R.string.fym_year_label_required) }
        check(db.financialYearDao().getAll().none { it.id != yearId && it.label.equals(label, true) }) { AppStrings.s(R.string.fym_label_used) }
        val year = db.financialYearDao().get(yearId) ?: error(AppStrings.s(R.string.err_year_missing))
        db.financialYearDao().update(year.copy(label = label))
        db.adminAuditDao().insert(AdminAuditLog(financialYearId = yearId, username = username, accessMethod = "MASTER_PASSWORD", action = "RENAME_FINANCIAL_YEAR"))
    }

    suspend fun resetYearPassword(yearId: Long, newPassword: String, masterPassword: String, username: String) {
        val settings = db.appSettingsDao().get() ?: AppSettings()
        check(settings.masterPasswordHash.isNotBlank() && FinancialYearSecurity.verify(masterPassword, settings.masterPasswordHash)) { AppStrings.s(R.string.err_master_wrong) }
        val year = db.financialYearDao().get(yearId) ?: error(AppStrings.s(R.string.err_year_missing))
        db.financialYearDao().update(year.copy(passwordHash = FinancialYearSecurity.hash(newPassword)))
        db.adminAuditDao().insert(AdminAuditLog(financialYearId = yearId, username = username, accessMethod = "MASTER_PASSWORD", action = "RESET_YEAR_PASSWORD"))
    }

    suspend fun closeAndCreateNextYear(password: String, newYearLabel: String, newYearPassword: String, username: String): Long {
        return db.withTransaction {
            val settings = db.appSettingsDao().get() ?: AppSettings()
            check(settings.masterPasswordHash.isNotBlank() &&
                FinancialYearSecurity.verify(password, settings.masterPasswordHash)) {
                AppStrings.s(R.string.fym_need_master)
            }
            val old = db.financialYearDao().get(settings.activeYearId) ?: error("السنة الحالية غير موجودة")
            check(!old.isClosed) { AppStrings.s(R.string.fym_current_closed) }
            val label = newYearLabel.trim()
            require(label.isNotBlank()) { AppStrings.s(R.string.fym_new_label_required) }
            check(db.financialYearDao().getAll().none { it.label.equals(label, true) }) { AppStrings.s(R.string.fym_label_exists) }
            val oldYear = Calendar.getInstance().apply { timeInMillis = old.startAt }.get(Calendar.YEAR)
            val nextYear = oldYear + 1
            val start = Calendar.getInstance().apply {
                set(nextYear, Calendar.JANUARY, 1, 0, 0, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val end = Calendar.getInstance().apply {
                set(nextYear, Calendar.DECEMBER, 31, 23, 59, 59); set(Calendar.MILLISECOND, 999)
            }.timeInMillis
            val newId = db.financialYearDao().insert(FinancialYear(
                label = label, startAt = start, endAt = end,
                passwordHash = FinancialYearSecurity.hash(newYearPassword), isClosed = false
            ))
            // ترحيل أرصدة المخزون إلى السنة الجديدة مع إبقاء سجل السنة السابقة كما هو.
            val stock = db.productDao().getAllForYear(old.id)
            db.productDao().insertAll(stock.map { it.copy(id = 0, financialYearId = newId) })
            db.categoryDao().insertAll(db.categoryDao().getAllForYear(old.id).map { it.copy(id = 0, financialYearId = newId) })
            db.supplierDao().insertAll(db.supplierDao().getAllForYear(old.id).map { it.copy(id = 0, financialYearId = newId) })
            db.financialYearDao().update(old.copy(isClosed = true, closedAt = System.currentTimeMillis()))
            db.appSettingsDao().save(settings.copy(activeYearId = newId))
            db.adminAuditDao().insert(AdminAuditLog(
                financialYearId = old.id, username = username,
                accessMethod = "MASTER_PASSWORD", action = "CLOSE_YEAR_AND_CARRY_STOCK_TO_$newId"
            ))
            newId
        }
    }
}

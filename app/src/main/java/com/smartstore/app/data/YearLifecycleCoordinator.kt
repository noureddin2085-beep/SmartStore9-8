package com.smartstore.app.data
import com.smartstore.app.R
import com.smartstore.app.AppStrings

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID

/**
 * Idempotent, journal-backed coordinators for year lifecycle operations that touch
 * both master.db and a year database. Each stage re-checks durable state so a
 * process crash can be resumed without duplicating stock or metadata.
 */
class YearLifecycleCoordinator(context: Context) {
    private val appContext = context.applicationContext
    private val master = MasterDatabase.get(appContext)
    private val masterDao = master.masterDao()
    private val registry = YearDatabaseRegistry(appContext)

    suspend fun resumeOpenOperations() = withContext(Dispatchers.IO) {
        for (entry in masterDao.openJournalEntries()) {
            when (entry.type) {
                "CLOSE_AND_CARRY" -> resumeCloseAndCarry(entry)
                else -> markFailed(entry, "عملية غير معروفة عند الاستئناف: ${entry.type}")
            }
        }
    }

    /**
     * Close the active year and open the next one, carrying stock/categories/suppliers.
     * Returns the new year id.
     */
    suspend fun closeAndCarry(
        masterPassword: String,
        newYearLabel: String,
        newYearPassword: String,
        username: String
    ): Long = withContext(Dispatchers.IO) {
        val settings = masterDao.settings() ?: error(AppStrings.s(R.string.fym_need_master))
        check(
            settings.masterPasswordHash.isNotBlank() &&
                FinancialYearSecurity.verify(masterPassword, settings.masterPasswordHash)
        ) { AppStrings.s(R.string.fym_need_master) }

        val old = masterDao.year(settings.activeYearId) ?: error("السنة الحالية غير موجودة")
        check(!old.isClosed) { AppStrings.s(R.string.fym_current_closed) }

        val label = newYearLabel.trim()
        require(label.isNotBlank()) { AppStrings.s(R.string.fym_new_label_required) }
        check(masterDao.years().none { it.label.equals(label, true) }) {
            AppStrings.s(R.string.fym_label_exists)
        }

        val operationId = "close_carry_${old.id}_${System.currentTimeMillis()}"
        val payload = JSONObject()
            .put("label", label)
            .put("username", username)
            .put("oldYearId", old.id)
            .toString()

        putJournal(
            OperationJournal(
                operationId = operationId,
                type = "CLOSE_AND_CARRY",
                status = "RUNNING",
                stage = "INIT",
                sourceYearId = old.id,
                payloadJson = payload
            )
        )

        try {
            executeCloseAndCarry(operationId, old, label, newYearPassword, username)
        } catch (e: Exception) {
            val current = masterDao.journal(operationId)
            if (current != null) markFailed(current, e.message ?: "unknown")
            throw e
        }
    }

    private suspend fun resumeCloseAndCarry(entry: OperationJournal) {
        val oldId = entry.sourceYearId ?: return markFailed(entry, "sourceYearId مفقود")
        val old = masterDao.year(oldId) ?: return markFailed(entry, "السنة المصدر غير موجودة")
        val payload = JSONObject(entry.payloadJson.ifBlank { "{}" })
        val label = payload.optString("label", "")
        val username = payload.optString("username", "system")
        if (label.isBlank()) return markFailed(entry, "تسمية السنة الجديدة مفقودة")
        // Password is intentionally never stored in the journal. Metadata creation is
        // atomic with recording targetYearId, so a missing target means no safe resume.
        if (entry.targetYearId == null) {
            return markFailed(entry, "توقفت العملية قبل تسجيل السنة الجديدة؛ أعد إنشاء السنة يدوياً")
        }
        if (entry.targetYearId != null) {
            try {
                continueCloseAndCarryFrom(entry, old, username)
            } catch (e: Exception) {
                markFailed(entry, e.message ?: "resume failed")
            }
        }
    }

    private suspend fun executeCloseAndCarry(
        operationId: String,
        old: FinancialYear,
        label: String,
        newYearPassword: String,
        username: String
    ): Long {
        // Build metadata first; insert it, register its database file, and persist the
        // target ID in one master-database transaction. This prevents orphan years if
        // the process is killed between these related writes.
        val oldYearNum = Calendar.getInstance().apply { timeInMillis = old.startAt }.get(Calendar.YEAR)
        val nextYear = oldYearNum + 1
        val start = Calendar.getInstance().apply {
            set(nextYear, Calendar.JANUARY, 1, 0, 0, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val end = Calendar.getInstance().apply {
            set(nextYear, Calendar.DECEMBER, 31, 23, 59, 59); set(Calendar.MILLISECOND, 999)
        }.timeInMillis

        val newYear = FinancialYear(
            label = label,
            startAt = start,
            endAt = end,
            passwordHash = FinancialYearSecurity.hash(newYearPassword),
            isClosed = false
        )
        val newId = master.withTransaction {
            val createdId = masterDao.insertYear(newYear)
            val fileName = "financial_year_$createdId.db"
            masterDao.putFiles(listOf(FinancialYearFile(createdId, fileName)))
            masterDao.putJournal(
                (masterDao.journal(operationId) ?: error("journal missing")).copy(
                    targetYearId = createdId,
                    stage = "YEAR_META_DONE",
                    updatedAt = System.currentTimeMillis()
                )
            )
            createdId
        }

        // Stage COPY_STOCK
        advance(operationId, "COPY_STOCK", newId)
        val oldSession = registry.session(old.id)
        val stock = oldSession.read { products() }
        val cats = oldSession.read { categories() }
        val suppliers = oldSession.read { suppliers() }

        val newSession = registry.session(newId)
        newSession.write {
            // Idempotent: clear then insert so resume does not double-count
            clearAllYearData()
            putProducts(stock.map { it.copy(id = 0, financialYearId = newId) })
            putCategories(cats.map { it.copy(id = 0, financialYearId = newId) })
            putSuppliers(suppliers.map { it.copy(id = 0, financialYearId = newId) })
        }

        // Stage CLOSE_OLD
        advance(operationId, "CLOSE_OLD", newId)
        registry.setClosed(old.id, true)
        master.withTransaction {
            val settings = masterDao.settings() ?: error("إعدادات مفقودة")
            masterDao.putSettings(settings.copy(activeYearId = newId))
            masterDao.audit(
                AdminAuditLog(
                    financialYearId = old.id,
                    username = username,
                    accessMethod = "MASTER_PASSWORD",
                    action = "CLOSE_YEAR_AND_CARRY_STOCK_TO_$newId"
                )
            )
        }

        // Stage DONE
        master.withTransaction {
            masterDao.putJournal(
                (masterDao.journal(operationId) ?: error("journal missing")).copy(
                    status = "COMPLETED",
                    stage = "DONE",
                    targetYearId = newId,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        return newId
    }

    private suspend fun continueCloseAndCarryFrom(entry: OperationJournal, old: FinancialYear, username: String) {
        val newId = entry.targetYearId ?: return
        when (entry.stage) {
            "YEAR_META_DONE", "COPY_STOCK" -> {
                val oldSession = registry.session(old.id)
                val stock = oldSession.read { products() }
                val cats = oldSession.read { categories() }
                val suppliers = oldSession.read { suppliers() }
                val newSession = registry.session(newId)
                newSession.write {
                    clearAllYearData()
                    putProducts(stock.map { it.copy(id = 0, financialYearId = newId) })
                    putCategories(cats.map { it.copy(id = 0, financialYearId = newId) })
                    putSuppliers(suppliers.map { it.copy(id = 0, financialYearId = newId) })
                }
                advance(entry.operationId, "CLOSE_OLD", newId)
                registry.setClosed(old.id, true)
                master.withTransaction {
                    val settings = masterDao.settings() ?: error("إعدادات مفقودة")
                    masterDao.putSettings(settings.copy(activeYearId = newId))
                    masterDao.audit(
                        AdminAuditLog(
                            financialYearId = old.id,
                            username = username,
                            accessMethod = "MASTER_PASSWORD",
                            action = "CLOSE_YEAR_AND_CARRY_STOCK_TO_$newId"
                        )
                    )
                    masterDao.putJournal(
                        entry.copy(status = "COMPLETED", stage = "DONE", updatedAt = System.currentTimeMillis())
                    )
                }
            }
            "CLOSE_OLD" -> {
                registry.setClosed(old.id, true)
                master.withTransaction {
                    val settings = masterDao.settings() ?: error("إعدادات مفقودة")
                    masterDao.putSettings(settings.copy(activeYearId = newId))
                    val auditAction = "CLOSE_YEAR_AND_CARRY_STOCK_TO_$newId"
                    if (masterDao.auditSnapshot().none {
                            it.financialYearId == old.id && it.action == auditAction
                        }) {
                        masterDao.audit(
                            AdminAuditLog(
                                financialYearId = old.id,
                                username = username,
                                accessMethod = "MASTER_PASSWORD",
                                action = auditAction
                            )
                        )
                    }
                    masterDao.putJournal(
                        entry.copy(status = "COMPLETED", stage = "DONE", updatedAt = System.currentTimeMillis())
                    )
                }
            }
            "DONE" -> {
                master.withTransaction {
                    masterDao.putJournal(entry.copy(status = "COMPLETED", updatedAt = System.currentTimeMillis()))
                }
            }
            else -> markFailed(entry, "مرحلة غير قابلة للاستئناف: ${entry.stage}")
        }
    }

    private suspend fun putJournal(entry: OperationJournal) {
        master.withTransaction { masterDao.putJournal(entry) }
    }

    private suspend fun advance(operationId: String, stage: String, targetYearId: Long? = null) {
        master.withTransaction {
            val cur = masterDao.journal(operationId) ?: error("journal missing")
            masterDao.putJournal(
                cur.copy(
                    stage = stage,
                    targetYearId = targetYearId ?: cur.targetYearId,
                    status = "RUNNING",
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    private suspend fun markFailed(entry: OperationJournal, message: String) {
        master.withTransaction {
            masterDao.putJournal(
                entry.copy(
                    status = "FAILED",
                    errorMessage = message.take(500),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }
}

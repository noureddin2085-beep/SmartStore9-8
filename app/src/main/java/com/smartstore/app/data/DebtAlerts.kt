package com.smartstore.app.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.smartstore.app.ui.StoreProfilePrefs
import com.smartstore.app.ui.formatMoneyWithProfile
import java.util.concurrent.TimeUnit

/**
 * تنبيه الديون اليومي عبر WorkManager: يذكّر بالديون المستحقة أو النشطة للزبائن والموردين.
 * قراءة فقط — لا يعدّل أي بيانات في قاعدة البيانات.
 */
object DebtAlerts {
    const val CHANNEL_ID = "smartstore_debt_alerts"
    private const val WORK_NAME = "smartstore_debt_check"
    private const val NOTIFICATION_ID = 4202

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<DebtAlertWorker>(1, TimeUnit.DAYS).build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    suspend fun check(context: Context) {
        val runtime = AppRuntime.get(context)
        val (customers, suppliers) = runCatching {
            if (runtime.isSplit()) {
                val c = runtime.registry.activeSession().read { customers() }
                val s = runtime.registry.activeSession().read { suppliers() }
                c to s
            } else {
                val yearId = runtime.legacyDb.financialYearDao().getAll().firstOrNull { !it.isClosed }?.id ?: 1L
                runtime.legacyDb.customerDao().getAllForYear(yearId) to
                    runtime.legacyDb.supplierDao().getAllForYear(yearId)
            }
        }.getOrElse { return }

        notify(context, customers, suppliers)
    }

    fun notify(context: Context, customers: List<Customer>, suppliers: List<Supplier>) {
        val now = System.currentTimeMillis()
        val profile = StoreProfilePrefs.load(context)

        val overdueCustomers = customers.filter { it.debt > 0.0 && it.dueDate > 0L && it.dueDate <= now }
        val overdueSuppliers = suppliers.filter { it.debt > 0.0 && it.dueDate > 0L && it.dueDate <= now }
        val totalCustDebt = customers.sumOf { it.debt.coerceAtLeast(0.0) }
        val totalSuppDebt = suppliers.sumOf { it.debt.coerceAtLeast(0.0) }

        if (overdueCustomers.isEmpty() && overdueSuppliers.isEmpty() && totalCustDebt <= 0.0 && totalSuppDebt <= 0.0) return

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "تنبيهات الديون",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "تذكير يومي بالديون النشطة والمستحقة للزبائن والموردين" }
            manager.createNotificationChannel(channel)
        }

        val lines = mutableListOf<String>()
        if (overdueCustomers.isNotEmpty()) {
            lines.add("ديون زبائن مستحقة (${overdueCustomers.size}): ${overdueCustomers.take(3).joinToString("، ") { it.name }}")
        } else if (totalCustDebt > 0.0) {
            lines.add("إجمالي ديون الزبائن: ${formatMoneyWithProfile(totalCustDebt, profile)}")
        }
        if (overdueSuppliers.isNotEmpty()) {
            lines.add("ديون موردين مستحقة (${overdueSuppliers.size}): ${overdueSuppliers.take(3).joinToString("، ") { it.name }}")
        } else if (totalSuppDebt > 0.0) {
            lines.add("إجمالي ديون الموردين: ${formatMoneyWithProfile(totalSuppDebt, profile)}")
        }
        if (lines.isEmpty()) return

        val title = if (overdueCustomers.isNotEmpty() || overdueSuppliers.isNotEmpty()) {
            "تنبيه: ديون مستحقة السداد"
        } else {
            "ملخص الديون اليومي"
        }
        val body = lines.joinToString("\n")
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(title)
            .setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }
}

class DebtAlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { DebtAlerts.check(applicationContext) }
        return Result.success()
    }
}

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
import java.util.concurrent.TimeUnit

/**
 * تنبيه نقص المخزون: إشعار يومي بالمنتجات التي وصلت إلى الحد الأدنى أو أقل.
 * لا يغيّر أي بيانات؛ يقرأ فقط.
 */
object StockAlerts {
    const val CHANNEL_ID = "smartstore_stock_alerts"
    private const val WORK_NAME = "smartstore_stock_check"
    private const val NOTIFICATION_ID = 4201

    fun lowStock(products: List<Product>): List<Product> =
        products.filter { it.qty <= it.minQty }.sortedBy { it.qty.toDouble() / it.minQty.coerceAtLeast(1) }

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<StockAlertWorker>(1, TimeUnit.DAYS).build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** يقرأ المنتجات من قاعدة السنة النشطة ثم يرسل إشعاراً إن وجد نقصاً. */
    suspend fun check(context: Context) {
        val runtime = AppRuntime.get(context)
        val products = runCatching {
            if (runtime.isSplit()) {
                runtime.registry.activeSession().read { products() }
            } else {
                runtime.legacyDb.productDao().getAll()
            }
        }.getOrElse { return }
        notify(context, lowStock(products))
    }

    fun notify(context: Context, low: List<Product>) {
        if (low.isEmpty()) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "تنبيهات المخزون",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "تنبيه عند وصول منتج إلى الحد الأدنى" }
            manager.createNotificationChannel(channel)
        }

        val names = low.take(4).joinToString("، ") { "${it.name} (${it.qty})" }
        val text = if (low.size <= 4) names else "$names و${low.size - 4} منتجات أخرى"
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("نقص المخزون: ${low.size} منتج")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }
}

class StockAlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { StockAlerts.check(applicationContext) }
        return Result.success()
    }
}

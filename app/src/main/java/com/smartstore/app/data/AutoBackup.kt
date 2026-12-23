package com.smartstore.app.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Daily automatic backup of the whole database into the app's private internal folder.
 * Files are AES-256-GCM encrypted with a key kept in the Android Keystore, so they cannot
 * be opened on another phone. Use the manual encrypted export to move data to a new device.
 * The last [MAX_FILES] backups are kept.
 */
object AutoBackup {
    private const val PREFS = "smartstore_auto_backup"
    private const val KEY_LAST_RUN = "last_run_ms"
    private const val KEY_LAST_ERROR = "last_error"
    private const val MAX_FILES = 7
    private const val MIN_INTERVAL_MS = 20L * 60L * 60L * 1000L
    private const val WORK_NAME = "smartstore_auto_backup"
    const val FILE_EXTENSION = ".ssb"

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun isDue(context: Context, now: Long = System.currentTimeMillis()): Boolean =
        now - lastRunAt(context) >= MIN_INTERVAL_MS

    fun lastRunAt(context: Context): Long = prefs(context).getLong(KEY_LAST_RUN, 0L)

    fun lastError(context: Context): String? = prefs(context).getString(KEY_LAST_ERROR, null)

    /** Private internal backup directory (preferred over external storage). */
    fun dir(context: Context): File =
        File(context.filesDir, "backups").apply { mkdirs() }

    private fun legacyExternalDir(context: Context): File? =
        context.getExternalFilesDir("backups")?.takeIf { it.isDirectory }

    fun latest(context: Context): File? {
        val internal = dir(context).listFiles { f -> f.isFile && f.name.endsWith(FILE_EXTENSION) }?.toList().orEmpty()
        val external = legacyExternalDir(context)?.listFiles { f -> f.isFile && f.name.endsWith(FILE_EXTENSION) }?.toList().orEmpty()
        return (internal + external).maxByOrNull { it.lastModified() }
    }

    /** Writes one encrypted copy and prunes old ones. Returns the new file. */
    fun run(context: Context, snapshot: Snapshot): File {
        val json = BackupCodec.encode(snapshot).toByteArray(Charsets.UTF_8)
        val encrypted = BackupCrypto.encrypt(json)
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        val target = File(dir(context), "smartstore-$stamp$FILE_EXTENSION")
        val temp = File(dir(context), "${target.name}.part")
        temp.writeBytes(encrypted)
        if (!temp.renameTo(target)) {
            target.writeBytes(encrypted)
            temp.delete()
        }
        prune(context)
        prefs(context).edit()
            .putLong(KEY_LAST_RUN, System.currentTimeMillis())
            .remove(KEY_LAST_ERROR)
            .apply()
        return target
    }

    /** Fail closed: auto backups must be encrypted with the device Keystore key. */
    fun read(context: Context, file: File): Snapshot {
        val bytes = file.readBytes()
        require(BackupCrypto.isEncrypted(bytes)) { "ملف النسخة التلقائية غير مشفر أو تالف" }
        val plain = BackupCrypto.decrypt(bytes)
        return BackupCodec.decode(String(plain, Charsets.UTF_8))
    }

    fun recordError(context: Context, message: String) {
        prefs(context).edit().putString(KEY_LAST_ERROR, message.take(300)).apply()
    }

    private fun prune(context: Context) {
        val files = dir(context).listFiles { f -> f.isFile && f.name.endsWith(FILE_EXTENSION) }
            ?.sortedByDescending { it.lastModified() } ?: return
        files.drop(MAX_FILES).forEach { it.delete() }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

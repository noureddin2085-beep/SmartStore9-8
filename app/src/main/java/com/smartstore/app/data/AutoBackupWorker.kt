package com.smartstore.app.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/** Runs the encrypted daily backup without opening the UI. */
class AutoBackupWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = try {
        val runtime = AppRuntime.get(applicationContext)
        val ready = runtime.ensureReady()
        val snapshot = if (ready) runtime.splitStore.snapshot() else runtime.legacyStore.snapshot()
        AutoBackup.run(applicationContext, snapshot)
        Result.success()
    } catch (e: Exception) {
        AutoBackup.recordError(applicationContext, e.message ?: "auto backup failed")
        Result.retry()
    }
}

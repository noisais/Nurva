package com.nurva.app.util

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.nurva.app.db.DatabaseHolder
import com.nurva.app.sync.auth.NurvaRepository
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

class NurvaWallpaperUploadWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val jobId = inputData.getString(KEY_JOB_ID) ?: return Result.failure()
        val dao = DatabaseHolder.Database.nurvaSyncDao()
        val job = dao.getUploadJob(jobId) ?: return Result.success()
        if (job.status == NurvaRepository.UPLOAD_CANCELLED) return Result.success()
        val repository = NurvaRepository(applicationContext)
        if (repository.currentSession()?.userId != job.userId) return Result.failure()
        return try {
            repository.processWallpaperUpload(jobId) { progress ->
                setProgressAsync(Data.Builder().putFloat(KEY_PROGRESS, progress).build())
            }
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val latest = dao.getUploadJob(jobId)
            if (latest == null || latest.status == NurvaRepository.UPLOAD_CANCELLED) {
                Result.success()
            } else {
                NurvaNotifications.showSync(
                    applicationContext,
                    "Wallpaper upload will retry",
                    error.message?.take(180) ?: "Nurva saved this upload and will retry when connected."
                )
                Result.retry()
            }
        }
    }

    companion object {
        const val KEY_JOB_ID = "nurva_upload_job_id"
        const val KEY_PROGRESS = "nurva_upload_progress"
        private const val WORK_PREFIX = "nurva-wallpaper-upload-"

        private fun constraints(context: Context) = Constraints.Builder()
            .setRequiredNetworkType(
                if (Preferences.getBoolean(Preferences.syncOnUnmeteredNetworkKey, false)) {
                    NetworkType.UNMETERED
                } else {
                    NetworkType.CONNECTED
                }
            )
            .build()

        fun enqueue(context: Context, jobId: String, replace: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<NurvaWallpaperUploadWorker>()
                .setInputData(Data.Builder().putString(KEY_JOB_ID, jobId).build())
                .setConstraints(constraints(context))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .addTag(WORK_PREFIX + jobId)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_PREFIX + jobId,
                if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                request
            )
        }

        fun cancel(context: Context, jobId: String) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_PREFIX + jobId)
        }

        suspend fun enqueueRecoverable(context: Context, replaceExisting: Boolean = false) {
            val dao = DatabaseHolder.Database.nurvaSyncDao()
            val userId = NurvaRepository(context).currentSession()?.userId ?: return
            dao.getRecoverableUploadJobs().filter { it.userId == userId }.forEach { job ->
                enqueue(context, job.jobId, replace = replaceExisting)
            }
        }
    }
}

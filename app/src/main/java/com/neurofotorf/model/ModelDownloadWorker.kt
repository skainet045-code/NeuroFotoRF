package com.neurofotorf.model

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect

/**
 * Performs a model download outside the Activity lifecycle.
 *
 * The worker never opens an ONNX session. It only transfers bytes, verifies the
 * SHA-256 checksum and atomically installs the model in private app storage.
 */
class ModelDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val modelId = inputData.getString(KEY_MODEL_ID)
            ?: return Result.failure(workDataOf(KEY_ERROR to "Не указан идентификатор модели"))
        val requestedAt = inputData.getLong(KEY_REQUESTED_AT, System.currentTimeMillis())
        val model = try {
            ModelManifestRepository.findDownloadable(applicationContext, modelId)
        } catch (error: Exception) {
            return Result.failure(
                workDataOf(
                    KEY_ERROR to "Не удалось прочитать доверенный каталог моделей: ${error.localizedMessage ?: error.javaClass.simpleName}",
                    KEY_REQUESTED_AT to requestedAt
                )
            )
        } ?: return Result.failure(
            workDataOf(
                KEY_ERROR to "Модель '$modelId' отсутствует в каталоге или ещё не разрешена для загрузки",
                KEY_REQUESTED_AT to requestedAt
            )
        )

        return try {
            setForeground(createForegroundInfo(0))
            var lastPercent = -1
            var lastProgressBytes = 0L
            var lastNotificationPercent = -5
            ModelDownloadManager(applicationContext).download(model).collect { progress ->
                val fraction = progress.fraction
                val percent = fraction?.let { (it * 100f).toInt().coerceIn(0, 100) }
                val data = workDataOf(
                    KEY_MODEL_ID to model.id,
                    KEY_DOWNLOADED_BYTES to progress.downloadedBytes,
                    KEY_TOTAL_BYTES to (progress.totalBytes ?: -1L),
                    KEY_PROGRESS to (fraction ?: -1f),
                    KEY_REQUESTED_AT to requestedAt
                )
                val progressChanged = percent != null && percent != lastPercent
                val unknownTotalAdvanced = percent == null &&
                    progress.downloadedBytes - lastProgressBytes >= PROGRESS_BYTE_INTERVAL
                if (progressChanged || unknownTotalAdvanced) {
                    setProgress(data)
                    lastPercent = percent ?: -1
                    lastProgressBytes = progress.downloadedBytes
                }
                if (percent != null &&
                    (percent == 100 || percent - lastNotificationPercent >= 5)
                ) {
                    setForeground(createForegroundInfo(percent))
                    lastNotificationPercent = percent
                }
            }
            Result.success(workDataOf(KEY_MODEL_ID to model.id, KEY_REQUESTED_AT to requestedAt))
        } catch (cancelled: CancellationException) {
            // The transport manager fsyncs and preserves its mirror-specific
            // partial file before the cancellation reaches WorkManager.
            throw cancelled
        } catch (error: IOException) {
            val message = error.localizedMessage ?: "Ошибка сети при загрузке модели"
            if (runAttemptCount < MAX_RETRIES) {
                Result.retry()
            } else {
                Result.failure(workDataOf(KEY_MODEL_ID to model.id, KEY_ERROR to message, KEY_REQUESTED_AT to requestedAt))
            }
        } catch (error: Exception) {
            Result.failure(
                workDataOf(
                    KEY_MODEL_ID to model.id,
                    KEY_ERROR to (error.localizedMessage ?: error.javaClass.simpleName),
                    KEY_REQUESTED_AT to requestedAt
                )
            )
        }
    }

    private fun createForegroundInfo(progress: Int): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE)
            as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Загрузка AI-моделей",
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }

        val text = when {
            progress >= 100 -> "Проверяем модель…"
            progress > 0 -> "Загрузка AI-модели · $progress%"
            else -> "Подготавливаем загрузку AI-модели…"
        }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("НейроФото")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress.coerceIn(0, 100), progress <= 0)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val KEY_MODEL_ID = "model_id"
        const val KEY_DOWNLOADED_BYTES = "downloaded_bytes"
        const val KEY_TOTAL_BYTES = "total_bytes"
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"
        const val KEY_REQUESTED_AT = "requested_at"

        private const val MAX_RETRIES = 4
        private const val PROGRESS_BYTE_INTERVAL = 1_048_576L
        private const val CHANNEL_ID = "neurofoto_model_download"
        private const val NOTIFICATION_ID = 4108

        fun uniqueWorkName(modelId: String): String =
            "neurofoto-model-download-$modelId"

        fun createRequest(modelId: String): OneTimeWorkRequest =
            OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .setInputData(workDataOf(KEY_MODEL_ID to modelId, KEY_REQUESTED_AT to System.currentTimeMillis()))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    30,
                    TimeUnit.SECONDS
                )
                .build()
    }
}

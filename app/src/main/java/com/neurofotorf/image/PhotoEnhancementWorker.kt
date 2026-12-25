package com.neurofotorf.image

import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.neurofotorf.model.ModelCatalog
import com.neurofotorf.model.LaMaModel
import com.neurofotorf.model.DdColorModel
import com.neurofotorf.model.RealEsrganModel
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Runs photo enhancement as a foreground WorkManager job. The work survives
 * Activity/Compose disposal and is rescheduled by WorkManager if Android kills
 * the app process.
 */
class PhotoEnhancementWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val requestedAt = inputData.getLong(KEY_REQUESTED_AT, 0L)
        val inputPath = inputData.getString(KEY_INPUT_FILE)
            ?: return Result.failure(workDataOf(KEY_ERROR to "Не найден исходный файл фотографии", KEY_REQUESTED_AT to requestedAt))
        val modeName = inputData.getString(KEY_MODE) ?: EnhancementMode.PORTRAIT.name
        val mode = runCatching { EnhancementMode.valueOf(modeName) }
            .getOrDefault(EnhancementMode.PORTRAIT)
        val inputFile = File(inputPath)
        val inputDirectory = File(applicationContext.filesDir, "processing").canonicalFile
        val outputDirectory = File(applicationContext.filesDir, "results").apply { mkdirs() }
        // Keep recent results available to WorkManager/UI, but prevent unbounded
        // private-storage growth from old processed photos.
        ResultFileRetention.prune(outputDirectory)
        val maskPath = inputData.getString(KEY_MASK_FILE)?.takeIf { it.isNotBlank() }
        val maskFile = maskPath?.let(::File)
        val outputFile = File(outputDirectory, "$id.jpg")
        val sourceArchive = File(outputDirectory, "$id-original.jpg")
        val sourceArchiveTemp = File(outputDirectory, "$id-original.tmp")

        if (inputFile.canonicalFile.parentFile != inputDirectory || !inputFile.isFile) {
            return Result.failure(workDataOf(KEY_ERROR to "Не найден исходный файл фотографии", KEY_REQUESTED_AT to requestedAt))
        }

        setForeground(createForegroundInfo(0))
        setProgress(workDataOf(
            KEY_PROGRESS to 0f,
            KEY_INPUT_FILE to inputFile.absolutePath,
            KEY_REQUESTED_AT to requestedAt
        ))
        var source: Bitmap? = null
        var inference: OnnxTileInference? = null
        var modelWarning: String? = null
        var usedInpainting = false
        var usedColorization = false
        var completedBeforeEnhancement = 0f
        var preserveInputForRetry = false
        return try {
            val decoded = withContext(Dispatchers.IO) {
                BitmapFactory.decodeFile(inputFile.absolutePath)
            } ?: return Result.failure(workDataOf(KEY_ERROR to "Не удалось открыть фото", KEY_REQUESTED_AT to requestedAt))
            source = decoded

            // LaMa is an explicit repair operation. Validate the mask path before
            // opening the 208 MB model, then close its session before Real-ESRGAN.
            if (maskFile != null) {
                require(maskFile.canonicalFile.parentFile == inputDirectory && maskFile.isFile) {
                    "Не найден файл маски повреждений"
                }
                val mask = withContext(Dispatchers.IO) {
                    BitmapFactory.decodeFile(maskFile.absolutePath)
                } ?: error("Не удалось прочитать маску повреждений")
                val restored = try {
                    val lamaSession = withContext(Dispatchers.IO) {
                        LaMaModel.open(applicationContext)
                    }
                    try {
                        LaMaInpainting.process(
                            decoded,
                            mask,
                            lamaSession,
                            copySource = false,
                            scratchDirectory = applicationContext.cacheDir
                        )
                    } finally {
                        lamaSession.close()
                    }
                } finally {
                    mask.recycle()
                }
                if (restored !== decoded) decoded.recycle()
                source = restored
                usedInpainting = true
                setProgress(workDataOf(
                    KEY_PROGRESS to 0.12f,
                    KEY_INPUT_FILE to inputFile.absolutePath,
                    KEY_REQUESTED_AT to requestedAt
                ))
            }

            completedBeforeEnhancement = if (usedInpainting) 0.12f else 0f
            if (inputData.getBoolean(KEY_COLORIZE, false)) {
                check(DdColorModel.isInstalled(applicationContext)) {
                    "Сначала дождитесь юридического и технического допуска DDColor-Tiny"
                }
                setProgress(workDataOf(
                    KEY_PROGRESS to (completedBeforeEnhancement + 0.03f),
                    KEY_INPUT_FILE to inputFile.absolutePath,
                    KEY_REQUESTED_AT to requestedAt
                ))
                val activeSource = source ?: decoded
                val colorized = withContext(Dispatchers.IO) {
                    val colorModel = DdColorModel.open(applicationContext)
                    try {
                        withContext(Dispatchers.Default) {
                            DdColorColorizer.process(activeSource, colorModel)
                        }
                    } finally {
                        colorModel.close()
                    }
                }
                // DDColor is closed before the Real-ESRGAN session is opened.
                if (activeSource !== colorized) activeSource.recycle()
                source = colorized
                usedColorization = true
                completedBeforeEnhancement = (completedBeforeEnhancement + 0.25f).coerceAtMost(0.45f)
                setProgress(workDataOf(
                    KEY_PROGRESS to completedBeforeEnhancement,
                    KEY_INPUT_FILE to inputFile.absolutePath,
                    KEY_REQUESTED_AT to requestedAt
                ))
            }

            val modelFile = ModelCatalog.file(applicationContext)
            // LaMa and DDColor sessions have both been closed here. Only one ONNX session is
            // ever alive in this worker.
            if (modelFile.isFile) {
                val modelResult = withContext(Dispatchers.IO) {
                    try {
                        RealEsrganModel.open(applicationContext) to null
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        null to (error.localizedMessage ?: "AI-модель не прошла проверку")
                    }
                }
                inference = modelResult.first
                modelWarning = modelResult.second
            }

            val memoryClassMb = (applicationContext.getSystemService(Context.ACTIVITY_SERVICE)
                as ActivityManager).memoryClass
            // Larger tiles mean fewer ONNX invocations; keep a conservative tile on
            // low-memory phones to avoid native-memory exhaustion.
            val tileSize = when {
                memoryClassMb >= 512 -> 256
                memoryClassMb >= 384 -> 192
                else -> 128
            }
            // The final ARGB_8888 bitmap alone needs 4 bytes per pixel.
            // Scale its pixel budget with the app heap class so 4x inference
            // does not turn into a 96 MB output allocation on modest phones.
            val maxOutputPixels = TiledOutputSize.maxOutputPixelsForMemoryClass(memoryClassMb)
            val processingSource = source ?: decoded
            val modelScale = inference?.scaleFactor ?: 1
            val outputDimensions = TiledOutputSize.calculate(
                processingSource.width,
                processingSource.height,
                modelScale,
                maxOutputPixels
            )
            val processor = TiledOnnxProcessor(
                inference = inference,
                tileSize = tileSize,
                overlap = 8,
                maxOutputPixels = maxOutputPixels
            )

            var lastProgressPercent = -1
            var lastNotificationPercent = -5
            val enhanced = processor.processToBitmap(processingSource, mode) { fraction ->
                val overallFraction = completedBeforeEnhancement + fraction * (1f - completedBeforeEnhancement)
                val percent = (overallFraction * 100f).toInt().coerceIn(0, 100)
                // WorkManager updates are suspend calls: don't block the inference thread
                // with runBlocking for every tile.
                if (percent != lastProgressPercent) {
                    setProgress(workDataOf(
                        KEY_PROGRESS to overallFraction,
                        KEY_INPUT_FILE to inputFile.absolutePath,
                        KEY_REQUESTED_AT to requestedAt
                    ))
                    lastProgressPercent = percent
                }
                if (percent == 100 || percent - lastNotificationPercent >= 5) {
                    setForeground(createForegroundInfo(percent))
                    lastNotificationPercent = percent
                }
            }

            try {
                withContext(Dispatchers.IO) {
                    FileOutputStream(outputFile).use { stream ->
                        check(enhanced.compress(Bitmap.CompressFormat.JPEG, 95, stream)) {
                            "Не удалось сохранить обработанное фото"
                        }
                        stream.fd.sync()
                    }
                }
            } finally {
                enhanced.recycle()
            }

            withContext(Dispatchers.IO) {
                sourceArchiveTemp.delete()
                inputFile.inputStream().buffered().use { input ->
                    FileOutputStream(sourceArchiveTemp).use { output ->
                        input.copyTo(output)
                        output.fd.sync()
                    }
                }
                check(sourceArchiveTemp.isFile && sourceArchiveTemp.length() == inputFile.length()) {
                    "Не удалось сохранить исходную фотографию для сравнения"
                }
                sourceArchive.delete()
                check(sourceArchiveTemp.renameTo(sourceArchive)) {
                    "Не удалось завершить сохранение исходной фотографии"
                }
            }

            Result.success(
                workDataOf(
                    KEY_INPUT_FILE to sourceArchive.absolutePath,
                    KEY_OUTPUT_FILE to outputFile.absolutePath,
                    KEY_USED_AI to (inference != null),
                    KEY_USED_INPAINTING to usedInpainting,
                    KEY_USED_COLORIZATION to usedColorization,
                    KEY_MODEL_WARNING to modelWarning.orEmpty(),
                    KEY_OUTPUT_SCALE to outputDimensions.scale,
                    KEY_MODEL_SCALE to modelScale,
                    KEY_OUTPUT_WIDTH to outputDimensions.width,
                    KEY_OUTPUT_HEIGHT to outputDimensions.height,
                    KEY_REQUESTED_AT to requestedAt
                )
            )
        } catch (cancelled: CancellationException) {
            // A cancellation during JPEG encoding can leave a partial output.
            // It is never a valid result, so remove it before propagating cancel.
            runCatching { outputFile.delete() }
            runCatching { sourceArchive.delete() }
            runCatching { sourceArchiveTemp.delete() }
            // Explicit user cancellation should release the input immediately.
            // A system stop may be retried, so retain the source only when the
            // persisted WorkInfo is not terminally CANCELLED. If the state cannot
            // be read, preserve conservatively rather than breaking a retry.
            preserveInputForRetry = withContext(NonCancellable + Dispatchers.IO) {
                runCatching {
                    androidx.work.WorkManager.getInstance(applicationContext)
                        .getWorkInfoById(id).get()?.state != androidx.work.WorkInfo.State.CANCELLED
                }.getOrDefault(true)
            }
            throw cancelled
        } catch (error: Exception) {
            outputFile.delete()
            sourceArchive.delete()
            sourceArchiveTemp.delete()
            Result.failure(
                workDataOf(
                    KEY_ERROR to (error.localizedMessage ?: error.javaClass.simpleName),
                    KEY_REQUESTED_AT to requestedAt
                )
            )
        } finally {
            // Cleanup must be best-effort and independent: a native ONNX close
            // failure must not prevent releasing the source bitmap or input file.
            runCatching { source?.recycle() }
            runCatching { inference?.close() }
            if (!preserveInputForRetry) {
                runCatching { inputFile.delete() }
                runCatching { maskFile?.delete() }
            }
        }
    }

    private fun createForegroundInfo(progress: Int): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE)
            as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Обработка фотографий",
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setContentTitle("НейроФото")
            .setContentText(if (progress >= 100) "Сохраняем результат…" else "Улучшаем фотографию…")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, false)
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
        const val KEY_INPUT_FILE = "input_file"
        const val KEY_MODE = "enhancement_mode"
        const val KEY_REQUESTED_AT = "requested_at"
        const val KEY_PROGRESS = "progress"
        const val KEY_OUTPUT_FILE = "output_file"
        const val KEY_USED_AI = "used_ai"
        const val KEY_MASK_FILE = "mask_file"
        const val KEY_USED_INPAINTING = "used_inpainting"
        const val KEY_COLORIZE = "colorize"
        const val KEY_USED_COLORIZATION = "used_colorization"
        const val KEY_MODEL_WARNING = "model_warning"
        const val KEY_OUTPUT_SCALE = "output_scale"
        const val KEY_MODEL_SCALE = "model_scale"
        const val KEY_OUTPUT_WIDTH = "output_width"
        const val KEY_OUTPUT_HEIGHT = "output_height"
        const val KEY_ERROR = "error"
        const val UNIQUE_WORK_NAME = "neurofoto-photo-enhancement"
        private const val CHANNEL_ID = "neurofoto_processing"
        private const val NOTIFICATION_ID = 4107
    }
}

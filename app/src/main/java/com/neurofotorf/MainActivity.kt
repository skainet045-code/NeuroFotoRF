package com.neurofotorf

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.neurofotorf.image.EnhancementMode
import com.neurofotorf.image.DamageCandidateDetector
import com.neurofotorf.image.PhotoDecoder
import com.neurofotorf.image.PhotoEnhancementWorker
import com.neurofotorf.image.ProcessingSummaryFormatter
import com.neurofotorf.model.LaMaModel
import com.neurofotorf.model.ModelCatalog
import com.neurofotorf.model.ModelDownloadWorker
import com.neurofotorf.model.RealEsrganModel
import com.neurofotorf.storage.PhotoStore
import com.neurofotorf.ui.BeforeAfterSlider
import com.neurofotorf.ui.BrushStroke
import com.neurofotorf.ui.DamageBrushEditor
import com.neurofotorf.ui.createDamageMask
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.livedata.observeAsState
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { NeuroFotoScreen() }
    }
}

@Composable
private fun NeuroFotoScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var original by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<Bitmap?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var processingTilesCompleted by remember { mutableIntStateOf(0) }
    var processingTilesTotal by remember { mutableIntStateOf(0) }
    var lastTileMillis by remember { mutableLongStateOf(0L) }
    var averageTileMillis by remember { mutableLongStateOf(0L) }
    var currentTileNumber by remember { mutableIntStateOf(0) }
    var currentTileStartedAt by remember { mutableLongStateOf(0L) }
    var currentTileElapsedSeconds by remember { mutableLongStateOf(0L) }
    var processingStartedAt by remember { mutableLongStateOf(0L) }
    var processingElapsedSeconds by remember { mutableLongStateOf(0L) }
    var busy by remember { mutableStateOf(false) }
    var cancellationRequested by remember { mutableStateOf(false) }
    var loadingPhoto by remember { mutableStateOf(false) }
    var modelBusy by remember { mutableStateOf(false) }
    var modelProgress by remember { mutableFloatStateOf(0f) }
    var modelAvailable by remember { mutableStateOf(false) }
    var modelChecking by remember { mutableStateOf(true) }
    var handledTerminalWorkId by remember { mutableStateOf<UUID?>(null) }
    var modelMessage by remember {
        mutableStateOf("Скачайте AI-модель для нейросетевого увеличения разрешения.")
    }
    var message by remember { mutableStateOf("Фото остаётся на устройстве") }
    var performanceDetails by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(EnhancementMode.PORTRAIT) }
    var brushStrokes by remember { mutableStateOf<List<BrushStroke>>(emptyList()) }
    var brushWidth by remember { mutableFloatStateOf(0.025f) }
    var suggestionMask by remember { mutableStateOf<Bitmap?>(null) }
    var detectingDamage by remember { mutableStateOf(false) }
    var detectionMessage by remember { mutableStateOf("Автопоиск предлагает возможные царапины; каждую подсказку нужно проверить вручную.") }
    var lamaAvailable by remember { mutableStateOf(false) }
    var lamaBusy by remember { mutableStateOf(false) }
    var lamaProgress by remember { mutableFloatStateOf(-1f) }
    var lamaMessage by remember { mutableStateOf("LaMa восстанавливает выделенные кистью участки. Модель загружается отдельно.") }

    // Bitmaps are native allocations. Release replaced images only after Compose
    // has disposed the UI that was displaying them.
    DisposableEffect(original) {
        val displayedOriginal = original
        onDispose { displayedOriginal?.recycle() }
    }
    DisposableEffect(result) {
        val displayedResult = result
        onDispose { displayedResult?.recycle() }
    }
    DisposableEffect(suggestionMask) {
        val displayedMask = suggestionMask
        onDispose { displayedMask?.recycle() }
    }

    LaunchedEffect(context) {
        val installedModelIsUsable = withContext(Dispatchers.IO) {
            RealEsrganModel.isInstalled(context)
        }
        modelAvailable = installedModelIsUsable
        modelChecking = false
        modelMessage = if (installedModelIsUsable) {
            "Модель Real-ESRGAN x4 проверена и готова: каждый режим сначала выполняет нейросетевое увеличение, затем применяет выбранную настройку."
        } else {
            "AI-модель не найдена или не прошла проверку. Скачайте её заново для нейросетевого увеличения."
        }
    }

    LaunchedEffect(context) {
        lamaAvailable = withContext(Dispatchers.IO) {
            LaMaModel.isInstalled(context)
        }
        lamaMessage = if (lamaAvailable) {
            "Найден локальный файл LaMa. SHA-256 и ONNX-контракт проверяются перед запуском; модель ещё не одобрена для обычной загрузки."
        } else {
            "LaMa ожидает Android-проверки; скачивание модели пока не разрешено."
        }
    }

    val lamaWorkName = remember {
        ModelDownloadWorker.uniqueWorkName(LaMaModel.MODEL_ID)
    }
    val lamaDownloadInfos by WorkManager.getInstance(context)
        .getWorkInfosForUniqueWorkLiveData(lamaWorkName)
        .observeAsState(emptyList())
    LaunchedEffect(lamaDownloadInfos) {
        val info = lamaDownloadInfos.firstOrNull {
            it.state == androidx.work.WorkInfo.State.RUNNING ||
                it.state == androidx.work.WorkInfo.State.ENQUEUED ||
                it.state == androidx.work.WorkInfo.State.BLOCKED
        } ?: lamaDownloadInfos.maxByOrNull {
            maxOf(
                it.outputData.getLong(ModelDownloadWorker.KEY_REQUESTED_AT, 0L),
                it.progress.getLong(ModelDownloadWorker.KEY_REQUESTED_AT, 0L)
            )
        } ?: return@LaunchedEffect
        when (info.state) {
            androidx.work.WorkInfo.State.ENQUEUED,
            androidx.work.WorkInfo.State.BLOCKED,
            androidx.work.WorkInfo.State.RUNNING -> {
                lamaBusy = true
                lamaProgress = info.progress.getFloat(ModelDownloadWorker.KEY_PROGRESS, -1f)
                val downloaded = info.progress.getLong(ModelDownloadWorker.KEY_DOWNLOADED_BYTES, 0L)
                val total = info.progress.getLong(ModelDownloadWorker.KEY_TOTAL_BYTES, -1L)
                lamaMessage = if (total > 0L) {
                    "Загружено %.1f из %.1f МБ".format(downloaded / 1048576f, total / 1048576f)
                } else {
                    "Загрузка LaMa выполняется в фоне…"
                }
            }
            androidx.work.WorkInfo.State.SUCCEEDED -> {
                lamaBusy = false
                lamaAvailable = withContext(Dispatchers.IO) {
                    LaMaModel.isInstalled(context)
                }
                lamaProgress = if (lamaAvailable) 1f else -1f
                lamaMessage = if (lamaAvailable) {
                    "LaMa загружена. Контрольная сумма проверена загрузчиком."
                } else {
                    "Файл модели не прошёл проверку размера. Повторите загрузку."
                }
            }
            androidx.work.WorkInfo.State.FAILED -> {
                lamaBusy = false
                lamaAvailable = false
                lamaMessage = "Ошибка загрузки LaMa: " +
                    (info.outputData.getString(ModelDownloadWorker.KEY_ERROR) ?: "неизвестная ошибка")
            }
            androidx.work.WorkInfo.State.CANCELLED -> {
                lamaBusy = false
                lamaMessage = "Загрузка LaMa отменена."
            }
            else -> Unit
        }
    }

    val workInfos by WorkManager.getInstance(context)
        .getWorkInfosForUniqueWorkLiveData(PhotoEnhancementWorker.UNIQUE_WORK_NAME)
        .observeAsState(emptyList())

    val modelWorkName = remember {
        ModelDownloadWorker.uniqueWorkName(ModelCatalog.REAL_ESRGAN_X4PLUS.id)
    }
    val modelDownloadInfos by WorkManager.getInstance(context)
        .getWorkInfosForUniqueWorkLiveData(modelWorkName)
        .observeAsState(emptyList())
    var handledModelDownloadWorkId by remember { mutableStateOf<UUID?>(null) }

    LaunchedEffect(modelDownloadInfos) {
        val info = modelDownloadInfos.firstOrNull {
            it.state == androidx.work.WorkInfo.State.RUNNING ||
                it.state == androidx.work.WorkInfo.State.ENQUEUED ||
                it.state == androidx.work.WorkInfo.State.BLOCKED
        } ?: modelDownloadInfos.maxByOrNull {
            maxOf(
                it.outputData.getLong(ModelDownloadWorker.KEY_REQUESTED_AT, 0L),
                it.progress.getLong(ModelDownloadWorker.KEY_REQUESTED_AT, 0L)
            )
        } ?: return@LaunchedEffect

        when (info.state) {
            androidx.work.WorkInfo.State.ENQUEUED,
            androidx.work.WorkInfo.State.BLOCKED,
            androidx.work.WorkInfo.State.RUNNING -> {
                modelBusy = true
                modelProgress = info.progress.getFloat(ModelDownloadWorker.KEY_PROGRESS, -1f)
                val downloaded = info.progress.getLong(
                    ModelDownloadWorker.KEY_DOWNLOADED_BYTES, 0L
                )
                val total = info.progress.getLong(
                    ModelDownloadWorker.KEY_TOTAL_BYTES, -1L
                )
                modelMessage = if (downloaded > 0L && total > 0L) {
                    "Загружено %.1f из %.1f МБ. Файл хранится только на устройстве.".format(
                        downloaded / (1024f * 1024f),
                        total / (1024f * 1024f)
                    )
                } else {
                    "Загрузка модели выполняется в фоне. Её можно отменить."
                }
            }
            androidx.work.WorkInfo.State.SUCCEEDED -> {
                modelBusy = false
                if (handledModelDownloadWorkId != info.id) {
                    handledModelDownloadWorkId = info.id
                    modelChecking = true
                    modelMessage = "Проверяем ONNX-модель и тестовый запуск…"
                    try {
                        val integrityVerified = withContext(Dispatchers.IO) {
                            RealEsrganModel.isInstalled(context)
                        }
                        check(integrityVerified) { "SHA-256 Real-ESRGAN не совпадает" }
                        modelAvailable = true
                        modelProgress = 1f
                        modelMessage = "Real-ESRGAN x4 загружена, SHA-256 проверен. ONNX runtime проверяется внутри фоновой задачи."
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        modelAvailable = false
                        modelMessage = "Модель скачана, но не прошла проверку: ${error.localizedMessage ?: error.javaClass.simpleName}"
                    } finally {
                        modelChecking = false
                    }
                }
            }
            androidx.work.WorkInfo.State.FAILED -> {
                modelBusy = false
                if (handledModelDownloadWorkId != info.id) {
                    handledModelDownloadWorkId = info.id
                    modelAvailable = false
                    modelMessage = "Ошибка загрузки модели: " +
                        (info.outputData.getString(ModelDownloadWorker.KEY_ERROR)
                            ?: "неизвестная ошибка")
                }
            }
            androidx.work.WorkInfo.State.CANCELLED -> {
                modelBusy = false
                if (handledModelDownloadWorkId != info.id) {
                    handledModelDownloadWorkId = info.id
                    modelMessage = "Загрузка отменена. Проверенная часть файла сохранена для продолжения."
                }
            }
        }
    }

    LaunchedEffect(busy, processingStartedAt, currentTileStartedAt) {
        if (busy) {
            while (true) {
                val now = System.currentTimeMillis()
                if (processingStartedAt > 0L) {
                    processingElapsedSeconds = ((now - processingStartedAt).coerceAtLeast(0L) / 1_000L)
                }
                if (currentTileStartedAt > 0L) {
                    currentTileElapsedSeconds = ((now - currentTileStartedAt).coerceAtLeast(0L) / 1_000L)
                }
                delay(1_000L)
            }
        }
    }

    LaunchedEffect(workInfos) {
        val info = workInfos.firstOrNull {
            it.state == androidx.work.WorkInfo.State.RUNNING ||
                it.state == androidx.work.WorkInfo.State.ENQUEUED ||
                it.state == androidx.work.WorkInfo.State.BLOCKED
        } ?: workInfos.maxByOrNull {
            maxOf(
                it.outputData.getLong(PhotoEnhancementWorker.KEY_REQUESTED_AT, 0L),
                it.progress.getLong(PhotoEnhancementWorker.KEY_REQUESTED_AT, 0L)
            )
        } ?: return@LaunchedEffect
        when (info.state) {
            androidx.work.WorkInfo.State.ENQUEUED,
            androidx.work.WorkInfo.State.BLOCKED,
            androidx.work.WorkInfo.State.RUNNING -> {
                busy = true
                progress = info.progress.getFloat(PhotoEnhancementWorker.KEY_PROGRESS, 0f)
                processingTilesCompleted = info.progress.getInt(PhotoEnhancementWorker.KEY_TILES_COMPLETED, 0)
                processingTilesTotal = info.progress.getInt(PhotoEnhancementWorker.KEY_TILES_TOTAL, 0)
                lastTileMillis = info.progress.getLong(PhotoEnhancementWorker.KEY_TILE_LAST_MS, 0L)
                averageTileMillis = info.progress.getLong(PhotoEnhancementWorker.KEY_TILE_AVERAGE_MS, 0L)
                currentTileNumber = info.progress.getInt(PhotoEnhancementWorker.KEY_CURRENT_TILE_NUMBER, 0)
                currentTileStartedAt = info.progress.getLong(PhotoEnhancementWorker.KEY_CURRENT_TILE_STARTED_AT, 0L)
                processingStartedAt = info.progress.getLong(PhotoEnhancementWorker.KEY_STARTED_AT, 0L)
                if (original == null) {
                    val activeInputPath = info.progress.getString(PhotoEnhancementWorker.KEY_INPUT_FILE)
                    val restored: Bitmap? = activeInputPath?.let { path ->
                        withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path) }
                    }
                    if (original == null && restored != null) original = restored
                }
                message = if (cancellationRequested) {
                    "Запрос отмены принят. Остановим обработку после текущего тайла…"
                } else {
                    "Обработка продолжается в фоне…"
                }
            }
            androidx.work.WorkInfo.State.SUCCEEDED -> {
                busy = false
                cancellationRequested = false
                progress = 1f
                if (handledTerminalWorkId != info.id) {
                    handledTerminalWorkId = info.id
                    val inputPath = info.outputData.getString(PhotoEnhancementWorker.KEY_INPUT_FILE)
                    if (original == null && inputPath != null) {
                        val restoredOriginal = withContext(Dispatchers.IO) {
                            BitmapFactory.decodeFile(inputPath)
                        }
                        if (restoredOriginal != null) original = restoredOriginal
                    }
                    val outputPath = info.outputData.getString(PhotoEnhancementWorker.KEY_OUTPUT_FILE)
                    val processed = outputPath?.let {
                        withContext(Dispatchers.IO) { BitmapFactory.decodeFile(it) }
                    }
                    if (processed != null) {
                        result = processed
                        performanceDetails = ProcessingSummaryFormatter.format(
                            info.outputData.getString(PhotoEnhancementWorker.KEY_PERFORMANCE_SUMMARY).orEmpty(),
                            info.outputData.getString(PhotoEnhancementWorker.KEY_EXECUTION_PROVIDER),
                            info.outputData.getString(PhotoEnhancementWorker.KEY_WORKLOAD_SUMMARY)
                        )
                        val usedAi = info.outputData.getBoolean(PhotoEnhancementWorker.KEY_USED_AI, false)
                        val usedInpainting = info.outputData.getBoolean(PhotoEnhancementWorker.KEY_USED_INPAINTING, false)
                        val modelWarning = info.outputData.getString(PhotoEnhancementWorker.KEY_MODEL_WARNING)
                        val outputScale = info.outputData.getFloat(PhotoEnhancementWorker.KEY_OUTPUT_SCALE, 1f)
                        val modelScale = info.outputData.getInt(PhotoEnhancementWorker.KEY_MODEL_SCALE, 1)
                        val outputWidth = info.outputData.getInt(PhotoEnhancementWorker.KEY_OUTPUT_WIDTH, 0)
                        val outputHeight = info.outputData.getInt(PhotoEnhancementWorker.KEY_OUTPUT_HEIGHT, 0)
                        val scaleLabel = "%.2f×".format(outputScale)
                        val dimensionsLabel = if (outputWidth > 0 && outputHeight > 0) " · ${outputWidth}×${outputHeight}" else ""
                        if (!modelWarning.isNullOrBlank()) {
                            // The model may have become unreadable after startup validation.
                            // Re-enable download so the user can repair it without restarting.
                            modelAvailable = false
                            modelMessage = "AI-модель повреждена или несовместима. Скачайте её заново."
                        }
                        message = when {
                            usedInpainting && usedAi && outputScale + 0.01f < modelScale ->
                                "Готово · LaMa восстановила маску · Real-ESRGAN обработал тайлы x$modelScale; итог $scaleLabel$dimensionsLabel"
                            usedInpainting && usedAi ->
                                "Готово · LaMa восстановила маску · Real-ESRGAN x$modelScale$dimensionsLabel"
                            usedInpainting ->
                                "Готово · LaMa восстановила выделенные участки$dimensionsLabel"
                            usedAi && outputScale + 0.01f < modelScale ->
                                "Готово · Real-ESRGAN обработал тайлы x$modelScale; итоговый масштаб $scaleLabel$dimensionsLabel"
                            usedAi ->
                                "Готово · Real-ESRGAN x$modelScale$dimensionsLabel"
                            !modelWarning.isNullOrBlank() ->
                                "Готово · локальные фильтры · масштаб $scaleLabel$dimensionsLabel. AI-модель не прошла проверку."
                            else ->
                                "Готово · локальная обработка · масштаб $scaleLabel$dimensionsLabel"
                        }
                    } else {
                        performanceDetails = ""
                        message = "Обработка завершена, но результат не удалось открыть."
                    }
                }
            }
            androidx.work.WorkInfo.State.FAILED -> {
                busy = false
                cancellationRequested = false
                if (handledTerminalWorkId != info.id) {
                    handledTerminalWorkId = info.id
                    performanceDetails = ProcessingSummaryFormatter.format(
                        info.outputData.getString(PhotoEnhancementWorker.KEY_PERFORMANCE_SUMMARY).orEmpty(),
                        info.outputData.getString(PhotoEnhancementWorker.KEY_EXECUTION_PROVIDER),
                        info.outputData.getString(PhotoEnhancementWorker.KEY_WORKLOAD_SUMMARY)
                    )
                    message = "Ошибка обработки: " +
                        (info.outputData.getString(PhotoEnhancementWorker.KEY_ERROR) ?: "неизвестная ошибка")
                }
            }
            androidx.work.WorkInfo.State.CANCELLED -> {
                busy = false
                cancellationRequested = false
                currentTileNumber = 0
                currentTileStartedAt = 0L
                message = "Обработка отменена. Исходная фотография сохранена."
            }
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) {
            loadingPhoto = false
            message = "Выбор фотографии отменён"
        } else {
            loadingPhoto = true
            message = "Открываем фотографию…"
            scope.launch {
                try {
                    val decoded = withContext(Dispatchers.IO) {
                        PhotoDecoder.decode(context.contentResolver, uri, context.cacheDir)
                    }
                    if (decoded == null) {
                        message = "Не удалось прочитать фото. Попробуйте выбрать JPEG или PNG."
                    } else {
                        original = decoded
                        result = null
                        brushStrokes = emptyList()
                        suggestionMask = null
                        detectionMessage = "Автопоиск предлагает возможные царапины; каждую подсказку нужно проверить вручную."
                        message = "Фото загружено — найдите вероятные царапины или отметьте повреждения кистью"
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    message = "Ошибка открытия фото: ${error.localizedMessage ?: error.javaClass.simpleName}"
                } finally {
                    loadingPhoto = false
                }
            }
        }
    }

    val backgroundColor = Color(0xFF090B0E)
    val cardColor = Color(0xFF12161D)
    val accent = Color(0xFF9C8CFF)

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = accent,
            background = backgroundColor,
            surface = cardColor,
            onSurface = Color.White
        )
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(backgroundColor)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("НейроФото", style = MaterialTheme.typography.headlineMedium, color = Color.White)
            Text("Улучшение фотографий · офлайн", color = Color(0xFF9AA3B2))

            Card(
                colors = CardDefaults.cardColors(containerColor = cardColor),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (original != null && result != null) {
                        BeforeAfterSlider(
                            original!!,
                            result!!,
                            Modifier.fillMaxWidth().height(270.dp)
                        )
                    } else if (original != null) {
                        DamageBrushEditor(
                            bitmap = original!!,
                            strokes = brushStrokes,
                            brushWidthFraction = brushWidth,
                            onStrokesChange = { brushStrokes = it },
                            suggestionMask = suggestionMask,
                            modifier = Modifier.fillMaxWidth().height(250.dp)
                        )
                    } else {
                        Box(
                            Modifier.fillMaxWidth().height(190.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Выберите фотографию для улучшения",
                                color = Color(0xFF9AA3B2)
                            )
                        }
                    }

                    if (original != null && result == null) {
                        Text("Реставрация старого фото", color = Color.White)
                        Text(
                            "Автопоиск — локальная эвристика, а не нейросеть. Красную маску проверьте и при необходимости дополните кистью.",
                            color = Color(0xFF9AA3B2),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                enabled = !busy && !detectingDamage,
                                onClick = {
                                    val photo = original ?: return@OutlinedButton
                                    detectingDamage = true
                                    detectionMessage = "Ищем вероятные линейные повреждения локально…"
                                    scope.launch {
                                        try {
                                            val detectionAndMask = withContext(Dispatchers.Default) {
                                                val detection = DamageCandidateDetector.detect(photo)
                                                val mask = if (detection.candidatePixels > 0) {
                                                    val pixels = IntArray(detection.mask.size) { index ->
                                                        if (detection.mask[index].toInt() != 0) android.graphics.Color.WHITE
                                                        else android.graphics.Color.TRANSPARENT
                                                    }
                                                    Bitmap.createBitmap(
                                                        detection.width,
                                                        detection.height,
                                                        Bitmap.Config.ARGB_8888
                                                    ).apply {
                                                        setPixels(pixels, 0, detection.width, 0, 0, detection.width, detection.height)
                                                    }
                                                } else null
                                                detection to mask
                                            }
                                            suggestionMask = detectionAndMask.second
                                            val detection = detectionAndMask.first
                                            detectionMessage = if (detection.candidatePixels == 0) {
                                                "Уверенных линейных кандидатов не найдено. Это не означает, что фото не повреждено — отметьте дефекты кистью."
                                            } else {
                                                "Подсказка: ${detection.candidatePixels} пикс. на маске (${"%.1f".format(detection.coverage * 100f)}%). Проверьте красную область и дополните её кистью."
                                            }
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (error: Exception) {
                                            suggestionMask = null
                                            detectionMessage = "Не удалось проанализировать фото: ${error.localizedMessage ?: error.javaClass.simpleName}"
                                        } finally {
                                            detectingDamage = false
                                        }
                                    }
                                }
                            ) {
                                Text(if (detectingDamage) "Анализ…" else "Найти повреждения")
                            }
                            OutlinedButton(
                                enabled = !busy && (brushStrokes.isNotEmpty() || suggestionMask != null),
                                onClick = {
                                    brushStrokes = emptyList()
                                    suggestionMask = null
                                    detectionMessage = "Выделение очищено. Можно выполнить новый поиск или отметить дефекты кистью."
                                }
                            ) { Text("Очистить маску") }
                        }
                        Text(detectionMessage, color = Color(0xFF9AA3B2), style = MaterialTheme.typography.bodySmall)
                        Text("Кисть для царапин и разрывов", color = Color.White)
                        Slider(
                            value = brushWidth,
                            onValueChange = { brushWidth = it },
                            valueRange = 0.006f..0.06f,
                            enabled = !busy
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                enabled = brushStrokes.isNotEmpty() && !busy,
                                onClick = { brushStrokes = brushStrokes.dropLast(1) }
                            ) { Text("Отменить мазок") }
                            OutlinedButton(
                                enabled = brushStrokes.isNotEmpty() && !busy,
                                onClick = { brushStrokes = emptyList() }
                            ) { Text("Очистить") }
                            Text(
                                if (brushStrokes.isEmpty()) "Не выделено" else "Мазков: ${brushStrokes.size}",
                                color = Color(0xFF9AA3B2),
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                    }

                    Button(
                        enabled = !busy && !modelBusy && !loadingPhoto && !detectingDamage,
                        onClick = {
                            message = "Выберите фотографию в галерее…"
                            picker.launch(
                                PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (loadingPhoto) "Загружаем фото…" else "Выбрать фотографию")
                    }


                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = cardColor),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Выберите улучшение",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Text(
                        "Важно: Real-ESRGAN увеличивает разрешение и восстанавливает часть деталей, но не заделывает разрывы, царапины и утраченные фрагменты старых снимков. Для этого нужна отдельная модель реставрации.",
                        color = Color(0xFFE0B77A),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        if (modelAvailable) {
                            "Все режимы используют Real-ESRGAN для увеличения, затем применяют выбранную настройку."
                        } else {
                            "Без модели доступны только локальные фильтры. Для нейросетевого увеличения скачайте Real-ESRGAN."
                        },
                        color = Color(0xFF9AA3B2),
                        style = MaterialTheme.typography.bodySmall
                    )
                    listOf(
                        Triple(
                            EnhancementMode.PORTRAIT,
                            "Естественная чёткость",
                            "Мягкое повышение резкости без искусственного размытия."
                        ),
                        Triple(
                            EnhancementMode.SUPER_SHARP_X2,
                            "Детализация",
                            "Нейросетевое увеличение x4 с более сильным акцентом на резкость."
                        ),
                        Triple(
                            EnhancementMode.COLOR,
                            "Яркие цвета",
                            "Более заметная насыщенность приглушённых цветов."
                        ),
                        Triple(
                            EnhancementMode.DENOISE,
                            "Убрать шум",
                            "Сначала AI-увеличение x4, затем подавление шума с сохранением границ."
                        ),
                        Triple(
                            EnhancementMode.DETAIL,
                            "Микродетали",
                            "AI-увеличение x4 с дополнительным подчёркиванием микродеталей."
                        ),
                        Triple(
                            EnhancementMode.QUALITY,
                            "Тон и контраст",
                            "AI-увеличение x4 с мягкой коррекцией тона и контраста."
                        )
                    ).forEach { (value, label, description) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(
                                    if (mode == value) Color(0xFF24243A) else cardColor,
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = mode == value,
                                onClick = {
                                    mode = value
                                    result = null
                                    if (original != null) {
                                        message = "Режим «$label» выбран. Нажмите «Улучшить фото»."
                                    }
                                },
                                enabled = !busy && !modelBusy
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(label, color = Color.White)
                                Text(
                                    description,
                                    color = Color(0xFF9AA3B2),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = cardColor),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text("AI-модель Real-ESRGAN x4", color = Color.White,
                        style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Загружается один раз (~64 МБ). После этого обработка работает локально.",
                        color = Color(0xFF9AA3B2),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        enabled = !busy && !modelChecking && (modelBusy || !modelAvailable),
                        onClick = {
                            if (modelBusy) {
                                WorkManager.getInstance(context).cancelUniqueWork(modelWorkName)
                                modelMessage = "Отменяем загрузку…"
                            } else {
                                modelBusy = true
                                modelProgress = -1f
                                modelMessage = "Ставим загрузку в очередь…"
                                WorkManager.getInstance(context).enqueueUniqueWork(
                                    modelWorkName,
                                    ExistingWorkPolicy.KEEP,
                                    ModelDownloadWorker.createRequest(
                                        ModelCatalog.REAL_ESRGAN_X4PLUS.id
                                    )
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            when {
                                modelChecking -> "Проверяем AI-модель…"
                                modelBusy -> "Отменить загрузку"
                                modelAvailable -> "AI-модель подключена"
                                else -> "Скачать AI-модель · ~64 МБ"
                            }
                        )
                    }
                    if (modelBusy) {
                        if (modelProgress in 0.001f..1f) {
                            LinearProgressIndicator(
                                progress = { modelProgress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                    Text(
                        modelMessage,
                        color = if (modelAvailable) Color(0xFFB7E2C2)
                        else Color(0xFF9AA3B2),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = cardColor),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("LaMa · восстановление повреждений", color = Color.White,
                        style = MaterialTheme.typography.titleMedium)
                    Text(
                        "LaMa пока находится в каталоге как кандидат. Загрузка отключена до проверки точного ONNX-файла на Android Runtime, памяти и скорости; фотографии не отправляются на сервер.",
                        color = Color(0xFF9AA3B2), style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        enabled = false,
                        onClick = {},
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (lamaAvailable) "LaMa установлена · проверка перед запуском"
                            else "Загрузка пока отключена")
                    }
                    if (lamaBusy) {
                        if (lamaProgress in 0.001f..1f) {
                            LinearProgressIndicator(progress = { lamaProgress }, modifier = Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                    Text(lamaMessage, color = if (lamaAvailable) Color(0xFFB7E2C2)
                        else Color(0xFF9AA3B2), style = MaterialTheme.typography.bodySmall)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    enabled = original != null && !busy && !modelBusy && !lamaBusy && !modelChecking && !detectingDamage && ((brushStrokes.isEmpty() && suggestionMask == null) || lamaAvailable),
                    onClick = {
                        val source = original ?: return@Button
                        val selectedMode = mode
                        busy = true
                        progress = 0f
                        result = null
                        performanceDetails = ""
                        message = "Готовим фоновую обработку…"
                        scope.launch {
                            var inputFile: File? = null
                            var maskFile: File? = null
                            try {
                                inputFile = withContext(Dispatchers.IO) {
                                    val directory = File(context.filesDir, "processing").apply { mkdirs() }
                                    File(directory, "input-" + UUID.randomUUID() + ".jpg").also { file ->
                                        FileOutputStream(file).use { stream ->
                                            check(source.compress(Bitmap.CompressFormat.JPEG, 98, stream)) {
                                                "Не удалось подготовить фотографию"
                                            }
                                            stream.fd.sync()
                                        }
                                    }
                                }
                                if (brushStrokes.isNotEmpty() || suggestionMask != null) {
                                    val createdMaskFile = File(
                                        File(context.filesDir, "processing"),
                                        "mask-" + UUID.randomUUID() + ".png"
                                    )
                                    maskFile = createdMaskFile
                                    withContext(Dispatchers.IO) {
                                        val mask = createDamageMask(
                                            bitmapWidth = source.width,
                                            bitmapHeight = source.height,
                                            strokes = brushStrokes,
                                            suggestionMask = suggestionMask
                                        )
                                        try {
                                            FileOutputStream(createdMaskFile).use { stream ->
                                                check(mask.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                                                    "Не удалось сохранить маску повреждений"
                                                }
                                                stream.fd.sync()
                                            }
                                        } finally {
                                            mask.recycle()
                                        }
                                    }
                                }
                                val request = OneTimeWorkRequestBuilder<PhotoEnhancementWorker>()
                                    .setInputData(
                                        workDataOf(
                                            PhotoEnhancementWorker.KEY_INPUT_FILE to inputFile.absolutePath,
                                            PhotoEnhancementWorker.KEY_MASK_FILE to (maskFile?.absolutePath ?: ""),
                                            PhotoEnhancementWorker.KEY_MODE to selectedMode.name,
                                            PhotoEnhancementWorker.KEY_REQUESTED_AT to System.currentTimeMillis()
                                        )
                                    )
                                    .addTag(PhotoEnhancementWorker.UNIQUE_WORK_NAME)
                                    .build()
                                val workManager = WorkManager.getInstance(context)
                                val enqueueOperation = workManager.enqueueUniqueWork(
                                    PhotoEnhancementWorker.UNIQUE_WORK_NAME,
                                    ExistingWorkPolicy.KEEP,
                                    request
                                )
                                // KEEP can ignore a newly submitted request when another
                                // job is active. Verify that this request was actually accepted
                                // so its temporary input file is not left orphaned.
                                val accepted = withContext(Dispatchers.IO) {
                                    enqueueOperation.result.get()
                                    workManager.getWorkInfosForUniqueWork(
                                        PhotoEnhancementWorker.UNIQUE_WORK_NAME
                                    ).get().any { it.id == request.id }
                                }
                                if (accepted) {
                                    message = "Обработка запущена. Можно свернуть приложение — задача продолжится в фоне."
                                } else {
                                    inputFile.delete()
                                    maskFile?.delete()
                                    busy = false
                                    message = "Другая фотография уже обрабатывается. Дождитесь её завершения."
                                }
                            } catch (cancelled: CancellationException) {
                                inputFile?.delete()
                                maskFile?.delete()
                                busy = false
                                throw cancelled
                            } catch (error: Exception) {
                                inputFile?.delete()
                                maskFile?.delete()
                                busy = false
                                message = "Не удалось запустить обработку: " + error.localizedMessage
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (busy) "Обработка…" else if (brushStrokes.isNotEmpty() || suggestionMask != null) "Восстановить и улучшить" else "Улучшить фото")
                }
                if (busy) {
                    OutlinedButton(
                        onClick = {
                            WorkManager.getInstance(context)
                                .cancelUniqueWork(PhotoEnhancementWorker.UNIQUE_WORK_NAME)
                            cancellationRequested = true
                            message = "Запрос отмены отправлен. Остановим обработку после текущего тайла…"
                        },
                        modifier = Modifier.weight(1f)
                    ,
                        enabled = !cancellationRequested
                    ) {
                        Text(if (cancellationRequested) "Отмена запрошена…" else "Отменить")
                    }
                }
            }

            if (busy) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth()
                )
                if (processingTilesTotal > 0) {
                    Text(
                        "Обработано тайлов: $processingTilesCompleted из $processingTilesTotal",
                        color = Color(0xFF9AA3B2),
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (lastTileMillis > 0L && averageTileMillis > 0L) {
                        Text(
                            "Последний тайл: ${lastTileMillis} мс · среднее: ${averageTileMillis} мс",
                            color = Color(0xFF9AA3B2),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                if (currentTileStartedAt > 0L && currentTileNumber > 0) {
                    val tileMinutes = currentTileElapsedSeconds / 60L
                    val tileSeconds = currentTileElapsedSeconds % 60L
                    Text(
                        "Текущий тайл $currentTileNumber: $tileMinutes мин $tileSeconds с",
                        color = Color(0xFF9AA3B2),
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (currentTileElapsedSeconds >= 180L) {
                        Text(
                            "Этот тайл обрабатывается уже больше 3 минут. " +
                                "Если прогресс не меняется, можно отменить обработку.",
                            color = Color(0xFFFFC56E),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                if (processingStartedAt > 0L) {
                    val elapsedMinutes = processingElapsedSeconds / 60L
                    val elapsedSeconds = processingElapsedSeconds % 60L
                    Text(
                        "Время обработки: ${elapsedMinutes} мин ${elapsedSeconds} с",
                        color = Color(0xFF9AA3B2),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            Text(message, color = Color(0xFF9AA3B2), style = MaterialTheme.typography.bodySmall)
            if (performanceDetails.isNotBlank()) {
                Text(
                    performanceDetails,
                    color = Color(0xFF697386),
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    enabled = result != null,
                    onClick = {
                        result?.let {
                            try {
                                val saved = PhotoStore.save(context, it)
                                message = if (saved != null) {
                                    "Сохранено в Pictures/NeuroFoto"
                                } else {
                                    "Не удалось сохранить фотографию"
                                }
                            } catch (error: Exception) {
                                message = "Ошибка сохранения: ${error.localizedMessage ?: "неизвестная ошибка"}"
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Сохранить")
                }
                OutlinedButton(
                    enabled = result != null,
                    onClick = {
                        result?.let {
                            try {
                                val file = PhotoStore.shareFile(context, it)
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "com.neurofotorf.fileprovider",
                                    file
                                )
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "image/jpeg"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(send, "Поделиться фото"))
                            } catch (error: Exception) {
                                message = "Не удалось подготовить фото: ${error.localizedMessage ?: "ошибка"}"
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Поделиться")
                }
            }

            Spacer(Modifier.height(4.dp))
            Text(
                "Без рекламы · Без аккаунта · Фото не отправляются на сервер",
                color = Color(0xFF697386),
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

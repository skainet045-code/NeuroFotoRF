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
import com.neurofotorf.image.OnDeviceFaceDetector
import com.neurofotorf.image.PhotoDecoder
import com.neurofotorf.image.PhotoEnhancementWorker
import com.neurofotorf.model.LaMaModel
import com.neurofotorf.model.DdColorModel
import com.neurofotorf.model.ModelCatalog
import com.neurofotorf.model.ModelDownloadWorker
import com.neurofotorf.model.RealEsrganModel
import com.neurofotorf.storage.PhotoStore
import com.neurofotorf.ui.BeforeAfterSlider
import com.neurofotorf.ui.BrushStroke
import com.neurofotorf.ui.DamageBrushEditor
import com.neurofotorf.ui.RepairBrushPreset
import com.neurofotorf.ui.createDamageMask
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.livedata.observeAsState
import kotlinx.coroutines.launch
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
    var busy by remember { mutableStateOf(false) }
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
    var mode by remember { mutableStateOf(EnhancementMode.PORTRAIT) }
    var brushStrokes by remember { mutableStateOf<List<BrushStroke>>(emptyList()) }
    var suggestionMask by remember { mutableStateOf<Bitmap?>(null) }
    var detectingDamage by remember { mutableStateOf(false) }
    var detectingFaces by remember { mutableStateOf(false) }
    var faceMessage by remember { mutableStateOf("Обнаружение лиц работает локально; восстановление лицевой текстуры пока не подключено.") }
    var detectionMessage by remember { mutableStateOf("Автопоиск предлагает возможные царапины; результат нужно проверить вручную.") }
    var brushPreset by remember { mutableStateOf(RepairBrushPreset.SCRATCHES) }
    var brushWidth by remember { mutableFloatStateOf(RepairBrushPreset.SCRATCHES.defaultWidthFraction) }
    var lamaAvailable by remember { mutableStateOf(false) }
    var lamaBusy by remember { mutableStateOf(false) }
    var lamaProgress by remember { mutableFloatStateOf(-1f) }
    var lamaMessage by remember { mutableStateOf("LaMa восстанавливает выделенные кистью участки. Модель загружается отдельно.") }
    var ddColorAvailable by remember { mutableStateOf(false) }
    var ddColorChecking by remember { mutableStateOf(true) }
    var ddColorBusy by remember { mutableStateOf(false) }
    var ddColorProgress by remember { mutableFloatStateOf(-1f) }
    var ddColorMessage by remember { mutableStateOf("DDColor добавляет предполагаемые цвета чёрно-белым фотографиям.") }
    var colorizePhoto by remember { mutableStateOf(false) }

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
        ddColorAvailable = withContext(Dispatchers.IO) { DdColorModel.isInstalled(context) }
        ddColorChecking = false
        ddColorMessage = if (ddColorAvailable) {
            "DDColor-Tiny установлена и прошла проверку SHA-256."
        } else {
            "Скачайте модель отдельно (~135 МБ), чтобы включить нейросетевую колоризацию."
        }
    }

    LaunchedEffect(context) {
        lamaAvailable = withContext(Dispatchers.IO) {
            LaMaModel.isInstalled(context)
        }
        lamaMessage = if (lamaAvailable) {
            "LaMa загружена и проверена по размеру. SHA-256 будет повторно проверен перед запуском."
        } else {
            "Скачайте LaMa (208 МБ) для восстановления царапин и заполнения утраченных областей."
        }
    }

    val ddColorWorkName = remember {
        ModelDownloadWorker.uniqueWorkName(ModelCatalog.DDCOLOR_TINY.id)
    }
    val ddColorDownloadInfos by WorkManager.getInstance(context)
        .getWorkInfosForUniqueWorkLiveData(ddColorWorkName)
        .observeAsState(emptyList())
    var handledDdColorDownloadWorkId by remember { mutableStateOf<UUID?>(null) }

    LaunchedEffect(ddColorDownloadInfos) {
        val info = ddColorDownloadInfos.firstOrNull {
            it.state == androidx.work.WorkInfo.State.RUNNING ||
                it.state == androidx.work.WorkInfo.State.ENQUEUED ||
                it.state == androidx.work.WorkInfo.State.BLOCKED
        } ?: ddColorDownloadInfos.maxByOrNull {
            maxOf(
                it.outputData.getLong(ModelDownloadWorker.KEY_REQUESTED_AT, 0L),
                it.progress.getLong(ModelDownloadWorker.KEY_REQUESTED_AT, 0L)
            )
        } ?: return@LaunchedEffect
        when (info.state) {
            androidx.work.WorkInfo.State.ENQUEUED,
            androidx.work.WorkInfo.State.BLOCKED,
            androidx.work.WorkInfo.State.RUNNING -> {
                ddColorBusy = true
                ddColorProgress = info.progress.getFloat(ModelDownloadWorker.KEY_PROGRESS, -1f)
                val downloaded = info.progress.getLong(ModelDownloadWorker.KEY_DOWNLOADED_BYTES, 0L)
                val total = info.progress.getLong(ModelDownloadWorker.KEY_TOTAL_BYTES, -1L)
                ddColorMessage = if (total > 0L) {
                    "Загружено %.1f из %.1f МБ".format(downloaded / 1048576f, total / 1048576f)
                } else {
                    "Загрузка DDColor-Tiny выполняется в фоне…"
                }
            }
            androidx.work.WorkInfo.State.SUCCEEDED -> {
                ddColorBusy = false
                if (handledDdColorDownloadWorkId != info.id) {
                    handledDdColorDownloadWorkId = info.id
                    ddColorChecking = true
                    ddColorAvailable = withContext(Dispatchers.IO) { DdColorModel.isInstalled(context) }
                    ddColorProgress = if (ddColorAvailable) 1f else -1f
                    ddColorMessage = if (ddColorAvailable) {
                        "DDColor-Tiny загружена. SHA-256 проверен; инференс запускается при обработке фото."
                    } else {
                        "Модель не прошла проверку SHA-256. Повторите загрузку."
                    }
                    ddColorChecking = false
                }
            }
            androidx.work.WorkInfo.State.FAILED -> {
                ddColorBusy = false
                if (handledDdColorDownloadWorkId != info.id) {
                    handledDdColorDownloadWorkId = info.id
                    ddColorAvailable = false
                    ddColorMessage = "Ошибка загрузки DDColor: " +
                        (info.outputData.getString(ModelDownloadWorker.KEY_ERROR) ?: "неизвестная ошибка")
                }
            }
            androidx.work.WorkInfo.State.CANCELLED -> {
                ddColorBusy = false
                if (handledDdColorDownloadWorkId != info.id) {
                    handledDdColorDownloadWorkId = info.id
                    ddColorMessage = "Загрузка DDColor отменена."
                }
            }
            else -> Unit
        }
    }

    val lamaWorkName = remember {
        ModelDownloadWorker.uniqueWorkName(ModelCatalog.LAMA_INPAINTING.id)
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
                if (original == null) {
                    val activeInputPath = info.progress.getString(PhotoEnhancementWorker.KEY_INPUT_FILE)
                    val restored: Bitmap? = activeInputPath?.let { path ->
                        withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path) }
                    }
                    if (original == null && restored != null) original = restored
                }
                message = "Обработка продолжается в фоне…"
            }
            androidx.work.WorkInfo.State.SUCCEEDED -> {
                busy = false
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
                        val usedAi = info.outputData.getBoolean(PhotoEnhancementWorker.KEY_USED_AI, false)
                        val usedInpainting = info.outputData.getBoolean(PhotoEnhancementWorker.KEY_USED_INPAINTING, false)
                        val usedColorization = info.outputData.getBoolean(PhotoEnhancementWorker.KEY_USED_COLORIZATION, false)
                        val modelWarning = info.outputData.getString(PhotoEnhancementWorker.KEY_MODEL_WARNING)
                        if (!modelWarning.isNullOrBlank()) {
                            // The model may have become unreadable after startup validation.
                            // Re-enable download so the user can repair it without restarting.
                            modelAvailable = false
                            modelMessage = "AI-модель повреждена или несовместима. Скачайте её заново."
                        }
                        message = when {
                            usedInpainting && usedColorization && usedAi -> "Готово · LaMa + DDColor · Real-ESRGAN x4"
                            usedInpainting && usedColorization -> "Готово · LaMa восстановила дефекты · DDColor добавила цвет"
                            usedColorization && usedAi -> "Готово · DDColor добавила цвет · Real-ESRGAN x4"
                            usedColorization -> "Готово · фотография колоризирована DDColor"
                            usedInpainting && usedAi -> "Готово · LaMa восстановила выделенные участки · Real-ESRGAN x4"
                            usedInpainting -> "Готово · LaMa восстановила выделенные участки"
                            usedAi -> "Готово · Real-ESRGAN x4 · обработка завершена в фоне"
                            !modelWarning.isNullOrBlank() -> "Готово · локальная обработка. AI-модель не прошла проверку — её можно скачать заново."
                            else -> "Готово · локальная обработка завершена в фоне"
                        }
                    } else {
                        message = "Обработка завершена, но результат не удалось открыть."
                    }
                }
            }
            androidx.work.WorkInfo.State.FAILED -> {
                busy = false
                if (handledTerminalWorkId != info.id) {
                    handledTerminalWorkId = info.id
                    message = "Ошибка обработки: " +
                        (info.outputData.getString(PhotoEnhancementWorker.KEY_ERROR) ?: "неизвестная ошибка")
                }
            }
            androidx.work.WorkInfo.State.CANCELLED -> {
                busy = false
                message = "Обработка отменена"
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
                        brushPreset = RepairBrushPreset.SCRATCHES
                        brushWidth = RepairBrushPreset.SCRATCHES.defaultWidthFraction
                        suggestionMask = null
                        detectionMessage = "Автопоиск предлагает возможные царапины; результат нужно проверить вручную."
                        message = "Фото загружено — найдите возможные повреждения автоматически или выделите их кистью"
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
                            "1. Найдите возможные царапины и проверьте красную подсказку. " +
                                "2. Для широких разрывов выберите «Утраченный фрагмент» и закрасьте всю повреждённую область. " +
                                "3. Запустите восстановление: LaMa заполнит только выделенные места, не применяя к остальному снимку контрастный фильтр.",
                            color = Color(0xFF9AA3B2),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = brushPreset == RepairBrushPreset.SCRATCHES,
                                onClick = {
                                    brushPreset = RepairBrushPreset.SCRATCHES
                                    brushWidth = brushPreset.defaultWidthFraction
                                },
                                enabled = !busy && !detectingDamage,
                                label = { Text("Царапины") }
                            )
                            FilterChip(
                                selected = brushPreset == RepairBrushPreset.MISSING_AREA,
                                onClick = {
                                    brushPreset = RepairBrushPreset.MISSING_AREA
                                    brushWidth = brushPreset.defaultWidthFraction
                                },
                                enabled = !busy && !detectingDamage,
                                label = { Text("Утраченный фрагмент") }
                            )
                        }
                        Text(
                            brushPreset.description,
                            color = Color(0xFF9AA3B2),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Slider(
                            value = brushWidth,
                            onValueChange = { brushWidth = it },
                            valueRange = brushPreset.minWidthFraction..brushPreset.maxWidthFraction,
                            enabled = !busy && !detectingDamage
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                enabled = original != null && !busy && !detectingDamage,
                                onClick = {
                                    val source = original ?: return@OutlinedButton
                                    detectingDamage = true
                                    detectionMessage = "Ищем локальные линейные повреждения…"
                                    scope.launch {
                                        try {
                                            val detection = withContext(Dispatchers.Default) {
                                                DamageCandidateDetector.detect(source)
                                            }
                                            val pixels = IntArray(detection.mask.size) { index ->
                                                if (detection.mask[index].toInt() != 0) 0xffffffff.toInt()
                                                else 0x00000000
                                            }
                                            val mask = Bitmap.createBitmap(
                                                detection.width, detection.height, Bitmap.Config.ARGB_8888
                                            )
                                            mask.setPixels(pixels, 0, detection.width, 0, 0, detection.width, detection.height)
                                            if (detection.candidatePixels == 0) {
                                                mask.recycle()
                                                suggestionMask = null
                                                detectionMessage = "Явных линейных повреждений не найдено. Можно выделить их кистью."
                                            } else {
                                                suggestionMask = mask
                                                detectionMessage = "Найдено кандидатов: ${detection.candidatePixels}. Красная область — только подсказка; проверьте и при необходимости дополните кистью."
                                            }
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (error: Exception) {
                                            detectionMessage = "Не удалось проанализировать фото: ${error.localizedMessage}"
                                        } finally {
                                            detectingDamage = false
                                        }
                                    }
                                }
                            ) { Text(if (detectingDamage) "Ищем…" else "Найти повреждения") }
                            OutlinedButton(
                                enabled = (brushStrokes.isNotEmpty() || suggestionMask != null) && !busy && !detectingDamage,
                                onClick = { brushStrokes = emptyList(); suggestionMask = null; detectionMessage = "Выделение очищено." }
                            ) { Text("Очистить") }
                            }
                            OutlinedButton(
                                enabled = original != null && !busy && !detectingDamage && !detectingFaces,
                                onClick = {
                                    val source = original ?: return@OutlinedButton
                                    detectingFaces = true
                                    faceMessage = "Ищем лица и ключевые точки…"
                                    scope.launch {
                                        try {
                                            val faces = withContext(Dispatchers.IO) { OnDeviceFaceDetector.detect(source) }
                                            val aligned = faces.count { it.hasFivePointAlignment }
                                            faceMessage = if (faces.isEmpty()) {
                                                "Лица не обнаружены. Маленькие или сильно повреждённые лица могут остаться незамеченными."
                                            } else {
                                                "Найдено лиц: ${faces.size}; полный набор из 5 ориентиров: $aligned. Это подготовка к выравниванию, не восстановление лица."
                                            }
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (error: Exception) {
                                            faceMessage = "Не удалось обнаружить лица: ${error.localizedMessage ?: error.javaClass.simpleName}"
                                        } finally {
                                            detectingFaces = false
                                        }
                                    }
                                }
                            ) { Text(if (detectingFaces) "Ищем лица…" else "Найти лица") }
                            Text(faceMessage, color = Color(0xFF9AA3B2), style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                OutlinedButton(
                                    enabled = brushStrokes.isNotEmpty() && !busy && !detectingDamage,
                                    onClick = { brushStrokes = brushStrokes.dropLast(1) }
                                ) { Text("Отменить мазок") }
                                Text(
                                    if (brushStrokes.isEmpty() && suggestionMask == null) "Не выделено"
                                    else "Мазков: ${brushStrokes.size}",
                                    color = Color(0xFF9AA3B2)
                                )
                            }
                        }
                        Text(detectionMessage, color = Color(0xFF9AA3B2),
                            style = MaterialTheme.typography.bodySmall)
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
                        "Важно: Real-ESRGAN увеличивает разрешение, но не заполняет повреждения. Для выделенных кистью царапин и утраченных областей используйте LaMa в редакторе выше.",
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
                    Text("DDColor-Tiny · AI-колоризация", color = Color.White,
                        style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Модель около 135 МБ. Работает локально после загрузки. Цвета являются правдоподобной реконструкцией, а не достоверной исторической записью.",
                        color = Color(0xFF9AA3B2), style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        enabled = !busy && !ddColorChecking && (ddColorBusy || !ddColorAvailable),
                        onClick = {
                            if (ddColorBusy) {
                                WorkManager.getInstance(context).cancelUniqueWork(ddColorWorkName)
                                ddColorMessage = "Отменяем загрузку DDColor…"
                            } else {
                                ddColorBusy = true
                                ddColorProgress = -1f
                                ddColorMessage = "Ставим загрузку DDColor в очередь…"
                                WorkManager.getInstance(context).enqueueUniqueWork(
                                    ddColorWorkName,
                                    ExistingWorkPolicy.KEEP,
                                    ModelDownloadWorker.createRequest(ModelCatalog.DDCOLOR_TINY.id)
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(when {
                            ddColorChecking -> "Проверяем DDColor…"
                            ddColorBusy -> "Отменить загрузку DDColor"
                            ddColorAvailable -> "DDColor загружена"
                            else -> "Скачать DDColor-Tiny · ~135 МБ"
                        })
                    }
                    if (ddColorBusy) {
                        if (ddColorProgress in 0.001f..1f) {
                            LinearProgressIndicator(progress = { ddColorProgress }, modifier = Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                    Text(ddColorMessage, color = if (ddColorAvailable) Color(0xFFB7E2C2)
                        else Color(0xFF9AA3B2), style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Колоризировать фото", color = Color.White)
                            Text("Сохраняем исходную яркость и восстанавливаем только цветовые каналы.",
                                color = Color(0xFF9AA3B2), style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = colorizePhoto,
                            onCheckedChange = { enabled ->
                                colorizePhoto = enabled
                                result = null
                                message = if (enabled) "Будет применена нейросетевая колоризация DDColor."
                                else "Колоризация отключена."
                            },
                            enabled = original != null && ddColorAvailable && !ddColorBusy && !busy
                        )
                    }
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
                        "Модель около 208 МБ. Работает полностью офлайн. Требует заметной оперативной памяти; скорость и совместимость зависят от телефона.",
                        color = Color(0xFF9AA3B2), style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        enabled = !busy && (lamaBusy || !lamaAvailable),
                        onClick = {
                            if (lamaBusy) {
                                WorkManager.getInstance(context).cancelUniqueWork(lamaWorkName)
                                lamaMessage = "Отменяем загрузку LaMa…"
                            } else {
                                lamaBusy = true
                                lamaProgress = -1f
                                WorkManager.getInstance(context).enqueueUniqueWork(
                                    lamaWorkName,
                                    ExistingWorkPolicy.KEEP,
                                    ModelDownloadWorker.createRequest(ModelCatalog.LAMA_INPAINTING.id)
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(when {
                            lamaBusy -> "Отменить загрузку LaMa"
                            lamaAvailable -> "LaMa загружена"
                            else -> "Скачать LaMa · 208 МБ"
                        })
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
                    enabled = original != null && !busy && !modelBusy && !lamaBusy && !ddColorBusy && !detectingDamage && !modelChecking && !ddColorChecking && (!colorizePhoto || ddColorAvailable) && (brushStrokes.isEmpty() && suggestionMask == null || lamaAvailable),
                    onClick = {
                        val source = original ?: return@Button
                        val selectedMode = mode
                        val selectedSuggestionMask = suggestionMask
                        busy = true
                        progress = 0f
                        result = null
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
                                if (brushStrokes.isNotEmpty() || selectedSuggestionMask != null) {
                                    val createdMaskFile = File(
                                        File(context.filesDir, "processing"),
                                        "mask-" + UUID.randomUUID() + ".png"
                                    )
                                    maskFile = createdMaskFile
                                    withContext(Dispatchers.IO) {
                                        val mask = createDamageMask(
                                            source.width, source.height, brushStrokes, selectedSuggestionMask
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
                                            PhotoEnhancementWorker.KEY_COLORIZE to colorizePhoto,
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
                            busy = false
                            message = "Отменяем обработку…"
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Отменить")
                    }
                }
            }

            if (busy) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(message, color = Color(0xFF9AA3B2), style = MaterialTheme.typography.bodySmall)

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

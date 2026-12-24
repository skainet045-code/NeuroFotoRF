package com.neurofotorf

import android.content.Intent
import android.graphics.Bitmap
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
import com.neurofotorf.image.OnnxTileInference
import com.neurofotorf.image.PhotoDecoder
import com.neurofotorf.image.TiledOnnxProcessor
import com.neurofotorf.model.ModelCatalog
import com.neurofotorf.model.ModelDownloader
import com.neurofotorf.model.RealEsrganModel
import com.neurofotorf.storage.PhotoStore
import com.neurofotorf.ui.BeforeAfterSlider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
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
    var processingJob by remember { mutableStateOf<Job?>(null) }
    var modelBusy by remember { mutableStateOf(false) }
    var modelProgress by remember { mutableFloatStateOf(0f) }
    var modelInference by remember { mutableStateOf<OnnxTileInference?>(null) }
    var modelMessage by remember {
        mutableStateOf("Необязательно: скачайте AI-модель для локального увеличения x4.")
    }
    var message by remember { mutableStateOf("Фото остаётся на устройстве") }
    var mode by remember { mutableStateOf(EnhancementMode.PORTRAIT) }

    LaunchedEffect(context) {
        if (ModelCatalog.file(context).isFile) {
            modelBusy = true
            modelMessage = "Найдена локальная модель, подключаем…"
            try {
                modelInference = withContext(Dispatchers.IO) {
                    RealEsrganModel.open(context)
                }
                modelMessage = "Real-ESRGAN x4 подключена и готова к работе."
            } catch (error: Exception) {
                modelMessage = "Не удалось открыть сохранённую модель: ${error.message}"
            } finally {
                modelBusy = false
            }
        }
    }

    DisposableEffect(modelInference) {
        onDispose { modelInference?.close() }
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
                        message = "Фото загружено — теперь нажмите «Улучшить фото»"
                    }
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
            Text("Улучшение и реставрация · офлайн", color = Color(0xFF9AA3B2))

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
                        androidx.compose.foundation.Image(
                            original!!.asImageBitmap(),
                            null,
                            Modifier.fillMaxWidth().height(250.dp),
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit
                        )
                    } else {
                        Box(
                            Modifier.fillMaxWidth().height(190.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Выберите снимок для реставрации",
                                color = Color(0xFF9AA3B2)
                            )
                        }
                    }

                    Button(
                        enabled = !busy && !modelBusy && !loadingPhoto,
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

                    TextButton(
                        enabled = !busy && !modelBusy,
                        onClick = {
                                                                                    original = demoBitmap()
                            result = null
                            message = "Демо-снимок загружен"
                        },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text("Открыть демо-пример")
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
                        enabled = !busy && !modelBusy && modelInference == null,
                        onClick = {
                            modelBusy = true
                            modelProgress = 0f
                            modelMessage = "Загружаем и проверяем файл модели…"
                            scope.launch {
                                try {
                                    ModelDownloader(context).download(
                                        ModelCatalog.DOWNLOAD_URL,
                                        ModelCatalog.FILE_NAME,
                                        ModelCatalog.SHA256
                                    ).collect { fraction ->
                                        modelProgress = fraction
                                    }
                                    val loaded = withContext(Dispatchers.IO) {
                                        RealEsrganModel.open(context)
                                    }
                                    modelInference = loaded
                                    modelMessage = "Real-ESRGAN x4 подключена и готова к работе."
                                } catch (error: Exception) {
                                    modelMessage = "Не удалось подключить модель: ${error.message}"
                                } finally {
                                    modelBusy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            when {
                                modelBusy -> "Подключаем модель…"
                                modelInference != null -> "AI-модель подключена"
                                else -> "Скачать AI-модель · ~64 МБ"
                            }
                        )
                    }
                    if (modelBusy && modelProgress > 0f) {
                        LinearProgressIndicator(
                            progress = { modelProgress },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Text(
                        modelMessage,
                        color = if (modelInference != null) Color(0xFFB7E2C2)
                        else Color(0xFF9AA3B2),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (modelInference == null) {
                Text(
                    "Режим улучшения",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                listOf(
                    EnhancementMode.PORTRAIT to "Чёткость и портрет",
                    EnhancementMode.SUPER_SHARP_X2 to "Супер-резкость ×2",
                    EnhancementMode.COLOR to "Оживление цвета"
                ).forEach { (value, label) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(cardColor, RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = mode == value,
                            onClick = { mode = value },
                            enabled = !busy && !modelBusy
                        )
                        Text(label, color = Color.White)
                    }
                }
            } else {
                Text(
                    "AI-режим: Real-ESRGAN x4",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    enabled = original != null && !busy && !modelBusy,
                    onClick = {
                        val source = original ?: return@Button
                        val selectedInference = modelInference
                        busy = true
                        progress = 0f
                                                result = null
                        processingJob = scope.launch {
                            try {
                                val processor = selectedInference?.let {
                                    // 128px input tiles keep peak activation memory lower on phones.
                                    TiledOnnxProcessor(inference = it, tileSize = 128, overlap = 8)
                                } ?: TiledOnnxProcessor()
                                val processed = processor.processToBitmap(source, mode) {
                                    progress = it
                                }
                                                                result = processed
                                message = if (selectedInference != null) {
                                    "Готово · Real-ESRGAN x4 обработал фото локально"
                                } else {
                                    "Готово · применён локальный фильтр (без AI-модели)"
                                }
                            } catch (cancelled: CancellationException) {
                                message = "Обработка отменена"
                            } catch (error: Exception) {
                                message = "Ошибка обработки: ${error.message}"
                            } finally {
                                processingJob = null
                                busy = false
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (busy) "Обработка…" else "Улучшить фото")
                }
                if (busy) {
                    OutlinedButton(
                        onClick = { processingJob?.cancel() },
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
                            PhotoStore.save(context, it)
                            message = "Сохранено в Pictures/NeuroFoto"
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

private fun demoBitmap(): Bitmap {
    // A recognizable landscape sample, rather than the old abstract placeholder.
    val width = 960
    val height = 720
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    paint.shader = android.graphics.LinearGradient(
        0f, 0f, 0f, height.toFloat(),
        0xFF75B9E8.toInt(), 0xFFE9D5B0.toInt(),
        android.graphics.Shader.TileMode.CLAMP
    )
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    paint.shader = null

    paint.color = 0xFFFFD477.toInt()
    canvas.drawCircle(740f, 150f, 76f, paint)

    val farMountain = android.graphics.Path().apply {
        moveTo(0f, 430f); lineTo(210f, 165f); lineTo(390f, 430f)
        lineTo(610f, 205f); lineTo(850f, 455f); lineTo(960f, 340f)
        lineTo(960f, 720f); lineTo(0f, 720f); close()
    }
    paint.color = 0xFF8299A0.toInt()
    canvas.drawPath(farMountain, paint)

    val nearMountain = android.graphics.Path().apply {
        moveTo(0f, 500f); lineTo(250f, 285f); lineTo(470f, 520f)
        lineTo(690f, 300f); lineTo(960f, 545f)
        lineTo(960f, 720f); lineTo(0f, 720f); close()
    }
    paint.color = 0xFF526F68.toInt()
    canvas.drawPath(nearMountain, paint)

    paint.color = 0xFF315D58.toInt()
    canvas.drawRect(0f, 535f, width.toFloat(), height.toFloat(), paint)
    paint.color = 0xFF5C9B9A.toInt()
    val lake = android.graphics.Path().apply {
        moveTo(290f, 545f); lineTo(700f, 545f); lineTo(900f, 720f)
        lineTo(90f, 720f); close()
    }
    canvas.drawPath(lake, paint)

    paint.color = 0xFFD8E8D8.toInt()
    paint.strokeWidth = 5f
    for (i in 0..5) {
        val y = 585f + i * 22f
        canvas.drawLine(350f - i * 35f, y, 620f + i * 38f, y, paint)
    }
    return bitmap
}

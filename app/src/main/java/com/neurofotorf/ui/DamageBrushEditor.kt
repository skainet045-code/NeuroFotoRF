package com.neurofotorf.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import android.graphics.Bitmap
import kotlin.math.min

enum class RepairBrushPreset(
    val minWidthFraction: Float,
    val maxWidthFraction: Float,
    val defaultWidthFraction: Float,
    val description: String
) {
    SCRATCHES(
        minWidthFraction = 0.006f,
        maxWidthFraction = 0.06f,
        defaultWidthFraction = 0.025f,
        description = "Тонкая кисть для царапин, трещин и узких разрывов."
    ),
    MISSING_AREA(
        minWidthFraction = 0.035f,
        maxWidthFraction = 0.22f,
        defaultWidthFraction = 0.12f,
        description = "Широкая кисть для закрашивания отсутствующих частей снимка."
    )
}

data class BrushStroke(val points: List<Offset>, val widthFraction: Float)

/** Fit-aligned editor; stroke points are normalized to the actual displayed photo, not its letterbox. */
@Composable
fun DamageBrushEditor(
    bitmap: Bitmap,
    strokes: List<BrushStroke>,
    brushWidthFraction: Float,
    onStrokesChange: (List<BrushStroke>) -> Unit,
    suggestionMask: Bitmap? = null,
    modifier: Modifier = Modifier
) {
    val currentStrokes = rememberUpdatedState(strokes)
    val currentOnStrokesChange = rememberUpdatedState(onStrokesChange)
    Box(modifier) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(bitmap.width, bitmap.height, brushWidthFraction) {
                fun imageRect(): Rect {
                    val scale = min(size.width / bitmap.width.toFloat(), size.height / bitmap.height.toFloat())
                    val width = bitmap.width * scale
                    val height = bitmap.height * scale
                    val left = (size.width - width) / 2f
                    val top = (size.height - height) / 2f
                    return Rect(left, top, left + width, top + height)
                }
                fun normalized(point: Offset): Offset? {
                    val rect = imageRect()
                    if (!rect.contains(point)) return null
                    return Offset(
                        ((point.x - rect.left) / rect.width).coerceIn(0f, 1f),
                        ((point.y - rect.top) / rect.height).coerceIn(0f, 1f)
                    )
                }
                detectDragGestures(
                    onDragStart = { point ->
                        normalized(point)?.let { start ->
                            currentOnStrokesChange.value(currentStrokes.value + BrushStroke(listOf(start), brushWidthFraction))
                        }
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val point = normalized(change.position) ?: return@detectDragGestures
                        val activeStrokes = currentStrokes.value
                        val last = activeStrokes.lastOrNull() ?: return@detectDragGestures
                        currentOnStrokesChange.value(activeStrokes.dropLast(1) + last.copy(points = last.points + point))
                    }
                )
            }
        ) {
            val scale = min(size.width / bitmap.width.toFloat(), size.height / bitmap.height.toFloat())
            val width = bitmap.width * scale
            val height = bitmap.height * scale
            val left = (size.width - width) / 2f
            val top = (size.height - height) / 2f
            drawImage(
                bitmap.asImageBitmap(),
                dstOffset = androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()),
                dstSize = IntSize(width.toInt(), height.toInt())
            )
            suggestionMask?.let { mask ->
                drawImage(
                    mask.asImageBitmap(),
                    dstOffset = androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()),
                    dstSize = IntSize(width.toInt(), height.toInt()),
                    colorFilter = ColorFilter.tint(Color(0xFFFF4D67), BlendMode.SrcIn),
                    alpha = 0.72f
                )
            }
            strokes.forEach { stroke ->
                if (stroke.points.isNotEmpty()) {
                    val path = Path().apply {
                        val first = stroke.points.first()
                        moveTo(left + first.x * width, top + first.y * height)
                        stroke.points.drop(1).forEach { point ->
                            lineTo(left + point.x * width, top + point.y * height)
                        }
                    }
                    val strokeWidth = stroke.widthFraction * min(width, height)
                    drawPath(path, Color(0xFFFF4D67), style = Stroke(width = strokeWidth))
                    stroke.points.forEach { point ->
                        drawCircle(Color(0xFFFF4D67), strokeWidth / 2f,
                            Offset(left + point.x * width, top + point.y * height))
                    }
                }
            }
        }
    }
}

/** Rasterizes normalized brush paths into an alpha mask matching the decoded photo. */
fun createDamageMask(bitmapWidth: Int, bitmapHeight: Int, strokes: List<BrushStroke>, suggestionMask: Bitmap? = null): Bitmap {
    require(bitmapWidth > 0 && bitmapHeight > 0)
    val mask = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(mask)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = android.graphics.Paint.Style.STROKE
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
    }
    suggestionMask?.let { suggested ->
        val destination = android.graphics.Rect(0, 0, bitmapWidth, bitmapHeight)
        canvas.drawBitmap(
            suggested,
            null,
            destination,
            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        )
    }
    strokes.forEach { stroke ->
        if (stroke.points.isNotEmpty()) {
            paint.strokeWidth = stroke.widthFraction * min(bitmapWidth, bitmapHeight)
            val path = android.graphics.Path().apply {
                val first = stroke.points.first()
                moveTo(first.x * bitmapWidth, first.y * bitmapHeight)
                stroke.points.drop(1).forEach { point -> lineTo(point.x * bitmapWidth, point.y * bitmapHeight) }
            }
            canvas.drawPath(path, paint)
            if (stroke.points.size == 1) {
                canvas.drawCircle(
                    stroke.points.first().x * bitmapWidth,
                    stroke.points.first().y * bitmapHeight,
                    paint.strokeWidth / 2f,
                    android.graphics.Paint(paint).apply { style = android.graphics.Paint.Style.FILL }
                )
            }
        }
    }
    return mask
}

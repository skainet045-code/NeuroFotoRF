package com.neurofotorf.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun BeforeAfterSlider(
    before: android.graphics.Bitmap,
    after: android.graphics.Bitmap,
    modifier: Modifier = Modifier
) {
    var fraction by remember { mutableFloatStateOf(.5f) }
    val haptic = LocalHapticFeedback.current

    Box(
        modifier
            .clipToBounds()
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    fraction = (change.position.x / size.width).coerceIn(0f, 1f)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
    ) {
        Image(
            after.asImageBitmap(),
            null,
            Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit
        )
        Canvas(Modifier.fillMaxSize()) {
            // Match Image(ContentScale.Fit): draw both bitmaps into the exact
            // same centered destination rectangle instead of stretching the
            // original across the whole preview.
            val scale = min(
                size.width / after.width.toFloat(),
                size.height / after.height.toFloat()
            )
            val imageWidth = after.width * scale
            val imageHeight = after.height * scale
            val left = (size.width - imageWidth) / 2f
            val top = (size.height - imageHeight) / 2f
            val right = left + imageWidth
            val bottom = top + imageHeight
            val destinationOffset = IntOffset(left.roundToInt(), top.roundToInt())
            val destinationSize = IntSize(imageWidth.roundToInt(), imageHeight.roundToInt())
            val x = left + imageWidth * fraction

            drawContext.canvas.save()
            drawContext.canvas.clipRect(left, top, x, bottom)
            drawImage(
                before.asImageBitmap(),
                dstOffset = destinationOffset,
                dstSize = destinationSize
            )
            drawContext.canvas.restore()

            drawLine(Color.White, Offset(x, top), Offset(x, bottom), 2.dp.toPx())
            drawCircle(Color.White, 12.dp.toPx(), Offset(x, (top + bottom) / 2f))
        }
        Text(
            "ДО",
            Modifier.align(androidx.compose.ui.Alignment.TopStart),
            color = Color.White
        )
        Text(
            "ПОСЛЕ",
            Modifier.align(androidx.compose.ui.Alignment.TopEnd),
            color = Color.White
        )
    }
}

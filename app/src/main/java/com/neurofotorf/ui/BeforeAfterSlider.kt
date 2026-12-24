package com.neurofotorf.ui
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
@Composable
fun BeforeAfterSlider(before:android.graphics.Bitmap,after:android.graphics.Bitmap,modifier:Modifier=Modifier) {
    var fraction by remember{mutableFloatStateOf(.5f)}; val haptic=LocalHapticFeedback.current
    Box(modifier.clipToBounds().pointerInput(Unit) {
        detectDragGestures { change,_-> fraction=(change.position.x/size.width).coerceIn(0f,1f); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }) {
        Image(after.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
        Canvas(Modifier.fillMaxSize()) {
            val x=size.width*fraction
            drawContext.canvas.save(); drawContext.canvas.clipRect(0f,0f,x,size.height)
            drawImage(before.asImageBitmap(), dstSize=IntSize(size.width.toInt(),size.height.toInt())); drawContext.canvas.restore()
            drawLine(Color.White,Offset(x,0f),Offset(x,size.height),2.dp.toPx())
            drawCircle(Color.White,12.dp.toPx(),Offset(x,size.height/2))
        }
        Text("ДО",Modifier.align(androidx.compose.ui.Alignment.TopStart),color=Color.White)
        Text("ПОСЛЕ",Modifier.align(androidx.compose.ui.Alignment.TopEnd),color=Color.White)
    }
}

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
import com.neurofotorf.image.TiledOnnxProcessor
import com.neurofotorf.image.PhotoDecoder
import com.neurofotorf.storage.PhotoStore
import com.neurofotorf.ui.BeforeAfterSlider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { NeuroFotoScreen() } }
}

@Composable
private fun NeuroFotoScreen() {
    val context= LocalContext.current
    val scope= rememberCoroutineScope()
    var original by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<Bitmap?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Фото остаётся на устройстве") }
    var mode by remember { mutableStateOf(EnhancementMode.PORTRAIT) }
    val picker= rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri:Uri? ->
        if(uri!=null) scope.launch {
            val decoded=withContext(Dispatchers.IO) { PhotoDecoder.decode(context.contentResolver,uri) }
            original?.recycle(); result?.recycle(); original=decoded; result=null
            message=if(decoded==null) "Не удалось открыть изображение" else "Фото готово к обработке"
        }
    }
    val bg=Color(0xFF090B0E); val card=Color(0xFF12161D); val accent=Color(0xFF9C8CFF)
    MaterialTheme(colorScheme=darkColorScheme(primary=accent,background=bg,surface=card,onSurface=Color.White)) {
        Column(Modifier.fillMaxSize().background(bg).statusBarsPadding().navigationBarsPadding().padding(18.dp), verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Text("НейроФото",style=MaterialTheme.typography.headlineMedium,color=Color.White)
            Text("Улучшение и реставрация · офлайн",color=Color(0xFF9AA3B2))
            Card(colors=CardDefaults.cardColors(containerColor=card),shape=RoundedCornerShape(22.dp),modifier=Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    if(original!=null && result!=null) {
                        BeforeAfterSlider(original!!,result!!,Modifier.fillMaxWidth().height(270.dp))
                    } else if(original!=null) {
                        androidx.compose.foundation.Image(original!!.asComposeImage(),null,Modifier.fillMaxWidth().height(250.dp),contentScale=androidx.compose.ui.layout.ContentScale.Fit)
                    } else {
                        Box(Modifier.fillMaxWidth().height(190.dp),contentAlignment=Alignment.Center) {
                            Text("Выберите снимок для реставрации",color=Color(0xFF9AA3B2))
                        }
                    }
                    Button(enabled=!busy,onClick={picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))},modifier=Modifier.fillMaxWidth()) { Text("Выбрать фотографию") }
                    TextButton(enabled=!busy,onClick={
                        original?.recycle(); result?.recycle()
                        original=demoBitmap(); result=null; message="Демо-снимок загружен"
                    },modifier=Modifier.align(Alignment.CenterHorizontally)) { Text("Открыть демо-пример") }
                }
            }
            Text("Режим улучшения",style=MaterialTheme.typography.titleMedium,color=Color.White)
            listOf(EnhancementMode.PORTRAIT to "Чёткость и портрет", EnhancementMode.SUPER_SHARP_X2 to "Супер-резкость ×2", EnhancementMode.COLOR to "Оживление цвета").forEach { (value,label) ->
                Row(Modifier.fillMaxWidth().background(card,RoundedCornerShape(14.dp)).padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
                    RadioButton(selected=mode==value,onClick={mode=value},enabled=!busy)
                    Text(label,color=Color.White)
                }
            }
            Button(enabled=original!=null&&!busy,onClick={
                val source=original ?: return@Button
                busy=true; progress=0f; result?.recycle(); result=null
                scope.launch {
                    try {
                        result=TiledOnnxProcessor().processToBitmap(source,mode) { progress=it }
                        message="Готово · обработка выполнена локально"
                    } catch(e:Exception) { message="Ошибка обработки: ${e.message}" }
                    finally { busy=false }
                }
            },modifier=Modifier.fillMaxWidth()) { Text(if(busy) "Обработка…" else "Улучшить фото") }
            if(busy) LinearProgressIndicator(progress={progress},modifier=Modifier.fillMaxWidth())
            Text(message,color=Color(0xFF9AA3B2),style=MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                OutlinedButton(enabled=result!=null,onClick={ result?.let { PhotoStore.save(context,it); message="Сохранено в Pictures/NeuroFoto" } },modifier=Modifier.weight(1f)) { Text("Сохранить") }
                OutlinedButton(enabled=result!=null,onClick={
                    result?.let {
                        val file=PhotoStore.shareFile(context,it)
                        val uri=FileProvider.getUriForFile(context,"com.neurofotorf.fileprovider",file)
                        val send=Intent(Intent.ACTION_SEND).apply { type="image/jpeg"; putExtra(Intent.EXTRA_STREAM,uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                        context.startActivity(Intent.createChooser(send,"Поделиться фото"))
                    }
                },modifier=Modifier.weight(1f)) { Text("Поделиться") }
            }
            Spacer(Modifier.weight(1f))
            Text("Без рекламы · Без аккаунта · Без отправки фотографий",color=Color(0xFF697386),style=MaterialTheme.typography.labelSmall)
        }
    }
}

private fun Bitmap.asComposeImage()=this.asImageBitmap()

private fun demoBitmap():Bitmap {
    val w=640; val h=480
    val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    val canvas=android.graphics.Canvas(bitmap)
    val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.shader=android.graphics.LinearGradient(0f,0f,w.toFloat(),h.toFloat(),0xFF5C667A.toInt(),0xFFB8A18A.toInt(),android.graphics.Shader.TileMode.CLAMP)
    canvas.drawRect(0f,0f,w.toFloat(),h.toFloat(),paint); paint.shader=null
    paint.color=0xFF283747.toInt(); canvas.drawCircle(320f,190f,110f,paint)
    paint.color=0xFFD8B18B.toInt(); canvas.drawCircle(320f,180f,68f,paint)
    paint.color=0xFF25232B.toInt(); canvas.drawOval(240f,245f,400f,455f,paint)
    paint.color=0x55FFFFFF; paint.strokeWidth=2f
    for(i in 0..24) canvas.drawLine(0f,i*20f,w.toFloat(),i*20f,paint)
    return bitmap
}

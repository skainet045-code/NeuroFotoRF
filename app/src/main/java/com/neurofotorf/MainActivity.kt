package com.neurofotorf

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { NeuroFotoApp() }
    }
}

@Composable
private fun NeuroFotoApp() {
    val colors = darkColorScheme(
        primary = Color(0xFF9B8CFF),
        background = Color(0xFF08090D),
        surface = Color(0xFF141620),
        onBackground = Color(0xFFF4F3FA),
        onSurface = Color(0xFFF4F3FA)
    )
    MaterialTheme(colorScheme = colors) {
        Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Text("NeuroFotoRF", style = MaterialTheme.typography.headlineMedium)
                Text("Улучшение фотографий прямо на устройстве", color = Color(0xFFAAAABD))
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(24.dp)).padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Выберите фотографию", style = MaterialTheme.typography.titleLarge)
                    Text("Изображения не отправляются в облако.", color = Color(0xFFAAAABD))
                    Button(onClick = { /* Photo Picker is added in the next milestone. */ }) {
                        Text("Выбрать фото")
                    }
                }
                Text("Режимы обработки", style = MaterialTheme.typography.titleMedium)
                listOf("Детализация", "Шумоподавление", "Улучшение качества").forEach { mode ->
                    Row(
                        modifier = Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(16.dp)).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) { Text(mode) }
                }
                Spacer(Modifier.weight(1f))
                Text("Локальная обработка · Без регистрации · Без рекламы", color = Color(0xFF77798A), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

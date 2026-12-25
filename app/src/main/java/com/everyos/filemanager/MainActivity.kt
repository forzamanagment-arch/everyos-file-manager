package com.everyos.filemanager

import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GlasmioTheme(isDark = true) { EveryOSHome() } }
    }
}

@Composable
private fun EveryOSHome() {
    var current by remember { mutableStateOf(Environment.getExternalStorageDirectory()) }
    var selected by remember { mutableStateOf<File?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val entries = remember(current, refresh) {
        current.listFiles()?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() }).orEmpty()
    }
    Surface(Modifier.fillMaxSize(), color = Color(0xFF09090B), contentColor = Color.White) {
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(18.dp))
            Text("EveryOS", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text("Универсальный файловый менеджер", color = Color(0xFF9A9AA2))
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth().background(Color(0xFF1C1C1E), RoundedCornerShape(22.dp)).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Текущая папка", color = Color(0xFF9A9AA2), style = MaterialTheme.typography.labelMedium)
                    Text(current.absolutePath, maxLines = 2, style = MaterialTheme.typography.bodyMedium)
                }
                Text("↻", Modifier.clickable { refresh++ }.padding(8.dp), color = Color(0xFF65B5FF))
            }
            Spacer(Modifier.height(12.dp))
            if (current.parentFile != null) {
                Text("‹  На уровень выше", Modifier.clickable {
                    current.parentFile?.let { current = it }; selected = null
                }.padding(vertical = 10.dp), color = Color(0xFF65B5FF))
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(entries, key = { it.absolutePath }) { file ->
                    Row(Modifier.fillMaxWidth().background(
                        if (selected == file) Color(0xFF26394B) else Color(0xFF1C1C1E),
                        RoundedCornerShape(18.dp)).clickable {
                        if (file.isDirectory) { current = file; selected = null } else selected = file
                    }.padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (file.isDirectory) "▰" else "▤", color = Color(0xFF70B8FF))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(file.name, fontWeight = FontWeight.Medium, maxLines = 1)
                            Text(if (file.isDirectory) "Папка" else readableSize(file.length()),
                                color = Color(0xFF96969E), style = MaterialTheme.typography.labelSmall)
                        }
                        if (!file.canRead()) Text("Нет доступа", color = Color(0xFFFF9B91),
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (entries.isEmpty()) item {
                    Text("Папка пуста или недоступна", color = Color(0xFF9A9AA2), modifier = Modifier.padding(18.dp))
                }
            }
            selected?.let { file ->
                Column(Modifier.fillMaxWidth().background(Color(0xFF222226), RoundedCornerShape(20.dp)).padding(16.dp)) {
                    Text(file.name, fontWeight = FontWeight.SemiBold)
                    Text(file.absolutePath, color = Color(0xFF9A9AA2), style = MaterialTheme.typography.bodySmall)
                    Text("Файл выбран. Просмотр содержимого добавляется следующим этапом.", color = Color(0xFF65B5FF))
                }
            }
        }
    }
}

private fun readableSize(size: Long): String = when {
    size < 1024 -> "$size Б"
    size < 1024 * 1024 -> "%.1f КБ".format(size / 1024.0)
    size < 1024L * 1024L * 1024L -> "%.1f МБ".format(size / (1024.0 * 1024.0))
    else -> "%.2f ГБ".format(size / (1024.0 * 1024.0 * 1024.0))
}

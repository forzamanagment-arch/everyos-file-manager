package com.everyos.filemanager

import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioEditableText
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBar
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBarStyle
import io.github.neoruaa.glasmio.ui.GlasmioTabItem
import io.github.neoruaa.glasmio.ui.GlasmioTextSelectionHost
import io.github.neoruaa.glasmio.ui.GlasmioTopBar
import io.github.neoruaa.glasmio.ui.GlasmioTopBarStyle
import java.io.File

private val DarkBackground = Color(0xFF000000)
private val DarkCard = Color(0xFF1C1C1E)
private val LightBackground = Color(0xFFF2F1F6)
private val LightCard = Color(0xFFFFFFFF)
private val Accent = Color(0xFF0A84FF)

private enum class Destination { Files, Recent, Settings }
private enum class CreateKind { File, Folder }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var dark by remember {
                mutableStateOf(getSharedPreferences("everyos", MODE_PRIVATE).getBoolean("dark", true))
            }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            GlasmioTheme(isDark = dark) {
                EveryOSApp(
                    dark = dark,
                    onThemeChange = {
                        dark = it
                        getSharedPreferences("everyos", MODE_PRIVATE).edit().putBoolean("dark", it).apply()
                    },
                )
            }
        }
    }
}

@Composable
private fun EveryOSApp(dark: Boolean, onThemeChange: (Boolean) -> Unit) {
    val background = if (dark) DarkBackground else LightBackground
    val card = if (dark) DarkCard else LightCard
    val primary = if (dark) Color.White else Color(0xFF17171A)
    val secondary = if (dark) Color(0xFF98989F) else Color(0xFF777780)

    var destination by remember { mutableStateOf(Destination.Files) }
    var currentDir by remember { mutableStateOf(Environment.getExternalStorageDirectory()) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var editorFile by remember { mutableStateOf<File?>(null) }
    var editorText by remember { mutableStateOf(TextFieldValue("")) }
    var createKind by remember { mutableStateOf<CreateKind?>(null) }
    var createName by remember { mutableStateOf(TextFieldValue("")) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val entries = remember(currentDir, refreshKey) {
        currentDir.listFiles()?.sortedWith(
            compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() },
        ).orEmpty()
    }

    fun openFile(file: File) {
        if (file.length() > 2L * 1024L * 1024L) {
            errorMessage = "Файл больше 2 МБ. Для него будет доступен отдельный HEX-просмотрщик."
            return
        }
        val textLike = file.extension.lowercase() in setOf(
            "txt", "log", "xml", "json", "csv", "ini", "cfg", "yaml", "yml", "properties", "md", "html", "css", "js", "kt", "java", "smali",
        )
        if (!textLike) {
            errorMessage = "Формат .${file.extension.ifBlank { "без расширения" }} пока открывается как информация о файле. Универсальный инспектор добавим отдельным модулем."
            return
        }
        try {
            editorText = TextFieldValue(file.readText(Charsets.UTF_8))
            editorFile = file
        } catch (e: Exception) {
            errorMessage = "Не удалось прочитать файл: ${e.message ?: "ошибка доступа"}"
        }
    }

    BackHandler(enabled = editorFile != null || currentDir.parentFile != null) {
        if (editorFile != null) editorFile = null
        else currentDir.parentFile?.let { currentDir = it }
    }

    GlasmioBackdropHost(
        sampledColor = background,
        modifier = Modifier.fillMaxSize(),
    ) { backdrop ->
        GlasmioTextSelectionHost(
            modifier = Modifier.fillMaxSize(),
            backdrop = backdrop,
        ) {
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                if (editorFile != null) {
                    EditorScreen(
                        file = editorFile!!,
                        value = editorText,
                        onValueChange = { editorText = it },
                        onBack = { editorFile = null },
                        onSave = {
                            try {
                                editorFile!!.writeText(editorText.text, Charsets.UTF_8)
                                editorFile = null
                                refreshKey++
                            } catch (e: Exception) {
                                errorMessage = "Не удалось сохранить: ${e.message ?: "ошибка доступа"}"
                            }
                        },
                        card = card,
                        primary = primary,
                        secondary = secondary,
                    )
                } else {
                    GlasmioTopBar(
                        title = when (destination) {
                            Destination.Files -> "EveryOS"
                            Destination.Recent -> "Недавние"
                            Destination.Settings -> "Настройки"
                        },
                        style = GlasmioTopBarStyle.Default,
                        actions = {
                            androidx.compose.foundation.layout.Box(
                                Modifier.size(44.dp).clickable { onThemeChange(!dark) },
                                contentAlignment = Alignment.Center,
                            ) {
                                SfIcon(
                                    systemName = if (dark) "sun.max" else "moon",
                                    contentDescription = "Сменить тему",
                                    tint = primary,
                                    size = 21.dp,
                                )
                            }
                        },
                    )

                    when (destination) {
                        Destination.Files -> FileBrowser(
                            currentDir = currentDir,
                            entries = entries,
                            card = card,
                            primary = primary,
                            secondary = secondary,
                            onOpenDirectory = { currentDir = it },
                            onOpenFile = ::openFile,
                            onUp = { currentDir.parentFile?.let { currentDir = it } },
                            onCreateFile = { createKind = CreateKind.File; createName = TextFieldValue("") },
                            onCreateFolder = { createKind = CreateKind.Folder; createName = TextFieldValue("") },
                            onRefresh = { refreshKey++ },
                        )
                        Destination.Recent -> SimpleInfoPage(
                            title = "Недавние файлы",
                            subtitle = "История открытых файлов появится после подключения базы недавних документов.",
                            card = card, primary = primary, secondary = secondary,
                        )
                        Destination.Settings -> SimpleInfoPage(
                            title = "Внешний вид",
                            subtitle = "Тема: ${if (dark) "Тёмная" else "Светлая"}. Нажми на значок солнца или луны в верхней панели, чтобы переключить её.",
                            card = card, primary = primary, secondary = secondary,
                        )
                    }

                    Spacer(Modifier.weight(1f, fill = false))
                    val navItems = listOf(
                        GlasmioTabItem(Destination.Files, "Файлы", SfSymbol.SquareStack),
                        GlasmioTabItem(Destination.Recent, "Недавние", SfSymbol.Clock),
                        GlasmioTabItem(Destination.Settings, "Настройки", SfSymbol.Settings),
                    )
                    val compactProgress = remember { mutableFloatStateOf(0f) }
                    Box(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        GlasmioNavigationBar(
                            items = navItems,
                            selectedKey = destination,
                            onSelected = { destination = it },
                            onExpand = {},
                            compactProgress = compactProgress,
                            compactSize = 44.dp,
                            style = GlasmioNavigationBarStyle.Portrait,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    createKind?.let { kind ->
        InputDialog(
            title = if (kind == CreateKind.File) "Новый файл" else "Новая папка",
            hint = if (kind == CreateKind.File) "Например, notes.txt" else "Название папки",
            value = createName,
            onValueChange = { createName = it },
            onDismiss = { createKind = null },
            onConfirm = {
                val name = createName.text.trim()
                if (name.isBlank() || name.contains("/") || name.contains("\\\\")) {
                    errorMessage = "Введи корректное имя."
                } else {
                    try {
                        val target = File(currentDir, name)
                        val created = if (kind == CreateKind.File) target.createNewFile() else target.mkdir()
                        if (!created) errorMessage = "Не удалось создать: объект уже существует или нет прав."
                        else refreshKey++
                        createKind = null
                    } catch (e: Exception) {
                        errorMessage = "Ошибка создания: ${e.message ?: "нет доступа"}"
                        createKind = null
                    }
                }
            },
            card = card,
            primary = primary,
            secondary = secondary,
        )
    }

    errorMessage?.let { message ->
        InputDialog(
            title = "EveryOS",
            hint = "",
            value = TextFieldValue(message),
            onValueChange = {},
            readOnly = true,
            confirmLabel = "Закрыть",
            onDismiss = { errorMessage = null },
            onConfirm = { errorMessage = null },
            card = card,
            primary = primary,
            secondary = secondary,
        )
    }
}

@Composable
private fun FileBrowser(
    currentDir: File,
    entries: List<File>,
    card: Color,
    primary: Color,
    secondary: Color,
    onOpenDirectory: (File) -> Unit,
    onOpenFile: (File) -> Unit,
    onUp: () -> Unit,
    onCreateFile: () -> Unit,
    onCreateFolder: () -> Unit,
    onRefresh: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp),
            shape = RoundedCornerShape(22.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Текущая папка", color = secondary, style = MaterialTheme.typography.labelMedium)
                    Text(currentDir.absolutePath, color = primary, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                }
                ActionIcon("arrow.clockwise", "Обновить", primary, onRefresh)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ActionPill("Создать файл", "doc.badge.plus", card, primary, onCreateFile, Modifier.weight(1f))
            ActionPill("Создать папку", "folder.badge.plus", card, primary, onCreateFolder, Modifier.weight(1f))
        }
        if (currentDir.parentFile != null) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp)
                    .clickable(onClick = onUp).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SfIcon(SfSymbol.ChevronBack, "Назад", tint = Accent, size = 17.dp)
                Text("На уровень выше", color = Accent, modifier = Modifier.padding(start = 8.dp))
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(7.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 18.dp),
        ) {
            items(entries, key = { it.absolutePath }) { file ->
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    onClick = { if (file.isDirectory) onOpenDirectory(file) else onOpenFile(file) },
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                    SfIcon(
                        systemName = if (file.isDirectory) "folder.fill" else "doc",
                        contentDescription = null,
                        tint = if (file.isDirectory) Accent else secondary,
                        size = 23.dp,
                    )
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(file.name, color = primary, fontWeight = FontWeight.Medium, maxLines = 1)
                        Text(
                            if (file.isDirectory) "Папка" else "${readableSize(file.length())} · ${file.extension.uppercase().ifBlank { "FILE" }}",
                            color = secondary,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    if (!file.canRead()) Text("Нет доступа", color = Color(0xFFFF6961), style = MaterialTheme.typography.labelSmall)
                    else SfIcon("chevron.right", null, tint = secondary, size = 13.dp)
                    }
                }
            }
            if (entries.isEmpty()) item {
                Text("Папка пуста или недоступна", color = secondary, modifier = Modifier.padding(18.dp))
            }
        }
    }
}

@Composable
private fun EditorScreen(
    file: File,
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit,
    card: Color,
    primary: Color,
    secondary: Color,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().height(54.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Отмена", Modifier.clickable(onClick = onBack).padding(8.dp), color = Accent)
            Spacer(Modifier.weight(1f))
            Text(file.name, color = primary, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Spacer(Modifier.weight(1f))
            Text("Сохранить", Modifier.clickable(onClick = onSave).padding(8.dp), color = Accent, fontWeight = FontWeight.SemiBold)
        }
        Text(file.absolutePath, color = secondary, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        Spacer(Modifier.height(10.dp))
        GlassSurface(
            modifier = Modifier.fillMaxSize().padding(bottom = 12.dp),
            shape = RoundedCornerShape(22.dp),
        ) {
            GlasmioEditableText(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxSize().padding(15.dp),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = primary),
                singleLine = false,
                maxLines = Int.MAX_VALUE,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        }
    }
}

@Composable
private fun InputDialog(
    title: String,
    hint: String,
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    card: Color,
    primary: Color,
    secondary: Color,
    readOnly: Boolean = false,
    confirmLabel: String = "Создать",
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GlassSurface(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            shape = RoundedCornerShape(26.dp),
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(title, color = primary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                if (hint.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    GlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        GlasmioEditableText(
                            value = value,
                            onValueChange = onValueChange,
                            readOnly = readOnly,
                            modifier = Modifier.fillMaxWidth().padding(13.dp),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = primary),
                            singleLine = true,
                        )
                    }
                    Text(hint, color = secondary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 7.dp))
                } else {
                    Text(value.text, color = secondary, modifier = Modifier.padding(top = 12.dp))
                }
                Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.End) {
                    Text("Отмена", Modifier.clickable(onClick = onDismiss).padding(10.dp), color = secondary)
                    Text(confirmLabel, Modifier.clickable(onClick = onConfirm).padding(10.dp), color = Accent, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ActionPill(
    label: String,
    icon: String,
    card: Color,
    primary: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassSurface(modifier = modifier.clickable(onClick = onClick), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            SfIcon(icon, null, tint = Accent, size = 17.dp)
            Text(label, color = primary, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 7.dp))
        }
    }
}

@Composable
private fun ActionIcon(icon: String, description: String, tint: Color, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        SfIcon(icon, description, tint = tint, size = 19.dp)
    }
}

@Composable
private fun SimpleInfoPage(title: String, subtitle: String, card: Color, primary: Color, secondary: Color) {
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        GlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text(title, color = primary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = secondary, modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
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

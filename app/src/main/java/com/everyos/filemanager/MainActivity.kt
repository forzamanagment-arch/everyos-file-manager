package com.everyos.filemanager

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.StatFs
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private val DarkBackground = Color(0xFF000000)
private val LightBackground = Color(0xFFF2F1F6)
private val Accent = Color(0xFF0A84FF)
private val Danger = Color(0xFFFF453A)

private enum class Destination { Files, Information, Settings }
private enum class CreateKind { File, Folder }
private enum class ViewMode { List, Grid }
private enum class SortMode { Name, Newest, Largest }

private val textExtensions = setOf("txt","log","xml","json","csv","tsv","ini","cfg","conf","yaml","yml","properties","md","html","htm","css","js","ts","kt","java","smali","gradle","kts","sh","py","toml","sql","strings","lua","bat","c","cpp","h")
private val imageExtensions = setOf("png","jpg","jpeg","webp","gif","bmp","heic","heif")
private val videoExtensions = setOf("mp4","mkv","webm","mov","3gp","avi")
private val audioExtensions = setOf("mp3","m4a","aac","ogg","wav","flac","opus")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var dark by remember { mutableStateOf(getSharedPreferences("everyos", MODE_PRIVATE).getBoolean("dark", true)) }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            GlasmioTheme(isDark = dark) {
                EveryOSApp(dark, onThemeChange = {
                    dark = it
                    getSharedPreferences("everyos", MODE_PRIVATE).edit().putBoolean("dark", it).apply()
                })
            }
        }
    }
}

@Composable
private fun EveryOSApp(dark: Boolean, onThemeChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    var permissionRefresh by remember { mutableIntStateOf(0) }
    val hasAllFilesAccess = remember(permissionRefresh) { Environment.isExternalStorageManager() }
    val background = if (dark) DarkBackground else LightBackground
    val primary = if (dark) Color.White else Color(0xFF17171A)
    val secondary = if (dark) Color(0xFF98989F) else Color(0xFF777780)
    val storageRoot = remember { Environment.getExternalStorageDirectory() }

    var destination by remember { mutableStateOf(Destination.Files) }
    var currentDir by remember { mutableStateOf(storageRoot) }
    val history = remember { mutableStateListOf<File>() }
    var refreshKey by remember { mutableIntStateOf(0) }
    var viewMode by remember { mutableStateOf(ViewMode.List) }
    var sortMode by remember { mutableStateOf(SortMode.Name) }
    var searchText by remember { mutableStateOf(TextFieldValue("")) }
    var openedFile by remember { mutableStateOf<File?>(null) }
    var openedText by remember { mutableStateOf(false) }
    var editorText by remember { mutableStateOf(TextFieldValue("")) }
    var createKind by remember { mutableStateOf<CreateKind?>(null) }
    var createName by remember { mutableStateOf(TextFieldValue("")) }
    var selectedFile by remember { mutableStateOf<File?>(null) }
    var renameFile by remember { mutableStateOf<File?>(null) }
    var renameText by remember { mutableStateOf(TextFieldValue("")) }
    var deleteFile by remember { mutableStateOf<File?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val recentFiles = remember { mutableStateListOf<File>() }

    fun navigateTo(folder: File) {
        if (!folder.isDirectory || !folder.canRead()) {
            errorMessage = "Эту папку нельзя открыть. Возможно, Android ограничил доступ."
            return
        }
        if (folder.absolutePath != currentDir.absolutePath) {
            history.add(currentDir)
            currentDir = folder
            searchText = TextFieldValue("")
            refreshKey++
        }
    }
    fun navigateUp() {
        val previous = history.removeLastOrNull()
        if (previous != null && previous.exists()) currentDir = previous
        else currentDir.parentFile?.let { currentDir = it }
        searchText = TextFieldValue("")
        refreshKey++
    }
    fun openFile(file: File) {
        if (!file.isFile || !file.canRead()) {
            errorMessage = "Файл недоступен для чтения."
            return
        }
        if (recentFiles.none { it.absolutePath == file.absolutePath }) recentFiles.add(0, file)
        while (recentFiles.size > 12) recentFiles.removeAt(recentFiles.lastIndex)
        val ext = file.extension.lowercase(Locale.ROOT)
        if (ext in textExtensions || (file.length() <= 2L * 1024L * 1024L && looksLikeText(file))) {
            if (file.length() > 4L * 1024L * 1024L) {
                errorMessage = "Текстовый файл больше 4 МБ. Для больших файлов будет отдельный потоковый просмотр."
                return
            }
            try {
                editorText = TextFieldValue(file.readText(Charsets.UTF_8))
                openedText = true
                openedFile = file
            } catch (e: Exception) {
                errorMessage = "Не удалось прочитать файл: ${e.message ?: "ошибка доступа"}"
            }
        } else {
            openedText = false
            openedFile = file
        }
    }

    val entries = remember(currentDir, refreshKey, searchText.text, sortMode) {
        val all = currentDir.listFiles()?.toList().orEmpty()
        val filtered = if (searchText.text.isBlank()) all else all.filter { it.name.contains(searchText.text, ignoreCase = true) }
        when (sortMode) {
            SortMode.Name -> filtered.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
            SortMode.Newest -> filtered.sortedByDescending { it.lastModified() }
            SortMode.Largest -> filtered.sortedByDescending { if (it.isFile) it.length() else 0L }
        }
    }

    BackHandler(enabled = openedFile != null || createKind != null || selectedFile != null || currentDir.absolutePath != storageRoot.absolutePath) {
        when {
            openedFile != null -> openedFile = null
            createKind != null -> createKind = null
            selectedFile != null -> selectedFile = null
            else -> navigateUp()
        }
    }

    GlasmioBackdropHost(sampledColor = background, modifier = Modifier.fillMaxSize()) { backdrop ->
        GlasmioTextSelectionHost(modifier = Modifier.fillMaxSize(), backdrop = backdrop) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                if (openedFile != null) {
                    FilePreviewScreen(
                        file = openedFile!!,
                        textMode = openedText,
                        textValue = editorText,
                        onTextChange = { editorText = it },
                        onBack = { openedFile = null },
                        onSave = {
                            try {
                                if (!openedFile!!.canWrite()) throw SecurityException("Нет разрешения на запись")
                                openedFile!!.writeText(editorText.text, Charsets.UTF_8)
                                refreshKey++
                                openedFile = null
                            } catch (e: Exception) {
                                errorMessage = "Не удалось сохранить: ${e.message ?: "ошибка доступа"}"
                            }
                        },
                        primary = primary,
                        secondary = secondary,
                    )
                } else {
                    GlasmioTopBar(
                        title = when (destination) {
                            Destination.Files -> "EveryOS"
                            Destination.Information -> "Информация"
                            Destination.Settings -> "Настройки"
                        },
                        style = GlasmioTopBarStyle.Default,
                        actions = {
                            GlassSurface(modifier = Modifier.size(42.dp), shape = RoundedCornerShape(50), onClick = { onThemeChange(!dark) }) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    SfIcon(if (dark) "sun.max" else "moon", "Сменить тему", tint = primary, size = 20.dp)
                                }
                            }
                        },
                    )
                    when (destination) {
                        Destination.Files -> FileBrowserScreen(
                            currentDir, storageRoot, entries, viewMode, sortMode, searchText, primary, secondary,
                            onSearchChange = { searchText = it },
                            onViewModeChange = { viewMode = it },
                            onSortChange = { sortMode = it },
                            onOpenDirectory = ::navigateTo,
                            onOpenFile = ::openFile,
                            onNavigateTo = ::navigateTo,
                            onCreateFile = { createKind = CreateKind.File; createName = TextFieldValue("") },
                            onCreateFolder = { createKind = CreateKind.Folder; createName = TextFieldValue("") },
                            onSelectFile = { selectedFile = it },
                            onRefresh = { refreshKey++ },
                        )
                        Destination.Information -> InformationScreen(storageRoot, recentFiles, primary, secondary, ::openFile, ::navigateTo)
                        Destination.Settings -> SettingsScreen(
                            dark = dark,
                            viewMode = viewMode,
                            primary = primary,
                            secondary = secondary,
                            hasAllFilesAccess = hasAllFilesAccess,
                            onThemeChange = onThemeChange,
                            onViewModeChange = { viewMode = it },
                            onRequestAccess = {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}")))
                                } catch (_: Exception) {
                                    context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                }
                            },
                            onRefreshAccess = { permissionRefresh++ },
                        )
                    }
                    Spacer(Modifier.weight(1f, fill = false))
                    val navItems = listOf(
                        GlasmioTabItem(Destination.Files, "Файлы", SfSymbol.SquareStack),
                        GlasmioTabItem(Destination.Information, "Информация", SfSymbol.InfoCircle),
                        GlasmioTabItem(Destination.Settings, "Настройки", SfSymbol.Settings),
                    )
                    val compactProgress = remember { mutableFloatStateOf(0f) }
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp), contentAlignment = Alignment.Center) {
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
            title = if (kind == CreateKind.File) "Создать файл" else "Создать папку",
            hint = if (kind == CreateKind.File) "Например, notes.txt" else "Название папки",
            value = createName,
            onValueChange = { createName = it },
            onDismiss = { createKind = null },
            onConfirm = {
                val name = createName.text.trim()
                val writable = currentDir.absolutePath.startsWith(storageRoot.absolutePath)
                if (!writable) {
                    errorMessage = "Системные папки доступны только для просмотра."
                    createKind = null
                } else if (name.isBlank() || name.contains("/") || name.contains("\\")) {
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
            primary = primary,
            secondary = secondary,
        )
    }

    selectedFile?.let { file ->
        FileActionsDialog(
            file, primary, secondary,
            onDismiss = { selectedFile = null },
            onInfo = { selectedFile = null; errorMessage = fileDetails(file) },
            onRename = { selectedFile = null; renameFile = file; renameText = TextFieldValue(file.name) },
            onDelete = { selectedFile = null; deleteFile = file },
        )
    }
    renameFile?.let { file ->
        InputDialog(
            "Переименовать", "Новое имя", renameText, { renameText = it },
            onDismiss = { renameFile = null },
            onConfirm = {
                val name = renameText.text.trim()
                if (!file.absolutePath.startsWith(storageRoot.absolutePath)) {
                    errorMessage = "Системные папки доступны только для просмотра."
                    renameFile = null
                } else if (name.isBlank() || name.contains("/") || name.contains("\\")) {
                    errorMessage = "Некорректное имя."
                } else {
                    val target = File(file.parentFile, name)
                    if (target.exists() || !file.renameTo(target)) errorMessage = "Не удалось переименовать файл."
                    else refreshKey++
                    renameFile = null
                }
            },
            primary, secondary,
        )
    }
    deleteFile?.let { file ->
        ConfirmDialog(
            "Удалить объект?", "${file.name}\nУдаление нельзя отменить.", primary, secondary,
            onDismiss = { deleteFile = null },
            onConfirm = {
                if (!file.absolutePath.startsWith(storageRoot.absolutePath)) errorMessage = "Системные папки доступны только для просмотра."
                else if (!file.delete()) errorMessage = "Не удалось удалить. Возможно, папка не пуста или нет разрешения."
                else refreshKey++
                deleteFile = null
            },
        )
    }
    errorMessage?.let { message ->
        ConfirmDialog(
            "EveryOS", message, primary, secondary,
            onDismiss = { errorMessage = null },
            onConfirm = { errorMessage = null },
            confirmLabel = "Закрыть",
            showCancel = false,
        )
    }
}

@Composable
private fun FileBrowserScreen(
    currentDir: File,
    storageRoot: File,
    entries: List<File>,
    viewMode: ViewMode,
    sortMode: SortMode,
    searchText: TextFieldValue,
    primary: Color,
    secondary: Color,
    onSearchChange: (TextFieldValue) -> Unit,
    onViewModeChange: (ViewMode) -> Unit,
    onSortChange: (SortMode) -> Unit,
    onOpenDirectory: (File) -> Unit,
    onOpenFile: (File) -> Unit,
    onNavigateTo: (File) -> Unit,
    onCreateFile: () -> Unit,
    onCreateFolder: () -> Unit,
    onSelectFile: (File) -> Unit,
    onRefresh: () -> Unit,
) {
    val quickLocations = remember(storageRoot) {
        listOf(
            "Загрузки" to Environment.DIRECTORY_DOWNLOADS,
            "Документы" to Environment.DIRECTORY_DOCUMENTS,
            "Изображения" to Environment.DIRECTORY_PICTURES,
            "DCIM" to Environment.DIRECTORY_DCIM,
            "Видео" to Environment.DIRECTORY_MOVIES,
            "Музыка" to Environment.DIRECTORY_MUSIC,
        ).mapNotNull { (label, folder) -> File(storageRoot, folder).takeIf { it.exists() && it.isDirectory }?.let { label to it } }
    }
    val pathParts = remember(currentDir) { generateSequence(currentDir) { it.parentFile }.toList().asReversed() }
    val writable = currentDir.absolutePath.startsWith(storageRoot.absolutePath)

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        GlassSurface(Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(18.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SfIcon("magnifyingglass", "Поиск", tint = secondary, size = 18.dp)
                GlasmioEditableText(
                    value = searchText,
                    onValueChange = onSearchChange,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = primary),
                    singleLine = true,
                )
                if (searchText.text.isNotEmpty()) SfIcon("xmark.circle.fill", "Очистить", tint = secondary, size = 19.dp, modifier = Modifier.clickable { onSearchChange(TextFieldValue("")) })
            }
        }

        LazyRow(Modifier.fillMaxWidth().padding(top = 9.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            items(quickLocations, key = { it.second.absolutePath }) { (label, folder) ->
                GlassSurface(shape = RoundedCornerShape(50), onClick = { onNavigateTo(folder) }) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        SfIcon("folder", null, tint = Accent, size = 15.dp)
                        Text(label, color = primary, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }

        GlassSurface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(17.dp)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SfIcon("internaldrive", "Хранилище", tint = Accent, size = 18.dp)
                    Text(
                        if (currentDir.absolutePath == storageRoot.absolutePath) "Внутренняя память" else currentDir.name.ifBlank { currentDir.absolutePath },
                        color = primary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 8.dp), maxLines = 1,
                    )
                    if (!writable) Text("Только чтение", color = secondary, style = MaterialTheme.typography.labelSmall)
                    GlassIconAction("arrow.clockwise", "Обновить", secondary, onRefresh, 34.dp)
                }
                LazyRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    items(pathParts, key = { it.absolutePath }) { part ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (part.absolutePath == storageRoot.absolutePath) "Память" else part.name.ifBlank { "/" },
                                color = if (part.absolutePath == currentDir.absolutePath) primary else Accent,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.clickable { onNavigateTo(part) }.padding(vertical = 3.dp),
                                maxLines = 1,
                            )
                            if (part != pathParts.last()) SfIcon("chevron.right", null, tint = secondary, size = 11.dp)
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 7.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassAction("Создать", "plus", primary, Modifier.weight(1f), onClick = onCreateFile)
            GlassAction("Папка", "folder.badge.plus", primary, Modifier.weight(1f), enabled = writable, onClick = onCreateFolder)
            GlassIconAction(if (viewMode == ViewMode.List) "square.grid.2x2" else "list.bullet", "Сменить вид", primary, onClick = {
                onViewModeChange(if (viewMode == ViewMode.List) ViewMode.Grid else ViewMode.List)
            })
            GlassIconAction("arrow.up.arrow.down", "Сортировка: ${sortLabel(sortMode)}", primary, onClick = {
                onSortChange(SortMode.entries[(sortMode.ordinal + 1) % SortMode.entries.size])
            })
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${entries.size} объектов", color = secondary, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.weight(1f))
            Text(sortLabel(sortMode), color = secondary, style = MaterialTheme.typography.labelSmall)
        }

        if (entries.isEmpty()) {
            GlassSurface(Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp, bottom = 12.dp), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    SfIcon(if (searchText.text.isEmpty()) "folder" else "magnifyingglass", null, tint = secondary, size = 38.dp)
                    Text(if (searchText.text.isEmpty()) "Папка пуста" else "Ничего не найдено", color = primary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
                    Text(if (searchText.text.isEmpty()) "Создай файл или папку кнопками выше." else "Попробуй изменить запрос.", color = secondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 5.dp))
                }
            }
        } else if (viewMode == ViewMode.List) {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp), contentPadding = PaddingValues(top = 3.dp, bottom = 14.dp)) {
                items(entries, key = { it.absolutePath }) { file ->
                    FileListItem(file, primary, secondary, { if (file.isDirectory) onOpenDirectory(file) else onOpenFile(file) }, { onSelectFile(file) })
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 104.dp),
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(top = 3.dp, bottom = 14.dp),
            ) {
                gridItems(entries, key = { it.absolutePath }) { file ->
                    FileGridItem(file, primary, secondary, { if (file.isDirectory) onOpenDirectory(file) else onOpenFile(file) }, { onSelectFile(file) })
                }
            }
        }
    }
}

@Composable
private fun FileListItem(file: File, primary: Color, secondary: Color, onOpen: () -> Unit, onMore: () -> Unit) {
    GlassSurface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(17.dp), onClick = onOpen) {
        Row(Modifier.fillMaxWidth().padding(start = 13.dp, end = 7.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            FileGlyph(file, 27.dp)
            Column(Modifier.weight(1f).padding(start = 11.dp)) {
                Text(file.name, color = primary, fontWeight = FontWeight.Medium, maxLines = 1)
                Text(
                    if (file.isDirectory) {
                        val count = file.list()?.size
                        if (count == null) "Папка · нет доступа" else "Папка · $count элементов"
                    } else "${readableSize(file.length())} · ${file.extension.uppercase().ifBlank { "ФАЙЛ" }}",
                    color = secondary, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                )
            }
            GlassIconAction("ellipsis", "Действия с ${file.name}", secondary, onMore, 38.dp)
        }
    }
}

@Composable
private fun FileGridItem(file: File, primary: Color, secondary: Color, onOpen: () -> Unit, onMore: () -> Unit) {
    GlassSurface(Modifier.fillMaxWidth().height(126.dp), shape = RoundedCornerShape(19.dp), onClick = onOpen) {
        Column(Modifier.fillMaxSize().padding(9.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            FileGlyph(file, 34.dp)
            Text(file.name, color = primary, style = MaterialTheme.typography.labelMedium, maxLines = 2, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (file.isDirectory) "Папка" else readableSize(file.length()), color = secondary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f), maxLines = 1)
                GlassIconAction("ellipsis", "Действия", secondary, onMore, 30.dp)
            }
        }
    }
}

@Composable
private fun FileGlyph(file: File, size: androidx.compose.ui.unit.Dp) {
    val ext = file.extension.lowercase(Locale.ROOT)
    val icon = when {
        file.isDirectory -> "folder.fill"
        ext in imageExtensions -> "photo"
        ext in videoExtensions -> "film"
        ext in audioExtensions -> "waveform"
        ext == "pdf" -> "doc.richtext"
        ext in textExtensions -> "doc.text"
        ext in setOf("zip","7z","rar","tar","gz","xz") -> "archivebox"
        ext in setOf("apk","aab","dex","odex","vdex","class","jar") -> "shippingbox"
        else -> "doc"
    }
    SfIcon(icon, null, tint = if (file.isDirectory) Accent else iconTint(ext), size = size)
}

@Composable
private fun FilePreviewScreen(
    file: File,
    textMode: Boolean,
    textValue: TextFieldValue,
    onTextChange: (TextFieldValue) -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit,
    primary: Color,
    secondary: Color,
) {
    val ext = file.extension.lowercase(Locale.ROOT)
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        GlassSurface(Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 9.dp), shape = RoundedCornerShape(18.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconAction("chevron.left", "Назад", Accent, onBack)
                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    Text(file.name, color = primary, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text("${readableSize(file.length())} · ${file.extension.uppercase().ifBlank { "FILE" }}", color = secondary, style = MaterialTheme.typography.labelSmall)
                }
                if (textMode && file.canWrite()) GlassAction("Сохранить", "checkmark", primary, onClick = onSave)
            }
        }
        if (textMode) {
            GlassSurface(Modifier.fillMaxSize().padding(bottom = 12.dp), shape = RoundedCornerShape(20.dp)) {
                GlasmioEditableText(
                    value = textValue,
                    onValueChange = onTextChange,
                    modifier = Modifier.fillMaxSize().padding(14.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = primary),
                    singleLine = false,
                    maxLines = Int.MAX_VALUE,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            }
        } else if (ext in imageExtensions) ImagePreview(file, primary, secondary)
        else if (ext == "pdf") PdfPreview(file, primary, secondary)
        else if (ext in videoExtensions || ext in audioExtensions) MediaInfoPreview(file, primary, secondary)
        else BinaryPreview(file, primary, secondary)
    }
}

@Composable
private fun ImagePreview(file: File, primary: Color, secondary: Color) {
    val bitmap by produceState<Bitmap?>(null, file) { value = withContext(Dispatchers.IO) { decodeImage(file) } }
    GlassSurface(Modifier.fillMaxSize().padding(bottom = 12.dp), shape = RoundedCornerShape(20.dp)) {
        if (bitmap != null) Image(bitmap!!.asImageBitmap(), file.name, Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit)
        else PreviewLoading("Не удалось загрузить изображение", primary, secondary)
    }
}

@Composable
private fun PdfPreview(file: File, primary: Color, secondary: Color) {
    val bitmap by produceState<Bitmap?>(null, file) { value = withContext(Dispatchers.IO) { renderFirstPdfPage(file) } }
    GlassSurface(Modifier.fillMaxSize().padding(bottom = 12.dp), shape = RoundedCornerShape(20.dp)) {
        if (bitmap != null) Image(bitmap!!.asImageBitmap(), "Первая страница ${file.name}", Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit)
        else PreviewLoading("Не удалось открыть PDF или документ пуст", primary, secondary)
    }
}

@Composable
private fun MediaInfoPreview(file: File, primary: Color, secondary: Color) {
    val video = file.extension.lowercase() in videoExtensions
    GlassSurface(Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SfIcon(if (video) "film" else "waveform", null, tint = Accent, size = 48.dp)
            Text(file.name, color = primary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 14.dp))
            Text(if (video) "Видеофайл" else "Аудиофайл", color = secondary, modifier = Modifier.padding(top = 5.dp))
            Text(readableSize(file.length()), color = secondary, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 5.dp))
            Text("Предпросмотр и воспроизведение будут добавлены отдельным медиамодулем. Файл не изменён.", color = secondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 16.dp))
        }
    }
}

@Composable
private fun BinaryPreview(file: File, primary: Color, secondary: Color) {
    val dump = remember(file) { createHexDump(file) }
    GlassSurface(Modifier.fillMaxSize().padding(bottom = 12.dp), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxSize().padding(14.dp)) {
            Text("Инспектор файла", color = primary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(file.absolutePath, color = secondary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
            Text("Первые 256 байт · HEX / ASCII", color = secondary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 12.dp))
            Text(dump, color = primary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp).verticalScroll(rememberScrollState()))
        }
    }
}

@Composable
private fun PreviewLoading(message: String, primary: Color, secondary: Color) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        SfIcon("photo", null, tint = secondary, size = 38.dp)
        Text(message, color = primary, modifier = Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun InformationScreen(
    storageRoot: File,
    recentFiles: List<File>,
    primary: Color,
    secondary: Color,
    onOpenFile: (File) -> Unit,
    onOpenFolder: (File) -> Unit,
) {
    val stats = remember(storageRoot) {
        runCatching {
            val stat = StatFs(storageRoot.absolutePath)
            Triple(stat.totalBytes, stat.availableBytes, stat.totalBytes - stat.availableBytes)
        }.getOrNull()
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        GlassSurface(Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SfIcon("internaldrive", null, tint = Accent, size = 24.dp)
                    Text("Внутренняя память", color = primary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp))
                }
                if (stats != null) {
                    Text("${readableSize(stats.third)} занято из ${readableSize(stats.first)}", color = secondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp))
                    val used = (stats.third.toFloat() / stats.first.coerceAtLeast(1L)).coerceIn(0f, 1f)
                    Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(9.dp).background(if (primary == Color.White) Color(0xFF333338) else Color(0xFFE2E2E8), RoundedCornerShape(50))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(used).background(Accent, RoundedCornerShape(50)))
                    }
                    Text("Свободно: ${readableSize(stats.second)}", color = secondary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 7.dp))
                } else Text("Информация о хранилище недоступна.", color = secondary)
            }
        }
        Text("Недавно открытые", color = primary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, top = 18.dp, bottom = 8.dp))
        if (recentFiles.isEmpty()) {
            GlassSurface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                Text("Здесь появятся файлы, которые ты открывал.", color = secondary, modifier = Modifier.padding(16.dp))
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.weight(1f)) {
                items(recentFiles.filter { it.exists() }, key = { it.absolutePath }) { file ->
                    FileListItem(file, primary, secondary, { if (file.isDirectory) onOpenFolder(file) else onOpenFile(file) }, { onOpenFolder(file.parentFile ?: storageRoot) })
                }
            }
        }
        GlassSurface(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(15.dp)) {
                Text("EveryOS File Manager", color = primary, fontWeight = FontWeight.SemiBold)
                Text("Файловый менеджер для Android · ранняя версия", color = secondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    dark: Boolean,
    viewMode: ViewMode,
    primary: Color,
    secondary: Color,
    hasAllFilesAccess: Boolean,
    onThemeChange: (Boolean) -> Unit,
    onViewModeChange: (ViewMode) -> Unit,
    onRequestAccess: () -> Unit,
    onRefreshAccess: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Text("Внешний вид", color = secondary, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 5.dp, top = 12.dp, bottom = 7.dp))
        GlassSurface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), onClick = { onThemeChange(!dark) }) {
            SettingRow(if (dark) "moon.fill" else "sun.max.fill", "Тёмная тема", if (dark) "Включена" else "Выключена", primary, secondary, if (dark) "Вкл." else "Выкл.")
        }
        GlassSurface(Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(18.dp), onClick = { onViewModeChange(if (viewMode == ViewMode.List) ViewMode.Grid else ViewMode.List) }) {
            SettingRow(if (viewMode == ViewMode.List) "list.bullet" else "square.grid.2x2", "Отображение файлов", "Можно переключать прямо на вкладке «Файлы»", primary, secondary, if (viewMode == ViewMode.List) "Список" else "Сетка")
        }
        Text("Доступ и безопасность", color = secondary, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 5.dp, top = 18.dp, bottom = 7.dp))
        GlassSurface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), onClick = onRequestAccess) {
            SettingRow(
                "folder.badge.gearshape",
                "Доступ ко всем файлам",
                if (hasAllFilesAccess) "Разрешение Android выдано" else "Нужно включить вручную в настройках Android",
                primary,
                secondary,
                if (hasAllFilesAccess) "Вкл." else "Настроить",
            )
        }
        GlassSurface(Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(18.dp), onClick = onRefreshAccess) {
            SettingRow("arrow.clockwise", "Проверить разрешение", "Обновить статус после возврата из настроек Android.", primary, secondary)
        }
        GlassSurface(Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(18.dp)) {
            SettingRow("lock.shield", "Системные папки", "Защищённые каталоги Android всё равно могут оставаться недоступны.", primary, secondary)
        }
        GlassSurface(Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(18.dp)) {
            SettingRow("key.horizontal", "Shizuku", "Будет запрашиваться только при операции, которой не хватает обычного доступа.", primary, secondary)
        }
        Text("Интерфейс использует Glasmio Liquid Glass: стеклянные поверхности, размытый верхний слой и безопасные системные отступы.", color = secondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
    }
}

@Composable
private fun SettingRow(icon: String, title: String, subtitle: String, primary: Color, secondary: Color, trailing: String? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        SfIcon(icon, null, tint = Accent, size = 22.dp)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, color = primary, fontWeight = FontWeight.Medium)
            Text(subtitle, color = secondary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 3.dp))
        }
        if (trailing != null) Text(trailing, color = secondary, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun GlassAction(
    label: String,
    icon: String,
    primary: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    GlassSurface(modifier = modifier.heightIn(min = 42.dp), shape = RoundedCornerShape(14.dp), enabled = enabled, onClick = onClick) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            SfIcon(icon, null, tint = if (enabled) Accent else Color.Gray, size = 16.dp)
            Text(label, color = if (enabled) primary else Color.Gray, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp), maxLines = 1)
        }
    }
}

@Composable
private fun GlassIconAction(
    icon: String,
    description: String,
    tint: Color,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 40.dp,
) {
    GlassSurface(Modifier.size(size), shape = RoundedCornerShape(50), onClick = onClick) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SfIcon(icon, description, tint = tint, size = (size.value * 0.48f).dp)
        }
    }
}

@Composable
private fun FileActionsDialog(
    file: File,
    primary: Color,
    secondary: Color,
    onDismiss: () -> Unit,
    onInfo: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GlassSurface(Modifier.fillMaxWidth().padding(horizontal = 24.dp), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text(file.name, color = primary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(file.absolutePath, color = secondary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                DialogAction("Информация", "info.circle", primary, onInfo)
                DialogAction("Переименовать", "pencil", primary, onRename, file.parentFile?.canWrite() == true)
                DialogAction("Удалить", "trash", Danger, onDelete, file.parentFile?.canWrite() == true)
                Text("Закрыть", color = secondary, modifier = Modifier.align(Alignment.End).clickable(onClick = onDismiss).padding(10.dp))
            }
        }
    }
}

@Composable
private fun DialogAction(label: String, icon: String, tint: Color, onClick: () -> Unit, enabled: Boolean = true) {
    GlassSurface(Modifier.fillMaxWidth().padding(top = 7.dp), shape = RoundedCornerShape(14.dp), enabled = enabled, onClick = onClick) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            SfIcon(icon, null, tint = if (enabled) tint else Color.Gray, size = 18.dp)
            Text(label, color = if (enabled) tint else Color.Gray, modifier = Modifier.padding(start = 10.dp))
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
    primary: Color,
    secondary: Color,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GlassSurface(Modifier.fillMaxWidth().padding(horizontal = 24.dp), shape = RoundedCornerShape(25.dp)) {
            Column(Modifier.padding(18.dp)) {
                Text(title, color = primary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                GlassSurface(Modifier.fillMaxWidth().padding(top = 14.dp), shape = RoundedCornerShape(14.dp)) {
                    GlasmioEditableText(value, onValueChange, modifier = Modifier.fillMaxWidth().padding(13.dp), textStyle = MaterialTheme.typography.bodyMedium.copy(color = primary), singleLine = true)
                }
                Text(hint, color = secondary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 7.dp))
                Row(Modifier.fillMaxWidth().padding(top = 15.dp), horizontalArrangement = Arrangement.End) {
                    Text("Отмена", Modifier.clickable(onClick = onDismiss).padding(10.dp), color = secondary)
                    Text("Готово", Modifier.clickable(onClick = onConfirm).padding(10.dp), color = Accent, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    primary: Color,
    secondary: Color,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    confirmLabel: String = "Подтвердить",
    showCancel: Boolean = true,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GlassSurface(Modifier.fillMaxWidth().padding(horizontal = 24.dp), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.padding(20.dp)) {
                Text(title, color = primary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(message, color = secondary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
                Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.End) {
                    if (showCancel) Text("Отмена", Modifier.clickable(onClick = onDismiss).padding(10.dp), color = secondary)
                    Text(confirmLabel, Modifier.clickable(onClick = onConfirm).padding(10.dp), color = Danger, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private fun sortLabel(mode: SortMode): String = when (mode) {
    SortMode.Name -> "По имени"
    SortMode.Newest -> "Сначала новые"
    SortMode.Largest -> "По размеру"
}

private fun iconTint(ext: String): Color = when {
    ext in imageExtensions -> Color(0xFF30B0C7)
    ext in videoExtensions -> Color(0xFFBF5AF2)
    ext in audioExtensions -> Color(0xFFFF9F0A)
    ext == "pdf" -> Color(0xFFFF453A)
    ext in textExtensions -> Color(0xFF64D2FF)
    ext in setOf("zip","7z","rar","tar","gz","xz") -> Color(0xFFFFD60A)
    else -> Color(0xFF8E8E93)
}

private fun looksLikeText(file: File): Boolean = runCatching {
    val bytes = file.inputStream().use { input -> val buffer = ByteArray(512); val count = input.read(buffer); if (count > 0) buffer.copyOf(count) else ByteArray(0) }
    bytes.isNotEmpty() && bytes.none { it == 0.toByte() } && bytes.count { (it.toInt() and 0xFF) < 9 || ((it.toInt() and 0xFF) in 14..31) } < bytes.size / 10
}.getOrDefault(false)

private fun decodeImage(file: File): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    while (bounds.outWidth / sample > 2200 || bounds.outHeight / sample > 2200) sample *= 2
    BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()

private fun renderFirstPdfPage(file: File): Bitmap? = runCatching {
    val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    try {
        val renderer = PdfRenderer(descriptor)
        try {
            if (renderer.pageCount == 0) null
            else {
                val page = renderer.openPage(0)
                try {
                    val scale = minOf(1f, 2200f / maxOf(page.width, page.height))
                    val bitmap = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                } finally { page.close() }
            }
        } finally { renderer.close() }
    } finally { descriptor.close() }
}.getOrNull()

private fun createHexDump(file: File): String = runCatching {
    val bytes = file.inputStream().use { input -> val buffer = ByteArray(256); val count = input.read(buffer); if (count > 0) buffer.copyOf(count) else ByteArray(0) }
    buildString {
        for (offset in bytes.indices step 16) {
            append("%08X  ".format(offset))
            for (i in 0 until 16) {
                if (offset + i < bytes.size) append("%02X ".format(bytes[offset + i].toInt() and 0xFF)) else append("   ")
            }
            append(" ")
            for (i in offset until minOf(offset + 16, bytes.size)) {
                val value = bytes[i].toInt() and 0xFF
                append(if (value in 32..126) value.toChar() else '.')
            }
            append('\n')
        }
        if (file.length() > bytes.size) append("\n… показаны первые ${bytes.size} байт из ${file.length()}")
    }
}.getOrElse { "Не удалось прочитать файл: ${it.message}" }

private fun fileDetails(file: File): String = buildString {
    appendLine(file.name)
    appendLine(file.absolutePath)
    appendLine(if (file.isDirectory) "Папка" else "Файл")
    if (file.isFile) appendLine("Размер: ${readableSize(file.length())}")
    appendLine("Изменён: ${java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(java.util.Date(file.lastModified()))}")
    append("Чтение: ${if (file.canRead()) "доступно" else "нет доступа"} · Запись: ${if (file.canWrite()) "доступна" else "нет доступа"}")
}

private fun readableSize(size: Long): String = when {
    size < 1024 -> "$size Б"
    size < 1024 * 1024 -> "%.1f КБ".format(size / 1024.0)
    size < 1024L * 1024L * 1024L -> "%.1f МБ".format(size / (1024.0 * 1024.0))
    else -> "%.2f ГБ".format(size / (1024.0 * 1024.0 * 1024.0))
}

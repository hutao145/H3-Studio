package com.h3.studio

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Phone
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal class LibrarySession {
    private val directories = mutableMapOf<String, LibraryIndex>()
    val contents = mutableStateMapOf<Library, LibraryContents>()

    fun directory(scope: String): LibraryIndex = directories.getOrPut(scope) { LibraryIndex(scope) }
}

internal val LocalLibrarySession = staticCompositionLocalOf { LibrarySession() }

internal class LibraryIndex(private val scope: String) {
    var choices by mutableStateOf<List<NamedChoice>?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private val lock = Mutex()

    // The source row and the directory can both be on screen during a sheet transition.
    suspend fun load(retry: Boolean = false) = lock.withLock {
        if (!retry && (choices != null || error != null)) return@withLock
        try {
            val projects = Store.api.get("/amiaomiao_h3/lvm/projects", "scope" to scope).cards("projects")
            val entries = projects.map { project ->
                val count = when (scope) {
                    "segments" -> "${project.optInt("segments")} 个片段"
                    "uploads" -> "${project.optInt("videos")} 个视频"
                    "audio" -> "${project.optInt("references")} 条音频"
                    else -> "${project.optInt("references")} 张图片"
                }
                NamedChoice(project.getString("name"), count)
            }
            val selected = Store.libraryProject(scope)
            if (entries.none { it.name == selected }) {
                val first = entries.firstOrNull()?.name.orEmpty()
                if (first != selected) Store.selectLibrary(scope, first)
            }
            if (choices != entries) choices = entries
            error = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "读取素材库失败"
        }
    }
}

@Composable
internal fun LibraryPicker(scope: String, onProjectsRead: () -> Unit = {}) {
    val directory = LocalLibrarySession.current.directory(scope)
    LaunchedEffect(directory) {
        directory.load()
        onProjectsRead()
        while (true) {
            delay(5_000)
            directory.load(retry = true)
            onProjectsRead()
        }
    }
    val selected = Store.libraryProject(scope)
    val current = remember(directory.choices, selected) { directory.choices?.find { it.name == selected } }
    val detail = when {
        directory.error != null -> "读取失败"
        current != null -> "${current.name} · ${current.summary}"
        selected.isNotBlank() -> selected
        directory.choices == null -> "读取中…"
        else -> if (scope == "segments") "暂无片段库" else "选择或新建"
    }
    ArrowPreference(
        title = if (scope == "segments") "片段库" else "素材库",
        endActions = {
            Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        },
        enabled = !Store.uploading,
        onClick = { Ui.open("library-picker:$scope") },
    )
}

@Composable
internal fun LibraryDirectory(scope: String, onDone: () -> Unit) {
    val directory = LocalLibrarySession.current.directory(scope)
    val jobs = rememberCoroutineScope()
    var creating by remember(directory) { mutableStateOf(false) }
    var createError by remember(directory) { mutableStateOf<String?>(null) }
    var choices by remember(Store.server, scope) { mutableStateOf<List<NamedChoice>>(emptyList()) }
    LaunchedEffect(directory.choices) { directory.choices?.let { choices = it } }
    LaunchedEffect(directory) {
        directory.load()
        while (true) {
            delay(5_000)
            directory.load(retry = true)
        }
    }
    fun choose(name: String) {
        Store.selectLibrary(scope, name)
        onDone()
    }
    NamePicker(
        choices = choices, selected = Store.libraryProject(scope),
        searchLabel = if (scope == "segments") "搜索片段库名称" else "搜索或输入新库名",
        emptyText = if (scope == "segments") "暂无片段库" else "暂无素材库",
        loading = directory.choices == null && directory.error == null,
        error = createError ?: directory.error,
        onRetry = if (directory.error != null) ({ jobs.launch { directory.load(retry = true) } }) else null,
        onChoose = ::choose,
        onCreate = if (scope == "segments" || directory.error != null) null else ({ name ->
            creating = true
            createError = null
            jobs.launch {
                try {
                    val result = Store.api.post("/amiaomiao_h3/lvm/project", JSONObject().put("scope", scope).put("project", name))
                    choose(result.getString("name"))
                    Store.libraryVersion++
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    createError = failure.message ?: "创建素材库失败"
                } finally {
                    creating = false
                }
            }
        }),
        creating = creating,
        deleteSummary = when (scope) {
            "image", "audio" -> "将删除电脑上的所选素材库及其素材列表，原文件会保留。删除后不可恢复。"
            else -> "将删除电脑上所选库托管的素材、列表及缓存，外部原文件会保留。删除后不可恢复。"
        },
        onDelete = { name -> Store.deleteLibraryProject(scope, name) },
    )
}

@Composable
internal fun DeviceSourceRows(phoneTitle: String, enabled: Boolean, onPhone: () -> Unit, onComputer: () -> Unit) {
    ArrowPreference(
        title = phoneTitle, enabled = enabled, onClick = onPhone,
        startAction = { PreferenceIcon(MiuixIcons.Symbol.Phone.toImageVector(), enabled) },
    )
    ArrowPreference(
        title = "电脑文件", enabled = enabled, onClick = onComputer,
        startAction = { PreferenceIcon(MiuixIcons.Symbol.Computer.toImageVector(), enabled) },
    )
}

@Composable
fun MediaSources(kind: String, onPhone: () -> Unit) {
    val scope = if (kind == "video") "uploads" else kind
    LibraryPicker(scope)
    val navigator = LocalNavigator.current
    val canImport = Store.libraryProject(scope).isNotBlank() && !Store.uploading
    DeviceSourceRows(
        phoneTitle = when (kind) { "image" -> "手机相册"; "audio" -> "手机音频"; else -> "手机视频" },
        enabled = canImport, onPhone = onPhone, onComputer = { navigator.open(ComputerFilesPage(kind)) },
    )
    ArrowPreference(title = "从素材库选用", onClick = { Ui.open("library:$kind") },
        startAction = { PreferenceIcon(MiuixIcons.Symbol.Folder.toImageVector()) })
    if (Store.uploading) Text("正在导入素材…", modifier = Modifier.fillMaxWidth().padding(12.dp))
}

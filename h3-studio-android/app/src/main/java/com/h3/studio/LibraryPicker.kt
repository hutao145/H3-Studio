package com.h3.studio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Phone
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun LibraryPicker(scope: String, allowCreate: Boolean = true, inlineCreate: Boolean = false, onProjectsRead: () -> Unit = {}) {
    var projects by remember(scope) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember(scope) { mutableStateOf(true) }
    var creating by remember(scope) { mutableStateOf(false) }
    var name by rememberSaveable(scope) { mutableStateOf("") }
    var newLibrary by rememberSaveable(scope) { mutableStateOf(false) }
    var error by remember(scope) { mutableStateOf<String?>(null) }
    var revision by remember { mutableStateOf(0) }
    val coroutineScope = rememberCoroutineScope()
    val selected = Store.libraryProject(scope)
    LaunchedEffect(scope, Store.server, Store.libraryVersion, revision) {
        loading = true
        error = null
        try {
            projects = Store.api.get("/amiaomiao_h3/lvm/projects", "scope" to scope).cards("projects")
            if (projects.none { it.getString("name") == Store.libraryProject(scope) }) {
                Store.selectLibrary(scope, projects.firstOrNull()?.getString("name").orEmpty())
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = failure.message }
        finally { loading = false }
        onProjectsRead()
    }
    val countKey = when (scope) { "segments" -> "segments"; "uploads" -> "videos"; else -> "references" }
    val names = remember(projects, countKey) { projects.map { "${it.getString("name")} · ${it.optInt(countKey)}" } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OverlayDropdownPreference(
            modifier = Modifier.weight(1f),
            items = names.ifEmpty { listOf(selected.ifBlank { if (loading) "读取中…" else "暂无素材库" }) },
            selectedIndex = projects.indexOfFirst { it.getString("name") == selected }.coerceAtLeast(0),
            title = if (scope == "segments") "片段库" else "素材库",
            enabled = projects.isNotEmpty() && !loading && !Store.uploading,
            onSelectedIndexChange = { index -> Store.selectLibrary(scope, projects[index].getString("name")) },
        )
        if (allowCreate && inlineCreate) IconButton(onClick = { newLibrary = !newLibrary }, enabled = !creating) {
            Icon(MiuixIcons.Symbol.Add.toImageVector(), contentDescription = "新建素材库")
        }
    }
    if (allowCreate) {
        if (!inlineCreate) TextButton(
            text = if (newLibrary) "取消新建" else "新建素材库",
            onClick = { newLibrary = !newLibrary },
            enabled = !creating,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        AnimatedVisibility(
            visible = newLibrary,
            enter = expandVertically(tween(UiTransitionMillis, easing = UiEasing)) + fadeIn(tween(UiFadeMillis)),
            exit = shrinkVertically(tween(UiTransitionMillis, easing = UiEasing)) + fadeOut(tween(UiFadeMillis)),
        ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextField(value = name, onValueChange = { name = it }, label = "新素材库名称", singleLine = true, modifier = Modifier.weight(1f))
        TextButton(text = if (creating) "创建中…" else "新建", enabled = name.isNotBlank() && !loading && !creating && !Store.uploading, onClick = {
            creating = true
            error = null
            coroutineScope.launch {
                try {
                    val created = Store.api.post("/amiaomiao_h3/lvm/project", JSONObject().put("scope", scope).put("project", name.trim()))
                    Store.selectLibrary(scope, created.getString("name"))
                    name = ""
                    newLibrary = false
                    Store.libraryVersion++
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) { error = failure.message }
                finally { creating = false }
            }
        })
        }
        }
    }
    error?.let {
        Text(it, color = MiuixTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp))
        TextButton(text = "重试", onClick = { revision++ })
    }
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

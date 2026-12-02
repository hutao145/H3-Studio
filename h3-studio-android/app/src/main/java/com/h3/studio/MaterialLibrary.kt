package com.h3.studio

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class Library(val source: String, val project: String)
private data class LibraryContents(val library: Library, val entries: List<JSONObject>)

@Composable
internal fun ReferenceLibrary(kind: String) {
    val project = Store.libraryProject(kind)
    var projectsRead by remember(kind, Store.server) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val added = remember(project, Store.libraryVersion) { mutableStateMapOf<Int, Boolean>() }
    LibraryGrid(Library(kind, project), columns = 3, projectsRead = projectsRead, header = {
        LibraryPicker(kind, inlineCreate = true) { projectsRead = true }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(text = "添加素材", onClick = { Ui.open("source:$kind") })
            TextButton(text = if (saving) "正在保存…" else "存入当前参考", enabled = project.isNotBlank() && !saving && !Store.uploading, onClick = {
                val entries = Store.form().cards(if (kind == "image") "images" else "audios").filter { !it.optBoolean("skip") }
                saving = true
                Store.launch {
                    try {
                        Store.appendLibrary(kind, project, entries)
                        Store.message = "已存入「$project」"
                    } finally { saving = false }
                }
            })
        }
    }) { index, ref, enabled ->
        val name = ref.optString("label").ifEmpty { ref.optString("filename") }
        val selected = enabled && added[index] == true
        val cover = remember(ref) { if (kind == "image") Store.api.thumb(ref) else null }
        Thumb(cover, if (selected) "已添加" else name, selected, enabled = enabled && !selected) {
            val card = ref.copy().put("name", name)
            if (kind == "image") Store.addImages(Store.mode, listOf(card)) else Store.addAudio(Store.mode, card)
            added[index] = true
        }
    }
}

@Composable
internal fun VideoLibrary() {
    val sources = listOf("segments", "uploads")
    val source = Store.videoLibrarySource
    val project = Store.libraryProject(source)
    var projectsRead by remember(source, Store.server) { mutableStateOf(false) }
    LibraryGrid(Library(source, project), columns = 2, projectsRead = projectsRead, header = {
        OverlayDropdownPreference(items = listOf("已裁切片段", "已导入视频"), selectedIndex = sources.indexOf(source), title = "来源",
            onSelectedIndexChange = { Store.videoLibrarySource = sources[it] })
        LibraryPicker(source, allowCreate = source == "uploads", inlineCreate = true) { projectsRead = true }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(text = "导入视频", onClick = { Ui.open("source:video") })
            TextButton(text = "刷新", onClick = { Store.libraryVersion++ })
        }
    }) { _, record, enabled ->
        val cover = record.optString("cover_url").ifEmpty { record.optString("thumbnail_url") }
        val name = record.optString("original_name").ifEmpty { record.optString("label") }
            .ifEmpty { record.optString("tag") }.ifEmpty { "视频 ${record.optInt("segment_id")}" }
        Thumb(cover.takeIf { it.isNotEmpty() }?.let { Store.api.absolute(it) }, name, enabled = enabled) {
            if (record.optBoolean("missing_file")) { Store.message = "原视频已不在电脑上，请重新导入"; return@Thumb }
            Store.addVideo(Store.mode, Store.videoCard(record, project, source))
            Store.message = "已选用视频"
            Ui.close()
        }
    }
}

@Composable
private fun LibraryGrid(
    target: Library,
    columns: Int,
    projectsRead: Boolean,
    header: @Composable () -> Unit,
    tile: @Composable (Int, JSONObject, Boolean) -> Unit,
) {
    val version = Store.libraryVersion
    val server = Store.server
    val cache = remember(server, version) { mutableStateMapOf<Library, LibraryContents>() }
    var previous by remember(server) { mutableStateOf<LibraryContents?>(null) }
    var failure by remember(target, version) { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val grid = rememberLazyGridState()
    LaunchedEffect(server, target, version, retry) {
        if (target.project.isBlank()) return@LaunchedEffect
        failure = null
        try {
            val contents = cache[target] ?: LibraryContents(target, loadLibrary(target)).also { cache[target] = it }
            if (previous?.library != target) grid.requestScrollToItem(0)
            previous = contents
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (e: Exception) { failure = e.message ?: "读取素材库失败" }
    }
    val current = cache[target]
    val pending = current == null && failure == null && (target.project.isNotBlank() || !projectsRead)
    val shown = current ?: previous.takeIf { pending }
    val opacity = animateFloatAsState(if (pending) 0.72f else 1f, tween(140), label = "library-content")
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val headerLimit = maxHeight * 0.65f
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().heightIn(max = headerLimit).verticalScroll(rememberScrollState())) { header() }
            Box(Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp)) {
                when {
                    failure != null -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(failure.orEmpty(), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        TextButton(text = "重试", onClick = { retry++ })
                    }
                    shown != null && shown.entries.isNotEmpty() -> LazyVerticalGrid(
                        columns = GridCells.Fixed(columns), state = grid,
                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = opacity.value },
                        contentPadding = PaddingValues(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(shown.entries, key = { index, _ -> "${shown.library.source}/${shown.library.project}/$index" }) { index, item ->
                            tile(index, item, current != null)
                        }
                    }
                    pending -> InfiniteProgressIndicator(modifier = Modifier.align(Alignment.Center).size(24.dp))
                    else -> Text("这个素材库还没有素材", modifier = Modifier.align(Alignment.Center), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
            }
        }
    }
}

private suspend fun loadLibrary(library: Library): List<JSONObject> {
    val (source, project) = library
    return when (source) {
        "segments", "uploads" -> Store.api.get("/amiaomiao_h3/lvm/$source", "project" to project)
            .cards(if (source == "uploads") "videos" else "segments")
        else -> Store.api.get("/amiaomiao_h3/lvm/ref_presets", "kind" to source, "project" to project).cards("references")
    }
}

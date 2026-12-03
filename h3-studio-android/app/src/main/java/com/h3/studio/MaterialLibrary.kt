package com.h3.studio

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import java.io.Serializable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class Library(val source: String, val project: String) : Serializable
internal data class LibraryContents(val library: Library, val entries: List<JSONObject>)

private class LibraryItem(val record: JSONObject, source: String) {
    val identity = if (source == "segments" || source == "uploads") record.get("segment_id").toString()
        else listOf(record.optString("type", "input"), record.optString("subfolder"), record.optString("filename")).joinToString("/")
    private val names = when (source) {
        "segments", "uploads" -> listOf(record.optString("original_name"), record.optString("label"), record.optString("tag"))
            .filter { it.isNotEmpty() }.ifEmpty { listOf("视频 ${record.optInt("segment_id")}") }
        else -> listOf(record.optString("label"), record.optString("filename")).filter { it.isNotEmpty() }
    }
    val name = names.firstOrNull().orEmpty()
    fun matches(keyword: String) = names.any { it.contains(keyword, ignoreCase = true) }
}

@Composable
internal fun ReferenceLibrary(kind: String) {
    val project = Store.libraryProject(kind)
    var projectsRead by remember(kind, Store.server) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val hasCurrentReferences = Store.form().cards(if (kind == "image") "images" else "audios").any { !it.optBoolean("skip") }
    var added by key(Store.server, Store.mode, kind, project) {
        rememberSaveable { mutableStateOf(arrayOf<String>()) }
    }
    LibraryGrid(Library(kind, project), columns = 3, projectsRead = projectsRead, header = {
        LibraryPicker(kind) { projectsRead = true }
    }, actions = {
        TextButton(text = "添加素材", onClick = { Ui.open("source:$kind") })
        TextButton(text = if (saving) "正在保存…" else "将当前参考存入此库", modifier = Modifier.weight(1f),
            enabled = project.isNotBlank() && hasCurrentReferences && !saving && !Store.uploading, onClick = {
            val target = Store.mode
            saving = true
            Store.launch {
                try {
                    val saved = Store.saveReferencesToLibrary(target, kind, project)
                    added += saved.map { LibraryItem(it, kind).identity }
                    Store.message = "当前参考已存入「$project」"
                } finally { saving = false }
            }
        })
    }) { item, enabled, selection ->
        val addedAlready = item.identity in added
        val cover = remember(item.record) { if (kind == "image") Store.api.thumb(item.record) else null }
        LibraryTile(item, cover, if (addedAlready) "已添加" else item.name, enabled, selection, addedAlready) {
            if (!addedAlready) {
                val card = item.record.copy().put("name", item.name)
                if (kind == "image") Store.addImages(Store.mode, listOf(card)) else Store.addAudio(Store.mode, card)
                added += item.identity
            }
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
        H3DropdownPreference(items = listOf("已裁切片段", "已导入视频"), selectedIndex = sources.indexOf(source), title = "来源",
            onSelectedIndexChange = { Store.videoLibrarySource = sources[it] })
        LibraryPicker(source) { projectsRead = true }
    }, actions = {
        TextButton(text = "导入视频", onClick = { Ui.open("source:video") })
        TextButton(text = "刷新", onClick = { Store.libraryVersion++ })
    }) { item, enabled, selection ->
        val record = item.record
        val cover = record.optString("cover_url").ifEmpty { record.optString("thumbnail_url") }
        LibraryTile(item, cover.takeIf { it.isNotEmpty() }?.let { Store.api.absolute(it) }, item.name, enabled, selection) {
            if (record.optBoolean("missing_file")) { Store.message = "原视频已不在电脑上，请重新导入"; return@LibraryTile }
            Store.addVideo(Store.mode, Store.videoCard(record, project, source))
            Store.message = "已选用视频"
            Ui.close()
        }
    }
}

@Composable
private fun LibraryTile(
    item: LibraryItem,
    cover: String?,
    name: String,
    enabled: Boolean,
    selection: MultiSelection,
    added: Boolean = false,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Box {
        Thumb(
            cover, name, selected = added && !selection.active, enabled = enabled && !selection.busy,
            onLongClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                if (selection.active) selection.toggle(item.identity) else selection.start(item.identity)
            },
            onClick = { if (selection.active) selection.toggle(item.identity) else onClick() },
        )
        if (selection.active) SelectionMarker(
            selected = item.identity in selection.keys,
            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
        )
    }
}

@Composable
private fun LibraryGrid(
    target: Library,
    columns: Int,
    projectsRead: Boolean,
    header: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    tile: @Composable (LibraryItem, Boolean, MultiSelection) -> Unit,
) = key(Store.server) {
    val version = Store.libraryVersion
    val session = LocalLibrarySession.current
    val cache = session.contents
    var lastLibrary by rememberSaveable { mutableStateOf<Library?>(null) }
    var previous by remember { mutableStateOf(lastLibrary?.let { cache[it] }) }
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    var failure by remember(target, version) { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val selection = rememberMultiSelection(Store.server, target)
    val grid = rememberLazyGridState()
    LaunchedEffect(target, version, retry, session) {
        if (lastLibrary != target) query = null
        if (target.project.isBlank()) return@LaunchedEffect
        failure = null
        while (isActive) {
            try {
                val entries = loadLibrary(target)
                val cached = cache[target]
                val contents = if (cached != null && cached.entries.map { it.toString() } == entries.map { it.toString() }) cached
                    else LibraryContents(target, entries)
                selection.retain(entries.map { LibraryItem(it, target.source).identity }.toSet())
                cache[target] = contents
                if (lastLibrary != null && lastLibrary != target) grid.requestScrollToItem(0)
                lastLibrary = target
                previous = contents
                failure = null
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (e: Exception) { failure = e.message ?: "读取素材库失败" }
            delay(5000)
        }
    }
    val current = cache[target]
    val pending = current == null && failure == null && (target.project.isNotBlank() || !projectsRead)
    val shown = current ?: previous.takeIf { target.project.isNotBlank() || !projectsRead }
    val activeQuery = query.takeIf { lastLibrary == target }
    // 切库时旧缩略图保留原来的筛选，直到新库读好。
    val shownQuery = if (shown != null && shown.library != target) remember(shown) { query } else activeQuery
    val keyword = shownQuery.orEmpty().trim()
    val items = remember(shown) {
        shown?.entries?.map { record -> LibraryItem(record, shown.library.source) }?.distinctBy { it.identity }.orEmpty()
    }
    val itemsByKey = remember(items) { items.associateBy { it.identity } }
    val matches = remember(items, keyword) { if (keyword.isEmpty()) items else items.filter { it.matches(keyword) } }
    fun changeQuery(next: String?) {
        if (next.orEmpty().trim() != query.orEmpty().trim()) grid.requestScrollToItem(0)
        query = next
    }
    val opacity = animateFloatAsState(if (pending) 0.72f else 1f, tween(140), label = "library-content")
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val headerLimit = maxHeight * 0.65f
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().heightIn(max = headerLimit).verticalScroll(rememberScrollState())) {
                header()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (activeQuery == null) {
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            actions()
                        }
                    } else {
                        PickerSearchField(query = activeQuery, onQueryChange = { changeQuery(it) },
                            label = if (target.source == "segments") "搜索名称或标签" else "搜索素材名称", modifier = Modifier.weight(1f))
                    }
                    IconButton(onClick = { changeQuery(if (activeQuery == null) "" else null) }, enabled = current != null) {
                        Icon(if (activeQuery == null) MiuixIcons.Symbol.Search.toImageVector() else MiuixIcons.Symbol.Close1.toImageVector(),
                            contentDescription = if (activeQuery == null) "搜索素材" else "收起搜索", modifier = Modifier.size(22.dp))
                    }
                }
                SelectionToolbar(
                    selection = selection,
                    visibleKeys = if (current != null) matches.map { it.identity } else emptyList(),
                    status = if (failure != null) "读取失败" else "${matches.size} 个素材",
                    deleteSummary = if (target.source in listOf("image", "audio")) "仅从素材库移除所选引用，保留电脑文件和当前草稿中的参考。"
                        else "将删除电脑素材库中的所选视频及其库内文件，无法恢复。已导入视频的外部源文件保留。",
                    modifier = Modifier.fillMaxWidth(),
                    label = { itemsByKey[it]?.name ?: it },
                ) { identity ->
                    Store.deleteLibraryItem(target, itemsByKey.getValue(identity).record)
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp)) {
                when {
                    failure != null && shown == null -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(failure.orEmpty(), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        TextButton(text = "重试", onClick = { retry++ })
                    }
                    shown != null && matches.isNotEmpty() -> LazyVerticalGrid(
                        columns = GridCells.Fixed(columns), state = grid,
                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = opacity.value },
                        contentPadding = PaddingValues(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(matches, key = { "${shown.library.source}/${shown.library.project}/${it.identity}" }) { item ->
                            tile(item, current != null, selection)
                        }
                    }
                    pending -> InfiniteProgressIndicator(modifier = Modifier.align(Alignment.Center).size(24.dp))
                    current != null && keyword.isNotEmpty() -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("没有匹配的素材", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        TextButton(text = "清除搜索", onClick = { changeQuery("") })
                    }
                    else -> Text("这个素材库还没有素材", modifier = Modifier.align(Alignment.Center), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
            }
        }
    }
}

private suspend fun loadLibrary(library: Library): List<JSONObject> {
    val (source, project) = library
    val projects = Store.api.get("/amiaomiao_h3/lvm/projects", "scope" to source).cards("projects")
    if (projects.none { it.optString("name") == project }) return emptyList()
    return when (source) {
        "segments", "uploads" -> Store.api.get("/amiaomiao_h3/lvm/$source", "project" to project)
            .cards(if (source == "uploads") "videos" else "segments")
        else -> Store.api.get("/amiaomiao_h3/lvm/ref_presets", "kind" to source, "project" to project, "strict" to 1).cards("references")
    }
}

package com.h3.studio

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class Directory(val path: String, val parent: String, val entries: List<JSONObject>, val next: Int?)

@Composable
fun ComputerFilesScreen(page: ComputerFilesPage) {
    val kind = page.kind
    val scope = if (kind == "video") "uploads" else kind
    val navigator = LocalNavigator.current
    val focus = LocalFocusManager.current
    var path by rememberSaveable { mutableStateOf(Store.lastFolder(kind)) }
    var search by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("") }
    var offset by remember { mutableIntStateOf(0) }
    var revision by remember { mutableIntStateOf(0) }
    var roots by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var ready by remember { mutableStateOf(false) }
    var setupError by remember { mutableStateOf<String?>(null) }
    var directory by remember { mutableStateOf<Directory?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var picker by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val grid = rememberLazyGridState()
    val backdrop = rememberPageBackdrop()
    val opacity = remember { Animatable(1f) }
    val project = Store.libraryProject(scope)
    val title = when (kind) { "image" -> "电脑图片"; "video" -> "电脑视频"; else -> "电脑音频" }

    LaunchedEffect(kind, revision) {
        if (ready) return@LaunchedEffect
        setupError = null
        try {
            if (kind != "image") {
                val kinds = Store.api.get("/h3-phone/files/capabilities").getJSONArray("kinds")
                check((0 until kinds.length()).any { kinds.getString(it) == kind }) { "请更新电脑文件插件并重启 ComfyUI" }
            }
            roots = Store.api.get("/h3-phone/files/roots").cards("locations")
            ready = true
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { setupError = failure.message ?: "无法读取电脑位置" }
    }
    LaunchedEffect(path, filter, offset, ready, revision) {
        if (path.isBlank() || !ready) return@LaunchedEffect
        loading = true
        error = null
        try {
            if (filter.isNotBlank() && offset == 0) delay(220)
            val data = Store.api.get("/h3-phone/files/list", "path" to path, "kind" to kind, "q" to filter, "offset" to offset)
            val canonical = data.getString("path")
            val items = data.cards("items")
            val changeFolder = directory != null && canonical != directory?.path
            if (offset == 0) grid.requestScrollToItem(0)
            directory = Directory(canonical, data.optString("parent"), if (offset == 0) items else directory!!.entries + items,
                if (data.isNull("next_offset")) null else data.getInt("next_offset"))
            if (offset == 0) Store.saveFolder(kind, canonical)
            loading = false
            if (changeFolder) { opacity.snapTo(0.85f); opacity.animateTo(1f, tween(130)) }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = failure.message ?: "无法读取目录" }
        finally { loading = false }
    }
    fun navigate(next: String) {
        focus.clearFocus()
        picker = ""
        filter = ""
        search = false
        offset = 0
        if (path == next) revision++ else path = next
    }
    Scaffold(modifier = Modifier.imePadding(), topBar = {
        H3TopAppBar(
            title = title, backdrop = backdrop, expandable = false,
            isContentScrolled = grid.canScrollBackward,
            navigationIcon = {
                IconButton(onClick = { navigator.back() }, modifier = Modifier.padding(start = 12.dp)) {
                    Icon(MiuixIcons.Symbol.Back.toImageVector(), contentDescription = "返回")
                }
            },
            actions = {
                if (path.isNotEmpty()) IconButton(onClick = { search = !search; filter = ""; offset = 0 }, modifier = Modifier.padding(end = 12.dp)) {
                    Icon(MiuixIcons.Symbol.Search.toImageVector(), contentDescription = "筛选文件名")
                }
            },
            bottomContent = {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    if (path.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).fillMaxHeight().clickable { picker = "locations" }, verticalAlignment = Alignment.CenterVertically) {
                                Icon(MiuixIcons.Symbol.Folder.toImageVector(), contentDescription = "切换位置", modifier = Modifier.size(22.dp))
                                Text(directory?.path ?: path, modifier = Modifier.padding(horizontal = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MiuixTheme.textStyles.body2)
                            }
                            if (loading) InfiniteProgressIndicator(modifier = Modifier.size(18.dp))
                            val parent = directory?.parent.orEmpty()
                            TextButton(text = if (parent.isEmpty()) "位置" else "上一级", onClick = { if (parent.isEmpty()) picker = "locations" else navigate(parent) }, minHeight = 36.dp)
                        }
                        if (search) TextField(value = filter, onValueChange = { filter = it; offset = 0 }, label = "筛选文件名", singleLine = true, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
                    }
                    val issue = setupError ?: error
                    if (issue != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(issue, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error, modifier = Modifier.weight(1f))
                        TextButton(text = "重试", onClick = { revision++ })
                    }
                }
            },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().recordBackdrop(backdrop).padding(bottom = padding.calculateBottomPadding())
            .consumeWindowInsets(padding).padding(horizontal = 16.dp)) {
            val shown = directory
            Box(Modifier.fillMaxWidth().weight(1f)) {
                when {
                    path.isBlank() -> ComputerLocations(roots, path, ::navigate, topPadding = padding.calculateTopPadding())
                    shown == null && setupError == null && error == null -> Box(
                        Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()), contentAlignment = Alignment.Center,
                    ) { InfiniteProgressIndicator(modifier = Modifier.size(28.dp)) }
                    shown != null && shown.entries.isEmpty() -> Box(
                        Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()), contentAlignment = Alignment.Center,
                    ) { Text("没有匹配的素材", color = MiuixTheme.colorScheme.onSurfaceVariantSummary) }
                    shown != null -> LazyVerticalGrid(columns = GridCells.Fixed(3), state = grid,
                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = opacity.value },
                        contentPadding = PaddingValues(top = padding.calculateTopPadding() + 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(shown.entries, key = { it.getString("path") }, contentType = { it.getString("kind") },
                            span = { GridItemSpan(if (it.getString("kind") == "folder") maxLineSpan else 1) }) { file ->
                            val filePath = file.getString("path")
                            val name = file.getString("name")
                            if (file.getString("kind") == "folder") {
                                Panel { ArrowPreference(title = name, onClick = { navigate(filePath) }, startAction = {
                                    Icon(MiuixIcons.Symbol.Folder.toImageVector(), null, Modifier.padding(end = 12.dp).size(22.dp))
                                }) }
                            } else {
                                val url = remember(file) { if (kind == "image") Store.api.query("/h3-phone/files/thumbnail", "path" to filePath, "v" to file.opt("modified")) else null }
                                if (page.forCut) Thumb(null, name) { navigator.open(CutPreviewPage(CutSource(filePath, external = true))) }
                                else Thumb(url, name, filePath in selected) { selected = ArrayList(selected).apply { if (!remove(filePath)) add(filePath) } }
                            }
                        }
                        shown.next?.let { next -> item(span = { GridItemSpan(maxLineSpan) }) {
                            TextButton(text = "加载更多", onClick = { offset = next }, enabled = !loading && error == null, modifier = Modifier.fillMaxWidth())
                        } }
                    }
                }
            }
            if (!page.forCut) Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f).clickable(enabled = !Store.uploading) { picker = "library" }.padding(vertical = 4.dp)) {
                    Text("存入素材库", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text(project.ifBlank { "选择素材库" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(onClick = {
                    val paths = selected.toList()
                    val mode = Store.mode
                    Store.uploading = true
                    Store.launch {
                        try {
                            Store.importComputer(kind, paths, project, mode)
                            Store.message = "已存入「$project」并添加到本次创作"
                            if (navigator.stack.lastOrNull() === page) { Ui.close(); navigator.back() }
                        } finally { Store.uploading = false }
                    }
                }, enabled = ready && selected.isNotEmpty() && project.isNotBlank() && !Store.uploading, colors = ButtonDefaults.buttonColorsPrimary()) {
                    Text(if (Store.uploading) "正在导入…" else if (selected.isEmpty()) "导入" else "导入 (${selected.size})")
                }
            }
        }
    }
    OverlayBottomSheet(show = picker.isNotEmpty(), onDismissRequest = { picker = "" }) {
        if (picker == "locations") ComputerLocations(roots, directory?.path ?: path, ::navigate)
        else if (picker == "library") Column(Modifier.fillMaxWidth().height((LocalConfiguration.current.screenHeightDp - 160).coerceAtLeast(240).dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("存入素材库", style = MiuixTheme.textStyles.title3, modifier = Modifier.weight(1f).padding(start = 8.dp))
                IconButton(onClick = { picker = "" }, minWidth = 48.dp, minHeight = 48.dp) {
                    Icon(MiuixIcons.Symbol.Close1.toImageVector(), contentDescription = "关闭", modifier = Modifier.size(20.dp))
                }
            }
            LibraryDirectory(scope = scope, onDone = { picker = "" })
        }
    }
}

@Composable
private fun ComputerLocations(locations: List<JSONObject>, current: String, navigate: (String) -> Unit, topPadding: Dp = 0.dp) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var address by rememberSaveable { mutableStateOf(current) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = topPadding + 8.dp, bottom = 8.dp)) {
        Text("位置", style = MiuixTheme.textStyles.title3, modifier = Modifier.padding(start = 16.dp, bottom = 10.dp))
        Panel {
            locations.forEach { location -> ArrowPreference(title = location.getString("name"), onClick = { navigate(location.getString("path")) }) }
            ArrowPreference(title = "输入文件夹路径", onClick = { editing = !editing })
        }
        if (editing) Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextField(value = address, onValueChange = { address = it }, label = "文件夹路径", singleLine = true, modifier = Modifier.weight(1f))
            TextButton(text = "打开", enabled = address.isNotBlank(), onClick = { navigate(address.trim()) })
        }
    }
}

package com.h3.studio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import coil.compose.AsyncImage
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

object Ui {
    private var stack by mutableStateOf(emptyList<String>())
    val sheet get() = stack.lastOrNull()
    val depth get() = stack.size
    fun open(name: String) {
        val existing = stack.indexOf(name)
        stack = if (existing >= 0) stack.take(existing + 1) else stack + name
    }
    fun replace(name: String) {
        stack = stack.dropLast(1) + name
    }
    fun back() {
        stack = stack.dropLast(1)
    }
    fun close() {
        stack = emptyList()
    }
}

private data class SheetPage(val route: String, val depth: Int)

private val TITLES = mapOf(
    "source:image" to "添加图片", "source:video" to "添加视频", "source:any" to "添加素材",
    "library:image" to "图片素材库", "library:video" to "视频素材库",
    "computer:image" to "电脑图片", "computer:video" to "电脑视频", "computer:audio" to "电脑音频",
    "project" to "视频项目", "clips" to "选择片段", "prompt" to "编辑描述", "tokens" to "引用素材",
    "clear" to "清空描述？", "advanced" to "高级设置", "refs" to "角色图片", "stop" to "停止当前生成？",
    "source:audio" to "添加音频", "library:audio" to "音频素材库", "loras" to "风格模型（LoRA）",
    "browse-clips" to "项目片段", "submission-error" to "提交失败",
)

@Composable
fun Sheets() {
    var shown by remember { mutableStateOf(SheetPage("", 0)) }
    val sheet = Ui.sheet
    val sheetHeight = (LocalConfiguration.current.screenHeightDp - 160).coerceAtLeast(240).dp
    if (sheet != null) shown = SheetPage(sheet, Ui.depth)
    val focus = LocalFocusManager.current
    LaunchedEffect(sheet) { focus.clearFocus() }
    var uploadMode by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("image") }
    var uploadProject by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val images = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { Store.uploadFiles(it, "image", uploadMode, uploadProject) }
    val video = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) Store.uploadFiles(listOf(uri), "video", uploadMode, uploadProject) }
    val audio = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { Store.uploadFiles(it, "audio", uploadMode, uploadProject) }
    fun prepareUpload(kind: String) {
        uploadMode = Store.mode
        uploadProject = Store.libraryProject(if (kind == "video") "uploads" else kind)
        Ui.close()
    }
    OverlayBottomSheet(
        show = sheet != null,
        onDismissRequest = { Ui.close() },
    ) {
        val pages = rememberSaveableStateHolder()
        NavigationBackHandler(
            state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
            isBackEnabled = sheet != null && Ui.depth > 1,
            onBackCompleted = { Ui.back() },
        )
        AnimatedContent(
            targetState = shown,
            contentKey = { it.route },
            transitionSpec = {
                val direction = if (targetState.depth >= initialState.depth) 1 else -1
                (slideInHorizontally(tween(UiTransitionMillis, easing = UiEasing)) { direction * it / 10 } + fadeIn(tween(UiFadeMillis)))
                    .togetherWith(slideOutHorizontally(tween(UiTransitionMillis, easing = UiEasing)) { -direction * it / 10 } + fadeOut(tween(UiFadeMillis)))
                    .using(SizeTransform { _, _ -> tween(UiTransitionMillis, easing = UiEasing) })
            },
            label = "sheet-page",
        ) { page ->
            val shown = page.route
            pages.SaveableStateProvider(shown) {
            Column(Modifier.heightIn(max = sheetHeight)) {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (page.depth > 1) IconButton(onClick = { Ui.back() }, minHeight = 48.dp, minWidth = 48.dp) {
                        Icon(MiuixIcons.Symbol.Back.toImageVector(), contentDescription = "返回上一级", modifier = Modifier.size(22.dp))
                    }
                    Text(
                        TITLES[shown] ?: if (shown.startsWith("card:")) "素材" else "",
                        style = MiuixTheme.textStyles.title3,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = { Ui.close() }, minHeight = 48.dp, minWidth = 48.dp) {
                        Icon(MiuixIcons.Symbol.Close1.toImageVector(), contentDescription = "关闭", modifier = Modifier.size(20.dp))
                    }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            when {
                shown == "source:image" -> MediaSources("image") {
                    prepareUpload("image"); images.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                shown == "source:video" -> MediaSources("video") {
                    prepareUpload("video"); video.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                }
                shown == "source:any" -> Sources(
                    "图片" to { Ui.open("source:image") },
                    "视频" to { Ui.open("source:video") },
                    "音频" to { Ui.open("source:audio") },
                )
                shown == "source:audio" -> MediaSources("audio") { prepareUpload("audio"); audio.launch(arrayOf("audio/*")) }
                shown == "library:image" -> ReferenceLibrary("image")
                shown == "library:audio" -> ReferenceLibrary("audio")
                shown == "library:video" -> VideoLibrary()
                shown.startsWith("computer:") -> ComputerFiles(shown.substringAfter(':'))
                shown == "project" -> Projects()
                shown == "clips" -> Clips()
                shown == "browse-clips" -> Clips(browse = true)
                shown == "prompt" -> PromptEditor()
                shown == "tokens" -> Tokens()
                shown == "clear" -> Confirm("清空") { Store.edit { put("prompt", "") } }
                shown == "stop" -> Confirm("停止生成") { Store.stop() }
                shown == "advanced" -> Advanced()
                shown == "loras" -> LoraSheet()
                shown == "submission-error" -> {
                    Text(Store.submissionError.orEmpty(), modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()))
                    TextButton(text = "返回调整", onClick = { Ui.close() }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                }
                shown == "refs" -> RoleImages()
                shown.startsWith("card:") -> CardSheet(shown.split(":")[1], shown.split(":")[2].toInt())
            }
                }
            }
            }
        }
    }
}

@Composable
private fun Sources(vararg options: Pair<String, () -> Unit>) {
    options.forEach { (title, action) -> ArrowPreference(title = title, onClick = action) }
}

@Composable
private fun Confirm(action: String, onConfirm: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
        TextButton(text = "取消", onClick = { Ui.close() }, modifier = Modifier.weight(1f))
        TextButton(
            text = action,
            onClick = { onConfirm(); Ui.close() },
            colors = ButtonDefaults.textButtonColorsPrimary(),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun Thumb(url: String?, name: String, selected: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                .then(if (selected) Modifier.border(3.dp, MiuixTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier),
        ) {
            if (url != null) AsyncImage(model = url, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(1f))
            else Text(name.substringAfterLast('.').uppercase().take(6), modifier = Modifier.align(Alignment.Center), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
        Text(name, style = MiuixTheme.textStyles.footnote1, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun ReferenceLibrary(kind: String) {
    LibraryPicker(kind)
    val project = Store.libraryProject(kind)
    var refs by remember(project) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val added = remember(project) { mutableStateMapOf<Int, Boolean>() }
    LaunchedEffect(project, Store.libraryVersion) {
        refs = emptyList()
        added.clear()
        error = null
        if (project.isNotBlank()) {
            loading = true
            try { refs = Store.api.get("/amiaomiao_h3/lvm/ref_presets", "kind" to kind, "project" to project).cards("references") }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (failure: Exception) { error = failure.message }
            finally { loading = false }
        }
    }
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
    if (error != null || refs.isEmpty()) Text(error ?: if (loading) "正在加载…" else "这个素材库还没有素材", modifier = Modifier.padding(24.dp), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.heightIn(max = 340.dp).padding(top = 8.dp),
    ) {
        itemsIndexed(refs) { index, ref ->
            Thumb(if (kind == "image") Store.api.thumb(ref) else null, if (added[index] == true) "已添加" else ref.optString("label").ifEmpty { ref.optString("filename") }, added[index] == true) {
                if (added[index] != true) {
                    added[index] = true
                    val card = ref.copy().put("name", ref.optString("label").ifEmpty { ref.optString("filename") })
                    if (kind == "image") Store.addImages(Store.mode, listOf(card)) else Store.addAudio(Store.mode, card)
                }
            }
        }
    }
}

@Composable
private fun VideoLibrary() {
    val sources = listOf("segments" to "已裁切片段", "uploads" to "已导入视频")
    val source = Store.videoLibrarySource
    OverlayDropdownPreference(items = sources.map { it.second }, selectedIndex = sources.indexOfFirst { it.first == source }, title = "来源", onSelectedIndexChange = { Store.videoLibrarySource = sources[it].first })
    key(source) { LibraryPicker(source, allowCreate = source == "uploads") }
    val project = Store.libraryProject(source)
    var records by remember(source, project) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(source, project, Store.libraryVersion) {
        records = emptyList()
        error = null
        if (project.isNotBlank()) {
            loading = true
            try { records = Store.api.get("/amiaomiao_h3/lvm/$source", "project" to project).cards(if (source == "uploads") "videos" else "segments") }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (failure: Exception) { error = failure.message }
            finally { loading = false }
        }
    }
    Row {
        TextButton(text = "导入视频", onClick = { Ui.open("source:video") })
        TextButton(text = "刷新", onClick = { Store.libraryVersion++ })
    }
    if (error != null || records.isEmpty()) Text(error ?: if (loading) "正在加载…" else "这个素材库还没有视频", modifier = Modifier.padding(24.dp), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.heightIn(max = 340.dp).padding(top = 8.dp),
    ) {
        itemsIndexed(records) { _, record ->
            val cover = record.optString("cover_url").ifEmpty { record.optString("thumbnail_url") }
            val name = listOf("original_name", "label", "tag").map { record.optString(it) }.firstOrNull { it.isNotEmpty() } ?: "视频 ${record.optInt("segment_id")}"
            Thumb(cover.takeIf { it.isNotEmpty() }?.let { Store.api.absolute(it) }, name) {
                if (record.optBoolean("missing_file")) { Store.message = "原视频已不在电脑上，请重新导入"; return@Thumb }
                Store.addVideo(Store.mode, Store.videoCard(record, project, source))
                Store.message = "已选用视频"
                Ui.close()
            }
        }
    }
}

@Composable
private fun ComputerFiles(kind: String) {
    var locations by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var path by remember { mutableStateOf(Store.lastFolder(kind)) }
    var listing by remember { mutableStateOf<JSONObject?>(null) }
    val selected = remember { mutableStateMapOf<String, Boolean>() }
    var importing by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var address by remember { mutableStateOf(path) }
    var loading by remember { mutableStateOf(false) }
    var offset by remember { mutableStateOf(0) }
    var entries by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var ready by remember { mutableStateOf(kind == "image") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = if (kind == "video") "uploads" else kind
    LibraryPicker(scope)
    LaunchedEffect(Unit) {
        try {
            if (kind != "image") {
                val capabilities = Store.api.get("/h3-phone/files/capabilities").getJSONArray("kinds")
                check((0 until capabilities.length()).any { capabilities.getString(it) == kind }) { "电脑文件插件尚未更新，请重启 ComfyUI" }
            }
            ready = true
            locations = Store.api.get("/h3-phone/files/roots").cards("locations")
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (failure: Exception) { error = "电脑文件接口不可用，请更新插件并重启 ComfyUI。${failure.message}" }
    }
    LaunchedEffect(path, query, offset, ready) {
        address = path
        if (offset == 0) { entries = emptyList(); listing = null }
        if (path.isNotEmpty() && ready) {
            loading = true
            error = null
            try {
                val data = Store.api.get("/h3-phone/files/list", "path" to path, "q" to query, "offset" to offset, "kind" to kind)
                listing = data
                entries = if (offset == 0) data.cards("items") else entries + data.cards("items")
                Store.saveFolder(kind, data.optString("path"))
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (failure: Exception) { error = failure.message }
            finally { loading = false }
        }
    }
    fun navigate(next: String) { offset = 0; path = next }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(locations) { location ->
            TextButton(text = location.optString("name"), onClick = { navigate(location.optString("path")) })
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextField(value = address, onValueChange = { address = it }, label = "文件夹路径", singleLine = true, modifier = Modifier.weight(1f))
        TextButton(text = "打开", enabled = address.isNotBlank(), onClick = { navigate(address.trim()) })
    }
    TextField(value = query, onValueChange = { offset = 0; query = it }, label = "筛选文件名", singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
    error?.let { Text(it, color = MiuixTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp)) }
    val data = listing
    if (data != null) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
            Text(data.optString("path"), style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (data.optString("parent").isNotEmpty()) TextButton(text = "上一级", onClick = { navigate(data.optString("parent")) })
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.heightIn(max = 300.dp),
        ) {
            itemsIndexed(entries, span = { _, item -> if (item.optString("kind") == "folder") GridItemSpan(3) else GridItemSpan(1) }) { _, item ->
                if (item.optString("kind") == "folder") {
                    ArrowPreference(
                        title = item.optString("name"),
                        startAction = { top.yukonga.miuix.kmp.basic.Icon(MiuixIcons.Symbol.Folder.toImageVector(), contentDescription = null) },
                        onClick = { navigate(item.optString("path")) },
                    )
                } else {
                    val file = item.optString("path")
                    Thumb(
                        if (kind == "image") Store.api.query("/h3-phone/files/thumbnail", "path" to file, "v" to item.opt("modified")) else null,
                        item.optString("name"),
                        selected[file] == true,
                    ) { if (selected[file] == true) selected.remove(file) else selected[file] = true }
                }
            }
            if (!data.isNull("next_offset")) item(span = { GridItemSpan(3) }) {
                TextButton(text = if (loading) "正在加载…" else "加载更多", enabled = !loading, onClick = { offset = data.getInt("next_offset") }, modifier = Modifier.fillMaxWidth())
            }
        }
        if (entries.isEmpty()) Text("没有匹配的素材", modifier = Modifier.padding(16.dp))
    } else {
        Text(if (loading) "正在加载…" else "选择一个位置", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(24.dp))
    }
    Button(
        onClick = {
            val target = Store.mode
            val project = Store.libraryProject(scope)
            val paths = selected.keys.toList()
            importing = true
            Store.uploading = true
            Store.launch {
                try {
                    Store.importComputer(kind, paths, project, target)
                    Store.message = "已存入「$project」并添加到本次创作"
                    Ui.close()
                } finally {
                    importing = false
                    Store.uploading = false
                }
            }
        },
        enabled = ready && selected.isNotEmpty() && !Store.uploading && Store.libraryProject(scope).isNotBlank(),
        colors = ButtonDefaults.buttonColorsPrimary(),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) { Text(if (importing) "正在导入…" else if (selected.isEmpty()) "选择素材" else "导入 ${selected.size} 个", color = MiuixTheme.colorScheme.onPrimary) }
}

@Composable
private fun Projects() {
    var projects by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var name by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        Store.request { projects = Store.api.get("/amiaomiao_h3/clip_bin/projects", "asset_kind" to "stage_dual").cards("projects") }
    }
    fun choose(project: String) {
        Store.edit { put("project", project).put("selection", "latest").put("refine", "").put("revision", "").put("action", "new") }
        Store.launch { Store.loadClips() }
        Ui.close()
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextField(value = name, onValueChange = { name = it }, label = "新项目名称", singleLine = true, modifier = Modifier.weight(1f))
        TextButton(text = "使用", enabled = name.isNotBlank(), onClick = { choose(name.trim()) })
    }
    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
        projects.forEach { p ->
            ArrowPreference(title = p.optString("name"), summary = "${p.optInt("clips")} 个片段", onClick = { choose(p.optString("name")) })
        }
    }
}

@Composable
private fun Clips(browse: Boolean = false) {
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { Store.request { try { Store.loadClips() } finally { loading = false } } }
    val f = Store.form()
    val refine = f.optString("action") == "refine"
    val available = Store.clips.filter { clip ->
        browse || if (refine) clip.optString("stage_revision").isNotEmpty() &&
            clip.optJSONObject("variants")?.optJSONObject("一采")?.optBoolean("has_latent") == true
        else clip.optString("clip_stage") == "dual"
    }
    if (!browse && !refine) ArrowPreference(title = "跟随最新成片", onClick = {
        Store.edit { put("selection", "latest") }; Ui.close()
    })
    if (available.isEmpty()) Text(if (loading) "正在加载…" else "暂无可选片段", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(24.dp))
    Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
        available.forEach { clip ->
            val canRefine = clip.optString("stage_revision").isNotEmpty() &&
                clip.optJSONObject("variants")?.optJSONObject("一采")?.optBoolean("has_latent") == true
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp).clickable {
                if (browse) { if (clip.optBoolean("has_video")) Store.previewOutput = Store.clipOutput(clip) }
                else {
                    Store.edit {
                    if (refine) put("refine", clip.optString("clip_id")).put("revision", clip.optString("stage_revision"))
                    else put("selection", clip.optString("clip_id"))
                    }
                    Ui.close()
                }
            }) {
                AsyncImage(
                    model = Store.api.absolute(clip.optString("thumbnail_url")),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.height(64.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)),
                )
                Column(Modifier.padding(start = 12.dp)) {
                    Text(clipName(clip), style = MiuixTheme.textStyles.title4)
                    Text(
                        (if (clip.optString("clip_stage") == "draft") "预览草稿" else "成片") + " · " + clip.optString("created_at"),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            if (browse) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (clip.optBoolean("has_video")) TextButton(text = "保存", onClick = { Store.save(Store.clipOutput(clip)) })
                if (clip.optString("clip_stage") == "dual") TextButton(text = "接续", onClick = { Store.useClip(clip, false) })
                if (canRefine) TextButton(text = "提升画质", onClick = { Store.useClip(clip, true) })
            }
        }
    }
}

@Composable
private fun PromptEditor() {
    val f = Store.form()
    TextField(
        value = f.optString("prompt"),
        onValueChange = { text -> Store.edit { put("prompt", text) } },
        minLines = 12,
        maxLines = 16,
        modifier = Modifier.fillMaxWidth(),
    )
    Button(onClick = { Ui.close() }, colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text("完成", color = MiuixTheme.colorScheme.onPrimary)
    }
}

@Composable
private fun Tokens() {
    val f = Store.form()
    var audioIndex = 0
    val tokens = f.cards("images").filter { !it.optBoolean("skip") }.mapIndexed { i, c -> "<Picture ${i + 1}>" to "图片 ${i + 1} · ${c.optString("name")}" } +
        f.cards("videos").filter { !it.optBoolean("skip") }.flatMapIndexed { index, card ->
            val videoToken = "<Video ${index + 1}>" to "视频 ${index + 1} · ${card.optString("name")}"
            if (Store.mode != "motion" && card.optBoolean("use_audio")) listOf(videoToken, "<Audio ${++audioIndex}>" to "视频 ${index + 1} 的声音") else listOf(videoToken)
        } + f.cards("audios").filter { !it.optBoolean("skip") }.map { card -> "<Audio ${++audioIndex}>" to "音频 $audioIndex · ${card.optString("name")}" }
    if (tokens.isEmpty()) Text("还没有参考素材", color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(24.dp))
    tokens.forEach { (token, label) ->
        ArrowPreference(title = label, onClick = {
            Store.edit { put("prompt", optString("prompt") + token) }
            Ui.close()
        })
    }
}

@Composable
private fun Advanced() {
    val f = Store.form()
    val video = Store.mode != "image"
    Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
        SwitchPreference(checked = f.optBoolean("random", true), onCheckedChange = { v -> Store.edit { put("random", v) } }, title = "随机种子")
        if (!f.optBoolean("random", true)) NumberField("固定种子", f.optString("seed")) { Store.edit { put("seed", it.toLongOrNull() ?: 0) } }
        NumberField("参考图像素量（百万）", f.optString("refMP")) { v -> v.toDoubleOrNull()?.let { Store.edit { put("refMP", it) } } }
        NumberField("画面像素量（百万）", f.optString("mp")) { v -> v.toDoubleOrNull()?.let { Store.edit { put("mp", it) } } }
        if (video) {
            val ratios = listOf("1:1", "5:4", "4:3", "3:2", "16:9", "1.85:1", "2:1", "21:9", "2.39:1", "自定义")
            OverlayDropdownPreference(items = ratios, selectedIndex = ratios.indexOf(f.optString("ratio")).coerceAtLeast(0), title = "全部比例",
                onSelectedIndexChange = { index -> Store.edit { put("ratio", ratios[index]) } })
            OverlayDropdownPreference(items = listOf("横屏", "竖屏"), selectedIndex = if (f.optString("orientation") == "竖") 1 else 0, title = "方向",
                onSelectedIndexChange = { index -> Store.edit { put("orientation", if (index == 1) "竖" else "横") } })
            if (f.optString("ratio") == "自定义") {
                NumberField("宽度（像素）", f.optString("customWidth")) { value -> value.toIntOrNull()?.let { Store.edit { put("customWidth", it) } } }
                NumberField("高度（像素）", f.optString("customHeight")) { value -> value.toIntOrNull()?.let { Store.edit { put("customHeight", it) } } }
            }
            NumberField("成片放大倍率", f.optString("upscale")) { v -> v.toDoubleOrNull()?.let { Store.edit { put("upscale", it) } } }
            NumberField("草稿采样步数", f.optString("first")) { v -> v.toIntOrNull()?.let { Store.edit { put("first", it) } } }
            NumberField("细化采样步数", f.optString("second")) { v -> v.toIntOrNull()?.let { Store.edit { put("second", it) } } }
            val contextFrames = listOf("5", "22", "39", "56")
            OverlayDropdownPreference(items = contextFrames.map { "$it 帧" }, selectedIndex = contextFrames.indexOf(f.optString("context")).coerceAtLeast(0), title = "接续参考帧数",
                onSelectedIndexChange = { index -> Store.edit { put("context", contextFrames[index]) } })
            if (Store.mode == "video") {
                NumberField("时长（秒）", f.optString("seconds")) { value -> value.toDoubleOrNull()?.let { Store.edit { put("seconds", it).put("follow", false) } } }
                SwitchPreference(checked = f.optBoolean("audioContext"), onCheckedChange = { value -> Store.edit { put("audioContext", value) } }, title = "同时接续声音")
                if (f.optBoolean("audioContext")) NumberField("声音接续帧数", f.optString("audioFrames")) { value -> value.toIntOrNull()?.let { Store.edit { put("audioFrames", it) } } }
                SwitchPreference(checked = f.optBoolean("pad"), onCheckedChange = { value -> Store.edit { put("pad", value) } }, title = "保留参考视频结尾")
            }
        }
        ArrowPreference(title = "风格模型（LoRA）", summary = "${f.cards("loras").size} 个", onClick = { Ui.open("loras") })
        if (Store.mode == "motion") {
            Spacer(Modifier.height(12.dp))
            TextField(
                value = f.optString("detailPrompt"),
                onValueChange = { text -> Store.edit { put("detailPrompt", text) } },
                label = "二采细节描述",
                minLines = 4,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun NumberField(label: String, value: String, onChange: (String) -> Unit) {
    var text by remember(label) { mutableStateOf(value) }
    TextField(
        value = text,
        onValueChange = { text = it; onChange(it) },
        label = label,
        singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
    )
}

@Composable
private fun RoleImages() {
    val f = Store.form()
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.heightIn(max = 420.dp),
    ) {
        itemsIndexed(f.cards("images")) { index, card ->
            Thumb(Store.api.thumb(card), if (card.optBoolean("skip")) "未使用" else "图片 ${index + 1}") { Ui.open("card:images:$index") }
        }
    }
    Button(onClick = { Ui.open("source:image") }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("添加图片") }
}

@Composable
private fun CardSheet(key: String, index: Int) {
    val cards = Store.form().cards(key)
    val card = cards.getOrNull(index) ?: return
    val url = if (key == "images") Store.api.view(card.optString("filename"), card.optString("subfolder"), card.optString("type", "input"))
    else card.optJSONObject("view")?.optString("cover_url")?.let { Store.api.absolute(it) }
    Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
    if (key != "audios") AsyncImage(
        model = url,
        contentDescription = card.optString("name"),
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp).clip(RoundedCornerShape(12.dp)).clickable { Store.previewCard(key, card) },
    )
    fun editCard(update: JSONObject.() -> Unit) = Store.edit {
        val next = cards(key)
        next[index].apply(update)
        putCards(key, next)
    }
    TextField(value = card.optString("name"), onValueChange = { value -> editCard { put("name", value).put("label", value) } }, label = "名称", singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
    if (key != "images") TextButton(text = "播放", onClick = { Store.previewCard(key, card) })
    SwitchPreference(
        checked = !card.optBoolean("skip"),
        onCheckedChange = { on ->
            Store.edit {
                val next = cards(key)
                if (on && key == "videos" && Store.mode == "motion") next.forEach { it.put("skip", true) }
                next[index].put("skip", !on)
                putCards(key, next)
            }
        },
        title = "本次使用",
    )
    if (key == "videos") {
        if (Store.mode == "video") SwitchPreference(checked = card.optBoolean("use_audio"), onCheckedChange = { value -> editCard { put("use_audio", value) } }, title = "引用视频声音")
        TextButton(text = "更换视频", onClick = { Ui.open("source:video") })
    }
    if (key == "audios") {
        NumberField("起点（秒）", card.optString("start", "0")) { value -> value.toDoubleOrNull()?.let { editCard { put("start", it.coerceAtLeast(0.0)) } } }
        NumberField("时长（秒，0 为至结尾）", card.optString("duration", "0")) { value -> value.toDoubleOrNull()?.let { editCard { put("duration", it.coerceAtLeast(0.0)) } } }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(text = "前移", enabled = index > 0, onClick = { Store.moveCard(key, index, index - 1); Ui.replace("card:$key:${index - 1}") })
        TextButton(text = "后移", enabled = index < cards.lastIndex, onClick = { Store.moveCard(key, index, index + 1); Ui.replace("card:$key:${index + 1}") })
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
        TextButton(text = "移除", onClick = { Store.removeCard(key, index); Ui.close() }, modifier = Modifier.weight(1f))
        TextButton(text = "完成", onClick = { Ui.close() }, colors = ButtonDefaults.textButtonColorsPrimary(), modifier = Modifier.weight(1f))
    }
    }
}

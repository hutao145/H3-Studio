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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.glassBottomSheetSurface
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.RadioButtonLocation
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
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
private data class VideoProject(val name: String, val clips: Int)

private val TITLES = mapOf(
    "source:image" to "添加图片", "source:video" to "添加视频", "source:any" to "添加素材",
    "library:image" to "图片素材库", "library:video" to "视频素材库",
    "project" to "视频项目", "clips" to "选择片段", "tokens" to "引用素材",
    "clear" to "清空描述？", "refs" to "角色图片", "stop" to "停止当前生成？",
    "source:audio" to "添加音频", "library:audio" to "音频素材库",
    "browse-clips" to "项目片段", "submission-error" to "提交失败", "output-actions" to "作品操作",
)

@Composable
fun Sheets(backdrop: LayerBackdrop?, onDismissFinished: () -> Unit) {
    var shown by remember { mutableStateOf(SheetPage("", 0)) }
    val projectsByServer = remember { mutableStateMapOf<String, List<VideoProject>>() }
    val sheet = Ui.sheet
    val sheetHeight = (LocalConfiguration.current.screenHeightDp - 160).coerceAtLeast(240).dp
    if (sheet != null) shown = SheetPage(sheet, Ui.depth)
    val focus = LocalFocusManager.current
    LaunchedEffect(sheet) { focus.clearFocus() }
    var uploadMode by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("image") }
    var uploadProject by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val images = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { Store.uploadFiles(it, "image", uploadMode, uploadProject) }
    val pickVideo = rememberPhoneVideoPicker { uri -> Store.uploadFiles(listOf(uri), "video", uploadMode, uploadProject) }
    val audio = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { Store.uploadFiles(it, "audio", uploadMode, uploadProject) }
    fun prepareUpload(kind: String) {
        uploadMode = Store.mode
        uploadProject = Store.libraryProject(if (kind == "video") "uploads" else kind)
        Ui.close()
    }
    OverlayBottomSheet(
        show = sheet != null,
        surface = if (backdrop != null) glassBottomSheetSurface(backdrop) else null,
        onDismissRequest = { Ui.close() },
        onDismissFinished = onDismissFinished,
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
            val library = shown.startsWith("library:")
            Column(if (library) Modifier.height(sheetHeight) else Modifier.heightIn(max = sheetHeight)) {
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
                val bodyModifier = when {
                    library -> Modifier.weight(1f)
                    shown == "project" -> Modifier.weight(1f, fill = false).padding(bottom = 16.dp)
                    else -> Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)
                }
                Column(bodyModifier) {
            when {
                shown == "source:image" -> MediaSources("image") {
                    prepareUpload("image"); images.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                shown == "source:video" -> MediaSources("video") {
                    prepareUpload("video"); pickVideo()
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
                shown == "project" -> Projects(projectsByServer)
                shown == "clips" -> Clips()
                shown == "browse-clips" -> Clips(browse = true)
                shown == "output-actions" -> OutputActions()
                shown == "tokens" -> Tokens()
                shown == "clear" -> Confirm("清空") { Store.edit { put("prompt", "") } }
                shown == "stop" -> Confirm("停止生成") { Store.stop() }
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
fun Thumb(url: String?, name: String, selected: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Column(Modifier.clickable(enabled = enabled, onClick = onClick)) {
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
private fun Projects(projectsByServer: SnapshotStateMap<String, List<VideoProject>>) {
    val server = Store.server
    val projects = projectsByServer[server]
    val currentProject = Store.form().optString("project")
    var name by remember(server) { mutableStateOf("") }
    var failure by remember(server) { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(server, retry) {
        failure = null
        try {
            val response = Store.api.get("/amiaomiao_h3/clip_bin/projects", "asset_kind" to "stage_dual")
            projectsByServer[server] = withContext(Dispatchers.Default) {
                response.cards("projects").map { VideoProject(it.getString("name"), it.optInt("clips")) }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            failure = e.localizedMessage ?: "读取项目失败"
        }
    }
    fun choose(project: String) {
        if (project != currentProject) {
            Store.edit { put("project", project).put("selection", "latest").put("refine", "").put("revision", "").put("action", "new") }
        }
        Store.launch { Store.loadClips() }
        Ui.close()
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextField(value = name, onValueChange = { name = it }, label = "新项目名称", singleLine = true, modifier = Modifier.weight(1f))
        TextButton(text = "使用", enabled = name.isNotBlank(), onClick = { choose(name.trim()) })
    }
    LazyColumn(Modifier.fillMaxWidth().height(420.dp).selectableGroup(), contentPadding = PaddingValues(top = 8.dp)) {
        val error = failure
        if (error != null) {
            item { ArrowPreference(title = "读取失败，点按重试", summary = error, onClick = { retry++ }) }
        } else if (projects.isNullOrEmpty()) {
            item {
                Text(
                    if (projects == null) "正在读取项目…" else "暂无项目",
                    modifier = Modifier.padding(16.dp), color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        items(projects.orEmpty(), key = { it.name }) { project ->
            val isCurrent = project.name == currentProject
            RadioButtonPreference(
                title = project.name,
                summary = "${project.clips} 个片段",
                selected = isCurrent,
                modifier = Modifier.semantics { selected = isCurrent },
                radioButtonLocation = RadioButtonLocation.End,
                onClick = { choose(project.name) },
            )
        }
    }
}

@Composable
private fun Clips(browse: Boolean = false) {
    val navigator = LocalNavigator.current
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
                if (browse) { if (clip.optBoolean("has_video")) navigator.media(Store.clipOutput(clip)) }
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
    val navigator = LocalNavigator.current
    val cards = Store.form().cards(key)
    val card = cards.getOrNull(index) ?: return
    val url = if (key == "images") Store.api.view(card.optString("filename"), card.optString("subfolder"), card.optString("type", "input"))
    else card.optJSONObject("view")?.optString("cover_url")?.let { Store.api.absolute(it) }
    Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
    if (key != "audios") AsyncImage(
        model = url,
        contentDescription = card.optString("name"),
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp).clip(RoundedCornerShape(12.dp)).clickable { navigator.media(Store.cardOutput(key, card)) },
    )
    fun editCard(update: JSONObject.() -> Unit) = Store.edit {
        val next = cards(key)
        next[index].apply(update)
        putCards(key, next)
    }
    TextField(value = card.optString("name"), onValueChange = { value -> editCard { put("name", value).put("label", value) } }, label = "名称", singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
    if (key != "images") TextButton(text = "播放", onClick = { navigator.media(Store.cardOutput(key, card)) })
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

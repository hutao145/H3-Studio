package com.h3.studio

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxLocation
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal const val CUT_NODE = "AmiaomiaoH3_H3VideoCutterV3"
internal const val JOIN_NODE = "AmiaomiaoH3_H3LongBuilderV3"

@Composable
private fun submitTool(page: AppPage, node: String): (JSONObject) -> Unit {
    val navigator = LocalNavigator.current
    return { inputs ->
        if (!Store.busy) {
            Store.busy = true
            Store.launch {
                try {
                    Store.submitVideoTool(node, inputs)
                    if (navigator.stack.lastOrNull() == page) navigator.back()
                } finally { Store.busy = false }
            }
        }
    }
}

@Composable
private fun ToolAction(title: String, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled && !Store.busy, colors = ButtonDefaults.buttonColorsPrimary(),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) { Text(title) }
}

@Composable
private fun ToolChoice(title: String, options: List<String>, index: Int, change: (Int) -> Unit) {
    H3DropdownPreference(title = title, items = options, selectedIndex = index, onSelectedIndexChange = change)
}

@Composable
internal fun VideoCutScreen() {
    val submit = submitTool(AppPage.VideoCut, CUT_NODE)
    val navigator = LocalNavigator.current
    val source = navigator.cutSource.value
    var scale by rememberSaveable { mutableStateOf("100") }
    var project by rememberSaveable { mutableStateOf("") }
    var method by rememberSaveable { mutableIntStateOf(0) }
    var duration by rememberSaveable { mutableStateOf("6") }
    var sensitivity by rememberSaveable { mutableIntStateOf(1) }
    var overlap by rememberSaveable { mutableIntStateOf(0) }
    var speed by rememberSaveable { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf(false) }
    val speeds = listOf("1.0x", "0.75x", "0.5x")
    val overlaps = listOf("auto", "0", "5", "22", "39", "56")
    SecondaryPage("视频裁切") {
        section("源视频", "cut-source") {
            ArrowPreference(title = if (source == null) "选择视频" else "更换视频", summary = source?.name,
                onClick = { navigator.open(AppPage.CutSources) })
            if (source != null) TextButton(text = "预览源视频", onClick = { navigator.open(CutPreviewPage(source)) }, modifier = Modifier.padding(horizontal = 12.dp))
        }
        section("裁切设置", "cut-options") {
            TextField(value = project, onValueChange = { project = it }, singleLine = true, label = "保存到片段库名称", modifier = Modifier.fillMaxWidth().padding(12.dp))
            ToolChoice("方式", listOf("定长裁切", "智能分镜"), method) { method = it }
            if (method == 0) Column(Modifier.padding(horizontal = 12.dp)) { NumberField("每段时长（0.5–120 秒）", duration) { duration = it } }
            else ToolChoice("分镜灵敏度", listOf("低", "中", "高"), sensitivity) { sensitivity = it }
            Column(Modifier.padding(horizontal = 12.dp)) { NumberField("画面缩放（10–100%）", scale) { scale = it } }
            ToolChoice("重叠帧数", listOf("自动", "0", "5", "22", "39", "56"), overlap) { overlap = it }
            ToolChoice("播放速度", speeds, speed) { speed = it }
        }
        item { ToolAction("开始裁切", source != null && project.isNotBlank() && scale.toIntOrNull() in 10..100 &&
            (method == 1 || duration.toDoubleOrNull()?.let { it in 0.5..120.0 } == true)) { confirm = true } }
    }
    OverlayDialog(show = confirm, onDismissRequest = { confirm = false }, title = "裁切到「${project.trim()}」？",
        summary = "同名片段库里的旧片段会被替换。要保留旧片段，请使用新库名。") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(text = "返回", onClick = { confirm = false }, modifier = Modifier.weight(1f))
            TextButton(text = "开始裁切", onClick = {
                confirm = false
                submit(requireNotNull(source).inputs().put("scale_percent", scale.toInt())
                    .put("project_name", project.trim()).put("split_mode", if (method == 0) "fixed" else "smart")
                    .put("segment_duration", if (method == 0) duration.toDouble() else 6.0).put("segment_id", 1)
                    .put("detection_sensitivity", listOf("low", "medium", "high")[sensitivity]).put("motion_context_frames", overlaps[overlap])
                    .put("playback_speed", speeds[speed]).put("save_preview_mp4", true))
            }, modifier = Modifier.weight(1f))
        }
    }
}

private val variants = listOf("优先二采（无则退回一采）", "仅一采", "仅二采")
private val joinModeLabels = listOf("自动", "无损直拷", "统一重编码")
private val joinModes = listOf("auto（参数一致无损直拷，否则重编码）", "copy（只允许无损直拷，参数不一致报错）", "reencode（统一重编码）")

@Composable
internal fun VideoJoinScreen() {
    val submit = submitTool(AppPage.VideoJoin, JOIN_NODE)
    var kind by rememberSaveable { mutableStateOf("dual") }
    var variant by rememberSaveable { mutableIntStateOf(0) }
    var joinMode by rememberSaveable { mutableIntStateOf(0) }
    var speed by rememberSaveable { mutableIntStateOf(0) }
    val speeds = listOf("1.0x", "0.75x", "0.5x")
    var revision by remember { mutableIntStateOf(0) }
    var showProjectPicker by rememberSaveable(Store.server, kind) { mutableStateOf(false) }
    var projectRetry by remember { mutableIntStateOf(0) }
    val projectVersion = Store.projectVersion
    var projects by remember(Store.server, kind, projectVersion) { mutableStateOf<List<NamedChoice>>(emptyList()) }
    var project by rememberSaveable(Store.server, kind) { mutableStateOf("") }
    var projectError by remember(Store.server, kind, projectVersion) { mutableStateOf<String?>(null) }
    var loadingProjects by remember(Store.server, kind, projectVersion) { mutableStateOf(true) }
    var clips by remember(Store.server, kind, project, variant, projectVersion) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loadingClips by remember(Store.server, kind, project, variant, projectVersion) { mutableStateOf(true) }
    var clipError by remember(Store.server, kind, project, variant, projectVersion) { mutableStateOf<String?>(null) }
    var excluded by rememberSaveable(Store.server, kind, project, variant) { mutableStateOf(arrayListOf<String>()) }
    var order by rememberSaveable(Store.server, kind, project, variant) { mutableStateOf(arrayListOf<String>()) }
    LaunchedEffect(Store.server, kind, projectVersion, revision, projectRetry) {
        loadingProjects = true
        projectError = null
        try {
            projects = Store.api.get("/amiaomiao_h3/clip_bin/projects", "videos_only" to 1, "asset_kind" to kind).videoProjectChoices()
            if (projects.none { it.name == project }) {
                val preferred = Store.form("video").optString("project")
                project = (projects.find { it.name == preferred } ?: projects.firstOrNull())?.name.orEmpty()
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { projectError = failure.localizedMessage ?: "读取项目失败" }
        finally { loadingProjects = false }
    }
    LaunchedEffect(Store.server, project, kind, variant, projectVersion, loadingProjects, projectError, revision) {
        if (loadingProjects || projectError != null) return@LaunchedEffect
        if (project.isBlank() || projects.none { it.name == project }) {
            clips = emptyList()
            loadingClips = false
            return@LaunchedEffect
        }
        loadingClips = true
        clipError = null
        try {
            val data = Store.api.get("/amiaomiao_h3/clip_bin/list", "project" to project, "asset_kind" to kind,
                "variant_policy" to variants[variant], "join_view" to 1, "probe" to 1, "strict" to 1)
            val shotNumber = Regex("\\d+")
            clips = data.cards("clips").filter { it.optBoolean("join_has_video") }.sortedWith(compareBy(
                { shotNumber.find(it.optString("shot_tag"))?.value?.toIntOrNull() ?: Int.MAX_VALUE }, { it.optString("created_at") }, { it.getString("clip_id") }))
            val ids = clips.map { it.getString("clip_id") }.toSet()
            excluded = ArrayList(excluded.filter { it in ids })
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { clipError = failure.message }
        finally { loadingClips = false }
    }
    val orderedClips = remember(clips, order) {
        val rank = order.withIndex().associate { it.value to it.index }
        clips.sortedBy { rank[it.getString("clip_id")] ?: Int.MAX_VALUE }
    }
    val included = orderedClips.map { it.getString("clip_id") }.filterNot { it in excluded }
    fun moveClip(from: Int, to: Int) {
        order = ArrayList(orderedClips.map { it.getString("clip_id") }).apply { add(to, removeAt(from)) }
    }
    SecondaryPage("长视频拼接", actions = {
        IconButton(onClick = { revision++ }, enabled = !loadingProjects && (project.isEmpty() || !loadingClips),
            modifier = Modifier.padding(end = 12.dp)) {
            Icon(MiuixIcons.Symbol.Refresh.toImageVector(), contentDescription = "刷新项目和镜头")
        }
    }) {
        section("生成片段库", "join-project") {
            ToolChoice("片段类型", listOf("双采", "单采"), if (kind == "dual") 0 else 1) { kind = if (it == 0) "dual" else "single"; variant = 0 }
            ArrowPreference(
                title = "项目",
                summary = projectError ?: project.ifEmpty { if (loadingProjects) "正在读取项目…" else "该类型暂无已归档视频" },
                onClick = { showProjectPicker = true },
            )
            val settings = listOfNotNull(variants[variant].substringBefore('（').takeIf { kind == "dual" }, joinModeLabels[joinMode], speeds[speed])
            FoldoutPreference("拼接设置", summary = settings.joinToString(" · ")) {
                if (kind == "dual") ToolChoice("采样版本", variants, variant) { variant = it }
                ToolChoice("拼接方式", joinModeLabels, joinMode) { joinMode = it }
                ToolChoice("切片时的播放速度", speeds, speed) { speed = it }
            }
        }
        if (project.isNotEmpty()) {
            if (orderedClips.isNotEmpty()) item(key = "join-order") {
                SmallTitle("拼接顺序 · 已选 ${included.size}/${orderedClips.size}")
            }
            if (clips.isEmpty() || clipError != null) item {
                Text(clipError ?: if (loadingClips) "正在读取镜头…" else "这个项目没有符合条件的镜头", modifier = Modifier.padding(16.dp))
            }
            itemsIndexed(orderedClips, key = { _, clip -> "clip-${clip.getString("clip_id")}" }) { index, clip ->
                val id = clip.getString("clip_id")
                JoinClipCard(
                    clip = clip, index = index, lastIndex = orderedClips.lastIndex, checked = id !in excluded,
                    onCheckedChange = { checked -> excluded = ArrayList(if (checked) excluded - id else excluded + id) },
                    onMove = { to -> moveClip(index, to) },
                    modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = tween(UiTransitionMillis, easing = UiEasing)),
                )
            }
        }
        item { ToolAction("拼接成片（${included.size} 段）", included.isNotEmpty() && projects.any { it.name == project } && !loadingClips && !loadingProjects && projectError == null && clipError == null) {
            submit(JSONObject().put("project_name", project).put("asset_kind", kind).put("variant_policy", variants[variant])
                .put("join_mode", joinModes[joinMode]).put("clip_order", included.joinToString(","))
                .put("exclude_clips", excluded.joinToString(",")).put("playback_speed", speeds[speed]))
        } }
    }
    val projectPickerBackdrop = if (Store.blurMode == BackgroundBlur.Off) null else rememberLayerBackdrop()
    OverlayBottomSheet(
        show = showProjectPicker,
        modifier = Modifier.recordBackdrop(projectPickerBackdrop),
        title = "选择项目",
        onDismissRequest = { showProjectPicker = false },
        endAction = {
            IconButton(onClick = { showProjectPicker = false }, minHeight = 48.dp, minWidth = 48.dp) {
                Icon(MiuixIcons.Symbol.Close1.toImageVector(), contentDescription = "关闭", modifier = Modifier.size(20.dp))
            }
        },
    ) {
        CompositionLocalProvider(LocalMenuBackdrop provides projectPickerBackdrop) {
            NamePicker(
                choices = projects,
                selected = project,
                searchLabel = "搜索项目名称",
                emptyText = "该类型暂无已归档视频",
                onChoose = { name ->
                    project = name
                    showProjectPicker = false
                },
                modifier = Modifier.fillMaxWidth().height(ProjectPickerHeight),
                loading = loadingProjects,
                error = projectError,
                onRetry = { projectRetry++ },
                itemActions = { choice ->
                    DeleteAction(name = choice.name, summary = VideoProjectDeleteSummary, onDeleted = {
                        projects = projects.filterNot { it.name == choice.name }
                        if (project == choice.name) project = projects.firstOrNull()?.name.orEmpty()
                    }) { Store.deleteVideoProject(choice.name) }
                },
            )
        }
    }
}

@Composable
private fun JoinClipCard(
    clip: JSONObject,
    index: Int,
    lastIndex: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onMove: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val navigator = LocalNavigator.current
    val title = clipName(clip)
    val videoUrl = Store.api.absolute(clip.getString("join_video_url"))
    val cover = clip.optString("thumbnail_url").takeIf(String::isNotEmpty)?.let(Store.api::absolute)
    Panel(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VideoPoster(videoUrl, title, Modifier.weight(0.43f).aspectRatio(16f / 9f), fallbackCover = cover) {
                navigator.media(Output(id = clip.getString("clip_id"), filename = videoNameFromUrl(videoUrl),
                    video = true, sourceUrl = videoUrl, displayName = title))
            }
            Column(Modifier.weight(0.57f)) {
                CheckboxPreference(
                    title = title, summary = clip.optString("join_variant").ifBlank { null },
                    checked = checked, onCheckedChange = onCheckedChange, checkboxLocation = CheckboxLocation.End,
                    insideMargin = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                )
                Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(text = "上移", enabled = index > 0, onClick = { onMove(index - 1) }, minWidth = 48.dp, minHeight = 48.dp)
                    TextButton(text = "下移", enabled = index < lastIndex, onClick = { onMove(index + 1) }, minWidth = 48.dp, minHeight = 48.dp)
                }
            }
        }
    }
}

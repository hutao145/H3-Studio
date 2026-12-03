package com.h3.studio

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.FullScreen
import top.yukonga.miuix.kmp.icon.symbol.Next
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Video
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private val ACTIONS = listOf("new" to "新片段", "continue" to "接续上一段", "refine" to "提升已有片段画质")
private val VIDEO_RATIOS = listOf(
    Triple("16:9", "竖", "竖屏 9:16"), Triple("16:9", "横", "横屏 16:9"), Triple("1:1", "横", "方图 1:1"),
    Triple("4:3", "竖", "竖屏 3:4"), Triple("4:3", "横", "横屏 4:3"),
)

@Composable
fun CreateWorkspace(bottomBarHeight: Dp) {
    val mode = Store.mode
    val modeIndex = MODES.indexOf(mode)
    val states = MODES.map { rememberLazyListState() }
    val behaviors = MODES.map { MiuixScrollBehavior() }
    val focus = LocalFocusManager.current
    val pages = rememberSaveableStateHolder()
    val backdrop = rememberPageBackdrop()
    val keyboardVisible = WindowInsets.isImeVisible
    val compact = LocalConfiguration.current.screenHeightDp < 500 || keyboardVisible
    // Both floating glass bars sample the scrolling content behind them.
    val drawUnderGlass = Store.bottomBarStyle != BottomBarStyle.Classic && Store.blurMode != BackgroundBlur.Off && !keyboardVisible
    val density = LocalDensity.current
    var generateHeight by remember(density) { mutableStateOf(0.dp) }
    val controlsHeight = bottomBarHeight + generateHeight
    LaunchedEffect(mode) { focus.clearFocus() }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            H3TopAppBar(
                title = "创作", subtitle = if (compact) "" else Store.connectionStatus,
                expandable = !compact, scrollBehavior = behaviors[modeIndex],
                backdrop = backdrop, isContentScrolled = states[modeIndex].canScrollBackward,
                bottomContent = {
                    H3ModeBar(
                        selectedIndex = modeIndex,
                        onSelect = { if (it != modeIndex) Store.switchMode(MODES[it]) },
                        backdrop = backdrop,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
                    )
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = mode,
                modifier = Modifier.fillMaxSize().padding(bottom = if (drawUnderGlass) 0.dp else controlsHeight)
                    .recordBackdrop(backdrop),
                transitionSpec = {
                    val direction = if (MODES.indexOf(targetState) > MODES.indexOf(initialState)) 1 else -1
                    (slideInHorizontally(tween(UiTransitionMillis, easing = UiEasing)) { direction * it / 8 } + fadeIn(tween(UiFadeMillis)))
                        .togetherWith(slideOutHorizontally(tween(UiTransitionMillis, easing = UiEasing)) { -direction * it / 8 } + fadeOut(tween(UiFadeMillis)))
                        .using(null)
                },
                label = "creation-mode",
            ) { shownMode ->
                pages.SaveableStateProvider(shownMode) {
                    val index = MODES.indexOf(shownMode)
                    LazyColumn(
                        state = states[index],
                        modifier = Modifier.fillMaxSize().scrollEndHaptic().overScrollVertical()
                            .nestedScroll(behaviors[index].nestedScrollConnection),
                        contentPadding = PaddingValues(
                            top = padding.calculateTopPadding() + 4.dp,
                            bottom = 16.dp + if (drawUnderGlass) controlsHeight else 0.dp,
                        ),
                        overscrollEffect = null,
                    ) { createPage(shownMode) }
                }
            }
            GenerateBar(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottomBarHeight)
                    .onSizeChanged { generateHeight = with(density) { it.height.toDp() } },
            )
        }
    }
}

fun LazyListScope.createPage(mode: String) {
    val f = Store.form(mode)
    val image = mode == "image"
    val motion = mode == "motion"
    val refine = !image && f.optString("action") == "refine"
    if (!image) {
        section(null, "project") {
            ArrowPreference(
                title = "项目", onClick = { Ui.open("project") },
                endActions = {
                    Text(f.optString("project"), style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp))
                },
            )
            val action = f.optString("action")
            H3DropdownPreference(
                items = ACTIONS.map { it.second },
                selectedIndex = ACTIONS.indexOfFirst { it.first == action },
                title = "本次生成",
                onSelectedIndexChange = { index ->
                    Store.edit(mode) { put("action", ACTIONS[index].first).put("refine", "").put("revision", "") }
                    if (index == 2) Ui.open("clips")
                },
            )
            if (action != "new") {
                val id = if (action == "refine") f.optString("refine") else f.optString("selection")
                val clip = Store.clips.firstOrNull { it.optString("clip_id") == id }
                ArrowPreference(
                    title = if (action == "refine") "要提升的片段" else "接在哪段后面",
                    summary = clip?.let { clipName(it) } ?: if (action == "refine") "请选择" else "最新片段",
                    onClick = { Ui.open("clips") },
                )
            }
        }
    }
    if (mode == "video") section("视频工具", "video-tools") {
        val navigator = LocalNavigator.current
        ArrowPreference(title = "视频裁切", onClick = { navigator.open(AppPage.VideoCut) })
        ArrowPreference(title = "长视频拼接", onClick = { navigator.open(AppPage.VideoJoin) })
    }
    if (!refine) {
        if (motion) item(key = "motion") { MotionAssets(mode) }
        item(key = "prompt") { PromptCard(mode) }
        if (!motion) item(key = "refs") { References(mode) }
        item(key = "settings") {
            var expanded by rememberSaveable(mode) { mutableStateOf(mode == "image") }
            val rotation by animateFloatAsState(if (expanded) -90f else 90f, tween(UiTransitionMillis, easing = UiEasing), label = "parameter-chevron")
            Panel(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp), insideMargin = PaddingValues(0.dp)) {
                BasicComponent(
                    title = "生成参数",
                    summary = if (expanded) null else f.optString("ratio").substringBefore(" ") + " · " + f.optDouble("mp").mpLabel(),
                    onClick = { expanded = !expanded },
                    endActions = {
                        Icon(
                            MiuixIcons.Symbol.Next.toImageVector(),
                            contentDescription = if (expanded) "收起" else "展开",
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = rotation },
                        )
                    },
                )
                AnimatedVisibility(
                    visible = expanded,
                    enter = expandVertically(tween(UiTransitionMillis, easing = UiEasing)) + fadeIn(tween(UiFadeMillis)),
                    exit = shrinkVertically(tween(UiTransitionMillis, easing = UiEasing)) + fadeOut(tween(UiFadeMillis)),
                ) { Column { Settings(mode) } }
            }
        }
    }
}
@Composable
private fun MotionAssets(mode: String) {
    val f = Store.form(mode)
    val video = f.cards("videos").firstOrNull { !it.optBoolean("skip") }
    val images = f.cards("images").filter { !it.optBoolean("skip") }
    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile(
            label = "动作视频",
            image = video?.optJSONObject("view")?.optString("cover_url")?.takeIf { it.isNotEmpty() }?.let { Store.api.absolute(it) },
            icon = MiuixIcons.Symbol.Video.toImageVector(),
            caption = video?.optString("name"),
            height = 120.dp,
            modifier = Modifier.weight(1f),
            onClick = { if (video == null) Ui.open("source:video") else Ui.open("card:videos:${f.cards("videos").indexOf(video)}") },
        )
        Tile(
            label = "角色图片",
            image = images.firstOrNull()?.let { Store.api.thumb(it) },
            icon = MiuixIcons.Symbol.Image.toImageVector(),
            caption = if (images.size > 1) "${images.size} 张图片" else images.firstOrNull()?.optString("name"),
            height = 120.dp,
            modifier = Modifier.weight(1f),
            onClick = { if (images.isEmpty()) Ui.open("source:image") else Ui.open("refs") },
        )
    }
}

@Composable
private fun PromptCard(mode: String) {
    val navigator = LocalNavigator.current
    val f = Store.form(mode)
    Panel(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp), insideMargin = PaddingValues(4.dp)) {
        TextField(
            value = f.optString("prompt"),
            onValueChange = { text -> Store.edit(mode) { put("prompt", text) } },
            label = if (mode == "motion") "动作描述" else "画面描述",
            colors = TextFieldDefaults.textFieldColors(backgroundColor = Color.Transparent),
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                text = "引用素材", onClick = { Ui.open("tokens") },
                minHeight = 40.dp, insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                textStyle = MiuixTheme.textStyles.body2,
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { Ui.open("clear") }, enabled = f.optString("prompt").isNotBlank(), minHeight = 48.dp, minWidth = 48.dp) {
                Icon(MiuixIcons.Symbol.Delete.toImageVector(), contentDescription = "清空描述", modifier = Modifier.size(20.dp),
                    tint = if (f.optString("prompt").isBlank()) MiuixTheme.colorScheme.disabledOnSecondaryVariant else MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            IconButton(onClick = { navigator.open(AppPage.Prompt) }, minHeight = 48.dp, minWidth = 48.dp) {
                Icon(MiuixIcons.Symbol.FullScreen.toImageVector(), contentDescription = "展开编辑", modifier = Modifier.size(20.dp))
            }
        }
        if (mode == "motion" || mode == "image") ArrowPreference(
            title = "提示词参考", onClick = { navigator.open(PromptReferencesPage(mode)) },
        )
    }
}

@Composable
private fun References(mode: String) {
    val f = Store.form(mode)
    val image = mode == "image"
    val cards = f.cards("images").mapIndexed { i, c -> Triple("images", i, c) } +
        if (image) emptyList() else f.cards("videos").mapIndexed { index, card -> Triple("videos", index, card) } +
            f.cards("audios").mapIndexed { index, card -> Triple("audios", index, card) }
    if (cards.isEmpty()) {
        Panel(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp), insideMargin = PaddingValues(0.dp)) {
            ArrowPreference(
                title = if (image) "添加参考图片" else "添加参考素材",
                onClick = { Ui.open(if (image) "source:image" else "source:any") },
            )
        }
        return
    }
    SmallTitle(if (image) "参考图片" else "参考素材")
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(cards) { _, (key, index, card) ->
            val url = if (key == "images") Store.api.thumb(card)
            else card.optJSONObject("view")?.optString("cover_url")?.let { Store.api.absolute(it) }
            Tile(
                label = card.optString("name"),
                image = url,
                icon = when (key) {
                    "images" -> MiuixIcons.Symbol.Image.toImageVector()
                    "audios" -> MiuixIcons.Symbol.Music1.toImageVector()
                    else -> MiuixIcons.Symbol.Video.toImageVector()
                },
                caption = if (card.optBoolean("skip")) "未使用" else (when (key) { "images" -> "图片"; "audios" -> "音频"; else -> "视频" }) + " ${index + 1}",
                height = 104.dp,
                modifier = Modifier.width(104.dp),
                onClick = { Ui.open("card:$key:$index") },
            )
        }
        item {
            Tile(
                label = "添加",
                image = null,
                icon = MiuixIcons.Symbol.Add.toImageVector(),
                height = 104.dp,
                modifier = Modifier.width(104.dp),
                onClick = { Ui.open(if (image) "source:image" else "source:any") },
            )
        }
    }
}

@Composable
private fun Settings(mode: String) {
    val navigator = LocalNavigator.current
    val f = Store.form(mode)
    val image = mode == "image"
    val motion = mode == "motion"
    if (image) {
        val ratios = Store.templates.getJSONObject("image").getJSONArray("ratios").let { a -> List(a.length()) { a.getString(it) } }
        H3DropdownPreference(
            items = ratios.map { it.substringBefore(" ") },
            selectedIndex = ratios.indexOf(f.optString("ratio")).coerceAtLeast(0),
            title = "画面比例",
            onSelectedIndexChange = { i -> Store.edit(mode) { put("ratio", ratios[i]) } },
        )
    } else {
        val current = VIDEO_RATIOS.indexOfFirst { it.first == f.optString("ratio") && it.second == f.optString("orientation") }
        H3DropdownPreference(
            items = VIDEO_RATIOS.map { it.third },
            selectedIndex = current.coerceAtLeast(0),
            title = "画面比例",
            summary = if (current < 0) f.optString("ratio") + " · " + f.optString("orientation") else null,
            showValue = current >= 0,
            onSelectedIndexChange = { i -> Store.edit(mode) { put("ratio", VIDEO_RATIOS[i].first).put("orientation", VIDEO_RATIOS[i].second) } },
        )
    }
    val sizes = if (image) listOf(0.5, 1.0, 2.0) else listOf(0.2, 0.4, 0.8)
    val mp = f.optDouble("mp")
    val sizeOptions = if (sizes.any { it == mp }) sizes else sizes + mp
    H3DropdownPreference(
        items = sizeOptions.map { it.mpLabel() },
        selectedIndex = sizeOptions.indexOf(mp),
        title = "画质",
        onSelectedIndexChange = { i -> Store.edit(mode) { put("mp", sizeOptions[i]) } },
    )
    if (image) {
        SwitchPreference(checked = f.optBoolean("optimize", true), onCheckedChange = { v -> Store.edit(mode) { put("optimize", v) } }, title = "自动优化描述")
    } else {
        if (!motion) {
            val seconds = listOf(4.0, 8.0, 12.0)
            val now = f.optDouble("seconds")
            val options = if (seconds.contains(now)) seconds else seconds + now
            H3DropdownPreference(
                items = listOf("跟随参考视频") + options.map { "${it.toInt()} 秒" },
                selectedIndex = if (f.optBoolean("follow")) 0 else options.indexOf(now) + 1,
                title = "时长",
                onSelectedIndexChange = { i ->
                    Store.edit(mode) { if (i == 0) put("follow", true) else put("follow", false).put("seconds", options[i - 1]) }
                },
            )
        }
        H3DropdownPreference(
            items = listOf(if (motion) "一采预览" else "预览草稿", "完整成片"),
            selectedIndex = if (f.optBoolean("draft")) 0 else 1,
            title = "生成方式",
            onSelectedIndexChange = { i -> Store.edit(mode) { put("draft", i == 0) } },
        )
        if (motion) {
            SwitchPreference(checked = f.optBoolean("keepAudio", true), onCheckedChange = { v -> Store.edit(mode) { put("keepAudio", v) } }, title = "保留视频原声")
        }
    }
    ArrowPreference(title = "高级设置", onClick = { navigator.open(AppPage.Advanced) })
}

@Composable
private fun GenerateBar(modifier: Modifier) {
    val f = Store.form()
    val label = when {
        Store.uploading -> "正在上传…"
        Store.busy -> "正在提交…"
        !Store.connected -> "等待连接电脑"
        Store.mode == "image" -> "生成图片"
        f.optString("action") == "refine" -> "提升画质"
        f.optBoolean("draft") -> if (Store.mode == "motion") "生成一采预览" else "生成预览草稿"
        f.optString("action") == "continue" -> "接着生成"
        Store.mode == "motion" -> "开始动作迁移"
        else -> "生成视频"
    }
    Button(
        onClick = { Store.generate() },
        enabled = Store.connected && !Store.busy && !Store.uploading,
        colors = ButtonDefaults.buttonColorsPrimary(),
        minHeight = 52.dp,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        AnimatedContent(
            targetState = label,
            transitionSpec = { fadeIn(tween(UiFadeMillis)) togetherWith fadeOut(tween(UiFadeMillis)) },
            label = "generate-label",
        ) { text -> Text(text, style = MiuixTheme.textStyles.button) }
    }
}

fun clipName(clip: org.json.JSONObject) =
    clip.optString("shot_tag").ifEmpty { "视频片段" }.replace(Regex("^Shot\\s*(\\d+)$", RegexOption.IGNORE_CASE), "片段 $1")

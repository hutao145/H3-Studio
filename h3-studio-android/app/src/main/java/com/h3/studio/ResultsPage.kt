package com.h3.studio

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
internal fun ResultsRefreshAction() {
    val projects = LocalResultsProjects.current
    val refreshing = Store.refreshing
    val showProgress by produceState(false, refreshing) {
        if (refreshing) delay(180)
        value = refreshing
    }
    val tint = MiuixTheme.colorScheme.onSurface
    IconButton(
        onClick = { Store.refresh(); projects.refresh() },
        enabled = !refreshing,
        modifier = Modifier.size(48.dp).semantics {
            role = Role.Button
            contentDescription = "刷新作品"
            if (refreshing) {
                stateDescription = "正在刷新"
                disabled()
            }
        },
    ) {
        Crossfade(targetState = showProgress, animationSpec = tween(UiFadeMillis), label = "results-refresh") { busy ->
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                if (busy) {
                    InfiniteProgressIndicator(color = tint, size = 20.dp)
                } else {
                    Icon(
                        MiuixIcons.Symbol.Refresh.toImageVector(), contentDescription = null,
                        tint = tint, modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
fun ResultsPage(bottomBarHeight: Dp) {
    val backdrop = rememberPageBackdrop()
    val behavior = MiuixScrollBehavior()
    val navigator = LocalNavigator.current
    val previewId = Store.previewPromptId ?: Store.runningId
    var showRemoved by rememberSaveable(Store.server) { mutableStateOf(false) }
    val visibleState = rememberLazyGridState()
    val removedState = rememberLazyGridState()
    val removedCount = Store.outputs.count { it.second.resultKey in Store.hiddenOutputKeys }
    val outputs = Store.outputs.filter { (it.second.resultKey in Store.hiddenOutputKeys) == showRemoved }
    val state = if (showRemoved) removedState else visibleState
    Scaffold(
        topBar = {
            H3TopAppBar(
                title = "作品", backdrop = backdrop, scrollBehavior = behavior,
                isContentScrolled = state.canScrollBackward,
                actions = { ResultsRefreshAction() },
            )
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(if (Store.resultDensity == 1) 104.dp else 156.dp),
            state = state,
            modifier = Modifier.fillMaxSize().recordBackdrop(backdrop).scrollEndHaptic().overScrollVertical()
                .nestedScroll(behavior.nestedScrollConnection),
            contentPadding = PaddingValues(start = 16.dp, top = padding.calculateTopPadding() + 8.dp, end = 16.dp, bottom = bottomBarHeight + 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            overscrollEffect = null,
        ) {
            if (Store.running > 0 || Store.previewPromptId != null || Store.pending.isNotEmpty()) {
                item(key = "queue", span = { GridItemSpan(maxLineSpan) }) {
                    Panel(insideMargin = PaddingValues(0.dp)) {
                        if (Store.running > 0 || Store.previewPromptId != null) {
                            val progress by animateFloatAsState(Store.progress ?: 0f, tween(UiTransitionMillis, easing = UiEasing), label = "generation-progress")
                            Text("正在生成" + (Store.progress?.let { " · ${Math.round(it * 100)}%" } ?: ""),
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp))
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(16.dp))
                            previewId?.let { id ->
                                ArrowPreference(title = "生成预览", onClick = { navigator.open(GenerationPreviewPage(id)) })
                            }
                            ArrowPreference(title = "停止当前任务", onClick = { Ui.open("stop") })
                        }
                        Store.pending.forEachIndexed { index, id ->
                            ArrowPreference(title = "等待生成 ${index + 1}", summary = "点按取消", onClick = { Store.cancel(id) })
                        }
                    }
                }
            }
            item(key = "project-clips", span = { GridItemSpan(maxLineSpan) }) {
                Panel(insideMargin = PaddingValues(0.dp)) { ResultsProjectEntry() }
            }
            item(key = "filter", span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text((if (showRemoved) "已移除" else "最近作品") + " · ${outputs.size}",
                            style = MiuixTheme.textStyles.subtitle, modifier = Modifier.weight(1f))
                        if (showRemoved || removedCount > 0) TextButton(
                            text = if (showRemoved) "返回作品" else "已移除 $removedCount",
                            onClick = { showRemoved = !showRemoved }, minHeight = 40.dp,
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            textStyle = MiuixTheme.textStyles.body2,
                        )
                    }
                    if (showRemoved) Text("仅隐藏手机作品，电脑原文件保留。这里显示电脑历史中仍可读取的作品。",
                        style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 8.dp))
                }
            }
            if (outputs.isEmpty()) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    Text(if (showRemoved) "暂无已移除作品" else "暂无作品",
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            items(outputs, key = { it.second.resultKey }) { (mode, output) ->
                ResultCard(mode, output, showRemoved, Modifier.animateItem())
            }
        }
    }
}

@Composable
private fun ResultCard(mode: String, output: Output, removed: Boolean, modifier: Modifier = Modifier) {
    val navigator = LocalNavigator.current
    fun actions() {
        Store.selectedOutput = output
        Ui.open("output-actions")
    }
    Panel(modifier = modifier, insideMargin = PaddingValues(8.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                .clickable { if (output.error != null) actions() else navigator.media(output) },
            contentAlignment = Alignment.Center,
        ) {
            if (output.error != null) {
                Text(output.error, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.error,
                    maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(12.dp))
            } else {
                val image = if (output.video) output.thumbnail.takeIf { it.isNotBlank() }?.let { Store.api.absolute(it) }
                    else Store.mediaUrl(output)
                if (image != null) AsyncImage(
                    model = image, contentDescription = output.filename,
                    contentScale = if (Store.cropThumbnails) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                ) else Icon(MiuixIcons.Symbol.Image.toImageVector(), contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                if (output.video) Box(Modifier.size(40.dp).background(Color.Black.copy(alpha = 0.4f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(MiuixIcons.Symbol.Play.toImageVector(), contentDescription = "播放视频", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val title = if (output.error != null) "生成失败" else if (mode == "image") "图片" else output.stage
            Text(title, style = MiuixTheme.textStyles.body2, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 4.dp))
            TextButton(
                text = if (removed) "恢复" else "更多",
                onClick = { if (removed) Store.restoreOutput(output) else actions() },
                minWidth = 48.dp, minHeight = 48.dp,
                insideMargin = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                textStyle = MiuixTheme.textStyles.body2,
            )
        }
    }
}

@Composable
fun OutputActions() {
    val navigator = LocalNavigator.current
    val output = Store.selectedOutput ?: return
    if (output.error != null) {
        Text(output.error, color = MiuixTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
    } else {
        Text(output.filename, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(12.dp))
        ArrowPreference(title = if (output.video) "播放视频" else "查看大图", onClick = { navigator.media(output) })
        ArrowPreference(title = "保存到手机", onClick = { Store.save(output); Ui.close() })
        if (!output.video && !output.audio) ArrowPreference(title = "用作参考图", onClick = {
            Store.addImages(Store.mode, listOf(JSONObject().put("filename", output.filename)
                .put("subfolder", output.subfolder).put("type", output.type).put("name", output.filename)))
            Store.message = "已添加到参考图片"
            Ui.close()
        })
    }
    val removed = output.resultKey in Store.hiddenOutputKeys
    ArrowPreference(title = if (removed) "恢复到作品页" else "从作品页移除",
        summary = if (removed) null else "不删除电脑原文件，可在「已移除」中恢复", onClick = {
            if (removed) Store.restoreOutput(output) else Store.hideOutput(output)
            Ui.close()
        })
    if (output.error == null) DeleteAction(
        name = output.filename,
        summary = if (output.clipId.isNotBlank()) "将删除电脑上的整个项目片段，包括一采、二采视频及接续缓存，无法恢复。手机已保存的副本保留。"
            else "将删除电脑上的此作品文件，并清除对应的历史输出记录，无法恢复。手机已保存的副本保留。",
        enabled = output.type in listOf("output", "temp"),
        onDeleted = { Ui.close() },
    ) { Store.deleteOutput(output) }
}

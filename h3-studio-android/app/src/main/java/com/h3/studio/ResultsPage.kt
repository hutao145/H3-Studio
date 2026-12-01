package com.h3.studio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import coil.compose.AsyncImage
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

fun LazyListScope.resultsPage() {
    if (Store.running > 0 || Store.pending.isNotEmpty()) {
        section("队列", "queue") {
            if (Store.running > 0) {
                val progress by animateFloatAsState(Store.progress ?: 0f, tween(UiTransitionMillis, easing = UiEasing), label = "generation-progress")
                Text(
                    "正在生成" + (Store.progress?.let { " · ${Math.round(it * 100)}%" } ?: ""),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                )
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
                ArrowPreference(title = "停止当前任务", onClick = { Ui.open("stop") })
            }
            Store.pending.forEachIndexed { i, id ->
                ArrowPreference(title = "等待生成 ${i + 1}", summary = "点按取消", onClick = { Store.cancel(id) })
            }
        }
    }
    val outputs = Store.outputs
    if (outputs.isEmpty()) {
        item(key = "empty") {
            Text(
                "暂无作品",
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.fillMaxWidth().padding(48.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
    if (Store.mode != "image") {
        section("项目片段", "project-clips") {
            ArrowPreference(title = Store.form().optString("project"), summary = "${Store.clips.size} 个片段", onClick = { Ui.open("browse-clips") })
        }
    }
    items(outputs, key = { (_, output) -> listOf(output.id, output.subfolder, output.filename, output.type, output.error).joinToString("|") }) { (mode, output) ->
        Panel(modifier = Modifier.animateItem().padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text(
                MODE_NAMES[MODES.indexOf(mode)] + " · " + (if (output.error != null) "生成失败" else output.stage),
                style = MiuixTheme.textStyles.title4,
            )
            if (output.error != null) {
                Text(output.error, color = MiuixTheme.colorScheme.error, style = MiuixTheme.textStyles.body2, modifier = Modifier.padding(top = 8.dp))
                return@Panel
            }
            val url = Store.api.view(output.filename, output.subfolder, output.type)
            Box(
                Modifier.fillMaxWidth().padding(vertical = 12.dp).clip(RoundedCornerShape(12.dp)),
            ) {
                if (output.video) {
                    Tile(
                        label = "播放视频",
                        image = output.thumbnail.takeIf { it.isNotBlank() }?.let { Store.api.absolute(it) },
                        caption = "播放视频",
                        icon = MiuixIcons.Symbol.Play.toImageVector(),
                        height = 180.dp,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { Store.previewOutput = output },
                    )
                } else {
                    AsyncImage(
                        model = url,
                        contentDescription = output.filename,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)
                            .clickable { Store.previewOutput = output },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(text = "保存", onClick = { Store.save(output) })
                if (!output.video) {
                    TextButton(text = "用作参考图", onClick = {
                        Store.addImages(Store.mode, listOf(org.json.JSONObject().put("filename", output.filename)
                            .put("subfolder", output.subfolder).put("type", output.type).put("name", output.filename)))
                        Store.message = "已添加到参考图片"
                    })
                }
            }
        }
    }
}

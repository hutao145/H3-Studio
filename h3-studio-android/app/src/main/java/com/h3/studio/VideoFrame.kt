package com.h3.studio

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.round

internal const val CustomVideoRatio = "自定义"
// Workflow nodes take a landscape ratio key and a separate orientation, including for portrait shots.
private val presets = listOf("1:1", "5:4", "4:3", "3:2", "16:9", "1.85:1", "2:1", "21:9", "2.39:1", CustomVideoRatio)

internal fun String.orientedRatio(portrait: Boolean) =
    if (portrait && this != CustomVideoRatio) "${substringAfter(':')}:${substringBefore(':')}" else this

internal fun JSONObject.videoFrameLabel(): String {
    val ratio = getString("ratio")
    val portrait = getString("orientation") == "竖"
    return when (ratio) {
        CustomVideoRatio -> "自定义 ${getInt("customWidth").framePixels()} × ${getInt("customHeight").framePixels()}"
        "1:1" -> "方形 1:1"
        else -> "${if (portrait) "竖屏" else "横屏"} ${ratio.orientedRatio(portrait)}"
    }
}

private fun Double.secondsLabel() = "${toString().removeSuffix(".0")} 秒"
private fun draftLabel(mode: String) = if (mode == "motion") "一采预览" else "预览草稿"

@Composable
internal fun VideoGenerationPreference(mode: String, form: JSONObject) {
    val summary = buildList {
        add(form.videoFrameLabel())
        if (form.getString("ratio") != CustomVideoRatio) add(form.getDouble("mp").mpLabel())
        if (mode == "video") add(if (form.getBoolean("follow")) "跟随参考视频" else form.getDouble("seconds").secondsLabel())
        add(if (form.getBoolean("draft")) draftLabel(mode) else "完整成片")
    }.joinToString(" · ")
    ArrowPreference(title = "生成参数", summary = summary, onClick = { Ui.open("generation:$mode") })
}

@Composable
internal fun VideoGenerationSheet(mode: String) {
    val form = Store.form(mode)
    val motion = mode == "motion"
    var mp by rememberSaveable { mutableStateOf(form.getDouble("mp")) }
    var seconds by rememberSaveable { mutableStateOf(form.getDouble("seconds")) }
    var follow by rememberSaveable { mutableStateOf(form.getBoolean("follow")) }
    var draft by rememberSaveable { mutableStateOf(form.getBoolean("draft")) }
    var keepAudio by rememberSaveable { mutableStateOf(form.optBoolean("keepAudio", true)) }
    var ratio by rememberSaveable { mutableStateOf(form.getString("ratio")) }
    var width by rememberSaveable { mutableStateOf(form.getInt("customWidth").toString()) }
    var height by rememberSaveable { mutableStateOf(form.getInt("customHeight").toString()) }
    var tabPortrait by rememberSaveable { mutableStateOf(form.getString("orientation") == "竖") }
    val w = width.toIntOrNull()
    val h = height.toIntOrNull()
    val custom = ratio == CustomVideoRatio
    val portrait = if (custom && w != null && h != null && w != h) w < h else tabPortrait
    val pixels = if (w != null && h != null && w in 64..8192 && h in 64..8192) w.framePixels() to h.framePixels() else null
    fun orientDimensions(toPortrait: Boolean) {
        if (w != null && h != null && w != h && (w < h) != toPortrait) {
            val oldWidth = width
            width = height
            height = oldWidth
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TabRowWithContour(tabs = listOf("横屏", "竖屏"), selectedTabIndex = if (portrait) 1 else 0,
                onTabSelected = { index ->
                    tabPortrait = index == 1
                    if (custom) orientDimensions(tabPortrait)
                })
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val gap = 6.dp
                val columns = ((maxWidth + gap) / (60.dp * LocalDensity.current.fontScale + gap)).toInt().coerceIn(2, 5)
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    presets.chunked(columns).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            row.forEach { key ->
                                FrameTile(key.orientedRatio(portrait), selected = ratio == key, modifier = Modifier.weight(1f)) {
                                    tabPortrait = portrait
                                    if (key == CustomVideoRatio && !custom) orientDimensions(portrait)
                                    ratio = key
                                }
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            if (custom) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DimensionField("宽（像素）", width, { width = it }, Modifier.weight(1f))
                    DimensionField("高（像素）", height, { height = it }, Modifier.weight(1f))
                }
                val hint = when {
                    pixels == null -> "宽和高均为 64–8192 像素"
                    pixels.first != w || pixels.second != h -> "按 32 像素对齐：${pixels.first} × ${pixels.second}"
                    else -> null
                }
                if (hint != null) Text(hint, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            Column {
                if (!custom) {
                    val sizes = (listOf(0.2, 0.4, 0.8) + form.getDouble("mp")).distinct()
                    H3DropdownPreference(title = "画质", items = sizes.map { it.mpLabel() }, selectedIndex = sizes.indexOf(mp),
                        onSelectedIndexChange = { mp = sizes[it] })
                }
                if (!motion) {
                    val times = (listOf(4.0, 8.0, 12.0) + form.getDouble("seconds")).distinct()
                    H3DropdownPreference(title = "时长", items = listOf("跟随参考视频") + times.map { it.secondsLabel() },
                        selectedIndex = if (follow) 0 else times.indexOf(seconds) + 1,
                        onSelectedIndexChange = { i -> follow = i == 0; if (i > 0) seconds = times[i - 1] })
                }
                H3DropdownPreference(title = "生成方式", items = listOf(draftLabel(mode), "完整成片"),
                    selectedIndex = if (draft) 0 else 1, onSelectedIndexChange = { draft = it == 0 })
                if (motion) SwitchPreference(title = "保留视频原声", checked = keepAudio, onCheckedChange = { keepAudio = it })
            }
        }
        TextButton(text = "确定", enabled = !custom || pixels != null, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.textButtonColorsPrimary(), onClick = {
                Store.edit(mode) {
                    put("ratio", ratio).put("orientation", if (portrait) "竖" else "横").put("draft", draft)
                    if (!custom) put("mp", mp)
                    if (motion) put("keepAudio", keepAudio) else put("follow", follow).put("seconds", seconds)
                    if (custom && pixels != null) put("customWidth", pixels.first).put("customHeight", pixels.second)
                }
                Ui.close()
            })
    }
}

private fun Int.framePixels() = round(this / 32.0).toInt() * 32

@Composable
private fun DimensionField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier) {
    TextField(value = value, onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) onChange(it) },
        label = label, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = modifier)
}

@Composable
private fun FrameTile(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val ink = if (selected) colors.onTertiaryContainer else colors.onSurfaceSecondary
    Column(modifier.clip(shape).background(if (selected) colors.tertiaryContainer else colors.secondaryVariant)
        .then(if (selected) Modifier.border(1.dp, ink, shape) else Modifier)
        .selectable(selected, role = Role.RadioButton, onClick = onClick).heightIn(min = 60.dp).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
        val aspect = if (label == CustomVideoRatio) 1f else label.substringBefore(':').toFloat() / label.substringAfter(':').toFloat()
        FrameOutline(aspect, ink, dashed = label == CustomVideoRatio)
        Text(label, style = MiuixTheme.textStyles.footnote1, color = ink, maxLines = 1)
    }
}

@Composable
private fun FrameOutline(aspect: Float, color: Color, dashed: Boolean) {
    Canvas(Modifier.size(32.dp, 22.dp)) {
        val w = minOf(28.dp.toPx(), 18.dp.toPx() * aspect)
        val h = w / aspect
        drawRoundRect(color, topLeft = Offset((size.width - w) / 2f, (size.height - h) / 2f),
            size = Size(w, h), cornerRadius = CornerRadius(2.dp.toPx()),
            style = Stroke(width = 1.3.dp.toPx(), pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())) else null))
    }
}

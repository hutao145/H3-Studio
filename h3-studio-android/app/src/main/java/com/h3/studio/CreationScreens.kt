package com.h3.studio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
fun AdvancedScreen() {
    val navigator = LocalNavigator.current
    val mode = Store.mode
    val form = Store.form(mode)
    val video = mode != "image"
    SecondaryPage("${MODE_NAMES[MODES.indexOf(mode)]} · 高级设置") {
        section("随机性", "seed") {
            SwitchPreference(checked = form.optBoolean("random", true), onCheckedChange = { value -> Store.edit(mode) { put("random", value) } }, title = "随机种子")
            if (!form.optBoolean("random", true)) Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                NumberField("固定种子", form.optString("seed")) { value -> value.toLongOrNull()?.let { Store.edit(mode) { put("seed", it) } } }
            }
        }
        section("画面", "size") {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                NumberField("参考图像素量（百万）", form.optString("refMP")) { value -> value.toDoubleOrNull()?.let { Store.edit(mode) { put("refMP", it) } } }
                NumberField("画面像素量（百万）", form.optString("mp")) { value -> value.toDoubleOrNull()?.let { Store.edit(mode) { put("mp", it) } } }
            }
            if (video) {
                val ratios = listOf("1:1", "5:4", "4:3", "3:2", "16:9", "1.85:1", "2:1", "21:9", "2.39:1", "自定义")
                H3DropdownPreference(items = ratios, selectedIndex = ratios.indexOf(form.optString("ratio")).coerceAtLeast(0), title = "画面比例",
                    onSelectedIndexChange = { index -> Store.edit(mode) { put("ratio", ratios[index]) } })
                H3DropdownPreference(items = listOf("横屏", "竖屏"), selectedIndex = if (form.optString("orientation") == "竖") 1 else 0, title = "方向",
                    onSelectedIndexChange = { index -> Store.edit(mode) { put("orientation", if (index == 1) "竖" else "横") } })
                if (form.optString("ratio") == "自定义") Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                    NumberField("宽度（像素）", form.optString("customWidth")) { value -> value.toIntOrNull()?.let { Store.edit(mode) { put("customWidth", it) } } }
                    NumberField("高度（像素）", form.optString("customHeight")) { value -> value.toIntOrNull()?.let { Store.edit(mode) { put("customHeight", it) } } }
                }
            }
        }
        if (video) {
            section("采样与画质", "sampling") {
                Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                    NumberField("成片放大倍率", form.optString("upscale")) { value -> value.toDoubleOrNull()?.let { Store.edit(mode) { put("upscale", it) } } }
                    NumberField("草稿采样步数", form.optString("first")) { value -> value.toIntOrNull()?.let { Store.edit(mode) { put("first", it) } } }
                    NumberField("细化采样步数", form.optString("second")) { value -> value.toIntOrNull()?.let { Store.edit(mode) { put("second", it) } } }
                }
            }
            section("接续", "continuation") {
                val contextFrames = listOf("5", "22", "39", "56")
                H3DropdownPreference(items = contextFrames.map { "$it 帧" }, selectedIndex = contextFrames.indexOf(form.optString("context")).coerceAtLeast(0), title = "接续参考帧数",
                    onSelectedIndexChange = { index -> Store.edit(mode) { put("context", contextFrames[index]) } })
                if (mode == "video") {
                    SwitchPreference(checked = form.optBoolean("audioContext"), onCheckedChange = { value -> Store.edit(mode) { put("audioContext", value) } }, title = "同时接续声音")
                    if (form.optBoolean("audioContext")) Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                        NumberField("声音接续帧数", form.optString("audioFrames")) { value -> value.toIntOrNull()?.let { Store.edit(mode) { put("audioFrames", it) } } }
                    }
                    SwitchPreference(checked = form.optBoolean("pad"), onCheckedChange = { value -> Store.edit(mode) { put("pad", value) } }, title = "保留参考视频结尾")
                }
            }
            if (mode == "video") section("时长", "duration") {
                SwitchPreference(title = "跟随参考视频", checked = form.optBoolean("follow"), onCheckedChange = { value -> Store.edit(mode) { put("follow", value) } })
                if (!form.optBoolean("follow")) Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                    NumberField("时长（秒）", form.optString("seconds")) { value -> value.toDoubleOrNull()?.let { Store.edit(mode) { put("seconds", it) } } }
                }
            }
        }
        section("风格", "loras") {
            ArrowPreference(title = "风格模型（LoRA）", summary = "${form.cards("loras").size} 个", onClick = { navigator.open(AppPage.Loras) })
        }
        if (mode == "motion") section("二采细节", "detail-prompt") {
            TextField(value = form.optString("detailPrompt"), onValueChange = { text -> Store.edit(mode) { put("detailPrompt", text) } },
                label = "细节描述", minLines = 4, maxLines = 10, modifier = Modifier.fillMaxWidth().padding(12.dp))
        }
    }
}

@Composable
fun PromptScreen() {
    val mode = Store.mode
    val navigator = LocalNavigator.current
    SecondaryPage(if (mode == "motion") "动作描述" else "画面描述", actions = {
        TextButton(text = "完成", onClick = { navigator.back() }, modifier = Modifier.padding(end = 16.dp))
    }) {
        item(key = "prompt") {
            Panel(modifier = Modifier.padding(horizontal = 16.dp), insideMargin = PaddingValues(4.dp)) {
                TextField(value = Store.form(mode).optString("prompt"), onValueChange = { text -> Store.edit(mode) { put("prompt", text) } },
                    label = "输入描述", minLines = 10, maxLines = 20,
                    colors = TextFieldDefaults.textFieldColors(backgroundColor = Color.Transparent), modifier = Modifier.fillMaxWidth())
            }
        }
        section("编辑工具", "tools") {
            if (mode == "motion" || mode == "image") ArrowPreference(
                title = "提示词参考", onClick = { navigator.open(PromptReferencesPage(mode)) },
            )
            ArrowPreference(title = "引用素材", onClick = { Ui.open("tokens") })
            ArrowPreference(title = "清空描述", onClick = { Ui.open("clear") })
        }
    }
}

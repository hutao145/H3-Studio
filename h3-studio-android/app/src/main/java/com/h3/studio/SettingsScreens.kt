package com.h3.studio

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ConnectionScreen() {
    var address by rememberSaveable(Store.server) { mutableStateOf(Store.server) }
    var addressError by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { if (!Store.checkingServer) Store.checkServer() }
    SecondaryPage("连接电脑") {
        section("服务地址", "address") {
            Column(Modifier.padding(16.dp)) {
                TextField(value = address, onValueChange = { address = it; addressError = null }, label = "ComfyUI 地址",
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
                addressError?.let { Text(it, color = MiuixTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
                Button(onClick = {
                    val normalized = try { Api.normalizeAddress(address) } catch (failure: IllegalArgumentException) {
                        addressError = failure.message
                        return@Button
                    }
                    focus.clearFocus()
                    if (Store.updateServer(normalized)) { address = normalized; Store.message = "已保存，正在连接" }
                }, colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Text("保存并连接")
                }
            }
        }
        section("连接状态", "status") {
            BasicComponent(title = "实时连接", summary = Store.connectionStatus)
            if (!Store.connected) Store.connectionError?.let { ErrorText(it) }
            BasicComponent(title = "HTTP 接口", summary = Store.httpStatus)
            Store.syncError?.let { BasicComponent(title = "作品同步", summary = it) }
            TextButton(text = if (Store.checkingServer) "正在检测…" else "重新检测接口", enabled = !Store.checkingServer,
                onClick = { Store.checkServer() }, modifier = Modifier.fillMaxWidth().padding(16.dp))
        }
        Store.serverInfo?.let { info ->
            section("电脑信息", "server-info") {
                val system = info.getJSONObject("system")
                BasicComponent(title = "ComfyUI", summary = system.optString("comfyui_version").ifBlank { "版本未提供" })
                info.cards("devices").forEach { device ->
                    BasicComponent(title = device.optString("name"), summary = "可用显存 ${String.format("%.1f", device.optDouble("vram_free") / 1073741824)} GB")
                }
            }
        }
        section("工具", "tools") {
            ArrowPreference(title = "复制诊断信息", onClick = {
                clipboard.setText(AnnotatedString(listOf(
                    "H3 ${BuildConfig.VERSION_NAME}", "Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}",
                    Store.server, "接口：${Store.httpStatus}", "实时连接：${Store.connectionStatus}",
                    Store.connectionError.orEmpty(), Store.syncError.orEmpty(),
                ).filter { it.isNotBlank() }.joinToString("\n")))
                Store.message = "已复制诊断信息"
            })
            ArrowPreference(title = "在浏览器打开 ComfyUI", onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Store.server))) })
            ArrowPreference(title = "应用网络权限", onClick = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
            })
        }
    }
}

@Composable
private fun ErrorText(text: String) {
    Text(text, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
}

@Composable
fun PreferencesScreen() {
    SecondaryPage("界面与使用") {
        section("作品显示", "results") {
            OverlayDropdownPreference(title = "缩略图密度", items = listOf("标准", "紧凑"), selectedIndex = Store.resultDensity,
                onSelectedIndexChange = { Store.updateResultDensity(it) })
            SwitchPreference(title = "裁剪铺满缩略图", summary = "关闭时保留完整画面，不影响原图", checked = Store.cropThumbnails,
                onCheckedChange = { Store.updateCropThumbnails(it) })
        }
        section("界面", "appearance") {
            SwitchPreference(title = "玻璃效果", summary = "底部导航与二级页面顶栏", checked = Store.glassEnabled,
                onCheckedChange = { Store.updateGlassEnabled(it) })
            BasicComponent(title = "颜色模式", summary = "跟随系统 · Miuix 原生配色")
        }
        section("使用", "usage") {
            SwitchPreference(title = "生成时保持亮屏", summary = "仅前台生成、提交或上传时生效", checked = Store.keepAwake,
                onCheckedChange = { Store.updateKeepAwake(it) })
        }
    }
}

fun LazyListScope.helpPage() {
    section("连接电脑", "connect-help") {
        BasicComponent(title = "手机与电脑使用同一网络", summary = "填写电脑的 IP 和端口，例如 http://192.168.1.10:8188。电脑开启 ComfyUI 局域网监听，防火墙放行端口。")
        BasicComponent(title = "网页能开，App 连不上", summary = "先在连接电脑页检测 HTTP 接口，再检查实时连接。Android 17 需要允许局域网权限。")
    }
    section("生成流程", "workflow-help") {
        BasicComponent(title = "图片、视频、动作迁移", summary = "使用 App 内置的三套 H3 工作流，电脑执行生成；不会替换电脑画布。模型和节点仍由电脑管理。")
        BasicComponent(title = "高级参数与 LoRA", summary = "从创作页进入高级设置，按随机种子、画面、采样与接续分组调整。设置即时保存。")
    }
    section("素材与作品", "media-help") {
        BasicComponent(title = "添加素材", summary = "先选素材库，或点新建素材库；随后从手机或电脑导入。视频素材库区分原始上传视频和裁切片段。")
        BasicComponent(title = "移除作品", summary = "点作品的更多 → 从作品页移除，只隐藏本机展示，不删除电脑原文件。已移除页可恢复最近历史中仍存在的作品。")
    }
}

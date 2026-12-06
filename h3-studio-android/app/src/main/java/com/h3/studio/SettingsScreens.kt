package com.h3.studio

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
private fun LanScanAction() {
    val scanning = Store.scanningLan
    val showProgress by produceState(false, scanning) {
        if (scanning) delay(160)
        value = scanning
    }
    val tint = MiuixTheme.colorScheme.onSurface
    IconButton(
        onClick = { Store.scanLanDevices(promptOnSwitch = false) },
        enabled = !scanning,
        modifier = Modifier.padding(end = 8.dp).size(48.dp).semantics {
            role = Role.Button
            contentDescription = "搜索局域网设备"
            if (scanning) {
                stateDescription = "正在搜索"
                disabled()
            }
        },
    ) {
        Crossfade(targetState = showProgress, animationSpec = tween(UiFadeMillis), label = "lan-scan") { busy ->
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                if (busy) {
                    InfiniteProgressIndicator(color = tint, size = 20.dp)
                } else {
                    Icon(
                        MiuixIcons.Symbol.Refresh.toImageVector(),
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
fun ConnectionScreen() {
    var address by rememberSaveable(Store.server) { mutableStateOf(Store.server) }
    var addressError by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) {
        if (!Store.checkingServer) Store.checkServer()
        if (!Store.scanningLan && (!Store.lanScanDone || !Store.connected)) {
            Store.scanLanDevices(promptOnSwitch = false)
        }
    }
    SecondaryPage("连接电脑", actions = { LanScanAction() }) {
        section("局域网设备", "lan-devices") {
            val servers = Store.discoveredServers
            val scanError = Store.lanScanError
            when {
                servers.isNotEmpty() -> {
                    servers.forEach { target ->
                        val isCurrent = target.address == Store.server
                        if (isCurrent) {
                            BasicComponent(
                                title = target.displayTitle,
                                summary = target.displaySummary,
                                startAction = { PreferenceIcon(MiuixIcons.Symbol.Computer.toImageVector()) },
                                endActions = {
                                    Text(
                                        text = if (Store.connected) "当前" else "已选",
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.primary,
                                    )
                                },
                                onClick = {
                                    if (!Store.connected && !Store.checkingServer) Store.checkServer()
                                },
                            )
                        } else {
                            ArrowPreference(
                                title = target.displayTitle,
                                summary = target.displaySummary,
                                startAction = { PreferenceIcon(MiuixIcons.Symbol.Computer.toImageVector()) },
                                onClick = {
                                    focus.clearFocus()
                                    address = target.address
                                    addressError = null
                                    if (Store.updateServer(target.address)) {
                                        Store.message = "已切换到 ${target.displayAddress}"
                                    }
                                },
                            )
                        }
                    }
                    if (Store.scanningLan) {
                        BasicComponent(
                            title = "正在继续搜索…",
                            summary = "正在扫描当前局域网中的其他设备",
                            startAction = {
                                Box(Modifier.padding(end = 8.dp).size(24.dp), contentAlignment = Alignment.Center) {
                                    InfiniteProgressIndicator(size = 18.dp)
                                }
                            },
                        )
                    }
                }
                Store.scanningLan -> {
                    BasicComponent(
                        title = "正在搜索局域网设备…",
                        summary = "正在探测当前 Wi-Fi 网段中的 ComfyUI",
                        startAction = {
                            Box(Modifier.padding(end = 8.dp).size(24.dp), contentAlignment = Alignment.Center) {
                                InfiniteProgressIndicator(size = 18.dp)
                            }
                        },
                    )
                }
                scanError != null -> {
                    BasicComponent(
                        title = "无法搜索局域网设备",
                        summary = scanError,
                        startAction = { PreferenceIcon(MiuixIcons.Symbol.Computer.toImageVector(), enabled = false) },
                        onClick = { Store.scanLanDevices(promptOnSwitch = false) },
                    )
                }
                else -> {
                    BasicComponent(
                        title = "未发现局域网设备",
                        summary = "请确认手机与电脑在同一 Wi-Fi，且 ComfyUI 已开启局域网监听（点击重试）",
                        startAction = { PreferenceIcon(MiuixIcons.Symbol.Computer.toImageVector(), enabled = false) },
                        onClick = { Store.scanLanDevices(promptOnSwitch = false) },
                    )
                }
            }
            SwitchPreference(
                title = "连接失败时自动搜索",
                summary = "打开应用连不上原地址时，自动搜索局域网中的电脑并弹窗确认",
                checked = Store.autoDiscoverLan,
                onCheckedChange = { Store.updateAutoDiscoverLan(it) },
            )
        }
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
            BasicComponent(title = "Toolbox 适配", summary = Store.toolboxStatus)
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
                    "Toolbox：${Store.toolboxStatus}", Store.connectionError.orEmpty(), Store.syncError.orEmpty(),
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
    SecondaryPage(AppPage.Preferences.title) {
        section("作品显示", "results") {
            H3DropdownPreference(title = "缩略图密度", items = listOf("标准", "紧凑"), selectedIndex = Store.resultDensity,
                onSelectedIndexChange = { Store.updateResultDensity(it) })
            SwitchPreference(title = "裁剪铺满缩略图", summary = "关闭时保留完整画面，不影响原图", checked = Store.cropThumbnails,
                onCheckedChange = { Store.updateCropThumbnails(it) })
        }
        section("使用", "usage") {
            SwitchPreference(title = "生成时保持亮屏", summary = "仅前台生成、提交或上传时生效", checked = Store.keepAwake,
                onCheckedChange = { Store.updateKeepAwake(it) })
        }
    }
}

fun LazyListScope.helpPage() {
    section("连接电脑", "connect-help") {
        BasicComponent(title = "手机与电脑使用同一网络", summary = "首次打开或原地址失联时会自动搜索局域网中的 ComfyUI，也可在连接电脑页手动搜索或填写 IP 与端口（如 http://192.168.1.10:8188）。电脑需开启局域网监听并放行端口。")
        BasicComponent(title = "网页能开，App 连不上", summary = "先在连接电脑页检测 HTTP 接口，再检查实时连接。Android 17 需要允许局域网权限。")
    }
    section("生成流程", "workflow-help") {
        BasicComponent(title = "图片、视频、动作迁移", summary = "使用 App 内置的三套 H3 工作流，电脑执行生成；不会替换电脑画布。模型和节点仍由电脑管理。")
        BasicComponent(title = "高级参数与 LoRA", summary = "从创作页进入高级设置，按随机种子、画面、采样与接续分组调整。设置即时保存。")
    }
    section("素材与作品", "media-help") {
        BasicComponent(title = "添加素材", summary = "点素材库名称可搜索或新建库，再从手机或电脑导入。视频可按已裁切片段或已导入视频查找。")
        BasicComponent(title = "移除作品", summary = "点作品的更多 → 从作品页移除，只隐藏本机展示，不删除电脑原文件。已移除页可恢复最近历史中仍存在的作品。")
        BasicComponent(title = "删除电脑数据", summary = "长按素材、项目或片段进入多选，勾选后点工具栏删除；作品点更多 → 删除。片段的保存、接续和提升画质也在更多中。删除前会说明范围，图片与音频库保留原文件。")
    }
}

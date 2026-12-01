package com.h3.studio

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class License(val name: String, val license: String, val owner: String, val use: String, val url: String)

private val LIBRARIES = listOf(
    License("Miuix", "Apache-2.0", "yukonga (compose-miuix-ui)", "HyperOS 风格组件、偏好设置、玻璃底栏与模糊", "https://github.com/compose-miuix-ui/miuix"),
    License("AndroidX & Jetpack Compose", "Apache-2.0", "Google LLC", "界面框架、Activity 与媒体选择", "https://github.com/androidx/androidx"),
    License("Kotlin & Coroutines", "Apache-2.0", "JetBrains", "开发语言与异步任务", "https://github.com/JetBrains/kotlin"),
    License("OkHttp", "Apache-2.0", "Square", "连接 ComfyUI 与实时进度", "https://github.com/square/okhttp"),
    License("Coil", "Apache-2.0", "Coil Contributors", "图片加载与缓存", "https://github.com/coil-kt/coil"),
)

private val REFERENCES = listOf(
    License("AndroidLiquidGlass", "Apache-2.0", "Kyant0", "悬浮底栏液态玻璃与阻尼拖拽", "https://github.com/Kyant0/AndroidLiquidGlass"),
    License("HyperCeiler", "AGPL-3.0", "ReChronoRain & Contributors", "HyperOS 页面布局参考", "https://github.com/ReChronoRain/HyperCeiler"),
    License("InstallerX-Revived", "GPL-3.0", "wxxsfxyzm", "折叠标题与信息页布局参考", "https://github.com/wxxsfxyzm/InstallerX-Revived"),
    License("KernelSU", "GPL-3.0", "tiann (weishu)", "子页导航与 Miuix 配色参考", "https://github.com/tiann/KernelSU"),
)

fun LazyListScope.settingsPage() {
    item(key = "server") {
        var address by remember { mutableStateOf(Store.server) }
        val context = LocalContext.current
        val clipboard = LocalClipboardManager.current
        Column {
            SmallTitle("电脑")
            Panel(modifier = Modifier.padding(horizontal = 16.dp)) {
                TextField(value = address, onValueChange = { address = it }, label = "ComfyUI 地址", singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(
                    onClick = { if (Store.updateServer(address)) { address = Store.server; Store.message = "已保存地址" } },
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                ) { Text("保存并连接", color = MiuixTheme.colorScheme.onPrimary) }
                Text(
                    Store.connectionStatus,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Store.connectionError?.let { error ->
                    Text(error, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                }
                Text(Store.httpStatus, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(top = 8.dp))
                Row {
                    TextButton(text = "复制连接信息", onClick = {
                        clipboard.setText(AnnotatedString(listOf(
                            "H3 ${BuildConfig.VERSION_NAME}", "Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}",
                            Store.server, "接口：${Store.httpStatus}", "实时连接：${Store.connectionStatus}", Store.connectionError.orEmpty(),
                        ).filter { it.isNotBlank() }.joinToString("\n")))
                        Store.message = "已复制连接信息"
                    })
                    TextButton(text = "应用权限", onClick = {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                    })
                }
            }
        }
    }
    item(key = "about") {
        Column {
            Spacer(Modifier.height(12.dp))
            Panel(modifier = Modifier.padding(horizontal = 16.dp)) {
                ArrowPreference(title = "关于", onClick = { Store.tab = 3 })
            }
        }
    }
}

fun LazyListScope.aboutPage() {
    item(key = "about") {
        Panel(modifier = Modifier.padding(horizontal = 16.dp), insideMargin = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            ArrowPreference(title = "开源代码许可", onClick = { Store.tab = 4 })
            ArrowPreference(title = "ComfyUI 地址", summary = Store.server, onClick = { Store.tab = 2 })
        }
    }
}

fun LazyListScope.licensesPage() {
    licenseGroup("界面与基础开发库", LIBRARIES)
    licenseGroup("设计参考", REFERENCES)
}

private fun LazyListScope.licenseGroup(title: String, items: List<License>) {
    item(key = title) { SmallTitle(title) }
    items.forEach { item ->
        item(key = item.name) {
            val uri = LocalUriHandler.current
            Panel(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                onClick = { uri.openUri(item.url) },
            ) {
                Row(Modifier.fillMaxWidth()) {
                    Text(item.name, style = MiuixTheme.textStyles.title3, modifier = Modifier.weight(1f))
                    Text(item.license, style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
                Text("维护者：" + item.owner, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(top = 6.dp))
                Text(item.use, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(top = 6.dp))
                Text(item.url, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

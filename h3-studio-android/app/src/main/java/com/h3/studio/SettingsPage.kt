package com.h3.studio

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Help
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.vector.ImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class License(val name: String, val license: String, val owner: String, val use: String, val url: String)

private val LIBRARIES = listOf(
    License("Miuix", "Apache-2.0", "yukonga (compose-miuix-ui)", "HyperOS 风格组件、偏好设置、玻璃底栏与模糊", "https://github.com/compose-miuix-ui/miuix"),
    License("AndroidX & Jetpack Compose", "Apache-2.0", "Google LLC", "界面框架、Activity 与媒体选择", "https://github.com/androidx/androidx"),
    License("Kotlin & Coroutines", "Apache-2.0", "JetBrains", "开发语言与异步任务", "https://github.com/JetBrains/kotlin"),
    License("OkHttp", "Apache-2.0", "Square", "连接 ComfyUI 与实时进度", "https://github.com/square/okhttp"),
    License("Coil", "Apache-2.0", "Coil Contributors", "图片加载与缓存", "https://github.com/coil-kt/coil"),
    License("AndroidX Media3", "Apache-2.0", "Google LLC", "视频、音频解码与播放", "https://github.com/androidx/media"),
)

private val REFERENCES = listOf(
    License("AndroidLiquidGlass", "Apache-2.0", "Kyant0", "悬浮底栏液态玻璃与阻尼拖拽", "https://github.com/Kyant0/AndroidLiquidGlass"),
    License("HyperCeiler", "AGPL-3.0", "ReChronoRain & Contributors", "HyperOS 页面布局参考", "https://github.com/ReChronoRain/HyperCeiler"),
    License("InstallerX-Revived", "GPL-3.0", "wxxsfxyzm", "折叠标题与信息页布局参考", "https://github.com/wxxsfxyzm/InstallerX-Revived"),
    License("KernelSU", "GPL-3.0", "tiann (weishu)", "子页导航与 Miuix 配色参考", "https://github.com/tiann/KernelSU"),
    License("XMillet", "GPL-3.0", "univers629", "分组设置、独立二级页与 Miuix 返回导航参考", "https://github.com/univers629/XMillet"),
)

fun LazyListScope.settingsPage() {
    section("连接", "connection") {
        SettingsLink("连接电脑", Store.connectionStatus + " · " + Store.server.substringAfter("://"),
            MiuixIcons.Symbol.Computer.toImageVector(), AppPage.Connection)
    }
    section("偏好", "preferences") {
        SettingsLink(AppPage.Appearance.title, "底栏、返回手势与主题色", MiuixIcons.Symbol.Theme.toImageVector(), AppPage.Appearance)
        SettingsLink(AppPage.Preferences.title, "作品显示、生成时亮屏", MiuixIcons.Symbol.Settings.toImageVector(), AppPage.Preferences)
    }
    section("帮助与关于", "help") {
        SettingsLink("使用说明", "连接、工作流与素材库", MiuixIcons.Symbol.Help.toImageVector(), AppPage.Help)
        SettingsLink("关于 H3 创作", BuildConfig.VERSION_NAME, MiuixIcons.Symbol.Info.toImageVector(), AppPage.About)
    }
}

@Composable
private fun SettingsLink(title: String, summary: String, icon: ImageVector, page: AppPage) {
    val navigator = LocalNavigator.current
    ArrowPreference(title = title, summary = summary, onClick = { navigator.open(page) }, startAction = {
        Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 12.dp).size(24.dp), tint = MiuixTheme.colorScheme.onSurface)
    })
}

fun LazyListScope.aboutPage() {
    item(key = "about") {
        val navigator = LocalNavigator.current
        Panel(modifier = Modifier.padding(horizontal = 16.dp), insideMargin = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            ArrowPreference(title = "开源代码许可", onClick = { navigator.open(AppPage.Licenses) })
            ArrowPreference(title = "使用说明", onClick = { navigator.open(AppPage.Help) })
            ArrowPreference(title = "ComfyUI 地址", summary = Store.server, onClick = { navigator.open(AppPage.Connection) })
        }
    }
}

fun LazyListScope.licensesPage() {
    licenseGroup("界面与基础开发库", LIBRARIES)
    licenseGroup("设计参考", REFERENCES)
}

private fun LazyListScope.licenseGroup(title: String, items: List<License>) {
    section(title, title) {
        val navigator = LocalNavigator.current
        items.forEach { library ->
            ArrowPreference(title = library.name, summary = library.license,
                onClick = { navigator.open(LicensePage(library.name)) })
        }
    }
}

@Composable
fun LicenseScreen(name: String) {
    val library = (LIBRARIES + REFERENCES).first { it.name == name }
    val uri = LocalUriHandler.current
    SecondaryPage(library.name) {
        section("项目信息", "license-info") {
            BasicComponent(title = "开源协议", summary = library.license)
            BasicComponent(title = "维护者", summary = library.owner)
            BasicComponent(title = "在 H3 中的用途", summary = library.use)
        }
        section(null, "license-source") {
            ArrowPreference(title = "项目主页", summary = library.url.substringAfter("://"),
                onClick = { uri.openUri(library.url) })
        }
    }
}

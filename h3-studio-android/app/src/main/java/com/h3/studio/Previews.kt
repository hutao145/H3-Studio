package com.h3.studio

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
private fun PreviewApp(tab: Int, mode: String = "image", page: AppPage = AppPage.Main) {
    Store.preview(LocalContext.current, tab, mode)
    H3Theme { Scaffold { Box(Modifier.fillMaxSize()) { App(page) } } }
}

@Preview(name = "创作", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
fun CreatePreview() = PreviewApp(0)

@Preview(name = "作品", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
fun ResultsPreview() = PreviewApp(1)

@Preview(name = "设置", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
fun SettingsPreview() = PreviewApp(2)

@Preview(name = "关于", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
fun AboutPreview() = PreviewApp(2, page = AppPage.About)

@Preview(name = "开源许可", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
fun LicensesPreview() = PreviewApp(2, page = AppPage.Licenses)

@Preview(name = "深色开源许可", widthDp = 393, heightDp = 852, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun DarkLicensesPreview() = PreviewApp(2, page = AppPage.Licenses)

@Preview(name = "连接电脑", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
fun ConnectionPreview() = PreviewApp(2, page = AppPage.Connection)

@Preview(name = "使用偏好", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
fun PreferencesPreview() = PreviewApp(2, page = AppPage.Preferences)

@Preview(name = "外观个性化", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
fun AppearancePreview() = PreviewApp(2, page = AppPage.Appearance)

@Preview(name = "高级设置", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
fun AdvancedPreview() = PreviewApp(0, "video", AppPage.Advanced)

@Preview(name = "深色设置", widthDp = 393, heightDp = 852, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun DarkSettingsPreview() = PreviewApp(2)

@Preview(name = "动作迁移", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
fun MotionPreview() = PreviewApp(0, "motion")

@Preview(name = "视频小屏", widthDp = 360, heightDp = 800, showBackground = true)
@Composable
fun VideoPreview() = PreviewApp(0, "video")

@Preview(name = "深色创作", widthDp = 393, heightDp = 852, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun DarkPreview() = PreviewApp(0)

@Preview(name = "大字创作", widthDp = 360, heightDp = 800, fontScale = 1.3f, showBackground = true)
@Composable
fun LargeTextPreview() = PreviewApp(0)

@Preview(name = "横屏创作", widthDp = 852, heightDp = 393, showBackground = true)
@Composable
fun LandscapePreview() = PreviewApp(0)

@Preview(name = "素材来源", widthDp = 393, heightDp = 600, showBackground = true)
@Composable
fun MaterialSourcePreview() {
    Store.preview(LocalContext.current, 0, "video")
    MiuixTheme {
        androidx.compose.runtime.CompositionLocalProvider(LocalNavigator provides rememberAppNavigator(AppPage.Main)) {
            Scaffold { Column(Modifier.padding(16.dp)) { MediaSources("video") {} } }
        }
    }
}

@Composable
private fun VideoFramePreview(mode: String) {
    Store.preview(LocalContext.current, 0, mode)
    H3Theme { Panel(modifier = Modifier.heightIn(max = 620.dp), insideMargin = androidx.compose.foundation.layout.PaddingValues(16.dp)) { VideoGenerationSheet(mode) } }
}

@Preview(name = "横屏画幅", widthDp = 375, showBackground = true)
@Composable
fun LandscapeFramePreview() = VideoFramePreview("video")

@Preview(name = "竖屏画幅", widthDp = 375, showBackground = true)
@Composable
fun PortraitFramePreview() = VideoFramePreview("motion")

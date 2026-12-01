package com.h3.studio

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.ThemeController

@Composable
private fun PreviewApp(tab: Int, mode: String = "image") {
    Store.preview(LocalContext.current, tab, mode)
    val controller = remember { ThemeController(ColorSchemeMode.System) }
    MiuixTheme(controller = controller) { Scaffold { Box(Modifier.fillMaxSize()) { App() } } }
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
fun AboutPreview() = PreviewApp(3)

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
        Scaffold { Column(Modifier.padding(16.dp)) { MediaSources("video") {} } }
    }
}

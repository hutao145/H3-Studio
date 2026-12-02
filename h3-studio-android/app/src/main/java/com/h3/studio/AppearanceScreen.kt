package com.h3.studio

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Album1
import top.yukonga.miuix.kmp.icon.symbol.BottomSplitScreen1
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Reset
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.Wallpaper
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

enum class BottomBarStyle(val label: String) {
    Classic("关闭"), Miuix("Miuix 玻璃"), Liquid("iOS 液态玻璃"),
}

enum class BackgroundBlur(val label: String) {
    Off("关闭"), Gaussian("高斯模糊"), Progressive("渐进式模糊"),
}

enum class ThemeSeed(val label: String, val color: Color?) {
    Wallpaper("系统壁纸", null), Blue("蓝色", Color(0xFF4878C6)), Green("绿色", Color(0xFF427A5B)),
    Purple("紫色", Color(0xFF8163A3)), Orange("橙色", Color(0xFFB16B39)),
}

@Composable
internal fun H3Theme(content: @Composable () -> Unit) {
    val mode = if (Store.monetEnabled) ColorSchemeMode.MonetSystem else ColorSchemeMode.System
    val seed = Store.themeSeed.color
    val controller = remember(mode, seed) { ThemeController(colorSchemeMode = mode, keyColor = seed) }
    MiuixTheme(controller = controller, content = content)
}

@Composable
internal fun AppearanceScreen() {
    val backdrop = rememberPageBackdrop()
    val supportsPrediction = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    SecondaryPage(AppPage.Appearance.title, backdrop = backdrop) {
        section("底栏与材质", "material") {
            GlassDropdownPreference(
                title = "悬浮底栏样式", summary = "关闭后使用通栏导航",
                startAction = { PreferenceIcon(MiuixIcons.Symbol.BottomSplitScreen1.toImageVector()) },
                items = BottomBarStyle.entries.map { it.label }, selectedIndex = Store.bottomBarStyle.ordinal,
                onSelectedIndexChange = { Store.updateBottomBarStyle(BottomBarStyle.entries[it]) }, backdrop = backdrop,
            )
            GlassDropdownPreference(
                title = "背景模糊", summary = when (Store.blurMode) {
                    BackgroundBlur.Off -> "顶栏、底栏与弹层使用纯色"
                    BackgroundBlur.Gaussian -> "顶栏、底栏与弹层均匀磨砂"
                    BackgroundBlur.Progressive -> "顶栏边缘淡出，弹层保留磨砂"
                },
                startAction = { PreferenceIcon(MiuixIcons.Symbol.Wallpaper.toImageVector()) },
                items = BackgroundBlur.entries.map { it.label }, selectedIndex = Store.blurMode.ordinal,
                onSelectedIndexChange = { Store.updateBlurMode(BackgroundBlur.entries[it]) }, backdrop = backdrop,
            )
        }
        section("返回手势", "gestures") {
            SwitchPreference(
                title = "预测性返回手势",
                summary = if (supportsPrediction) "系统返回时，随手势预览上一页" else "Android 14 及以上可用",
                startAction = { PreferenceIcon(MiuixIcons.Symbol.ChevronBackward.toImageVector(), supportsPrediction) },
                enabled = supportsPrediction, checked = supportsPrediction && Store.predictiveBackEnabled,
                onCheckedChange = Store::updatePredictiveBack,
            )
            SwitchPreference(
                title = "横移返回手势", summary = "从子页边缘向内滑动，返回上一级",
                startAction = { PreferenceIcon(MiuixIcons.Symbol.Reset.toImageVector()) },
                checked = Store.swipeBackEnabled, onCheckedChange = Store::updateSwipeBack,
            )
        }
        section("莫奈取色与风格", "colors") {
            SwitchPreference(
                title = "莫奈动态取色", summary = "使用系统壁纸或自选主题色",
                startAction = { PreferenceIcon(MiuixIcons.Symbol.Album1.toImageVector()) },
                checked = Store.monetEnabled, onCheckedChange = Store::updateMonet,
            )
            if (Store.monetEnabled) {
                GlassDropdownPreference(
                    title = "主题色", startAction = { PreferenceIcon(MiuixIcons.Symbol.Theme.toImageVector()) },
                    items = ThemeSeed.entries.map { it.label }, selectedIndex = Store.themeSeed.ordinal,
                    onSelectedIndexChange = { Store.updateThemeSeed(ThemeSeed.entries[it]) }, backdrop = backdrop,
                )
            }
        }
    }
}

package com.h3.studio

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.view.WindowCompat
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

enum class ThemeMode(val label: String) {
    System("跟随系统"), Light("浅色"), Dark("深色"),
}

@Composable
internal fun H3Theme(content: @Composable () -> Unit) {
    val monet = Store.monetEnabled
    val mode = when (Store.themeMode) {
        ThemeMode.System -> if (monet) ColorSchemeMode.MonetSystem else ColorSchemeMode.System
        ThemeMode.Light -> if (monet) ColorSchemeMode.MonetLight else ColorSchemeMode.Light
        ThemeMode.Dark -> if (monet) ColorSchemeMode.MonetDark else ColorSchemeMode.Dark
    }
    val seed = if (monet) Store.themeSeed.color else null
    val controller = remember(mode, seed) { ThemeController(colorSchemeMode = mode, keyColor = seed) }
    MiuixTheme(controller = controller) {
        ThemeSystemBars()
        content()
    }
}

@Composable
private fun ThemeSystemBars() {
    val window = LocalActivity.current?.window ?: return
    val dark = isInDarkTheme()
    val configuration = LocalConfiguration.current
    // enableEdgeToEdge resets the icon appearance when the configuration changes.
    LaunchedEffect(window, configuration, dark) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}

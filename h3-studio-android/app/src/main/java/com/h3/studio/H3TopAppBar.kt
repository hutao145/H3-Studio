package com.h3.studio

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun H3TopAppBar(
    title: String,
    backdrop: LayerBackdrop?,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    expandable: Boolean = LocalConfiguration.current.screenHeightDp >= 500 && !WindowInsets.isImeVisible,
    scrollBehavior: ScrollBehavior? = null,
    isContentScrolled: Boolean = false,
    titleAlpha: () -> Float = { 1f },
    backgroundAlpha: () -> Float = { 1f },
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    bottomContent: @Composable () -> Unit = {},
) {
    val colors = MiuixTheme.colorScheme
    if (backdrop == null) {
        TopAppBar(
            title = title, modifier = modifier, subtitle = subtitle,
            expandable = expandable, scrollBehavior = scrollBehavior,
            color = colors.surface.copy(alpha = backgroundAlpha()),
            titleColor = colors.onSurface.copy(alpha = titleAlpha()),
            largeTitleColor = colors.onSurface.copy(alpha = titleAlpha()),
            subtitleColor = colors.onSurfaceVariantSummary.copy(alpha = titleAlpha()),
            navigationIcon = navigationIcon, actions = actions, bottomContent = bottomContent,
        )
        return
    }
    val progressive = Store.blurMode == BackgroundBlur.Progressive
    Box(modifier) {
        // Gaussian blur covers the whole header; the native progressive band fades its lower edge.
        if (!progressive) Box(
            Modifier.matchParentSize().graphicsLayer { alpha = backgroundAlpha() }
                .textureBlur(
                    backdrop, RectangleShape, 60f,
                    colors = BlurColors(blendColors = listOf(BlendColorEntry(colors.surface.copy(alpha = 0.56f)))),
                ),
        )
        GlassTopAppBar(
            title = title, subtitle = subtitle,
            expandable = expandable, scrollBehavior = scrollBehavior,
            backdrop = backdrop, progressiveBlur = progressive, isContentScrolled = isContentScrolled,
            titleAlpha = titleAlpha, backgroundAlpha = { if (progressive) backgroundAlpha() else 0f },
            navigationIcon = navigationIcon, actions = actions, bottomContent = bottomContent,
        )
    }
}

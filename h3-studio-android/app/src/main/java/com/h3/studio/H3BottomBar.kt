package com.h3.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.h3.studio.liquid.FloatingBottomBar
import com.h3.studio.liquid.FloatingBottomBarItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Create
import top.yukonga.miuix.kmp.icon.symbol.Photos
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class H3Tab(val label: String, val icon: ImageVector) {
    Create("创作", MiuixIcons.Symbol.Create.toImageVector()),
    Results("作品", MiuixIcons.Symbol.Photos.toImageVector()),
    Settings("设置", MiuixIcons.Symbol.Settings.toImageVector()),
}

@Composable
internal fun H3BottomBar(
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    backdrop: LayerBackdrop?,
    modifier: Modifier = Modifier,
) {
    val items = H3Tab.entries
    val blurMode = Store.blurMode
    val source = backdrop?.takeIf { blurMode != BackgroundBlur.Off && isRuntimeShaderSupported() }
    val style = Store.bottomBarStyle
    val colors = MiuixTheme.colorScheme
    val barInsets = WindowInsets.navigationBars.union(WindowInsets.captionBar)
        .union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)

    if (style == BottomBarStyle.Classic) {
        // The full-width bar uses uniform blur in both enabled modes, as in XMillet.
        val material = if (source == null) {
            Modifier.background(colors.surface)
        } else {
            Modifier.textureBlur(
                backdrop = source,
                shape = RectangleShape,
                blurRadius = 25f,
                colors = BlurColors(blendColors = listOf(BlendColorEntry(colors.surface.copy(alpha = 0.8f)))),
            )
        }
        NavigationBar(
            modifier = modifier.fillMaxWidth().then(material)
                .pointerInput(Unit) { detectTapGestures { } }
                .windowInsetsPadding(barInsets),
            color = Color.Transparent,
            defaultWindowInsetsPadding = false,
        ) {
            items.forEachIndexed { index, item ->
                NavigationBarItem(
                    selected = selectedIndex == index,
                    onClick = { onSelected(index) },
                    icon = item.icon,
                    label = item.label,
                )
            }
        }
    } else {
        Box(
            modifier = modifier.fillMaxWidth().windowInsetsPadding(barInsets)
                .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (style == BottomBarStyle.Miuix) {
                GlassNavigationBar(
                    items = remember {
                        items.map { GlassNavigationItem(icon = it.icon, label = it.label) }
                    },
                    selectedIndex = selectedIndex,
                    onSelect = onSelected,
                    backdrop = source,
                    defaultWindowInsetsPadding = false,
                    height = 60.dp,
                    selectedColor = colors.primary,
                    unselectedColor = colors.onSurface,
                )
            } else {
                FloatingBottomBar(
                    modifier = Modifier.pointerInput(Unit) { detectTapGestures { } },
                    selectedIndex = selectedIndex,
                    onSelected = onSelected,
                    backdrop = source,
                    tabsCount = items.size,
                    progressiveBackgroundBlur = blurMode == BackgroundBlur.Progressive,
                ) { activate ->
                    items.forEachIndexed { index, item ->
                        FloatingBottomBarItem(
                            selected = selectedIndex == index,
                            onClick = { activate(index) },
                            modifier = Modifier.defaultMinSize(minWidth = 76.dp),
                        ) {
                            Icon(item.icon, contentDescription = null, modifier = Modifier.size(24.dp))
                            Text(
                                text = item.label,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

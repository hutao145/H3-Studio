package com.h3.studio

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.h3.studio.liquid.LiquidGlassBar
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun H3ModeBar(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
) {
    if (backdrop == null) {
        TabRowWithContour(
            tabs = MODE_NAMES, selectedTabIndex = selectedIndex, onTabSelected = onSelect,
            colors = TabRowDefaults.tabRowColors(backgroundColor = Color.Transparent),
            modifier = modifier,
        )
        return
    }
    when (Store.modeBarStyle) {
        ModeBarStyle.Miuix -> GlassSegmentedTabRow(
            tabs = MODE_NAMES, selectedIndex = selectedIndex, onSelect = onSelect,
            backdrop = backdrop, modifier = modifier,
            trackColor = Color.Transparent, shadow = null,
            contentColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        ModeBarStyle.Liquid -> LiquidGlassBar(
            selectedIndex = selectedIndex, onSelected = onSelect,
            backdrop = backdrop, tabsCount = MODE_NAMES.size,
            modifier = modifier, height = 40.dp,
        ) { index ->
            Text(
                text = MODE_NAMES[index], style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

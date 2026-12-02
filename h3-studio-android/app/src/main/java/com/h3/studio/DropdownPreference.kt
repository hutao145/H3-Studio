package com.h3.studio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference

// Each host records its content separately from the popup, including menus inside sheets.
internal val LocalMenuBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

@Composable
internal fun H3DropdownPreference(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    showValue: Boolean = true,
    startAction: @Composable (() -> Unit)? = null,
) {
    GlassDropdownPreference(
        title = title,
        items = items,
        selectedIndex = selectedIndex,
        onSelectedIndexChange = onSelectedIndexChange,
        backdrop = LocalMenuBackdrop.current,
        modifier = modifier,
        summary = summary,
        showValue = showValue,
        startAction = startAction,
    )
}

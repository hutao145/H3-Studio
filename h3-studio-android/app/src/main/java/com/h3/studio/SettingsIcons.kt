package com.h3.studio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
private fun SettingsIconSlot(category: Boolean = false, content: @Composable () -> Unit) {
    val slot = Modifier.padding(end = 12.dp).size(32.dp)
    Box(
        modifier = if (category) slot.squircleBackground(MiuixTheme.colorScheme.tertiaryContainer, 10.dp) else slot,
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
internal fun SettingsSymbol(symbol: VariableSymbol, category: Boolean = false, enabled: Boolean = true) {
    val colors = MiuixTheme.colorScheme
    SettingsIconSlot(category) {
        Symbol(
            symbol = symbol, contentDescription = null,
            modifier = Modifier.size(if (category) 24.dp else 26.dp),
            weight = SymbolWeights.Medium,
            tint = when {
                !enabled -> colors.disabledOnSecondaryVariant
                category -> colors.onTertiaryContainer
                else -> colors.onSurfaceSecondary
            },
        )
    }
}

@Composable
internal fun AppearanceToneSwatch(split: Boolean = false) {
    val colors = MiuixTheme.colorScheme
    SettingsIconSlot {
        Canvas(Modifier.size(18.dp)) {
            if (split) {
                val line = 1.6.dp.toPx()
                val radius = (size.minDimension - line) / 2f
                drawCircle(colors.onSurfaceSecondary, radius = radius, style = Stroke(width = line))
                drawArc(colors.onSurfaceSecondary, 90f, 180f, useCenter = true,
                    topLeft = Offset(line / 2f, line / 2f), size = Size(radius * 2f, radius * 2f))
            } else {
                drawCircle(colors.primary)
            }
        }
    }
}

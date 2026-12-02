package com.h3.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

fun LazyListScope.section(title: String?, key: String, content: @Composable ColumnScope.() -> Unit) {
    item(key = key) {
        Column(Modifier.animateItem()) {
            if (title != null) SmallTitle(title) else Spacer(Modifier.height(6.dp))
            Panel(
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp),
                insideMargin = PaddingValues(0.dp),
                content = content,
            )
        }
    }
}

@Composable
internal fun PreferenceIcon(icon: ImageVector, enabled: Boolean = true) {
    val colors = MiuixTheme.colorScheme
    Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(24.dp),
        tint = if (enabled) colors.onSurface else colors.disabledOnSecondaryVariant)
}

@Composable
internal fun FoldoutPreference(
    title: String,
    summary: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val angle = animateFloatAsState(if (expanded) 90f else 0f, tween(UiTransitionMillis, easing = UiEasing), label = "foldout-chevron")
    BasicComponent(
        title = title, summary = summary, startAction = startAction,
        modifier = Modifier.semantics { stateDescription = if (expanded) "已展开" else "已收起" },
        onClick = { expanded = !expanded },
        endActions = {
            Icon(MiuixIcons.Symbol.ChevronForward.toImageVector(), contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = angle.value })
        },
    )
    AnimatedVisibility(
        visible = expanded,
        enter = expandVertically(tween(UiTransitionMillis, easing = UiEasing), expandFrom = Alignment.Top),
        exit = shrinkVertically(tween(UiTransitionMillis, easing = UiEasing), shrinkTowards = Alignment.Top),
    ) { Column(content = content) }
}

@Composable
fun Tile(
    label: String,
    image: String?,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    height: Dp = 132.dp,
    caption: String? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(UiFadeMillis, easing = UiEasing), label = "tile-press")
    Box(
        modifier = modifier
            .height(height)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(14.dp))
            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
            .clickable(interactionSource = interaction, indication = androidx.compose.foundation.LocalIndication.current, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            AsyncImage(model = image, contentDescription = label, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (caption != null) {
                Text(
                    text = caption,
                    style = MiuixTheme.textStyles.footnote1,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.38f)).padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, tint = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.size(28.dp))
                Text(label, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 8.dp))
            }
        }
    }
}

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    insideMargin: PaddingValues = CardDefaults.InsideMargin,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = LocalCardBackdrop.current != null
    Card(
        modifier = modifier.frosted(),
        cornerRadius = 20.dp,
        insideMargin = insideMargin,
        colors = if (glass) CardDefaults.defaultColors(color = Color.Transparent) else CardDefaults.defaultColors(),
        onClick = onClick,
        content = content,
    )
}

fun Double.mpLabel() = "${Math.round(this * 100)} 万像素"

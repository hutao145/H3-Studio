// Adapted from compose-miuix-ui example (IosLiquidGlassNavigationBar) — Apache 2.0.

package com.h3.studio.liquid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.launch
import com.h3.studio.isInDarkTheme
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.EdgeLightSource
import top.yukonga.miuix.kmp.material.EdgePeak
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.edgeStroke
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

private val glassRim = EdgeStroke(
    width = 0.8.dp,
    bevel = 1.8.dp,
    color = Color.White.copy(alpha = 0.08f),
    primary = EdgeLightSource(-0.2f, -0.1f, -0.05f, intensity = 0.9f),
    secondary = EdgeLightSource(1f, 1.1f, -0.4f, intensity = 0.4f),
    peak = EdgePeak.Dual,
)

private fun Modifier.tabAction(isSelected: Boolean, activate: () -> Unit): Modifier =
    semantics(mergeDescendants = true) {
        selected = isSelected
        role = Role.Tab
        onClick {
            activate()
            true
        }
    }.onKeyEvent { event ->
        val activationKey = event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.Spacebar
        if (activationKey && event.type == KeyEventType.KeyUp) activate()
        activationKey
    }.focusable()

@Composable
private fun TabRowContent(
    modifier: Modifier,
    height: Dp,
    tabsCount: Int,
    color: (Int) -> Color,
    tabModifier: (Int) -> Modifier,
    content: @Composable ColumnScope.(Int) -> Unit,
) {
    Row(modifier.height(height).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(tabsCount) { index ->
            Column(
                Modifier.weight(1f).fillMaxHeight().defaultMinSize(minWidth = 76.dp).then(tabModifier(index)),
                verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CompositionLocalProvider(LocalContentColor provides color(index)) { content(index) }
            }
        }
    }
}

@Composable
fun LiquidGlassBar(
    modifier: Modifier = Modifier,
    selectedIndex: Int,
    onSelected: (index: Int) -> Unit,
    backdrop: Backdrop?,
    tabsCount: Int,
    height: Dp = 64.dp,
    progressiveBackgroundBlur: Boolean = false,
    content: @Composable ColumnScope.(Int) -> Unit
) {
    val opticalScale = height / 64.dp
    val isInDark = isInDarkTheme()
    val pillShape = remember { CircleShape }
    val accentColor = MiuixTheme.colorScheme.primary
    val tabColor = MiuixTheme.colorScheme.onSurface
    val surfaceContainer = MiuixTheme.colorScheme.surfaceContainer
    val gradient = if (progressiveBackgroundBlur) ProgressiveBlur.Bottom else null
    val glassTint = surfaceContainer.copy(alpha = if (isInDark) 0.32f else 0.22f)
    val selectionTint = if (isInDark) Color.White else Color.Black

    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val animationScope = rememberCoroutineScope()

    var tabWidthPx by remember { mutableFloatStateOf(0f) }
    var totalWidthPx by remember { mutableFloatStateOf(0f) }

    val offsetAnimation = remember { Animatable(0f) }
    val rubberBandPx = with(density) { 4.dp.toPx() }
    val panelOffset by remember(rubberBandPx) {
        derivedStateOf {
            if (totalWidthPx == 0f) {
                0f
            } else {
                val fraction = (offsetAnimation.value / totalWidthPx).fastCoerceIn(-1f, 1f)
                rubberBandPx * fraction.sign * EaseOut.transform(abs(fraction))
            }
        }
    }

    var currentIndex by remember { mutableIntStateOf(selectedIndex) }
    val onSelectedUpdated by rememberUpdatedState(onSelected)

    fun indexAt(positionX: Float): Int {
        if (tabWidthPx == 0f) return currentIndex
        val horizontalPaddingPx = with(density) { 4.dp.toPx() }
        val logicalX = if (isLtr) positionX else totalWidthPx - positionX
        return ((logicalX - horizontalPaddingPx) / tabWidthPx)
            .toInt()
            .coerceIn(0, tabsCount - 1)
    }

    val dampedDragAnimation = remember(animationScope, tabsCount, density, isLtr) {
        DampedDragAnimation(
            animationScope = animationScope,
            initialValue = selectedIndex.toFloat(),
            valueRange = 0f..(tabsCount - 1).toFloat(),
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 78f / 56f,
            canDrag = { offset ->
                offset.x in 0f..totalWidthPx
            },
            onDragStarted = { position ->
                updateValue(indexAt(position.x).toFloat())
            },
            onDragStopped = {
                val targetIndex = targetValue.roundToInt().coerceIn(0, tabsCount - 1)
                if (currentIndex != targetIndex) {
                    currentIndex = targetIndex
                    onSelectedUpdated(targetIndex)
                }
                updateValue(targetIndex.toFloat())
                animationScope.launch {
                    offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                }
            },
            onDragCancelled = {
                updateValue(currentIndex.toFloat())
                animationScope.launch {
                    offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                }
            },
            onDrag = { _, dragAmount ->
                if (tabWidthPx > 0f && dragAmount.x != 0f) {
                    updateValue(
                        (targetValue + dragAmount.x / tabWidthPx * if (isLtr) 1f else -1f)
                            .coerceIn(0f, (tabsCount - 1).toFloat()),
                    )
                    animationScope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                    }
                }
            }
        )
    }

    LaunchedEffect(selectedIndex) {
        if (currentIndex != selectedIndex) {
            currentIndex = selectedIndex
            dampedDragAnimation.animateToValue(selectedIndex.toFloat())
        }
    }

    fun activateTab(index: Int) {
        if (index !in 0 until tabsCount) return
        if (currentIndex != index) {
            currentIndex = index
            onSelectedUpdated(index)
        }
        dampedDragAnimation.animateToValue(index.toFloat())
    }

    val interactiveHighlight = if (backdrop != null) {
        remember(animationScope, dampedDragAnimation) {
            InteractiveHighlight(
                animationScope = animationScope,
                position = { size, _ ->
                    val center = with(density) { 4.dp.toPx() } + (dampedDragAnimation.value + 0.5f) * tabWidthPx
                    Offset(
                        if (isLtr) center else size.width - center,
                        size.height / 2f,
                    )
                },
            )
        }
    } else {
        null
    }

    Box(
        modifier = modifier.width(IntrinsicSize.Min)
            .onGloballyPositioned { coords ->
                totalWidthPx = coords.size.width.toFloat()
                tabWidthPx = ((totalWidthPx - with(density) { 8.dp.toPx() }) / tabsCount).coerceAtLeast(0f)
            }
            .graphicsLayer { translationX = panelOffset }
            .then(interactiveHighlight?.gestureModifier ?: Modifier)
            .then(dampedDragAnimation.modifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        val panel = Modifier.matchParentSize().dropShadow(
            shape = pillShape,
            shadow = Shadow(
                radius = 8.dp,
                offset = DpOffset(0.dp, 2.dp),
                color = Color.Black,
                alpha = if (isInDark) 0.22f else 0.09f,
            ),
        )
        val indicator = Modifier.padding(horizontal = 4.dp).graphicsLayer {
            val offset = dampedDragAnimation.value * tabWidthPx
            translationX = if (isLtr) offset else -offset
        }.height(height - 8.dp).width(with(density) { tabWidthPx.toDp() })
        val tabAction: (Int) -> Modifier = { index ->
            Modifier.tabAction(isSelected = index == selectedIndex) { activateTab(index) }
        }

        if (backdrop == null) {
            Box(panel.background(surfaceContainer, pillShape))
            if (tabWidthPx > 0f) Box(indicator.background(accentColor.copy(alpha = 0.15f), pillShape))
            TabRowContent(
                modifier = Modifier.selectableGroup(),
                height = height,
                tabsCount = tabsCount,
                color = { if (it == selectedIndex) accentColor else tabColor },
                tabModifier = tabAction,
                content = content,
            )
            return@Box
        }

        val panelBackdrop = rememberLayerBackdrop()
        val tabsBackdrop = rememberLayerBackdrop()
        Box(
            panel.layerBackdrop(panelBackdrop)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { pillShape },
                    effects = {
                        padding = maxOf(padding, 40.dp.toPx())
                        vibrancy()
                        if (gradient != null) {
                            progressiveBlur(6.dp.toPx(), gradient = gradient)
                        } else {
                            blur(4.dp.toPx())
                        }
                        lens(refractionHeight = (24.dp * opticalScale).toPx(), refractionAmount = (24.dp * opticalScale).toPx())
                    },
                    layerBlock = {
                        val scale = 1f + (16.dp * opticalScale).toPx() / size.width.coerceAtLeast(1f) * dampedDragAnimation.pressProgress
                        scaleX = scale
                        scaleY = scale
                    },
                    onDrawSurface = { drawRect(glassTint) },
                    progressiveGradient = gradient,
                )
                .edgeStroke(shape = pillShape, stroke = glassRim, alpha = if (isInDark) 0.55f else 0.75f)
                .then(interactiveHighlight?.modifier ?: Modifier)
        )
        TabRowContent(
            modifier = Modifier.selectableGroup(),
            height = height,
            tabsCount = tabsCount,
            color = { tabColor },
            tabModifier = tabAction,
            content = content,
        )
        // Record the accent glyphs at the same anchors as the interactive row. The outer
        // alpha hides this copy on screen while leaving its recorded pixels available to the lens.
        TabRowContent(
            modifier = Modifier.matchParentSize().clearAndSetSemantics {}.alpha(0f).layerBackdrop(tabsBackdrop),
            height = height,
            tabsCount = tabsCount,
            color = { accentColor },
            tabModifier = {
                Modifier.graphicsLayer {
                    val scale = lerp(1f, 1.2f, dampedDragAnimation.pressProgress)
                    scaleX = scale
                    scaleY = scale
                }
            },
            content = content,
        )
        if (tabWidthPx > 0f) {
            // Reuse the finished bar material inside its bounds and the page beyond them.
            // The lens refracts the accent glyphs together with that material at full resolution.
            val material = rememberCombinedBackdrop(backdrop, panelBackdrop)
            val lensBackdrop = rememberCombinedBackdrop(material, tabsBackdrop)
            Box(
                indicator.drawBackdrop(
                    backdrop = lensBackdrop,
                    shape = { pillShape },
                    effects = {
                        val progress = dampedDragAnimation.pressProgress
                        lens(
                            refractionHeight = (lerp(6f, 10f, progress).dp * opticalScale).toPx(),
                            refractionAmount = (lerp(6f, 14f, progress).dp * opticalScale).toPx(),
                            depthEffect = true,
                            chromaticAberration = 0.5f,
                        )
                    },
                    layerBlock = {
                        val velocity = dampedDragAnimation.velocity / 10f
                        scaleX = dampedDragAnimation.scaleX / (1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f))
                        scaleY = dampedDragAnimation.scaleY * (1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f))
                    },
                    onDrawSurface = {
                        val progress = dampedDragAnimation.pressProgress
                        drawRect(selectionTint, alpha = 0.1f * (1f - progress))
                        drawRect(Color.Black, alpha = 0.03f * progress)
                    },
                )
                    .edgeStroke(shape = pillShape, stroke = { glassRim }, alpha = {
                        lerp(0.45f, 0.95f, dampedDragAnimation.pressProgress)
                    })
                    .innerShadow(shape = pillShape) {
                        val progress = dampedDragAnimation.pressProgress
                        if (progress == 0f) null else InnerShadow(
                            radius = 8.dp * opticalScale * progress,
                            color = Color.Black.copy(alpha = 0.15f),
                            alpha = progress,
                        )
                    }
            )
        }
    }
}

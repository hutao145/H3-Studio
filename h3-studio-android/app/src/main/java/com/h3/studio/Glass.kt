package com.h3.studio

import android.graphics.RuntimeShader
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.h3.studio.effect.BgEffectBackground
import com.h3.studio.effect.ColorBlendToken
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun isInDarkTheme() = MiuixTheme.colorScheme.background.luminance() < 0.5f

val LocalCardBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

val CardShape = RoundedCornerShape(20.dp)

@Composable
fun Modifier.frosted(): Modifier {
    val backdrop = LocalCardBackdrop.current ?: return this
    return textureBlur(
        backdrop = backdrop,
        shape = CardShape,
        blurRadius = 60f,
        colors = BlurColors(blendColors = if (isInDarkTheme()) ColorBlendToken.Overlay_Extra_Thin_Dark else ColorBlendToken.Pured_Regular_Light),
    )
}

@Composable
private fun titleBlend(): List<BlendColorEntry> = if (isInDarkTheme()) listOf(
    BlendColorEntry(Color(0xe6a1a1a1), BlurBlendMode.ColorDodge),
    BlendColorEntry(Color(0x4de6e6e6), BlurBlendMode.LinearLight),
    BlendColorEntry(Color(0xff1af500), BlurBlendMode.Lab),
) else listOf(
    BlendColorEntry(Color(0xcc4a4a4a), BlurBlendMode.ColorBurn),
    BlendColorEntry(Color(0xff4f4f4f), BlurBlendMode.LinearLight),
    BlendColorEntry(Color(0xff1af200), BlurBlendMode.Lab),
)

fun LazyListState.collapse(heroPx: Int): Float =
    if (firstVisibleItemIndex > 0) 1f else (firstVisibleItemScrollOffset / heroPx.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

@Composable
fun HeroPage(
    title: String,
    subtitle: String,
    state: LazyListState,
    onHeroHeight: (Int) -> Unit,
    progress: () -> Float,
    bottomPadding: Int,
    content: LazyListScope.() -> Unit,
) {
    val bg = if (Store.blurMode != BackgroundBlur.Off) rememberLayerBackdrop() else null
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val blend = titleBlend()
    val density = LocalDensity.current
    var heroHeight by remember { mutableStateOf(top + 280.dp) }
    val brandMaterial = if (bg != null) {
        Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .textureBlur(
                backdrop = bg,
                shape = RectangleShape,
                blurRadius = 80f,
                colors = BlurColors(blendColors = blend),
                contentBlendMode = BlendMode.DstIn,
            )
    } else Modifier
    BgEffectBackground(
        dynamicBackground = true,
        modifier = Modifier.fillMaxSize(),
        bgModifier = if (bg != null) Modifier.layerBackdrop(bg) else Modifier,
        alpha = { 1f - progress() },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .onSizeChanged { heroHeight = with(density) { it.height.toDp() } }
                .padding(top = top + 76.dp, bottom = 32.dp)
                .graphicsLayer {
                    val p = progress()
                    alpha = 1f - (p * 1.6f).coerceAtMost(1f)
                    scaleX = 1f - p * 0.06f
                    scaleY = 1f - p * 0.06f
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_about_logo),
                contentDescription = null,
                colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.onSurface),
                modifier = Modifier.size(80.dp).then(brandMaterial),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                title,
                fontSize = 35.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 16.dp).then(brandMaterial),
            )
            Text(
                subtitle,
                fontSize = 14.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp, start = 16.dp, end = 16.dp),
            )
        }
        CompositionLocalProvider(LocalCardBackdrop provides bg) {
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize().scrollEndHaptic().overScrollVertical(),
                contentPadding = PaddingValues(bottom = bottomPadding.dp),
                overscrollEffect = null,
            ) {
                item(key = "hero") {
                    Spacer(Modifier.fillMaxWidth().height(heroHeight).onSizeChanged { onHeroHeight(it.height / 2) })
                }
                content()
            }
        }
    }
}

@Composable
fun GlowBackground(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val shader = remember {
        RuntimeShader(context.resources.openRawResource(R.raw.glow).bufferedReader().readText()).apply {
            fun u(name: String, vararg v: Float) = setFloatUniform(name, v)
            u("uScale2", 0.82f); u("uSpeed2", 0.49f)
            u("uColorInMin", 0.3f); u("uColorInMax", 1f); u("uColorOutMin", 0.3f); u("uColorOutMax", 0.86f)
            u("uColorMidPoint", 0.47f); u("uUseOklab", 1f)
            u("uColorBlack", 0.961f, 0.157f, 0.157f)
            u("uColorMid", 0.604f, 0.659f, 0.961f)
            u("uColorWhite", 0.302f, 0.29f, 0.843f)
            u("uScale", 1.3f); u("uSpeed", 0.4f)
            u("uBrightnessInMin", 0.25f); u("uBrightnessInMax", 1f); u("uBrightnessOutMin", 0.25f); u("uBrightnessOutMax", 1f)
            u("uShowCircle", 1f); u("uCircleThickness", 0.4f); u("uCircleFinalRadius", 1f); u("uCircleYOffset", 0.1f)
            u("uCircleSpeed", 0.9f); u("uCircleColorFreq", 1f); u("uCircleColorSpeed", 0f); u("uCircleEasing", 1.4f)
            u("uCircleAnimationOffset", 0f); u("uMaskDelay", 0.3f); u("uMaskThickness", 0.3f)
            u("uCircleScreenBlend", 1f); u("uCircleAddBlend", 0.04f); u("uCircleColorOffset", 0.25f)
            u("uCircleUVDistort", 0f); u("uColorToDistortWidthRatio", 0.6f)
            u("uDistortStartTime", 0.2f); u("uDistortEndTime", 0.3f); u("uDistortStart", 0f); u("uDistortEnd", 1f)
            u("uStripeFrequency", 0f); u("uStripeStrengthX", 0f); u("uStripeStrengthY", 0f); u("uStripeUVDistort", 0f)
        }
    }
    val brush = remember(shader) { ShaderBrush(shader) }
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) {
            val t = (withFrameNanos { it } - start) / 1e9f
            val u = (t - 120f) % 236f
            time = if (t < 120f) t else if (u < 118f) 120f - u else 2f + u - 118f
        }
    }
    Box(modifier.drawBehind {
        shader.setFloatUniform("uTime", time)
        shader.setFloatUniform("uResolution", size.width, size.height)
        drawRect(brush)
    })
}
package com.h3.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Save
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun MediaScreen(output: Output, url: String) {
    val navigator = LocalNavigator.current
    val resolved = output.copy(sourceUrl = url)
    if (output.video || output.audio) {
        MediaPlayerScreen(resolved, url, onBack = { navigator.back() })
    } else {
        ImageScreen(resolved, url, onBack = { navigator.back() })
    }
}

@Composable
fun MediaLayout(
    title: String,
    name: String,
    onBack: () -> Unit,
    onSave: () -> Unit,
    mediaBackground: Color = MiuixTheme.colorScheme.surfaceContainer,
    controls: @Composable ColumnScope.() -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    val backdrop = rememberPageBackdrop()
    Scaffold(topBar = {
        H3TopAppBar(title = title, backdrop = backdrop, expandable = false, isContentScrolled = true, navigationIcon = {
            IconButton(onClick = onBack, modifier = Modifier.padding(start = 12.dp)) {
                Icon(MiuixIcons.Symbol.Back.toImageVector(), contentDescription = "返回")
            }
        }, actions = {
            IconButton(onClick = onSave, modifier = Modifier.padding(end = 12.dp)) {
                Icon(MiuixIcons.Symbol.Save.toImageVector(), contentDescription = "保存到手机")
            }
        })
    }) { padding ->
        Column(Modifier.fillMaxSize().recordBackdrop(backdrop).padding(padding).padding(horizontal = 16.dp)) {
            content(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp, bottom = 16.dp)
                .clip(RoundedCornerShape(20.dp)).background(mediaBackground))
            Panel(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp), insideMargin = PaddingValues(16.dp)) {
                Text(name, style = MiuixTheme.textStyles.body2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                controls()
            }
        }
    }
}

@Composable
private fun ImageScreen(output: Output, url: String, onBack: () -> Unit) {
    var scale by remember(url) { mutableFloatStateOf(1f) }
    var offset by remember(url) { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(Size.Zero) }
    var imageSize by remember(url) { mutableStateOf(Size.Zero) }
    var loading by remember(url) { mutableStateOf(true) }
    var failed by remember(url) { mutableStateOf(false) }
    var revision by remember(url) { mutableIntStateOf(0) }
    val context = LocalContext.current
    val request = remember(url, revision) { ImageRequest.Builder(context).data(url).crossfade(true).build() }

    fun bound(pan: Offset, zoom: Float): Offset {
        if (imageSize.width <= 0 || imageSize.height <= 0) return Offset.Zero
        val fit = minOf(viewport.width / imageSize.width, viewport.height / imageSize.height)
        val horizontal = ((imageSize.width * fit * zoom - viewport.width) / 2).coerceAtLeast(0f)
        val vertical = ((imageSize.height * fit * zoom - viewport.height) / 2).coerceAtLeast(0f)
        return Offset(pan.x.coerceIn(-horizontal, horizontal), pan.y.coerceIn(-vertical, vertical))
    }

    MediaLayout(title = "图片", name = output.displayName.ifBlank { output.filename }, onBack = onBack, onSave = { Store.save(output) }, controls = {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("双指缩放 · 双击放大",
                style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Spacer(Modifier.weight(1f))
            TextButton(text = if (scale > 1.01f) "复位" else "放大", enabled = !loading && !failed,
                onClick = { scale = if (scale > 1.01f) 1f else 2f; offset = Offset.Zero },
                minHeight = 40.dp, insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp))
        }
    }) { modifier ->
        Box(modifier.onSizeChanged { viewport = Size(it.width.toFloat(), it.height.toFloat()); offset = bound(offset, scale) }.clipToBounds(), contentAlignment = Alignment.Center) {
            AsyncImage(
                model = request, contentDescription = output.displayName.ifBlank { output.filename }, contentScale = ContentScale.Fit,
                onLoading = { loading = true; failed = false },
                onError = { loading = false; failed = true },
                onSuccess = { state -> loading = false; failed = false; imageSize = Size(state.result.drawable.intrinsicWidth.toFloat(), state.result.drawable.intrinsicHeight.toFloat()) },
                modifier = Modifier.fillMaxSize()
                    .pointerInput(url) { detectTapGestures(onDoubleTap = { scale = if (scale > 1.01f) 1f else 2f; offset = Offset.Zero }) }
                    .pointerInput(url) { detectTransformGestures { centroid, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 5f)
                        val center = Offset(viewport.width / 2, viewport.height / 2)
                        offset = bound((offset - (centroid - center)) * (nextScale / scale) + (centroid - center) + pan, nextScale)
                        scale = nextScale
                    } }
                    .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
            )
            if (loading) InfiniteProgressIndicator(modifier = Modifier.size(32.dp))
            if (failed) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("图片未能加载", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                TextButton(text = "重新加载", onClick = { revision++ })
            }
        }
    }
}

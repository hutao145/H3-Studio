package com.h3.studio

import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton

@Composable
fun MediaPreview() {
    val output = Store.previewOutput ?: return
    val url = Store.mediaUrl(output)
    Dialog(onDismissRequest = { Store.previewOutput = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            TextButton("关闭", onClick = { Store.previewOutput = null }, modifier = Modifier.align(Alignment.End))
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (output.video || output.audio) {
                    val context = LocalContext.current
                    var error by remember(url) { mutableStateOf<String?>(null) }
                    val player = remember(url) {
                        VideoView(context).apply {
                            setMediaController(MediaController(context).also { it.setAnchorView(this) })
                            setVideoURI(Uri.parse(url))
                            setOnPreparedListener { start() }
                            setOnErrorListener { _, _, _ -> error = "无法播放此素材，可保存后用本地播放器打开"; true }
                        }
                    }
                    DisposableEffect(player) { onDispose { player.stopPlayback() } }
                    AndroidView(factory = { player }, modifier = Modifier.fillMaxSize())
                    error?.let { Text(it, color = Color.White, modifier = Modifier.padding(24.dp)) }
                } else {
                    var scale by remember(url) { mutableFloatStateOf(1f) }
                    var offset by remember(url) { mutableStateOf(Offset.Zero) }
                    val transform = rememberTransformableState { zoom, pan, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        offset = if (scale == 1f) Offset.Zero else offset + pan
                    }
                    AsyncImage(
                        model = url, contentDescription = output.filename, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().transformable(transform).graphicsLayer {
                            scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
                        },
                    )
                }
            }
        }
    }
}

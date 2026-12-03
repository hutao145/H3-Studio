package com.h3.studio

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun GenerationPreviewScreen(promptId: String) {
    val active = Store.previewPromptId == promptId || Store.runningId == promptId
    val waiting = active && (Store.runningId != promptId || !Store.runningOnAnotherClient)
    val preview = Store.generationPreview?.takeIf { it.promptId == promptId }
    val media = preview?.media
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val foreground = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val status = when {
        !Store.connected -> "连接中断"
        !active -> "预览已结束"
        media == null && !waiting -> "此任务在另一个客户端提交"
        media == null -> "等待预览画面"
        else -> listOfNotNull(preview.pass, if (media.total > 0) "${media.step} / ${media.total}"
            else Store.progress?.let { "${(it * 100).toInt()}%" }).ifEmpty { listOf("正在生成") }.joinToString(" · ")
    }
    SecondaryPage("生成预览") {
        item(key = "generation-preview") {
            Panel(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                insideMargin = PaddingValues(16.dp),
            ) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp))
                        .background(MiuixTheme.colorScheme.surfaceContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        media?.mime == "video/mp4" -> PreviewVideo(media, foreground)
                        media != null -> PreviewImage(media, foreground)
                        waiting && Store.connected -> InfiniteProgressIndicator()
                    }
                }
                Text(status, style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
}

@Composable
private fun PreviewImage(media: PreviewMedia, foreground: Boolean) {
    val drawable by produceState<Drawable?>(null, media.bytes) {
        val next = withContext(Dispatchers.Default) {
            try {
                ImageDecoder.decodeDrawable(ImageDecoder.createSource(media.bytes.asByteBuffer()))
            } catch (_: java.io.IOException) {
                null
            }
        }
        if (next != null) value = next
    }
    if (drawable == null) {
        InfiniteProgressIndicator()
    } else {
        AndroidView(
            factory = { ImageView(it).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = "生成预览画面"
            } },
            modifier = Modifier.fillMaxSize(),
            onRelease = { (it.drawable as? AnimatedImageDrawable)?.stop() },
            update = { view ->
                if (view.drawable !== drawable) {
                    (view.drawable as? AnimatedImageDrawable)?.stop()
                    view.setImageDrawable(drawable)
                }
                (view.drawable as? AnimatedImageDrawable)?.apply {
                    repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    if (foreground) start() else stop()
                }
            },
        )
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PreviewVideo(media: PreviewMedia, foreground: Boolean) {
    val context = LocalContext.current
    val background = MiuixTheme.colorScheme.surfaceContainer.toArgb()
    val player = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f
        }
    }
    var failed by remember(media.bytes) { mutableStateOf(false) }
    DisposableEffect(player, media.bytes) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { failed = true }
        }
        player.addListener(listener)
        val bytes = media.bytes.toByteArray()
        player.setMediaSource(ProgressiveMediaSource.Factory { ByteArrayDataSource(bytes) }
            .createMediaSource(MediaItem.fromUri("preview:///render.mp4")))
        player.prepare()
        onDispose { player.removeListener(listener) }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(player, foreground) { player.playWhenReady = foreground }
    AndroidView(
        factory = {
            (LayoutInflater.from(it).inflate(R.layout.media_player, null) as PlayerView).apply {
                this.player = player
                setKeepContentOnPlayerReset(true)
            }
        },
        modifier = Modifier.fillMaxSize(),
        update = { it.setShutterBackgroundColor(background); it.setBackgroundColor(background) },
    )
    if (failed) Text("无法播放预览", color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.background(MiuixTheme.colorScheme.surfaceContainer).padding(12.dp))
}

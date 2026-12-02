package com.h3.studio

import android.view.LayoutInflater
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.VolumeOff
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun MediaPlayerScreen(output: Output, url: String, onBack: () -> Unit, extraControls: @Composable () -> Unit = {}) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var position by rememberSaveable(url) { mutableLongStateOf(0L) }
    var duration by remember(url) { mutableLongStateOf(0L) }
    var playing by remember(url) { mutableStateOf(false) }
    var playRequested by remember(url) { mutableStateOf(false) }
    var videoRatio by remember(url) { mutableFloatStateOf(16f / 9f) }
    var state by remember(url) { mutableIntStateOf(Player.STATE_IDLE) }
    var failed by remember(url) { mutableStateOf(false) }
    var muted by rememberSaveable { mutableStateOf(false) }
    var seeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableFloatStateOf(0f) }
    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            setHandleAudioBecomingNoisy(true)
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                playing = player.isPlaying
                playRequested = player.playWhenReady
                state = player.playbackState
                duration = player.duration.coerceAtLeast(0L)
            }
            override fun onPlayerError(error: PlaybackException) { failed = true }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) videoRatio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }
        }
        player.addListener(listener)
        player.setMediaItem(MediaItem.fromUri(url), position)
        player.prepare()
        onDispose { position = player.currentPosition; player.removeListener(listener); player.release() }
    }
    DisposableEffect(owner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) player.pause()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(player) { while (isActive) { position = player.currentPosition; delay(250) } }
    LaunchedEffect(muted, player) { player.volume = if (muted) 0f else 1f }
    val canPlay = !failed && state != Player.STATE_IDLE
    val background = MiuixTheme.colorScheme.surfaceContainer.toArgb()
    val name = output.displayName.ifBlank { output.filename }.ifBlank { if (output.audio) "音频素材" else "视频素材" }
    fun togglePlayback() {
        if (playRequested) player.pause() else {
            if (state == Player.STATE_ENDED) player.seekTo(0)
            player.play()
        }
    }
    MediaLayout(title = if (output.audio) "音频" else "视频", name = name, onBack = onBack, onSave = { Store.save(output) },
        mediaBackground = MiuixTheme.colorScheme.surface, controls = {
        Slider(value = if (seeking) seekFraction else if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
            enabled = canPlay && duration > 0, onValueChange = { seeking = true; seekFraction = it },
            onValueChangeFinished = { player.seekTo((seekFraction * duration).toLong()); position = player.currentPosition; seeking = false },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(mediaTime(if (seeking) (seekFraction * duration).toLong() else position), style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Text(mediaTime(duration), style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { muted = !muted }, minHeight = 48.dp, minWidth = 48.dp) {
                Icon(if (muted) MiuixIcons.Symbol.VolumeOff.toImageVector() else MiuixIcons.Symbol.VolumeUp.toImageVector(),
                    contentDescription = if (muted) "取消静音" else "静音", modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = { togglePlayback() }, enabled = canPlay, minHeight = 48.dp,
                colors = ButtonDefaults.buttonColorsPrimary(), insideMargin = PaddingValues(horizontal = 24.dp, vertical = 12.dp)) {
                Icon(if (playRequested && state != Player.STATE_ENDED) MiuixIcons.Symbol.Pause.toImageVector() else MiuixIcons.Symbol.Play.toImageVector(), contentDescription = null, modifier = Modifier.size(20.dp))
                Text(if (state == Player.STATE_ENDED) "重播" else if (playRequested) "暂停" else "播放", modifier = Modifier.padding(start = 8.dp))
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(48.dp))
        }
        extraControls()
    }) { modifier ->
        BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
            val videoWidth = minOf(maxWidth, maxHeight * videoRatio)
            if (!output.audio) AndroidView(
                factory = { viewContext ->
                    (LayoutInflater.from(viewContext).inflate(R.layout.media_player, null) as PlayerView).apply {
                        this.player = player
                        setShutterBackgroundColor(background)
                        setBackgroundColor(background)
                    }
                },
                update = { playerView -> playerView.keepScreenOn = playing; playerView.setBackgroundColor(background); playerView.setShutterBackgroundColor(background) },
                modifier = Modifier.size(videoWidth, videoWidth / videoRatio).clip(RoundedCornerShape(20.dp)),
            ) else Icon(MiuixIcons.Symbol.Music1.toImageVector(), contentDescription = "音频", modifier = Modifier.size(64.dp), tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            if (!failed && state in listOf(Player.STATE_IDLE, Player.STATE_BUFFERING)) InfiniteProgressIndicator(modifier = Modifier.size(32.dp))
            if (failed) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(24.dp)) {
                Text("无法播放此素材", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                TextButton(text = "重新加载", onClick = { failed = false; player.prepare() })
            }
        }
    }
}

fun mediaTime(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0) / 1000
    return if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    else "%02d:%02d".format(seconds / 60, seconds % 60)
}

package com.h3.studio

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val frameCache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}
private val frameSlots = Semaphore(2)

internal fun videoNameFromUrl(url: String): String {
    val uri = Uri.parse(url)
    return uri.getQueryParameter("filename") ?: uri.lastPathSegment ?: "video.mp4"
}

@Composable
internal fun VideoPoster(url: String, name: String, modifier: Modifier, fallbackCover: String? = null, onClick: () -> Unit) {
    val frame by key(url) {
        produceState<Bitmap?>(initialValue = frameCache.get(url)) {
            if (value != null) return@produceState
            value = frameSlots.withPermit {
                withContext(Dispatchers.IO) {
                    frameCache.get(url) ?: try {
                        MediaMetadataRetriever().use { reader ->
                            reader.setDataSource(url, emptyMap())
                            val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                            val timeUs = minOf(1_000L, duration / 2) * 1_000L
                            reader.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 270)
                        }?.also { frameCache.put(url, it) }
                    } catch (_: RuntimeException) { null } catch (_: java.io.IOException) { null }
                }
            }
        }
    }
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(MiuixTheme.colorScheme.surfaceContainerHigh)
        .clickable(onClickLabel = "预览$name", onClick = onClick), contentAlignment = Alignment.Center) {
        frame?.let { Image(it.asImageBitmap(), name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            ?: fallbackCover?.let { AsyncImage(it, name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        Box(Modifier.size(38.dp).background(Color.Black.copy(alpha = 0.48f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(MiuixIcons.Symbol.Play.toImageVector(), contentDescription = "预览$name", tint = Color.White, modifier = Modifier.size(19.dp))
        }
    }
}

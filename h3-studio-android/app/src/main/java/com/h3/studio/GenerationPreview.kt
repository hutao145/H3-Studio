package com.h3.studio

import okio.Buffer
import okio.ByteString
import okio.ByteString.Companion.decodeBase64
import org.json.JSONObject

internal data class PreviewMedia(
    val bytes: ByteString,
    val mime: String,
    val promptId: String? = null,
    val step: Int = 0,
    val total: Int = 0,
) {
    companion object {
        fun fromKj(data: JSONObject): PreviewMedia? {
            val step = data.optInt("step")
            if (step == 0) return null
            val mime = data.optString("mime", "image/jpeg")
            if (mime !in listOf("video/mp4", "image/webp", "image/jpeg", "image/png")) return null
            val bytes = data.optString("image").decodeBase64()?.takeIf { it.size > 0 } ?: return null
            return PreviewMedia(bytes, mime, step = step, total = data.optInt("total"))
        }

        fun fromComfy(bytes: ByteString): PreviewMedia? {
            if (bytes.size <= 8) return null
            val frame = Buffer().write(bytes)
            val type = frame.readInt()
            if (type == 1) {
                val mime = when (frame.readInt()) {
                    1 -> "image/jpeg"
                    2 -> "image/png"
                    else -> return null
                }
                return PreviewMedia(frame.readByteString(), mime)
            }
            if (type != 4) return null
            val length = frame.readInt().toLong()
            if (length <= 0 || length >= frame.size) return null
            val metadata = runCatching { JSONObject(frame.readUtf8(length)) }.getOrNull() ?: return null
            return PreviewMedia(frame.readByteString(), metadata.optString("image_type", "image/jpeg"),
                promptId = metadata.optString("prompt_id").ifBlank { null })
        }
    }
}

internal data class GenerationPreview(val promptId: String, val node: String, val media: PreviewMedia) {
    val pass: String?
        get() = when (node.substringBefore(':').substringBefore('_')) {
            "6011" -> "一采"
            "6005" -> "二采"
            else -> null
        }
}

package com.lifeos.app.domain.chat

import org.json.JSONObject
import java.util.Base64

enum class MessageStatus { Queued, Sending, Sent, Failed, Received }

/** A file sent in chat: where the sealed bytes are on the server and the key to open them. */
data class MediaRef(
    val type: MediaType,
    val id: String,
    val key: ByteArray,
    val mime: String,
    val name: String = "",
    val size: Long = 0,
    val durationMs: Long = 0,
) {
    override fun equals(other: Any?) = other is MediaRef && type == other.type && id == other.id && key.contentEquals(other.key) &&
        mime == other.mime && name == other.name && size == other.size && durationMs == other.durationMs
    override fun hashCode() = id.hashCode()
}

/**
 * What travels inside the encrypted envelope. Only the two phones ever see it.
 * [id] is the sender's message id; [at] the sender's clock. A media message carries [media]
 * and its caption in [text].
 */
data class ChatPayload(val type: String, val id: String, val text: String = "", val at: Long = 0, val media: MediaRef? = null) {
    fun encode(): ByteArray {
        val o = JSONObject().put("v", 1).put("t", type).put("id", id).put("text", text).put("at", at)
        media?.let { m ->
            o.put("m", JSONObject().put("type", m.type.name).put("id", m.id).put("k", Base64.getEncoder().encodeToString(m.key))
                .put("mime", m.mime).put("name", m.name).put("size", m.size).put("dur", m.durationMs))
        }
        return o.toString().toByteArray()
    }

    companion object {
        const val TEXT = "text"
        const val MEDIA = "media"
        const val MAX_TEXT = 8_000
        private val mediaId = Regex("[0-9a-f-]{36}")

        fun text(id: String, text: String, at: Long) = ChatPayload(TEXT, id, text.take(MAX_TEXT), at)

        fun media(id: String, caption: String, at: Long, media: MediaRef) = ChatPayload(MEDIA, id, caption.take(MAX_TEXT), at, media)

        fun decode(b: ByteArray): ChatPayload? = runCatching {
            val o = JSONObject(String(b))
            if (o.optInt("v") != 1) return null
            val t = o.getString("t")
            val media = if (t == MEDIA) {
                val m = o.getJSONObject("m")
                val id = m.getString("id")
                if (!mediaId.matches(id)) return null
                MediaRef(
                    MediaType.fromName(m.optString("type")) ?: MediaType.File, id, Base64.getDecoder().decode(m.getString("k")),
                    m.optString("mime").take(100).ifBlank { "application/octet-stream" }, m.optString("name").take(200),
                    m.optLong("size").coerceAtLeast(0), m.optLong("dur").coerceAtLeast(0),
                )
            } else null
            ChatPayload(t, o.getString("id").take(64), o.optString("text").take(MAX_TEXT), o.optLong("at"), media)
        }.getOrNull()
    }
}

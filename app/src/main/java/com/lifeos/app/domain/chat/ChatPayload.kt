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

/** The group a message belongs to, as the sender sees it now (the newest one from a member wins). */
data class GroupRef(val id: String, val name: String, val members: List<String>)

/**
 * What travels inside the encrypted envelope. Only the two phones ever see it.
 * [id] is the sender's message id; [at] the sender's clock. A media message carries [media]
 * and its caption in [text].
 */
data class ChatPayload(val type: String, val id: String, val text: String = "", val at: Long = 0, val media: MediaRef? = null, val group: GroupRef? = null) {
    fun encode(): ByteArray {
        val o = JSONObject().put("v", 1).put("t", type).put("id", id).put("text", text).put("at", at)
        media?.let { m ->
            o.put("m", JSONObject().put("type", m.type.name).put("id", m.id).put("k", Base64.getEncoder().encodeToString(m.key))
                .put("mime", m.mime).put("name", m.name).put("size", m.size).put("dur", m.durationMs))
        }
        group?.let { g -> o.put("g", JSONObject().put("id", g.id).put("name", g.name).put("members", org.json.JSONArray(g.members))) }
        return o.toString().toByteArray()
    }

    companion object {
        const val TEXT = "text"
        const val MEDIA = "media"
        /** A group change (created, renamed, people added, someone left); [text] says which. */
        const val GROUP = "group"
        /** "I could not open your messages; I made a new session — send me again what you sent after [text] (millis)." */
        const val RESEND = "resend"
        /** A call signal ([CallSignal] JSON in [text]); never stored as a message. */
        const val CALL = "call"
        const val MAX_GROUP = 64
        private val groupId = Regex("[0-9a-f]{32}")
        private val uid = Regex("[A-Za-z0-9_-]{1,128}")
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
            val group = o.optJSONObject("g")?.let { g ->
                val id = g.getString("id")
                val arr = g.getJSONArray("members")
                val members = (0 until arr.length()).map { arr.getString(it) }.distinct()
                if (!groupId.matches(id) || members.size > MAX_GROUP || !members.all(uid::matches)) return null
                GroupRef(id, g.optString("name").trim().take(60), members)
            }
            ChatPayload(t, o.getString("id").take(64), o.optString("text").take(if (t == CALL) CallSignal.MAX_SDP + 200 else MAX_TEXT), o.optLong("at"), media, group)
        }.getOrNull()
    }
}

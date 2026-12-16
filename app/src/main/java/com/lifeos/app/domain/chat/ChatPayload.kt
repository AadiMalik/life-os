package com.lifeos.app.domain.chat

import org.json.JSONObject

enum class MessageStatus { Queued, Sending, Sent, Failed, Received }

/**
 * What travels inside the encrypted envelope. Only the two phones ever see it.
 * [id] is the sender's message id; [at] the sender's clock.
 */
data class ChatPayload(val type: String, val id: String, val text: String = "", val at: Long = 0) {
    fun encode(): ByteArray = JSONObject().put("v", 1).put("t", type).put("id", id).put("text", text).put("at", at).toString().toByteArray()

    companion object {
        const val TEXT = "text"
        const val MAX_TEXT = 8_000

        fun text(id: String, text: String, at: Long) = ChatPayload(TEXT, id, text.take(MAX_TEXT), at)

        fun decode(b: ByteArray): ChatPayload? = runCatching {
            val o = JSONObject(String(b))
            if (o.optInt("v") != 1) return null
            ChatPayload(o.getString("t"), o.getString("id").take(64), o.optString("text").take(MAX_TEXT), o.optLong("at"))
        }.getOrNull()
    }
}

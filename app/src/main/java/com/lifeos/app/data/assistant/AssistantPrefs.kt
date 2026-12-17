package com.lifeos.app.data.assistant

import android.content.Context
import com.lifeos.app.domain.ReplyLanguage
import com.lifeos.app.domain.VoiceLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Assistant settings kept on the phone: reply language and voice language. */
object AssistantPrefs {
    private const val FILE = "assistant"
    private val _reply = MutableStateFlow(ReplyLanguage.App)
    private val _voice = MutableStateFlow(VoiceLanguage.Phone)
    val reply: StateFlow<ReplyLanguage> = _reply
    val voice: StateFlow<VoiceLanguage> = _voice

    fun load(context: Context) {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        _reply.value = ReplyLanguage.fromKey(p.getString("reply", null))
        _voice.value = VoiceLanguage.fromKey(p.getString("voice", null))
    }

    fun setReply(context: Context, v: ReplyLanguage) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("reply", v.name).apply()
        _reply.value = v
    }

    fun setVoice(context: Context, v: VoiceLanguage) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("voice", v.name).apply()
        _voice.value = v
    }
}

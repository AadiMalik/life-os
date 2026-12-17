package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class VoiceInputTest {
    @Test fun language() {
        assertEquals("ur-PK", VoiceInput.languageTag(AppLanguage.Urdu, Locale.US))
        assertEquals("ur-PK", VoiceInput.languageTag(AppLanguage.System, Locale("ur", "PK")))
        assertEquals("en-PK", VoiceInput.languageTag(AppLanguage.English, Locale("en", "PK")))
    }
}

class VoiceRetryTest {
    @Test fun voiceSettingPicksTheLanguage() {
        assertEquals("ur-PK", VoiceInput.languageTag(VoiceLanguage.Urdu, AppLanguage.English, Locale.US))
        assertEquals("en-US", VoiceInput.languageTag(VoiceLanguage.English, AppLanguage.Urdu, Locale("ur", "PK")))
        assertEquals("en-GB", VoiceInput.languageTag(VoiceLanguage.English, AppLanguage.System, Locale.UK))
        assertEquals("ur-PK", VoiceInput.languageTag(VoiceLanguage.Phone, AppLanguage.Urdu, Locale.US))
    }

    @Test fun missingOfflineLanguageRetriesOnlineOnceThenStops() {
        assertEquals(VoiceInput.Next.RetryOnline, VoiceInput.afterError(VoiceInput.ERROR_LANGUAGE_UNAVAILABLE, wasOffline = true))
        assertEquals(VoiceInput.Next.Stop(VoiceInput.Why.NoLanguage), VoiceInput.afterError(VoiceInput.ERROR_LANGUAGE_UNAVAILABLE, wasOffline = false))
        assertEquals(VoiceInput.Next.RetryOnline, VoiceInput.afterError(VoiceInput.ERROR_SERVER, wasOffline = true))
    }

    @Test fun silenceStopsWithAMessageInsteadOfLooping() {
        assertEquals(VoiceInput.Next.Stop(VoiceInput.Why.NotHeard), VoiceInput.afterError(VoiceInput.ERROR_NO_MATCH, wasOffline = true))
        assertEquals(VoiceInput.Next.Stop(VoiceInput.Why.NotHeard), VoiceInput.afterError(VoiceInput.ERROR_SPEECH_TIMEOUT, wasOffline = false))
        assertEquals(VoiceInput.Next.Stop(VoiceInput.Why.NoInternet), VoiceInput.afterError(VoiceInput.ERROR_NETWORK, wasOffline = false))
        assertEquals(VoiceInput.Next.Stop(VoiceInput.Why.NoPermission), VoiceInput.afterError(VoiceInput.ERROR_INSUFFICIENT_PERMISSIONS, wasOffline = true))
    }

    @Test fun replyLanguages() {
        assertEquals(null, ReplyLanguage.App.locale())
        assertEquals("Latn", ReplyLanguage.RomanUrdu.locale()!!.script)
        assertEquals(ReplyLanguage.App, ReplyLanguage.fromKey("x"))
        assertEquals(true, LocalAi.prompt(listOf("Today"), "agli dawai?", urdu = false, reply = ReplyLanguage.RomanUrdu).contains("Roman Urdu (Urdu written in English letters)"))
        assertEquals(true, LocalAi.prompt(listOf("Today"), "next?", urdu = false, reply = ReplyLanguage.Urdu).contains("Urdu script"))
    }
}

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

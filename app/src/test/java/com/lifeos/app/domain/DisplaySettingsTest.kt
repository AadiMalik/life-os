package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class DisplaySettingsTest {
    @Test fun knownTagsMapToLanguages() {
        assertEquals(AppLanguage.English, AppLanguage.fromTag("en"))
        assertEquals(AppLanguage.Urdu, AppLanguage.fromTag("ur"))
    }

    @Test fun missingOrUnknownTagFollowsThePhone() {
        assertEquals(AppLanguage.System, AppLanguage.fromTag(null))
        assertEquals(AppLanguage.System, AppLanguage.fromTag(""))
        assertEquals(AppLanguage.System, AppLanguage.fromTag("fr"))
    }

    @Test fun elderModeEnlargesText() {
        assertEquals(1.3f, DisplaySettings.fontScale(1f, elderMode = true), 0.001f)
        assertEquals(1f, DisplaySettings.fontScale(1f, elderMode = false), 0.001f)
    }

    @Test fun elderModeKeepsThePhonesOwnSizeAndCapsAtTwice() {
        assertEquals(1.56f, DisplaySettings.fontScale(1.2f, elderMode = true), 0.001f)
        assertEquals(2f, DisplaySettings.fontScale(1.8f, elderMode = true), 0.001f)
    }
}

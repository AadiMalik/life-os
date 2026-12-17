package com.lifeos.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.core.theme.Profession
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/** The real app starts: Application, every service it wires up, and MainActivity through resume. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppStartTest {
    @Test fun firstStartAndOnboardedStart() {
        val app = ApplicationProvider.getApplicationContext<Application>() as LifeOsApp
        Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertFalse(c.get().isFinishing)
        }
        runBlocking { app.container.prefs.save("Ayesha", Profession.Doctor) }
        Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertFalse(c.get().isFinishing)
        }
    }
}

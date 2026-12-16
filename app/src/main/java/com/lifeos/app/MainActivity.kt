package com.lifeos.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifeos.app.core.theme.ElderScale
import com.lifeos.app.core.theme.LifeOsTheme
import com.lifeos.app.data.prefs.LanguageStore
import com.lifeos.app.data.prefs.UserProfile
import com.lifeos.app.feature.onboarding.ProfileScreen
import com.lifeos.app.navigation.LifeOsRoot

class MainActivity : ComponentActivity() {
    /** Keeps the splash screen up until the saved profile is read, so no blank frame shows. */
    private var profileLoaded = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LanguageStore.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { !profileLoaded }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as LifeOsApp).container
        setContent {
            val profile: UserProfile? by container.prefs.profile.collectAsStateWithLifecycle(initialValue = null)
            val p = profile ?: return@setContent
            SideEffect { profileLoaded = true }
            LifeOsTheme(p.profession) {
                ElderScale(p.elderMode) {
                    if (!p.onboarded) ProfileScreen(container) else LifeOsRoot(container, p)
                }
            }
        }
    }
}

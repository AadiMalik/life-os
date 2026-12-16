package com.lifeos.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifeos.app.core.theme.LifeOsTheme
import com.lifeos.app.data.prefs.UserProfile
import com.lifeos.app.feature.onboarding.ProfileScreen
import com.lifeos.app.navigation.LifeOsRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as LifeOsApp).container
        setContent {
            val profile: UserProfile? by container.prefs.profile.collectAsStateWithLifecycle(initialValue = null)
            val p = profile ?: return@setContent
            LifeOsTheme(p.profession) {
                if (!p.onboarded) ProfileScreen(container) else LifeOsRoot(container, p)
            }
        }
    }
}

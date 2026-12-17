package com.lifeos.app

import android.content.Context
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifeos.app.core.theme.ElderScale
import com.lifeos.app.core.theme.LifeOsTheme
import com.lifeos.app.core.ui.ProfessionBackground
import com.lifeos.app.data.prefs.LanguageStore
import com.lifeos.app.data.prefs.UserProfile
import com.lifeos.app.domain.LockRules
import com.lifeos.app.feature.lock.Biometric
import com.lifeos.app.feature.lock.LockScreen
import com.lifeos.app.feature.onboarding.ProfileScreen
import com.lifeos.app.navigation.LifeOsRoot

/** A FragmentActivity because the fingerprint prompt needs one. */
class MainActivity : FragmentActivity() {
    /** Keeps the splash screen up until the saved profile is read, so no blank frame shows. */
    private var profileLoaded = false

    /** True while the app lock screen must be shown. */
    private var locked by mutableStateOf(false)
    private var backgroundedAt: Long? = null

    private val container get() = (application as LifeOsApp).container

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LanguageStore.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { !profileLoaded }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // A restart for a language change or rotation keeps an unlocked app unlocked.
        // Keep dose alarms in step with the medicines (runs once now and after every change).
        lifecycleScope.launch { container.database.medicineDao().observeAllActive().collect { container.reminders.rescheduleAll() } }
        lifecycleScope.launch { container.database.appointmentDao().observeOpen().collect { container.appointmentReminders.rescheduleAll() } }
        lifecycleScope.launch { container.database.billDao().observeUnpaid().collect { container.billReminders.rescheduleAll() } }
        lifecycleScope.launch { container.database.documentDao().observeAll().collect { container.documentReminders.rescheduleAll() } }
        lifecycleScope.launch { container.database.reminderDao().observeAll().collect { container.reminderAlarms.rescheduleAll() } }
        // Chat follows sign-in: connect when someone signs in while the app is open, drop on sign-out.
        lifecycleScope.launch {
            container.auth.currentUser.map { it?.uid }.distinctUntilChanged().collect { uid ->
                if (uid == null) container.chat.stop()
                else if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) container.chat.start()
            }
        }
        // Keep the lock-screen emergency card up to date with member details, medicines and contacts.
        lifecycleScope.launch {
            combine(container.database.familyDao().observeAll(), container.database.medicineDao().observeAllActive(), container.emergency.contacts) { _, _, _ -> }
                .collect { container.emergencyCard.refresh() }
        }
        openChatFrom(intent)
        callFrom(intent)
        // Ring and talk over the lock screen while a call is live.
        lifecycleScope.launch {
            container.calls.state.collect { s ->
                val live = s !is com.lifeos.app.domain.chat.CallState.Idle && s !is com.lifeos.app.domain.chat.CallState.Ended
                if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(live); setTurnScreenOn(live) }
            }
        }
        locked = container.lock.enabled && savedInstanceState?.getBoolean(KEY_UNLOCKED) != true
        setContent {
            val profile: UserProfile? by container.prefs.profile.collectAsStateWithLifecycle(initialValue = null)
            val p = profile ?: return@setContent
            SideEffect { profileLoaded = true }
            LifeOsTheme(p.profession) {
                ElderScale(p.elderMode) {
                    when {
                        locked -> Box(Modifier.fillMaxSize()) {
                            ProfessionBackground(p.profession)
                            val lock = container.lock
                            val bio = lock.useBiometric && Biometric.available(this@MainActivity)
                            LockScreen(
                                pinLength = lock.pinLength,
                                check = lock::check,
                                waitRemaining = { lock.waitRemaining() },
                                onUnlocked = { locked = false },
                                onBiometric = if (bio) {
                                    { Biometric.prompt(this@MainActivity) { lock.resetFailures(); locked = false } }
                                } else null,
                            )
                        }
                        !p.onboarded -> ProfileScreen(container)
                        else -> LifeOsRoot(container, p)
                    }
                    com.lifeos.app.feature.call.CallOverlay(container)
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openChatFrom(intent)
        callFrom(intent)
    }

    /** The ringing notification: Accept answers once the call screen is up. */
    private fun callFrom(intent: android.content.Intent?) {
        when (intent?.action) {
            com.lifeos.app.data.call.CallNotices.ACTION_ACCEPT -> container.acceptCall.value = true
            com.lifeos.app.data.call.CallNotices.ACTION_SHOW -> {}
            else -> return
        }
        intent.action = null
    }

    /** A tapped chat notification: open that chat (after the PIN, if the app is locked). */
    private fun openChatFrom(intent: android.content.Intent?) {
        if (intent?.action != com.lifeos.app.data.chat.ChatNotifier.ACTION_OPEN_CHAT) return
        intent.getStringExtra(com.lifeos.app.data.chat.ChatNotifier.EXTRA_PEER)?.let { container.openChat.value = it }
        intent.action = null
    }

    override fun onStart() {
        super.onStart()
        container.chatPresence.foreground = true
        container.chat.start()
        val away = backgroundedAt ?: return
        if (LockRules.shouldLock(container.lock.enabled, away, System.currentTimeMillis())) locked = true
        backgroundedAt = null
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) { container.chatPresence.foreground = false; container.chat.stop(); container.hotword.stop() }
        if (!isChangingConfigurations) backgroundedAt = System.currentTimeMillis()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Only a configuration change (rotation, language) may skip the PIN; never a restore after
        // Android closed the app in the background.
        outState.putBoolean(KEY_UNLOCKED, !locked && isChangingConfigurations)
    }

    private companion object {
        const val KEY_UNLOCKED = "unlocked"
    }
}

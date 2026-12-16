package com.lifeos.app.screenshot

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.lifeos.app.AppContainer
import com.lifeos.app.core.theme.LifeOsTheme
import com.lifeos.app.core.theme.Profession
import com.lifeos.app.core.ui.BottomBar
import com.lifeos.app.core.ui.ProfessionBackground
import com.lifeos.app.core.ui.Tab
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.Medicine
import com.lifeos.app.data.prefs.UserProfile
import com.lifeos.app.feature.assistant.AssistantScreen
import com.lifeos.app.feature.chat.ChatsScreen
import com.lifeos.app.feature.health.HealthScreen
import com.lifeos.app.feature.home.HomeScreen
import com.lifeos.app.feature.onboarding.ProfileScreen
import com.lifeos.app.feature.settings.SettingsScreen
import com.lifeos.app.feature.things.ScanScreen
import com.lifeos.app.feature.things.ThingsScreen
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Draws the key screens on the JVM (no phone needed).
 *
 * `./gradlew testDebugUnitTest` only checks that every screen draws without crashing.
 * `./gradlew recordRoborazziDebug` also saves the pictures into docs/screenshots/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
class ScreensScreenshotTest {

    // Half size keeps the committed pictures small (about 585 x 1266) but still clear.
    private val options = RoborazziOptions(recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5))

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val container by lazy { AppContainer(ApplicationProvider.getApplicationContext<Application>()) }

    private fun profile(p: Profession) = UserProfile(name = "Ayesha", profession = p, onboarded = true)

    @Composable
    private fun Frame(p: Profession, tab: Tab? = null, content: @Composable BoxScope.() -> Unit) {
        LifeOsTheme(p) {
            Box(Modifier.fillMaxSize()) {
                ProfessionBackground(p)
                content()
                if (tab != null) {
                    Box(Modifier.align(Alignment.BottomCenter)) {
                        BottomBar(p, tab.route, onTab = {}, onAssistant = {})
                    }
                }
            }
        }
    }

    /** [waitFor]: text that must be on screen first, for screens that load from the database. */
    private fun shoot(name: String, waitFor: String? = null, content: @Composable () -> Unit) {
        compose.setContent(content)
        if (waitFor != null) {
            compose.waitUntil(timeoutMillis = 10_000) {
                compose.onAllNodesWithText(waitFor, substring = true).fetchSemanticsNodes().isNotEmpty()
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("../docs/screenshots/$name.png", options)
    }

    @Test fun homeDoctor() = home(Profession.Doctor)
    @Test fun homeEngineer() = home(Profession.Engineer)
    @Test fun homeHomemaker() = home(Profession.Homemaker)
    @Test fun homeStudent() = home(Profession.Student)
    @Test fun homeBusiness() = home(Profession.Business)
    @Test fun homeTeacher() = home(Profession.Teacher)

    private fun home(p: Profession) = shoot("home_${p.name.lowercase()}") {
        Frame(p, Tab.Home) { HomeScreen(profile(p), onNavigate = {}) }
    }

    @Test
    fun health() {
        runBlocking {
            val db = container.database
            val self = db.familyDao().insert(FamilyMember(name = "Ayesha", relation = "Self", isSelf = true))
            db.familyDao().insert(FamilyMember(name = "Ammi", relation = "Mother"))
            db.medicineDao().insert(Medicine(memberId = self, name = "Metformin", dose = "500 mg", instructions = "After breakfast", times = "08:00,20:00", stock = 20))
            db.medicineDao().insert(Medicine(memberId = self, name = "Vitamin D", dose = "1 tab", instructions = "With lunch", times = "13:00"))
        }
        shoot("health", waitFor = "Metformin") { Frame(Profession.Doctor, Tab.Health) { HealthScreen(container) } }
    }

    @Test fun assistant() = shoot("assistant") { Frame(Profession.Engineer) { AssistantScreen(onClose = {}) } }

    @Test fun onboarding() = shoot("onboarding") { Frame(Profession.Homemaker) { ProfileScreen(container) } }

    @Test fun settings() = shoot("settings") {
        Frame(Profession.Student) { SettingsScreen(container, profile(Profession.Student), onBack = {}, onAccount = {}) }
    }

    @Test fun chats() = shoot("chats") { Frame(Profession.Business, Tab.Chat) { ChatsScreen(onAccount = {}) } }

    @Test fun things() = shoot("things") { Frame(Profession.Teacher, Tab.Things) { ThingsScreen() } }

    @Test fun scan() = shoot("scan") { Frame(Profession.Doctor) { ScanScreen() } }
}

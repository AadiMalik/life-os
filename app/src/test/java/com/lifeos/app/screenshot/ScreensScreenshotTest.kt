package com.lifeos.app.screenshot

import kotlinx.coroutines.flow.first
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.lifeos.app.R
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
import com.lifeos.app.core.theme.ElderScale
import com.lifeos.app.core.theme.LifeOsTheme
import com.lifeos.app.core.theme.Profession
import com.lifeos.app.core.ui.BottomBar
import com.lifeos.app.core.ui.ProfessionBackground
import com.lifeos.app.core.ui.Tab
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.MedicalRecord
import com.lifeos.app.data.db.Vital
import com.lifeos.app.data.db.Appointment
import com.lifeos.app.domain.SosContact
import com.lifeos.app.feature.emergency.EmergencyScreen
import com.lifeos.app.data.db.VaccineDose
import com.lifeos.app.feature.vaccines.VaccinesScreen
import com.lifeos.app.domain.AppointmentEntry
import com.lifeos.app.feature.appointments.AppointmentsScreen
import com.lifeos.app.domain.VitalType
import com.lifeos.app.feature.vitals.VitalsScreen
import java.time.LocalDateTime
import com.lifeos.app.feature.records.RecordViewerScreen
import com.lifeos.app.feature.records.RecordsScreen
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import com.lifeos.app.data.db.Medicine
import com.lifeos.app.data.prefs.UserProfile
import com.lifeos.app.feature.account.DeleteAccountDialog
import com.lifeos.app.feature.account.WelcomeScreen
import com.lifeos.app.feature.assistant.AssistantScreen
import com.lifeos.app.feature.chat.ChatsScreen
import com.lifeos.app.feature.health.HealthScreen
import com.lifeos.app.feature.home.HomeScreen
import com.lifeos.app.feature.home.TodayState
import com.lifeos.app.domain.DoseEntry
import com.lifeos.app.domain.TodayPlan
import java.time.LocalTime
import com.lifeos.app.feature.lock.LockScreen
import com.lifeos.app.feature.onboarding.ProfileScreen
import com.lifeos.app.feature.settings.SettingsScreen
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

    private val container by lazy { AppContainer(ApplicationProvider.getApplicationContext<Application>(), encryptDatabase = false) }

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
    @Test fun homeOther() = home(Profession.Other)

    private fun home(p: Profession) = shoot("home_${p.name.lowercase()}") {
        Frame(p, Tab.Home) { HomeScreen(profile(p), onNavigate = {}) }
    }

    @Test
    fun health() {
        runBlocking {
            val db = container.database
            val self = db.familyDao().insert(FamilyMember(name = "Ayesha", relation = "Self", isSelf = true, bloodGroup = "B+", allergies = "Penicillin", emergencyPhone = "+923001234567"))
            db.familyDao().insert(FamilyMember(name = "Ammi", relation = "Mother"))
            db.medicineDao().insert(Medicine(memberId = self, name = "Metformin", dose = "500 mg", instructions = "After breakfast", times = "08:00,20:00", stock = 20))
            db.medicineDao().insert(Medicine(memberId = self, name = "Vitamin D", dose = "1 tab", instructions = "With lunch", times = "13:00", stock = 3))
            db.medicineDao().insert(Medicine(memberId = self, name = "Amoxicillin", dose = "250 mg", instructions = "", times = "09:00", active = false))
        }
        shoot("health", waitFor = "Metformin") { Frame(Profession.Doctor, Tab.Health) { HealthScreen(container) } }
    }

    private fun seedRecords(): Pair<Long, Long> = runBlocking {
        val db = container.database
        val ammi = db.familyDao().insert(FamilyMember(name = "Ammi", relation = "Mother"))
        // A small "report" picture, saved the same way the app saves a picked photo.
        val bmp = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888)
        AndroidCanvas(bmp).apply {
            drawColor(android.graphics.Color.WHITE)
            val paint = Paint().apply { color = android.graphics.Color.rgb(30, 41, 59); textSize = 34f; isAntiAlias = true }
            drawText("City Lab · Complete Blood Count", 40f, 80f, paint)
            paint.textSize = 26f
            listOf("Haemoglobin   11.8 g/dL", "WBC   7,200 /uL", "Platelets   2.4 lakh /uL", "HbA1c   7.1 %").forEachIndexed { i, line ->
                drawText(line, 40f, 170f + i * 60f, paint)
            }
            paint.color = android.graphics.Color.rgb(203, 213, 225)
            (0..5).forEach { i -> drawRect(40f, 450f + i * 50f, 560f, 452f + i * 50f, paint) }
        }
        val png = java.io.ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val file = container.recordFiles.save(png.inputStream(), "image/png")
        val now = System.currentTimeMillis()
        val cbc = db.recordDao().insert(MedicalRecord(memberId = ammi, title = "Blood test (CBC)", kind = "Report", date = "2026-12-10", fileName = file, mimeType = "image/png", addedAtMillis = now))
        db.recordDao().insert(MedicalRecord(memberId = ammi, title = "Dr. Saima prescription", kind = "Prescription", date = "2026-12-02", fileName = file, mimeType = "application/pdf", addedAtMillis = now))
        db.recordDao().insert(MedicalRecord(memberId = ammi, title = "Chest X-ray", kind = "XRay", date = "2026-11-18", fileName = file, mimeType = "image/png", addedAtMillis = now))
        db.recordDao().insert(MedicalRecord(memberId = ammi, title = "Sugar follow-up", kind = "Prescription", date = "2026-09-05", fileName = file, mimeType = "image/png", addedAtMillis = now))
        ammi to cbc
    }

    @Test fun records() {
        val (ammi, _) = seedRecords()
        shoot("records", waitFor = "Chest X-ray") { Frame(Profession.Homemaker) { RecordsScreen(container, ammi, onBack = {}, onOpen = {}) } }
    }

    @Test fun recordViewer() {
        val (_, cbc) = seedRecords()
        shoot("record_viewer", waitFor = "Blood test") { Frame(Profession.Homemaker) { RecordViewerScreen(container, cbc, onBack = {}) } }
    }

    private fun seedVitals(): Long = runBlocking {
        val db = container.database
        val abbu = db.familyDao().insert(FamilyMember(name = "Abbu", relation = "Father"))
        val now = LocalDateTime.now()
        val zone = java.time.ZoneId.systemDefault()
        fun at(daysAgo: Long, h: Int) = now.minusDays(daysAgo).withHour(h).withMinute(10).atZone(zone).toInstant().toEpochMilli()
        val sugar = listOf(148, 141, 152, 139, 135, 144, 131, 128, 137, 126, 133, 124, 129, 121, 126)
        sugar.forEachIndexed { i, v -> db.vitalDao().insert(Vital(memberId = abbu, type = "Sugar", value = v.toDouble(), timing = "Fasting", takenAtMillis = at(28L - i * 2, 7))) }
        val bp = listOf(142 to 92, 138 to 90, 140 to 88, 134 to 86, 136 to 88, 131 to 84, 128 to 83, 130 to 82, 126 to 80, 127 to 81)
        bp.forEachIndexed { i, (s, d) -> db.vitalDao().insert(Vital(memberId = abbu, type = "BloodPressure", value = s.toDouble(), value2 = d.toDouble(), takenAtMillis = at(27L - i * 3, 20))) }
        listOf(78.4, 78.0, 77.6, 77.1).forEachIndexed { i, w -> db.vitalDao().insert(Vital(memberId = abbu, type = "Weight", value = w, takenAtMillis = at(21L - i * 7, 8))) }
        abbu
    }

    @Test fun vitalsSugar() {
        val abbu = seedVitals()
        shoot("vitals_sugar", waitFor = "Average") { Frame(Profession.Doctor) { VitalsScreen(container, abbu, onBack = {}) } }
    }

    @Test fun vitalsBloodPressure() {
        val abbu = seedVitals()
        shoot("vitals_bp", waitFor = "Average") { Frame(Profession.Business) { VitalsScreen(container, abbu, onBack = {}, initialType = VitalType.BloodPressure) } }
    }

    @Test fun appointments() {
        val ammi = runBlocking {
            val db = container.database
            val id = db.familyDao().insert(FamilyMember(name = "Ammi", relation = "Mother"))
            val zone = java.time.ZoneId.systemDefault()
            fun at(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
            val now = LocalDateTime.now().withSecond(0).withNano(0)
            db.appointmentDao().insert(Appointment(memberId = id, title = "Dr. Saima (sugar check)", place = "Shifa clinic", atMillis = at(now.plusDays(1).withHour(17).withMinute(30)), remindBefore = 60))
            db.appointmentDao().insert(Appointment(memberId = id, title = "Eye check-up", place = "Al-Shifa Trust", atMillis = at(now.plusDays(9).withHour(10).withMinute(0)), remindBefore = 1440))
            db.appointmentDao().insert(Appointment(memberId = id, title = "Blood test", place = "City Lab", atMillis = at(now.minusDays(6).withHour(9).withMinute(0)), done = true))
            id
        }
        shoot("appointments", waitFor = "Eye check-up") { Frame(Profession.Teacher) { AppointmentsScreen(container, ammi, onBack = {}) } }
    }

    @Test fun vaccines() {
        val baby = runBlocking {
            val db = container.database
            val birth = java.time.LocalDate.now().minusWeeks(16)
            val id = db.familyDao().insert(FamilyMember(name = "Zara", relation = "Daughter", birthDate = birth.toString()))
            listOf("BCG", "OPV-0", "Hep B").forEach { db.vaccineDao().save(VaccineDose(memberId = id, code = it, givenDate = birth.plusDays(1).toString())) }
            listOf("OPV-1", "Penta-1", "PCV-1", "Rota-1").forEach { db.vaccineDao().save(VaccineDose(memberId = id, code = it, givenDate = birth.plusWeeks(6).toString())) }
            listOf("OPV-2", "Penta-2", "PCV-2").forEach { db.vaccineDao().save(VaccineDose(memberId = id, code = it, givenDate = birth.plusWeeks(10).plusDays(2).toString())) }
            id
        }
        shoot("vaccines", waitFor = "Rota-2") { Frame(Profession.Homemaker) { VaccinesScreen(container, baby, onBack = {}, onGrowth = {}) } }
    }

    @Test fun emergency() {
        val me = runBlocking {
            val db = container.database
            val id = db.familyDao().insert(FamilyMember(name = "Ayesha Khan", relation = "Self", isSelf = true, bloodGroup = "B+", allergies = "Penicillin", conditions = "Type 2 diabetes", emergencyPhone = "+923001234567"))
            db.medicineDao().insert(Medicine(memberId = id, name = "Metformin", dose = "500 mg", instructions = "", times = "08:00,20:00"))
            container.emergency.clear()
            container.emergency.add(SosContact("Bhai (Ali)", "+923001234567"))
            container.emergency.add(SosContact("Abbu", "03211234567"))
            id
        }
        shoot("emergency", waitFor = "Metformin") { Frame(Profession.Doctor) { EmergencyScreen(container, me, onBack = {}) } }
    }

    /** A photo of a tilted bill on a dark table, drawn in code. */
    private fun billPhoto(): android.graphics.Bitmap {
        val bmp = android.graphics.Bitmap.createBitmap(900, 1200, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        c.drawColor(android.graphics.Color.rgb(58, 48, 40))
        val paper = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(242, 240, 232) }
        val ink = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(40, 44, 52); textSize = 34f }
        val page = android.graphics.Path().apply { moveTo(190f, 170f); lineTo(760f, 230f); lineTo(800f, 1060f); lineTo(110f, 1010f); close() }
        c.drawPath(page, paper)
        c.save(); c.rotate(5f, 450f, 600f)
        listOf("LESCO  Electricity bill", "Reference 07 11234 5678900", "Amount due  Rs 7,450", "Due date  18 Dec 2026").forEachIndexed { i, t ->
            c.drawText(t, 230f, 330f + i * 90f, ink)
        }
        c.restore()
        return bmp
    }

    @Composable
    private fun scan(step: com.lifeos.app.feature.scan.ScanStep, hasCamera: Boolean = true) = Frame(Profession.Business) {
        com.lifeos.app.feature.scan.ScanContent(
            step = step, error = false, hasCamera = hasCamera, onBack = {}, onAllowCamera = {}, onGallery = {},
            camera = {}, onMoveCorner = { _, _ -> }, onWholePhoto = {}, onConfirm = {}, onRetake = {},
        )
    }

    @Test fun scanPrescription() {
        val photo = billPhoto()
        fun l(t: String, top: Float) = com.lifeos.app.domain.OcrLine(t, top, 40f, top + 30f, 500f)
        val text = com.lifeos.app.domain.ScanText(
            listOf(l("Dr. Kamran Ali MBBS, FCPS", 0f), l("Rx", 40f), l("Tab Metformin 500mg 1+0+1 after meal x 30 days", 80f), l("Tab Amlodipine 5 mg OD", 120f), l("گولی صبح شام کھانے کے بعد", 160f)),
        )
        shoot("scan_prescription") { scan(com.lifeos.app.feature.scan.ScanStep.Page(photo, text, com.lifeos.app.domain.DocType.Prescription)) }
    }

    @Test fun scanReview() {
        val members = listOf(com.lifeos.app.data.db.FamilyMember(1, "Ayesha", "Self", isSelf = true), com.lifeos.app.data.db.FamilyMember(2, "Ammi", "Mother"))
        val draft = com.lifeos.app.domain.ReviewDraft.Prescription(
            "Dr. Kamran Ali",
            listOf(com.lifeos.app.domain.MedDraft("Metformin", "500mg", "08:00, 20:00", "After food, 30 days"), com.lifeos.app.domain.MedDraft("Amlodipine", "5mg", "08:00", "")),
        )
        shoot("scan_review") {
            Frame(Profession.Business) {
                com.lifeos.app.feature.scan.ScanContent(
                    step = com.lifeos.app.feature.scan.ScanStep.Review(billPhoto(), com.lifeos.app.domain.DocType.Prescription, draft, 2),
                    error = false, hasCamera = true, onBack = {}, onAllowCamera = {}, onGallery = {}, camera = {},
                    onMoveCorner = { _, _ -> }, onWholePhoto = {}, onConfirm = {}, onRetake = {}, members = members,
                )
            }
        }
    }

    @Test fun scanCamera() = shoot("scan_camera") { scan(com.lifeos.app.feature.scan.ScanStep.Camera, hasCamera = false) }

    @Test fun scanCrop() {
        val photo = billPhoto()
        val (quad, found) = com.lifeos.app.data.scan.PageImage.findPage(photo)
        org.junit.Assert.assertTrue("page should be found", found)
        shoot("scan_crop") { scan(com.lifeos.app.feature.scan.ScanStep.Crop(photo, quad, found)) }
    }

    @Test fun scanPage() {
        val photo = billPhoto()
        val page = com.lifeos.app.data.scan.PageImage.flatten(photo, com.lifeos.app.data.scan.PageImage.findPage(photo).first)
        fun l(t: String, top: Float) = com.lifeos.app.domain.OcrLine(t, top, 40f, top + 30f, 500f)
        val text = com.lifeos.app.domain.ScanText(
            listOf(l("LESCO Electricity bill", 0f), l("بجلی کا بل", 40f), l("Reference 07 11234 5678900", 80f), l("Amount due Rs 7,450", 120f), l("Due date 18 Dec 2026", 160f), l("Payable after due date Rs 8,195", 200f)),
        )
        shoot("scan_page") { scan(com.lifeos.app.feature.scan.ScanStep.Page(page, text, com.lifeos.app.domain.DocTypes.guess(text.text).type)) }
    }

    @Test fun assistant() = shoot("assistant") { Frame(Profession.Engineer) { AssistantScreen(container, onClose = {}) } }

    @Test fun assistantHistory() {
        runBlocking {
            val dao = container.database.assistantDao()
            dao.insert(com.lifeos.app.data.db.AssistantTurn(atMillis = 1, question = "Next medicine", answer = "Next: Metformin 500 mg for Ammi at 8:00 PM.", actionLabel = "Open Health", actionRoute = "health"))
            dao.insert(com.lifeos.app.data.db.AssistantTurn(atMillis = 2, question = "Is hafte kya hai?", answer = "Agle 7 din:\n• 18 Dec · 5:30 PM · Dr. Saima (sugar check)\n• 21 Dec · Bilal ki salgirah", actionLabel = "Calendar kholein", actionRoute = "calendar"))
        }
        shoot("assistant_history") { Frame(Profession.Engineer) { AssistantScreen(container, onClose = {}) } }
    }

    @Test fun onboarding() = shoot("onboarding") { Frame(Profession.Homemaker) { ProfileScreen(container) } }

    @Test fun settings() = shoot("settings") {
        Frame(Profession.Student) { SettingsScreen(container, profile(Profession.Student), onBack = {}, onAccount = {}) }
    }

    @Test fun settingsAfterCrash() {
        com.lifeos.app.data.CrashCatcher(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()).save(IllegalStateException("x"))
        shoot("settings_crash", waitFor = "Send report") { Frame(Profession.Engineer) { SettingsScreen(container, profile(Profession.Engineer), onBack = {}, onAccount = {}) } }
    }

    @Test fun welcome() = shoot("welcome") {
        Frame(Profession.Teacher) { WelcomeScreen(profile(Profession.Teacher), onCreateAccount = {}, onLater = {}) }
    }

    /** Home with today's plan: one taken, one missed, the next one highlighted. */
    @Test fun homeToday() = shoot("home_today") {
        val doses = listOf(
            DoseEntry(1, "Metformin", "500 mg", "Ayesha", true, LocalTime.of(8, 0), taken = true),
            DoseEntry(2, "Amlodipine", "5 mg", "Ammi", false, LocalTime.of(10, 0), taken = false),
            DoseEntry(3, "Vitamin D", "1 tab", "Ayesha", true, LocalTime.of(14, 0), taken = false),
            DoseEntry(1, "Metformin", "500 mg", "Ayesha", true, LocalTime.of(20, 0), taken = false),
        )
        val visits = listOf(AppointmentEntry(9, "Dr. Saima (sugar check)", "Shifa clinic", "Ammi", false, LocalTime.of(17, 30), done = false))
        val today = java.time.LocalDate.now()
        val bills = listOf(com.lifeos.app.domain.BillEntry(4, "LESCO", 7450, today.minusDays(1), paid = false))
        val state = TodayState(TodayPlan.build(doses, visits, bills, today), now = LocalTime.of(13, 20))
        Frame(Profession.Doctor, Tab.Home) { HomeScreen(profile(Profession.Doctor), onNavigate = {}, today = state) }
    }

    @Test fun homeSignedIn() = shoot("home_signed_in") {
        Frame(Profession.Engineer, Tab.Home) { HomeScreen(profile(Profession.Engineer), onNavigate = {}, accountName = "Ayesha Khan") }
    }

    @Test fun deleteAccountDialog() = shoot("delete_account") {
        Frame(Profession.Doctor) { DeleteAccountDialog(busy = false, onCancel = {}, onDelete = {}) }
    }

    @Test fun lock() = shoot("lock") {
        Frame(Profession.Homemaker) {
            LockScreen(pinLength = 4, check = { false }, waitRemaining = { 0 }, onUnlocked = {}, onBiometric = {})
        }
    }

    // Urdu: right-to-left layout and Urdu text.
    @Test @Config(qualifiers = "+ur") fun homeTodayUrdu() = shoot("ur_home_today") {
        val doses = listOf(
            DoseEntry(1, "Metformin", "500 mg", "Ayesha", true, LocalTime.of(8, 0), taken = true),
            DoseEntry(2, "Amlodipine", "5 mg", "امی", false, LocalTime.of(10, 0), taken = false),
            DoseEntry(3, "Vitamin D", "1 tab", "Ayesha", true, LocalTime.of(14, 0), taken = false),
        )
        val state = TodayState(TodayPlan.fromDoses(doses), now = LocalTime.of(13, 20))
        Frame(Profession.Homemaker, Tab.Home) { HomeScreen(profile(Profession.Homemaker).copy(name = "عائشہ"), onNavigate = {}, today = state) }
    }

    @Test @Config(qualifiers = "+ur") fun settingsUrdu() = shoot("ur_settings") {
        Frame(Profession.Teacher) { SettingsScreen(container, profile(Profession.Teacher), onBack = {}, onAccount = {}) }
    }

    @Test @Config(qualifiers = "+ur") fun onboardingUrdu() = shoot("ur_onboarding") { Frame(Profession.Doctor) { ProfileScreen(container) } }

    @Test @Config(qualifiers = "+ur") fun lockUrdu() = shoot("ur_lock") {
        Frame(Profession.Student) { LockScreen(pinLength = 4, check = { false }, waitRemaining = { 0 }, onUnlocked = {}, onBiometric = {}) }
    }

    /** Elder mode: the same Home with bigger text. */
    @Test fun homeElder() = shoot("home_elder") {
        val doses = listOf(
            DoseEntry(1, "Metformin", "500 mg", "Ayesha", true, LocalTime.of(8, 0), taken = true),
            DoseEntry(3, "Vitamin D", "1 tab", "Ayesha", true, LocalTime.of(14, 0), taken = false),
        )
        val state = TodayState(TodayPlan.fromDoses(doses), now = LocalTime.of(13, 20))
        ElderScale(enabled = true) { Frame(Profession.Doctor, Tab.Home) { HomeScreen(profile(Profession.Doctor).copy(elderMode = true), onNavigate = {}, today = state) } }
    }

    private fun seedChats() = runBlocking {
        val dao = container.database.chatDao()
        val now = System.currentTimeMillis()
        val min = 60_000L
        val day = 86_400_000L
        fun contact(uid: String, name: String, circle: String?) = com.lifeos.app.data.db.ChatContact(uid, name, null, 0, circle)
        dao.saveContact(contact("ammi", "Ammi", "Family"))
        dao.saveContact(contact("kamran", "Dr. Kamran Ali", "Doctors"))
        dao.saveContact(contact("bilal", "Bilal", "Friends"))
        dao.saveContact(contact("abbu", "Abbu", "Family"))
        dao.saveContact(contact("hina", "Hina", "Friends"))
        var n = 0
        fun m(peer: String, fromMe: Boolean, text: String, at: Long, status: String = if (fromMe) "Sent" else "Received", read: Boolean = true) =
            com.lifeos.app.data.db.ChatMessage(clientId = "s" + (n++), peer = peer, fromMe = fromMe, text = text, status = status, atMillis = at, readAtMillis = if (read && !fromMe) at else null)
        dao.insertMessage(m("ammi", false, "Beta dawai le li?", now - 40 * min, read = false))
        dao.insertMessage(m("ammi", false, "Aur khana time pe khana", now - 38 * min, read = false))
        dao.insertMessage(m("kamran", true, "Assalam o Alaikum doctor, Ammi ki sugar report bhej raha hun.", now - 3 * 60 * min))
        val photo = run {
            val bmp = Bitmap.createBitmap(480, 320, Bitmap.Config.ARGB_8888)
            val c = AndroidCanvas(bmp)
            c.drawColor(android.graphics.Color.rgb(245, 245, 240))
            val ink = Paint().apply { color = android.graphics.Color.rgb(40, 60, 90); textSize = 30f; isAntiAlias = true }
            c.drawText("LAB REPORT  ·  HbA1c", 30f, 60f, ink)
            ink.textSize = 22f
            listOf("Patient: Ammi", "HbA1c: 6.9 %", "Fasting sugar: 118 mg/dL", "Date: 12 Dec").forEachIndexed { i, t -> c.drawText(t, 30f, 120f + i * 42f, ink) }
            java.io.ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        }
        dao.insertMessage(m("kamran", true, "HbA1c report", now - 3 * 60 * min + min).copy(mediaType = "Photo", mime = "image/jpeg", size = photo.size.toLong(), localFile = container.chatFiles.save(photo, "image/jpeg")))
        dao.insertMessage(m("kamran", false, "", now - 2 * 60 * min - 20 * min).copy(mediaType = "Voice", mime = "audio/mp4", size = 40_000, durationMs = 24_000, localFile = container.chatFiles.save(ByteArray(10), "audio/mp4")))
        dao.insertMessage(m("kamran", false, "Walaikum Assalam. Report theek hai, dose wahi rakhein. Agle hafte check-up.", now - 2 * 60 * min - 10 * min))
        dao.insertMessage(m("kamran", false, "", now - 2 * 60 * min - 5 * min).copy(mediaType = "File", mime = "application/pdf", fileName = "Prescription 12 Dec.pdf", size = 184_000, mediaId = "123e4567-e89b-12d3-a456-426614174000"))
        dao.insertMessage(m("kamran", true, com.lifeos.app.domain.chat.CallFlow.logText(true, true, com.lifeos.app.domain.chat.CallEnd.Done, 312), now - 2 * 60 * min - 2 * min).copy(kind = "call"))
        dao.insertMessage(m("kamran", true, "JazakAllah, kal check-up par aaungi.", now - 2 * 60 * min))
        dao.insertMessage(m("kamran", true, "Report ki photo bhi bhej dun?", now - 5 * min, status = "Queued"))  // shown with the clock tick
        dao.insertMessage(m("bilal", false, "Kal cricket?", now - day - 60 * min))
        dao.insertMessage(m("abbu", false, "Bill ka photo bhej diya", now - 3 * day))
        dao.insertMessage(m("hina", true, "Thanks! See you Friday", now - 4 * day))
        dao.insertMessage(m("hina", false, com.lifeos.app.domain.chat.CallFlow.logText(false, false, com.lifeos.app.domain.chat.CallEnd.Missed, 0), now - 4 * day + 30 * min).copy(kind = "call"))
        dao.saveGroup(com.lifeos.app.data.db.ChatGroup("f".repeat(32), "Family group", "me,ammi,abbu,sara", 0))
        dao.saveContact(contact("sara", "Sara", "Family"))
        val fam = "g:" + "f".repeat(32)
        dao.insertMessage(m(fam, true, "group_created", now - 2 * day).copy(kind = "notice"))
        dao.insertMessage(m(fam, false, "Eid dinner kahan hoga?", now - day - 3 * 60 * min).copy(sender = "abbu"))
        dao.insertMessage(m(fam, false, "Hamare ghar! Sab 8 baje aa jana", now - day - 2 * 60 * min).copy(sender = "sara"))
        dao.insertMessage(m(fam, true, "Done, main mithai le aaungi", now - day - 60 * min))
    }

    @Test fun chats() {
        seedChats()
        shoot("chats", waitFor = "Dr. Kamran Ali") { Frame(Profession.Business, Tab.Chat) { ChatsScreen(container, onOpen = {}, onNew = {}, onAccount = {}, preview = true) } }
    }

    @Test fun chatsEmpty() = shoot("chats_empty") { Frame(Profession.Business, Tab.Chat) { ChatsScreen(container, onOpen = {}, onNew = {}, onAccount = {}) } }

    @Test fun chatThread() {
        seedChats()
        shoot("chat_thread", waitFor = "Report ki photo bhi bhej dun?") { Frame(Profession.Business) { com.lifeos.app.feature.chat.ChatThreadScreen(container, "kamran", onBack = {}, preview = true) } }
    }

    @Test fun chatGroup() {
        seedChats()
        shoot("chat_group", waitFor = "Hamare ghar! Sab 8 baje aa jana") { Frame(Profession.Homemaker) { com.lifeos.app.feature.chat.ChatThreadScreen(container, "g:" + "f".repeat(32), onBack = {}, preview = true) } }
    }

    private val callId = "0123456789abcdef0123456789abcdef"

    @Test fun callIncoming() = shoot("call_incoming", waitFor = "Incoming video call") {
        Frame(Profession.Doctor) {
            com.lifeos.app.feature.call.CallContent(
                "Dr. Kamran Ali", com.lifeos.app.domain.chat.CallState.Incoming("kamran", callId, true, "sdp", 0), muted = false, speaker = true, camera = true,
                onAccept = {}, onHangup = {}, onMute = {}, onSpeaker = {}, onCamera = {}, onFlip = {}, onClose = {}, videoViews = false, nowFixed = 0,
            )
        }
    }

    @Test fun callActive() = shoot("call_active", waitFor = "2:05") {
        Frame(Profession.Homemaker) {
            com.lifeos.app.feature.call.CallContent(
                "Ammi", com.lifeos.app.domain.chat.CallState.Active("ammi", callId, false, true, 0), muted = true, speaker = false, camera = true,
                onAccept = {}, onHangup = {}, onMute = {}, onSpeaker = {}, onCamera = {}, onFlip = {}, onClose = {}, videoViews = false, nowFixed = 125_000,
            )
        }
    }

    @Test fun consult() {
        seedChats()
        shoot("consult", waitFor = "Dr. Kamran Ali") { Frame(Profession.Doctor) { com.lifeos.app.feature.call.ConsultScreen(container, onBack = {}) } }
    }

    @Test fun chatGroupNew() {
        seedChats()
        shoot("chat_group_new", waitFor = "Dr. Kamran Ali") { Frame(Profession.Homemaker) { com.lifeos.app.feature.chat.NewGroupScreen(container, onBack = {}, onCreated = {}) } }
    }

    @Test fun backup() = shoot("backup") { Frame(Profession.Engineer) { com.lifeos.app.feature.settings.BackupScreen(container, onBack = {}) } }

    @Test fun chatNew() = shoot("chat_new") { Frame(Profession.Business) { com.lifeos.app.feature.chat.NewChatScreen(container, onBack = {}, onOpen = {}) } }

    private fun seedAssets(): Long = runBlocking {
        val dao = container.database.assetDao()
        val car = dao.insert(com.lifeos.app.data.db.Asset(kind = "Car", title = "Toyota Corolla 2021", detail = "LEB-21-4471", value = 5_200_000, addedAtMillis = 0))
        dao.insert(com.lifeos.app.data.db.Asset(kind = "House", title = "House, Johar Town", detail = "10 marla", value = 18_000_000, addedAtMillis = 0))
        dao.insert(com.lifeos.app.data.db.Asset(kind = "Gold", title = "Gold jewellery", detail = "4.5 tola · 22K", value = 1_250_000, addedAtMillis = 0))
        dao.insert(com.lifeos.app.data.db.Asset(kind = "Electronics", title = "Samsung TV 55\"", value = 160_000, purchaseDate = "2025-03-01", warrantyUntil = java.time.LocalDate.now().plusDays(20).toString(), addedAtMillis = 0))
        listOf("Registration book", "Insurance policy").forEach {
            container.database.thingFileDao().insert(com.lifeos.app.data.db.ThingFile(ownerType = "asset", ownerId = car, title = it, fileName = "x.jpg", mimeType = if (it.startsWith("Ins")) "application/pdf" else "image/jpeg", addedAtMillis = 0))
        }
        car
    }

    @Test fun things() {
        seedAssets()
        shoot("things", waitFor = "Corolla") { Frame(Profession.Teacher, Tab.Things) { ThingsScreen(container) } }
    }

    /** The phone's large-text setting: tab labels must stay whole and on one line. */
    @Composable
    private fun BigText(content: @Composable () -> Unit) {
        val d = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, 1.15f), content = content)
    }

    @Test fun thingsLargeText() {
        seedAssets()
        shoot("things_large_text", waitFor = "Corolla") { BigText { Frame(Profession.Teacher, Tab.Things) { ThingsScreen(container) } } }
    }

    @Test fun scanLargeText() {
        val photo = billPhoto()
        val text = com.lifeos.app.domain.ScanText(listOf(com.lifeos.app.domain.OcrLine("Pizza platters", 0f, 40f, 30f, 500f)))
        shoot("scan_large_text") { BigText { scan(com.lifeos.app.feature.scan.ScanStep.Page(photo, text, com.lifeos.app.domain.DocType.Prescription)) } }
    }

    @Test fun toolsHub() = shoot("tools_hub") { Frame(Profession.Business) { com.lifeos.app.feature.tools.ToolsHubScreen(onBack = {}, onOpen = {}) } }

    @Test fun scanNote() {
        val draft = com.lifeos.app.domain.ReviewDraft.Note("Grocery", "Atta 5 kg\nDaal masoor\nMilk 2 litre\nEggs")
        shoot("scan_note") {
            Frame(Profession.Homemaker) {
                com.lifeos.app.feature.scan.ScanContent(
                    step = com.lifeos.app.feature.scan.ScanStep.Review(billPhoto(), com.lifeos.app.domain.DocType.Note, draft, null),
                    error = false, hasCamera = true, onBack = {}, onAllowCamera = {}, onGallery = {},
                    camera = {}, onMoveCorner = { _, _ -> }, onWholePhoto = {}, onConfirm = {}, onRetake = {},
                )
            }
        }
    }

    @Test fun worth() {
        seedAssets()
        runBlocking { container.database.billDao().insert(com.lifeos.app.data.db.Bill(kind = "Electricity", title = "LESCO", amount = 7450, dueDate = java.time.LocalDate.now().plusDays(2).toString(), addedAtMillis = 0)) }
        shoot("worth", waitFor = "Corolla") { Frame(Profession.Teacher) { com.lifeos.app.feature.things.WorthScreen(container, onBack = {}, onOpenAsset = {}, onOpenBills = {}) } }
    }

    @Test fun asset() {
        val car = seedAssets()
        shoot("asset", waitFor = "Insurance policy") { Frame(Profession.Teacher) { com.lifeos.app.feature.things.AssetScreen(container, car, onBack = {}, onEdit = {}, onOpenFile = {}) } }
    }

    private fun seedBills(): Long = runBlocking {
        val dao = container.database.billDao()
        val today = java.time.LocalDate.now()
        fun b(kind: String, title: String, ref: String, amount: Long, due: java.time.LocalDate, paid: java.time.LocalDate? = null) =
            com.lifeos.app.data.db.Bill(kind = kind, title = title, reference = ref, amount = amount, dueDate = due.toString(), paidDate = paid?.toString(), paidAmount = paid?.let { amount }, repeatMonthly = true, addedAtMillis = 0)
        val lesco = dao.insert(b("Electricity", "LESCO", "07 11234 5678900", 7450, today.plusDays(2)).copy(amountAfterDue = 8195, month = today.withDayOfMonth(1).toString().take(7)))
        dao.insert(b("Gas", "SNGPL", "1234567890", 2180, today.plusDays(6)))
        dao.insert(b("Internet", "Nayatel", "", 3000, today.minusDays(1)))
        dao.insert(b("Water", "WASA", "", 950, today.minusDays(9), paid = today.minusDays(11)))
        dao.insert(b("Electricity", "LESCO", "07 11234 5678900", 9120, today.minusMonths(1).plusDays(2), paid = today.minusMonths(1)))
        lesco
    }

    private fun seedNotes(): Long = runBlocking {
        val store = container.notes
        val now = System.currentTimeMillis()
        store.saveText(0, "Plumber", "Call Rashid on Saturday about the kitchen tap.\nAsk for the price first.")
        store.saveVoice(ByteArray(64), 42_000, "Ideas for Ali's birthday")
        val list = store.saveList(0, "Grocery", com.lifeos.app.domain.Notes.linesToItems("[x] Doodh\n[x] Anday\nAata 5 kg\nChai patti\nSabzi"))
        store.setPinned(list, true)
        list
    }

    @Test fun notes() {
        seedNotes()
        shoot("notes", waitFor = "Grocery") { Frame(Profession.Homemaker, Tab.Things) { ThingsScreen(container, initialTab = com.lifeos.app.feature.things.ThingsTab.Notes) } }
    }

    @Test fun noteList() {
        val id = seedNotes()
        shoot("note_list", waitFor = "Chai patti") { Frame(Profession.Homemaker) { com.lifeos.app.feature.things.NoteScreen(container, id, com.lifeos.app.domain.NoteKind.List, onBack = {}) } }
    }

    @Test fun calendar() {
        seedBills()
        val today = java.time.LocalDate.now()
        runBlocking {
            val ammi = container.database.familyDao().insert(com.lifeos.app.data.db.FamilyMember(name = "Ammi", relation = "Mother", birthDate = today.plusDays(5).withYear(1965).toString()))
            val at = today.atTime(17, 30).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            container.database.appointmentDao().insert(com.lifeos.app.data.db.Appointment(memberId = ammi, title = "Dr. Saima (sugar check)", place = "Shifa", atMillis = at))
            container.database.documentDao().insert(com.lifeos.app.data.db.SavedDocument(kind = "Cnic", title = "CNIC", holder = "Ammi", expiryDate = today.plusDays(9).toString(), addedAtMillis = 0))
            seedRoutine(ammi, today)
        }
        shoot("calendar", waitFor = "Dr. Saima (sugar check)") { Frame(Profession.Doctor) { com.lifeos.app.feature.calendar.CalendarScreen(container, onBack = {}, onOpen = {}, now = today.atTime(13, 0)) } }
    }

    /** A medicine (one dose taken this morning, last night's missed), a reminder, a task and a class. */
    private suspend fun seedRoutine(member: Long, today: java.time.LocalDate) {
        val db = container.database
        val med = db.medicineDao().insert(com.lifeos.app.data.db.Medicine(memberId = member, name = "Metformin", dose = "500 mg", instructions = "", times = "08:00,20:00"))
        db.medicineDao().logDose(com.lifeos.app.data.db.DoseLog(medicineId = med, date = today.minusDays(1).toString(), time = "08:00", takenAtMillis = 0))
        db.medicineDao().logDose(com.lifeos.app.data.db.DoseLog(medicineId = med, date = today.toString(), time = "08:00", takenAtMillis = 0))
        db.reminderDao().insert(com.lifeos.app.data.db.Reminder(title = "Pay school fee", startDate = today.toString(), time = "10:00", createdAtMillis = 0))
        db.reminderDao().insert(com.lifeos.app.data.db.Reminder(title = "Water the plants", startDate = today.minusDays(3).toString(), repeat = "Daily", createdAtMillis = 0))
        db.toolDao().insert(com.lifeos.app.data.db.ToolEntry(tool = "Tasks", title = "Send lab report", group = "Clinic", date = today.toString(), done = true, createdAtMillis = 0))
        db.toolDao().insert(com.lifeos.app.data.db.ToolEntry(tool = "Meetings", title = "Hospital board", group = "Admin", date = today.toString(), time = "16:00", createdAtMillis = 0))
    }

    @Test fun calendarDay() {
        val today = java.time.LocalDate.now()
        runBlocking {
            val ammi = container.database.familyDao().insert(com.lifeos.app.data.db.FamilyMember(name = "Ammi", relation = "Mother"))
            seedRoutine(ammi, today)
        }
        shoot("calendar_day", waitFor = "Hospital board") {
            Frame(Profession.Doctor) { com.lifeos.app.feature.calendar.CalendarScreen(container, onBack = {}, onOpen = {}, now = today.atTime(13, 0), initialView = com.lifeos.app.domain.CalView.Day) }
        }
    }

    @Test fun calendarWeek() {
        val today = java.time.LocalDate.now()
        runBlocking {
            val ammi = container.database.familyDao().insert(com.lifeos.app.data.db.FamilyMember(name = "Ammi", relation = "Mother"))
            seedRoutine(ammi, today)
        }
        shoot("calendar_week", waitFor = "Hospital board") {
            Frame(Profession.Doctor) { com.lifeos.app.feature.calendar.CalendarScreen(container, onBack = {}, onOpen = {}, now = today.atTime(13, 0), initialView = com.lifeos.app.domain.CalView.Week) }
        }
    }

    @Test fun reminderEdit() = shoot("reminder_edit") { Frame(Profession.Teacher) { com.lifeos.app.feature.reminders.ReminderEditScreen(container, 0, "2026-12-20", onBack = {}) } }

    private fun tool(kind: com.lifeos.app.domain.ToolKind, vararg e: com.lifeos.app.data.db.ToolEntry) = runBlocking {
        e.forEach { container.database.toolDao().insert(it.copy(tool = kind.name)) }
    }
    private fun entry(title: String, detail: String = "", phone: String = "", group: String = "", date: java.time.LocalDate? = null, time: String? = null, end: String? = null, day: Int? = null, done: Boolean = false) =
        com.lifeos.app.data.db.ToolEntry(tool = "", title = title, detail = detail, phone = phone, group = group, date = date?.toString(), time = time, endTime = end, weekday = day, done = done, createdAtMillis = 0)

    @Test fun toolPatients() {
        val t = java.time.LocalDate.now()
        tool(com.lifeos.app.domain.ToolKind.Patients,
            entry("Bilal Ahmed", "BP follow-up", "03001234567", date = t, time = "10:30"),
            entry("Sara Khan", "Sugar, new insulin", "03217654321", date = t, time = "12:00"),
            entry("Nadia Iqbal", "Thyroid report", date = t.plusDays(3), time = "17:00"),
            entry("Usman Ali", "Asthma"))
        shoot("tool_patients", waitFor = "Nadia Iqbal") { Frame(Profession.Doctor) { com.lifeos.app.feature.tools.ToolScreen(container, com.lifeos.app.domain.ToolKind.Patients, onBack = {}) } }
    }

    @Test fun toolTimetable() {
        val d = java.time.LocalDate.now().dayOfWeek.value
        tool(com.lifeos.app.domain.ToolKind.Timetable,
            entry("Mathematics", "Room 12 · Sir Asif", time = "08:00", end = "08:45", day = d),
            entry("Physics lab", "Lab 2", time = "09:00", end = "10:30", day = d),
            entry("English", "Room 12", time = "11:00", end = "11:45", day = d),
            entry("Urdu", "Room 9", time = "08:00", end = "08:45", day = d % 7 + 1))
        shoot("tool_timetable", waitFor = "Physics lab") { Frame(Profession.Student) { com.lifeos.app.feature.tools.ToolScreen(container, com.lifeos.app.domain.ToolKind.Timetable, onBack = {}) } }
    }

    @Test fun toolAttendance() {
        tool(com.lifeos.app.domain.ToolKind.Pupils, *listOf("Ali Raza", "Ayesha", "Hamza", "Hina", "Zoya").map { entry(it, group = "7-B") }.toTypedArray(), entry("Ahmed", group = "8-A"))
        runBlocking {
            val dao = container.database.toolDao()
            val today = java.time.LocalDate.now().toString()
            dao.observe("Pupils").let { it.first() }.filter { it.group == "7-B" }.take(3).forEachIndexed { i, e -> dao.mark(com.lifeos.app.data.db.Attendance(e.id, today, i != 1)) }
        }
        shoot("tool_attendance", waitFor = "Zoya") { Frame(Profession.Teacher) { com.lifeos.app.feature.tools.ToolScreen(container, com.lifeos.app.domain.ToolKind.Pupils, onBack = {}) } }
    }

    @Test fun toolFollowUps() {
        val t = java.time.LocalDate.now()
        tool(com.lifeos.app.domain.ToolKind.FollowUps,
            entry("Rashid Traders", "Payment of Rs 45,000", "03001112223", date = t.minusDays(2)),
            entry("Send quote to Hamid", "20 chairs", date = t),
            entry("Call new supplier", date = t.plusDays(4)),
            entry("Bank statement", date = t.minusDays(5), done = true))
        shoot("tool_followups", waitFor = "Call new supplier") { Frame(Profession.Business) { com.lifeos.app.feature.tools.ToolScreen(container, com.lifeos.app.domain.ToolKind.FollowUps, onBack = {}) } }
    }

    @Test fun prayer() {
        container.prayer.update { it.copy(place = com.lifeos.app.domain.PrayerCities.all.first { c -> c.name == "Lahore" }) }
        val at = java.time.LocalDate.of(2026, 12, 17).atTime(14, 5)
        shoot("prayer", waitFor = "Maghrib") { Frame(Profession.Teacher) { com.lifeos.app.feature.prayer.PrayerScreen(container, onBack = {}, nowFixed = at) } }
    }

    @Test fun thingsBills() {
        seedBills()
        shoot("things_bills", waitFor = "SNGPL") { Frame(Profession.Teacher, Tab.Things) { ThingsScreen(container, initialTab = com.lifeos.app.feature.things.ThingsTab.Bills) } }
    }

    @Test fun bill() {
        val id = seedBills()
        shoot("bill", waitFor = "9,120") { Frame(Profession.Teacher) { com.lifeos.app.feature.things.BillScreen(container, id, onBack = {}, onEdit = {}, onOpenBill = {}, onOpenFile = {}) } }
    }

    private fun seedDocs(): Long = runBlocking {
        val dao = container.database.documentDao()
        val today = java.time.LocalDate.now()
        fun d(kind: String, title: String, number: String, expiry: java.time.LocalDate?, holder: String = "Ayesha Khan") =
            com.lifeos.app.data.db.SavedDocument(kind = kind, title = title, number = number, holder = holder, expiryDate = expiry?.toString(), addedAtMillis = 0)
        dao.insert(d("Cnic", "CNIC", "35202-1234567-1", today.plusYears(4).plusMonths(8)).copy(issuedDate = today.minusYears(5).plusMonths(8).toString()))
        val pass = dao.insert(d("Passport", "Passport", "AB1234567", today.plusDays(88)).copy(issuedDate = today.minusYears(5).plusDays(88).toString(), remindDaysBefore = 90))
        dao.insert(d("Licence", "Driving licence", "LHR-123456", today.plusYears(2).plusMonths(1)))
        dao.insert(d("Insurance", "Car insurance · Corolla 2021", "POL-88-2231", today.plusDays(12), holder = ""))
        dao.insert(d("Other", "Matric certificate", "", null))
        pass
    }

    @Test fun thingsDocs() {
        seedDocs()
        shoot("things_docs", waitFor = "Matric certificate") { Frame(Profession.Teacher, Tab.Things) { ThingsScreen(container, initialTab = com.lifeos.app.feature.things.ThingsTab.Documents) } }
    }

    @Test fun document() {
        val id = seedDocs()
        shoot("document", waitFor = "AB1234567") { Frame(Profession.Teacher) { com.lifeos.app.feature.things.DocumentScreen(container, id, onBack = {}, onEdit = {}, onOpenFile = {}) } }
    }

    @Test fun documentEdit() = shoot("document_edit") { Frame(Profession.Teacher) { com.lifeos.app.feature.things.DocumentEditScreen(container, 0, onBack = {}, onSaved = {}) } }

    private fun seedMoney() = runBlocking {
        val dao = container.database.moneyDao()
        val today = java.time.LocalDate.now()
        fun m(income: Boolean, amount: Long, cat: String, note: String, daysAgo: Long) =
            com.lifeos.app.data.db.MoneyEntry(income = income, amount = amount, category = cat, note = note, date = today.minusDays(minOf(daysAgo, today.dayOfMonth - 1L)).toString(), addedAtMillis = 0)
        dao.insert(m(true, 120_000, "Salary", "", 15))
        dao.insert(m(false, 8_450, "Grocery", "Imtiaz store", 3))
        dao.insert(m(false, 3_200, "Transport", "Petrol", 1))
        dao.insert(m(false, 1_850, "Health", "Pharmacy", 1))
        dao.insert(m(false, 950, "Food", "", 0))
        dao.insert(m(false, 30_000, "Grocery", "", 0).copy(date = today.minusMonths(1).toString()))
        container.database.billDao().insert(com.lifeos.app.data.db.Bill(kind = "Electricity", title = "LESCO", amount = 7450, dueDate = today.toString(), paidDate = today.minusDays(minOf(2, today.dayOfMonth - 1L)).toString(), paidAmount = 7450, addedAtMillis = 0))
    }

    @Test fun money() {
        seedMoney()
        shoot("money", waitFor = "Imtiaz store") { Frame(Profession.Teacher) { com.lifeos.app.feature.things.MoneyScreen(container, onBack = {}, onAdd = {}, onOpenEntry = {}, onOpenBill = {}) } }
    }

    @Test fun moneyEdit() = shoot("money_edit") { Frame(Profession.Teacher) { com.lifeos.app.feature.things.MoneyEditScreen(container, 0, false, onBack = {}) } }

    @Test fun billEdit() = shoot("bill_edit") { Frame(Profession.Teacher) { com.lifeos.app.feature.things.BillEditScreen(container, 0, onBack = {}, onSaved = {}) } }

    @Test fun assetEdit() = shoot("asset_edit") { Frame(Profession.Teacher) { com.lifeos.app.feature.things.AssetEditScreen(container, 0, onBack = {}, onSaved = {}) } }

    /** Launcher icon in the common masks, the themed (monochrome) icon, and the splash screen. */
    @Test
    fun appIcon() = shoot("app_icon") {
        @Composable
        fun Icon(shape: Shape, mono: Boolean = false) {
            Box(Modifier.size(108.dp).clip(shape).background(if (mono) Color(0xFF2B3A4A) else Color.Transparent)) {
                if (mono) {
                    Image(painterResource(R.drawable.ic_launcher_monochrome), null, Modifier.fillMaxSize(), colorFilter = ColorFilter.tint(Color(0xFFCFE8FF)))
                } else {
                    Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.fillMaxSize())
                    Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
                }
            }
        }
        Column(
            Modifier.fillMaxSize().background(Color(0xFFE9EEF5)),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(Modifier.padding(top = 32.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Icon(CircleShape)
                Icon(RoundedCornerShape(30.dp))
                Icon(CircleShape, mono = true)
            }
            // Splash: the same orb on the app's base colour.
            Box(Modifier.fillMaxWidth().weight(1f).background(Color(0xFF070B14)), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(240.dp))
            }
        }
    }
}

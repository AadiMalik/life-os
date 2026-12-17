package com.lifeos.app.feature.assistant

import com.lifeos.app.R

import androidx.compose.ui.res.stringResource

import androidx.compose.ui.platform.LocalContext


import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Send
import com.lifeos.app.data.prefs.LanguageStore
import com.lifeos.app.data.reminders.PhoneSpeaker
import com.lifeos.app.domain.VoiceInput
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.core.theme.FieldText
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.glass
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.GlowOrb
import com.lifeos.app.AppContainer
import com.lifeos.app.data.assistant.AssistantAnswer
import com.lifeos.app.data.assistant.AssistantBrain
import com.lifeos.app.domain.Rupees
import com.lifeos.app.domain.AssistantIntent
import com.lifeos.app.domain.CalKind
import com.lifeos.app.feature.prayer.prayerName
import com.lifeos.app.feature.vitals.label
import com.lifeos.app.navigation.Routes
import com.lifeos.app.core.ui.Tab
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import com.lifeos.app.domain.AssistantIntentParser
import com.lifeos.app.domain.MedicineSchedule

/** Example commands; kept in English/Roman Urdu because that is what the parser understands. */
private val suggestions = listOf("Help", "Next medicine", "Aaj kya hai?", "Bills this month", "Last sugar", "Next prayer")

/** Offline assistant. Commands are understood on the phone; voice input arrives in a later phase. */
@Composable
fun AssistantScreen(container: AppContainer, onClose: () -> Unit, onOpen: (String) -> Unit = {}) {
    val p = LocalProfession.current
    var input by remember { mutableStateOf("") }
    var asked by remember { mutableStateOf<String?>(null) }
    var answer by remember { mutableStateOf<AssistantAnswer?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val brain = remember {
        AssistantBrain(
            { container.database }, com.lifeos.app.data.assistant.AndroidNoticeSource(context), context.packageName,
            nextPrayer = {
                val pp = container.prayer.prefs.value
                runCatching { com.lifeos.app.domain.PrayerTimes.next(java.time.LocalDateTime.now(java.time.ZoneId.of(pp.place.zone)), pp.place, pp.method, pp.asr) }.getOrNull()
            },
            saveNote = { text -> container.notes.saveText(0, text.lineSequence().first().take(60), text) },
        )
    }
    val open = { route: String ->
        if (route == NOTICE_ACCESS) runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        else onOpen(route)
    }

    var byVoice by remember { mutableStateOf(false) }
    val submitRef = remember { mutableStateOf<(String) -> Unit>({}) }
    var voiceNote by remember { mutableStateOf<Int?>(null) }
    val listen = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        val heard = r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!heard.isNullOrBlank()) { submitRef.value(heard); byVoice = true }
    }

    fun submit(text: String) {
        if (text.isBlank()) return
        byVoice = false
        voiceNote = null
        asked = text
        input = ""
        scope.launch {
            val a = brain.answer(AssistantIntentParser.parse(text))
            answer = a
            if (a == AssistantAnswer.OpenScan) onOpen(Routes.Scan)
            if (a is AssistantAnswer.Open) onOpen(a.screen.route())
            // Not a known command: the optional on-device model answers from the user's own data.
            if (a == AssistantAnswer.Unknown && container.localAi.ready) {
                if (com.lifeos.app.domain.LocalAi.asksForMedicalAdvice(text)) { answer = AssistantAnswer.AskDoctor; return@launch }
                answer = AssistantAnswer.Thinking
                val reply = container.localAi.ask(text, urdu = context.resources.configuration.locales[0].language == "ur")
                if (asked == text) answer = reply?.let { AssistantAnswer.Ai(it) } ?: AssistantAnswer.Unknown
            }
        }
    }
    submitRef.value = ::submit
    val said = answer?.words()
    val locale = LocalConfiguration.current.locales[0]
    // A question asked by voice gets its answer read out (offline once the phone has the voice).
    androidx.compose.runtime.LaunchedEffect(said?.first, byVoice) {
        val words = said?.first ?: return@LaunchedEffect
        if (byVoice && !PhoneSpeaker(context).say({ words }, listOf(locale))) voiceNote = R.string.voice_no_tts
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Close, contentDescription = stringResource(R.string.close_assistant), tint = LifeColors.Text,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClose).padding(10.dp),
            )
            Text(stringResource(R.string.life_ai), color = LifeColors.Text, fontWeight = FontWeight.Bold, fontFamily = Sora, fontSize = 18.sp, modifier = Modifier.weight(1f).padding(start = 8.dp))
            Text(stringResource(R.string.on_device), color = LifeColors.Success, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) { GlowOrb(p, 112.dp) }
            asked?.let {
                Text(
                    it, color = LifeColors.Text, fontSize = 14.sp,
                    modifier = Modifier.align(Alignment.End).clip(RoundedCornerShape(18.dp)).background(p.glass).padding(12.dp),
                )
            }
            GlassCard(strong = true) {
                Text(said?.first ?: stringResource(R.string.assistant_intro), color = LifeColors.Text, fontSize = 15.sp)
                voiceNote?.let { Text(stringResource(it), color = LifeColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
                said?.second?.let { (label, route) ->
                    Text(
                        label, color = p.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).clickable { open(route) }.padding(vertical = 6.dp),
                    )
                }
            }
            suggestions.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { s ->
                        Text(
                            s, color = LifeColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, LifeColors.GlassBorder, RoundedCornerShape(50))
                                .background(p.glass).clickable { submit(s) }.padding(horizontal = 12.dp, vertical = 9.dp),
                        )
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.glass)
                .border(1.dp, LifeColors.GlassBorder, RoundedCornerShape(24.dp)).padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                input, { input = it }, singleLine = true, modifier = Modifier.weight(1f),
                textStyle = FieldText.copy(fontSize = 15.sp), cursorBrush = SolidColor(p.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit(input) }),
                decorationBox = { inner -> if (input.isEmpty()) Text(stringResource(R.string.type_command), color = LifeColors.TextFaint, fontSize = 15.sp); inner() },
            )
            Spacer(Modifier.padding(4.dp))
            // Opened by "Hey Life": start listening for the question right away.
            val woke by container.hotword.heard.collectAsState()
            LaunchedEffect(woke) {
                if (woke) {
                    container.hotword.heard.value = false
                    try { listen.launch(VoiceInput.intent(LanguageStore.get(context), stringResource = context.getString(R.string.voice_prompt))) } catch (_: android.content.ActivityNotFoundException) { voiceNote = R.string.voice_none }
                }
            }
            Icon(
                androidx.compose.ui.res.painterResource(R.drawable.ic_mic), contentDescription = stringResource(R.string.voice_ask), tint = p.accent,
                modifier = Modifier.clip(RoundedCornerShape(20.dp)).clickable {
                    val i = VoiceInput.intent(LanguageStore.get(context), stringResource = context.getString(R.string.voice_prompt))
                    try { listen.launch(i) } catch (_: android.content.ActivityNotFoundException) { voiceNote = R.string.voice_none }
                }.padding(10.dp),
            )
            Box(
                Modifier.padding(4.dp).clip(RoundedCornerShape(20.dp)).background(p.accent).clickable { submit(input) }.padding(10.dp),
            ) { Icon(Icons.Rounded.Send, contentDescription = stringResource(R.string.send), tint = LifeColors.OnAccent) }
        }
    }
}

internal fun AssistantIntent.Screen.route(): String = when (this) {
    AssistantIntent.Screen.Settings -> Routes.Settings
    AssistantIntent.Screen.Calendar -> Routes.Calendar
    AssistantIntent.Screen.Health -> Tab.Health.route
    AssistantIntent.Screen.Chat -> Tab.Chat.route
    AssistantIntent.Screen.Notes -> Routes.ThingsNotes
    AssistantIntent.Screen.Money -> Routes.Money
    AssistantIntent.Screen.Prayer -> Routes.Prayer
    AssistantIntent.Screen.Emergency -> Routes.EmergencySelf
    AssistantIntent.Screen.Things -> Tab.Things.route
    AssistantIntent.Screen.Backup -> Routes.Backup
    AssistantIntent.Screen.Home -> Tab.Home.route
}

private fun AssistantIntent.Screen.label(): Int = when (this) {
    AssistantIntent.Screen.Settings -> R.string.settings
    AssistantIntent.Screen.Calendar -> R.string.calendar
    AssistantIntent.Screen.Health -> R.string.tab_health
    AssistantIntent.Screen.Chat -> R.string.tab_chat
    AssistantIntent.Screen.Notes -> R.string.notes
    AssistantIntent.Screen.Money -> R.string.money
    AssistantIntent.Screen.Prayer -> R.string.prayer_times
    AssistantIntent.Screen.Emergency -> R.string.emergency
    AssistantIntent.Screen.Things -> R.string.tab_things
    AssistantIntent.Screen.Backup -> R.string.backup
    AssistantIntent.Screen.Home -> R.string.tab_home
}

/** Not a screen in the app: the phone's own notification-access settings. */
private const val NOTICE_ACCESS = "system:notification-access"

private fun clock(millis: Long): String =
    MedicineSchedule.format(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(millis), java.time.ZoneId.systemDefault()).toLocalTime())

/** The answer in words (the chosen language) and the button that goes with it: (label, route). */
@Composable
internal fun AssistantAnswer.words(): Pair<String, Pair<String, String>?> {
    val locale = LocalConfiguration.current.locales[0]
    val day = { d: LocalDate -> d.format(DateTimeFormatter.ofPattern("d MMM", locale)) }
    val health = stringResource(R.string.act_open_health) to Tab.Health.route
    val scan = stringResource(R.string.act_scan) to Routes.Scan
    return when (this) {
        is AssistantAnswer.NeedsNoticeAccess -> stringResource(if (calls) R.string.ans_access_calls else R.string.ans_access_messages) to (stringResource(R.string.act_notice_access) to NOTICE_ACCESS)
        AssistantAnswer.NoticesNotReady -> stringResource(R.string.ans_notices_wait) to null
        AssistantAnswer.NoMissedCalls -> stringResource(R.string.ans_no_missed) to null
        is AssistantAnswer.MissedCalls -> stringResource(R.string.ans_missed_calls, calls.joinToString(", ") { c -> c.who + " · " + clock(c.atMillis) }) to null
        AssistantAnswer.NoNewMessages -> stringResource(R.string.ans_no_messages) to null
        is AssistantAnswer.NewMessages -> messages.joinToString("\n") { m -> "${m.from} (${m.app}): ${m.text}" } to null
        AssistantAnswer.Unknown -> stringResource(R.string.reply_unknown_help) to null
        AssistantAnswer.Thinking -> stringResource(R.string.ai_thinking) to null
        is AssistantAnswer.Ai -> (text + "\n\n" + stringResource(R.string.ai_note)) to null
        AssistantAnswer.AskDoctor -> stringResource(R.string.ai_ask_doctor) to null
        AssistantAnswer.OpenScan -> stringResource(R.string.reply_scan) to scan
        AssistantAnswer.NoBills -> stringResource(R.string.ans_no_bills) to scan
        is AssistantAnswer.Bills -> {
            val main = pluralStringResource(R.plurals.ans_bills, count, count, Rupees.full(total), nextTitle, day(nextDue))
            (if (overdue > 0) main + " " + stringResource(R.string.ans_bills_late, overdue) else main) to (stringResource(R.string.act_open_bills) to Tab.Things.route)
        }
        AssistantAnswer.NoMedicines -> stringResource(R.string.ans_no_meds) to health
        is AssistantAnswer.NextDose -> {
            val main = if (who.isBlank()) stringResource(R.string.ans_next_dose_plain, medicine, MedicineSchedule.format(time)) else stringResource(R.string.ans_next_dose, medicine, who, MedicineSchedule.format(time))
            (if (missed > 0) main + " " + stringResource(R.string.ans_missed, missed) else main) to health
        }
        is AssistantAnswer.DosesDone -> (if (missed > 0) stringResource(R.string.ans_missed, missed) else stringResource(R.string.ans_doses_done)) to health
        is AssistantAnswer.AddMedicineAt -> stringResource(R.string.ans_add_med_at, time?.let(MedicineSchedule::format) ?: "") to health
        AssistantAnswer.NoReports -> stringResource(R.string.reply_report) to scan
        is AssistantAnswer.Report -> stringResource(R.string.ans_report, title, who, day(date)) to (stringResource(R.string.act_open_report) to Routes.record(id))
        is AssistantAnswer.NoReading -> stringResource(R.string.ans_no_reading, type.label()) to health
        is AssistantAnswer.Reading -> stringResource(R.string.ans_reading, type.label(), value, type.unit, who, day(at.toLocalDate())) to (stringResource(R.string.act_open_vitals) to Routes.vitals(memberId, type.name))
        is AssistantAnswer.ChatWith -> stringResource(if (video) R.string.ans_chat_video else R.string.ans_chat, name) to (stringResource(R.string.act_open_chat) to Routes.chatThread(uid))
        is AssistantAnswer.NotInChats -> stringResource(R.string.ans_not_in_chats, name) to (stringResource(R.string.act_new_chat) to Routes.ChatNew)
        AssistantAnswer.Help -> stringResource(R.string.ans_help) to null
        AssistantAnswer.NoAppointments -> stringResource(R.string.ans_no_appointments) to health
        is AssistantAnswer.Appointment -> stringResource(
            R.string.ans_appointment, listOf(title, who, place).filter { it.isNotBlank() }.joinToString(", "), day(at.toLocalDate()), MedicineSchedule.format(at.toLocalTime()),
        ) to (stringResource(R.string.act_open) to Routes.appointments(memberId))
        is AssistantAnswer.Agenda -> {
            val calendar = stringResource(R.string.act_open_calendar) to Routes.Calendar
            if (items.isEmpty()) stringResource(R.string.ans_agenda_free, days) to calendar
            else {
                val lines = items.take(8).map { i ->
                    val what = when (i.kind) {
                        CalKind.Birthday -> stringResource(R.string.cal_birthday, i.title)
                        CalKind.Document -> stringResource(R.string.cal_expires, i.title)
                        CalKind.Vaccine -> stringResource(R.string.cal_vaccine, i.title)
                        else -> i.title
                    }
                    "• " + listOfNotNull(day(i.date), i.time?.let(MedicineSchedule::format), what, i.who.takeIf { it.isNotBlank() && i.kind != CalKind.Birthday }).joinToString(" · ")
                }
                (stringResource(R.string.ans_agenda, days) + "\n" + lines.joinToString("\n")) to calendar
            }
        }
        AssistantAnswer.NoFamily -> stringResource(R.string.ans_no_family) to health
        is AssistantAnswer.NotInFamily -> stringResource(R.string.ans_not_in_family, name) to health
        is AssistantAnswer.FamilyInfo -> {
            val none = stringResource(R.string.ans_not_set)
            people.map { m ->
                stringResource(R.string.ans_family_line, m.name, m.bloodGroup.orEmpty().ifBlank { none }, m.allergies.orEmpty().ifBlank { none }, m.conditions.orEmpty().ifBlank { none })
            }.joinToString("\n") to health
        }
        is AssistantAnswer.Stock -> when {
            !tracked -> stringResource(R.string.ans_stock_none)
            low.isEmpty() -> stringResource(R.string.ans_stock_ok)
            else -> stringResource(R.string.ans_stock_low, low.map { (n, left) -> stringResource(R.string.ans_stock_item, n, left) }.joinToString(", "))
        } to health
        is AssistantAnswer.Spending -> {
            val main = stringResource(R.string.ans_spending, month.atDay(1).format(DateTimeFormatter.ofPattern("MMMM", locale)), Rupees.full(spent), Rupees.full(earned))
            (if (topCategory != null) main + " " + stringResource(R.string.ans_spending_top, topCategory) else main) to (stringResource(R.string.act_open_money) to Routes.Money)
        }
        is AssistantAnswer.Documents -> (
            if (items.isEmpty()) stringResource(R.string.ans_docs_none)
            else stringResource(R.string.ans_docs, items.map { (t, d) -> stringResource(if (d.isBefore(today)) R.string.ans_doc_expired else R.string.ans_doc_expires, t, day(d)) }.joinToString(", "))
            ) to (stringResource(R.string.act_open_bills) to Tab.Things.route)
        AssistantAnswer.NoBirthdays -> stringResource(R.string.ans_no_birthdays) to health
        is AssistantAnswer.Birthday -> (if (date == today) stringResource(R.string.ans_birthday_today, name, turns) else stringResource(R.string.ans_birthday, name, day(date), turns)) to (stringResource(R.string.act_open_calendar) to Routes.Calendar)
        is AssistantAnswer.Vaccines -> (
            if (items.isEmpty()) stringResource(R.string.ans_vaccines_none)
            else stringResource(R.string.ans_vaccines, items.take(5).map { "${it.who}: ${it.title} (${day(it.date)})" }.joinToString("; "))
            ) to (stringResource(R.string.act_open_calendar) to Routes.Calendar)
        is AssistantAnswer.Prayer -> stringResource(R.string.ans_prayer, prayerName(name), MedicineSchedule.format(at.toLocalTime())) to (stringResource(R.string.act_open_prayer) to Routes.Prayer)
        AssistantAnswer.NoteSaved -> stringResource(R.string.ans_note_saved) to (stringResource(R.string.act_open_notes) to Routes.ThingsNotes)
        is AssistantAnswer.Open -> stringResource(R.string.ans_opening, stringResource(screen.label())) to (stringResource(R.string.act_open) to screen.route())
        is AssistantAnswer.Now -> stringResource(
            R.string.ans_now, MedicineSchedule.format(at.toLocalTime()), at.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", locale)),
        ) to null
    }
}

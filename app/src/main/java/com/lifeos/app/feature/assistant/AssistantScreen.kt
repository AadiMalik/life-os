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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.foundation.lazy.items
import com.lifeos.app.data.assistant.AssistantPrefs
import com.lifeos.app.data.assistant.VoiceListener
import com.lifeos.app.data.db.AssistantTurn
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
import com.lifeos.app.feature.reminders.label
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
private val suggestions = listOf("Help", "Next medicine", "Aaj kya hai?", "Kal 9 baje yaad dilana ", "Grocery mein dalo ", "Task add karo ", "Bills this month", "Last sugar", "Next prayer", "Note likho ")

/** A question still being answered (not yet in the saved history). */
private data class Pending(val asked: String, val answer: AssistantAnswer? = null, val byVoice: Boolean = false)

/** Offline assistant. Commands are understood on the phone; questions and answers are kept as history. */
@Composable
fun AssistantScreen(container: AppContainer, onClose: () -> Unit, onOpen: (String) -> Unit = {}) {
    val p = LocalProfession.current
    var input by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Pending?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val dao = remember { container.database.assistantDao() }
    val turns by dao.observe().collectAsState(initial = emptyList())
    val reply by AssistantPrefs.reply.collectAsState()
    val voiceLang by AssistantPrefs.voice.collectAsState()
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
    val open: (String) -> Unit = { route ->
        if (route == NOTICE_ACCESS) { runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
        else onOpen(route)
    }

    var voiceNote by remember { mutableStateOf<Int?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    fun submit(text: String, byVoice: Boolean = false) {
        if (text.isBlank() || pending != null) return
        voiceNote = null
        pending = Pending(text.trim(), byVoice = byVoice)
        input = ""
        scope.launch {
            val a = brain.answer(AssistantIntentParser.parse(text))
            pending = pending?.copy(answer = a)
            if (a == AssistantAnswer.OpenScan) onOpen(Routes.Scan)
            if (a is AssistantAnswer.Open) onOpen(a.screen.route())
            // Not a known command: the optional on-device model answers from the user's own data.
            if (a == AssistantAnswer.Unknown && container.localAi.ready) {
                if (com.lifeos.app.domain.LocalAi.asksForMedicalAdvice(text)) { pending = pending?.copy(answer = AssistantAnswer.AskDoctor); return@launch }
                pending = pending?.copy(answer = AssistantAnswer.Thinking)
                val urdu = (reply.locale() ?: context.resources.configuration.locales[0]).let { it.language == "ur" && it.script != "Latn" }
                val said = container.localAi.ask(text, urdu = urdu, reply = reply)
                pending = pending?.copy(answer = said?.let { AssistantAnswer.Ai(it) } ?: AssistantAnswer.Unknown)
            }
        }
    }

    // Voice: listened to inside the app; the phone's own pop-up only when that is not possible.
    val listener = remember { VoiceListener(context.applicationContext) }
    val listening by listener.state.collectAsState()
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { listener.stop() } }
    val popup = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        val heard = r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!heard.isNullOrBlank()) submit(heard, byVoice = true)
    }
    val tag = VoiceInput.languageTag(voiceLang, LanguageStore.get(context))
    fun startListening() {
        voiceNote = null
        if (listener.available) {
            listener.start(tag, onText = { submit(it, byVoice = true) }, onStop = { why -> voiceNote = why.message() })
        } else {
            try { popup.launch(VoiceInput.intent(tag, context.getString(R.string.voice_prompt))) } catch (_: android.content.ActivityNotFoundException) { voiceNote = R.string.voice_none }
        }
    }
    val askMic = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startListening() else voiceNote = R.string.voice_need_mic
    }
    fun mic() {
        if (listening is VoiceListener.State.Listening) { listener.stop(); return }
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) startListening() else askMic.launch(android.Manifest.permission.RECORD_AUDIO)
    }
    // Opened by "Hey Life": start listening for the question right away.
    val woke by container.hotword.heard.collectAsState()
    LaunchedEffect(woke) {
        if (woke) { container.hotword.heard.value = false; mic() }
    }

    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(turns.size, pending) {
        val count = list.layoutInfo.totalItemsCount
        if (count > 0) list.animateScrollToItem(count - 1)
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Close, contentDescription = stringResource(R.string.close_assistant), tint = LifeColors.Text,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClose).padding(10.dp),
            )
            Text(stringResource(R.string.life_ai), color = LifeColors.Text, fontWeight = FontWeight.Bold, fontFamily = Sora, fontSize = 18.sp, modifier = Modifier.weight(1f).padding(start = 8.dp))
            Text(stringResource(R.string.on_device), color = LifeColors.Success, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            if (turns.isNotEmpty()) {
                Icon(
                    Icons.Rounded.Delete, contentDescription = stringResource(R.string.assistant_clear), tint = LifeColors.TextMuted,
                    modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(14.dp)).clickable { confirmClear = true }.padding(8.dp),
                )
            }
        }
        androidx.compose.foundation.lazy.LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (turns.isEmpty() && pending == null) {
                item { Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) { GlowOrb(p, 112.dp) } }
                item { GlassCard(strong = true) { Text(stringResource(R.string.assistant_intro), color = LifeColors.Text, fontSize = 15.sp) } }
            }
            items(turns, key = { it.id }) { t ->
                Turn(t.question, t.answer, t.actionLabel.takeIf { it.isNotBlank() }?.let { it to t.actionRoute }, onAction = open)
            }
            pending?.let { pend ->
                item(key = "pending") {
                    ReplyLocale(reply.locale()) {
                        PendingTurn(pend, onAction = open, onDone = { said ->
                            scope.launch {
                                dao.insert(AssistantTurn(atMillis = System.currentTimeMillis(), question = pend.asked, answer = said.first, actionLabel = said.second?.first.orEmpty(), actionRoute = said.second?.second.orEmpty()))
                                dao.trim(KEEP_TURNS)
                                if (pending?.asked == pend.asked) pending = null
                            }
                        }, onVoiceNote = { voiceNote = it })
                    }
                }
            }
        }
        voiceNote?.let { Text(stringResource(it), color = LifeColors.TextMuted, fontSize = 12.sp) }
        // Suggestions sit just above the box and step aside while the user types or speaks.
        val talking = listening is VoiceListener.State.Listening
        if (input.isEmpty() && !talking) {
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(suggestions) { s ->
                    Text(
                        s.trim(), color = LifeColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, LifeColors.GlassBorder, RoundedCornerShape(50))
                            .background(p.glass).clickable { if (s.endsWith(' ')) input = s else submit(s) }.padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.glass)
                .border(1.dp, if (talking) p.accent else LifeColors.GlassBorder, RoundedCornerShape(24.dp)).padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (talking) {
                val heard = (listening as VoiceListener.State.Listening).heard
                Text(
                    heard.ifBlank { stringResource(R.string.voice_listening) }, color = if (heard.isBlank()) LifeColors.TextMuted else LifeColors.Text,
                    fontSize = 15.sp, maxLines = 2, modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                )
            } else {
                BasicTextField(
                    input, { input = it }, singleLine = true, modifier = Modifier.weight(1f),
                    textStyle = FieldText.copy(fontSize = 15.sp), cursorBrush = SolidColor(p.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submit(input) }),
                    decorationBox = { inner -> if (input.isEmpty()) Text(stringResource(R.string.type_command), color = LifeColors.TextFaint, fontSize = 15.sp); inner() },
                )
            }
            Spacer(Modifier.padding(4.dp))
            if (talking) {
                Icon(
                    Icons.Rounded.Close, contentDescription = stringResource(R.string.voice_stop), tint = p.accent,
                    modifier = Modifier.clip(RoundedCornerShape(20.dp)).clickable { mic() }.padding(10.dp),
                )
            } else {
                Icon(
                    androidx.compose.ui.res.painterResource(R.drawable.ic_mic), contentDescription = stringResource(R.string.voice_ask), tint = p.accent,
                    modifier = Modifier.clip(RoundedCornerShape(20.dp)).clickable { mic() }.padding(10.dp),
                )
            }
            Box(
                Modifier.padding(4.dp).clip(RoundedCornerShape(20.dp)).background(p.accent).clickable { submit(input) }.padding(10.dp),
            ) { Icon(Icons.Rounded.Send, contentDescription = stringResource(R.string.send), tint = LifeColors.OnAccent) }
        }
    }
    if (confirmClear) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.assistant_clear)) },
            text = { Text(stringResource(R.string.assistant_clear_body)) },
            confirmButton = { androidx.compose.material3.TextButton({ confirmClear = false; scope.launch { dao.clear() } }) { Text(stringResource(R.string.assistant_clear)) } },
            dismissButton = { androidx.compose.material3.TextButton({ confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** How many questions and answers are kept. */
private const val KEEP_TURNS = 200

/** One question (right) and its answer (left card) with the answer's button. */
@Composable
private fun Turn(question: String, answer: String?, action: Pair<String, String>?, onAction: (String) -> Unit) {
    val p = LocalProfession.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            question, color = LifeColors.Text, fontSize = 14.sp,
            modifier = Modifier.align(Alignment.End).clip(RoundedCornerShape(18.dp)).background(p.glass).padding(12.dp),
        )
        GlassCard(strong = true) {
            Text(answer ?: "…", color = LifeColors.Text, fontSize = 15.sp)
            action?.let { (label, route) ->
                Text(
                    label, color = p.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).clickable { onAction(route) }.padding(vertical = 6.dp),
                )
            }
        }
    }
}

/** The answer being worked out; once final it is saved to history (and read out if asked by voice). */
@Composable
private fun PendingTurn(pend: Pending, onAction: (String) -> Unit, onDone: (Pair<String, Pair<String, String>?>) -> Unit, onVoiceNote: (Int) -> Unit) {
    val said = pend.answer?.words()
    Turn(pend.asked, said?.first, said?.second, onAction)
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    LaunchedEffect(pend.answer) {
        val a = pend.answer ?: return@LaunchedEffect
        if (a == AssistantAnswer.Thinking || said == null) return@LaunchedEffect
        if (pend.byVoice) {
            // Roman Urdu is read by an English voice: an Urdu voice cannot read English letters.
            val voices = if (locale.script == "Latn" && locale.language == "ur") listOf(java.util.Locale("en", "IN"), java.util.Locale.ENGLISH) else listOf(locale)
            if (!PhoneSpeaker(context).say({ said.first }, voices)) onVoiceNote(R.string.voice_no_tts)
        }
        onDone(said)
    }
}

/** Shows [content] with the assistant's reply language instead of the app's. */
@Composable
private fun ReplyLocale(locale: java.util.Locale?, content: @Composable () -> Unit) {
    if (locale == null) { content(); return }
    val base = LocalContext.current
    val config = LocalConfiguration.current
    val localized = remember(locale, config) {
        val c = android.content.res.Configuration(config).apply { setLocale(locale) }
        base.createConfigurationContext(c) to c
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalContext provides localized.first, LocalConfiguration provides localized.second, content = content)
}

private fun VoiceInput.Why.message(): Int = when (this) {
    VoiceInput.Why.NotHeard -> R.string.voice_not_heard
    VoiceInput.Why.NoLanguage -> R.string.voice_no_language
    VoiceInput.Why.NoInternet -> R.string.voice_no_internet
    VoiceInput.Why.Busy -> R.string.voice_busy
    VoiceInput.Why.NoPermission -> R.string.voice_need_mic
    VoiceInput.Why.Other -> R.string.voice_failed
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
    // Roman Urdu dates use English month names (the Urdu ones are in Urdu script).
    val locale = LocalConfiguration.current.locales[0].let { if (it.language == "ur" && it.script == "Latn") java.util.Locale.ENGLISH else it }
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
        is AssistantAnswer.ReminderSaved -> {
            val whenText = listOfNotNull(
                day(date).takeIf { repeat == com.lifeos.app.domain.Repeat.None || repeat == com.lifeos.app.domain.Repeat.Yearly || repeat == com.lifeos.app.domain.Repeat.Monthly },
                time?.let(MedicineSchedule::format),
                repeat.takeIf { it != com.lifeos.app.domain.Repeat.None }?.let { it.label() },
            ).joinToString(" · ")
            stringResource(R.string.ans_reminder_saved, title, whenText) to (stringResource(R.string.act_edit_reminder) to Routes.reminder(id))
        }
        AssistantAnswer.ReminderNeedsWhat -> stringResource(R.string.ans_reminder_what) to (stringResource(R.string.cal_add_reminder) to Routes.reminder())
        is AssistantAnswer.ReminderRemoved -> stringResource(R.string.ans_reminder_removed, title) to (stringResource(R.string.act_open_calendar) to Routes.Calendar)
        is AssistantAnswer.NoSuchReminder -> stringResource(R.string.ans_reminder_none, what) to (stringResource(R.string.act_open_calendar) to Routes.Calendar)
        is AssistantAnswer.WhichReminder -> stringResource(R.string.ans_reminder_which, titles.joinToString(", ")) to (stringResource(R.string.act_open_calendar) to Routes.Calendar)
        is AssistantAnswer.TaskSaved -> (if (date != null) stringResource(R.string.ans_task_saved_on, title, day(date)) else stringResource(R.string.ans_task_saved, title)) to
            (stringResource(R.string.act_open_tasks) to Routes.tool(com.lifeos.app.domain.ToolKind.Tasks))
        AssistantAnswer.TaskNeedsWhat -> stringResource(R.string.ans_task_what) to (stringResource(R.string.act_open_tasks) to Routes.tool(com.lifeos.app.domain.ToolKind.Tasks))
        is AssistantAnswer.GroceryAdded -> stringResource(R.string.ans_grocery_added, items.joinToString(", "), list) to (stringResource(R.string.act_open_notes) to Routes.ThingsNotes)
        is AssistantAnswer.GroceryRemoved -> stringResource(R.string.ans_grocery_removed, items.joinToString(", ")) to (stringResource(R.string.act_open_notes) to Routes.ThingsNotes)
        is AssistantAnswer.NotInGrocery -> stringResource(R.string.ans_grocery_missing, items.joinToString(", ")) to (stringResource(R.string.act_open_notes) to Routes.ThingsNotes)
        AssistantAnswer.GroceryNeedsWhat -> stringResource(R.string.ans_grocery_what) to (stringResource(R.string.act_open_notes) to Routes.ThingsNotes)
        AssistantAnswer.AppointmentHowTo -> stringResource(R.string.ans_appointment_how) to health
        is AssistantAnswer.Now -> stringResource(
            R.string.ans_now, MedicineSchedule.format(at.toLocalTime()), at.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", locale)),
        ) to null
    }
}

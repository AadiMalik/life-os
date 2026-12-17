package com.lifeos.app.feature.tools

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifeos.app.AppContainer
import com.lifeos.app.R
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.theme.glass
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.data.db.Attendance
import com.lifeos.app.data.db.ToolEntry
import com.lifeos.app.domain.MedicineSchedule
import com.lifeos.app.domain.ProfessionTools
import com.lifeos.app.domain.ToolKind
import com.lifeos.app.domain.ToolLine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

fun ToolEntry.line() = ToolLine(
    id, title, detail, group, date?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
    time?.let { runCatching { LocalTime.parse(it) }.getOrNull() }, endTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() }, weekday, done,
)

/** What is wrong with a tool form, or null when it can be saved. */
enum class ToolProblem { NoTitle, BadDate, BadTime, NoDay }

object ToolForm {
    fun date(s: String): LocalDate? = s.trim().takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    fun time(s: String): LocalTime? = s.trim().takeIf { it.isNotEmpty() }?.let { t ->
        runCatching { LocalTime.parse(if (t.length == 4 && t[1] == ':') "0$t" else t) }.getOrNull()
    }

    fun check(kind: ToolKind, title: String, date: String, time: String, end: String, weekday: Int?): ToolProblem? = when {
        title.isBlank() -> ToolProblem.NoTitle
        kind.date && date.isNotBlank() && date(date) == null -> ToolProblem.BadDate
        (kind.time && time.isNotBlank() && time(time) == null) || (kind.endTime && end.isNotBlank() && time(end) == null) -> ToolProblem.BadTime
        kind.weekday && weekday == null -> ToolProblem.NoDay
        else -> null
    }
}

class ToolViewModel(container: AppContainer, val kind: ToolKind) : ViewModel() {
    private val dao = container.database.toolDao()
    val entries: StateFlow<List<ToolEntry>?> = dao.observe(kind.name).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val day = MutableStateFlow(LocalDate.now())

    @OptIn(ExperimentalCoroutinesApi::class)
    val marks: StateFlow<Map<Long, Boolean>> = day.flatMapLatest { d -> dao.observeAttendance(d.toString()) }
        .map { l -> l.associate { it.entryId to it.present } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val problem = MutableStateFlow<ToolProblem?>(null)

    fun save(editing: ToolEntry?, title: String, detail: String, phone: String, group: String, date: String, time: String, end: String, weekday: Int?): Boolean {
        ToolForm.check(kind, title, date, time, end, weekday)?.let { problem.value = it; return false }
        problem.value = null
        val e = (editing ?: ToolEntry(tool = kind.name, title = "", createdAtMillis = System.currentTimeMillis())).copy(
            title = title.trim(), detail = detail.trim(), phone = phone.trim(), group = group.trim(),
            date = ToolForm.date(date)?.toString(), time = ToolForm.time(time)?.toString(), endTime = ToolForm.time(end)?.toString(), weekday = weekday,
        )
        viewModelScope.launch { if (editing == null) dao.insert(e) else dao.update(e) }
        return true
    }

    fun setDone(e: ToolEntry, done: Boolean) = viewModelScope.launch { dao.setDone(e.id, done) }
    fun delete(e: ToolEntry) = viewModelScope.launch { dao.delete(e.id) }
    /** Tapping the mark a pupil already has clears it. */
    fun mark(e: ToolEntry, present: Boolean) = viewModelScope.launch {
        val d = day.value.toString()
        if (marks.value[e.id] == present) dao.unmark(e.id, d) else dao.mark(Attendance(e.id, d, present))
    }
    fun clearProblem() { problem.value = null }
}

@Composable
fun toolTitle(kind: ToolKind): String = stringResource(
    when (kind) {
        ToolKind.Patients -> R.string.tool_patients
        ToolKind.Timetable -> R.string.tool_timetable
        ToolKind.Pupils -> R.string.tool_attendance
        ToolKind.FollowUps -> R.string.tool_followups
        ToolKind.Tasks -> R.string.tool_tasks
        ToolKind.Meetings -> R.string.tool_meetings
    },
)

/** One profession tool: patients, timetable, attendance, follow-ups or tasks. All offline. */
@Composable
fun ToolScreen(container: AppContainer, kind: ToolKind, onBack: () -> Unit) {
    val vm: ToolViewModel = viewModel(key = "tool-$kind") { ToolViewModel(container, kind) }
    val all by vm.entries.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    val day by vm.day.collectAsStateWithLifecycle()
    val marks by vm.marks.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<ToolEntry?>(null) }
    var adding by remember { mutableStateOf(false) }
    var pickedClass by remember { mutableStateOf<String?>(null) }
    val p = LocalProfession.current
    val locale = LocalConfiguration.current.locales[0]
    val list = all.orEmpty()
    val byId = list.associateBy { it.id }
    val lines = list.map { it.line() }
    val today = remember { LocalDate.now() }
    val open: (ToolLine) -> Unit = { l -> vm.clearProblem(); editing = byId[l.id] }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), tint = LifeColors.Text,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onBack).padding(10.dp),
            )
            Text(toolTitle(kind), color = LifeColors.Text, fontFamily = Sora, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 6.dp))
            Text(
                stringResource(R.string.add_record), color = LifeColors.OnAccent, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(p.accent).clickable { vm.clearProblem(); adding = true }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        if (all != null && list.isEmpty()) {
            GlassCard { Text(stringResource(R.string.tool_empty), color = LifeColors.TextMuted, fontSize = 14.sp) }
        }
        if (list.isNotEmpty()) when (kind) {
            ToolKind.Patients -> {
                val todays = ProfessionTools.patientsOn(lines, today)
                val later = lines.filter { it.date != null && it.date.isAfter(today) }.sortedWith(compareBy({ it.date }, { it.time }))
                val rest = lines - todays.toSet() - later.toSet()
                Section(stringResource(R.string.tool_today_count, todays.size), todays, locale, today, open, byId)
                Section(stringResource(R.string.upcoming), later, locale, today, open, byId)
                Section(stringResource(R.string.tool_all_patients), rest.sortedBy { it.title.lowercase() }, locale, today, open, byId)
            }
            ToolKind.Timetable -> {
                ChipRow(ProfessionTools.week.map { it.getDisplayName(TextStyle.SHORT, locale) }, day.dayOfWeek.value - 1) { i ->
                    vm.day.value = today.with(DayOfWeek.of(i + 1))
                }
                val classes = ProfessionTools.classesOn(lines, day)
                if (classes.isEmpty()) GlassCard { Text(stringResource(R.string.tool_no_classes), color = LifeColors.TextMuted, fontSize = 14.sp) }
                else Section(null, classes, locale, today, open, byId)
            }
            ToolKind.Pupils -> {
                val byClass = ProfessionTools.classes(lines)
                val names = byClass.keys.toList()
                val cls = pickedClass?.takeIf { it in byClass } ?: names.first()
                if (names.size > 1) ChipRow(names, names.indexOf(cls)) { pickedClass = names[it] }
                val pupils = byClass.getValue(cls)
                val (present, marked, total) = ProfessionTools.attendance(pupils, marks)
                Text(
                    day.format(DateTimeFormatter.ofPattern("EEE, d MMM", locale)) + " · " + stringResource(R.string.tool_present_of, present, total) +
                        if (marked < total) " · " + stringResource(R.string.tool_unmarked, total - marked) else "",
                    color = LifeColors.TextMuted, fontSize = 13.sp,
                )
                GlassCard {
                    pupils.forEach { l ->
                        val e = byId.getValue(l.id)
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(l.title, color = LifeColors.Text, fontSize = 15.sp, modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { open(l) }.padding(vertical = 6.dp))
                            MarkChip("P", marks[l.id] == true, LifeColors.Success) { vm.mark(e, true) }
                            Spacer(Modifier.size(8.dp))
                            MarkChip("A", marks[l.id] == false, LifeColors.Danger) { vm.mark(e, false) }
                        }
                    }
                }
            }
            ToolKind.Meetings -> {
                val upcoming = lines.filter { !it.done && (it.date == null || !it.date.isBefore(today)) }.sortedWith(compareBy({ it.date ?: java.time.LocalDate.MAX }, { it.time }))
                val missed = lines.filter { !it.done && it.date != null && it.date.isBefore(today) }.sortedByDescending { it.date }
                val held = lines.filter { it.done }.sortedByDescending { it.date }
                val tick: (ToolLine) -> Unit = { vm.setDone(byId.getValue(it.id), !it.done) }
                Section(stringResource(R.string.upcoming), upcoming, locale, today, open, byId, onDone = tick)
                Section(stringResource(R.string.tool_not_marked_held), missed, locale, today, open, byId, onDone = tick)
                Section(stringResource(R.string.tool_held), held, locale, today, open, byId, onDone = tick)
            }
            ToolKind.FollowUps, ToolKind.Tasks -> {
                val due = ProfessionTools.dueBy(lines, today)
                val done = lines.filter { it.done }
                val later = lines - due.toSet() - done.toSet()
                Section(stringResource(R.string.tool_due_now), due, locale, today, open, byId, onDone = { vm.setDone(byId.getValue(it.id), !it.done) })
                Section(stringResource(R.string.tool_later), later, locale, today, open, byId, onDone = { vm.setDone(byId.getValue(it.id), !it.done) })
                Section(stringResource(R.string.tool_done), done, locale, today, open, byId, onDone = { vm.setDone(byId.getValue(it.id), !it.done) })
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (adding || editing != null) {
        val e = editing
        ToolDialog(
            kind, e, problem, defaultDay = if (kind == ToolKind.Timetable) day.dayOfWeek.value else null,
            defaultGroup = if (kind == ToolKind.Pupils) pickedClass ?: list.firstOrNull()?.group.orEmpty() else "",
            onCancel = { adding = false; editing = null },
            onDelete = e?.let { { vm.delete(it); editing = null } },
        ) { title, detail, phone, group, date, time, end, weekday ->
            if (vm.save(e, title, detail, phone, group, date, time, end, weekday)) { adding = false; editing = null }
        }
    }
}

@Composable
private fun Section(
    label: String?, lines: List<ToolLine>, locale: Locale, today: LocalDate, onOpen: (ToolLine) -> Unit, byId: Map<Long, ToolEntry>,
    onDone: ((ToolLine) -> Unit)? = null,
) {
    if (lines.isEmpty()) return
    label?.let { SectionLabel(it) }
    GlassCard {
        lines.forEach { l -> LineRow(l, byId[l.id]?.phone.orEmpty(), locale, today, onOpen, onDone) }
    }
}

@Composable
private fun LineRow(l: ToolLine, phone: String, locale: Locale, today: LocalDate, onOpen: (ToolLine) -> Unit, onDone: ((ToolLine) -> Unit)?) {
    val p = LocalProfession.current
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpen(l) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onDone != null) {
            Box(
                Modifier.size(24.dp).clip(CircleShape).background(if (l.done) p.accent else Color.Transparent)
                    .border(2.dp, if (l.done) p.accent else LifeColors.GlassBorder, CircleShape).clickable { onDone(l) },
                contentAlignment = Alignment.Center,
            ) { if (l.done) Text("✓", color = LifeColors.OnAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.size(12.dp))
        } else if (l.time != null) {
            Column(Modifier.width(78.dp).padding(end = 8.dp)) {
                Text(MedicineSchedule.format(l.time), color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                l.endTime?.let { Text(MedicineSchedule.format(it), color = LifeColors.TextFaint, fontSize = 11.sp) }
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                l.title, color = if (l.done) LifeColors.TextMuted else LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                textDecoration = if (l.done) TextDecoration.LineThrough else null,
            )
            val late = !l.done && l.date != null && l.date.isBefore(today)
            val bits = listOfNotNull(
                l.group.takeIf { it.isNotBlank() },
                l.date?.let { d -> (if (d == today) stringResource(R.string.today) else d.format(DateTimeFormatter.ofPattern("d MMM", locale))) + (l.time?.takeIf { onDone != null }?.let { " " + MedicineSchedule.format(it) } ?: "") },
                l.detail.takeIf { it.isNotBlank() },
            )
            if (bits.isNotEmpty()) Text(bits.joinToString(" · "), color = if (late) LifeColors.Danger else LifeColors.TextMuted, fontSize = 12.sp, maxLines = 2)
        }
        if (phone.isNotBlank()) {
            Text(
                "☎", color = p.accent, fontSize = 18.sp,
                modifier = Modifier.clip(CircleShape).clickable {
                    runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phone)))) }
                }.padding(8.dp),
            )
        }
    }
}

@Composable
private fun ChipRow(labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
    val p = LocalProfession.current
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i, s ->
            val sel = i == selected
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(if (sel) p.accent else p.glass)
                    .border(1.dp, if (sel) p.accent else LifeColors.GlassBorder, RoundedCornerShape(50))
                    .clickable { onPick(i) }.padding(horizontal = 12.dp, vertical = 8.dp),
            ) { Text(s, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (sel) LifeColors.OnAccent else LifeColors.Text) }
        }
    }
}

@Composable
private fun MarkChip(text: String, on: Boolean, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(38.dp).clip(CircleShape).background(if (on) color else Color.Transparent)
            .border(1.5.dp, if (on) color else LifeColors.GlassBorder, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (on) Color(0xFF06110B) else LifeColors.TextMuted, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToolDialog(
    kind: ToolKind, initial: ToolEntry?, problem: ToolProblem?, defaultDay: Int?, defaultGroup: String,
    onCancel: () -> Unit, onDelete: (() -> Unit)?,
    onSave: (String, String, String, String, String, String, String, Int?) -> Unit,
) {
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var detail by remember { mutableStateOf(initial?.detail ?: "") }
    var phone by remember { mutableStateOf(initial?.phone ?: "") }
    var group by remember { mutableStateOf(initial?.group ?: defaultGroup) }
    var date by remember { mutableStateOf(initial?.date ?: if (kind == ToolKind.FollowUps || kind == ToolKind.Patients) LocalDate.now().toString() else "") }
    var time by remember { mutableStateOf(initial?.time ?: "") }
    var end by remember { mutableStateOf(initial?.endTime ?: "") }
    var weekday by remember { mutableStateOf(initial?.weekday ?: defaultDay) }
    val p = LocalProfession.current
    val locale = LocalConfiguration.current.locales[0]
    val (titleLabel, detailLabel, groupLabel) = when (kind) {
        ToolKind.Patients -> Triple(R.string.tool_f_patient, R.string.tool_f_condition, R.string.tool_f_group)
        ToolKind.Timetable -> Triple(R.string.tool_f_subject, R.string.tool_f_room, R.string.tool_f_group)
        ToolKind.Pupils -> Triple(R.string.tool_f_pupil, R.string.tool_f_note, R.string.tool_f_class)
        ToolKind.FollowUps -> Triple(R.string.tool_f_followup, R.string.tool_f_note, R.string.tool_f_group)
        ToolKind.Tasks -> Triple(R.string.tool_f_task, R.string.tool_f_note, R.string.tool_f_project)
        ToolKind.Meetings -> Triple(R.string.tool_f_meeting, R.string.tool_f_agenda, R.string.tool_f_place)
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(toolTitle(kind)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(titleLabel)) }, singleLine = true)
                if (kind.group) OutlinedTextField(group, { group = it }, label = { Text(stringResource(groupLabel)) }, singleLine = true)
                if (kind.phone) OutlinedTextField(phone, { phone = it }, label = { Text(stringResource(R.string.field_phone_number)) }, singleLine = true)
                if (kind.weekday) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DayOfWeek.entries.forEach { d ->
                        val sel = weekday == d.value
                        Box(
                            Modifier.clip(RoundedCornerShape(50)).background(if (sel) p.accent else p.glass).clickable { weekday = d.value }.padding(horizontal = 10.dp, vertical = 7.dp),
                        ) { Text(d.getDisplayName(TextStyle.SHORT, locale), fontSize = 12.sp, color = if (sel) LifeColors.OnAccent else LifeColors.Text) }
                    }
                }
                if (kind.date) OutlinedTextField(date, { date = it }, label = { Text(stringResource(if (kind == ToolKind.Patients) R.string.tool_f_next_visit else R.string.tool_f_due)) }, singleLine = true)
                if (kind.time) OutlinedTextField(time, { time = it }, label = { Text(stringResource(if (kind.endTime) R.string.tool_f_start else R.string.tool_f_time)) }, singleLine = true)
                if (kind.endTime) OutlinedTextField(end, { end = it }, label = { Text(stringResource(R.string.tool_f_end)) }, singleLine = true)
                OutlinedTextField(detail, { detail = it }, label = { Text(stringResource(detailLabel)) })
                problem?.let {
                    Text(
                        stringResource(
                            when (it) {
                                ToolProblem.NoTitle -> R.string.tool_p_title
                                ToolProblem.BadDate -> R.string.tool_p_date
                                ToolProblem.BadTime -> R.string.tool_p_time
                                ToolProblem.NoDay -> R.string.tool_p_day
                            },
                        ),
                        color = LifeColors.Danger, fontSize = 13.sp,
                    )
                }
                if (onDelete != null) TextButton(onClick = onDelete) { Text(stringResource(R.string.delete), color = LifeColors.Danger) }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(title, detail, phone, group, date, time, end, weekday) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}

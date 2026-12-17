package com.lifeos.app.feature.appointments

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.lifeos.app.core.theme.TimeText
import com.lifeos.app.core.theme.glass
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.data.db.Appointment
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.reminders.at
import com.lifeos.app.domain.AppointmentProblem
import com.lifeos.app.domain.Appointments
import com.lifeos.app.domain.MedicineSchedule
import com.lifeos.app.domain.Vitals
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class AppointmentsViewModel(container: AppContainer, private val memberId: Long) : ViewModel() {
    private val dao = container.database.appointmentDao()
    val member: StateFlow<FamilyMember?> = container.database.familyDao().observeAll()
        .map { l -> l.firstOrNull { it.id == memberId } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val appointments: StateFlow<List<Appointment>?> = dao.observeForMember(memberId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val problem = MutableStateFlow<AppointmentProblem?>(null)

    /** Adds when [editing] is null. Editing may keep a time that has passed. Returns true when saved. */
    fun save(editing: Appointment?, title: String, place: String, time: String, remindBefore: Int?): Boolean {
        Appointments.check(title, time, LocalDateTime.now(), allowPast = editing != null)?.let { problem.value = it; return false }
        val millis = Appointments.parseTime(time)!!.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        problem.value = null
        viewModelScope.launch {
            if (editing == null) dao.insert(Appointment(memberId = memberId, title = title.trim(), place = place.trim(), atMillis = millis, remindBefore = remindBefore))
            else dao.update(editing.copy(title = title.trim(), place = place.trim(), atMillis = millis, remindBefore = remindBefore))
        }
        return true
    }

    fun setDone(a: Appointment, done: Boolean) = viewModelScope.launch { dao.update(a.copy(done = done)) }
    fun delete(a: Appointment) = viewModelScope.launch { dao.delete(a.id) }
    fun clearProblem() { problem.value = null }
}

/** A member's doctor visits: upcoming first (soonest on top), then past ones. */
@Composable
fun AppointmentsScreen(container: AppContainer, memberId: Long, onBack: () -> Unit) {
    val vm: AppointmentsViewModel = viewModel(key = "appointments-$memberId") { AppointmentsViewModel(container, memberId) }
    val member by vm.member.collectAsStateWithLifecycle()
    val all by vm.appointments.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Appointment?>(null) }
    var adding by remember { mutableStateOf(false) }
    val p = LocalProfession.current
    val locale = LocalConfiguration.current.locales[0]
    val now = remember(all) { LocalDateTime.now() }
    val list = all.orEmpty()
    val upcoming = Appointments.upcoming(list, { it.at() }, { it.done }, now)
    val past = Appointments.past(list, { it.at() }, { it.done }, now)

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), tint = LifeColors.Text,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onBack).padding(10.dp),
            )
            Column(Modifier.weight(1f).padding(start = 6.dp)) {
                Text(stringResource(R.string.appointments), color = LifeColors.Text, fontFamily = Sora, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                member?.let { Text(it.name, color = LifeColors.TextMuted, fontSize = 13.sp) }
            }
            Text(
                stringResource(R.string.add_record), color = LifeColors.OnAccent, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(p.accent).clickable { vm.clearProblem(); adding = true }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        if (all != null && list.isEmpty()) {
            GlassCard { Text(stringResource(R.string.appointments_empty), color = LifeColors.TextMuted, fontSize = 14.sp) }
        }
        if (upcoming.isNotEmpty()) {
            SectionLabel(stringResource(R.string.upcoming))
            upcoming.forEach { a -> AppointmentCard(a, locale, now, onEdit = { vm.clearProblem(); editing = a }, onDone = { vm.setDone(a, true) }) }
        }
        if (past.isNotEmpty()) {
            SectionLabel(stringResource(R.string.past))
            GlassCard {
                past.forEach { a ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { vm.clearProblem(); editing = a }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.title, color = LifeColors.TextMuted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(listOf(dateLine(a.at(), locale), a.place).filter { it.isNotBlank() }.joinToString(" · "), color = LifeColors.TextFaint, fontSize = 12.sp)
                        }
                        if (a.done) Text("✓", color = LifeColors.Success, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (adding || editing != null) {
        val e = editing
        AppointmentDialog(
            initial = e, problem = problem,
            onCancel = { adding = false; editing = null },
            onDelete = e?.let { { vm.delete(it); editing = null } },
        ) { title, place, time, remind ->
            if (vm.save(e, title, place, time, remind)) { adding = false; editing = null }
        }
    }
}

@Composable
private fun AppointmentCard(a: Appointment, locale: Locale, now: LocalDateTime, onEdit: () -> Unit, onDone: () -> Unit) {
    val p = LocalProfession.current
    val at = a.at()
    GlassCard(onClick = onEdit, strong = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.size(58.dp).clip(RoundedCornerShape(14.dp)).background(p.accent.copy(alpha = 0.16f)),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Text(at.format(DateTimeFormatter.ofPattern("d", locale)), color = p.accent, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(at.format(DateTimeFormatter.ofPattern("MMM", locale)), color = p.accent, fontSize = 11.sp)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(a.title, color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    listOf(dayWord(at, now, locale) + " " + MedicineSchedule.format(at.toLocalTime()), a.place).filter { it.isNotBlank() }.joinToString(" · "),
                    color = LifeColors.TextMuted, fontSize = 12.sp,
                )
                Text(remindLabel(a.remindBefore), color = LifeColors.TextFaint, fontSize = 11.sp)
            }
            if (!at.isAfter(now)) {
                Text(
                    stringResource(R.string.mark_done), color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onDone).padding(8.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppointmentDialog(
    initial: Appointment?,
    problem: AppointmentProblem?,
    onCancel: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (String, String, String, Int?) -> Unit,
) {
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var place by remember { mutableStateOf(initial?.place ?: "") }
    var time by remember { mutableStateOf((initial?.at() ?: LocalDateTime.now().plusDays(1).withHour(10).withMinute(0)).format(Vitals.DATE_TIME)) }
    var remind by remember { mutableStateOf(if (initial != null) initial.remindBefore else Appointments.DEFAULT_REMIND) }
    val p = LocalProfession.current
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(if (initial == null) R.string.add_appointment else R.string.edit_appointment)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.field_doctor)) }, singleLine = true)
                OutlinedTextField(place, { place = it }, label = { Text(stringResource(R.string.field_place)) }, singleLine = true)
                // Date and time from pickers; kept together as "yyyy-MM-dd HH:mm" for the form's check.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.lifeos.app.core.ui.DateField(time.substringBefore(' '), { d -> time = d + " " + time.substringAfter(' ', "10:00") }, stringResource(R.string.field_day), modifier = Modifier.weight(1.2f), clearable = false)
                    com.lifeos.app.core.ui.TimeField(time.substringAfter(' ', ""), { t -> time = time.substringBefore(' ') + " " + t }, stringResource(R.string.field_time), modifier = Modifier.weight(1f), clearable = false)
                }
                Text(stringResource(R.string.remind_me), color = LifeColors.TextMuted, fontSize = 12.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Appointments.REMIND_OPTIONS.forEach { m ->
                        val sel = m == remind
                        Box(
                            Modifier.clip(RoundedCornerShape(50)).background(if (sel) p.accent else p.glass)
                                .border(1.dp, if (sel) p.accent else LifeColors.GlassBorder, RoundedCornerShape(50))
                                .clickable { remind = m }.padding(horizontal = 10.dp, vertical = 7.dp),
                        ) { Text(remindChip(m), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (sel) LifeColors.OnAccent else LifeColors.Text) }
                    }
                }
                problem?.let { Text(it.message(), color = LifeColors.Danger, fontSize = 13.sp) }
                if (onDelete != null) TextButton(onClick = onDelete) { Text(stringResource(R.string.delete), color = LifeColors.Danger) }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(title, place, time, remind) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun remindChip(m: Int?): String = when (m) {
    null -> stringResource(R.string.remind_none)
    1440 -> stringResource(R.string.remind_day)
    else -> if (m % 60 == 0) stringResource(R.string.remind_hours, m / 60) else stringResource(R.string.remind_minutes, m)
}

@Composable
private fun remindLabel(m: Int?): String =
    if (m == null) stringResource(R.string.remind_none_long) else stringResource(R.string.remind_before, remindChip(m))

@Composable
private fun dayWord(at: LocalDateTime, now: LocalDateTime, locale: Locale): String = when (at.toLocalDate()) {
    now.toLocalDate() -> stringResource(R.string.today)
    now.toLocalDate().plusDays(1) -> stringResource(R.string.tomorrow)
    else -> at.format(DateTimeFormatter.ofPattern("EEE", locale))
}

internal fun dateLine(at: LocalDateTime, locale: Locale): String =
    at.format(DateTimeFormatter.ofPattern("d MMM yyyy", locale)) + " · " + MedicineSchedule.format(at.toLocalTime())

@Composable
private fun AppointmentProblem.message(): String = stringResource(
    when (this) {
        AppointmentProblem.TitleMissing -> R.string.err_doctor
        AppointmentProblem.BadTime -> R.string.err_vital_time
        AppointmentProblem.PastTime -> R.string.err_past_time
    },
)

package com.lifeos.app.feature.vaccines

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.data.db.Appointment
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.VaccineDose
import com.lifeos.app.domain.EpiSchedule
import com.lifeos.app.domain.VaccineStatus
import com.lifeos.app.domain.VaccineVisit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

class VaccinesViewModel(private val container: AppContainer, private val memberId: Long) : ViewModel() {
    private val dao = container.database.vaccineDao()
    val member: StateFlow<FamilyMember?> = container.database.familyDao().observeAll()
        .map { l -> l.firstOrNull { it.id == memberId } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val doses: StateFlow<List<VaccineDose>> = dao.observeForMember(memberId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    /** The visit last added to appointments, so the button can say so. */
    val added = MutableStateFlow<String?>(null)

    /** Returns false when [date] is not a real date up to today. */
    fun markGiven(code: String, date: String): Boolean {
        val d = try { LocalDate.parse(date.trim()) } catch (_: DateTimeParseException) { return false }
        if (d.isAfter(LocalDate.now())) return false
        viewModelScope.launch { dao.save(VaccineDose(memberId = memberId, code = code, givenDate = d.toString())) }
        return true
    }

    fun remove(code: String) = viewModelScope.launch { dao.remove(memberId, code) }

    /** A visit on its due date at 10:00 (or tomorrow if that has passed), reminded a day before. */
    fun addToAppointments(visit: VaccineVisit, birth: LocalDate, title: String) = viewModelScope.launch {
        var day = visit.dueDate(birth)
        if (!day.isAfter(LocalDate.now())) day = LocalDate.now().plusDays(1)
        val at = day.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        container.database.appointmentDao().insert(Appointment(memberId = memberId, title = title, atMillis = at, remindBefore = 1440))
        added.value = visit.key
    }
}

/** A child's routine vaccines by visit, with what is given, due, overdue or still to come. */
@Composable
fun VaccinesScreen(container: AppContainer, memberId: Long, onBack: () -> Unit, onGrowth: () -> Unit) {
    val vm: VaccinesViewModel = viewModel(key = "vaccines-$memberId") { VaccinesViewModel(container, memberId) }
    val member by vm.member.collectAsStateWithLifecycle()
    val doses by vm.doses.collectAsStateWithLifecycle()
    val added by vm.added.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<String?>(null) }
    val p = LocalProfession.current
    val locale = LocalConfiguration.current.locales[0]
    val today = LocalDate.now()
    val birth = member?.birthDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val given = doses.associate { it.code to it.givenDate }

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
                Text(stringResource(R.string.vaccinations), color = LifeColors.Text, fontFamily = Sora, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                member?.let { m ->
                    val age = birth?.let { ageText(it, today) }
                    Text(listOfNotNull(m.name, age?.let { stringResource(R.string.age_line, it) }).joinToString(" · "), color = LifeColors.TextMuted, fontSize = 13.sp)
                }
            }
        }
        if (member != null && birth == null) {
            GlassCard { Text(stringResource(R.string.vaccines_need_birth), color = LifeColors.TextMuted, fontSize = 14.sp) }
        }
        if (birth != null) {
            val next = EpiSchedule.nextVisit(birth, given.keys)
            GlassCard(strong = true) {
                if (next == null) {
                    Text(stringResource(R.string.vaccines_all_done), color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                } else {
                    val label = visitLabel(next.key)
                    Text(stringResource(R.string.vaccines_next, label, dateText(next.dueDate(birth), locale)), color = LifeColors.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    val overdue = next.vaccines.any { EpiSchedule.status(next, it, birth, given.keys, today) == VaccineStatus.Overdue }
                    Text(
                        EpiSchedule.remaining(next, given.keys).joinToString(" · ") + if (overdue) " · " + stringResource(R.string.vaccine_overdue) else "",
                        color = if (overdue) LifeColors.Warning else LifeColors.TextMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp),
                    )
                    val title = stringResource(R.string.vaccine_visit_title, label)
                    val done = added == next.key
                    Text(
                        stringResource(if (done) R.string.added_to_appointments else R.string.add_to_appointments),
                        color = if (done) LifeColors.TextMuted else p.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                        modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !done) { vm.addToAppointments(next, birth, title) }.padding(vertical = 6.dp),
                    )
                }
            }
            EpiSchedule.visits.forEach { visit ->
                SectionLabel("${visitLabel(visit.key)} · ${dateText(visit.dueDate(birth), locale)}")
                GlassCard {
                    visit.vaccines.forEach { code ->
                        val status = EpiSchedule.status(visit, code, birth, given.keys, today)
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { editing = code }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(code, color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            StatusPill(status, given[code]?.let { dateText(LocalDate.parse(it), locale) })
                        }
                    }
                }
            }
            GlassCard(onClick = onGrowth) {
                Text(stringResource(R.string.growth), color = p.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text(stringResource(R.string.vaccines_note), color = LifeColors.TextFaint, fontSize = 12.sp)
        Spacer(Modifier.height(24.dp))
    }

    editing?.let { code ->
        var date by remember(code) { mutableStateOf(given[code] ?: today.toString()) }
        var bad by remember(code) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(code) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(date, { date = it }, label = { Text(stringResource(R.string.edit_given_date)) }, singleLine = true, isError = bad)
                    if (bad) Text(stringResource(R.string.err_date), color = LifeColors.Danger, fontSize = 13.sp)
                    if (code in given) TextButton(onClick = { vm.remove(code); editing = null }) { Text(stringResource(R.string.remove_dose), color = LifeColors.Danger) }
                }
            },
            confirmButton = {
                TextButton(onClick = { if (vm.markGiven(code, date)) editing = null else bad = true }) { Text(stringResource(R.string.mark_given)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** State in words, never colour alone. */
@Composable
private fun StatusPill(status: VaccineStatus, givenOn: String?) {
    val p = LocalProfession.current
    val (label, color) = when (status) {
        VaccineStatus.Given -> stringResource(R.string.vaccine_given_on, givenOn ?: "") to LifeColors.Success
        VaccineStatus.Overdue -> stringResource(R.string.vaccine_overdue) to LifeColors.Warning
        VaccineStatus.Due -> stringResource(R.string.vaccine_due) to p.accent
        VaccineStatus.Upcoming -> stringResource(R.string.vaccine_upcoming) to LifeColors.TextFaint
    }
    Text(
        (if (status == VaccineStatus.Given) "✓ " else "") + label, color = if (status == VaccineStatus.Upcoming) LifeColors.TextMuted else color,
        fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = if (status == VaccineStatus.Upcoming) 0.08f else 0.16f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

@Composable
fun visitLabel(key: String): String = stringResource(
    when (key) {
        "birth" -> R.string.visit_birth
        "w6" -> R.string.visit_w6
        "w10" -> R.string.visit_w10
        "w14" -> R.string.visit_w14
        "m9" -> R.string.visit_m9
        else -> R.string.visit_m15
    },
)

@Composable
fun ageText(birth: LocalDate, today: LocalDate): String {
    val (y, m, d) = EpiSchedule.age(birth, today)
    return if (y > 0) stringResource(R.string.years_months, y, m) else stringResource(R.string.months_days, m, d)
}

internal fun dateText(d: LocalDate, locale: Locale): String = d.format(DateTimeFormatter.ofPattern("d MMM yyyy", locale))


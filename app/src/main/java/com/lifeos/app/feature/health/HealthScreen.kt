package com.lifeos.app.feature.health

import com.lifeos.app.core.theme.TimeText

import com.lifeos.app.R

import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifeos.app.AppContainer
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.glass
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.domain.MedicineSchedule
import com.lifeos.app.domain.MedicineForm
import com.lifeos.app.domain.MemberForm
import com.lifeos.app.domain.FormProblem
import com.lifeos.app.data.db.Medicine
import com.lifeos.app.data.db.MedicalRecord
import com.lifeos.app.data.db.Vital
import com.lifeos.app.data.db.Appointment
import com.lifeos.app.data.db.VaccineDose
import com.lifeos.app.domain.EpiSchedule
import com.lifeos.app.domain.VaccineStatus
import com.lifeos.app.feature.vaccines.visitLabel
import com.lifeos.app.domain.Appointments
import com.lifeos.app.domain.VitalType
import com.lifeos.app.domain.Vitals
import com.lifeos.app.feature.vitals.at
import com.lifeos.app.data.reminders.at
import com.lifeos.app.feature.vitals.label
import com.lifeos.app.core.ui.LifeIcons
import com.lifeos.app.feature.records.dayLabel
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import java.time.LocalDate
import com.lifeos.app.data.reminders.NotificationPermission
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.lifeos.app.data.db.FamilyMember
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.style.TextDirection

@Composable
fun HealthScreen(
    container: AppContainer,
    onOpenRecords: (Long) -> Unit = {},
    onOpenVitals: (Long) -> Unit = {},
    onOpenAppointments: (Long) -> Unit = {},
    onOpenVaccines: (Long) -> Unit = {},
    onOpenEmergency: (Long) -> Unit = {},
    onScanPrescription: () -> Unit = {},
) {
    val vm: HealthViewModel = viewModel { HealthViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    var showAddMed by remember { mutableStateOf(false) }
    var showAddMember by remember { mutableStateOf(false) }
    var editingMed by remember { mutableStateOf<Medicine?>(null) }
    var editingMember by remember { mutableStateOf<FamilyMember?>(null) }
    // Reminders need notifications: ask once the first medicine is saved, when it is clear why.
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.tab_health), color = LifeColors.Text, fontFamily = Sora, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                stringResource(R.string.sos), color = Color(0xFFFCA5A5), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(LifeColors.Danger.copy(alpha = 0.16f))
                    .border(1.dp, LifeColors.Danger.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                    .clickable { state.selected?.let { onOpenEmergency(it.id) } }.padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }

        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.members.forEach { m ->
                val sel = m.id == state.selected?.id
                Chip(m.name, sel) { vm.select(m.id) }
            }
            Chip(stringResource(R.string.add_chip), false) { showAddMember = true }
        }

        GlassCard(strong = true, radius = 24.dp) {
            Text(
                state.selected?.name?.let { stringResource(R.string.meds_title, it, state.takenCount, state.doses.size) }
                    ?: stringResource(R.string.meds_title_mine, state.takenCount, state.doses.size),
                color = LifeColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
            )
            Spacer(Modifier.height(6.dp))
            if (state.doses.isEmpty()) {
                Text(stringResource(R.string.no_meds), color = LifeColors.TextMuted, fontSize = 13.sp)
            }
            state.doses.forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(MedicineSchedule.format(row.time), style = TimeText, color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(66.dp))
                    Column(Modifier.weight(1f).clickable(onClickLabel = stringResource(R.string.edit_medicine)) { editingMed = row.medicine }) {
                        Text("${row.medicine.name} ${row.medicine.dose}", color = LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        if (row.medicine.instructions.isNotBlank()) Text(row.medicine.instructions, color = LifeColors.TextMuted, fontSize = 12.sp)
                        StockLine(row.medicine)
                    }
                    Box(
                        Modifier.size(44.dp).clip(CircleShape)
                            .background(if (row.taken) p.accent else Color.Transparent)
                            .border(2.dp, if (row.taken) p.accent else LifeColors.GlassBorder, CircleShape)
                            .clickable { vm.toggle(row) },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.mark_as_taken), tint = if (row.taken) LifeColors.OnAccent else LifeColors.TextFaint) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Text(stringResource(R.string.add_medicine_link), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.clickable { showAddMed = true }.padding(vertical = 8.dp))
                // Reads every medicine on the prescription; the user checks each before it is saved.
                Text(stringResource(R.string.scan_prescription_link), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.clickable(onClick = onScanPrescription).padding(vertical = 8.dp))
            }
        }

        if (state.stopped.isNotEmpty()) {
            GlassCard {
                SectionLabel(stringResource(R.string.stopped_meds))
                state.stopped.forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${m.name} ${m.dose}".trim(), color = LifeColors.TextMuted, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text(
                            stringResource(R.string.start_again), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                            modifier = Modifier.clickable { vm.setActive(m, true) }.padding(8.dp),
                        )
                    }
                }
            }
        }

        state.selected?.let { m ->
            val ctx = LocalContext.current
            val failed = stringResource(R.string.share_history_failed)
            val contacts by vm.chatContacts.collectAsStateWithLifecycle()
            MemberCard(m, onEdit = { editingMember = m }, onShare = {
                vm.exportHistory(m.id) { file ->
                    if (file == null) android.widget.Toast.makeText(ctx, failed, android.widget.Toast.LENGTH_SHORT).show()
                    else ctx.startActivity(vm.shareIntent(file))
                }
            })
            CaregiverCard(m, contacts) { vm.setCaregiver(m, it) }
        }

        state.selected?.let { m ->
            val birth = m.birthDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            if (EpiSchedule.isYoungChild(birth, LocalDate.now()) || state.vaccines.isNotEmpty()) VaccinesCard(birth, state.vaccines) { onOpenVaccines(m.id) }
        }
        state.selected?.let { m -> AppointmentsCard(state.appointments) { onOpenAppointments(m.id) } }
        state.selected?.let { m -> VitalsCard(state.vitals) { onOpenVitals(m.id) } }
        state.selected?.let { m -> RecordsCard(state.records) { onOpenRecords(m.id) } }
        Spacer(Modifier.height(110.dp))
    }

    if (showAddMed || editingMed != null) {
        val med = editingMed
        val close = { showAddMed = false; editingMed = null }
        MedicineDialog(
            initial = med, onDismiss = close,
            onStop = med?.let { { vm.setActive(it, false); close() } },
        ) { n, d, i, t, s ->
            vm.saveMedicine(med, n, d, i, t, s); close()
            if (NotificationPermission.needsAsking() && !container.reminders.canNotify()) askNotify.launch(NotificationPermission.NAME)
        }
    }
    if (showAddMember || editingMember != null) {
        val member = editingMember
        val close = { showAddMember = false; editingMember = null }
        MemberDialog(initial = member, onDismiss = close) { n, r, b, a, c, ph, bd -> vm.saveMember(member, n, r, b, a, c, ph, bd); close() }
    }
}

@Composable
private fun MemberCard(m: FamilyMember, onEdit: () -> Unit, onShare: () -> Unit = {}) {
    val p = LocalProfession.current
    GlassCard {
        SectionLabel(stringResource(R.string.member_about, m.name))
        val none = stringResource(R.string.not_added)
        listOf(
            R.string.blood_group to m.bloodGroup,
            R.string.allergies to m.allergies,
            R.string.conditions to m.conditions,
            R.string.emergency_phone to m.emergencyPhone,
            R.string.birth_date to m.birthDate,
        ).forEach { (label, value) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(stringResource(label), color = LifeColors.TextMuted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(
                    value ?: none, color = if (value != null) LifeColors.Text else LifeColors.TextFaint, fontSize = 13.sp,
                    fontWeight = if (value != null) FontWeight.SemiBold else FontWeight.Normal,
                    style = if (label == R.string.emergency_phone || label == R.string.blood_group) LocalTextStyle.current.copy(textDirection = TextDirection.Ltr) else LocalTextStyle.current,
                )
            }
        }
        Text(
            stringResource(R.string.edit_details), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            modifier = Modifier.clickable(onClick = onEdit).padding(vertical = 8.dp),
        )
        Text(
            stringResource(R.string.share_history), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            modifier = Modifier.clickable(onClick = onShare).padding(vertical = 8.dp),
        )
    }
}

@Composable
private fun FormProblem.message(): String = stringResource(
    when (this) {
        FormProblem.NameMissing -> R.string.err_name
        FormProblem.NoTimes -> R.string.err_no_times
        FormProblem.BadTime -> R.string.err_bad_time
        FormProblem.BadBloodGroup -> R.string.err_blood
        FormProblem.BadPhone -> R.string.err_phone
        FormProblem.BadBirthDate -> R.string.err_birth
    },
)

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalProfession.current
    val shape = RoundedCornerShape(50)
    Text(
        label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        color = if (selected) LifeColors.OnAccent else LifeColors.Text,
        modifier = Modifier.clip(shape).background(if (selected) p.accent else p.glass)
            .border(1.dp, if (selected) p.accent else LifeColors.GlassBorder, shape)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

@Composable
private fun MedicineDialog(
    initial: Medicine?,
    onDismiss: () -> Unit,
    onStop: (() -> Unit)?,
    onSave: (String, String, String, String, Int?) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var dose by remember { mutableStateOf(initial?.dose ?: "") }
    var how by remember { mutableStateOf(initial?.instructions ?: "") }
    var times by remember { mutableStateOf(initial?.times?.replace(",", ", ") ?: "08:00, 20:00") }
    var stock by remember { mutableStateOf(initial?.stock?.toString() ?: "") }
    var problem by remember { mutableStateOf<FormProblem?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.add_medicine else R.string.edit_medicine)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.field_name)) }, singleLine = true)
                OutlinedTextField(dose, { dose = it }, label = { Text(stringResource(R.string.field_dose)) }, singleLine = true)
                OutlinedTextField(how, { how = it }, label = { Text(stringResource(R.string.field_how)) })
                OutlinedTextField(times, { times = it }, label = { Text(stringResource(R.string.field_times)) }, singleLine = true)
                OutlinedTextField(stock, { stock = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.field_stock)) }, singleLine = true)
                problem?.let { Text(it.message(), color = LifeColors.Danger, fontSize = 13.sp) }
                if (onStop != null) {
                    TextButton(onClick = onStop) { Text(stringResource(R.string.stop_medicine), color = LifeColors.Danger) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                problem = MedicineForm.check(name, times)
                if (problem == null) onSave(name, dose, how, times, stock.toIntOrNull())
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun MemberDialog(initial: FamilyMember?, onDismiss: () -> Unit, onSave: (String, String, String, String, String, String, String) -> Unit) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var relation by remember { mutableStateOf(initial?.relation ?: "") }
    var blood by remember { mutableStateOf(initial?.bloodGroup ?: "") }
    var allergies by remember { mutableStateOf(initial?.allergies ?: "") }
    var conditions by remember { mutableStateOf(initial?.conditions ?: "") }
    var phone by remember { mutableStateOf(initial?.emergencyPhone ?: "") }
    var birth by remember { mutableStateOf(initial?.birthDate ?: "") }
    var problem by remember { mutableStateOf<FormProblem?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.add_member else R.string.edit_member)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.field_name)) }, singleLine = true)
                OutlinedTextField(relation, { relation = it }, label = { Text(stringResource(R.string.field_relation)) }, singleLine = true)
                OutlinedTextField(blood, { blood = it }, label = { Text(stringResource(R.string.field_blood)) }, singleLine = true)
                OutlinedTextField(allergies, { allergies = it }, label = { Text(stringResource(R.string.field_allergies)) })
                OutlinedTextField(conditions, { conditions = it }, label = { Text(stringResource(R.string.field_conditions)) })
                OutlinedTextField(
                    phone, { phone = it }, label = { Text(stringResource(R.string.field_phone)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
                OutlinedTextField(birth, { birth = it }, label = { Text(stringResource(R.string.field_birth)) }, singleLine = true)
                problem?.let { Text(it.message(), color = LifeColors.Danger, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                problem = MemberForm.check(name, blood, phone, birth)
                if (problem == null) onSave(name, relation, blood, allergies, conditions, phone, birth)
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** "12 left", or a warning once the medicine is running low or out. Nothing when stock is not tracked. */
@Composable
private fun StockLine(m: Medicine) {
    val left = m.stock ?: return
    val perDay = MedicineSchedule.parseTimes(m.times).size
    val (label, color) = when {
        left == 0 -> stringResource(R.string.out_of_stock) to LifeColors.Danger
        MedicineSchedule.needsRefill(left, perDay) -> stringResource(R.string.refill_soon, left) to LifeColors.Warning
        else -> stringResource(R.string.stock_left, left) to LifeColors.TextFaint
    }
    Text(label, color = color, fontSize = 12.sp, fontWeight = if (color == LifeColors.TextFaint) FontWeight.Normal else FontWeight.SemiBold)
}

/** The latest few records for the chosen member; the whole card opens the full list. */
@Composable
private fun RecordsCard(records: List<MedicalRecord>, onOpen: () -> Unit) {
    val p = LocalProfession.current
    val locale = LocalConfiguration.current.locales[0]
    GlassCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(stringResource(R.string.medical_record), Modifier.weight(1f))
            if (records.isNotEmpty()) Text(stringResource(R.string.records_count, records.size), color = LifeColors.TextMuted, fontSize = 12.sp)
        }
        if (records.isEmpty()) {
            Text(stringResource(R.string.medical_record_body), color = LifeColors.TextMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            Text(stringResource(R.string.add_first_record), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
        } else {
            records.take(3).forEach { r ->
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(LifeIcons.Records, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                    Text(r.title, color = LifeColors.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                    Text(dayLabel(LocalDate.parse(r.date), locale), color = LifeColors.TextMuted, fontSize = 12.sp)
                }
            }
            Text(stringResource(R.string.see_all), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
        }
    }
}

/** Latest sugar, blood pressure and weight; the card opens the charts. */
@Composable
private fun VitalsCard(vitals: List<Vital>, onOpen: () -> Unit) {
    val p = LocalProfession.current
    val locale = LocalConfiguration.current.locales[0]
    GlassCard(onClick = onOpen) {
        SectionLabel(stringResource(R.string.vitals))
        if (vitals.isEmpty()) {
            Text(stringResource(R.string.vitals_empty), color = LifeColors.TextMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        } else {
            val fmt = remember(locale) { java.time.format.DateTimeFormatter.ofPattern("d MMM", locale) }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                VitalType.entries.forEach { t ->
                    val latest = vitals.firstOrNull { it.type == t.name }
                    Column(Modifier.weight(1f)) {
                        Text(t.label(), color = LifeColors.TextMuted, fontSize = 12.sp)
                        Text(
                            latest?.let { Vitals.format(t, it.value, it.value2) } ?: "—",
                            style = TimeText, color = LifeColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        )
                        Text(
                            latest?.let { "${t.unit} · ${it.at().format(fmt)}" } ?: t.unit,
                            color = LifeColors.TextFaint, fontSize = 11.sp, maxLines = 1,
                        )
                    }
                }
            }
        }
        Text(stringResource(R.string.vitals_open), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
    }
}

/** The next visit (or a prompt to add one); the card opens the full list. */
@Composable
private fun AppointmentsCard(appointments: List<Appointment>, onOpen: () -> Unit) {
    val p = LocalProfession.current
    val locale = LocalConfiguration.current.locales[0]
    val now = java.time.LocalDateTime.now()
    val next = Appointments.upcoming(appointments, { it.at() }, { it.done }, now).firstOrNull()
    GlassCard(onClick = onOpen) {
        SectionLabel(stringResource(R.string.appointments))
        if (next == null) {
            Text(stringResource(R.string.appointments_card_empty), color = LifeColors.TextMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        } else {
            Text(next.title, color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
            Text(
                listOf(com.lifeos.app.feature.appointments.dateLine(next.at(), locale), next.place).filter { it.isNotBlank() }.joinToString(" · "),
                color = LifeColors.TextMuted, fontSize = 12.sp,
            )
        }
        Text(stringResource(R.string.see_all), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
    }
}

/** For young children: the next vaccination visit and what is left at it. */
@Composable
private fun VaccinesCard(birth: LocalDate?, doses: List<VaccineDose>, onOpen: () -> Unit) {
    val p = LocalProfession.current
    val locale = LocalConfiguration.current.locales[0]
    val given = doses.map { it.code }.toSet()
    GlassCard(onClick = onOpen) {
        SectionLabel(stringResource(R.string.vaccinations))
        val next = birth?.let { EpiSchedule.nextVisit(it, given) }
        val line = when {
            birth == null -> stringResource(R.string.vaccines_need_birth)
            next == null -> stringResource(R.string.vaccines_all_done)
            else -> stringResource(R.string.vaccines_next, visitLabel(next.key), next.dueDate(birth).format(java.time.format.DateTimeFormatter.ofPattern("d MMM", locale)))
        }
        Text(line, color = LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
        if (birth != null && next != null) {
            val overdue = next.vaccines.any { EpiSchedule.status(next, it, birth, given, LocalDate.now()) == VaccineStatus.Overdue }
            Text(
                EpiSchedule.remaining(next, given).joinToString(" · ") + if (overdue) " · " + stringResource(R.string.vaccine_overdue) else "",
                color = if (overdue) LifeColors.Warning else LifeColors.TextMuted, fontSize = 12.sp,
            )
        }
        Text(stringResource(R.string.see_all), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
    }
}

/** Caregiver mode: who is told over chat when this member's dose is not taken within an hour. */
@Composable
private fun CaregiverCard(m: FamilyMember, contacts: List<com.lifeos.app.data.db.ChatContact>, onPick: (String?) -> Unit) {
    val p = LocalProfession.current
    var open by remember { mutableStateOf(false) }
    val current = m.caregiver?.let { uid -> contacts.firstOrNull { it.uid == uid }?.name ?: uid }
    GlassCard(onClick = { open = true }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.caregiver), color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(current ?: stringResource(R.string.caregiver_off), color = if (current != null) p.accent else LifeColors.TextMuted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(stringResource(R.string.caregiver_hint), color = LifeColors.TextMuted, fontSize = 12.sp, lineHeight = 16.sp)
        androidx.compose.material3.DropdownMenu(open, { open = false }) {
            val people = contacts.filter { it.name != it.uid }
            if (people.isEmpty()) Text(stringResource(R.string.caregiver_no_contacts), color = LifeColors.TextMuted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            people.forEach { c -> androidx.compose.material3.DropdownMenuItem(text = { Text(c.name) }, onClick = { open = false; onPick(c.uid) }) }
            androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(R.string.caregiver_off)) }, onClick = { open = false; onPick(null) })
        }
    }
}

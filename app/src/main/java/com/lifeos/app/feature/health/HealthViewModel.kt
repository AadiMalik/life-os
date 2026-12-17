package com.lifeos.app.feature.health

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifeos.app.AppContainer
import com.lifeos.app.data.db.DoseLog
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.Medicine
import com.lifeos.app.data.db.MedicalRecord
import com.lifeos.app.data.db.Vital
import com.lifeos.app.data.db.Appointment
import com.lifeos.app.data.db.VaccineDose
import com.lifeos.app.domain.MedicineForm
import com.lifeos.app.domain.MedicineSchedule
import com.lifeos.app.domain.MemberForm
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

data class DoseRow(val medicine: Medicine, val time: LocalTime, val taken: Boolean)

data class HealthState(
    val members: List<FamilyMember> = emptyList(),
    val selectedId: Long? = null,
    val doses: List<DoseRow> = emptyList(),
    val stopped: List<Medicine> = emptyList(),
    val records: List<MedicalRecord> = emptyList(),
    /** Newest first. */
    val vitals: List<Vital> = emptyList(),
    val appointments: List<Appointment> = emptyList(),
    val vaccines: List<VaccineDose> = emptyList(),
) {
    val selected: FamilyMember? get() = members.firstOrNull { it.id == selectedId } ?: members.firstOrNull()
    val takenCount: Int get() = doses.count { it.taken }
}

@OptIn(ExperimentalCoroutinesApi::class)
class HealthViewModel(private val container: AppContainer) : ViewModel() {
    private val family = container.database.familyDao()
    private val meds = container.database.medicineDao()
    private val selectedId = MutableStateFlow<Long?>(null)
    private val today get() = LocalDate.now().toString()

    private val members = family.observeAll()
    private val selectedMember = combine(members, selectedId) { list, id -> list.firstOrNull { it.id == id } ?: list.firstOrNull() }

    private val doses = selectedMember.flatMapLatest { m ->
        if (m == null) flowOf(emptyList())
        else combine(meds.observeForMember(m.id), meds.observeLogsForDate(today)) { medicines, logs -> buildRows(medicines, logs) }
    }

    private val stopped = selectedMember.flatMapLatest { m -> if (m == null) flowOf(emptyList()) else meds.observeStoppedForMember(m.id) }

    private val records = selectedMember.flatMapLatest { m -> if (m == null) flowOf(emptyList()) else container.database.recordDao().observeForMember(m.id) }

    private val vitals = selectedMember.flatMapLatest { m -> if (m == null) flowOf(emptyList()) else container.database.vitalDao().observeForMember(m.id) }
    private val visits = selectedMember.flatMapLatest { m -> if (m == null) flowOf(emptyList()) else container.database.appointmentDao().observeForMember(m.id) }
    private val vaccines = selectedMember.flatMapLatest { m -> if (m == null) flowOf(emptyList()) else container.database.vaccineDao().observeForMember(m.id) }
    private val extras = combine(stopped, records, vitals, visits, vaccines) { off, recs, vit, apps, vac -> Extras(off, recs, vit, apps, vac) }

    private data class Extras(
        val stopped: List<Medicine>, val records: List<MedicalRecord>, val vitals: List<Vital>,
        val appointments: List<Appointment>, val vaccines: List<VaccineDose>,
    )

    val state: StateFlow<HealthState> = combine(members, selectedId, doses, extras) { list, id, rows, x ->
        HealthState(list, id, rows, x.stopped, x.records, x.vitals, x.appointments, x.vaccines)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HealthState())

    fun select(id: Long) { selectedId.value = id }

    /** Makes the member's history PDF on the phone; [done] gets null if it could not be made. */
    fun exportHistory(memberId: Long, done: (java.io.File?) -> Unit) = viewModelScope.launch {
        done(runCatching { container.historyExport.write(memberId) }.getOrNull())
    }

    fun shareIntent(file: java.io.File) = container.historyExport.shareIntent(file)

    fun toggle(row: DoseRow) = viewModelScope.launch {
        val time = row.time.toString()
        val date = LocalDate.parse(today)
        if (row.taken) container.reminders.untakeDose(row.medicine.id, row.time, date)
        else container.reminders.takeDose(row.medicine.id, row.time, date)
    }

    /** Adds a medicine when [editing] is null, otherwise saves changes to it. The form has already been checked. */
    fun saveMedicine(editing: Medicine?, name: String, dose: String, instructions: String, times: String, stock: Int?) = viewModelScope.launch {
        if (MedicineForm.check(name, times) != null) return@launch
        val clean = MedicineForm.normalizeTimes(times)
        if (editing == null) {
            val member = state.value.selected ?: return@launch
            meds.insert(Medicine(memberId = member.id, name = name.trim(), dose = dose.trim(), instructions = instructions.trim(), times = clean, stock = stock))
        } else {
            meds.update(editing.copy(name = name.trim(), dose = dose.trim(), instructions = instructions.trim(), times = clean, stock = stock))
        }
    }

    /** People this user chats with one-to-one: who can be told about missed doses. */
    val chatContacts: StateFlow<List<com.lifeos.app.data.db.ChatContact>> =
        container.database.chatDao().observeContacts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Caregiver mode: [uid] gets a chat message when this member's dose is missed; null turns it off. */
    fun setCaregiver(member: FamilyMember, uid: String?) = viewModelScope.launch {
        family.setCaregiver(member.id, uid)
        container.reminders.rescheduleAll()
    }

    /** Stopping keeps the medicine and its history; it can be started again. */
    fun setActive(medicine: Medicine, active: Boolean) = viewModelScope.launch { meds.setActive(medicine.id, active) }

    /** Adds a member when [editing] is null, otherwise saves the details. */
    fun saveMember(editing: FamilyMember?, name: String, relation: String, bloodGroup: String, allergies: String, conditions: String, phone: String, birthDate: String = "") = viewModelScope.launch {
        if (MemberForm.check(name, bloodGroup, phone, birthDate) != null) return@launch
        val blood = MemberForm.normalizeBloodGroup(bloodGroup)?.ifEmpty { null }
        val tel = MemberForm.normalizePhone(phone)?.ifEmpty { null }
        val base = editing ?: FamilyMember(name = "", relation = "")
        val m = base.copy(
            name = name.trim(), relation = relation.trim(), bloodGroup = blood,
            allergies = allergies.trim().ifEmpty { null }, conditions = conditions.trim().ifEmpty { null }, emergencyPhone = tel,
            birthDate = MemberForm.normalizeBirthDate(birthDate)?.ifEmpty { null },
        )
        if (editing == null) selectedId.value = family.insert(m) else family.update(m)
    }

    companion object {
        fun buildRows(medicines: List<Medicine>, logs: List<DoseLog>): List<DoseRow> {
            val taken = logs.map { it.medicineId to it.time }.toSet()
            return medicines.flatMap { m ->
                MedicineSchedule.parseTimes(m.times).map { t -> DoseRow(m, t, (m.id to t.toString()) in taken) }
            }.sortedBy { it.time }
        }
    }
}

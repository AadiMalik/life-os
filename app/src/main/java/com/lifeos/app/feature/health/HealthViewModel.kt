package com.lifeos.app.feature.health

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifeos.app.AppContainer
import com.lifeos.app.data.db.DoseLog
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.Medicine
import com.lifeos.app.domain.MedicineSchedule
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

    val state: StateFlow<HealthState> = combine(members, selectedId, doses) { list, id, rows ->
        HealthState(list, id, rows)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HealthState())

    fun select(id: Long) { selectedId.value = id }

    fun toggle(row: DoseRow) = viewModelScope.launch {
        val time = row.time.toString()
        if (row.taken) meds.unlogDose(row.medicine.id, today, time)
        else meds.logDose(DoseLog(medicineId = row.medicine.id, date = today, time = time, takenAtMillis = System.currentTimeMillis()))
    }

    fun addMedicine(name: String, dose: String, instructions: String, times: String, stock: Int?) = viewModelScope.launch {
        val member = state.value.selected ?: return@launch
        if (name.isBlank() || MedicineSchedule.parseTimes(times).isEmpty()) return@launch
        meds.insert(Medicine(memberId = member.id, name = name.trim(), dose = dose.trim(), instructions = instructions.trim(), times = times, stock = stock))
    }

    fun addMember(name: String, relation: String) = viewModelScope.launch {
        if (name.isBlank()) return@launch
        selectedId.value = family.insert(FamilyMember(name = name.trim(), relation = relation.trim()))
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

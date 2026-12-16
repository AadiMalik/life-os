package com.lifeos.app.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifeos.app.AppContainer
import com.lifeos.app.data.db.DoseLog
import com.lifeos.app.data.db.Appointment
import com.lifeos.app.data.reminders.at
import com.lifeos.app.domain.AppointmentEntry
import java.time.ZoneId
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.Medicine
import com.lifeos.app.domain.DoseEntry
import com.lifeos.app.domain.MedicineSchedule
import com.lifeos.app.domain.PlanItem
import com.lifeos.app.domain.TodayPlan
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

data class TodayState(val items: List<PlanItem> = emptyList(), val now: LocalTime = LocalTime.now()) {
    val next: PlanItem? get() = TodayPlan.next(items, now)
}

/** Today's plan for Home: every family member's doses and appointments (bills join in phase 4). */
class HomeViewModel(private val container: AppContainer) : ViewModel() {
    private val meds = container.database.medicineDao()
    private val today get() = LocalDate.now().toString()

    /** Ticks every minute so "next" and "missed" stay right while Home is open. */
    private val clock = flow { while (true) { emit(LocalTime.now()); delay(60_000) } }

    private val todaysVisits = run {
        val zone = ZoneId.systemDefault()
        val start = LocalDate.now().atStartOfDay(zone)
        container.database.appointmentDao().observeBetween(start.toInstant().toEpochMilli(), start.plusDays(1).toInstant().toEpochMilli())
    }
    private val members = container.database.familyDao().observeAll()
    private val plan = combine(members, meds.observeAllActive(), meds.observeLogsForDate(today), todaysVisits) { people, medicines, logs, visits ->
        TodayPlan.build(doseEntries(people, medicines, logs), appointmentEntries(people, visits))
    }

    val state: StateFlow<TodayState> = combine(plan, clock) { items, now -> TodayState(items, now) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayState())

    fun toggleDose(item: PlanItem) = viewModelScope.launch {
        if (item.kind != PlanItem.Kind.Dose) return@launch
        val time = item.time.toString()
        val date = LocalDate.parse(today)
        if (item.done) container.reminders.untakeDose(item.refId, item.time, date)
        else container.reminders.takeDose(item.refId, item.time, date)
    }

    companion object {
        fun appointmentEntries(members: List<FamilyMember>, visits: List<Appointment>): List<AppointmentEntry> {
            val byId = members.associateBy { it.id }
            return visits.map { a ->
                val m = byId[a.memberId]
                AppointmentEntry(a.id, a.title, a.place, m?.name ?: "", m?.isSelf ?: true, a.at().toLocalTime().withSecond(0).withNano(0), a.done)
            }
        }

        fun doseEntries(members: List<FamilyMember>, medicines: List<Medicine>, logs: List<DoseLog>): List<DoseEntry> {
            val byId = members.associateBy { it.id }
            val taken = logs.map { it.medicineId to it.time }.toSet()
            return medicines.flatMap { m ->
                val member = byId[m.memberId]
                MedicineSchedule.parseTimes(m.times).map { t ->
                    DoseEntry(m.id, m.name, m.dose, member?.name ?: "", member?.isSelf ?: true, t, (m.id to t.toString()) in taken)
                }
            }
        }
    }
}

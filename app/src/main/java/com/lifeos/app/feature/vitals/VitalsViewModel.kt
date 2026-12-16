package com.lifeos.app.feature.vitals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifeos.app.AppContainer
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.Vital
import com.lifeos.app.domain.SugarTiming
import com.lifeos.app.domain.VitalPoint
import com.lifeos.app.domain.VitalProblem
import com.lifeos.app.domain.VitalType
import com.lifeos.app.domain.Vitals
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

fun Vital.at(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(takenAtMillis), ZoneId.systemDefault())
fun Vital.point(): VitalPoint = VitalPoint(at(), value, value2)

class VitalsViewModel(private val container: AppContainer, private val memberId: Long) : ViewModel() {
    private val dao = container.database.vitalDao()

    val member: StateFlow<FamilyMember?> = container.database.familyDao().observeAll()
        .map { list -> list.firstOrNull { it.id == memberId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Newest first. */
    val vitals: StateFlow<List<Vital>?> = dao.observeForMember(memberId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val problem = MutableStateFlow<VitalProblem?>(null)

    /** Returns true when saved, so the dialog can close. */
    fun add(type: VitalType, first: String, second: String, timing: SugarTiming?, time: String): Boolean {
        val now = LocalDateTime.now()
        val (reading, bad) = Vitals.parse(type, first, second)
        if (bad != null) { problem.value = bad; return false }
        val (at, badTime) = Vitals.parseTime(time, now)
        if (badTime != null) { problem.value = badTime; return false }
        problem.value = null
        viewModelScope.launch {
            dao.insert(
                Vital(
                    memberId = memberId, type = type.name, value = reading!!.value, value2 = reading.value2,
                    timing = if (type == VitalType.Sugar) timing?.name else null,
                    takenAtMillis = at!!.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                ),
            )
        }
        return true
    }

    fun clearProblem() { problem.value = null }

    fun delete(v: Vital) = viewModelScope.launch { dao.delete(v.id) }
}

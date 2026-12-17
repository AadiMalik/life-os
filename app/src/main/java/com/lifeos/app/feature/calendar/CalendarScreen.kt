package com.lifeos.app.feature.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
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
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.core.ui.Tab
import com.lifeos.app.data.CalendarSource
import com.lifeos.app.domain.CalItem
import com.lifeos.app.domain.CalKind
import com.lifeos.app.domain.CalendarPlan
import com.lifeos.app.domain.MedicineSchedule
import com.lifeos.app.feature.things.Header
import com.lifeos.app.navigation.Routes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModel(container: AppContainer, today: LocalDate) : ViewModel() {
    private val source = CalendarSource(container.database)
    val month = MutableStateFlow(YearMonth.from(today))
    val selected = MutableStateFlow(today)
    val days: StateFlow<Map<LocalDate, List<CalItem>>> = month.flatMapLatest { source.month(it) }.map(CalendarPlan::byDay)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun shift(by: Long) {
        val m = month.value.plusMonths(by)
        month.value = m
        selected.value = if (m == YearMonth.now()) LocalDate.now() else m.atDay(1)
    }
}

private val billColor = Color(0xFFFBBF24)
private val docColor = Color(0xFF60A5FA)
private val vaccineColor = Color(0xFF34D399)
private val birthdayColor = Color(0xFFF472B6)

@Composable
private fun CalKind.color(): Color = when (this) {
    CalKind.Appointment -> LocalProfession.current.accent
    CalKind.Bill -> billColor
    CalKind.Document -> docColor
    CalKind.Vaccine -> vaccineColor
    CalKind.Birthday -> birthdayColor
}

/** A month of everything with a date, and the chosen day's list underneath. */
@Composable
fun CalendarScreen(container: AppContainer, onBack: () -> Unit, onOpen: (String) -> Unit, today: LocalDate = LocalDate.now()) {
    val vm: CalendarViewModel = viewModel { CalendarViewModel(container, today) }
    val month by vm.month.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val days by vm.days.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    val locale = LocalConfiguration.current.locales[0]
    val firstDay = WeekFields.of(locale).firstDayOfWeek

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Header(stringResource(R.string.calendar), onBack)
        GlassCard(strong = true) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("‹", color = LifeColors.Text, fontSize = 26.sp, modifier = Modifier.clip(CircleShape).clickable { vm.shift(-1) }.padding(horizontal = 12.dp))
                Text(
                    month.month.getDisplayName(TextStyle.FULL_STANDALONE, locale) + " " + month.year, color = LifeColors.Text, fontSize = 17.sp,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
                Text("›", color = LifeColors.Text, fontSize = 26.sp, modifier = Modifier.clip(CircleShape).clickable { vm.shift(1) }.padding(horizontal = 12.dp))
            }
            Spacer(Modifier.height(8.dp))
            Row {
                (0 until 7).map { firstDay.plus(it.toLong()) }.forEach { d ->
                    Text(d.getDisplayName(TextStyle.NARROW_STANDALONE, locale), color = LifeColors.TextFaint, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
            CalendarPlan.weeks(month, firstDay).forEach { week ->
                Row {
                    week.forEach { date ->
                        Box(Modifier.weight(1f).aspectRatio(0.9f).padding(2.dp), contentAlignment = Alignment.Center) {
                            if (date != null) DayCell(date, date == today, date == selected, days[date].orEmpty()) { vm.selected.value = date }
                        }
                    }
                }
            }
        }
        SectionLabel(selected.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", locale)))
        val list = days[selected].orEmpty()
        if (list.isEmpty()) GlassCard { Text(stringResource(R.string.calendar_free_day), color = LifeColors.TextMuted, fontSize = 13.sp) }
        list.forEach { item -> AgendaRow(item) { onOpen(route(item)) } }
        Spacer(Modifier.height(24.dp))
    }
}

private fun route(i: CalItem): String = when (i.kind) {
    CalKind.Appointment -> Routes.appointments(i.ref)
    CalKind.Bill -> Routes.bill(i.ref)
    CalKind.Document -> Routes.doc(i.ref)
    CalKind.Vaccine -> Routes.vaccines(i.ref)
    CalKind.Birthday -> Tab.Health.route
}

@Composable
private fun DayCell(date: LocalDate, isToday: Boolean, isSelected: Boolean, items: List<CalItem>, onClick: () -> Unit) {
    val p = LocalProfession.current
    Column(
        Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) p.accent.copy(alpha = 0.22f) else Color.Transparent)
            .border(1.dp, if (isToday) p.accent else Color.Transparent, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text(date.dayOfMonth.toString(), color = if (isToday) p.accent else LifeColors.Text, fontSize = 14.sp, fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal)
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.height(8.dp).padding(top = 3.dp)) {
            items.map { it.kind }.distinct().take(3).forEach { k -> Box(Modifier.size(5.dp).clip(CircleShape).background(k.color())) }
        }
    }
}

@Composable
private fun AgendaRow(item: CalItem, onClick: () -> Unit) {
    GlassCard(radius = 18.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(4.dp).height(36.dp).clip(RoundedCornerShape(2.dp)).background(item.kind.color()))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when (item.kind) {
                        CalKind.Birthday -> stringResource(R.string.cal_birthday, item.title)
                        CalKind.Document -> stringResource(R.string.cal_expires, item.title)
                        CalKind.Vaccine -> stringResource(R.string.cal_vaccine, item.title)
                        else -> item.title
                    },
                    color = if (item.done) LifeColors.TextMuted else LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (item.done) TextDecoration.LineThrough else TextDecoration.None,
                )
                val detail = listOfNotNull(
                    stringResource(kindLabel(item.kind)),
                    item.who.takeIf { it.isNotBlank() && item.kind != CalKind.Birthday },
                    item.done.takeIf { it }?.let { stringResource(if (item.kind == CalKind.Bill) R.string.cal_paid else R.string.cal_done) },
                ).joinToString(" · ")
                Text(detail, color = LifeColors.TextMuted, fontSize = 12.sp)
            }
            item.time?.let { Text(MedicineSchedule.format(it), color = LifeColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

private fun kindLabel(k: CalKind) = when (k) {
    CalKind.Appointment -> R.string.cal_kind_appointment
    CalKind.Bill -> R.string.cal_kind_bill
    CalKind.Document -> R.string.cal_kind_document
    CalKind.Vaccine -> R.string.cal_kind_vaccine
    CalKind.Birthday -> R.string.cal_kind_birthday
}

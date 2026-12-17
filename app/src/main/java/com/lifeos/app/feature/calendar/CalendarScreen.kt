package com.lifeos.app.feature.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.lifeos.app.core.theme.glass
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.core.ui.Tab
import com.lifeos.app.data.CalendarSource
import com.lifeos.app.data.db.ReminderDone
import com.lifeos.app.domain.CalItem
import com.lifeos.app.domain.CalKind
import com.lifeos.app.domain.CalStatus
import com.lifeos.app.domain.CalView
import com.lifeos.app.domain.CalendarPlan
import com.lifeos.app.domain.MedicineSchedule
import com.lifeos.app.domain.ToolKind
import com.lifeos.app.domain.tickable
import com.lifeos.app.feature.things.Header
import com.lifeos.app.navigation.Routes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModel(private val container: AppContainer, today: LocalDate, private val firstDay: DayOfWeek, initialView: CalView = CalView.Month) : ViewModel() {
    private val source = CalendarSource(container.database)
    val view = MutableStateFlow(initialView)
    val selected = MutableStateFlow(today)
    /** Everything in the days the current view shows. */
    val items: StateFlow<List<CalItem>> = combine(view, selected) { v, d -> CalendarPlan.range(v, d, firstDay) }
        .flatMapLatest { (from, to) -> source.range(from, to) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun shift(by: Long) { selected.value = CalendarPlan.shift(view.value, selected.value, by) }

    /** Ticks or un-ticks a dose, reminder, task, meeting or follow-up straight from the calendar. */
    fun toggle(i: CalItem) {
        viewModelScope.launch {
            val db = container.database
            when (i.kind) {
                CalKind.Medicine -> i.time?.let { t -> if (i.done) container.reminders.untakeDose(i.ref, t, i.date) else container.reminders.takeDose(i.ref, t, i.date) }
                CalKind.Reminder -> {
                    if (i.done) db.reminderDao().unmarkDone(i.ref, i.date.toString()) else db.reminderDao().markDone(ReminderDone(i.ref, i.date.toString()))
                    container.reminderAlarms.rescheduleAll()
                }
                CalKind.Task, CalKind.Meeting, CalKind.FollowUp -> db.toolDao().setDone(i.ref, !i.done)
                else -> Unit
            }
        }
    }
}

private val kindColors = mapOf(
    CalKind.Bill to Color(0xFFFBBF24), CalKind.Document to Color(0xFF60A5FA), CalKind.Vaccine to Color(0xFF34D399),
    CalKind.Birthday to Color(0xFFF472B6), CalKind.Medicine to Color(0xFFA78BFA), CalKind.Reminder to Color(0xFFFB923C),
    CalKind.Task to Color(0xFF22D3EE), CalKind.Meeting to Color(0xFF818CF8), CalKind.FollowUp to Color(0xFF2DD4BF),
    CalKind.Patient to Color(0xFFFB7185), CalKind.Class to Color(0xFFA3E635),
)

@Composable
internal fun CalKind.color(): Color = kindColors[this] ?: LocalProfession.current.accent

internal fun CalKind.icon(): String = when (this) {
    CalKind.Appointment -> "🩺"
    CalKind.Bill -> "🧾"
    CalKind.Document -> "📄"
    CalKind.Vaccine -> "💉"
    CalKind.Birthday -> "🎂"
    CalKind.Medicine -> "💊"
    CalKind.Reminder -> "🔔"
    CalKind.Task -> "📋"
    CalKind.Meeting -> "👥"
    CalKind.FollowUp -> "📞"
    CalKind.Patient -> "🧑‍⚕️"
    CalKind.Class -> "📚"
}

/** Day, week or month of everything with a date: routine, reminders, done (green), missed (red) and to come. */
@Composable
fun CalendarScreen(container: AppContainer, onBack: () -> Unit, onOpen: (String) -> Unit, today: LocalDate = LocalDate.now(), now: LocalDateTime = LocalDateTime.now(), initialView: CalView = CalView.Month) {
    val locale = LocalConfiguration.current.locales[0]
    val firstDay = WeekFields.of(locale).firstDayOfWeek
    val vm: CalendarViewModel = viewModel { CalendarViewModel(container, today, firstDay, initialView) }
    val view by vm.view.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    val days = CalendarPlan.byDay(items)

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Header(stringResource(R.string.calendar), onBack, action = stringResource(R.string.cal_add_reminder), actionColor = p.accent) { onOpen(Routes.reminder(date = selected)) }
        // Day / Week / Month
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.glass).padding(4.dp)) {
            CalView.entries.forEach { v ->
                val on = v == view
                Text(
                    stringResource(when (v) { CalView.Day -> R.string.cal_view_day; CalView.Week -> R.string.cal_view_week; CalView.Month -> R.string.cal_view_month }),
                    color = if (on) LifeColors.OnAccent else LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (on) p.accent else Color.Transparent)
                        .clickable { vm.view.value = v }.padding(vertical = 9.dp),
                )
            }
        }
        val (from, to) = CalendarPlan.range(view, selected, firstDay)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = LifeColors.Text, fontSize = 26.sp, modifier = Modifier.clip(CircleShape).clickable { vm.shift(-1) }.padding(horizontal = 12.dp))
            Text(
                when (view) {
                    CalView.Day -> selected.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", locale))
                    CalView.Week -> from.format(DateTimeFormatter.ofPattern("d MMM", locale)) + " – " + to.format(DateTimeFormatter.ofPattern("d MMM", locale))
                    CalView.Month -> YearMonth.from(selected).month.getDisplayName(TextStyle.FULL_STANDALONE, locale) + " " + selected.year
                },
                color = LifeColors.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
            )
            Text("›", color = LifeColors.Text, fontSize = 26.sp, modifier = Modifier.clip(CircleShape).clickable { vm.shift(1) }.padding(horizontal = 12.dp))
        }
        if (today.isBefore(from) || today.isAfter(to)) {
            Text(
                stringResource(R.string.cal_today), color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.CenterHorizontally).clip(CircleShape).clickable { vm.selected.value = today }.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        val counts = CalendarPlan.counts(items, now)
        Summary(counts[CalStatus.Done] ?: 0, counts[CalStatus.Missed] ?: 0, counts[CalStatus.Upcoming] ?: 0)

        when (view) {
            CalView.Month -> {
                GlassCard(strong = true) {
                    Row {
                        (0 until 7).map { firstDay.plus(it.toLong()) }.forEach { d ->
                            Text(d.getDisplayName(TextStyle.NARROW_STANDALONE, locale), color = LifeColors.TextFaint, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                        }
                    }
                    CalendarPlan.weeks(YearMonth.from(selected), firstDay).forEach { week ->
                        Row {
                            week.forEach { date ->
                                Box(Modifier.weight(1f).aspectRatio(0.85f).padding(2.dp), contentAlignment = Alignment.Center) {
                                    if (date != null) DayCell(date, date == today, date == selected, days[date].orEmpty(), now) { vm.selected.value = date }
                                }
                            }
                        }
                    }
                }
                DayList(selected, days[selected].orEmpty(), now, locale, vm::toggle, onOpen)
            }
            CalView.Week -> {
                var d = from
                while (!d.isAfter(to)) {
                    val day = d
                    DayList(day, days[day].orEmpty(), now, locale, vm::toggle, onOpen, compact = true, isToday = day == today) { vm.selected.value = day; vm.view.value = CalView.Day }
                    d = d.plusDays(1)
                }
            }
            CalView.Day -> DayList(selected, days[selected].orEmpty(), now, locale, vm::toggle, onOpen, showTitle = false)
        }
        Legend(items.map { it.kind }.toSet())
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Summary(done: Int, missed: Int, upcoming: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("✓ " + stringResource(R.string.cal_count_done, done), LifeColors.Success)
        Pill("✕ " + stringResource(R.string.cal_count_missed, missed), LifeColors.Danger)
        Pill("• " + stringResource(R.string.cal_count_upcoming, upcoming), LifeColors.TextMuted)
    }
}

@Composable
private fun Pill(text: String, color: Color) {
    Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).background(color.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 5.dp))
}

@Composable
private fun DayList(
    day: LocalDate, list: List<CalItem>, now: LocalDateTime, locale: java.util.Locale, onToggle: (CalItem) -> Unit, onOpen: (String) -> Unit,
    compact: Boolean = false, isToday: Boolean = false, showTitle: Boolean = true, onDay: (() -> Unit)? = null,
) {
    val p = LocalProfession.current
    if (showTitle) {
        Text(
            day.format(DateTimeFormatter.ofPattern(if (compact) "EEE d MMM" else "EEEE, d MMMM", locale)).uppercase(locale),
            color = if (isToday) p.accent else LifeColors.TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
            modifier = Modifier.padding(top = 4.dp).let { m -> onDay?.let { m.clip(RoundedCornerShape(8.dp)).clickable(onClick = it) } ?: m },
        )
    }
    if (list.isEmpty()) {
        if (!compact) GlassCard { Text(stringResource(R.string.calendar_free_day), color = LifeColors.TextMuted, fontSize = 13.sp) }
        else Text(stringResource(R.string.calendar_free_day), color = LifeColors.TextFaint, fontSize = 12.sp)
        return
    }
    list.forEach { item -> AgendaRow(item, CalendarPlan.status(item, now), compact, { onToggle(item) }) { onOpen(route(item)) } }
}

private fun route(i: CalItem): String = when (i.kind) {
    CalKind.Appointment -> Routes.appointments(i.ref)
    CalKind.Bill -> Routes.bill(i.ref)
    CalKind.Document -> Routes.doc(i.ref)
    CalKind.Vaccine -> Routes.vaccines(i.ref)
    CalKind.Birthday, CalKind.Medicine -> Tab.Health.route
    CalKind.Reminder -> Routes.reminder(i.ref)
    CalKind.Task -> Routes.tool(ToolKind.Tasks)
    CalKind.Meeting -> Routes.tool(ToolKind.Meetings)
    CalKind.FollowUp -> Routes.tool(ToolKind.FollowUps)
    CalKind.Patient -> Routes.tool(ToolKind.Patients)
    CalKind.Class -> Routes.tool(ToolKind.Timetable)
}

@Composable
private fun DayCell(date: LocalDate, isToday: Boolean, isSelected: Boolean, items: List<CalItem>, now: LocalDateTime, onClick: () -> Unit) {
    val p = LocalProfession.current
    val missed = items.any { CalendarPlan.status(it, now) == CalStatus.Missed }
    val allDone = items.isNotEmpty() && items.all { val s = CalendarPlan.status(it, now); s == CalStatus.Done || s == CalStatus.Info } && items.any { it.done }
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
        // A red mark when something was missed, a green one when the day is all done.
        when {
            missed -> Text("✕", color = LifeColors.Danger, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            allDone -> Text("✓", color = LifeColors.Success, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun AgendaRow(item: CalItem, status: CalStatus, compact: Boolean, onTick: () -> Unit, onClick: () -> Unit) {
    val kc = item.kind.color()
    GlassCard(radius = 18.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(if (compact) 32.dp else 38.dp).clip(CircleShape).background(kc.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Text(item.kind.icon(), fontSize = if (compact) 15.sp else 18.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when (item.kind) {
                        CalKind.Birthday -> stringResource(R.string.cal_birthday, item.title)
                        CalKind.Document -> stringResource(R.string.cal_expires, item.title)
                        CalKind.Vaccine -> stringResource(R.string.cal_vaccine, item.title)
                        else -> item.title
                    },
                    color = if (item.done) LifeColors.TextMuted else LifeColors.Text, fontSize = if (compact) 14.sp else 15.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (item.done) TextDecoration.LineThrough else TextDecoration.None,
                )
                val statusText = when (status) {
                    CalStatus.Done -> stringResource(if (item.kind == CalKind.Bill) R.string.cal_paid else if (item.kind == CalKind.Medicine) R.string.cal_taken else R.string.cal_done)
                    CalStatus.Missed -> stringResource(R.string.cal_missed)
                    else -> null
                }
                Row {
                    Text(
                        listOfNotNull(stringResource(kindLabel(item.kind)), item.who.takeIf { it.isNotBlank() && item.kind != CalKind.Birthday }).joinToString(" · "),
                        color = kc, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                    )
                    statusText?.let {
                        Text(
                            " · $it", fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            color = if (status == CalStatus.Missed) LifeColors.Danger else LifeColors.Success,
                        )
                    }
                }
            }
            item.time?.let { Text(MedicineSchedule.format(it), color = LifeColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp)) }
            if (item.kind.tickable) {
                val label = stringResource(R.string.cal_mark_done)
                val ring = when (status) { CalStatus.Done -> LifeColors.Success; CalStatus.Missed -> LifeColors.Danger; else -> LifeColors.GlassBorder }
                Box(
                    Modifier.padding(start = 10.dp).size(30.dp).clip(CircleShape)
                        .background(if (status == CalStatus.Done) LifeColors.Success else Color.Transparent)
                        .border(2.dp, ring, CircleShape).clickable(onClick = onTick).semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    if (status == CalStatus.Done) Text("✓", color = Color(0xFF071018), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** What each colour and icon means (only the kinds on screen). */
@Composable
private fun Legend(kinds: Set<CalKind>) {
    if (kinds.isEmpty()) return
    SectionLabel(stringResource(R.string.cal_legend))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CalKind.entries.filter { it in kinds }.forEach { k ->
            Row(
                Modifier.clip(CircleShape).background(k.color().copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(k.icon(), fontSize = 12.sp)
                Text(" " + stringResource(kindLabel(k)), color = k.color(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

internal fun kindLabel(k: CalKind) = when (k) {
    CalKind.Appointment -> R.string.cal_kind_appointment
    CalKind.Bill -> R.string.cal_kind_bill
    CalKind.Document -> R.string.cal_kind_document
    CalKind.Vaccine -> R.string.cal_kind_vaccine
    CalKind.Birthday -> R.string.cal_kind_birthday
    CalKind.Medicine -> R.string.cal_kind_medicine
    CalKind.Reminder -> R.string.cal_kind_reminder
    CalKind.Task -> R.string.cal_kind_task
    CalKind.Meeting -> R.string.cal_kind_meeting
    CalKind.FollowUp -> R.string.cal_kind_followup
    CalKind.Patient -> R.string.cal_kind_patient
    CalKind.Class -> R.string.cal_kind_class
}

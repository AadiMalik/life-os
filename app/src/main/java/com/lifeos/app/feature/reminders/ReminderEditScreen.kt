package com.lifeos.app.feature.reminders

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.AppContainer
import com.lifeos.app.R
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.ui.DateField
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.core.ui.TimeField
import com.lifeos.app.data.db.Reminder
import com.lifeos.app.domain.Repeat
import com.lifeos.app.feature.things.Chips
import com.lifeos.app.feature.things.Header
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun Repeat.label(): String = stringResource(
    when (this) {
        Repeat.None -> R.string.repeat_none
        Repeat.Daily -> R.string.repeat_daily
        Repeat.Weekdays -> R.string.repeat_weekdays
        Repeat.Weekly -> R.string.repeat_weekly
        Repeat.Monthly -> R.string.repeat_every_month
        Repeat.Yearly -> R.string.repeat_yearly
    },
)

/** Add ([id] 0, starting on [date]) or edit a reminder: what, day, time (empty = all day), repeat, last day. */
@Composable
fun ReminderEditScreen(container: AppContainer, id: Long, date: String?, onBack: () -> Unit) {
    val p = LocalProfession.current
    val dao = container.database.reminderDao()
    val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var day by rememberSaveable { mutableStateOf(date ?: LocalDate.now().toString()) }
    var time by rememberSaveable { mutableStateOf("") }
    var repeat by rememberSaveable { mutableStateOf(Repeat.None) }
    var until by rememberSaveable { mutableStateOf("") }
    var missingTitle by rememberSaveable { mutableStateOf(false) }
    var loaded by androidx.compose.runtime.remember { mutableStateOf<Reminder?>(null) }
    LaunchedEffect(id) {
        if (id != 0L && loaded == null) dao.get(id)?.let { r ->
            loaded = r; title = r.title; note = r.note; day = r.startDate; time = r.time.orEmpty(); repeat = Repeat.fromKey(r.repeat); until = r.untilDate.orEmpty()
        }
    }
    fun save() {
        if (title.isBlank()) { missingTitle = true; return }
        val r = Reminder(
            id = id, title = title.trim(), note = note.trim(), startDate = day.ifBlank { LocalDate.now().toString() }, time = time.ifBlank { null },
            repeat = repeat.name, untilDate = until.takeIf { it.isNotBlank() && repeat != Repeat.None },
            createdAtMillis = loaded?.createdAtMillis ?: System.currentTimeMillis(),
        )
        scope.launch {
            if (id == 0L) dao.insert(r) else dao.update(r)
            container.reminderAlarms.rescheduleAll()
            onBack()
        }
    }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Header(
            stringResource(if (id == 0L) R.string.reminder_add else R.string.reminder_edit), onBack,
            action = if (id != 0L) stringResource(R.string.delete) else null, actionColor = LifeColors.Danger,
        ) { scope.launch { dao.delete(id); container.reminderAlarms.rescheduleAll(); onBack() } }
        OutlinedTextField(
            title, { title = it; missingTitle = false }, label = { Text(stringResource(R.string.reminder_what)) }, singleLine = true,
            isError = missingTitle, modifier = Modifier.fillMaxWidth(),
        )
        if (missingTitle) Text(stringResource(R.string.err_name), color = LifeColors.Danger, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DateField(day, { day = it }, stringResource(R.string.field_day), modifier = Modifier.weight(1.2f), clearable = false)
            TimeField(time, { time = it }, stringResource(R.string.reminder_time_optional), modifier = Modifier.weight(1f))
        }
        SectionLabel(stringResource(R.string.reminder_repeat))
        Chips(Repeat.entries, repeat, { it.label() }) { repeat = it }
        if (repeat != Repeat.None) DateField(until, { until = it }, stringResource(R.string.reminder_until), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.asset_note)) }, modifier = Modifier.fillMaxWidth())
        Box(
            Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(p.accent, p.accent2)))
                .clickable { save() },
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(R.string.save), color = Color(0xFF071018), fontSize = 15.sp, fontWeight = FontWeight.Bold) }
    }
}

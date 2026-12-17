package com.lifeos.app.feature.vitals

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.lifeos.app.data.db.Vital
import com.lifeos.app.domain.SugarTiming
import com.lifeos.app.domain.VitalProblem
import com.lifeos.app.domain.VitalType
import com.lifeos.app.domain.Vitals
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val RANGES = listOf(7L, 30L, 90L)

/** Sugar, blood pressure and weight for one family member: chart, averages and every reading. */
@Composable
fun VitalsScreen(container: AppContainer, memberId: Long, onBack: () -> Unit, initialType: VitalType = VitalType.Sugar) {
    val vm: VitalsViewModel = viewModel(key = "vitals-$memberId") { VitalsViewModel(container, memberId) }
    val member by vm.member.collectAsStateWithLifecycle()
    val all by vm.vitals.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    var type by rememberSaveable { mutableStateOf(initialType) }
    var days by rememberSaveable { mutableStateOf(30L) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Vital?>(null) }
    val p = LocalProfession.current
    val locale = LocalConfiguration.current.locales[0]
    val now = remember(all) { LocalDateTime.now() }
    val ofType = all.orEmpty().filter { it.type == type.name }
    val points = Vitals.window(ofType.map { it.point() }, days, now)
    val shown = ofType.filter { !it.at().isBefore(now.minusDays(days)) }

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
                Text(stringResource(R.string.vitals), color = LifeColors.Text, fontFamily = Sora, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                member?.let { Text(it.name, color = LifeColors.TextMuted, fontSize = 13.sp) }
            }
            Text(
                stringResource(R.string.add_record), color = LifeColors.OnAccent, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(p.accent).clickable { vm.clearProblem(); adding = true }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VitalType.entries.forEach { t -> Chip(t.shortLabel(), t == type, Modifier.weight(1f)) { type = t } }
        }
        GlassCard(strong = true) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${type.label()} · ${type.unit}", color = LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                RANGES.forEach { d ->
                    val sel = d == days
                    Text(
                        stringResource(R.string.days_short, d), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        color = if (sel) LifeColors.Text else LifeColors.TextMuted,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (sel) p.glass else Color.Transparent)
                            .clickable { days = d }.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
            if (type == VitalType.BloodPressure && points.isNotEmpty()) {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    LegendKey(SystolicColor, stringResource(R.string.systolic))
                    LegendKey(DiastolicColor, stringResource(R.string.diastolic))
                }
            }
            Spacer(Modifier.height(8.dp))
            if (points.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.vitals_none_in_range), color = LifeColors.TextMuted, fontSize = 13.sp)
                }
            } else {
                val summary = Vitals.summary(points)!!
                val desc = stringResource(
                    R.string.vitals_chart_desc, type.label(), points.size,
                    Vitals.format(type, summary.average, summary.average2), type.unit,
                )
                VitalChart(points, type, now.minusDays(days), now, p.accent, p.base, locale, desc)
                Spacer(Modifier.height(10.dp))
                Row {
                    Stat(stringResource(R.string.average), Vitals.format(type, summary.average, summary.average2), Modifier.weight(1f))
                    Stat(stringResource(R.string.lowest), Vitals.format(type, summary.lowest.value, summary.lowest.value2), Modifier.weight(1f))
                    Stat(stringResource(R.string.highest), Vitals.format(type, summary.highest.value, summary.highest.value2), Modifier.weight(1f))
                }
            }
        }
        if (shown.isNotEmpty()) {
            SectionLabel(stringResource(R.string.readings))
            GlassCard {
                val fmt = remember(locale) { DateTimeFormatter.ofPattern("EEE d MMM · h:mm a", locale) }
                shown.forEach { v ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(Vitals.format(type, v.value, v.value2), style = TimeText, color = LifeColors.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Text(" ${type.unit}", style = TimeText, color = LifeColors.TextMuted, fontSize = 12.sp)
                            }
                            val timing = SugarTiming.fromName(v.timing)?.label()
                            Text(listOfNotNull(v.at().format(fmt), timing).joinToString(" · "), color = LifeColors.TextMuted, fontSize = 12.sp)
                        }
                        Text(
                            "✕", color = LifeColors.TextFaint, fontSize = 14.sp,
                            modifier = Modifier.clip(CircleShape).clickable { deleting = v }.padding(10.dp),
                        )
                    }
                }
            }
        }
        Text(stringResource(R.string.vitals_note), color = LifeColors.TextFaint, fontSize = 12.sp)
        Spacer(Modifier.height(24.dp))
    }

    if (adding) {
        AddVitalDialog(type, problem, onCancel = { adding = false }) { t, a, b, timing, time ->
            if (vm.add(t, a, b, timing, time)) { adding = false; type = t }
        }
    }
    deleting?.let { v ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.delete_reading_q)) },
            text = { Text("${Vitals.format(type, v.value, v.value2)} ${type.unit}") },
            confirmButton = { TextButton(onClick = { vm.delete(v); deleting = null }) { Text(stringResource(R.string.delete), color = LifeColors.Danger) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun AddVitalDialog(
    initial: VitalType,
    problem: VitalProblem?,
    onCancel: () -> Unit,
    onSave: (VitalType, String, String, SugarTiming?, String) -> Unit,
) {
    var type by remember { mutableStateOf(initial) }
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var timing by remember { mutableStateOf(SugarTiming.Fasting) }
    var time by remember { mutableStateOf(LocalDateTime.now().format(Vitals.DATE_TIME)) }
    val numbers = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.add_reading)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VitalType.entries.forEach { t -> Chip(t.shortLabel(), t == type) { type = t } }
                }
                when (type) {
                    VitalType.Sugar -> {
                        OutlinedTextField(first, { first = it }, label = { Text(stringResource(R.string.field_sugar)) }, singleLine = true, keyboardOptions = numbers)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SugarTiming.entries.forEach { s -> Chip(s.label(), s == timing) { timing = s } }
                        }
                    }
                    VitalType.BloodPressure -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(first, { first = it }, label = { Text(stringResource(R.string.systolic)) }, singleLine = true, keyboardOptions = numbers, modifier = Modifier.weight(1f))
                        OutlinedTextField(second, { second = it }, label = { Text(stringResource(R.string.diastolic)) }, singleLine = true, keyboardOptions = numbers, modifier = Modifier.weight(1f))
                    }
                    VitalType.Weight -> OutlinedTextField(first, { first = it }, label = { Text(stringResource(R.string.field_weight)) }, singleLine = true, keyboardOptions = numbers)
                    VitalType.Height -> OutlinedTextField(first, { first = it }, label = { Text(stringResource(R.string.field_height)) }, singleLine = true, keyboardOptions = numbers)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.lifeos.app.core.ui.DateField(time.substringBefore(' '), { d -> time = d + " " + time.substringAfter(' ', "09:00") }, stringResource(R.string.field_day), modifier = Modifier.weight(1.2f), clearable = false)
                    com.lifeos.app.core.ui.TimeField(time.substringAfter(' ', ""), { t -> time = time.substringBefore(' ') + " " + t }, stringResource(R.string.field_time), modifier = Modifier.weight(1f), clearable = false)
                }
                problem?.let { Text(it.message(), color = LifeColors.Danger, fontSize = 13.sp) }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(type, first, second, timing, time) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Chip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalProfession.current
    val shape = RoundedCornerShape(50)
    Box(
        modifier.clip(shape).background(if (selected) p.accent else p.glass)
            .border(1.dp, if (selected) p.accent else LifeColors.GlassBorder, shape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (selected) LifeColors.OnAccent else LifeColors.Text, maxLines = 1)
    }
}

@Composable
private fun LegendKey(c: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(14.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(c))
        Text(label, color = LifeColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = LifeColors.TextMuted, fontSize = 11.sp)
        Text(value, style = TimeText, color = LifeColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun VitalType.label(): String = stringResource(
    when (this) {
        VitalType.Sugar -> R.string.vital_sugar
        VitalType.BloodPressure -> R.string.vital_bp
        VitalType.Weight -> R.string.vital_weight
        VitalType.Height -> R.string.vital_height
    },
)

/** For chips: "BP" instead of "Blood pressure". */
@Composable
fun VitalType.shortLabel(): String = if (this == VitalType.BloodPressure) stringResource(R.string.vital_bp_short) else label()

@Composable
fun SugarTiming.label(): String = stringResource(
    when (this) {
        SugarTiming.Fasting -> R.string.sugar_fasting
        SugarTiming.BeforeMeal -> R.string.sugar_before_meal
        SugarTiming.AfterMeal -> R.string.sugar_after_meal
        SugarTiming.Random -> R.string.sugar_random
    },
)

@Composable
private fun VitalProblem.message(): String = stringResource(
    when (this) {
        VitalProblem.Empty -> R.string.err_vital_empty
        VitalProblem.NotANumber -> R.string.err_vital_number
        VitalProblem.OutOfRange -> R.string.err_vital_range
        VitalProblem.BpOrder -> R.string.err_vital_bp_order
        VitalProblem.BadTime -> R.string.err_vital_time
        VitalProblem.FutureTime -> R.string.err_vital_future
    },
)

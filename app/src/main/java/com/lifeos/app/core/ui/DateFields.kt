package com.lifeos.app.core.ui

import android.content.Context
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.lifeos.app.R
import com.lifeos.app.domain.DateStyle
import com.lifeos.app.domain.ScanDates
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** The chosen date format, read once at start and changed in Settings. */
object DateStyles {
    private const val FILE = "display"
    private const val KEY = "date_style"
    private val _current = MutableStateFlow(DateStyle.DayMonthName)
    val current: StateFlow<DateStyle> = _current

    fun load(context: Context) {
        _current.value = DateStyle.fromKey(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null))
    }

    fun set(context: Context, style: DateStyle) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, style.name).apply()
        _current.value = style
    }
}

/** A date in the user's chosen format. */
@Composable
fun formatDate(d: LocalDate): String {
    val style by DateStyles.current.collectAsState()
    return style.format(d, LocalConfiguration.current.locales[0])
}

/** The date in [value] (ISO, or as read from a scan like "18 Dec 2026"), or null. */
fun dateIn(value: String): LocalDate? = if (value.isBlank()) null else ScanDates.first(value.trim())

/**
 * A date picked from a calendar, never typed. Shows [value] in the chosen format and hands back
 * ISO text ("2026-12-31", or "" when cleared) to [onChange], which every form already reads.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    isError: Boolean = false,
    clearable: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    val date = dateIn(value)
    val shown = date?.let { formatDate(it) } ?: value
    val taps = remember { MutableInteractionSource() }
    LaunchedEffect(taps) { taps.interactions.collect { if (it is PressInteraction.Release) open = true } }
    OutlinedTextField(
        shown, {}, readOnly = true, singleLine = true, isError = isError, modifier = modifier, interactionSource = taps,
        label = { Text(label) },
        trailingIcon = { Text("📅") },
    )
    if (open) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (date ?: LocalDate.now()).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }
                    open = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { if (clearable) onChange(""); open = false }) {
                    Text(stringResource(if (clearable) R.string.date_clear else R.string.cancel))
                }
            },
        ) { DatePicker(state) }
    }
}

/** A time picked from a clock, never typed; hands back "HH:mm" (or "" when cleared). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    isError: Boolean = false,
    clearable: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    val time = runCatching { LocalTime.parse(value.trim()) }.getOrNull()
    val taps = remember { MutableInteractionSource() }
    LaunchedEffect(taps) { taps.interactions.collect { if (it is PressInteraction.Release) open = true } }
    OutlinedTextField(
        time?.let(com.lifeos.app.domain.MedicineSchedule::format) ?: value, {}, readOnly = true, singleLine = true, isError = isError,
        modifier = modifier, interactionSource = taps, label = { Text(label) }, trailingIcon = { Text("🕘") },
    )
    if (open) {
        val start = time ?: LocalTime.of(9, 0)
        val state = rememberTimePickerState(start.hour, start.minute, is24Hour = false)
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = { TextButton(onClick = { onChange("%02d:%02d".format(state.hour, state.minute)); open = false }) { Text(stringResource(R.string.ok)) } },
            dismissButton = {
                TextButton(onClick = { if (clearable) onChange(""); open = false }) {
                    Text(stringResource(if (clearable) R.string.date_clear else R.string.cancel))
                }
            },
            text = { TimePicker(state) },
        )
    }
}

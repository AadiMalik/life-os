package com.lifeos.app.feature.records

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifeos.app.AppContainer
import com.lifeos.app.R
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.theme.glass
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.LifeIcons
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.data.db.MedicalRecord
import com.lifeos.app.domain.MedicalRecords
import com.lifeos.app.domain.RecordKind
import com.lifeos.app.domain.RecordProblem
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** One family member's prescriptions, reports and X-rays, newest month first. */
@Composable
fun RecordsScreen(container: AppContainer, memberId: Long, onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val vm: RecordsViewModel = viewModel(key = "records-$memberId") { RecordsViewModel(container, memberId) }
    val member by vm.member.collectAsStateWithLifecycle()
    val records by vm.records.collectAsStateWithLifecycle()
    val picked by vm.picked.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val p = LocalProfession.current
    val locale = LocalConfiguration.current.locales[0]
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { vm.onPicked(context, it) }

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
                Text(stringResource(R.string.medical_record), color = LifeColors.Text, fontFamily = Sora, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                member?.let { Text(it.name, color = LifeColors.TextMuted, fontSize = 13.sp) }
            }
            Text(
                stringResource(R.string.add_record), color = LifeColors.OnAccent, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(p.accent)
                    .clickable { pick.launch(MedicalRecords.PICKER_TYPES) }.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        if (picked == null && problem != null) Text(problem!!.message(), color = LifeColors.Danger, fontSize = 13.sp)

        val list = records
        if (list != null && list.isEmpty()) {
            GlassCard {
                Text(stringResource(R.string.records_empty), color = LifeColors.TextMuted, fontSize = 14.sp)
            }
        }
        MedicalRecords.groupByMonth(list.orEmpty()) { LocalDate.parse(it.date) }.forEach { (month, items) ->
            SectionLabel(monthLabel(month, locale))
            GlassCard {
                items.forEachIndexed { i, r ->
                    RecordRow(r, locale) { onOpen(r.id) }
                    if (i < items.lastIndex) Spacer(Modifier.height(4.dp))
                }
            }
        }
        Text(stringResource(R.string.records_private), color = LifeColors.TextFaint, fontSize = 12.sp)
        Spacer(Modifier.height(24.dp))
    }

    picked?.let { file ->
        SaveRecordDialog(file.suggestedTitle, problem, busy, onCancel = vm::cancelPick) { title, kind, date -> vm.save(context, title, kind, date) }
    }
}

@Composable
private fun RecordRow(r: MedicalRecord, locale: Locale, onClick: () -> Unit) {
    val p = LocalProfession.current
    val kind = RecordKind.fromName(r.kind)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(p.accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(if (kind == RecordKind.XRay) LifeIcons.Scan else LifeIcons.Records, contentDescription = null, tint = p.accent, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(r.title, color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val type = if (MedicalRecords.isPdf(r.mimeType)) "PDF" else stringResource(R.string.photo)
            Text(
                "${kind.label()} · ${dayLabel(LocalDate.parse(r.date), locale)} · $type",
                color = LifeColors.TextMuted, fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun SaveRecordDialog(
    suggested: String,
    problem: RecordProblem?,
    busy: Boolean,
    onCancel: () -> Unit,
    onSave: (String, RecordKind, String) -> Unit,
) {
    var title by remember { mutableStateOf(suggested) }
    var kind by remember { mutableStateOf(RecordKind.Prescription) }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    val p = LocalProfession.current
    AlertDialog(
        onDismissRequest = { if (!busy) onCancel() },
        title = { Text(stringResource(R.string.save_record)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.field_title)) }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RecordKind.entries.forEach { k ->
                        val sel = k == kind
                        Text(
                            k.label(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            color = if (sel) LifeColors.OnAccent else LifeColors.Text,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (sel) p.accent else p.glass)
                                .border(1.dp, if (sel) p.accent else LifeColors.GlassBorder, RoundedCornerShape(50))
                                .clickable { kind = k }.padding(horizontal = 10.dp, vertical = 7.dp),
                        )
                    }
                }
                OutlinedTextField(date, { date = it }, label = { Text(stringResource(R.string.field_date)) }, singleLine = true)
                problem?.let { Text(it.message(), color = LifeColors.Danger, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = { onSave(title, kind, date) }) { Text(stringResource(if (busy) R.string.saving else R.string.save)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
internal fun RecordKind.label(): String = stringResource(
    when (this) {
        RecordKind.Prescription -> R.string.kind_prescription
        RecordKind.Report -> R.string.kind_report
        RecordKind.XRay -> R.string.kind_xray
        RecordKind.Other -> R.string.kind_other
    },
)

@Composable
internal fun RecordProblem.message(): String = stringResource(
    when (this) {
        RecordProblem.TitleMissing -> R.string.err_title
        RecordProblem.BadDate -> R.string.err_date
        RecordProblem.FutureDate -> R.string.err_future_date
        RecordProblem.Unsupported -> R.string.err_unsupported_file
        RecordProblem.TooLarge -> R.string.err_file_too_large
    },
)

internal fun dayLabel(d: LocalDate, locale: Locale): String = d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))

private fun monthLabel(m: YearMonth, locale: Locale): String = m.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))

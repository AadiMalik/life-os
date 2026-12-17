package com.lifeos.app.feature.scan

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.R
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.domain.MedDraft
import com.lifeos.app.domain.ReviewDraft
import com.lifeos.app.domain.ReviewProblem

/** The review form: every field the scan found, editable, plus who it is for and the checks. */
@Composable
fun ColumnScope.ReviewForm(
    step: ScanStep.Review,
    members: List<FamilyMember>,
    onEdit: (ReviewDraft) -> Unit,
    onSaveOne: (Int) -> Unit,
    onPickMember: (Long) -> Unit,
    modifier: Modifier,
) {
    val p = LocalProfession.current
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.clip(shape).background(Color(0xB8080C14)).border(1.dp, LifeColors.GlassBorder, shape)
            .verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val d = step.draft
        val health = d is ReviewDraft.Prescription || d is ReviewDraft.Report
        if (health) {
            Text(stringResource(R.string.scan_for_whom).uppercase(), color = Color(0xFFA3B0C2), fontSize = 10.sp, letterSpacing = 0.6.sp)
            if (members.isEmpty()) Text(stringResource(R.string.scan_add_member_first), color = Color(0xFFFDE68A), fontSize = 13.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                members.forEach { m ->
                    val on = m.id == step.memberId
                    Text(
                        m.name, color = if (on) Color(0xFF071018) else LifeColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(CircleShape).background(if (on) p.accent else Color(0x0FFFFFFF))
                            .border(1.dp, if (on) p.accent else LifeColors.GlassBorder, CircleShape).clickable { onPickMember(m.id) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
        when (d) {
            is ReviewDraft.Bill -> {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.lifeos.app.domain.BillKind.entries.forEach { k ->
                        val on = k == d.kind
                        Text(
                            stringResource(com.lifeos.app.feature.things.billLabel(k)), color = if (on) Color(0xFF071018) else LifeColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(CircleShape).background(if (on) p.accent else Color(0x0FFFFFFF))
                                .border(1.dp, if (on) p.accent else LifeColors.GlassBorder, CircleShape).clickable { onEdit(d.copy(kind = k)) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
                Field(R.string.bill_name_hint, d.company, error = ReviewProblem.TitleMissing in step.problems) { onEdit(d.copy(company = it)) }
                Field(R.string.sf_reference, d.reference) { onEdit(d.copy(reference = it)) }
                Field(R.string.sf_amount, d.amount, error = ReviewProblem.AmountBad in step.problems) { onEdit(d.copy(amount = it)) }
                com.lifeos.app.core.ui.DateField(d.dueDate, { onEdit(d.copy(dueDate = it)) }, stringResource(R.string.sf_due_date), isError = ReviewProblem.DateBad in step.problems)
                Field(R.string.sf_after_due, d.afterDue) { onEdit(d.copy(afterDue = it)) }
                Tick(stringResource(R.string.repeat_monthly), d.repeat) { onEdit(d.copy(repeat = it)) }
            }
            is ReviewDraft.Prescription -> {
                Field(R.string.sf_doctor, d.doctor) { onEdit(d.copy(doctor = it)) }
                if (d.medicines.size > 1) Text(stringResource(R.string.scan_meds_found, d.medicines.size), color = LifeColors.TextMuted, fontSize = 12.sp)
                d.medicines.forEachIndexed { i, m ->
                    MedicineBox(m, i, canSave = step.memberId != null && com.lifeos.app.domain.ScanReview.canSaveOne(m), onSave = { onSaveOne(i) }) { changed ->
                        onEdit(d.copy(medicines = d.medicines.toMutableList().also { it[i] = changed }, checked = false))
                    }
                }
                Text(
                    stringResource(R.string.scan_add_medicine), color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onEdit(d.copy(medicines = d.medicines + MedDraft("", "", "", ""), checked = false)) }.padding(vertical = 4.dp),
                )
                Tick(stringResource(R.string.scan_keep_photo), d.keepPhoto) { onEdit(d.copy(keepPhoto = it)) }
                Tick(stringResource(R.string.scan_checked_doses), d.checked, strong = true) { onEdit(d.copy(checked = it)) }
            }
            is ReviewDraft.Note -> {
                Text(stringResource(R.string.scan_save_to).uppercase(), color = Color(0xFFA3B0C2), fontSize = 10.sp, letterSpacing = 0.6.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.lifeos.app.domain.NoteTarget.entries.forEach { t ->
                        val on = t == d.target
                        Text(
                            stringResource(when (t) { com.lifeos.app.domain.NoteTarget.List -> R.string.scan_to_list; com.lifeos.app.domain.NoteTarget.Tasks -> R.string.scan_to_tasks; com.lifeos.app.domain.NoteTarget.Note -> R.string.scan_to_note }),
                            color = if (on) Color(0xFF071018) else LifeColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(CircleShape).background(if (on) p.accent else Color(0x0FFFFFFF))
                                .border(1.dp, if (on) p.accent else LifeColors.GlassBorder, CircleShape).clickable { onEdit(d.copy(target = t)) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
                Field(R.string.scan_list_title, d.title) { onEdit(d.copy(title = it)) }
                OutlinedTextField(
                    d.text, { onEdit(d.copy(text = it)) }, label = { Text(stringResource(if (d.target == com.lifeos.app.domain.NoteTarget.Note) R.string.scan_note_text else R.string.scan_one_per_line)) },
                    isError = ReviewProblem.TitleMissing in step.problems, minLines = 4, modifier = Modifier.fillMaxWidth(),
                )
            }
            is ReviewDraft.Report -> {
                Field(R.string.sf_test, d.title, error = ReviewProblem.TitleMissing in step.problems) { onEdit(d.copy(title = it)) }
                com.lifeos.app.core.ui.DateField(d.date, { onEdit(d.copy(date = it)) }, stringResource(R.string.sf_date), isError = ReviewProblem.DateBad in step.problems)
            }
            is ReviewDraft.Document -> {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.lifeos.app.domain.DocKind.entries.forEach { k ->
                        val on = k == d.kind
                        Text(
                            stringResource(com.lifeos.app.feature.things.docLabel(k)), color = if (on) Color(0xFF071018) else LifeColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(CircleShape).background(if (on) p.accent else Color(0x0FFFFFFF))
                                .border(1.dp, if (on) p.accent else LifeColors.GlassBorder, CircleShape).clickable { onEdit(d.copy(kind = k)) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
                Field(R.string.doc_title_hint, d.title, error = ReviewProblem.TitleMissing in step.problems) { onEdit(d.copy(title = it)) }
                Field(R.string.sf_number, d.number) { onEdit(d.copy(number = it)) }
                Field(R.string.sf_name, d.name) { onEdit(d.copy(name = it)) }
                com.lifeos.app.core.ui.DateField(d.issued, { onEdit(d.copy(issued = it)) }, stringResource(R.string.doc_issued), isError = ReviewProblem.DateBad in step.problems)
                com.lifeos.app.core.ui.DateField(d.expiry, { onEdit(d.copy(expiry = it)) }, stringResource(R.string.sf_expiry), isError = ReviewProblem.DateBad in step.problems)
            }
        }
    }
    Text(
        stringResource(
            when (step.draft) {
                is ReviewDraft.Document -> R.string.scan_doc_note
                is ReviewDraft.Bill -> R.string.scan_bill_note
                is ReviewDraft.Note -> R.string.scan_note_check
                else -> R.string.scan_check_warning
            },
        ),
        color = Color(0xFFFDE68A), fontSize = 12.sp, lineHeight = 17.sp,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0x1FFBBF24))
            .border(1.dp, Color(0x4DFBBF24), RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

@Composable
private fun Field(label: Int, value: String, error: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, label = { Text(stringResource(label)) }, singleLine = true, isError = error,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun MedicineBox(m: MedDraft, index: Int, canSave: Boolean, onSave: () -> Unit, onChange: (MedDraft) -> Unit) {
    val p = LocalProfession.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).border(1.dp, if (m.saved) LifeColors.Success else LifeColors.GlassBorder, shape).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (m.saved) {
            // Saved on its own: shown, no longer editable here (edit it in Health).
            Text(stringResource(R.string.scan_med_saved, listOf(m.name, m.dose).filter { it.isNotBlank() }.joinToString(" "), m.times), color = LifeColors.Success, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            return@Column
        }
        Tick(stringResource(R.string.scan_medicine_n, index + 1), m.include) { onChange(m.copy(include = it)) }
        if (m.include) {
            Field(R.string.field_name, m.name) { onChange(m.copy(name = it)) }
            Field(R.string.field_dose, m.dose) { onChange(m.copy(dose = it)) }
            Field(R.string.field_times, m.times) { onChange(m.copy(times = it)) }
            Field(R.string.field_how, m.instructions) { onChange(m.copy(instructions = it)) }
            Text(
                stringResource(R.string.scan_save_this), color = if (canSave) p.accent else LifeColors.TextFaint, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = canSave, onClick = onSave).padding(vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun Tick(label: String, checked: Boolean, strong: Boolean = false, onChange: (Boolean) -> Unit) {
    val p = LocalProfession.current
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onChange, colors = CheckboxDefaults.colors(checkedColor = p.accent, checkmarkColor = Color(0xFF071018), uncheckedColor = LifeColors.TextMuted))
        Text(label, color = LifeColors.Text, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal)
    }
}

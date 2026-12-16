package com.lifeos.app.feature.health

import com.lifeos.app.core.theme.TimeText

import com.lifeos.app.R

import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifeos.app.AppContainer
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.glass
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.domain.MedicineSchedule

@Composable
fun HealthScreen(container: AppContainer) {
    val vm: HealthViewModel = viewModel { HealthViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    var showAddMed by remember { mutableStateOf(false) }
    var showAddMember by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.tab_health), color = LifeColors.Text, fontFamily = Sora, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                stringResource(R.string.sos), color = Color(0xFFFCA5A5), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(LifeColors.Danger.copy(alpha = 0.16f))
                    .border(1.dp, LifeColors.Danger.copy(alpha = 0.6f), RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }

        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.members.forEach { m ->
                val sel = m.id == state.selected?.id
                Chip(m.name, sel) { vm.select(m.id) }
            }
            Chip(stringResource(R.string.add_chip), false) { showAddMember = true }
        }

        GlassCard(strong = true, radius = 24.dp) {
            Text(
                state.selected?.name?.let { stringResource(R.string.meds_title, it, state.takenCount, state.doses.size) }
                    ?: stringResource(R.string.meds_title_mine, state.takenCount, state.doses.size),
                color = LifeColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
            )
            Spacer(Modifier.height(6.dp))
            if (state.doses.isEmpty()) {
                Text(stringResource(R.string.no_meds), color = LifeColors.TextMuted, fontSize = 13.sp)
            }
            state.doses.forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(MedicineSchedule.format(row.time), style = TimeText, color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(66.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${row.medicine.name} ${row.medicine.dose}", color = LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        if (row.medicine.instructions.isNotBlank()) Text(row.medicine.instructions, color = LifeColors.TextMuted, fontSize = 12.sp)
                    }
                    Box(
                        Modifier.size(44.dp).clip(CircleShape)
                            .background(if (row.taken) p.accent else Color.Transparent)
                            .border(2.dp, if (row.taken) p.accent else LifeColors.GlassBorder, CircleShape)
                            .clickable { vm.toggle(row) },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.mark_as_taken), tint = if (row.taken) LifeColors.OnAccent else LifeColors.TextFaint) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.add_medicine_link), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.clickable { showAddMed = true }.padding(vertical = 8.dp))
        }

        GlassCard {
            SectionLabel(stringResource(R.string.medical_record))
            Text(stringResource(R.string.medical_record_body), color = LifeColors.TextMuted, fontSize = 13.sp)
        }
        Spacer(Modifier.height(110.dp))
    }

    if (showAddMed) AddMedicineDialog(onDismiss = { showAddMed = false }) { n, d, i, t, s ->
        vm.addMedicine(n, d, i, t, s); showAddMed = false
    }
    if (showAddMember) AddMemberDialog(onDismiss = { showAddMember = false }) { n, r ->
        vm.addMember(n, r); showAddMember = false
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalProfession.current
    val shape = RoundedCornerShape(50)
    Text(
        label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        color = if (selected) LifeColors.OnAccent else LifeColors.Text,
        modifier = Modifier.clip(shape).background(if (selected) p.accent else p.glass)
            .border(1.dp, if (selected) p.accent else LifeColors.GlassBorder, shape)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

@Composable
private fun AddMedicineDialog(onDismiss: () -> Unit, onSave: (String, String, String, String, Int?) -> Unit) {
    var name by remember { mutableStateOf("") }
    var dose by remember { mutableStateOf("") }
    var how by remember { mutableStateOf("") }
    var times by remember { mutableStateOf("08:00, 20:00") }
    var stock by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_medicine)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.field_name)) }, singleLine = true)
                OutlinedTextField(dose, { dose = it }, label = { Text(stringResource(R.string.field_dose)) }, singleLine = true)
                OutlinedTextField(how, { how = it }, label = { Text(stringResource(R.string.field_how)) })
                OutlinedTextField(times, { times = it }, label = { Text(stringResource(R.string.field_times)) }, singleLine = true)
                OutlinedTextField(stock, { stock = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.field_stock)) }, singleLine = true)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, dose, how, times, stock.toIntOrNull()) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun AddMemberDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var relation by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_member)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.field_name)) }, singleLine = true)
                OutlinedTextField(relation, { relation = it }, label = { Text(stringResource(R.string.field_relation)) }, singleLine = true)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, relation) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

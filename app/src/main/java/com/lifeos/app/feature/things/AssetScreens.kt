package com.lifeos.app.feature.things

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.domain.AssetKind
import com.lifeos.app.domain.MedicalRecords
import com.lifeos.app.domain.Rupees
import com.lifeos.app.domain.ScanDates
import com.lifeos.app.domain.Things
import com.lifeos.app.domain.WarrantyState
import java.time.LocalDate

@Composable
internal fun Header(title: String, onBack: () -> Unit, action: String? = null, actionColor: Color = LifeColors.Text, onAction: () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), tint = LifeColors.Text,
            modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onBack).padding(10.dp),
        )
        Text(title, color = LifeColors.Text, fontFamily = Sora, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 6.dp))
        if (action != null) Text(action, color = actionColor, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onAction).padding(10.dp))
    }
}

/** One asset: details, warranty, and its photos and documents. */
@Composable
fun AssetScreen(container: AppContainer, assetId: Long, onBack: () -> Unit, onEdit: () -> Unit, onOpenFile: (Long) -> Unit) {
    val vm: AssetViewModel = viewModel(key = "asset-$assetId") { AssetViewModel(container, assetId) }
    val asset by vm.asset.collectAsStateWithLifecycle()
    val files by vm.files.list.collectAsStateWithLifecycle()
    val problem by vm.files.problem.collectAsStateWithLifecycle()
    val busy by vm.files.busy.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val p = LocalProfession.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { vm.files.attach(context, it) }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Header(asset?.title ?: "", onBack, stringResource(R.string.edit), p.accent, onEdit)
        val a = asset ?: return@Column
        val kind = AssetKind.fromName(a.kind)
        GlassCard(strong = true) {
            SectionLabel(stringResource(kind.label()))
            val warranty = Things.warranty(a.warrantyDate(), LocalDate.now())
            listOf(
                R.string.asset_detail to a.detail.ifBlank { null },
                R.string.asset_value to a.value?.let(Rupees::short),
                R.string.asset_bought to a.purchaseDate?.let { ScanDates.format(LocalDate.parse(it)) },
                R.string.asset_warranty to a.warrantyDate()?.let { d ->
                    ScanDates.format(d) + when (warranty?.state) {
                        WarrantyState.Ended -> " · " + stringResource(R.string.warranty_ended)
                        WarrantyState.EndingSoon -> " · " + stringResource(R.string.days_left, warranty.daysLeft)
                        else -> ""
                    }
                },
                R.string.asset_note to a.note.ifBlank { null },
            ).filter { it.second != null }.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(stringResource(label), color = LifeColors.TextMuted, fontSize = 13.sp, modifier = Modifier.weight(0.4f))
                    Text(value!!, color = LifeColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.6f))
                }
            }
        }
        GlassCard {
            SectionLabel(stringResource(R.string.photos_documents))
            if (files.isEmpty()) Text(stringResource(R.string.asset_files_empty), color = LifeColors.TextMuted, fontSize = 13.sp, lineHeight = 18.sp)
            files.forEach { f ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpenFile(f.id) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (MedicalRecords.isPdf(f.mimeType)) "PDF" else "IMG", color = p.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 10.dp))
                    Text(f.title, color = LifeColors.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.add_photo_document), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = !busy) { pick.launch(MedicalRecords.PICKER_TYPES) }.padding(vertical = 8.dp),
                )
                if (busy) CircularProgressIndicator(color = p.accent, strokeWidth = 2.dp, modifier = Modifier.padding(start = 10.dp).height(16.dp))
            }
            problem?.let { Text(stringResource(it), color = LifeColors.Danger, fontSize = 13.sp) }
        }
        Text(
            stringResource(R.string.delete_asset), color = LifeColors.Danger, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { confirmDelete = true }.padding(vertical = 8.dp),
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_asset_q)) },
            text = { Text(stringResource(R.string.delete_asset_body)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete(onBack) }) { Text(stringResource(R.string.delete), color = LifeColors.Danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Add or edit an asset. Values may be typed as "52 lac" or "2.4 crore"; dates in any common form. */
@Composable
fun AssetEditScreen(container: AppContainer, assetId: Long, onBack: () -> Unit, onSaved: (Long) -> Unit) {
    val vm: AssetEditViewModel = viewModel(key = "asset-edit-$assetId") { AssetEditViewModel(container, assetId) }
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    var kind by rememberSaveable { mutableStateOf(AssetKind.Car) }
    var title by rememberSaveable { mutableStateOf("") }
    var detail by rememberSaveable { mutableStateOf("") }
    var value by rememberSaveable { mutableStateOf("") }
    var bought by rememberSaveable { mutableStateOf("") }
    var warranty by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(loaded) {
        loaded?.let { a ->
            kind = AssetKind.fromName(a.kind); title = a.title; detail = a.detail; value = a.value?.toString().orEmpty()
            bought = a.purchaseDate?.let { ScanDates.format(LocalDate.parse(it)) }.orEmpty()
            warranty = a.warrantyUntil?.let { ScanDates.format(LocalDate.parse(it)) }.orEmpty(); note = a.note
        }
    }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Header(stringResource(if (assetId == 0L) R.string.add_asset_title else R.string.edit_asset), onBack)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssetKind.entries.forEach { k ->
                val on = k == kind
                Text(
                    stringResource(k.label()), color = if (on) Color(0xFF071018) else LifeColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape).background(if (on) p.accent else Color(0x0FFFFFFF)).border(1.dp, if (on) p.accent else LifeColors.GlassBorder, CircleShape)
                        .clickable { kind = k }.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
        val err = problem
        OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.asset_name_hint)) }, singleLine = true, isError = err == Things.AssetProblem.TitleMissing, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(detail, { detail = it }, label = { Text(stringResource(R.string.asset_detail_hint)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value, { value = it }, label = { Text(stringResource(R.string.asset_value_hint)) }, singleLine = true, isError = err == Things.AssetProblem.BadValue, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(bought, { bought = it }, label = { Text(stringResource(R.string.asset_bought_hint)) }, singleLine = true, isError = err == Things.AssetProblem.BadDate, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(warranty, { warranty = it }, label = { Text(stringResource(R.string.asset_warranty_hint)) }, singleLine = true, isError = err == Things.AssetProblem.BadDate, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.asset_note)) }, modifier = Modifier.fillMaxWidth())
        err?.let {
            Text(
                stringResource(when (it) { Things.AssetProblem.TitleMissing -> R.string.err_name; Things.AssetProblem.BadValue -> R.string.err_value; Things.AssetProblem.BadDate -> R.string.err_date }),
                color = LifeColors.Danger, fontSize = 13.sp,
            )
        }
        Box(
            Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(p.accent, p.accent2)))
                .clickable { vm.save(kind, title, detail, value, bought, warranty, note, onSaved) },
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(R.string.save), color = Color(0xFF071018), fontSize = 15.sp, fontWeight = FontWeight.Bold) }
    }
}

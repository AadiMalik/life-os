package com.lifeos.app.feature.things

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.lifeos.app.domain.Rupees
import com.lifeos.app.domain.Things
import com.lifeos.app.domain.WarrantyState
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** My things: total worth, then Assets / Bills / Documents, as in the design. */
@Composable
fun ThingsScreen(
    container: AppContainer, onScan: () -> Unit = {}, onOpenAsset: (Long) -> Unit = {}, onAddAsset: () -> Unit = {},
    onOpenBill: (Long) -> Unit = {}, onAddBill: () -> Unit = {},
    onOpenDoc: (Long) -> Unit = {}, onAddDoc: () -> Unit = {}, onOpenMoney: () -> Unit = {}, onOpenWorth: () -> Unit = {}, initialTab: ThingsTab? = null,
    onOpenNote: (Long, com.lifeos.app.domain.NoteKind) -> Unit = { _, _ -> },
) {
    val vm: ThingsViewModel = viewModel { ThingsViewModel(container) }
    androidx.compose.runtime.LaunchedEffect(initialTab) { initialTab?.let { vm.tab.value = it } }
    val tab by vm.tab.collectAsStateWithLifecycle()
    val assets by vm.assets.collectAsStateWithLifecycle()
    val p = LocalProfession.current

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.my_things), color = LifeColors.Text, fontFamily = Sora, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                stringResource(R.string.scan_to_add), color = Color(0xFF071018), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(p.accent, p.accent2)))
                    .clickable(onClick = onScan).padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        val due by vm.dueCounts.collectAsStateWithLifecycle()
        WorthCard(assets.orEmpty(), due, onOpenWorth)
        MoneyCard(container, onOpenMoney)
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val labels = ThingsTab.entries.map { stringResource(it.label()) }
        // Every tab gets the same size, small enough for the longest label on one line.
        val size = com.lifeos.app.core.ui.fittingFontSize(labels, (maxWidth - 8.dp - 12.dp) / labels.size - 8.dp, androidx.compose.ui.text.TextStyle(fontWeight = FontWeight.SemiBold), 13.sp)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0x0FFFFFFF)).border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(16.dp)).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ThingsTab.entries.forEach { t ->
                val on = t == tab
                Box(
                    Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.accent else Color.Transparent).clickable { vm.tab.value = t },
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(t.label()), color = if (on) Color(0xFF071018) else Color(0xFFC3CCD8), fontSize = size, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) }
            }
        }
        }
        when (tab) {
            ThingsTab.Assets -> {
                val list = assets
                if (list != null && list.isEmpty()) GlassCard { Text(stringResource(R.string.assets_empty), color = LifeColors.TextMuted, fontSize = 13.sp, lineHeight = 18.sp) }
                list.orEmpty().forEach { row -> AssetRowView(row) { onOpenAsset(row.asset.id) } }
                Text(
                    stringResource(R.string.add_asset), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onAddAsset).padding(vertical = 8.dp),
                )
            }
            ThingsTab.Bills -> BillsTab(container, onOpenBill, onAddBill)
            ThingsTab.Documents -> DocumentsTab(container, onOpenDoc, onAddDoc)
            ThingsTab.Notes -> NotesTab(container, onOpenNote)
        }
    }
}

private fun ThingsTab.label() = when (this) {
    ThingsTab.Assets -> R.string.assets
    ThingsTab.Bills -> R.string.bills
    ThingsTab.Documents -> R.string.documents
    ThingsTab.Notes -> R.string.notes
}

/** Total worth with a ring showing the two biggest kinds' shares (accent and second accent). */
@Composable
private fun WorthCard(rows: List<AssetRow>, due: Pair<Int, Int>, onOpen: () -> Unit) {
    val p = LocalProfession.current
    val (total, kinds) = Things.worth(rows.map { AssetKind.fromName(it.asset.kind) to it.asset.value })
    GlassCard(strong = true, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.total_worth), color = LifeColors.TextMuted, fontSize = 12.sp)
                Text(Rupees.short(total), color = LifeColors.Text, fontFamily = Sora, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text(
                    listOfNotNull(
                        stringResource(R.string.assets_count, rows.size),
                        if (due.first > 0) stringResource(R.string.bills_due_count, due.first) else null,
                        if (due.second > 0) stringResource(R.string.docs_expiring_count, due.second) else null,
                    ).joinToString(" · "),
                    color = LifeColors.TextMuted, fontSize = 12.sp,
                )
                kinds.take(2).forEachIndexed { i, (kind, v) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (i == 0) p.accent else p.accent2))
                        Text("${stringResource(kind.label())} · ${v * 100 / total}%", color = LifeColors.TextMuted, fontSize = 12.sp)
                    }
                }
            }
            Canvas(Modifier.size(74.dp)) {
                val stroke = 9.dp.toPx()
                val inset = stroke / 2
                val arc = Size(size.width - stroke, size.height - stroke)
                drawArc(Color(0x1AFFFFFF), 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
                var start = -90f
                kinds.take(2).forEachIndexed { i, (_, v) ->
                    val sweep = 360f * v / total.coerceAtLeast(1)
                    // A 2° gap keeps the two segments apart.
                    drawArc(if (i == 0) p.accent else p.accent2, start, (sweep - 2f).coerceAtLeast(0.5f), false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Butt))
                    start += sweep
                }
            }
        }
    }
}

@Composable
private fun AssetRowView(row: AssetRow, onClick: () -> Unit) {
    val a = row.asset
    val kind = AssetKind.fromName(a.kind)
    val (bg, fg) = tagColors(kind)
    val today = LocalDate.now()
    val warranty = Things.warranty(a.warrantyDate(), today)
    val sub = listOfNotNull(
        a.detail.ifBlank { null },
        warranty?.let {
            val d = a.warrantyDate()!!.format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH))
            when (it.state) {
                WarrantyState.Ended -> stringResource(R.string.warranty_ended)
                else -> stringResource(R.string.warranty_till, d)
            }
        },
        if (row.files > 0) stringResource(R.string.files_count, row.files) else null,
    ).joinToString(" · ")
    GlassCard(onClick = onClick, radius = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(52.dp).height(40.dp).clip(RoundedCornerShape(12.dp)).background(bg), contentAlignment = Alignment.Center) {
                Text(kind.tag, color = fg, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.title, color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (sub.isNotEmpty()) Text(sub, color = if (warranty?.state == WarrantyState.EndingSoon) Color(0xFFFCD34D) else LifeColors.TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(a.value?.let(Rupees::short) ?: "", color = LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Tag colours from the design: a tinted fill with a lighter text of the same hue. */
fun tagColors(kind: AssetKind): Pair<Color, Color> = when (kind) {
    AssetKind.Car, AssetKind.Motorbike -> Color(0x2E38BDF8) to Color(0xFF7DD3FC)
    AssetKind.House, AssetKind.Plot -> Color(0x2E4ADE80) to Color(0xFF86EFAC)
    AssetKind.Gold -> Color(0x2EFBBF24) to Color(0xFFFCD34D)
    AssetKind.Electronics, AssetKind.Appliance -> Color(0x2EA78BFA) to Color(0xFFC4B5FD)
    AssetKind.Furniture, AssetKind.Other -> Color(0x2E94A3B8) to Color(0xFFCBD5E1)
}

fun AssetKind.label() = when (this) {
    AssetKind.Car -> R.string.kind_car
    AssetKind.Motorbike -> R.string.kind_bike
    AssetKind.House -> R.string.kind_house
    AssetKind.Plot -> R.string.kind_plot
    AssetKind.Gold -> R.string.kind_gold
    AssetKind.Electronics -> R.string.kind_electronics
    AssetKind.Appliance -> R.string.kind_appliance
    AssetKind.Furniture -> R.string.kind_furniture
    AssetKind.Other -> R.string.kind_other
}

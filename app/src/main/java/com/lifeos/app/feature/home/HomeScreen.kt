package com.lifeos.app.feature.home

import com.lifeos.app.core.theme.TimeText

import androidx.compose.ui.platform.LocalConfiguration

import com.lifeos.app.R

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

import com.lifeos.app.domain.TodayPlan
import com.lifeos.app.domain.PlanStatus
import com.lifeos.app.domain.PlanItem
import com.lifeos.app.domain.MedicineSchedule
import com.lifeos.app.core.theme.glass
import com.lifeos.app.core.theme.LocalProfession
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.platform.LocalDensity
import com.lifeos.app.core.ui.LifeIcons
import androidx.compose.material3.Icon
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.GlowOrb
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.core.ui.Tab
import com.lifeos.app.data.prefs.UserProfile
import com.lifeos.app.navigation.Routes
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable
fun HomeScreen(
    profile: UserProfile,
    onNavigate: (String) -> Unit,
    accountName: String? = null,
    today: TodayState = TodayState(),
    onToggle: (PlanItem) -> Unit = {},
    /** "Next prayer: Asr · 3:25 PM" when the user turned it on in Prayer times. */
    prayerLine: String? = null,
) {
    val p = profile.profession
    val greeting = when (LocalTime.now().hour) {
        in 5..11 -> stringResource(R.string.good_morning)
        in 12..16 -> stringResource(R.string.good_afternoon)
        else -> stringResource(R.string.good_evening)
    }
    val locale = LocalConfiguration.current.locales[0]
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(20.dp)).clickable { onNavigate(Routes.Settings) },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(50.dp).clip(CircleShape).background(Brush.linearGradient(listOf(p.accent, p.accent2))).padding(2.dp)
                    .clip(CircleShape).background(p.base),
                contentAlignment = Alignment.Center,
            ) { Text(profile.name.take(1).uppercase(), color = LifeColors.Text, fontWeight = FontWeight.Bold, fontFamily = Sora, fontSize = 18.sp) }
            Column(Modifier.weight(1f)) {
                Text(greeting, color = LifeColors.TextMuted, fontSize = 12.sp)
                Text(profile.name, color = LifeColors.Text, fontWeight = FontWeight.Bold, fontFamily = Sora, fontSize = 20.sp)
                Text(stringResource(p.label).uppercase(locale), color = p.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                if (accountName != null) {
                    Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(LifeColors.Success))
                        Text(stringResource(R.string.signed_in_as, accountName), color = LifeColors.TextMuted, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }

        if (profile.elderMode) {
            // Simplified Home: the one red button anyone can find, first on screen.
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(LifeColors.Danger).clickable { onNavigate(Routes.EmergencySelf) }.padding(vertical = 18.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.sos), color = Color(0xFF1A0505), fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        }

        GlassCard(onClick = { onNavigate(Routes.Assistant) }, radius = 24.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                GlowOrb(p, 54.dp)
                Column {
                    Text(stringResource(R.string.ask_life_ai), color = LifeColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(stringResource(R.string.ask_life_ai_hint), color = LifeColors.TextMuted, fontSize = 12.sp)
                }
            }
        }

        prayerLine?.let { line ->
            GlassCard(onClick = { onNavigate(Routes.Prayer) }, radius = 18.dp) {
                Text("☾  $line", color = LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        val borderShape = RoundedCornerShape(26.dp)
        Column(
            Modifier.fillMaxWidth().clip(borderShape).background(LifeColors.GlassStrong)
                .border(1.dp, Brush.linearGradient(listOf(p.accent, p.accent2.copy(alpha = 0.2f))), borderShape)
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionLabel(stringResource(if (today.next != null) R.string.next_up else p.homeCardTitle))
            Text(
                LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, d MMM", locale)),
                color = p.accent, fontFamily = Sora, fontSize = 30.sp, fontWeight = FontWeight.Bold,
            )
            val next = today.next
            when {
                next != null -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.next_badge), color = LifeColors.OnAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(p.accent).padding(horizontal = 7.dp, vertical = 3.dp))
                        Text(MedicineSchedule.format(next.time), style = TimeText, color = LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(next.title, color = LifeColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(detailOf(next), color = LifeColors.TextMuted, fontSize = 13.sp)
                    // Elder mode: one big button instead of finding the small tick in the list.
                    if (profile.elderMode && next.kind == PlanItem.Kind.Dose) {
                        Box(
                            Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(18.dp)).background(p.accent).clickable { onToggle(next) }.padding(vertical = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text(stringResource(R.string.elder_took_it), color = LifeColors.OnAccent, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                today.items.isNotEmpty() -> Text(
                    stringResource(R.string.all_done), color = LifeColors.Success, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                )
                else -> Text(stringResource(R.string.plan_empty), color = LifeColors.TextMuted, fontSize = 13.sp)
            }
            // The profession's own tool, one tap away (homemaker also gets the budget).
            androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolButton(stringResource(p.homeCardAction), p) { onNavigate(professionTool(p)) }
                if (p == com.lifeos.app.core.theme.Profession.Homemaker) ToolButton(stringResource(R.string.home_budget), p) { onNavigate(Routes.Money) }
                if (p == com.lifeos.app.core.theme.Profession.Doctor) ToolButton(stringResource(R.string.consult_title), p) { onNavigate(Routes.Consult) }
                // Everyone can use every tool (tasks, meetings, attendance, grocery…), whatever the profession.
                ToolButton(stringResource(R.string.hub_all), p) { onNavigate(Routes.Tools) }
            }
        }

        if (today.items.isNotEmpty()) {
            val done = today.items.count { it.done }
            SectionLabel(stringResource(R.string.today_progress, done, today.items.size))
            GlassCard(radius = 22.dp) {
                today.items.forEachIndexed { i, item ->
                    TimelineRow(item, TodayPlan.status(item, today.items, today.now), last = i == today.items.lastIndex, onToggle = { onToggle(item) })
                }
            }
        }

        SectionLabel(stringResource(R.string.quick_actions))
        val actions = if (profile.elderMode) listOf(
            Triple(R.string.elder_call_family, LifeIcons.Family, Tab.Chat.route),
            Triple(R.string.elder_medicines, LifeIcons.Heart, Tab.Health.route),
            Triple(R.string.qa_scan, LifeIcons.Scan, Routes.Scan),
            Triple(R.string.calendar, LifeIcons.Calendar, Routes.Calendar),
        ) else listOf(
            Triple(R.string.qa_scan, LifeIcons.Scan, Routes.Scan),
            Triple(R.string.tab_health, LifeIcons.Heart, Tab.Health.route),
            Triple(R.string.calendar, LifeIcons.Calendar, Routes.Calendar),
            Triple(R.string.qa_family, LifeIcons.Family, Tab.Chat.route),
        )
        // Big text (elder mode or the phone's own setting) gets a 2 x 2 grid so labels never break.
        val perRow = if (LocalDensity.current.fontScale > 1.15f) 2 else 4
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            val labels = actions.map { stringResource(it.first) }
            // One size for every tile, so no label looks smaller than the others (inner width: tile minus padding).
            val size = com.lifeos.app.core.ui.fittingFontSize(labels, (maxWidth - 10.dp * (perRow - 1)) / perRow - 28.dp, androidx.compose.ui.text.TextStyle(fontWeight = FontWeight.SemiBold), 13.sp)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                actions.chunked(perRow).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (label, icon, route) ->
                            GlassCard(Modifier.weight(1f), radius = 20.dp, onClick = { onNavigate(route) }) {
                                Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.height(8.dp))
                                Text(stringResource(label), color = LifeColors.Text, fontSize = size, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(LifeColors.Success))
            Text(stringResource(R.string.saved_on_phone), color = LifeColors.TextMuted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(110.dp))
    }
}

/** "Medicine · Ammi · Missed": what it is, whose it is (when the family's items are mixed), and its state. */
@Composable
private fun detailOf(item: PlanItem, status: PlanStatus? = null): String = buildList {
    add(stringResource(when (item.kind) { PlanItem.Kind.Appointment -> R.string.plan_appointment; PlanItem.Kind.Bill -> R.string.plan_bill; else -> R.string.plan_medicine }))
    if (item.place.isNotBlank()) add(item.place)
    if (item.kind == PlanItem.Kind.Bill && !item.done) add(if (item.overdueDays > 0) pluralStringResource(R.plurals.bill_overdue_days, item.overdueDays.toInt(), item.overdueDays.toInt()) else stringResource(R.string.bill_due_today))
    item.who?.let { add(it.name ?: stringResource(R.string.plan_you)) }
    when (status) {
        PlanStatus.Missed -> add(stringResource(R.string.plan_missed))
        PlanStatus.Done -> add(stringResource(if (item.kind == PlanItem.Kind.Bill) R.string.paid else R.string.plan_taken))
        else -> {}
    }
}.joinToString(" · ")

@Composable
private fun TimelineRow(item: PlanItem, status: PlanStatus, last: Boolean, onToggle: () -> Unit) {
    val p = LocalProfession.current
    val dot = when (status) {
        PlanStatus.Done -> LifeColors.Success
        PlanStatus.Missed -> LifeColors.Danger
        PlanStatus.Next -> p.accent
        PlanStatus.Later, PlanStatus.Past -> LifeColors.TextFaint
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            MedicineSchedule.format(item.time), style = TimeText, color = if (status == PlanStatus.Next) p.accent else LifeColors.TextMuted,
            fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(62.dp).padding(top = 2.dp),
        )
        Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 5.dp).size(10.dp).clip(CircleShape).background(dot))
            if (!last) Box(Modifier.width(2.dp).weight(1f).background(LifeColors.GlassBorder))
        }
        Column(Modifier.weight(1f).padding(bottom = if (last) 0.dp else 14.dp)) {
            Text(
                item.title, color = if (item.done) LifeColors.TextMuted else LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                textDecoration = if (item.done) TextDecoration.LineThrough else null,
            )
            val detail = detailOf(item, status)
            Text(detail, color = if (status == PlanStatus.Missed) LifeColors.Danger else LifeColors.TextMuted, fontSize = 12.sp)
        }
        if (item.kind == PlanItem.Kind.Dose || item.kind == PlanItem.Kind.Bill) {
            val toggleLabel = if (item.kind == PlanItem.Kind.Bill) stringResource(R.string.mark_paid) else stringResource(if (item.done) R.string.mark_not_taken else R.string.mark_taken, item.title)
            Box(
                Modifier.size(30.dp).clip(CircleShape)
                    .background(if (item.done) LifeColors.Success.copy(alpha = 0.2f) else p.glass)
                    .border(1.dp, if (item.done) LifeColors.Success else LifeColors.GlassBorder, CircleShape)
                    .clickable(enabled = !(item.kind == PlanItem.Kind.Bill && item.done), onClick = onToggle)
                    .semantics { contentDescription = toggleLabel },
                contentAlignment = Alignment.Center,
            ) {
                if (item.done) Text("✓", color = LifeColors.Success, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Where a profession's Home button goes. Grocery lists and "Other" use Notes. */
fun professionTool(p: com.lifeos.app.core.theme.Profession): String = when (p) {
    com.lifeos.app.core.theme.Profession.Doctor -> Routes.tool(com.lifeos.app.domain.ToolKind.Patients)
    com.lifeos.app.core.theme.Profession.Engineer -> Routes.tool(com.lifeos.app.domain.ToolKind.Tasks)
    com.lifeos.app.core.theme.Profession.Student -> Routes.tool(com.lifeos.app.domain.ToolKind.Timetable)
    com.lifeos.app.core.theme.Profession.Business -> Routes.tool(com.lifeos.app.domain.ToolKind.FollowUps)
    com.lifeos.app.core.theme.Profession.Teacher -> Routes.tool(com.lifeos.app.domain.ToolKind.Pupils)
    com.lifeos.app.core.theme.Profession.Homemaker, com.lifeos.app.core.theme.Profession.Other -> Routes.ThingsNotes
}

@Composable
private fun ToolButton(text: String, p: com.lifeos.app.core.theme.Profession, onClick: () -> Unit) {
    Text(
        "$text  →", color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, p.accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

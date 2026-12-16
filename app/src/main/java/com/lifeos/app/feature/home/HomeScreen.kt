package com.lifeos.app.feature.home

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
) {
    val p = profile.profession
    val greeting = when (LocalTime.now().hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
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
                Text(p.label.uppercase(), color = p.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                if (accountName != null) {
                    Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(LifeColors.Success))
                        Text("Signed in · $accountName", color = LifeColors.TextMuted, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }

        GlassCard(onClick = { onNavigate(Routes.Assistant) }, radius = 24.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                GlowOrb(p, 54.dp)
                Column {
                    Text("Ask Life AI", color = LifeColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text("Tap or say “Hey Life” · works offline", color = LifeColors.TextMuted, fontSize = 12.sp)
                }
            }
        }

        val borderShape = RoundedCornerShape(26.dp)
        Column(
            Modifier.fillMaxWidth().clip(borderShape).background(LifeColors.GlassStrong)
                .border(1.dp, Brush.linearGradient(listOf(p.accent, p.accent2.copy(alpha = 0.2f))), borderShape)
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionLabel(if (today.next != null) "Next up" else p.homeCardTitle)
            Text(
                LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, d MMM")),
                color = p.accent, fontFamily = Sora, fontSize = 30.sp, fontWeight = FontWeight.Bold,
            )
            val next = today.next
            when {
                next != null -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("NEXT", color = LifeColors.OnAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(p.accent).padding(horizontal = 7.dp, vertical = 3.dp))
                        Text(MedicineSchedule.format(next.time), color = LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(next.title, color = LifeColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(next.detail, color = LifeColors.TextMuted, fontSize = 13.sp)
                }
                today.items.isNotEmpty() -> Text(
                    "All done for today ✓", color = LifeColors.Success, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                )
                else -> Text("Your plan for today shows here. Add a medicine in Health, or ask the assistant.", color = LifeColors.TextMuted, fontSize = 13.sp)
            }
        }

        if (today.items.isNotEmpty()) {
            val done = today.items.count { it.done }
            SectionLabel("Today · $done of ${today.items.size} done")
            GlassCard(radius = 22.dp) {
                today.items.forEachIndexed { i, item ->
                    TimelineRow(item, TodayPlan.status(item, today.items, today.now), last = i == today.items.lastIndex, onToggle = { onToggle(item) })
                }
            }
        }

        SectionLabel("Quick actions")
        val actions = listOf(
            Triple("Scan", LifeIcons.Scan, Routes.Scan),
            Triple("Health", LifeIcons.Heart, Tab.Health.route),
            Triple("Things", LifeIcons.Wallet, Tab.Things.route),
            Triple("Family", LifeIcons.Family, Tab.Chat.route),
        )
        // Big text (elder mode or the phone's own setting) gets a 2 x 2 grid so labels never break.
        val perRow = if (LocalDensity.current.fontScale > 1.15f) 2 else 4
        actions.chunked(perRow).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (label, icon, route) ->
                    GlassCard(Modifier.weight(1f), radius = 20.dp, onClick = { onNavigate(route) }) {
                        Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(label, color = LifeColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(LifeColors.Success))
            Text("Everything is saved on this phone · chat syncs when online", color = LifeColors.TextMuted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(110.dp))
    }
}

@Composable
private fun TimelineRow(item: PlanItem, status: PlanStatus, last: Boolean, onToggle: () -> Unit) {
    val p = LocalProfession.current
    val dot = when (status) {
        PlanStatus.Done -> LifeColors.Success
        PlanStatus.Missed -> LifeColors.Danger
        PlanStatus.Next -> p.accent
        PlanStatus.Later -> LifeColors.TextFaint
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            MedicineSchedule.format(item.time), color = if (status == PlanStatus.Next) p.accent else LifeColors.TextMuted,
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
            val label = when (status) {
                PlanStatus.Missed -> "${item.detail} · Missed"
                PlanStatus.Done -> "${item.detail} · Taken"
                else -> item.detail
            }
            Text(label, color = if (status == PlanStatus.Missed) LifeColors.Danger else LifeColors.TextMuted, fontSize = 12.sp)
        }
        if (item.kind == PlanItem.Kind.Dose) {
            Box(
                Modifier.size(30.dp).clip(CircleShape)
                    .background(if (item.done) LifeColors.Success.copy(alpha = 0.2f) else p.glass)
                    .border(1.dp, if (item.done) LifeColors.Success else LifeColors.GlassBorder, CircleShape)
                    .clickable(onClick = onToggle)
                    .semantics { contentDescription = if (item.done) "Mark ${item.title} not taken" else "Mark ${item.title} taken" },
                contentAlignment = Alignment.Center,
            ) {
                if (item.done) Text("✓", color = LifeColors.Success, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

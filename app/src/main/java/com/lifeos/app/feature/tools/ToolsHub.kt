package com.lifeos.app.feature.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.R
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.domain.ToolKind
import com.lifeos.app.navigation.Routes

/** One tile: emoji, name, what it is for, where it opens. */
private data class Hub(val emoji: String, val name: Int, val about: Int, val route: String)

/**
 * Every tool for every person: a business owner who also teaches tuition, a doctor with a
 * grocery list, a student with tasks. The profession only picks the Home shortcut.
 */
@Composable
fun ToolsHubScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val work = listOf(
        Hub("✅", R.string.tool_tasks, R.string.hub_tasks, Routes.tool(ToolKind.Tasks)),
        Hub("🤝", R.string.tool_meetings, R.string.hub_meetings, Routes.tool(ToolKind.Meetings)),
        Hub("📞", R.string.tool_followups, R.string.hub_followups, Routes.tool(ToolKind.FollowUps)),
        Hub("🧑‍🏫", R.string.tool_attendance, R.string.hub_attendance, Routes.tool(ToolKind.Pupils)),
        Hub("🕘", R.string.tool_timetable, R.string.hub_timetable, Routes.tool(ToolKind.Timetable)),
        Hub("🩺", R.string.tool_patients, R.string.hub_patients, Routes.tool(ToolKind.Patients)),
    )
    val home = listOf(
        Hub("🛒", R.string.hub_grocery, R.string.hub_grocery_about, Routes.ThingsNotes),
        Hub("💰", R.string.home_budget, R.string.hub_budget_about, Routes.Money),
        Hub("📅", R.string.calendar, R.string.hub_calendar_about, Routes.Calendar),
        Hub("🕌", R.string.prayer_times, R.string.hub_prayer_about, Routes.Prayer),
    )
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), tint = LifeColors.Text,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onBack).padding(10.dp),
            )
            Text(stringResource(R.string.hub_title), color = LifeColors.Text, fontFamily = Sora, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))
        }
        Text(stringResource(R.string.hub_intro), color = LifeColors.TextMuted, fontSize = 13.sp, lineHeight = 18.sp)
        SectionLabel(stringResource(R.string.hub_work))
        Tiles(work, onOpen)
        SectionLabel(stringResource(R.string.hub_home))
        Tiles(home, onOpen)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Tiles(list: List<Hub>, onOpen: (String) -> Unit) {
    list.chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { h ->
                GlassCard(Modifier.weight(1f), radius = 20.dp, onClick = { onOpen(h.route) }) {
                    Text(h.emoji, fontSize = 24.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(h.name), color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(stringResource(h.about), color = LifeColors.TextMuted, fontSize = 12.sp, lineHeight = 16.sp, minLines = 2, maxLines = 2)
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

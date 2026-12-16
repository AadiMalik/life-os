package com.lifeos.app.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.List
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.Profession

enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Home("home", "Home", Icons.Rounded.Home),
    Health("health", "Health", Icons.Rounded.Favorite),
    Chat("chat", "Chat", Icons.Rounded.Email),
    Things("things", "Things", Icons.Rounded.List),
}

/** Floating glass bar. The glowing AI orb in the middle is the app's main button. */
@Composable
fun BottomBar(profession: Profession, current: String?, onTab: (String) -> Unit, onAssistant: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(
            Modifier.fillMaxWidth().height(70.dp).clip(shape)
                .background(Color(0xB80C101A)).border(1.dp, LifeColors.GlassBorder, shape),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TabItem(Tab.Home, current, profession, onTab)
            TabItem(Tab.Health, current, profession, onTab)
            Box(Modifier.size(66.dp))
            TabItem(Tab.Chat, current, profession, onTab)
            TabItem(Tab.Things, current, profession, onTab)
        }
        GlowOrb(
            profession, 66.dp,
            Modifier.align(Alignment.TopCenter).offset(y = (-26).dp)
                .semantics { contentDescription = "AI assistant" }
                .clickable(onClick = onAssistant),
        ) {
            Icon(Icons.Rounded.Star, contentDescription = null, tint = LifeColors.OnAccent, modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
private fun TabItem(tab: Tab, current: String?, profession: Profession, onTab: (String) -> Unit) {
    val active = current == tab.route
    val color = if (active) profession.accent else LifeColors.TextFaint
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable { onTab(tab.route) }.padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(tab.icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        Text(tab.label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

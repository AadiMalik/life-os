package com.lifeos.app.feature.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.GlowOrb
import com.lifeos.app.core.ui.LifeIcons
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.data.prefs.UserProfile

/**
 * Shown once, right after onboarding: offers a free account (for chat and backup).
 * Skipping is fine — everything else works without one, and Settings > Account is always there.
 */
@Composable
fun WelcomeScreen(profile: UserProfile, onCreateAccount: () -> Unit, onLater: () -> Unit) {
    val p = profile.profession
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        GlowOrb(p, 96.dp) {
            Icon(LifeIcons.Sparkle, contentDescription = null, tint = LifeColors.OnAccent, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "You're all set, ${profile.name}",
            color = LifeColors.Text, fontFamily = Sora, fontWeight = FontWeight.Bold, fontSize = 26.sp, textAlign = TextAlign.Center,
        )
        Text(
            "Life OS works fully on this phone, no account needed. A free account adds:",
            color = LifeColors.TextMuted, fontSize = 14.sp, textAlign = TextAlign.Center,
        )
        GlassCard {
            Benefit(LifeIcons.Chat, "Chat with family", "Text, photos, video and voice notes with people who use Life OS.", p.accent)
            Spacer(Modifier.height(14.dp))
            Benefit(LifeIcons.Records, "Backup", "Save a copy to your own Google Drive.", p.accent)
            Spacer(Modifier.height(14.dp))
            Benefit(LifeIcons.Family, "Family care", "Let a family member know when a dose is missed.", p.accent)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(LifeColors.Success))
            Text("Your health records stay on this phone.", color = LifeColors.TextMuted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(18.dp))
                .background(Brush.linearGradient(listOf(p.accent, p.accent2)))
                .clickable(onClick = onCreateAccount),
            contentAlignment = Alignment.Center,
        ) { Text("Create free account", color = LifeColors.OnAccent, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        Text(
            "Maybe later", color = LifeColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
            modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onLater).padding(horizontal = 18.dp, vertical = 12.dp),
        )
        SectionLabel("You can sign up any time in Settings")
    }
}

@Composable
private fun Benefit(icon: ImageVector, title: String, body: String, tint: androidx.compose.ui.graphics.Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Column {
            Text(title, color = LifeColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(body, color = LifeColors.TextMuted, fontSize = 13.sp)
        }
    }
}

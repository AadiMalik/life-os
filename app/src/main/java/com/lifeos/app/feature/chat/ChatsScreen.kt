package com.lifeos.app.feature.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel

@Composable
fun ChatsScreen(onAccount: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Chats", color = LifeColors.Text, fontFamily = Sora, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        GlassCard {
            SectionLabel("Private by design")
            Text(
                "The server keeps chats for 7 days only. Your phone keeps them, and you can back them up to your own Google Drive.",
                color = LifeColors.TextMuted, fontSize = 13.sp,
            )
        }
        GlassCard {
            Text("Chat with family and friends who use Life OS — text, photos, video, voice notes and calls.", color = LifeColors.Text, fontSize = 14.sp)
            Text("Coming in phase 5.", color = LifeColors.TextMuted, fontSize = 12.sp)
        }
        GlassCard(onClick = onAccount) {
            SectionLabel("Your account")
            Text("Sign up or sign in to chat — with email or Google.", color = LifeColors.Text, fontSize = 14.sp)
        }
    }
}

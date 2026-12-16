package com.lifeos.app.feature.chat

import com.lifeos.app.R

import androidx.compose.ui.res.stringResource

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
        Text(stringResource(R.string.chats_title), color = LifeColors.Text, fontFamily = Sora, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        GlassCard {
            SectionLabel(stringResource(R.string.private_by_design))
            Text(
                stringResource(R.string.chats_privacy),
                color = LifeColors.TextMuted, fontSize = 13.sp,
            )
        }
        GlassCard {
            Text(stringResource(R.string.chats_about), color = LifeColors.Text, fontSize = 14.sp)
            Text(stringResource(R.string.coming_soon), color = LifeColors.TextMuted, fontSize = 12.sp)
        }
        GlassCard(onClick = onAccount) {
            SectionLabel(stringResource(R.string.your_account))
            Text(stringResource(R.string.chats_signin), color = LifeColors.Text, fontSize = 14.sp)
        }
    }
}

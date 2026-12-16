package com.lifeos.app.feature.settings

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.AppContainer
import com.lifeos.app.core.theme.FieldText
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.theme.glass
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.theme.Profession
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.data.prefs.UserProfile
import com.lifeos.app.feature.onboarding.ProfessionTile
import kotlinx.coroutines.launch

/** Change name and profession. Saving re-themes the whole app at once. */
@Composable
fun SettingsScreen(container: AppContainer, profile: UserProfile, onBack: () -> Unit, onAccount: () -> Unit) {
    var name by remember { mutableStateOf(profile.name) }
    var profession by remember { mutableStateOf(profile.profession) }
    val scope = rememberCoroutineScope()
    val changed = name.trim() != profile.name || profession != profile.profession

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = LifeColors.Text,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onBack).padding(10.dp),
            )
            Text("Settings", color = LifeColors.Text, fontFamily = Sora, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))
        }
        GlassCard {
            SectionLabel("Your name")
            BasicTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                textStyle = FieldText.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                cursorBrush = SolidColor(profession.accent),
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
        GlassCard(onClick = onAccount) {
            SectionLabel("Account")
            Text("Sign up or sign in for chat and backup", color = LifeColors.Text, fontSize = 14.sp)
        }
        SectionLabel("Profession and theme")
        Profession.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { p -> ProfessionTile(p, p == profession, Modifier.weight(1f)) { profession = p } }
            }
        }
        Spacer(Modifier.height(4.dp))
        val enabled = changed && name.isNotBlank()
        Box(
            Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(18.dp))
                .background(
                    if (enabled) Brush.linearGradient(listOf(profession.accent, profession.accent2))
                    else SolidColor(LocalProfession.current.glass),
                )
                .clickable(enabled = enabled) { scope.launch { container.prefs.save(name.trim(), profession); onBack() } },
            contentAlignment = Alignment.Center,
        ) {
            Text(if (enabled) "Save" else "No changes", color = if (enabled) LifeColors.OnAccent else LifeColors.TextMuted, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(24.dp))
    }
}

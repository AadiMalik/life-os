package com.lifeos.app.feature.onboarding

import com.lifeos.app.R

import androidx.compose.ui.res.stringResource

import androidx.compose.ui.Alignment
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.lifeos.app.core.ui.ProfessionBackground
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.data.db.FamilyMember
import kotlinx.coroutines.launch

/** First run: name + profession. The background changes live as the user picks. */
@Composable
fun ProfileScreen(container: AppContainer) {
    var name by remember { mutableStateOf("") }
    var profession by remember { mutableStateOf(Profession.Doctor) }
    val scope = rememberCoroutineScope()

    Box(Modifier.fillMaxSize()) {
        ProfessionBackground(profession)
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SectionLabel(stringResource(R.string.create_profile))
            Text(stringResource(R.string.what_do_you_do), color = LifeColors.Text, fontFamily = Sora, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.onboarding_body),
                color = LifeColors.TextMuted, fontSize = 14.sp,
            )
            GlassCard {
                SectionLabel(stringResource(R.string.your_name))
                BasicTextField(
                    value = name, onValueChange = { name = it }, singleLine = true,
                    textStyle = FieldText.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                    cursorBrush = SolidColor(profession.accent),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
            }
            Profession.entries.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { p -> ProfessionTile(p, p == profession, Modifier.weight(1f)) { profession = p } }
                }
            }
            Spacer(Modifier.height(8.dp))
            val enabled = name.isNotBlank()
            Box(
                Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(18.dp))
                    .background(Brush.linearGradient(listOf(profession.accent, profession.accent2)))
                    .clickable(enabled = enabled) {
                        scope.launch {
                            val db = container.database
                            if (db.familyDao().count() == 0) {
                                db.familyDao().insert(FamilyMember(name = name.trim(), relation = "Me", isSelf = true))
                            }
                            container.prefs.save(name.trim(), profession)
                        }
                    },
                contentAlignment = androidx.compose.ui.Alignment.Center,
            ) {
                Text(
                    if (enabled) stringResource(R.string.continue_as, stringResource(profession.label)) else stringResource(R.string.enter_your_name),
                    color = LifeColors.OnAccent, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                )
            }
        }
    }
}

@Composable
internal fun ProfessionTile(p: Profession, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.clip(shape)
            .background(if (selected) p.accent.copy(alpha = 0.14f) else LocalProfession.current.glass)
            .border(2.dp, if (selected) p.accent else LifeColors.GlassBorder, shape)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(p.accent.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(LifeIcons.forProfession(p), contentDescription = null, tint = p.accent, modifier = Modifier.size(20.dp))
        }
        Text(stringResource(p.label), color = LifeColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Text(stringResource(p.hint), color = LifeColors.TextMuted, fontSize = 11.sp)
    }
}

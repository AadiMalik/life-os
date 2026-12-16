package com.lifeos.app.feature.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.lifeos.app.data.prefs.LanguageStore
import com.lifeos.app.domain.AppLanguage
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.lifeos.app.domain.PinRules
import com.lifeos.app.feature.lock.Biometric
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
import androidx.compose.foundation.layout.size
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
        DisplayCard(container, profile)
        LockCard(container)
        GlassCard {
            SectionLabel("Storage")
            val encrypted = container.databaseEncrypted
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(if (encrypted) LifeColors.Success else LifeColors.Warning))
                Text(
                    if (encrypted) "Your records are encrypted on this phone." else "This phone could not encrypt your records. They are still kept only on this phone.",
                    color = LifeColors.Text, fontSize = 14.sp,
                )
            }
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

/** Language and elder mode. Both apply at once: language restarts the screen, elder mode re-scales text live. */
@Composable
private fun DisplayCard(container: AppContainer, profile: UserProfile) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val p = LocalProfession.current
    var language by remember { mutableStateOf(LanguageStore.get(context)) }

    GlassCard {
        SectionLabel("Language")
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppLanguage.entries.forEach { lang ->
                val selected = lang == language
                Text(
                    lang.label,
                    color = if (selected) LifeColors.OnAccent else LifeColors.Text,
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp))
                        .background(if (selected) p.accent else p.glass)
                        .clickable {
                            if (!selected) {
                                language = lang
                                LanguageStore.set(context, lang)
                                activity?.recreate()
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                )
            }
        }
        Text(
            "Urdu also turns the layout right-to-left.",
            color = LifeColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp),
        )
    }
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionLabel("Elder mode")
                Text("Bigger text everywhere, easier to read.", color = LifeColors.Text, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
            }
            Switch(
                checked = profile.elderMode,
                onCheckedChange = { on -> scope.launch { container.prefs.setElderMode(on) } },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = LifeColors.OnAccent, checkedTrackColor = p.accent,
                    uncheckedThumbColor = LifeColors.TextMuted, uncheckedTrackColor = p.glass,
                    uncheckedBorderColor = LifeColors.GlassBorder,
                ),
                modifier = Modifier.semantics { contentDescription = "Elder mode" },
            )
        }
    }
}

/** App lock: PIN on/off, change PIN, and fingerprint when the phone has one. */
@Composable
private fun LockCard(container: AppContainer) {
    val context = LocalContext.current
    val p = LocalProfession.current
    val lock = container.lock
    var enabled by remember { mutableStateOf(lock.enabled) }
    var bio by remember { mutableStateOf(lock.useBiometric) }
    var settingPin by remember { mutableStateOf(false) }
    val bioAvailable = remember { Biometric.available(context) }
    val switchColors = SwitchDefaults.colors(
        checkedThumbColor = LifeColors.OnAccent, checkedTrackColor = p.accent,
        uncheckedThumbColor = LifeColors.TextMuted, uncheckedTrackColor = p.glass, uncheckedBorderColor = LifeColors.GlassBorder,
    )
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionLabel("App lock")
                Text("Ask for a PIN when Life OS opens.", color = LifeColors.Text, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
            }
            Switch(
                checked = enabled,
                onCheckedChange = { on -> if (on) settingPin = true else { lock.disable(); enabled = false; bio = false } },
                colors = switchColors, modifier = Modifier.semantics { contentDescription = "App lock" },
            )
        }
        if (enabled) {
            if (bioAvailable) {
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Unlock with fingerprint or face", color = LifeColors.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Switch(checked = bio, onCheckedChange = { lock.useBiometric = it; bio = it }, colors = switchColors)
                }
            }
            Text(
                "Change PIN", color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).clickable { settingPin = true }.padding(vertical = 6.dp),
            )
        }
    }
    if (settingPin) {
        SetPinDialog(
            onCancel = { settingPin = false },
            onSet = { pin -> lock.setPin(pin); enabled = true; settingPin = false },
        )
    }
}

@Composable
internal fun SetPinDialog(onCancel: () -> Unit, onSet: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    val p = LocalProfession.current
    @Composable
    fun PinField(label: String, value: String, onChange: (String) -> Unit) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.glass).padding(12.dp)) {
            SectionLabel(label)
            BasicTextField(
                value = value, onValueChange = { v -> onChange(v.filter(Char::isDigit).take(PinRules.MAX)) }, singleLine = true,
                textStyle = FieldText.copy(fontSize = 20.sp, letterSpacing = 6.sp),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                cursorBrush = SolidColor(p.accent),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
    }
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = Color(0xFF111723),
        title = { Text("Set a PIN", color = LifeColors.Text, fontFamily = Sora, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("4 to 6 digits. You'll need it to open Life OS.", color = LifeColors.TextMuted, fontSize = 13.sp)
                PinField("New PIN", pin) { pin = it; problem = null }
                PinField("Type it again", confirm) { confirm = it; problem = null }
                problem?.let { Text(it, color = LifeColors.Warning, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(onClick = { problem = PinRules.problem(pin, confirm); if (problem == null) onSet(pin) }) {
                Text("Save", color = p.accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel", color = LifeColors.Text) } },
    )
}

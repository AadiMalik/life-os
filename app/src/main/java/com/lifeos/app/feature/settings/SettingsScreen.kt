package com.lifeos.app.feature.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.lifeos.app.data.reminders.NotificationPermission
import com.lifeos.app.domain.PinProblem

import com.lifeos.app.R

import androidx.compose.ui.res.stringResource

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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
fun SettingsScreen(container: AppContainer, profile: UserProfile, onBack: () -> Unit, onAccount: () -> Unit, onBackup: () -> Unit = {}, onPrayer: () -> Unit = {}) {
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
                Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), tint = LifeColors.Text,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onBack).padding(10.dp),
            )
            Text(stringResource(R.string.settings), color = LifeColors.Text, fontFamily = Sora, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))
        }
        GlassCard {
            SectionLabel(stringResource(R.string.your_name))
            BasicTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                textStyle = FieldText.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                cursorBrush = SolidColor(profession.accent),
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
        GlassCard(onClick = onAccount) {
            SectionLabel(stringResource(R.string.account))
            Text(stringResource(R.string.account_hint), color = LifeColors.Text, fontSize = 14.sp)
        }
        GlassCard(onClick = onBackup) {
            SectionLabel(stringResource(R.string.backup))
            Text(stringResource(R.string.backup_hint), color = LifeColors.Text, fontSize = 14.sp)
        }
        GlassCard(onClick = onPrayer) {
            SectionLabel(stringResource(R.string.prayer_times))
            Text(stringResource(R.string.prayer_settings_hint), color = LifeColors.Text, fontSize = 14.sp)
        }
        CrashCard()
        DisplayCard(container, profile)
        LockCard(container)
        RemindersCard(container)
        HotwordCard(container)
        LocalAiCard(container)
        GlassCard {
            SectionLabel(stringResource(R.string.storage))
            val encrypted = container.databaseEncrypted
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(if (encrypted) LifeColors.Success else LifeColors.Warning))
                Text(
                    stringResource(if (encrypted) R.string.storage_encrypted else R.string.storage_plain),
                    color = LifeColors.Text, fontSize = 14.sp,
                )
            }
        }
        val ctx = androidx.compose.ui.platform.LocalContext.current
        GlassCard(onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL))) } }) {
            SectionLabel(stringResource(R.string.privacy_policy))
            Text(stringResource(R.string.privacy_hint), color = LifeColors.Text, fontSize = 14.sp)
        }
        SectionLabel(stringResource(R.string.profession_theme))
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
            Text(stringResource(if (enabled) R.string.save else R.string.no_changes), color = if (enabled) LifeColors.OnAccent else LifeColors.TextMuted, fontWeight = FontWeight.Bold)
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
        SectionLabel(stringResource(R.string.language))
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppLanguage.entries.forEach { lang ->
                val selected = lang == language
                Text(
                    if (lang == AppLanguage.System) stringResource(R.string.lang_phone) else lang.label,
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
            stringResource(R.string.rtl_note),
            color = LifeColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp),
        )
    }
    val dateStyle by com.lifeos.app.core.ui.DateStyles.current.collectAsState()
    val sample = java.time.LocalDate.now()
    GlassCard {
        SectionLabel(stringResource(R.string.date_format))
        androidx.compose.foundation.layout.FlowRow(
            Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            com.lifeos.app.domain.DateStyle.entries.forEach { style ->
                val selected = style == dateStyle
                Text(
                    style.format(sample),
                    color = if (selected) LifeColors.OnAccent else LifeColors.Text,
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp))
                        .background(if (selected) p.accent else p.glass)
                        .clickable { com.lifeos.app.core.ui.DateStyles.set(context, style) }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                )
            }
        }
        Text(stringResource(R.string.date_format_about), color = LifeColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
    }
    val reply by com.lifeos.app.data.assistant.AssistantPrefs.reply.collectAsState()
    val voice by com.lifeos.app.data.assistant.AssistantPrefs.voice.collectAsState()
    GlassCard {
        SectionLabel(stringResource(R.string.assistant_settings))
        Text(stringResource(R.string.reply_language), color = LifeColors.Text, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
        ChoiceChips(
            com.lifeos.app.domain.ReplyLanguage.entries.map { r ->
                when (r) {
                    com.lifeos.app.domain.ReplyLanguage.App -> stringResource(R.string.lang_same_as_app)
                    com.lifeos.app.domain.ReplyLanguage.English -> "English"
                    com.lifeos.app.domain.ReplyLanguage.RomanUrdu -> stringResource(R.string.lang_roman_urdu)
                    com.lifeos.app.domain.ReplyLanguage.Urdu -> "اردو"
                }
            },
            selected = reply.ordinal,
        ) { com.lifeos.app.data.assistant.AssistantPrefs.setReply(context, com.lifeos.app.domain.ReplyLanguage.entries[it]) }
        Text(stringResource(R.string.voice_language), color = LifeColors.Text, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
        ChoiceChips(
            com.lifeos.app.domain.VoiceLanguage.entries.map { v ->
                when (v) {
                    com.lifeos.app.domain.VoiceLanguage.Phone -> stringResource(R.string.lang_phone)
                    com.lifeos.app.domain.VoiceLanguage.English -> "English"
                    com.lifeos.app.domain.VoiceLanguage.Urdu -> "اردو"
                }
            },
            selected = voice.ordinal,
        ) { com.lifeos.app.data.assistant.AssistantPrefs.setVoice(context, com.lifeos.app.domain.VoiceLanguage.entries[it]) }
        Text(stringResource(R.string.assistant_lang_about), color = LifeColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
    }
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionLabel(stringResource(R.string.elder_mode))
                Text(stringResource(R.string.elder_body), color = LifeColors.Text, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
            }
            val elderLabel = stringResource(R.string.elder_mode)
            Switch(
                checked = profile.elderMode,
                onCheckedChange = { on -> scope.launch { container.prefs.setElderMode(on) } },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = LifeColors.OnAccent, checkedTrackColor = p.accent,
                    uncheckedThumbColor = LifeColors.TextMuted, uncheckedTrackColor = p.glass,
                    uncheckedBorderColor = LifeColors.GlassBorder,
                ),
                modifier = Modifier.semantics { contentDescription = elderLabel },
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
                SectionLabel(stringResource(R.string.app_lock))
                Text(stringResource(R.string.app_lock_body), color = LifeColors.Text, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
            }
            val lockLabel = stringResource(R.string.app_lock)
            Switch(
                checked = enabled,
                onCheckedChange = { on -> if (on) settingPin = true else { lock.disable(); enabled = false; bio = false } },
                colors = switchColors, modifier = Modifier.semantics { contentDescription = lockLabel },
            )
        }
        if (enabled) {
            if (bioAvailable) {
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.unlock_biometric), color = LifeColors.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Switch(checked = bio, onCheckedChange = { lock.useBiometric = it; bio = it }, colors = switchColors)
                }
            }
            Text(
                stringResource(R.string.change_pin), color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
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
    var problem by remember { mutableStateOf<PinProblem?>(null) }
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
        title = { Text(stringResource(R.string.set_pin), color = LifeColors.Text, fontFamily = Sora, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.set_pin_body), color = LifeColors.TextMuted, fontSize = 13.sp)
                PinField(stringResource(R.string.new_pin), pin) { pin = it; problem = null }
                PinField(stringResource(R.string.pin_again), confirm) { confirm = it; problem = null }
                problem?.let {
                    val msg = when (it) {
                        PinProblem.Length -> R.string.pin_length
                        PinProblem.Repeated -> R.string.pin_repeated
                        PinProblem.Run -> R.string.pin_run
                        PinProblem.Mismatch -> R.string.pin_mismatch
                    }
                    Text(stringResource(msg), color = LifeColors.Warning, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { problem = PinRules.problem(pin, confirm); if (problem == null) onSet(pin) }) {
                Text(stringResource(R.string.save), color = p.accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel), color = LifeColors.Text) } },
    )
}

/** Medicine reminders need notifications, and exact alarms to ring on time. Shows both and offers to fix them. */
@Composable
private fun RemindersCard(container: AppContainer) {
    val context = LocalContext.current
    val reminders = container.reminders
    var notify by remember { mutableStateOf(reminders.canNotify()) }
    var exact by remember { mutableStateOf(reminders.canRingExactly()) }
    LifecycleResumeEffect(Unit) {
        notify = reminders.canNotify(); exact = reminders.canRingExactly()
        onPauseOrDispose { }
    }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notify = reminders.canNotify()
        if (!granted && !NotificationPermission.canAskAgain(context)) NotificationPermission.openSettings(context)
    }
    GlassCard {
        SectionLabel(stringResource(R.string.reminders))
        ReminderRow(stringResource(R.string.reminders_notifications), notify) {
            if (NotificationPermission.needsAsking()) askNotify.launch(NotificationPermission.NAME) else NotificationPermission.openSettings(context)
        }
        ReminderRow(stringResource(R.string.reminders_exact), exact) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.startActivity(Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
            }
        }
        if (!exact) Text(stringResource(R.string.reminders_exact_hint), color = LifeColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        var speak by remember { mutableStateOf(reminders.speakAloud) }
        val p = LocalProfession.current
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.reminders_speak), color = LifeColors.Text, fontSize = 14.sp)
                Text(stringResource(R.string.reminders_speak_hint), color = LifeColors.TextMuted, fontSize = 12.sp)
            }
            Switch(
                checked = speak, onCheckedChange = { reminders.speakAloud = it; speak = it },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = LifeColors.OnAccent, checkedTrackColor = p.accent,
                    uncheckedThumbColor = LifeColors.TextMuted, uncheckedTrackColor = p.glass, uncheckedBorderColor = LifeColors.GlassBorder,
                ),
            )
        }
    }
}

@Composable
private fun ReminderRow(label: String, ok: Boolean, onAllow: () -> Unit) {
    val p = LocalProfession.current
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(if (ok) LifeColors.Success else LifeColors.Warning))
        Text(label, color = LifeColors.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
        if (ok) Text(stringResource(R.string.reminders_on), color = LifeColors.TextMuted, fontSize = 13.sp)
        else Text(
            stringResource(R.string.reminders_allow), color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onAllow).padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

const val PRIVACY_URL = "https://github.com/AadiMalik/life-os/blob/main/docs/PRIVACY.md"

/** Shown only after a crash: what happened, in plain words, and a way to tell the developer. */
@Composable
private fun CrashCard() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val catcher = remember { com.lifeos.app.data.CrashCatcher(ctx) }
    var report by remember { mutableStateOf(catcher.latest()) }
    val text = report ?: return
    GlassCard(strong = true) {
        SectionLabel(stringResource(R.string.crash_title))
        Text(stringResource(R.string.crash_hint), color = LifeColors.Text, fontSize = 14.sp)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(onClick = {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(com.lifeos.app.domain.CrashReport.issueUrl(GITHUB_REPO, text)))) }
                catcher.clear(); report = null
            }) { Text(stringResource(R.string.crash_send)) }
            TextButton(onClick = { catcher.clear(); report = null }) { Text(stringResource(R.string.crash_dismiss), color = LifeColors.TextMuted) }
        }
    }
}

const val GITHUB_REPO = "AadiMalik/life-os"

/** "Hey Life": off by default; turning it on asks for the microphone and downloads the model once. */
@Composable
private fun HotwordCard(container: AppContainer) {
    val hw = container.hotword
    val p = LocalProfession.current
    val on by hw.enabled.collectAsStateWithLifecycle()
    val model by hw.model.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val turnOn = {
        hw.setEnabled(true)
        if (model !is com.lifeos.app.data.assistant.HotwordModelState.Ready) scope.launch { hw.download() }
    }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) turnOn() }
    val context = LocalContext.current
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionLabel(stringResource(R.string.hotword_title))
                Text(stringResource(R.string.hotword_hint), color = LifeColors.Text, fontSize = 14.sp)
            }
            Switch(
                checked = on,
                onCheckedChange = { want ->
                    if (!want) hw.setEnabled(false)
                    else if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) turnOn()
                    else askMic.launch(android.Manifest.permission.RECORD_AUDIO)
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = LifeColors.OnAccent, checkedTrackColor = p.accent,
                    uncheckedThumbColor = LifeColors.TextMuted, uncheckedTrackColor = p.glass, uncheckedBorderColor = LifeColors.GlassBorder,
                ),
            )
        }
        if (on) {
            val m = model
            val line = when (m) {
                is com.lifeos.app.data.assistant.HotwordModelState.Downloading -> stringResource(R.string.hotword_downloading, m.percent)
                com.lifeos.app.data.assistant.HotwordModelState.Ready -> stringResource(R.string.hotword_ready)
                com.lifeos.app.data.assistant.HotwordModelState.Failed -> stringResource(R.string.hotword_failed)
                com.lifeos.app.data.assistant.HotwordModelState.Missing -> stringResource(R.string.hotword_missing)
            }
            Text(
                line, color = if (m is com.lifeos.app.data.assistant.HotwordModelState.Failed) LifeColors.Danger else LifeColors.TextMuted, fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp).then(
                    if (m is com.lifeos.app.data.assistant.HotwordModelState.Failed || m is com.lifeos.app.data.assistant.HotwordModelState.Missing) Modifier.clickable { scope.launch { hw.download() } } else Modifier,
                ),
            )
        }
    }
}

/** Optional on-device model: lite mode on smaller phones; otherwise the user adds a model file. */
@Composable
private fun LocalAiCard(container: AppContainer) {
    val ai = container.localAi
    val state by ai.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val p = LocalProfession.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) scope.launch { ai.import(uri) } }
    GlassCard {
        SectionLabel(stringResource(R.string.ai_title))
        Text(stringResource(R.string.ai_hint), color = LifeColors.Text, fontSize = 14.sp)
        val (line, action) = when (state) {
            com.lifeos.app.data.assistant.LocalAiState.Lite -> stringResource(R.string.ai_lite) to null
            com.lifeos.app.data.assistant.LocalAiState.NoModel -> stringResource(R.string.ai_no_model) to (stringResource(R.string.ai_add) to { pick.launch(arrayOf("*/*")) })
            com.lifeos.app.data.assistant.LocalAiState.Copying -> stringResource(R.string.ai_copying) to null
            com.lifeos.app.data.assistant.LocalAiState.Ready -> stringResource(R.string.ai_ready) to (stringResource(R.string.ai_remove) to { scope.launch { ai.remove() }; Unit })
            com.lifeos.app.data.assistant.LocalAiState.Failed -> stringResource(R.string.ai_failed) to (stringResource(R.string.ai_add) to { pick.launch(arrayOf("*/*")) })
        }
        Text(line, color = if (state == com.lifeos.app.data.assistant.LocalAiState.Failed) LifeColors.Danger else LifeColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        action?.let { (label, go) ->
            Text(
                label, color = p.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).clickable { go() }.padding(vertical = 6.dp),
            )
        }
    }
}

/** A row of chips (wrapping), one selected. */
@Composable
private fun ChoiceChips(labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
    val p = LocalProfession.current
    androidx.compose.foundation.layout.FlowRow(
        Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Text(
                label,
                color = if (on) LifeColors.OnAccent else LifeColors.Text,
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(14.dp))
                    .background(if (on) p.accent else p.glass)
                    .clickable { if (!on) onPick(i) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            )
        }
    }
}

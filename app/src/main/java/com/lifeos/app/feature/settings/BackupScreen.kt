package com.lifeos.app.feature.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifeos.app.AppContainer
import com.lifeos.app.R
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.data.backup.Backup
import com.lifeos.app.data.backup.BackupTooNewException
import com.lifeos.app.domain.backup.BackupRules
import com.lifeos.app.domain.backup.NotABackupException
import com.lifeos.app.domain.backup.PasswordProblem
import com.lifeos.app.domain.backup.WrongPasswordException
import com.lifeos.app.feature.things.Header
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface BackupState {
    data object Idle : BackupState
    data object Working : BackupState
    data object Saved : BackupState
    data class Message(val text: Int, val error: Boolean = true) : BackupState
    data class Restored(val rows: Int, val files: Int, val from: Long) : BackupState
}

class BackupViewModel(private val container: AppContainer, context: Context) : ViewModel() {
    private val log = context.getSharedPreferences("backup", Context.MODE_PRIVATE)
    val state = MutableStateFlow<BackupState>(BackupState.Idle)
    val lastAt = MutableStateFlow(log.getLong("last_at", 0L).takeIf { it > 0 })
    /** The password typed for a backup, kept only until the save dialog answers. */
    private var pending: CharArray? = null

    fun ready(password: String, again: String): PasswordProblem? {
        val p = BackupRules.problem(password, again)
        pending = if (p == null) password.toCharArray() else null
        return p
    }

    fun save(context: Context, uri: Uri?) {
        val pw = pending ?: return
        pending = null
        if (uri == null) { pw.fill(' '); return }
        state.value = BackupState.Working
        viewModelScope.launch {
            state.value = try {
                val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException("cannot write")
                container.backup.write(out, pw)
                val now = System.currentTimeMillis()
                log.edit().putLong("last_at", now).apply()
                lastAt.value = now
                BackupState.Saved
            } catch (_: Exception) {
                BackupState.Message(R.string.backup_failed)
            } finally { pw.fill(' ') }
        }
    }

    fun restore(context: Context, uri: Uri, password: String) {
        state.value = BackupState.Working
        viewModelScope.launch {
            state.value = try {
                val input = context.contentResolver.openInputStream(uri) ?: throw java.io.IOException("cannot read")
                val r = input.use { container.backup.restore(it, password.toCharArray()) }
                // Alarms and the lock-screen card follow the restored data.
                container.reminders.rescheduleAll()
                container.appointmentReminders.rescheduleAll()
                container.billReminders.rescheduleAll()
                container.documentReminders.rescheduleAll()
                container.emergencyCard.refresh()
                BackupState.Restored(r.rows, r.files, r.createdAtMillis)
            } catch (_: WrongPasswordException) {
                BackupState.Message(R.string.restore_wrong)
            } catch (_: NotABackupException) {
                BackupState.Message(R.string.restore_not_backup)
            } catch (_: BackupTooNewException) {
                BackupState.Message(R.string.restore_too_new)
            } catch (_: Exception) {
                BackupState.Message(R.string.restore_failed)
            }
        }
    }
}

private val day = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.ENGLISH)

@Composable
fun BackupScreen(container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: BackupViewModel = viewModel { BackupViewModel(container, context.applicationContext) }
    val state by vm.state.collectAsStateWithLifecycle()
    val lastAt by vm.lastAt.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<PasswordProblem?>(null) }
    var restoreUri by remember { mutableStateOf<Uri?>(null) }
    var restorePassword by remember { mutableStateOf("") }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Backup.MIME)) { vm.save(context, it); password = ""; again = "" }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoreUri = it }
    val working = state == BackupState.Working

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Header(stringResource(R.string.backup), onBack)
        GlassCard {
            Text(stringResource(R.string.backup_about), color = LifeColors.Text, fontSize = 13.sp, lineHeight = 18.sp)
            Text(
                lastAt?.let { stringResource(R.string.backup_last, day.format(Date(it))) } ?: stringResource(R.string.backup_never),
                color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp),
            )
        }
        when (val s = state) {
            BackupState.Working -> Note(stringResource(R.string.backup_working), LifeColors.Text)
            BackupState.Saved -> Note(stringResource(R.string.backup_done), LifeColors.Success)
            is BackupState.Message -> Note(stringResource(s.text), LifeColors.Danger)
            is BackupState.Restored -> Note(stringResource(R.string.restore_done, s.rows, s.files, day.format(Date(s.from))), LifeColors.Success)
            BackupState.Idle -> {}
        }
        SectionLabel(stringResource(R.string.backup_now))
        PasswordBox(stringResource(R.string.backup_password), password) { password = it; problem = null }
        PasswordBox(stringResource(R.string.backup_password_again), again) { again = it; problem = null }
        Text(
            problem?.let {
                stringResource(when (it) { PasswordProblem.Short -> R.string.backup_pw_short; PasswordProblem.Weak -> R.string.backup_pw_weak; PasswordProblem.Mismatch -> R.string.backup_pw_mismatch })
            } ?: stringResource(R.string.backup_password_note),
            color = if (problem != null) LifeColors.Danger else LifeColors.TextMuted, fontSize = 12.sp,
        )
        Button(stringResource(R.string.backup_now), filled = true, enabled = !working) {
            problem = vm.ready(password, again)
            if (problem == null) create.launch(Backup.fileName(System.currentTimeMillis()))
        }
        SectionLabel(stringResource(R.string.restore))
        Text(stringResource(R.string.restore_about), color = LifeColors.TextMuted, fontSize = 12.sp, lineHeight = 16.sp)
        Text(stringResource(R.string.backup_chat_note), color = LifeColors.TextMuted, fontSize = 12.sp, lineHeight = 16.sp)
        val picked = restoreUri
        if (picked == null) {
            Button(stringResource(R.string.restore_pick), filled = false, enabled = !working) { open.launch(arrayOf("*/*")) }
        } else {
            Text(stringResource(R.string.restore_picked), color = LifeColors.Text, fontSize = 13.sp)
            PasswordBox(stringResource(R.string.backup_password), restorePassword) { restorePassword = it }
            Button(stringResource(R.string.restore_now), filled = false, danger = true, enabled = !working && restorePassword.isNotEmpty()) {
                vm.restore(context, picked, restorePassword)
                restorePassword = ""
                restoreUri = null
            }
        }
    }
}

@Composable
private fun Note(text: String, color: Color) = GlassCard { Text(text, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp) }

@Composable
private fun PasswordBox(label: String, value: String, onChange: (String) -> Unit) = OutlinedTextField(
    value, onChange, label = { Text(label) }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
)

@Composable
private fun Button(text: String, filled: Boolean, enabled: Boolean, danger: Boolean = false, onClick: () -> Unit) {
    val p = LocalProfession.current
    Box(
        Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(18.dp))
            .then(
                when {
                    filled && enabled -> Modifier.background(Brush.linearGradient(listOf(p.accent, p.accent2)))
                    else -> Modifier.background(Color(0x14FFFFFF))
                },
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            color = when { !enabled -> LifeColors.TextMuted; filled -> Color(0xFF071018); danger -> LifeColors.Danger; else -> LifeColors.Text },
        )
    }
}

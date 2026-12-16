package com.lifeos.app.feature.account

import androidx.annotation.StringRes
import com.lifeos.app.domain.AuthProblem

import com.lifeos.app.R

import androidx.compose.ui.res.stringResource

import android.app.Activity
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Color
import com.lifeos.app.domain.DeleteAccountResult
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.AppContainer
import com.lifeos.app.core.theme.FieldText
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.glass
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.domain.AuthValidation
import kotlinx.coroutines.launch

/**
 * Account for chat and backup: the user signs up with email and password,
 * or continues with Google. Everything else in the app works without it.
 */
@Composable
fun AccountScreen(container: AppContainer, onBack: () -> Unit) {
    val auth = container.auth
    val user by auth.currentUser.collectAsState(initial = null)
    val p = LocalProfession.current
    val scope = rememberCoroutineScope()
    val activity = LocalContext.current as? Activity
    val res = LocalContext.current.resources

    var signUp by remember { mutableStateOf(true) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun run(block: suspend () -> Result<*>, ok: String) {
        busy = true; message = null
        scope.launch {
            val r = block()
            busy = false
            message = r.fold({ ok }, { it.message ?: res.getString(R.string.something_wrong) })
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), tint = LifeColors.Text,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onBack).padding(10.dp),
            )
            Text(stringResource(R.string.account), color = LifeColors.Text, fontFamily = Sora, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))
        }

        if (!auth.isConfigured) {
            GlassCard {
                SectionLabel(stringResource(R.string.not_set_up))
                Text(
                    stringResource(R.string.not_set_up_body),
                    color = LifeColors.TextMuted, fontSize = 13.sp,
                )
            }
        }

        val u = user
        if (u != null) {
            GlassCard(strong = true) {
                SectionLabel(stringResource(R.string.signed_in))
                Text(u.name ?: stringResource(R.string.no_name), color = LifeColors.Text, fontFamily = Sora, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(u.email ?: "", color = LifeColors.TextMuted, fontSize = 13.sp)
                if (!u.emailVerified) Text(stringResource(R.string.verify_email), color = LifeColors.Warning, fontSize = 12.sp)
            }
            message?.let { Text(it, color = LifeColors.Warning, fontSize = 13.sp) }
            ActionButton(stringResource(R.string.sign_out), filled = false) { auth.signOut() }
            Text(
                stringResource(R.string.delete_account), color = LifeColors.Danger, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(12.dp))
                    .clickable { confirmDelete = true }.padding(horizontal = 14.dp, vertical = 10.dp),
            )
            if (confirmDelete) {
                DeleteAccountDialog(
                    busy = busy,
                    onCancel = { confirmDelete = false },
                    onDelete = { erasePhone ->
                        busy = true; message = null
                        scope.launch {
                            val r = container.accountDeleter.delete(erasePhone)
                            busy = false; confirmDelete = false
                            message = when (r) {
                                DeleteAccountResult.Deleted -> res.getString(R.string.account_deleted)
                                DeleteAccountResult.NeedsRecentSignIn -> res.getString(R.string.sign_in_again)
                                is DeleteAccountResult.Failed -> res.getString(
                                    if (r.stage == DeleteAccountResult.Stage.ServerData) R.string.delete_failed_server else R.string.delete_failed_account,
                                )
                            }
                            if (r == DeleteAccountResult.NeedsRecentSignIn) signUp = false
                        }
                    },
                )
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeTab(stringResource(R.string.sign_up), signUp, Modifier.weight(1f)) { signUp = true; message = null }
                ModeTab(stringResource(R.string.sign_in), !signUp, Modifier.weight(1f)) { signUp = false; message = null }
            }
            if (signUp) Field(stringResource(R.string.field_name), name) { name = it }
            Field(stringResource(R.string.field_email), email, KeyboardType.Email) { email = it }
            Field(stringResource(R.string.field_password), password, KeyboardType.Password, secret = true) { password = it }
            if (signUp) Field(stringResource(R.string.field_confirm), confirm, KeyboardType.Password, secret = true) { confirm = it }

            message?.let { Text(it, color = LifeColors.Warning, fontSize = 13.sp) }

            ActionButton(stringResource(if (busy) R.string.please_wait else if (signUp) R.string.create_account else R.string.sign_in), enabled = !busy && auth.isConfigured) {
                val problem = if (signUp) AuthValidation.signUpProblem(name, email, password, confirm) else AuthValidation.signInProblem(email, password)
                if (problem != null) { message = res.getString(problem.message()); return@ActionButton }
                if (signUp) run({ auth.signUp(name, email, password) }, res.getString(R.string.account_created))
                else run({ auth.signIn(email, password) }, res.getString(R.string.signed_in_ok))
            }
            if (!signUp) {
                Text(
                    stringResource(R.string.forgot_password), color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable {
                        if (!AuthValidation.isValidEmail(email)) message = res.getString(R.string.enter_email_first)
                        else run({ auth.sendPasswordReset(email) }, res.getString(R.string.reset_sent))
                    }.padding(vertical = 6.dp),
                )
            }
            Text(stringResource(R.string.or), color = LifeColors.TextMuted, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            ActionButton(stringResource(R.string.continue_google), filled = false, enabled = !busy && auth.isConfigured && activity != null) {
                activity?.let { a -> run({ auth.signInWithGoogle(a) }, res.getString(R.string.signed_in_google)) }
            }
        }
    }
}

@Composable
private fun ModeTab(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalProfession.current
    Box(
        modifier.height(42.dp).clip(RoundedCornerShape(14.dp))
            .background(if (selected) p.accent else p.glass)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (selected) LifeColors.OnAccent else LifeColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
}

@Composable
private fun Field(label: String, value: String, type: KeyboardType = KeyboardType.Text, secret: Boolean = false, onChange: (String) -> Unit) {
    val p = LocalProfession.current
    GlassCard {
        SectionLabel(label)
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = FieldText.copy(fontSize = 16.sp),
            cursorBrush = SolidColor(p.accent),
            keyboardOptions = KeyboardOptions(keyboardType = type),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
    }
}

@Composable
private fun ActionButton(label: String, filled: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalProfession.current
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier.fillMaxWidth().height(54.dp).clip(shape)
            .background(if (filled && enabled) Brush.linearGradient(listOf(p.accent, p.accent2)) else SolidColor(p.glass))
            .border(1.dp, if (filled) LifeColors.GlassBorder else p.accent, shape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, fontWeight = FontWeight.Bold, fontSize = 15.sp,
            color = when { !enabled -> LifeColors.TextMuted; filled -> LifeColors.OnAccent; else -> p.accent },
        )
    }
}

@Composable
internal fun DeleteAccountDialog(busy: Boolean, onCancel: () -> Unit, onDelete: (erasePhone: Boolean) -> Unit) {
    var erasePhone by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onCancel() },
        containerColor = Color(0xFF111723),
        title = { Text(stringResource(R.string.delete_title), color = LifeColors.Text, fontFamily = Sora, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.delete_body),
                    color = LifeColors.TextMuted, fontSize = 14.sp,
                )
                Row(
                    Modifier.clip(RoundedCornerShape(12.dp)).clickable { erasePhone = !erasePhone }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = erasePhone, onCheckedChange = { erasePhone = it },
                        colors = CheckboxDefaults.colors(checkedColor = LifeColors.Danger, uncheckedColor = LifeColors.TextMuted),
                    )
                    Text(stringResource(R.string.erase_phone), color = LifeColors.Text, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDelete(erasePhone) }, enabled = !busy) {
                Text(stringResource(if (busy) R.string.deleting else R.string.delete), color = LifeColors.Danger, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !busy) { Text(stringResource(R.string.cancel), color = LifeColors.Text) }
        },
    )
}

/** The message to show for an input problem. */
@StringRes
private fun AuthProblem.message(): Int = when (this) {
    AuthProblem.NoName -> R.string.enter_your_name
    AuthProblem.BadEmail -> R.string.auth_bad_email
    AuthProblem.PasswordTooShort -> R.string.auth_pw_short
    AuthProblem.PasswordNoLetter -> R.string.auth_pw_letter
    AuthProblem.PasswordNoNumber -> R.string.auth_pw_number
    AuthProblem.PasswordsDiffer -> R.string.auth_pw_differ
    AuthProblem.NoPassword -> R.string.auth_no_password
}

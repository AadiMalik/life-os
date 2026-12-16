package com.lifeos.app.feature.account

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
            message = r.fold({ ok }, { it.message ?: "Something went wrong" })
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = LifeColors.Text,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onBack).padding(10.dp),
            )
            Text("Account", color = LifeColors.Text, fontFamily = Sora, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))
        }

        if (!auth.isConfigured) {
            GlassCard {
                SectionLabel("Not set up yet")
                Text(
                    "Sign-in turns on when the app's Firebase settings are added (see docs/SETUP-FIREBASE.md). Everything else works without an account.",
                    color = LifeColors.TextMuted, fontSize = 13.sp,
                )
            }
        }

        val u = user
        if (u != null) {
            GlassCard(strong = true) {
                SectionLabel("Signed in")
                Text(u.name ?: "No name", color = LifeColors.Text, fontFamily = Sora, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(u.email ?: "", color = LifeColors.TextMuted, fontSize = 13.sp)
                if (!u.emailVerified) Text("Check your inbox to verify your email.", color = LifeColors.Warning, fontSize = 12.sp)
            }
            message?.let { Text(it, color = LifeColors.Warning, fontSize = 13.sp) }
            ActionButton("Sign out", filled = false) { auth.signOut() }
            Text(
                "Delete account", color = LifeColors.Danger, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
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
                                DeleteAccountResult.Deleted -> "Your account was deleted."
                                DeleteAccountResult.NeedsRecentSignIn -> "For your safety, sign in again, then delete the account."
                                is DeleteAccountResult.Failed -> r.message
                            }
                            if (r == DeleteAccountResult.NeedsRecentSignIn) signUp = false
                        }
                    },
                )
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeTab("Sign up", signUp, Modifier.weight(1f)) { signUp = true; message = null }
                ModeTab("Sign in", !signUp, Modifier.weight(1f)) { signUp = false; message = null }
            }
            if (signUp) Field("Name", name) { name = it }
            Field("Email", email, KeyboardType.Email) { email = it }
            Field("Password", password, KeyboardType.Password, secret = true) { password = it }
            if (signUp) Field("Confirm password", confirm, KeyboardType.Password, secret = true) { confirm = it }

            message?.let { Text(it, color = LifeColors.Warning, fontSize = 13.sp) }

            ActionButton(if (busy) "Please wait…" else if (signUp) "Create account" else "Sign in", enabled = !busy && auth.isConfigured) {
                val problem = if (signUp) AuthValidation.signUpProblem(name, email, password, confirm) else AuthValidation.signInProblem(email, password)
                if (problem != null) { message = problem; return@ActionButton }
                if (signUp) run({ auth.signUp(name, email, password) }, "Account created. We sent you a verification email.")
                else run({ auth.signIn(email, password) }, "Signed in.")
            }
            if (!signUp) {
                Text(
                    "Forgot password?", color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable {
                        if (!AuthValidation.isValidEmail(email)) message = "Enter your email first"
                        else run({ auth.sendPasswordReset(email) }, "Password reset email sent.")
                    }.padding(vertical = 6.dp),
                )
            }
            Text("or", color = LifeColors.TextMuted, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            ActionButton("Continue with Google", filled = false, enabled = !busy && auth.isConfigured && activity != null) {
                activity?.let { a -> run({ auth.signInWithGoogle(a) }, "Signed in with Google.") }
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
        title = { Text("Delete your account?", color = LifeColors.Text, fontFamily = Sora, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "This deletes your Life OS account and everything on our server: chats, photos, voice notes and backups. It cannot be undone.",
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
                    Text("Also erase everything on this phone (health records, medicines, settings)", color = LifeColors.Text, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDelete(erasePhone) }, enabled = !busy) {
                Text(if (busy) "Deleting…" else "Delete", color = LifeColors.Danger, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !busy) { Text("Cancel", color = LifeColors.Text) }
        },
    )
}

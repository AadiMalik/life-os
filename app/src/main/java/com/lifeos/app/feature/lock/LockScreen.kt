package com.lifeos.app.feature.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.theme.glass
import com.lifeos.app.core.ui.GlowOrb
import com.lifeos.app.core.ui.LifeIcons
import kotlinx.coroutines.delay

/**
 * Shown over everything while the app is locked.
 * [check] verifies a PIN (and counts failures); [waitRemaining] says how long to wait after too many.
 */
@Composable
fun LockScreen(
    pinLength: Int,
    check: (String) -> Boolean,
    waitRemaining: () -> Long,
    onUnlocked: () -> Unit,
    onBiometric: (() -> Unit)? = null,
) {
    val p = LocalProfession.current
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var wait by remember { mutableLongStateOf(waitRemaining()) }

    LaunchedEffect(Unit) { onBiometric?.invoke() }
    LaunchedEffect(wait) {
        if (wait > 0) { delay(1_000); wait = waitRemaining() }
    }

    fun type(d: Char) {
        if (wait > 0 || pin.length >= pinLength) return
        pin += d
        error = null
        if (pin.length == pinLength) {
            if (check(pin)) onUnlocked()
            else {
                wait = waitRemaining()
                error = "Wrong PIN"
            }
            pin = ""
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(36.dp))
        GlowOrb(p, 72.dp) {
            Icon(LifeIcons.Lock, contentDescription = null, tint = LifeColors.OnAccent, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text("Life OS is locked", color = LifeColors.Text, fontFamily = Sora, fontWeight = FontWeight.Bold, fontSize = 24.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            when {
                wait > 0 -> "Too many tries. Wait ${(wait + 999) / 1000} s"
                error != null -> error!!
                else -> "Enter your PIN"
            },
            color = if (wait > 0 || error != null) LifeColors.Warning else LifeColors.TextMuted, fontSize = 14.sp, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.semantics { contentDescription = "${pin.length} of $pinLength digits" }) {
            repeat(pinLength) { i ->
                Box(
                    Modifier.size(14.dp).clip(CircleShape)
                        .background(if (i < pin.length) p.accent else p.glass)
                        .border(1.dp, if (i < pin.length) p.accent else LifeColors.GlassBorder, CircleShape),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        val keys = listOf("123", "456", "789")
        keys.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) { row.forEach { d -> Key(d.toString()) { type(d) } } }
            Spacer(Modifier.height(16.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBiometric != null) {
                KeyBox("Use fingerprint", onClick = onBiometric) {
                    Icon(LifeIcons.Fingerprint, contentDescription = null, tint = p.accent, modifier = Modifier.size(28.dp))
                }
            } else Spacer(Modifier.size(74.dp))
            Key("0") { type('0') }
            KeyBox("Delete", onClick = { pin = pin.dropLast(1) }) {
                Text("⌫", color = LifeColors.Text, fontSize = 22.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun Key(label: String, onClick: () -> Unit) = KeyBox(label, filled = true, onClick = onClick) {
    Text(label, color = LifeColors.Text, fontFamily = Sora, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun KeyBox(description: String, filled: Boolean = false, onClick: () -> Unit, content: @Composable () -> Unit) {
    val p = LocalProfession.current
    var m = Modifier.size(74.dp).clip(CircleShape)
    if (filled) m = m.background(p.glass).border(1.dp, LifeColors.GlassBorder, CircleShape)
    Box(
        m.clickable(onClick = onClick).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { content() }
}

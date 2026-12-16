package com.lifeos.app.feature.lock

import androidx.compose.ui.unit.LayoutDirection

import androidx.compose.ui.platform.LocalLayoutDirection

import androidx.compose.runtime.CompositionLocalProvider

import com.lifeos.app.R

import androidx.compose.ui.res.stringResource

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
    var wrong by remember { mutableStateOf(false) }
    var wait by remember { mutableLongStateOf(waitRemaining()) }

    LaunchedEffect(Unit) { onBiometric?.invoke() }
    LaunchedEffect(wait) {
        if (wait > 0) { delay(1_000); wait = waitRemaining() }
    }

    fun type(d: Char) {
        if (wait > 0 || pin.length >= pinLength) return
        pin += d
        wrong = false
        if (pin.length == pinLength) {
            if (check(pin)) onUnlocked()
            else {
                wait = waitRemaining()
                wrong = true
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
        Text(stringResource(R.string.locked), color = LifeColors.Text, fontFamily = Sora, fontWeight = FontWeight.Bold, fontSize = 24.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            when {
                wait > 0 -> stringResource(R.string.too_many_tries, ((wait + 999) / 1000).toInt())
                wrong -> stringResource(R.string.wrong_pin)
                else -> stringResource(R.string.enter_pin)
            },
            color = if (wait > 0 || wrong) LifeColors.Warning else LifeColors.TextMuted, fontSize = 14.sp, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(22.dp))
        val progress = stringResource(R.string.pin_progress, pin.length, pinLength)
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.semantics { contentDescription = progress }) {
            repeat(pinLength) { i ->
                Box(
                    Modifier.size(14.dp).clip(CircleShape)
                        .background(if (i < pin.length) p.accent else p.glass)
                        .border(1.dp, if (i < pin.length) p.accent else LifeColors.GlassBorder, CircleShape),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        // A keypad keeps 1 2 3 from the left in every language, like the phone's own dialer.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Keypad(pin, onType = ::type, onDelete = { pin = pin.dropLast(1) }, onBiometric = onBiometric) }
    }
}

@Composable
private fun Keypad(pin: String, onType: (Char) -> Unit, onDelete: () -> Unit, onBiometric: (() -> Unit)?) {
    val p = LocalProfession.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val keys = listOf("123", "456", "789")
        keys.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) { row.forEach { d -> Key(d.toString()) { onType(d) } } }
            Spacer(Modifier.height(16.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBiometric != null) {
                KeyBox(stringResource(R.string.use_fingerprint), onClick = onBiometric) {
                    Icon(LifeIcons.Fingerprint, contentDescription = null, tint = p.accent, modifier = Modifier.size(28.dp))
                }
            } else Spacer(Modifier.size(74.dp))
            Key("0") { onType('0') }
            KeyBox(stringResource(R.string.delete_digit), onClick = onDelete) {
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

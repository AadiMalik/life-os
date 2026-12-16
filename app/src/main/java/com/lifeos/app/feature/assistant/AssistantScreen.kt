package com.lifeos.app.feature.assistant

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.core.theme.FieldText
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.glass
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.GlowOrb
import com.lifeos.app.domain.AssistantIntent
import com.lifeos.app.domain.AssistantIntentParser
import com.lifeos.app.domain.MedicineSchedule

private val suggestions = listOf("Who called me?", "Read my messages", "Medicine at 2 PM", "Bills this month", "Call Ammi")

/** Offline assistant. Commands are understood on the phone; voice input arrives in a later phase. */
@Composable
fun AssistantScreen(onClose: () -> Unit) {
    val p = LocalProfession.current
    var input by remember { mutableStateOf("") }
    var asked by remember { mutableStateOf<String?>(null) }
    var answer by remember { mutableStateOf("Ask me anything — in English or Roman Urdu.") }

    fun submit(text: String) {
        if (text.isBlank()) return
        asked = text
        answer = reply(AssistantIntentParser.parse(text))
        input = ""
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Close, contentDescription = "Close assistant", tint = LifeColors.Text,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClose).padding(10.dp),
            )
            Text("Life AI", color = LifeColors.Text, fontWeight = FontWeight.Bold, fontFamily = Sora, fontSize = 18.sp, modifier = Modifier.weight(1f).padding(start = 8.dp))
            Text("On-device · offline", color = LifeColors.Success, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) { GlowOrb(p, 112.dp) }
            asked?.let {
                Text(
                    it, color = LifeColors.Text, fontSize = 14.sp,
                    modifier = Modifier.align(Alignment.End).clip(RoundedCornerShape(18.dp)).background(p.glass).padding(12.dp),
                )
            }
            GlassCard(strong = true) { Text(answer, color = LifeColors.Text, fontSize = 15.sp) }
            suggestions.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { s ->
                        Text(
                            s, color = LifeColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, LifeColors.GlassBorder, RoundedCornerShape(50))
                                .background(p.glass).clickable { submit(s) }.padding(horizontal = 12.dp, vertical = 9.dp),
                        )
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.glass)
                .border(1.dp, LifeColors.GlassBorder, RoundedCornerShape(24.dp)).padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                input, { input = it }, singleLine = true, modifier = Modifier.weight(1f),
                textStyle = FieldText.copy(fontSize = 15.sp), cursorBrush = SolidColor(p.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit(input) }),
                decorationBox = { inner -> if (input.isEmpty()) Text("Type a command…", color = LifeColors.TextFaint, fontSize = 15.sp); inner() },
            )
            Spacer(Modifier.padding(4.dp))
            Box(
                Modifier.padding(4.dp).clip(RoundedCornerShape(20.dp)).background(p.accent).clickable { submit(input) }.padding(10.dp),
            ) { Icon(Icons.Rounded.Send, contentDescription = "Send", tint = LifeColors.OnAccent) }
        }
    }
}

/** Replies until the real data sources (calls, messages, bills) are wired in. */
internal fun reply(intent: AssistantIntent): String = when (intent) {
    AssistantIntent.WhoCalled -> "Call history needs phone permission. Turn it on in Settings and I'll read out missed calls."
    AssistantIntent.ReadMessages -> "Message reading needs notification access. Turn it on in Settings and I'll read new messages aloud."
    is AssistantIntent.CallContact -> "Calling ${intent.name}${if (intent.video) " on video" else ""} in the app."
    is AssistantIntent.MedicineReminder -> intent.time?.let { "OK — a medicine reminder for ${MedicineSchedule.format(it)}. Which medicine?" }
        ?: "Which time should I remind you?"
    AssistantIntent.BillsDue -> "No bills saved yet. Scan a bill and I'll track its due date."
    AssistantIntent.OpenScan -> "Opening the scanner."
    AssistantIntent.LastReport -> "No reports saved yet. Scan a report to keep it in your record."
    is AssistantIntent.Unknown -> "Sorry, I didn't get that yet. Try one of the suggestions."
}

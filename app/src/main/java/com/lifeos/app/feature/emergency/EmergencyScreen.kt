package com.lifeos.app.feature.emergency

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifeos.app.AppContainer
import com.lifeos.app.R
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.theme.TimeText
import com.lifeos.app.core.theme.glass
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.Medicine
import com.lifeos.app.data.emergency.LocationFinder
import com.lifeos.app.domain.Emergency
import com.lifeos.app.domain.Helpline
import com.lifeos.app.domain.SosContact
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** SOS to chosen contacts with the phone's location, helplines, and the member's emergency card. */
@Composable
fun EmergencyScreen(container: AppContainer, memberId: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val p = LocalProfession.current
    val member by remember(memberId) { container.database.familyDao().observeAll().map { l -> l.firstOrNull { it.id == memberId } } }
        .collectAsStateWithLifecycle(initialValue = null)
    val meds by remember(memberId) { container.database.medicineDao().observeForMember(memberId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val contacts by container.emergency.contacts.collectAsStateWithLifecycle()
    var lockOn by remember { mutableStateOf(container.emergency.lockScreenMemberId == memberId) }
    var confirming by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var addingContact by remember { mutableStateOf(false) }

    fun sendSos() {
        locating = true
        scope.launch {
            val fix = LocationFinder.find(context)
            locating = false
            val m = member
            openSms(context, contacts, Emergency.sosText(m?.name ?: "", fix, m?.bloodGroup))
        }
    }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { sendSos() }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), tint = LifeColors.Text,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onBack).padding(10.dp),
            )
            Column(Modifier.weight(1f).padding(start = 6.dp)) {
                Text(stringResource(R.string.emergency), color = LifeColors.Text, fontFamily = Sora, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                member?.let { Text(it.name, color = LifeColors.TextMuted, fontSize = 13.sp) }
            }
        }

        // The SOS button: big, red, one tap then a confirm.
        Box(
            Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(26.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFEF4444), Color(0xFFB91C1C))))
                .clickable(enabled = !locating) { confirming = true },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(if (locating) R.string.sos_locating else R.string.sos_send), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, fontFamily = Sora)
                Text(
                    if (contacts.isEmpty()) stringResource(R.string.sos_no_contacts) else stringResource(R.string.sos_to_count, contacts.size),
                    color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp,
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Helpline.entries.forEach { h ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(p.glass).border(1.dp, LifeColors.GlassBorder, RoundedCornerShape(16.dp))
                        .clickable { dial(context, h.number) }.padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(h.number, style = TimeText, color = LifeColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(h.label()), color = LifeColors.TextMuted, fontSize = 12.sp)
                }
            }
        }

        SectionLabel(stringResource(R.string.sos_contacts))
        GlassCard {
            if (contacts.isEmpty()) Text(stringResource(R.string.sos_contacts_empty), color = LifeColors.TextMuted, fontSize = 13.sp)
            contacts.forEach { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.name, color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(c.phone, style = TimeText, color = LifeColors.TextMuted, fontSize = 13.sp)
                    }
                    Text("✕", color = LifeColors.TextFaint, fontSize = 14.sp, modifier = Modifier.clip(CircleShape).clickable { container.emergency.remove(c) }.padding(10.dp))
                }
            }
            if (contacts.size < Emergency.MAX_CONTACTS) {
                Text(
                    stringResource(R.string.sos_add_contact), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).clickable { addingContact = true }.padding(vertical = 6.dp),
                )
            }
        }

        SectionLabel(stringResource(R.string.emergency_card))
        member?.let { m -> CardBlock(m, meds) }
        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.lock_screen_card), color = LifeColors.Text, fontSize = 14.sp)
                    Text(stringResource(R.string.lock_screen_card_hint), color = LifeColors.TextMuted, fontSize = 12.sp)
                }
                Switch(
                    checked = lockOn,
                    onCheckedChange = { on ->
                        container.emergency.lockScreenMemberId = if (on) memberId else null
                        lockOn = on
                        scope.launch { container.emergencyCard.refresh() }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = LifeColors.OnAccent, checkedTrackColor = p.accent,
                        uncheckedThumbColor = LifeColors.TextMuted, uncheckedTrackColor = p.glass, uncheckedBorderColor = LifeColors.GlassBorder,
                    ),
                )
            }
        }
        Text(stringResource(R.string.sos_note), color = LifeColors.TextFaint, fontSize = 12.sp)
        Spacer(Modifier.height(24.dp))
    }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.sos_confirm_q)) },
            text = { Text(stringResource(if (contacts.isEmpty()) R.string.sos_confirm_none else R.string.sos_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    if (contacts.isEmpty()) addingContact = true
                    else if (LocationFinder.hasPermission(context)) sendSos()
                    else askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }) { Text(stringResource(if (contacts.isEmpty()) R.string.sos_add_contact else R.string.sos_send), color = LifeColors.Danger) }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (addingContact) {
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var bad by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { addingContact = false },
            title = { Text(stringResource(R.string.sos_add_contact)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.field_name)) }, singleLine = true)
                    OutlinedTextField(phone, { phone = it }, label = { Text(stringResource(R.string.field_phone_number)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), isError = bad)
                    if (bad) Text(stringResource(R.string.err_phone), color = LifeColors.Danger, fontSize = 13.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val c = Emergency.contact(name, phone)
                    if (c == null) bad = true else { container.emergency.add(c); addingContact = false }
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { addingContact = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** The card in large type, as a rescuer would need it. */
@Composable
private fun CardBlock(m: FamilyMember, meds: List<Medicine>) {
    GlassCard(strong = true) {
        Text(m.name, color = LifeColors.Text, fontFamily = Sora, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        val none = stringResource(R.string.not_added)
        listOf(
            stringResource(R.string.blood_group) to m.bloodGroup,
            stringResource(R.string.allergies) to m.allergies,
            stringResource(R.string.conditions) to m.conditions,
            stringResource(R.string.current_medicines) to meds.joinToString(", ") { "${it.name} ${it.dose}".trim() }.ifEmpty { null },
            stringResource(R.string.emergency_phone) to m.emergencyPhone,
        ).forEach { (label, value) ->
            Column(Modifier.padding(top = 10.dp)) {
                Text(label, color = LifeColors.TextMuted, fontSize = 12.sp)
                Text(value ?: none, color = if (value != null) LifeColors.Text else LifeColors.TextFaint, fontSize = 17.sp, fontWeight = if (value != null) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

private fun Helpline.label(): Int = when (this) {
    Helpline.Rescue -> R.string.helpline_rescue
    Helpline.Police -> R.string.helpline_police
    Helpline.Edhi -> R.string.helpline_edhi
}

/** Opens the dialler with the number; the user presses call (no call permission needed). */
private fun dial(context: Context, number: String) {
    try { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))) } catch (_: ActivityNotFoundException) {}
}

/** Opens the SMS app with every contact and the message filled in; the user presses send. */
private fun openSms(context: Context, contacts: List<SosContact>, text: String) {
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse(Emergency.smsUri(contacts))).putExtra("sms_body", text)
    try { context.startActivity(intent) } catch (_: ActivityNotFoundException) {}
}

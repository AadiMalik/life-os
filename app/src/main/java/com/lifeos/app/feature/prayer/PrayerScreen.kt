package com.lifeos.app.feature.prayer

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifeos.app.AppContainer
import com.lifeos.app.R
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.theme.glass
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.data.prayer.PrayerReminders
import com.lifeos.app.domain.AsrRule
import com.lifeos.app.domain.MedicineSchedule
import com.lifeos.app.domain.PrayerCities
import com.lifeos.app.domain.PrayerMethod
import com.lifeos.app.domain.PrayerName
import com.lifeos.app.domain.PrayerTimes
import com.lifeos.app.domain.Qibla
import com.lifeos.app.feature.things.Chips
import com.lifeos.app.feature.things.Header
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun prayerName(p: PrayerName) = stringResource(PrayerReminders.prayerLabel(p))

/** Prayer times for today at the chosen place, the next one counting down, and a Qibla compass. */
@Composable
fun PrayerScreen(container: AppContainer, onBack: () -> Unit, nowFixed: LocalDateTime? = null) {
    val settings = container.prayer
    val prefs by settings.prefs.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    val context = LocalContext.current
    val zone = ZoneId.of(prefs.place.zone)
    var now by remember { mutableStateOf(nowFixed ?: LocalDateTime.now(zone)) }
    LaunchedEffect(zone, nowFixed) { if (nowFixed == null) while (true) { now = LocalDateTime.now(zone); delay(30_000) } }
    val times = remember(prefs, now.toLocalDate()) { PrayerTimes.forDay(now.toLocalDate(), prefs.place, prefs.method, prefs.asr) }
    val next = remember(prefs, now) { PrayerTimes.next(now, prefs.place, prefs.method, prefs.asr) }
    var pickCity by remember { mutableStateOf(false) }
    var locationNote by remember { mutableStateOf(false) }
    val myLocation = stringResource(R.string.prayer_my_location)
    val useLocation = {
        val loc = settings.lastKnown()
        if (loc == null) locationNote = true else { settings.useLocation(loc, myLocation); locationNote = false }
    }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) useLocation() else locationNote = true }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Header(stringResource(R.string.prayer_times), onBack)
        GlassCard(strong = true) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(prayerName(next.first), color = p.accent, fontFamily = Sora, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text(MedicineSchedule.format(next.second.toLocalTime()), color = LifeColors.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.prayer_in, left(Duration.between(now, next.second))), color = LifeColors.TextMuted, fontSize = 13.sp)
                }
                Box {
                    Text(
                        "📍 " + prefs.place.name, color = LifeColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(p.glass).clickable { pickCity = true }.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                    DropdownMenu(pickCity, { pickCity = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.prayer_use_location), color = p.accent) }, onClick = {
                            pickCity = false
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) useLocation()
                            else askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        })
                        PrayerCities.all.forEach { c -> DropdownMenuItem(text = { Text(c.name) }, onClick = { pickCity = false; settings.update { it.copy(place = c) } }) }
                    }
                }
            }
            if (locationNote) Text(stringResource(R.string.prayer_no_location), color = LifeColors.Warning, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
        GlassCard {
            times.entries.sortedBy { it.value }.forEach { (name, at) ->
                val isNext = name == next.first && at == next.second
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (isNext) p.accent.copy(alpha = 0.18f) else Color.Transparent).padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(prayerName(name), color = if (name == PrayerName.Sunrise) LifeColors.TextMuted else LifeColors.Text, fontSize = 15.sp, fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                    Text(MedicineSchedule.format(at.toLocalTime()), color = if (isNext) p.accent else LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        SectionLabel(stringResource(R.string.qibla))
        QiblaCard(prefs.place.lat, prefs.place.lng)
        GlassCard {
            Text(stringResource(R.string.prayer_method), color = LifeColors.TextMuted, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Chips(PrayerMethod.entries, prefs.method, { methodLabel(it) }) { m -> settings.update { it.copy(method = m) } }
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.prayer_asr_rule), color = LifeColors.TextMuted, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Chips(AsrRule.entries, prefs.asr, { stringResource(if (it == AsrRule.Hanafi) R.string.prayer_hanafi else R.string.prayer_shafii) }) { a -> settings.update { it.copy(asr = a) } }
            Spacer(Modifier.height(6.dp))
            Toggle(stringResource(R.string.prayer_on_home), prefs.onHome) { v -> settings.update { it.copy(onHome = v) } }
            Toggle(stringResource(R.string.prayer_remind), prefs.remind) { v -> settings.update { it.copy(remind = v) } }
        }
        Text(stringResource(R.string.prayer_note), color = LifeColors.TextFaint, fontSize = 12.sp, lineHeight = 17.sp)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun methodLabel(m: PrayerMethod) = stringResource(
    when (m) {
        PrayerMethod.Karachi -> R.string.prayer_method_karachi
        PrayerMethod.MuslimWorldLeague -> R.string.prayer_method_mwl
        PrayerMethod.Isna -> R.string.prayer_method_isna
        PrayerMethod.UmmAlQura -> R.string.prayer_method_umm
        PrayerMethod.Egypt -> R.string.prayer_method_egypt
    },
)

/** "1 h 20 min", "35 min". */
fun left(d: Duration): String {
    val m = d.toMinutes().coerceAtLeast(0)
    return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
}

@Composable
private fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalProfession.current
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = LifeColors.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Switch(
            on, onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = LifeColors.OnAccent, checkedTrackColor = p.accent,
                uncheckedThumbColor = LifeColors.TextMuted, uncheckedTrackColor = p.glass, uncheckedBorderColor = LifeColors.GlassBorder,
            ),
        )
    }
}

/** The phone's heading (degrees from true north) from the rotation sensor, or null without one. */
@Composable
private fun rememberHeading(lat: Double, lng: Double): Float? {
    val context = LocalContext.current
    val sm = remember { context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager }
    val sensor = remember { sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) }
    var heading by remember { mutableFloatStateOf(0f) }
    if (sm == null || sensor == null) return null
    val declination = remember(lat, lng) { GeomagneticField(lat.toFloat(), lng.toFloat(), 0f, System.currentTimeMillis()).declination }
    DisposableEffect(sensor, declination) {
        val m = FloatArray(9)
        val o = FloatArray(3)
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(m, e.values)
                SensorManager.getOrientation(m, o)
                val h = (Math.toDegrees(o[0].toDouble()).toFloat() + declination + 360) % 360
                // Smooth the needle so it does not shake.
                val diff = ((h - heading + 540) % 360) - 180
                heading = (heading + diff * 0.2f + 360) % 360
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(l) }
    }
    return heading
}

@Composable
private fun QiblaCard(lat: Double, lng: Double) {
    val p = LocalProfession.current
    val bearing = remember(lat, lng) { Qibla.bearing(lat, lng) }
    val heading = rememberHeading(lat, lng)
    val turn = (bearing - (heading ?: 0f)).toFloat()
    val facing = heading != null && abs(((turn + 540) % 360) - 180) < 5
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(150.dp)) {
                val r = size.minDimension / 2
                val c = Offset(size.width / 2, size.height / 2)
                drawCircle(Color(0x22FFFFFF), r, c)
                drawCircle(Color(0x44FFFFFF), r, c, style = Stroke(2.dp.toPx()))
                // North marker turns with the phone.
                rotate(-(heading ?: 0f), c) {
                    for (i in 0 until 36) rotate(i * 10f, c) { drawLine(Color(0x55FFFFFF), Offset(c.x, c.y - r + 4.dp.toPx()), Offset(c.x, c.y - r + (if (i % 9 == 0) 14 else 8).dp.toPx()), 2.dp.toPx()) }
                    drawCircle(LifeColors.Danger, 5.dp.toPx(), Offset(c.x, c.y - r + 22.dp.toPx()))
                }
                rotate(turn, c) {
                    val path = Path().apply {
                        moveTo(c.x, c.y - r + 26.dp.toPx())
                        lineTo(c.x - 14.dp.toPx(), c.y + 10.dp.toPx())
                        lineTo(c.x, c.y)
                        lineTo(c.x + 14.dp.toPx(), c.y + 10.dp.toPx())
                        close()
                    }
                    drawPath(path, if (facing) LifeColors.Success else p.accent)
                }
                drawCircle(Color(0xFF071018), 5.dp.toPx(), c)
            }
            Spacer(Modifier.size(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.qibla_bearing, bearing.roundToInt(), Qibla.compassPoint(bearing)), color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(if (heading == null) R.string.qibla_no_compass else if (facing) R.string.qibla_facing else R.string.qibla_turn),
                    color = if (facing) LifeColors.Success else LifeColors.TextMuted, fontSize = 12.sp, lineHeight = 17.sp,
                )
            }
        }
    }
}

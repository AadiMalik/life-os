package com.lifeos.app.data.prayer

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.lifeos.app.LifeOsApp
import com.lifeos.app.MainActivity
import com.lifeos.app.R
import com.lifeos.app.data.prefs.LanguageStore
import com.lifeos.app.domain.AsrRule
import com.lifeos.app.domain.Place
import com.lifeos.app.domain.PrayerCities
import com.lifeos.app.domain.PrayerMethod
import com.lifeos.app.domain.PrayerName
import com.lifeos.app.domain.PrayerTimes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDateTime
import java.time.ZoneId

/** What the user chose for prayer times: place, method, Asr rule, a line on Home, reminders. */
data class PrayerPrefs(
    val place: Place = PrayerCities.all.first(),
    val method: PrayerMethod = PrayerMethod.Karachi,
    val asr: AsrRule = AsrRule.Hanafi,
    val onHome: Boolean = false,
    val remind: Boolean = false,
)

class PrayerSettings(private val context: Context) {
    private val sp = context.getSharedPreferences("prayer", Context.MODE_PRIVATE)
    private val _prefs = MutableStateFlow(load())
    val prefs: StateFlow<PrayerPrefs> = _prefs

    private fun load(): PrayerPrefs {
        val d = PrayerPrefs()
        val place = if (sp.contains("lat")) Place(sp.getString("place", "")!!, sp.getFloat("lat", 0f).toDouble(), sp.getFloat("lng", 0f).toDouble(), sp.getString("zone", d.place.zone)!!) else d.place
        return PrayerPrefs(
            place = place,
            method = PrayerMethod.entries.firstOrNull { it.name == sp.getString("method", null) } ?: d.method,
            asr = AsrRule.entries.firstOrNull { it.name == sp.getString("asr", null) } ?: d.asr,
            onHome = sp.getBoolean("home", false),
            remind = sp.getBoolean("remind", false),
        )
    }

    fun update(change: (PrayerPrefs) -> PrayerPrefs) {
        val p = change(_prefs.value)
        sp.edit().putString("place", p.place.name).putFloat("lat", p.place.lat.toFloat()).putFloat("lng", p.place.lng.toFloat()).putString("zone", p.place.zone)
            .putString("method", p.method.name).putString("asr", p.asr.name).putBoolean("home", p.onHome).putBoolean("remind", p.remind).apply()
        _prefs.value = p
        PrayerReminders(context, this).reschedule()
    }

    /** The phone's last known position (works offline from the GPS or network fix it already has). */
    @SuppressLint("MissingPermission") // the screen asks first
    fun lastKnown(): Location? {
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        return lm.getProviders(true).mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
    }

    fun useLocation(loc: Location, name: String) = update { it.copy(place = Place(name, loc.latitude, loc.longitude, ZoneId.systemDefault().id)) }
}

/** One alarm at the next prayer time; when it rings it shows a notice and sets the one after. */
class PrayerReminders(private val context: Context, private val settings: PrayerSettings) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    fun reschedule(now: LocalDateTime = LocalDateTime.now(ZoneId.of(settings.prefs.value.place.zone))) {
        val pi = pending()
        alarms.cancel(pi)
        val p = settings.prefs.value
        if (!p.remind) return
        val (_, at) = PrayerTimes.next(now, p.place, p.method, p.asr)
        val millis = at.atZone(ZoneId.of(p.place.zone)).toInstant().toEpochMilli()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
    }

    fun ring(now: LocalDateTime = LocalDateTime.now(ZoneId.of(settings.prefs.value.place.zone))) {
        val p = settings.prefs.value
        if (p.remind) {
            // The prayer whose time it is (the alarm can come a little late).
            val times = PrayerTimes.forDay(now.toLocalDate(), p.place, p.method, p.asr)
            val current = times.entries.filter { it.key != PrayerName.Sunrise && !it.value.isAfter(now.plusMinutes(1)) }.maxByOrNull { it.value }
            if (current != null && now.isBefore(current.value.plusMinutes(30)) && NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                val text = LanguageStore.wrap(context)
                val n = NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_dose)
                    .setContentTitle(text.getString(R.string.prayer_notice, text.getString(prayerLabel(current.key))))
                    .setContentText(p.place.name)
                    .setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
                    .build()
                @Suppress("MissingPermission")
                runCatching { NotificationManagerCompat.from(context).notify(NOTICE_ID, n) }
            }
        }
        reschedule(now.plusMinutes(1))
    }

    private fun pending(): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, PrayerAlarmReceiver::class.java).setAction(ACTION), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CHANNEL = "prayer"
        const val ACTION = "com.lifeos.app.PRAYER"
        private const val NOTICE_ID = 0x5A1A
        fun createChannel(context: Context) {
            val text = LanguageStore.wrap(context)
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, text.getString(R.string.prayer_channel), NotificationManager.IMPORTANCE_DEFAULT),
            )
        }

        fun prayerLabel(p: PrayerName) = when (p) {
            PrayerName.Fajr -> R.string.prayer_fajr
            PrayerName.Sunrise -> R.string.prayer_sunrise
            PrayerName.Dhuhr -> R.string.prayer_dhuhr
            PrayerName.Asr -> R.string.prayer_asr
            PrayerName.Maghrib -> R.string.prayer_maghrib
            PrayerName.Isha -> R.string.prayer_isha
        }
    }
}

class PrayerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as LifeOsApp).container.prayerReminders.ring()
    }
}

package com.lifeos.app.data.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import com.lifeos.app.data.prefs.LanguageStore
import java.util.Locale
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.lifeos.app.MainActivity
import com.lifeos.app.R
import com.lifeos.app.data.db.DoseLog
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.db.Medicine
import com.lifeos.app.domain.RefillAlert
import androidx.room.withTransaction
import com.lifeos.app.domain.AlarmSlot
import com.lifeos.app.domain.CaregiverAlert
import com.lifeos.app.domain.DoseAlarmPlan
import com.lifeos.app.domain.MedicineSchedule
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Puts one alarm per medicine time on the phone's AlarmManager. When it rings, a
 * notification shows the dose with "Taken" and "Snooze" buttons; the next day's alarm is
 * then set. [rescheduleAll] is the single place that decides what is scheduled: it runs
 * when the app opens, when medicines change, after each alarm, and after a reboot.
 */
class DoseReminders(
    private val context: Context,
    private val speaker: Speaker = PhoneSpeaker(context),
    private val db: () -> LifeOsDatabase,
) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val store = context.getSharedPreferences("dose_alarms", Context.MODE_PRIVATE)
    private val notifications = NotificationManagerCompat.from(context)

    /** Caregiver mode: sends a chat message (to, text, fixed id). Set by the app container. */
    var sendMissedDose: (suspend (to: String, text: String, id: String) -> Unit)? = null

    /** Strings in the language chosen in Settings, not only the phone's. */
    private val text: Context get() = LanguageStore.wrap(context)

    /** Also say the reminder out loud ("Ammi, Metformin lene ka waqt hai"). Off until turned on in Settings. */
    var speakAloud: Boolean
        get() = store.getBoolean(KEY_SPEAK, false)
        set(value) = store.edit().putBoolean(KEY_SPEAK, value).apply()

    /** False on Android 12+ until the user allows "Alarms & reminders"; alarms then may come a few minutes late. */
    fun canRingExactly(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    fun canNotify(): Boolean =
        notifications.areNotificationsEnabled() && (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            )

    suspend fun rescheduleAll(now: LocalDateTime = LocalDateTime.now()) {
        val meds = db().medicineDao().allActive()
        val taken = db().medicineDao().logsForDate(now.toLocalDate().toString()).map { it.medicineId to it.time }.toSet()
        val slots = DoseAlarmPlan.upcoming(meds.map { it.id to it.times }, now, taken)
        val keep = slots.map { it.requestCode }.toSet()
        store.getStringSet(KEY_CODES, emptySet())!!.mapNotNull { it.toIntOrNull() }.filter { it !in keep }.forEach { code ->
            alarms.cancel(pending(code, Intent(context, DoseAlarmReceiver::class.java).setAction(ACTION_RING)))
        }
        slots.forEach { set(it.requestCode, it.medicineId, it.time, it.date, it.at) }
        store.edit().putStringSet(KEY_CODES, keep.map(Int::toString).toSet()).apply()
    }

    /** Called when an alarm rings. Shows the notification unless the dose was stopped or already taken. */
    suspend fun ring(medicineId: Long, time: LocalTime, date: LocalDate) {
        try {
            val med = db().medicineDao().get(medicineId) ?: return
            if (!med.active || MedicineSchedule.parseTimes(med.times).none { it == time }) return
            if (db().medicineDao().logsForDate(date.toString()).any { it.medicineId == medicineId && it.time == time.toString() }) return
            val member = db().familyDao().get(med.memberId)
            if (member?.caregiver != null) setCheck(medicineId, time, date)
            if (!canNotify()) return
            val code = DoseAlarmPlan.requestCode(medicineId, time)
            val title = text.getString(R.string.dose_notif_title, member?.name ?: "", "${med.name} ${med.dose}".trim())
            val body = listOf(text.getString(R.string.dose_notif_body, MedicineSchedule.format(time)), med.instructions)
                .filter { it.isNotBlank() }.joinToString(" · ")
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_dose)
                .setContentTitle(title)
                .setContentText(body)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(
                    PendingIntent.getActivity(
                        context, code, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
                .addAction(0, text.getString(R.string.dose_taken), pending(code, intent(ACTION_TAKEN, medicineId, time, date)))
                .addAction(0, text.getString(R.string.dose_snooze, DoseAlarmPlan.SNOOZE_MINUTES), pending(DoseAlarmPlan.snoozeCode(code), intent(ACTION_SNOOZE, medicineId, time, date)))
                .build()
            @Suppress("MissingPermission") // checked by canNotify()
            notifications.notify(code, n)
            if (speakAloud) speak(member?.name, med.name)
        } finally {
            rescheduleAll()
        }
    }

    private fun setCheck(medicineId: Long, time: LocalTime, date: LocalDate, now: LocalDateTime = LocalDateTime.now()) {
        val at = CaregiverAlert.checkAt(date, time, now).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        // Same request code as the dose alarm, but another action, so it is a separate alarm.
        val pi = pending(DoseAlarmPlan.requestCode(medicineId, time), intent(ACTION_CHECK, medicineId, time, date))
        if (canRingExactly()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /** An hour after a dose: if it is still not taken, tell the member's caregiver over chat (once). */
    suspend fun checkMissed(medicineId: Long, time: LocalTime, date: LocalDate, now: LocalDateTime = LocalDateTime.now()) {
        val med = db().medicineDao().get(medicineId) ?: return
        if (!med.active || MedicineSchedule.parseTimes(med.times).none { it == time }) return
        if (db().medicineDao().logsForDate(date.toString()).any { it.medicineId == medicineId && it.time == time.toString() }) return
        if (CaregiverAlert.tooLate(date, time, now)) return
        val member = db().familyDao().get(med.memberId) ?: return
        val to = member.caregiver ?: return
        val what = "${med.name} ${med.dose}".trim()
        sendMissedDose?.invoke(to, text.getString(R.string.caregiver_message, member.name, what, MedicineSchedule.format(time)), CaregiverAlert.messageId(medicineId, date, time))
    }

    private suspend fun speak(who: String?, medicine: String) {
        val chosen = text.resources.configuration.locales[0]
        // Urdu voices are missing on many phones; fall back to English words with an English voice.
        speaker.say(
            text = { locale ->
                val c = if (locale.language == chosen.language) text else localized(locale)
                if (who.isNullOrBlank()) c.getString(R.string.spoken_dose_plain, medicine) else c.getString(R.string.spoken_dose, who, medicine)
            },
            locales = listOf(chosen, Locale.ENGLISH).distinct(),
        )
    }

    private fun localized(locale: Locale): Context =
        context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(locale) })

    /**
     * Saves a dose as taken (from the app or the notification), uses one tablet, clears the
     * reminder, and warns when the medicine is running low. Taking the same dose twice does nothing.
     */
    suspend fun takeDose(medicineId: Long, time: LocalTime, date: LocalDate) {
        val database = db()
        val dao = database.medicineDao()
        var alert: Pair<Medicine, RefillAlert>? = null
        database.withTransaction {
            val before = dao.get(medicineId)
            val added = dao.logDose(DoseLog(medicineId = medicineId, date = date.toString(), time = time.toString(), takenAtMillis = System.currentTimeMillis()))
            if (added == -1L) return@withTransaction
            dao.useOne(medicineId)
            val after = dao.get(medicineId) ?: return@withTransaction
            MedicineSchedule.refillAlert(before?.stock, after.stock, MedicineSchedule.parseTimes(after.times).size)?.let { alert = after to it }
        }
        dismiss(medicineId, time)
        alert?.let { (med, kind) -> notifyRefill(med, kind) }
    }

    /** Un-ticks a dose taken by mistake and puts its tablet back. */
    suspend fun untakeDose(medicineId: Long, time: LocalTime, date: LocalDate) {
        val database = db()
        database.withTransaction {
            if (database.medicineDao().unlogDose(medicineId, date.toString(), time.toString()) > 0) database.medicineDao().putBackOne(medicineId)
        }
    }

    private suspend fun notifyRefill(med: Medicine, kind: RefillAlert) {
        if (!canNotify()) return
        val who = db().familyDao().get(med.memberId)?.name ?: ""
        val left = med.stock ?: 0
        val days = MedicineSchedule.daysOfStockLeft(left, MedicineSchedule.parseTimes(med.times).size) ?: 0
        val (title, body) = when (kind) {
            RefillAlert.Low -> text.getString(R.string.refill_low_title, med.name) to text.getString(R.string.refill_low_body, who, left, days)
            RefillAlert.Out -> text.getString(R.string.refill_out_title, med.name) to text.getString(R.string.refill_out_body, who)
        }
        val code = DoseAlarmPlan.refillCode(med.id)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_dose)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, code, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
        @Suppress("MissingPermission") // checked by canNotify()
        notifications.notify(code, n)
    }

    fun snooze(medicineId: Long, time: LocalTime, date: LocalDate, now: LocalDateTime = LocalDateTime.now()) {
        dismiss(medicineId, time)
        set(DoseAlarmPlan.snoozeCode(DoseAlarmPlan.requestCode(medicineId, time)), medicineId, time, date, now.plusMinutes(DoseAlarmPlan.SNOOZE_MINUTES))
    }

    /** Removes the notification, e.g. when the dose is marked taken inside the app. */
    fun dismiss(medicineId: Long, time: LocalTime) = notifications.cancel(DoseAlarmPlan.requestCode(medicineId, time))

    private fun set(code: Int, medicineId: Long, time: LocalTime, date: LocalDate, at: LocalDateTime) {
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = pending(code, intent(ACTION_RING, medicineId, time, date))
        if (canRingExactly()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
    }

    private fun intent(action: String, medicineId: Long, time: LocalTime, date: LocalDate) =
        Intent(context, DoseAlarmReceiver::class.java).setAction(action)
            .putExtra(EXTRA_MEDICINE, medicineId).putExtra(EXTRA_TIME, time.toString()).putExtra(EXTRA_DATE, date.toString())

    private fun pending(code: Int, intent: Intent): PendingIntent =
        PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    companion object {
        const val CHANNEL = "doses"
        const val ACTION_RING = "com.lifeos.app.DOSE_RING"
        const val ACTION_TAKEN = "com.lifeos.app.DOSE_TAKEN"
        const val ACTION_SNOOZE = "com.lifeos.app.DOSE_SNOOZE"
        const val ACTION_CHECK = "com.lifeos.app.DOSE_CHECK"
        const val EXTRA_MEDICINE = "medicine"
        const val EXTRA_TIME = "time"
        const val EXTRA_DATE = "date"
        private const val KEY_CODES = "codes"
        private const val KEY_SPEAK = "speak"

        fun createChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL, LanguageStore.wrap(context).getString(R.string.dose_channel), NotificationManager.IMPORTANCE_HIGH)
                .apply { description = LanguageStore.wrap(context).getString(R.string.dose_channel_body) }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

package com.lifeos.app.data.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.lifeos.app.LifeOsApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

/** Handles a ringing dose alarm and the notification's Taken / Snooze buttons. */
class DoseAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reminders = (context.applicationContext as LifeOsApp).container.reminders
        val id = intent.getLongExtra(DoseReminders.EXTRA_MEDICINE, -1)
        val time = intent.getStringExtra(DoseReminders.EXTRA_TIME)?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
        val date = intent.getStringExtra(DoseReminders.EXTRA_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (id < 0 || time == null || date == null) return
        val done = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    DoseReminders.ACTION_RING -> reminders.ring(id, time, date)
                    DoseReminders.ACTION_TAKEN -> reminders.takeDose(id, time, date)
                    DoseReminders.ACTION_SNOOZE -> reminders.snooze(id, time, date)
                    DoseReminders.ACTION_CHECK -> reminders.checkMissed(id, time, date)
                }
            } finally {
                done.finish()
            }
        }
    }
}

/** Alarms are wiped by a reboot, an app update or a clock change; this puts them back. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as LifeOsApp).container
        val done = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                container.reminders.rescheduleAll()
                container.appointmentReminders.rescheduleAll()
                container.billReminders.rescheduleAll()
                container.documentReminders.rescheduleAll()
                container.reminderAlarms.rescheduleAll()
                container.prayerReminders.reschedule()
                container.emergencyCard.refresh() // ongoing notifications do not survive a reboot
            } finally { done.finish() }
        }
    }
}

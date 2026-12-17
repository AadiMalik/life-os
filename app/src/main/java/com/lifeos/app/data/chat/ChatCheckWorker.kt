package com.lifeos.app.data.chat

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lifeos.app.LifeOsApp
import java.util.concurrent.TimeUnit

/**
 * Without a chat server there is no push to wake the phone, so while the app is closed it looks
 * in its Firestore inbox about every 15 minutes (Android decides the exact time) and shows
 * notifications for what came. Only when signed in and online.
 */
class ChatCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as LifeOsApp).container
        if (c.auth.uid() == null || c.chatPresence.foreground) return Result.success()
        c.chat.fetchNow(15_000)
        if (!c.chatPresence.foreground) c.chat.stop()
        return Result.success()
    }

    companion object {
        private const val NAME = "chat-check"

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<ChatCheckWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}

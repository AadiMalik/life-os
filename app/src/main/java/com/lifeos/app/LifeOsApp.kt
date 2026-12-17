package com.lifeos.app

import android.app.Application
import com.lifeos.app.data.account.ServerAccountData
import com.lifeos.app.data.auth.AuthRepository
import com.lifeos.app.data.reminders.DoseReminders
import com.lifeos.app.data.reminders.AppointmentReminders
import com.lifeos.app.data.emergency.EmergencyCard
import com.lifeos.app.data.emergency.EmergencyStore
import com.lifeos.app.data.records.RecordFiles
import com.lifeos.app.data.db.DatabaseKey
import java.io.File
import javax.crypto.SecretKey
import com.lifeos.app.data.prefs.LockStore
import com.lifeos.app.domain.AccountDeleter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.prefs.UserPrefs

/** Holds the app's single instances. Kept manual (no DI framework) while the app is small. */
class AppContainer(app: Application, encryptDatabase: Boolean = true) {
    private val db: Pair<LifeOsDatabase, Boolean> by lazy {
        if (encryptDatabase) LifeOsDatabase.create(app) else LifeOsDatabase.createPlain(app) to false
    }
    val database: LifeOsDatabase get() = db.first

    /** False when this phone could not encrypt the database (Settings shows a warning). */
    val databaseEncrypted: Boolean get() = db.second
    val prefs: UserPrefs by lazy { UserPrefs(app) }
    val auth: AuthRepository by lazy { AuthRepository(app) }
    val lock: LockStore by lazy { LockStore(app) }
    /** Chat goes through our own server when this build names one, otherwise through Firebase Firestore. */
    val useChatServer: Boolean get() = BuildConfig.CHAT_SERVER.isNotBlank()
    /** Firestore without a disk cache (messages are stored, encrypted, in our own database). null without Firebase. */
    val firestore: com.google.firebase.firestore.FirebaseFirestore? by lazy {
        if (!auth.isConfigured) null else runCatching {
            com.google.firebase.firestore.FirebaseFirestore.getInstance().also {
                it.firestoreSettings = com.google.firebase.firestore.FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(com.google.firebase.firestore.MemoryCacheSettings.newBuilder().build()).build()
            }
        }.getOrNull()
    }
    val firestoreChat: com.lifeos.app.data.chat.FirestoreChatApi by lazy { com.lifeos.app.data.chat.FirestoreChatApi({ firestore ?: error("Firebase is not set up") }, { auth.uid() }) }
    val serverData: ServerAccountData by lazy {
        when {
            useChatServer -> com.lifeos.app.data.account.ChatServerAccountData.forBuild(BuildConfig.CHAT_SERVER) { auth.idToken() }
            firestore == null -> com.lifeos.app.data.account.NoServerYet
            else -> object : ServerAccountData {
                override suspend fun deleteAll() = runCatching { firestoreChat.deleteAll(auth.current()?.email) }
            }
        }
    }
    /** Record files are encrypted exactly when the database is. */
    private val recordKey: SecretKey? by lazy {
        if (databaseEncrypted) RecordFiles.keyFromPassphrase(DatabaseKey.passphrase(app)) else null
    }
    val recordFiles: RecordFiles by lazy { RecordFiles(File(app.filesDir, "records")) { recordKey } }
    val reminders: DoseReminders by lazy {
        DoseReminders(app) { database }.also { r ->
            r.sendMissedDose = { to, text, id ->
                chatEngine.sendText(to, text, id)
                // The app is usually closed when this runs: connect for a moment to send it (it stays queued if offline).
                if (chatPresence.foreground) chat.kick() else { chat.fetchNow(8_000); chat.stop() }
            }
        }
    }
    val appointmentReminders: AppointmentReminders by lazy { AppointmentReminders(app) { database } }
    val reminderAlarms: com.lifeos.app.data.reminders.ReminderAlarms by lazy { com.lifeos.app.data.reminders.ReminderAlarms(app) { database } }
    val billReminders: com.lifeos.app.data.reminders.BillReminders by lazy { com.lifeos.app.data.reminders.BillReminders(app) { database } }
    val documentReminders: com.lifeos.app.data.reminders.DocumentReminders by lazy { com.lifeos.app.data.reminders.DocumentReminders(app) { database } }
    /** Chat (phase 5): one HTTP client, the encryption engine and the socket to the chat server. */
    val http: okhttp3.OkHttpClient by lazy { okhttp3.OkHttpClient.Builder().pingInterval(java.time.Duration.ofSeconds(30)).build() }
    val chatApi: com.lifeos.app.data.chat.ChatBackend by lazy {
        if (useChatServer) com.lifeos.app.data.chat.HttpChatApi(BuildConfig.CHAT_SERVER, { auth.idToken() }, http) else firestoreChat
    }
    val chatEngine: com.lifeos.app.data.chat.ChatEngine by lazy { com.lifeos.app.data.chat.ChatEngine(database, chatApi, chatFiles, { auth.uid() }) }
    /** Photos, voice notes and files from chat, sealed with the same key as medical records. */
    val noteFiles: RecordFiles by lazy { RecordFiles(File(app.filesDir, "notes"), 64L * 1024 * 1024) { recordKey } }
    val notes: com.lifeos.app.data.notes.NoteStore by lazy { com.lifeos.app.data.notes.NoteStore({ database }, noteFiles) }
    val chatFiles: RecordFiles by lazy { RecordFiles(File(app.filesDir, "chat"), com.lifeos.app.data.chat.ChatEngine.MAX_MEDIA_BYTES) { recordKey } }
    val chat: com.lifeos.app.data.chat.ChatLine by lazy {
        if (useChatServer) com.lifeos.app.data.chat.ChatConnection(BuildConfig.CHAT_SERVER, { auth.idToken() }, chatEngine, http, appScope) { pushTokens.sync() }
        else com.lifeos.app.data.chat.FirestoreChatConnection({ firestore }, firestoreChat, { auth.current() }, chatEngine, appScope)
    }
    /** Lives as long as the app process (chat socket, notifications). */
    val appScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    val chatPresence = com.lifeos.app.data.chat.ChatPresence()
    /** Voice and video calls (signals through the encrypted chat, media phone to phone). */
    val calls: com.lifeos.app.data.call.CallManager by lazy {
        com.lifeos.app.data.call.CallManager(
            appScope, chatEngine.callSignals,
            send = { peer, s -> chat.sendSignal(peer, s) },
            log = { peer, id, fromMe, text -> chatEngine.logCall(peer, id, fromMe, text) },
            iceServers = { runCatching { chatApi.iceServers() }.getOrElse { com.lifeos.app.data.chat.HttpChatApi.PUBLIC_STUN } },
            newMedia = { com.lifeos.app.data.call.WebRtcMedia(app) },
            alerts = com.lifeos.app.data.call.CallNotices(app) { peer -> database.chatDao().contact(peer)?.name ?: peer },
            holdLine = { chat.holdOpen = it },
        )
    }
    val prayer: com.lifeos.app.data.prayer.PrayerSettings by lazy { com.lifeos.app.data.prayer.PrayerSettings(app) }
    val prayerReminders: com.lifeos.app.data.prayer.PrayerReminders by lazy { com.lifeos.app.data.prayer.PrayerReminders(app, prayer) }
    /** The Things tab to show next time it opens (the assistant's "Open bills"). */
    val openThingsTab = kotlinx.coroutines.flow.MutableStateFlow<com.lifeos.app.feature.things.ThingsTab?>(null)
    val pushTokens: com.lifeos.app.data.chat.PushTokens by lazy { com.lifeos.app.data.chat.PushTokens(chatApi) }
    val chatNotifier: com.lifeos.app.data.chat.ChatNotifier by lazy { com.lifeos.app.data.chat.ChatNotifier(app, { database }, chatPresence) { lock.enabled } }
    val localAi: com.lifeos.app.data.assistant.LocalAiEngine by lazy { com.lifeos.app.data.assistant.LocalAiEngine(app) { database } }
    val hotword: com.lifeos.app.data.assistant.HotwordEngine by lazy { com.lifeos.app.data.assistant.HotwordEngine(app, http) }
    /** The ringing notification's Accept was tapped: the call screen accepts once it shows. */
    val acceptCall = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** A chat to open, from a tapped notification. */
    val openChat = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val chatDirectory: com.lifeos.app.data.chat.ChatDirectory by lazy { com.lifeos.app.data.chat.ChatDirectory(database, chatApi) }
    val emergency: EmergencyStore by lazy { EmergencyStore(app) }
    val backup: com.lifeos.app.data.backup.Backup by lazy { com.lifeos.app.data.backup.Backup({ database }, recordFiles, chatFiles, noteFiles, prefs, emergency, app.cacheDir) }
    val historyExport: com.lifeos.app.data.report.HistoryExport by lazy { com.lifeos.app.data.report.HistoryExport(app, database) }
    val emergencyCard: EmergencyCard by lazy { EmergencyCard(app, emergency) { database } }

    val accountDeleter: AccountDeleter by lazy {
        AccountDeleter(
            deleteServerData = { serverData.deleteAll() },
            deleteUser = { auth.deleteAccount() },
            eraseThisPhone = {
                chat.stop()
                withContext(Dispatchers.IO) { database.clearAllTables(); recordFiles.deleteAll(); chatFiles.deleteAll(); File(app.cacheDir, "exports").deleteRecursively() }
                reminders.rescheduleAll()
                appointmentReminders.rescheduleAll()
                billReminders.rescheduleAll()
                documentReminders.rescheduleAll()
                reminderAlarms.rescheduleAll()
                emergency.clear()
                emergencyCard.refresh()
                prefs.clear()
                lock.disable()
            },
        )
    }
}

class LifeOsApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        com.lifeos.app.data.CrashCatcher(this).install()
        container = AppContainer(this)
        com.lifeos.app.core.ui.DateStyles.load(this)
        com.lifeos.app.data.assistant.AssistantPrefs.load(this)
        DoseReminders.createChannel(this)
        AppointmentReminders.createChannel(this)
        com.lifeos.app.data.reminders.ReminderAlarms.createChannel(this)
        com.lifeos.app.data.reminders.BillReminders.createChannel(this)
        com.lifeos.app.data.reminders.DocumentReminders.createChannel(this)
        EmergencyCard.createChannel(this)
        com.lifeos.app.data.chat.ChatNotifier.createChannel(this)
        com.lifeos.app.data.prayer.PrayerReminders.createChannel(this)
        container.appScope.launch { container.chatEngine.incoming.collect { container.chatNotifier.onIncoming(it) } }
        com.lifeos.app.data.call.CallNotices.createChannels(this)
        container.calls // listens for incoming calls from now on
        // No server push without our own server: check the inbox now and then while the app is closed.
        if (!container.useChatServer && container.auth.isConfigured) runCatching { com.lifeos.app.data.chat.ChatCheckWorker.schedule(this) }
    }
}

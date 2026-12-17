package com.lifeos.app.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.lifeos.app.R
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifeos.app.feature.account.WelcomeScreen
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.lifeos.app.feature.records.RecordViewerScreen
import com.lifeos.app.feature.records.RecordsScreen
import com.lifeos.app.feature.vitals.VitalsScreen
import com.lifeos.app.feature.vaccines.VaccinesScreen
import com.lifeos.app.feature.emergency.EmergencyScreen
import com.lifeos.app.domain.VitalType
import com.lifeos.app.feature.appointments.AppointmentsScreen
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.lifeos.app.AppContainer
import com.lifeos.app.core.ui.BottomBar
import com.lifeos.app.core.ui.ProfessionBackground
import com.lifeos.app.core.ui.Tab
import com.lifeos.app.data.prefs.UserProfile
import com.lifeos.app.feature.account.AccountScreen
import com.lifeos.app.feature.assistant.AssistantScreen
import com.lifeos.app.feature.chat.ChatsScreen
import com.lifeos.app.feature.health.HealthScreen
import com.lifeos.app.feature.home.HomeScreen
import com.lifeos.app.feature.home.HomeViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifeos.app.feature.settings.SettingsScreen
import com.lifeos.app.feature.scan.ScanScreen
import com.lifeos.app.feature.things.ThingsScreen
import com.lifeos.app.feature.things.AssetScreen
import com.lifeos.app.feature.things.AssetEditScreen
import com.lifeos.app.feature.things.ThingFileScreen

object Routes {
    const val Assistant = "assistant"
    const val Scan = "scan"
    /** The scan opened for one kind of page ("Scan a prescription"). */
    const val ScanFor = "scan?type={type}"
    fun scanFor(type: com.lifeos.app.domain.DocType) = "scan?type=${type.name}"
    const val Settings = "settings"
    const val Account = "account"
    const val Backup = "backup"
    const val Welcome = "welcome"
    const val Records = "records/{memberId}"
    const val Record = "record/{recordId}"
    const val Vitals = "vitals/{memberId}?type={type}"
    const val Vaccines = "vaccines/{memberId}"
    const val Emergency = "emergency/{memberId}"
    const val Asset = "asset/{assetId}"
    const val AssetEdit = "asset-edit/{assetId}"
    const val ThingFile = "thing-file/{fileId}"
    const val Bill = "bill/{billId}"
    const val BillEdit = "bill-edit/{billId}"
    fun bill(id: Long) = "bill/$id"
    fun billEdit(id: Long) = "bill-edit/$id"
    const val Doc = "doc/{docId}"
    const val DocEdit = "doc-edit/{docId}"
    fun doc(id: Long) = "doc/$id"
    fun docEdit(id: Long) = "doc-edit/$id"
    const val Money = "money"
    const val Calendar = "calendar"
    const val Reminder = "reminder?id={id}&date={date}"
    fun reminder(id: Long = 0, date: java.time.LocalDate? = null) = "reminder?id=$id" + (date?.let { "&date=$it" } ?: "")
    const val Tool = "tool/{kind}"
    const val Consult = "consult"
    /** Every tool, for every profession. */
    const val Tools = "tools"
    fun tool(kind: com.lifeos.app.domain.ToolKind) = "tool/${kind.name}"
    /** Not a screen: opens Things on its Notes tab. */
    const val ThingsNotes = "things-notes"
    const val Prayer = "prayer"
    /** Not a screen: Home's SOS button opens the emergency card of the person using the phone. */
    const val EmergencySelf = "emergency-self"
    const val Note = "note/{noteId}?kind={kind}"
    fun note(id: Long, kind: String) = "note/$id?kind=$kind"
    const val ChatThread = "chat/{peer}"
    const val ChatNew = "chat-new"
    const val ChatGroupNew = "chat-group-new"
    fun chatThread(peer: String) = "chat/" + android.net.Uri.encode(peer)
    const val Worth = "worth"
    const val MoneyEdit = "money-edit/{entryId}?income={income}"
    fun moneyEdit(id: Long, income: Boolean = false) = "money-edit/$id?income=$income"
    fun asset(id: Long) = "asset/$id"
    fun assetEdit(id: Long) = "asset-edit/$id"
    fun thingFile(id: Long) = "thing-file/$id"
    fun emergency(memberId: Long) = "emergency/$memberId"
    fun vaccines(memberId: Long) = "vaccines/$memberId"
    const val Appointments = "appointments/{memberId}"
    fun appointments(memberId: Long) = "appointments/$memberId"
    fun records(memberId: Long) = "records/$memberId"
    fun vitals(memberId: Long, type: String = "Sugar") = "vitals/$memberId?type=$type"
    fun record(recordId: Long) = "record/$recordId"
}

private val fullScreen = setOf(Routes.Assistant, Routes.Settings, Routes.Backup, Routes.Account, Routes.Welcome, Routes.Records, Routes.Record, Routes.Vitals, Routes.Appointments, Routes.Vaccines, Routes.Emergency, Routes.Scan, Routes.ScanFor, Routes.Asset, Routes.AssetEdit, Routes.ThingFile, Routes.Bill, Routes.BillEdit, Routes.Doc, Routes.DocEdit, Routes.Money, Routes.MoneyEdit, Routes.Worth, Routes.ChatThread, Routes.ChatNew, Routes.ChatGroupNew, Routes.Note, Routes.Calendar, Routes.Reminder, Routes.Prayer, Routes.Tool, Routes.Tools, Routes.Consult)

@Composable
fun LifeOsRoot(container: AppContainer, profile: UserProfile) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val account by container.auth.currentUser.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    // Decided once: the one-time sign-up question comes first if it was never shown.
    val start = remember { if (profile.signupAsked) Tab.Home.route else Routes.Welcome }
    // Already signed in (for example on a reinstall): no need to ask.
    LaunchedEffect(account) {
        if (account != null && !profile.signupAsked) container.prefs.markSignupAsked()
    }
    // A tapped chat notification.
    // "Hey Life": listen while this screen is in front, not on the assistant or during a call, battery allowing.
    val hwOn by container.hotword.enabled.collectAsStateWithLifecycle()
    val hwModel by container.hotword.model.collectAsStateWithLifecycle()
    val callState by container.calls.state.collectAsStateWithLifecycle()
    val lifecycleState by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val hwContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(hwOn, hwModel, route, callState, lifecycleState) {
        val busy = route == Routes.Assistant || (callState !is com.lifeos.app.domain.chat.CallState.Idle && callState !is com.lifeos.app.domain.chat.CallState.Ended)
        val mic = androidx.core.content.ContextCompat.checkSelfPermission(hwContext, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val listen = com.lifeos.app.domain.Hotword.shouldListen(
            hwOn, hwModel is com.lifeos.app.data.assistant.HotwordModelState.Ready, mic,
            lifecycleState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED), busy, powerSave = false, batteryPercent = 100, charging = true,
        ) && container.hotword.batteryOk()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { if (listen) container.hotword.start() else container.hotword.stop() }
    }
    val heard by container.hotword.heard.collectAsStateWithLifecycle()
    LaunchedEffect(heard) { if (heard && route != Routes.Assistant) nav.go(Routes.Assistant) }
    val openChat by container.openChat.collectAsStateWithLifecycle()
    LaunchedEffect(openChat, route) {
        val peer = openChat ?: return@LaunchedEffect
        if (route == null || route == Routes.Welcome) return@LaunchedEffect
        container.openChat.value = null
        nav.navigate(Routes.chatThread(peer)) { launchSingleTop = true }
    }
    Box(Modifier.fillMaxSize()) {
        ProfessionBackground(profile.profession)
        NavHost(nav, startDestination = start) {
            composable(Routes.Welcome) {
                val leave = { openAccount: Boolean ->
                    scope.launch { container.prefs.markSignupAsked() }
                    nav.navigate(Tab.Home.route) { popUpTo(Routes.Welcome) { inclusive = true } }
                    if (openAccount) nav.navigate(Routes.Account)
                }
                LaunchedEffect(account) { if (account != null) leave(false) }
                WelcomeScreen(profile, onCreateAccount = { leave(true) }, onLater = { leave(false) })
            }
            composable(Tab.Home.route) {
                val vm: HomeViewModel = viewModel { HomeViewModel(container) }
                val today by vm.state.collectAsStateWithLifecycle()
                val prayer by container.prayer.prefs.collectAsStateWithLifecycle()
                val prayerLine = if (!prayer.onHome) null else {
                    val zone = java.time.ZoneId.of(prayer.place.zone)
                    val (name, at) = remember(prayer, today.now) { com.lifeos.app.domain.PrayerTimes.next(java.time.LocalDateTime.now(zone), prayer.place, prayer.method, prayer.asr) }
                    stringResource(R.string.prayer_home_line, com.lifeos.app.feature.prayer.prayerName(name), com.lifeos.app.domain.MedicineSchedule.format(at.toLocalTime()))
                }
                val homeScope = rememberCoroutineScope()
                HomeScreen(
                    profile,
                    onNavigate = { route ->
                        if (route == Routes.EmergencySelf) homeScope.launch {
                            val me = container.database.familyDao().observeAll().first().firstOrNull()
                            nav.navigate(if (me != null) Routes.emergency(me.id) else Tab.Health.route)
                        } else if (route == Routes.ThingsNotes) {
                            container.openThingsTab.value = com.lifeos.app.feature.things.ThingsTab.Notes
                            nav.go(Tab.Things.route)
                        } else nav.go(route)
                    }, accountName = account?.let { it.name ?: it.email },
                    today = today, onToggle = vm::toggleDose, prayerLine = prayerLine,
                )
            }
            composable(Tab.Health.route) { HealthScreen(container, onScanPrescription = { nav.navigate(Routes.scanFor(com.lifeos.app.domain.DocType.Prescription)) }, onOpenRecords = { nav.navigate(Routes.records(it)) }, onOpenVitals = { nav.navigate(Routes.vitals(it)) }, onOpenAppointments = { nav.navigate(Routes.appointments(it)) }, onOpenVaccines = { nav.navigate(Routes.vaccines(it)) }, onOpenEmergency = { nav.navigate(Routes.emergency(it)) }) }
            composable(Routes.Records, arguments = listOf(navArgument("memberId") { type = NavType.LongType })) { e ->
                RecordsScreen(
                    container, e.arguments!!.getLong("memberId"),
                    onBack = { nav.popBackStack() }, onOpen = { nav.navigate(Routes.record(it)) },
                )
            }
            composable(Routes.Appointments, arguments = listOf(navArgument("memberId") { type = NavType.LongType })) { e ->
                AppointmentsScreen(container, e.arguments!!.getLong("memberId"), onBack = { nav.popBackStack() })
            }
            composable(
                Routes.Vitals,
                arguments = listOf(
                    navArgument("memberId") { type = NavType.LongType },
                    navArgument("type") { type = NavType.StringType; defaultValue = "Sugar" },
                ),
            ) { e ->
                VitalsScreen(
                    container, e.arguments!!.getLong("memberId"), onBack = { nav.popBackStack() },
                    initialType = VitalType.fromName(e.arguments!!.getString("type")) ?: VitalType.Sugar,
                )
            }
            composable(Routes.Emergency, arguments = listOf(navArgument("memberId") { type = NavType.LongType })) { e ->
                EmergencyScreen(container, e.arguments!!.getLong("memberId"), onBack = { nav.popBackStack() })
            }
            composable(Routes.Vaccines, arguments = listOf(navArgument("memberId") { type = NavType.LongType })) { e ->
                val id = e.arguments!!.getLong("memberId")
                VaccinesScreen(container, id, onBack = { nav.popBackStack() }, onGrowth = { nav.navigate(Routes.vitals(id, "Weight")) })
            }
            composable(Routes.Record, arguments = listOf(navArgument("recordId") { type = NavType.LongType })) { e ->
                RecordViewerScreen(container, e.arguments!!.getLong("recordId"), onBack = { nav.popBackStack() })
            }
            composable(Tab.Chat.route) {
                ChatsScreen(container, onOpen = { nav.navigate(Routes.chatThread(it)) }, onNew = { nav.navigate(Routes.ChatNew) }, onAccount = { nav.go(Routes.Account) })
            }
            composable(Routes.ChatThread, arguments = listOf(navArgument("peer") { type = NavType.StringType })) { e ->
                com.lifeos.app.feature.chat.ChatThreadScreen(container, e.arguments!!.getString("peer")!!, onBack = { nav.popBackStack() })
            }
            composable(Routes.ChatNew) {
                com.lifeos.app.feature.chat.NewChatScreen(container, onBack = { nav.popBackStack() }, onOpen = { peer ->
                    nav.popBackStack()
                    nav.navigate(Routes.chatThread(peer))
                }, onNewGroup = { nav.navigate(Routes.ChatGroupNew) })
            }
            composable(Routes.ChatGroupNew) {
                com.lifeos.app.feature.chat.NewGroupScreen(container, onBack = { nav.popBackStack() }, onCreated = { peer ->
                    nav.popBackStack(Tab.Chat.route, inclusive = false)
                    nav.navigate(Routes.chatThread(peer))
                })
            }
            composable(Tab.Things.route) {
                val want by container.openThingsTab.collectAsStateWithLifecycle()
                androidx.compose.runtime.LaunchedEffect(want) { if (want != null) container.openThingsTab.value = null }
                ThingsScreen(container, initialTab = want, onScan = { nav.go(Routes.Scan) }, onOpenAsset = { nav.navigate(Routes.asset(it)) }, onAddAsset = { nav.navigate(Routes.assetEdit(0)) },
                    onOpenBill = { nav.navigate(Routes.bill(it)) }, onAddBill = { nav.navigate(Routes.billEdit(0)) },
                    onOpenDoc = { nav.navigate(Routes.doc(it)) }, onAddDoc = { nav.navigate(Routes.docEdit(0)) }, onOpenMoney = { nav.navigate(Routes.Money) }, onOpenWorth = { nav.navigate(Routes.Worth) },
                    onOpenNote = { id, kind -> nav.navigate(Routes.note(id, kind.name)) })
            }
            composable(Routes.Asset, arguments = listOf(navArgument("assetId") { type = NavType.LongType })) { e ->
                val id = e.arguments!!.getLong("assetId")
                AssetScreen(container, id, onBack = { nav.popBackStack() }, onEdit = { nav.navigate(Routes.assetEdit(id)) }, onOpenFile = { nav.navigate(Routes.thingFile(it)) })
            }
            composable(Routes.AssetEdit, arguments = listOf(navArgument("assetId") { type = NavType.LongType })) { e ->
                val id = e.arguments!!.getLong("assetId")
                AssetEditScreen(container, id, onBack = { nav.popBackStack() }, onSaved = { saved ->
                    nav.popBackStack()
                    if (id == 0L) nav.navigate(Routes.asset(saved))
                })
            }
            composable(Routes.Bill, arguments = listOf(navArgument("billId") { type = NavType.LongType })) { e ->
                val id = e.arguments!!.getLong("billId")
                com.lifeos.app.feature.things.BillScreen(
                    container, id, onBack = { nav.popBackStack() }, onEdit = { nav.navigate(Routes.billEdit(id)) },
                    onOpenBill = { nav.navigate(Routes.bill(it)) }, onOpenFile = { nav.navigate(Routes.thingFile(it)) },
                )
            }
            composable(Routes.BillEdit, arguments = listOf(navArgument("billId") { type = NavType.LongType })) { e ->
                val id = e.arguments!!.getLong("billId")
                com.lifeos.app.feature.things.BillEditScreen(container, id, onBack = { nav.popBackStack() }, onSaved = { saved ->
                    nav.popBackStack()
                    if (id == 0L) nav.navigate(Routes.bill(saved))
                })
            }
            composable(Routes.Doc, arguments = listOf(navArgument("docId") { type = NavType.LongType })) { e ->
                val id = e.arguments!!.getLong("docId")
                com.lifeos.app.feature.things.DocumentScreen(
                    container, id, onBack = { nav.popBackStack() }, onEdit = { nav.navigate(Routes.docEdit(id)) }, onOpenFile = { nav.navigate(Routes.thingFile(it)) },
                )
            }
            composable(Routes.DocEdit, arguments = listOf(navArgument("docId") { type = NavType.LongType })) { e ->
                val id = e.arguments!!.getLong("docId")
                com.lifeos.app.feature.things.DocumentEditScreen(container, id, onBack = { nav.popBackStack() }, onSaved = { saved ->
                    nav.popBackStack()
                    if (id == 0L) nav.navigate(Routes.doc(saved))
                })
            }
            composable(Routes.Worth) {
                com.lifeos.app.feature.things.WorthScreen(container, onBack = { nav.popBackStack() }, onOpenAsset = { nav.navigate(Routes.asset(it)) }, onOpenBills = { nav.popBackStack() })
            }
            composable(Routes.Money) {
                com.lifeos.app.feature.things.MoneyScreen(
                    container, onBack = { nav.popBackStack() }, onAdd = { nav.navigate(Routes.moneyEdit(0, it)) },
                    onOpenEntry = { nav.navigate(Routes.moneyEdit(it)) }, onOpenBill = { nav.navigate(Routes.bill(it)) },
                )
            }
            composable(
                Routes.MoneyEdit,
                arguments = listOf(navArgument("entryId") { type = NavType.LongType }, navArgument("income") { type = NavType.BoolType; defaultValue = false }),
            ) { e ->
                com.lifeos.app.feature.things.MoneyEditScreen(container, e.arguments!!.getLong("entryId"), e.arguments!!.getBoolean("income"), onBack = { nav.popBackStack() })
            }
            composable(Routes.ThingFile, arguments = listOf(navArgument("fileId") { type = NavType.LongType })) { e ->
                ThingFileScreen(container, e.arguments!!.getLong("fileId"), onBack = { nav.popBackStack() })
            }
            composable(Routes.Note, arguments = listOf(navArgument("noteId") { type = NavType.LongType }, navArgument("kind") { type = NavType.StringType; defaultValue = "Text" })) { e ->
                val id = e.arguments!!.getLong("noteId")
                com.lifeos.app.feature.things.NoteScreen(
                    container, id, com.lifeos.app.domain.NoteKind.fromName(e.arguments!!.getString("kind")), onBack = { nav.popBackStack() },
                    onCreated = { newId -> nav.popBackStack(); nav.navigate(Routes.note(newId, "Voice")) },
                )
            }
            composable(Routes.Calendar) { com.lifeos.app.feature.calendar.CalendarScreen(container, onBack = { nav.popBackStack() }, onOpen = { nav.go(it) }) }
            composable(
                Routes.Reminder,
                arguments = listOf(
                    androidx.navigation.navArgument("id") { type = androidx.navigation.NavType.LongType; defaultValue = 0L },
                    androidx.navigation.navArgument("date") { nullable = true; defaultValue = null },
                ),
            ) { e ->
                com.lifeos.app.feature.reminders.ReminderEditScreen(container, e.arguments?.getLong("id") ?: 0L, e.arguments?.getString("date"), onBack = { nav.popBackStack() })
            }
            composable(Routes.Tool, arguments = listOf(navArgument("kind") { type = NavType.StringType })) { e ->
                val kind = com.lifeos.app.domain.ToolKind.entries.firstOrNull { it.name == e.arguments?.getString("kind") } ?: com.lifeos.app.domain.ToolKind.Tasks
                com.lifeos.app.feature.tools.ToolScreen(container, kind, onBack = { nav.popBackStack() })
            }
            composable(Routes.Tools) { com.lifeos.app.feature.tools.ToolsHubScreen(onBack = { nav.popBackStack() }, onOpen = { nav.go(it) }) }
            composable(Routes.Consult) { com.lifeos.app.feature.call.ConsultScreen(container, onBack = { nav.popBackStack() }) }
            composable(Routes.Prayer) { com.lifeos.app.feature.prayer.PrayerScreen(container, onBack = { nav.popBackStack() }) }
            composable(Routes.ScanFor, arguments = listOf(androidx.navigation.navArgument("type") { nullable = true; defaultValue = null })) { e ->
                val type = e.arguments?.getString("type")?.let { t -> com.lifeos.app.domain.DocType.entries.firstOrNull { it.name == t } }
                ScanScreen(container, onBack = { nav.popBackStack() }, type = type)
            }
            composable(Routes.Settings) { SettingsScreen(container, profile, onBack = { nav.popBackStack() }, onAccount = { nav.go(Routes.Account) }, onBackup = { nav.navigate(Routes.Backup) }, onPrayer = { nav.navigate(Routes.Prayer) }) }
            composable(Routes.Backup) { com.lifeos.app.feature.settings.BackupScreen(container, onBack = { nav.popBackStack() }) }
            composable(Routes.Account) { AccountScreen(container, onBack = { nav.popBackStack() }) }
            composable(Routes.Assistant) {
                AssistantScreen(container, onClose = { nav.popBackStack() }) { route ->
                    if (route == Tab.Things.route) container.openThingsTab.value = com.lifeos.app.feature.things.ThingsTab.Bills
                    nav.popBackStack()
                    nav.go(route)
                }
            }
        }
        if (route !in fullScreen) {
            Box(Modifier.align(Alignment.BottomCenter)) {
                BottomBar(profile.profession, route, onTab = { nav.go(it) }, onAssistant = { nav.navigate(Routes.Assistant) })
            }
        }
    }
}

private fun NavHostController.go(route: String) {
    if (route in fullScreen) { navigate(route); return }
    navigate(route) {
        popUpTo(Tab.Home.route) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

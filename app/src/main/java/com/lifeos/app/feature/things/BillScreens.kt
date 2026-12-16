package com.lifeos.app.feature.things

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifeos.app.AppContainer
import com.lifeos.app.R
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.data.db.Bill
import com.lifeos.app.data.db.ThingFile
import com.lifeos.app.data.reminders.due
import com.lifeos.app.domain.BillKind
import com.lifeos.app.domain.BillStatus
import com.lifeos.app.domain.Bills
import com.lifeos.app.domain.MedicalRecords
import com.lifeos.app.domain.Rupees
import com.lifeos.app.domain.ScanDates
import com.lifeos.app.domain.ScanReview
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

const val OWNER_BILL = "bill"

class BillsViewModel(container: AppContainer) : ViewModel() {
    val unpaid: StateFlow<List<Bill>?> = container.database.billDao().observeUnpaid().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val paid: StateFlow<List<Bill>> = container.database.billDao().observePaid(12).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@OptIn(ExperimentalCoroutinesApi::class)
class BillViewModel(private val container: AppContainer, private val billId: Long) : ViewModel() {
    val bill: StateFlow<Bill?> = container.database.billDao().observe(billId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val history: StateFlow<List<Bill>> = container.database.billDao().observe(billId).filterNotNull()
        .flatMapLatest { container.database.billDao().observeHistory(it.title, it.reference, it.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val files = Attachments(container, OWNER_BILL, billId, viewModelScope)
    fun markPaid() = viewModelScope.launch { container.billReminders.markPaid(billId) }
    fun markUnpaid() = viewModelScope.launch { container.billReminders.markUnpaid(billId) }
    fun delete(onDone: () -> Unit) = files.deleteAll { container.database.billDao().delete(billId); onDone() }
}

class BillEditViewModel(private val container: AppContainer, private val billId: Long) : ViewModel() {
    val loaded = MutableStateFlow<Bill?>(null)
    val problem = MutableStateFlow<Bills.BillProblem?>(null)

    init { if (billId != 0L) viewModelScope.launch { loaded.value = container.database.billDao().get(billId) } }

    fun save(kind: BillKind, title: String, reference: String, amount: String, afterDue: String, due: String, remind: Int, repeat: Boolean, note: String, onDone: (Long) -> Unit) {
        Bills.check(title, amount, afterDue, due)?.let { problem.value = it; return }
        problem.value = null
        viewModelScope.launch {
            val base = loaded.value ?: Bill(kind = kind.name, title = "", dueDate = "", addedAtMillis = System.currentTimeMillis())
            val b = base.copy(
                kind = kind.name, title = title.trim(), reference = reference.trim(), amount = Rupees.parse(amount), amountAfterDue = Rupees.parse(afterDue),
                dueDate = ScanReview.parseDate(due)!!.toString(), remindDaysBefore = remind, repeatMonthly = repeat, note = note.trim(),
            )
            val id = if (billId == 0L) container.database.billDao().insert(b) else { container.database.billDao().update(b); billId }
            onDone(id)
        }
    }
}

private val shortDay = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

@Composable
fun BillsTab(container: AppContainer, onOpen: (Long) -> Unit, onAdd: () -> Unit) {
    val vm: BillsViewModel = viewModel { BillsViewModel(container) }
    val unpaid by vm.unpaid.collectAsStateWithLifecycle()
    val paid by vm.paid.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    if (unpaid != null && unpaid!!.isEmpty() && paid.isEmpty()) {
        GlassCard { Text(stringResource(R.string.bills_empty), color = LifeColors.TextMuted, fontSize = 13.sp, lineHeight = 18.sp) }
    }
    unpaid.orEmpty().forEach { BillRow(it) { onOpen(it.id) } }
    Text(
        stringResource(R.string.add_bill), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 14.sp,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onAdd).padding(vertical = 8.dp),
    )
    if (paid.isNotEmpty()) {
        SectionLabel(stringResource(R.string.paid_history))
        paid.forEach { BillRow(it) { onOpen(it.id) } }
    }
}

@Composable
fun BillRow(b: Bill, onClick: () -> Unit) {
    val kind = BillKind.fromName(b.kind)
    val (bg, fg) = billTagColors(kind)
    val today = LocalDate.now()
    val status = Bills.status(b.due(), b.paidDate != null, today)
    val sub = when (status) {
        BillStatus.Paid -> stringResource(R.string.paid_on, LocalDate.parse(b.paidDate).format(shortDay))
        BillStatus.Overdue -> Bills.daysBetween(b.due(), today).toInt().let { pluralStringResource(R.plurals.bill_overdue_days, it, it) }
        BillStatus.DueToday -> stringResource(R.string.bill_due_today)
        else -> stringResource(R.string.due_on, b.due().format(shortDay))
    }
    val subColor = when (status) {
        BillStatus.Overdue -> Color(0xFFFCA5A5)
        BillStatus.DueToday, BillStatus.DueSoon -> Color(0xFFFCD34D)
        else -> LifeColors.TextMuted
    }
    val amount = if (status == BillStatus.Paid) b.paidAmount ?: b.amount else Bills.payable(b.amount, b.amountAfterDue, b.due(), today)
    GlassCard(onClick = onClick, radius = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(52.dp).height(40.dp).clip(RoundedCornerShape(12.dp)).background(bg), contentAlignment = Alignment.Center) {
                Text(kind.tag, color = fg, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(billTitle(b), color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(sub, color = subColor, fontSize = 12.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(amount?.let(Rupees::full) ?: "—", color = if (status == BillStatus.Paid) LifeColors.Text else Color(0xFFFCD34D), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                if (status == BillStatus.Paid) Text(stringResource(R.string.paid), color = Color(0xFF86EFAC), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun billTitle(b: Bill): String {
    val kind = stringResource(BillKind.fromName(b.kind).label())
    return if (b.title.equals(kind, ignoreCase = true) || b.title.isBlank()) kind else "$kind · ${b.title}"
}

fun billTagColors(kind: BillKind): Pair<Color, Color> = when (kind) {
    BillKind.Electricity -> Color(0x2EFBBF24) to Color(0xFFFCD34D)
    BillKind.Gas -> Color(0x2EFB923C) to Color(0xFFFDBA74)
    BillKind.Internet, BillKind.Phone -> Color(0x2E38BDF8) to Color(0xFF7DD3FC)
    BillKind.Water -> Color(0x2E4ADE80) to Color(0xFF86EFAC)
    BillKind.Rent, BillKind.Committee -> Color(0x2EA78BFA) to Color(0xFFC4B5FD)
    BillKind.SchoolFee -> Color(0x33818CF8) to Color(0xFFA5B4FC)
    BillKind.Other -> Color(0x2E94A3B8) to Color(0xFFCBD5E1)
}

fun BillKind.label() = billLabel(this)

fun billLabel(k: BillKind) = when (k) {
    BillKind.Electricity -> R.string.bill_electricity
    BillKind.Gas -> R.string.bill_gas
    BillKind.Water -> R.string.bill_water
    BillKind.Internet -> R.string.bill_internet
    BillKind.Phone -> R.string.bill_phone
    BillKind.Rent -> R.string.bill_rent
    BillKind.SchoolFee -> R.string.bill_school
    BillKind.Committee -> R.string.bill_committee
    BillKind.Other -> R.string.kind_other
}

/** One bill: what to pay and by when, paid / not paid, its photo, and earlier bills of the same account. */
@Composable
fun BillScreen(container: AppContainer, billId: Long, onBack: () -> Unit, onEdit: () -> Unit, onOpenBill: (Long) -> Unit, onOpenFile: (Long) -> Unit) {
    val vm: BillViewModel = viewModel(key = "bill-$billId") { BillViewModel(container, billId) }
    val bill by vm.bill.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val files by vm.files.list.collectAsStateWithLifecycle()
    val problem by vm.files.problem.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val p = LocalProfession.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { vm.files.attach(context, it) }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val b = bill
        Header(b?.let { billTitle(it) } ?: "", onBack, stringResource(R.string.edit), p.accent, onEdit)
        if (b == null) return@Column
        val today = LocalDate.now()
        val status = Bills.status(b.due(), b.paidDate != null, today)
        GlassCard(strong = true) {
            val payable = Bills.payable(b.amount, b.amountAfterDue, b.due(), today)
            Text(
                if (status == BillStatus.Paid) (b.paidAmount ?: b.amount)?.let(Rupees::full) ?: "—" else payable?.let(Rupees::full) ?: "—",
                color = LifeColors.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold,
            )
            Text(
                when (status) {
                    BillStatus.Paid -> stringResource(R.string.paid_on, ScanDates.format(LocalDate.parse(b.paidDate)))
                    BillStatus.Overdue -> Bills.daysBetween(b.due(), today).toInt().let { pluralStringResource(R.plurals.bill_overdue_days, it, it) }
                    BillStatus.DueToday -> stringResource(R.string.bill_due_today)
                    else -> Bills.daysBetween(today, b.due()).toInt().let { pluralStringResource(R.plurals.bill_due_in, it, it, ScanDates.format(b.due())) }
                },
                color = if (status == BillStatus.Paid) Color(0xFF86EFAC) else if (status == BillStatus.Overdue) Color(0xFFFCA5A5) else Color(0xFFFCD34D), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            listOf(
                R.string.sf_reference to b.reference.ifBlank { null },
                R.string.sf_due_date to ScanDates.format(b.due()),
                R.string.sf_amount to b.amount?.let(Rupees::full),
                R.string.sf_after_due to b.amountAfterDue?.let(Rupees::full),
                R.string.billing_month to b.month?.let { java.time.YearMonth.parse(it).format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)) },
                R.string.asset_note to b.note.ifBlank { null },
            ).filter { it.second != null }.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(stringResource(label), color = LifeColors.TextMuted, fontSize = 13.sp, modifier = Modifier.weight(0.45f))
                    Text(value!!, color = LifeColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.55f))
                }
            }
            if (b.repeatMonthly) Text(stringResource(R.string.repeats_monthly), color = LifeColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
        if (status == BillStatus.Paid) {
            Text(stringResource(R.string.mark_unpaid), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.clickable { vm.markUnpaid() }.padding(vertical = 6.dp))
        } else {
            Box(
                Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(p.accent, p.accent2))).clickable { vm.markPaid() },
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.mark_paid), color = Color(0xFF071018), fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        }
        GlassCard {
            SectionLabel(stringResource(R.string.photos_documents))
            files.forEach { f ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpenFile(f.id) }.padding(vertical = 8.dp)) {
                    Text(if (MedicalRecords.isPdf(f.mimeType)) "PDF" else "IMG", color = p.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 10.dp))
                    Text(f.title, color = LifeColors.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(
                stringResource(R.string.add_photo_document), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { pick.launch(MedicalRecords.PICKER_TYPES) }.padding(vertical = 8.dp),
            )
            problem?.let { Text(stringResource(it), color = LifeColors.Danger, fontSize = 13.sp) }
        }
        if (history.isNotEmpty()) {
            SectionLabel(stringResource(R.string.earlier_bills))
            history.forEach { BillRow(it) { onOpenBill(it.id) } }
        }
        Text(
            stringResource(R.string.delete_bill), color = LifeColors.Danger, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { confirmDelete = true }.padding(vertical = 8.dp),
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_bill_q)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete(onBack) }) { Text(stringResource(R.string.delete), color = LifeColors.Danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Add ([billId] 0) or edit a bill. */
@Composable
fun BillEditScreen(container: AppContainer, billId: Long, onBack: () -> Unit, onSaved: (Long) -> Unit) {
    val vm: BillEditViewModel = viewModel(key = "bill-edit-$billId") { BillEditViewModel(container, billId) }
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    var kind by rememberSaveable { mutableStateOf(BillKind.Electricity) }
    var title by rememberSaveable { mutableStateOf("") }
    var reference by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var afterDue by rememberSaveable { mutableStateOf("") }
    var due by rememberSaveable { mutableStateOf("") }
    var remind by rememberSaveable { mutableIntStateOf(Bills.DEFAULT_REMIND) }
    var repeat by rememberSaveable { mutableStateOf(true) }
    var note by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(loaded) {
        loaded?.let { b ->
            kind = BillKind.fromName(b.kind); title = b.title; reference = b.reference; amount = b.amount?.toString().orEmpty()
            afterDue = b.amountAfterDue?.toString().orEmpty(); due = ScanDates.format(b.due()); remind = b.remindDaysBefore; repeat = b.repeatMonthly; note = b.note
        }
    }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Header(stringResource(if (billId == 0L) R.string.add_bill_title else R.string.edit_bill), onBack)
        Chips(BillKind.entries, kind, { stringResource(it.label()) }) { kind = it }
        val err = problem
        OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.bill_name_hint)) }, singleLine = true, isError = err == Bills.BillProblem.NameMissing, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(reference, { reference = it }, label = { Text(stringResource(R.string.sf_reference)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(amount, { amount = it }, label = { Text(stringResource(R.string.sf_amount)) }, singleLine = true, isError = err == Bills.BillProblem.BadAmount, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(afterDue, { afterDue = it }, label = { Text(stringResource(R.string.bill_after_due_hint)) }, singleLine = true, isError = err == Bills.BillProblem.BadAmount, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(due, { due = it }, label = { Text(stringResource(R.string.sf_due_date)) }, singleLine = true, isError = err == Bills.BillProblem.DueMissing || err == Bills.BillProblem.BadDate, modifier = Modifier.fillMaxWidth())
        Text(stringResource(R.string.remind_me), color = LifeColors.TextMuted, fontSize = 12.sp)
        Chips(Bills.REMIND_OPTIONS, remind, { if (it == 0) stringResource(R.string.on_the_day) else stringResource(R.string.days_before, it) }) { remind = it }
        Row(Modifier.fillMaxWidth().clickable { repeat = !repeat }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(repeat, { repeat = it }, colors = CheckboxDefaults.colors(checkedColor = p.accent, checkmarkColor = Color(0xFF071018), uncheckedColor = LifeColors.TextMuted))
            Text(stringResource(R.string.repeat_monthly), color = LifeColors.Text, fontSize = 13.sp)
        }
        OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.asset_note)) }, modifier = Modifier.fillMaxWidth())
        err?.let {
            Text(
                stringResource(when (it) { Bills.BillProblem.NameMissing -> R.string.err_name; Bills.BillProblem.BadAmount -> R.string.err_value; else -> R.string.err_date }),
                color = LifeColors.Danger, fontSize = 13.sp,
            )
        }
        Box(
            Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(p.accent, p.accent2)))
                .clickable { vm.save(kind, title, reference, amount, afterDue, due, remind, repeat, note, onSaved) },
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(R.string.save), color = Color(0xFF071018), fontSize = 15.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
internal fun <T> Chips(items: List<T>, selected: T, label: @Composable (T) -> String, onPick: (T) -> Unit) {
    val p = LocalProfession.current
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { k ->
            val on = k == selected
            Text(
                label(k), color = if (on) Color(0xFF071018) else LifeColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(CircleShape).background(if (on) p.accent else Color(0x0FFFFFFF)).border(1.dp, if (on) p.accent else LifeColors.GlassBorder, CircleShape)
                    .clickable { onPick(k) }.padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

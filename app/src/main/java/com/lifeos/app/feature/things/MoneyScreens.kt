package com.lifeos.app.feature.things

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.data.db.Bill
import com.lifeos.app.data.db.MoneyEntry
import com.lifeos.app.domain.Money
import com.lifeos.app.domain.MoneyCategory
import com.lifeos.app.domain.MoneyLine
import com.lifeos.app.domain.MonthSummary
import com.lifeos.app.domain.Rupees
import com.lifeos.app.domain.ScanDates
import com.lifeos.app.domain.ScanReview
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Paid bills count as spending under "Bills", on the day they were paid. */
fun Bill.asMoneyLine(): MoneyLine? {
    val paid = paidDate ?: return null
    val amount = paidAmount ?: amount ?: return null
    return MoneyLine(LocalDate.parse(paid), amount, MoneyCategory.Bills, title, billId = id)
}

fun MoneyEntry.asMoneyLine() = MoneyLine(LocalDate.parse(date), amount, MoneyCategory.fromName(category, income), note, manualId = id)

@OptIn(ExperimentalCoroutinesApi::class)
class MoneyViewModel(private val container: AppContainer, start: YearMonth = YearMonth.now()) : ViewModel() {
    val month = MutableStateFlow(start)
    val summary: StateFlow<MonthSummary?> = month.flatMapLatest { m ->
        val from = m.minusMonths(1).atDay(1).toString()
        val to = m.atEndOfMonth().toString()
        combine(container.database.moneyDao().observeBetween(from, to), container.database.billDao().observePaidBetween(from, to)) { entries, bills ->
            val lines = entries.map { it.asMoneyLine() } + bills.mapNotNull { it.asMoneyLine() }
            val before = lines.filter { !it.income && YearMonth.from(it.date) == m.minusMonths(1) }.sumOf { it.amount }
            Money.summary(m, lines, before)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun previous() { month.value = month.value.minusMonths(1) }
    fun next() { if (month.value < YearMonth.now()) month.value = month.value.plusMonths(1) }
}

class MoneyEditViewModel(private val container: AppContainer, private val entryId: Long) : ViewModel() {
    val loaded = MutableStateFlow<MoneyEntry?>(null)
    val problem = MutableStateFlow<Money.MoneyProblem?>(null)

    init { if (entryId != 0L) viewModelScope.launch { loaded.value = container.database.moneyDao().get(entryId) } }

    fun save(income: Boolean, amount: String, category: MoneyCategory, note: String, date: String, onDone: () -> Unit) {
        val today = LocalDate.now()
        Money.check(amount, date, today)?.let { problem.value = it; return }
        problem.value = null
        viewModelScope.launch {
            val base = loaded.value ?: MoneyEntry(income = income, amount = 0, category = category.name, date = today.toString(), addedAtMillis = System.currentTimeMillis())
            val e = base.copy(income = income, amount = Rupees.parse(amount)!!, category = category.name, note = note.trim(), date = (ScanReview.parseDate(date) ?: today).toString())
            if (entryId == 0L) container.database.moneyDao().insert(e) else container.database.moneyDao().update(e)
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) = viewModelScope.launch { container.database.moneyDao().delete(entryId); onDone() }
}

private val monthName = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val dayName = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val green = Color(0xFF86EFAC)
private val red = Color(0xFFFCA5A5)

/** "This month" card on Things: spent and income so far; opens the money screen. */
@Composable
fun MoneyCard(container: AppContainer, onOpen: () -> Unit) {
    val vm: MoneyViewModel = viewModel(key = "money-card") { MoneyViewModel(container) }
    val s by vm.summary.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    GlassCard(onClick = onOpen, radius = 20.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.money_this_month), color = LifeColors.TextMuted, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.money_spent_x, Rupees.short(s?.spent ?: 0)), color = LifeColors.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    if ((s?.income ?: 0) > 0) Text(stringResource(R.string.money_income_x, Rupees.short(s!!.income)), color = green, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Text(stringResource(R.string.open), color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun MoneyScreen(container: AppContainer, onBack: () -> Unit, onAdd: (income: Boolean) -> Unit, onOpenEntry: (Long) -> Unit, onOpenBill: (Long) -> Unit, start: YearMonth = YearMonth.now()) {
    val vm: MoneyViewModel = viewModel(key = "money") { MoneyViewModel(container, start) }
    val month by vm.month.collectAsStateWithLifecycle()
    val s by vm.summary.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Header(stringResource(R.string.money), onBack)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = LifeColors.Text, fontSize = 26.sp, modifier = Modifier.clip(CircleShape).clickable { vm.previous() }.padding(horizontal = 14.dp))
            Text(month.format(monthName), color = LifeColors.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            val canNext = month < YearMonth.now()
            Text("›", color = if (canNext) LifeColors.Text else LifeColors.TextMuted.copy(alpha = 0.3f), fontSize = 26.sp, modifier = Modifier.clip(CircleShape).clickable(enabled = canNext) { vm.next() }.padding(horizontal = 14.dp))
        }
        val sum = s ?: return@Column
        GlassCard(strong = true) {
            Text(stringResource(R.string.money_spent), color = LifeColors.TextMuted, fontSize = 12.sp)
            Text(Rupees.full(sum.spent), color = LifeColors.Text, fontFamily = Sora, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Column {
                    Text(stringResource(R.string.money_income), color = LifeColors.TextMuted, fontSize = 12.sp)
                    Text(Rupees.full(sum.income), color = green, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Column {
                    Text(stringResource(R.string.money_left), color = LifeColors.TextMuted, fontSize = 12.sp)
                    Text((if (sum.left < 0) "−" else "") + Rupees.full(kotlin.math.abs(sum.left)), color = if (sum.left < 0) red else LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
            Money.change(sum.spent, sum.spentBefore)?.let { c ->
                Text(
                    when { c > 0 -> stringResource(R.string.money_more_than_last, c); c < 0 -> stringResource(R.string.money_less_than_last, -c); else -> stringResource(R.string.money_same_as_last) },
                    color = LifeColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill(stringResource(R.string.money_add_expense), true, Modifier.weight(1f)) { onAdd(false) }
            Pill(stringResource(R.string.money_add_income), false, Modifier.weight(1f)) { onAdd(true) }
        }
        if (sum.byCategory.isNotEmpty()) {
            GlassCard {
                SectionLabel(stringResource(R.string.money_where))
                sum.byCategory.forEach { (c, v) ->
                    Column(Modifier.padding(vertical = 5.dp)) {
                        Row {
                            Text(stringResource(c.label()), color = LifeColors.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            Text(Rupees.full(v), color = LifeColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(5.dp))
                        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x14FFFFFF))) {
                            Box(Modifier.fillMaxWidth(Money.share(v, sum.spent)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(p.accent))
                        }
                    }
                }
            }
        }
        if (sum.days.isEmpty()) {
            GlassCard { Text(stringResource(R.string.money_empty), color = LifeColors.TextMuted, fontSize = 13.sp, lineHeight = 18.sp) }
        }
        sum.days.forEach { (day, lines) ->
            SectionLabel(day.format(dayName))
            GlassCard(radius = 18.dp) {
                lines.forEach { l ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .clickable { l.manualId?.let(onOpenEntry) ?: l.billId?.let(onOpenBill) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(l.label.ifBlank { stringResource(l.category.label()) }, color = LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (l.label.isNotBlank()) Text(stringResource(l.category.label()), color = LifeColors.TextMuted, fontSize = 12.sp)
                        }
                        Text(if (l.income) "+ " + Rupees.full(l.amount) else Rupees.full(l.amount), color = if (l.income) green else LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun Pill(text: String, filled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalProfession.current
    Box(
        modifier.height(46.dp).clip(RoundedCornerShape(16.dp))
            .then(if (filled) Modifier.background(Brush.linearGradient(listOf(p.accent, p.accent2))) else Modifier.background(Color(0x0FFFFFFF)).border(1.dp, LifeColors.GlassBorder, RoundedCornerShape(16.dp)))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (filled) Color(0xFF071018) else LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
}

/** Add ([entryId] 0) or edit an expense or income. */
@Composable
fun MoneyEditScreen(container: AppContainer, entryId: Long, startIncome: Boolean, onBack: () -> Unit) {
    val vm: MoneyEditViewModel = viewModel(key = "money-edit-$entryId-$startIncome") { MoneyEditViewModel(container, entryId) }
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    var income by rememberSaveable { mutableStateOf(startIncome) }
    var amount by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(if (startIncome) MoneyCategory.Salary else MoneyCategory.Grocery) }
    var note by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(ScanDates.format(LocalDate.now())) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(loaded) {
        loaded?.let { e ->
            income = e.income; amount = e.amount.toString(); category = MoneyCategory.fromName(e.category, e.income); note = e.note; date = ScanDates.format(LocalDate.parse(e.date))
        }
    }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Header(stringResource(if (entryId != 0L) R.string.money_edit else if (income) R.string.money_add_income_title else R.string.money_add_expense_title), onBack)
        Chips(listOf(false, true), income, { stringResource(if (it) R.string.money_income else R.string.money_expense) }) {
            if (it != income) { income = it; category = MoneyCategory.of(it).first() }
        }
        val err = problem
        OutlinedTextField(amount, { amount = it }, label = { Text(stringResource(R.string.money_amount_hint)) }, singleLine = true, isError = err == Money.MoneyProblem.BadAmount, modifier = Modifier.fillMaxWidth())
        Text(stringResource(R.string.money_category), color = LifeColors.TextMuted, fontSize = 12.sp)
        Chips(MoneyCategory.of(income), category, { stringResource(it.label()) }) { category = it }
        OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.money_note_hint)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(date, { date = it }, label = { Text(stringResource(R.string.sf_date)) }, singleLine = true, isError = err == Money.MoneyProblem.BadDate || err == Money.MoneyProblem.FutureDate, modifier = Modifier.fillMaxWidth())
        err?.let {
            Text(
                stringResource(when (it) { Money.MoneyProblem.BadAmount -> R.string.money_err_amount; Money.MoneyProblem.BadDate -> R.string.err_date; Money.MoneyProblem.FutureDate -> R.string.money_err_future }),
                color = LifeColors.Danger, fontSize = 13.sp,
            )
        }
        Box(
            Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(p.accent, p.accent2)))
                .clickable { vm.save(income, amount, category, note, date, onBack) },
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(R.string.save), color = Color(0xFF071018), fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        if (entryId != 0L) {
            Text(
                stringResource(R.string.delete), color = LifeColors.Danger, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { confirmDelete = true }.padding(vertical = 8.dp),
            )
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.money_delete_q)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete(onBack) }) { Text(stringResource(R.string.delete), color = LifeColors.Danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

fun MoneyCategory.label() = when (this) {
    MoneyCategory.Grocery -> R.string.mc_grocery
    MoneyCategory.Food -> R.string.mc_food
    MoneyCategory.Transport -> R.string.mc_transport
    MoneyCategory.Bills -> R.string.bills
    MoneyCategory.Health -> R.string.mc_health
    MoneyCategory.Education -> R.string.mc_education
    MoneyCategory.Shopping -> R.string.mc_shopping
    MoneyCategory.Rent -> R.string.bill_rent
    MoneyCategory.Family -> R.string.mc_family
    MoneyCategory.OtherExpense, MoneyCategory.OtherIncome -> R.string.kind_other
    MoneyCategory.Salary -> R.string.mc_salary
    MoneyCategory.Business -> R.string.mc_business
    MoneyCategory.RentIncome -> R.string.mc_rent_income
    MoneyCategory.Gift -> R.string.mc_gift
}

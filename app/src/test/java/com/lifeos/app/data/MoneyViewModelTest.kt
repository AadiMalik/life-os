package com.lifeos.app.data

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.AppContainer
import com.lifeos.app.data.db.Bill
import com.lifeos.app.data.db.MoneyEntry
import com.lifeos.app.domain.MoneyCategory
import com.lifeos.app.feature.things.MoneyEditViewModel
import com.lifeos.app.feature.things.MoneyViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.LocalDate
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
class MoneyViewModelTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var container: AppContainer
    private val dec = YearMonth.of(2026, 12)

    @Before fun setUp() { container = AppContainer(app, encryptDatabase = false) }

    private fun waitFor(done: () -> Boolean) {
        repeat(200) {
            shadowOf(Looper.getMainLooper()).idle()
            if (done()) return
            Thread.sleep(20)
        }
    }

    @Test fun paidBillsCountAsSpendingAndLastMonthIsCompared() = runBlocking {
        container.database.moneyDao().insert(MoneyEntry(income = false, amount = 8_000, category = "Grocery", date = "2026-12-03", addedAtMillis = 0))
        container.database.moneyDao().insert(MoneyEntry(income = true, amount = 100_000, category = "Salary", date = "2026-12-01", addedAtMillis = 0))
        container.database.moneyDao().insert(MoneyEntry(income = false, amount = 10_000, category = "Rent", date = "2026-11-05", addedAtMillis = 0))
        container.database.billDao().insert(Bill(kind = "Gas", title = "SNGPL", amount = 2_180, dueDate = "2026-12-22", paidDate = "2026-12-10", paidAmount = 2_180, addedAtMillis = 0))
        container.database.billDao().insert(Bill(kind = "Gas", title = "SNGPL", amount = 2_000, dueDate = "2027-01-22", addedAtMillis = 0)) // unpaid: not spending
        val vm = MoneyViewModel(container, dec)
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch { vm.summary.collect {} }
        waitFor { vm.summary.value?.spent == 10_180L }
        val s = vm.summary.value!!
        assertEquals(10_180L to 100_000L, s.spent to s.income)
        assertEquals(10_000L, s.spentBefore)
        assertEquals(listOf(MoneyCategory.Grocery, MoneyCategory.Bills), s.byCategory.map { it.first })
        job.cancel()
    }

    @Test fun editSavesAndRejectsBadAmounts() = runBlocking {
        val vm = MoneyEditViewModel(container, 0)
        var done = false
        vm.save(false, "abc", MoneyCategory.Food, "", "", onDone = { done = true })
        assertEquals(com.lifeos.app.domain.Money.MoneyProblem.BadAmount, vm.problem.value)
        vm.save(false, "1.5k", MoneyCategory.Food, " Lunch ", "", onDone = { done = true })
        waitFor { done }
        val today = LocalDate.now().toString()
        val e = container.database.moneyDao().observeBetween(today, today).filterNotNull().first().single()
        assertEquals(listOf<Any>(1_500L, "Food", "Lunch", false), listOf(e.amount, e.category, e.note, e.income))
    }
}

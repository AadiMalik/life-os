package com.lifeos.app.data

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.AppContainer
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.domain.DocType
import com.lifeos.app.domain.MedDraft
import com.lifeos.app.domain.ReviewDraft
import com.lifeos.app.feature.scan.ScanStep
import com.lifeos.app.feature.scan.ScanViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ScanSaveTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var container: AppContainer
    private lateinit var vm: ScanViewModel
    private var ammi = 0L
    private val page = Bitmap.createBitmap(40, 60, Bitmap.Config.ARGB_8888)

    @Before fun setUp() = runBlocking {
        container = AppContainer(app, encryptDatabase = false)
        ammi = container.database.familyDao().insert(FamilyMember(name = "Ammi", relation = "Mother"))
        vm = ScanViewModel(app, container)
    }

    private fun waitFor(done: () -> Boolean) {
        repeat(200) {
            shadowOf(Looper.getMainLooper()).idle()
            if (done()) return
            Thread.sleep(20)
        }
    }

    private fun rx(checked: Boolean) = ScanStep.Review(
        page, DocType.Prescription,
        ReviewDraft.Prescription("Dr. Ali", listOf(MedDraft("Metformin", "500mg", "20:00, 8", "After food"), MedDraft("Skip me", "", "", "", include = false)), checked = checked),
        ammi,
    )

    @Test fun nothingIsSavedUntilTheDosesAreConfirmed() = runBlocking {
        vm.show(rx(checked = false))
        vm.save()
        waitFor { false }
        assertTrue(vm.step.value is ScanStep.Review)
        assertTrue(container.database.medicineDao().observeForMember(ammi).first().isEmpty())
    }

    @Test fun confirmedPrescriptionAddsMedicinesAndThePhoto() = runBlocking {
        vm.show(rx(checked = true))
        vm.save()
        waitFor { vm.step.value is ScanStep.Saved }
        assertEquals(ScanStep.Saved(DocType.Prescription, 1, true), vm.step.value)
        val meds = container.database.medicineDao().observeForMember(ammi).first()
        assertEquals(listOf("Metformin" to "08:00,20:00"), meds.map { it.name to it.times })
        val rec = container.database.recordDao().observeForMember(ammi).first().single()
        assertEquals("Prescription · Dr. Ali", rec.title)
        assertEquals("Prescription", rec.kind)
    }

    @Test fun reportGoesToTheMedicalRecord() = runBlocking {
        vm.show(ScanStep.Review(page, DocType.Report, ReviewDraft.Report("CBC", "10-12-2026"), ammi))
        vm.save()
        waitFor { vm.step.value is ScanStep.Saved }
        val rec = container.database.recordDao().observeForMember(ammi).first().single()
        assertEquals("CBC" to "2026-12-10", rec.title to rec.date)
    }

    @Test fun billIsSavedWithItsPhoto() = runBlocking {
        vm.show(ScanStep.Review(page, DocType.Bill, ReviewDraft.Bill("LESCO", "07 11234", "Rs 7,450", "18 Dec 2026", "8195", com.lifeos.app.domain.BillKind.Electricity), null))
        vm.save()
        waitFor { vm.step.value is ScanStep.Saved }
        val saved = vm.step.value as ScanStep.Saved
        val bill = container.database.billDao().get(saved.billId!!)!!
        assertEquals(listOf("Electricity", "LESCO", "2026-12-18"), listOf(bill.kind, bill.title, bill.dueDate))
        assertEquals(7450L to 8195L, bill.amount to bill.amountAfterDue)
        assertTrue(bill.repeatMonthly)
        assertEquals(1, container.database.thingFileDao().filesFor("bill", bill.id).size)
    }

    @Test fun billWithoutDueDateIsNotSaved() = runBlocking {
        vm.show(ScanStep.Review(page, DocType.Bill, ReviewDraft.Bill("LESCO", "", "7450", "", ""), null))
        vm.save()
        waitFor { false }
        assertTrue(vm.step.value is ScanStep.Review)
        assertTrue(container.database.billDao().unpaid().isEmpty())
    }

    @Test fun documentIsSavedWithItsPhoto() = runBlocking {
        vm.show(ScanStep.Review(page, DocType.Document, ReviewDraft.Document("Passport", "AB1234567", "Ayesha Khan", "12.03.2031", com.lifeos.app.domain.DocKind.Passport, "13.03.2021"), null))
        vm.save()
        waitFor { vm.step.value is ScanStep.Saved }
        val d = container.database.documentDao().get((vm.step.value as ScanStep.Saved).docId!!)!!
        assertEquals(listOf("Passport", "Passport", "AB1234567", "Ayesha Khan", "2021-03-13", "2031-03-12"), listOf(d.kind, d.title, d.number, d.holder, d.issuedDate, d.expiryDate))
        assertEquals(1, container.database.thingFileDao().filesFor("document", d.id).size)
    }

    @Test fun documentWithExpiryBeforeIssueIsNotSaved() = runBlocking {
        vm.show(ScanStep.Review(page, DocType.Document, ReviewDraft.Document("CNIC", "35202-1234567-1", "", "01.01.2020", com.lifeos.app.domain.DocKind.Cnic, "01.01.2021"), null))
        vm.save()
        waitFor { false }
        assertTrue(vm.step.value is ScanStep.Review)
        assertTrue(container.database.documentDao().withExpiry().isEmpty())
    }
}

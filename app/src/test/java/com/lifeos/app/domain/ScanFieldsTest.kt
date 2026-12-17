package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

class ScanFieldsTest {
    private val today = LocalDate.of(2026, 12, 16)
    private fun t(h: Int) = LocalTime.of(h, 0)

    @Test fun dates() {
        assertEquals(LocalDate.of(2026, 12, 18), ScanDates.first("Due date 18 Dec 2026"))
        assertEquals(LocalDate.of(2026, 12, 18), ScanDates.first("DUE DATE 18-DEC-26"))
        assertEquals(LocalDate.of(2026, 12, 18), ScanDates.first("18/12/2026"))
        assertEquals(LocalDate.of(2031, 3, 12), ScanDates.first("Date of Expiry 12.03.2031"))
        assertEquals(LocalDate.of(2027, 6, 30), ScanDates.first("2027-06-30"))
        assertEquals(LocalDate.of(2026, 12, 18), ScanDates.first("December 18, 2026"))
        assertEquals(LocalDate.of(2026, 12, 18), ScanDates.first("آخری تاریخ 18 دسمبر 2026"))
        assertNull(ScanDates.first("31/02/2026"))
        assertEquals(YearMonth.of(2026, 12), ScanDates.monthOf("BILLING MONTH DEC 26"))
        assertEquals(2, ScanDates.all("Issue 01-01-2020 Expiry 01-01-2030").size)
    }

    @Test fun lescoBill() {
        val b = ScanFields.bill(
            """
            LAHORE ELECTRIC SUPPLY COMPANY LESCO
            BILLING MONTH DEC 26
            REFERENCE NO 07 11234 5678900 U
            UNITS CONSUMED 312
            DUE DATE 18-DEC-26
            PAYABLE WITHIN DUE DATE Rs 7,450
            PAYABLE AFTER DUE DATE 8,195
            """.trimIndent(),
        )
        assertEquals("LESCO", b.company)
        assertEquals("Electricity", b.kind)
        assertEquals("07 11234 5678900", b.reference)
        assertEquals(7450L, b.amount)
        assertEquals(8195L, b.amountAfterDue)
        assertEquals(LocalDate.of(2026, 12, 18), b.dueDate)
        assertEquals(YearMonth.of(2026, 12), b.month)
    }

    @Test fun labelOnOneLineValueOnTheNext() {
        val b = ScanFields.bill("SNGPL gas bill\nConsumer No\n1234567890\nAmount Payable\nRs. 2,310/-\nDue Date\n05/01/2027")
        assertEquals("Gas", b.kind)
        assertEquals("1234567890", b.reference)
        assertEquals(2310L, b.amount)
        assertEquals(LocalDate.of(2027, 1, 5), b.dueDate)
    }

    @Test fun urduBill() {
        val b = ScanFields.bill("بجلی کا بل\nواجب الادا رقم 7,450 روپے\nآخری تاریخ 18 دسمبر 2026")
        assertEquals("Electricity", b.kind)
        assertEquals(7450L, b.amount)
        assertEquals(LocalDate.of(2026, 12, 18), b.dueDate)
    }

    @Test fun prescription() {
        val p = ScanFields.prescription(
            """
            Dr. Kamran Ali MBBS, FCPS
            Rx
            1. Tab Metformin 500mg 1+0+1 after meal x 30 days
            2. Tab. AMLODIPINE 5 mg OD
            3. Syp Brufen 5 ml TDS
            Cap Omeprazole 20mg
            before breakfast
            """.trimIndent(),
        )
        assertEquals("Dr. Kamran Ali", p.doctor)
        assertEquals(4, p.medicines.size)
        val (met, aml, bru, ome) = p.medicines
        assertEquals(RxMedicine("Metformin", "500mg", "Tablet", listOf(t(8), t(20)), "After food", 30), met)
        assertEquals(RxMedicine("Amlodipine", "5mg", "Tablet", listOf(t(8)), "", null), aml)
        assertEquals(listOf(t(8), t(14), t(20)), bru.times)
        assertEquals("Syrup", bru.form)
        assertEquals("5ml", bru.dose)
        assertEquals("Omeprazole", ome.name)
        assertEquals("Before food", ome.instructions)
    }

    @Test fun urduAndRomanUrduTimings() {
        assertEquals(listOf(t(8), t(20)), ScanFields.timesFor("گولی صبح شام"))
        assertEquals(listOf(t(8), t(20)), ScanFields.timesFor("subha sham khane ke baad"))
        assertEquals("After food", ScanFields.instructionsFor("کھانے کے بعد"))
        assertEquals(listOf(LocalTime.of(22, 0)), ScanFields.timesFor("Tab Xanax 0.5mg HS"))
        assertEquals(listOf(t(8), t(14)), ScanFields.timesFor("1+1+0"))
        assertEquals(emptyList<LocalTime>(), ScanFields.timesFor("Tab Panadol 500mg"))
    }

    @Test fun nonMedicineLinesAreIgnored() {
        val p = ScanFields.prescription("Shifa Clinic, G-8 Islamabad\nBP 130/80\nFollow up after 2 weeks\nTab Panadol 500mg SOS")
        assertEquals(listOf("Panadol"), p.medicines.map { it.name })
    }

    @Test fun labReport() {
        val r = ScanFields.report("Chughtai Lab, Lahore\nComplete Blood Count (CBC)\nReported on: 10-12-2026\nHaemoglobin 11.2 g/dl")
        assertEquals("Chughtai Lab, Lahore", r.lab)
        assertEquals("CBC", r.title)
        assertEquals(LocalDate.of(2026, 12, 10), r.date)
    }

    @Test fun cnic() {
        val d = ScanFields.document(
            "ISLAMIC REPUBLIC OF PAKISTAN\nNational Identity Card\nName\nUsman Tariq\nIdentity Number 35202-1234567-1\nDate of Issue 12.03.2021\nDate of Expiry 12.03.2031",
            today,
        )
        assertEquals("CNIC", d.kind)
        assertEquals("35202-1234567-1", d.number)
        assertEquals("Usman Tariq", d.name)
        assertEquals(LocalDate.of(2021, 3, 12), d.issued)
        assertEquals(LocalDate.of(2031, 3, 12), d.expiry)
    }

    @Test fun carRegistrationAndPassport() {
        val car = ScanFields.document("Vehicle Registration Certificate\nRegistration No: LEB-21-4471\nOwner: Usman Tariq\nToken Tax paid upto 30-06-2027", today)
        assertEquals("Vehicle registration", car.kind)
        assertEquals("LEB-21-4471", car.number)
        assertEquals(LocalDate.of(2027, 6, 30), car.expiry)
        val pp = ScanFields.document("PASSPORT\nPakistan\nPassport No AB1234567\n01 JAN 2022\n31 DEC 2031", today)
        assertEquals("AB1234567", pp.number)
        // No expiry label: the latest future date is taken.
        assertEquals(LocalDate.of(2031, 12, 31), pp.expiry)
    }

    @Test fun listPagesBecomeOneItemPerLine() {
        assertEquals(listOf("Milk", "eggs", "Bread 2", "call Bilal", "Sugar"), ScanFields.listLines("1. Milk\n- eggs\n\n• Bread 2\n☐ call Bilal\n3) Sugar"))
        val e = ScanFields.extract(DocType.Note, "Grocery\n1. Atta\n2. Daal") as Extracted.Text
        assertEquals(listOf("Grocery", "Atta", "Daal"), e.lines)
        val d = ScanReview.draft(e) as ReviewDraft.Note
        assertEquals(listOf("Grocery", "Atta", "Daal"), ScanReview.noteItems(d))
        assertEquals(listOf(ReviewProblem.TitleMissing), ScanReview.check(d.copy(text = " \n "), memberChosen = false))
    }
}

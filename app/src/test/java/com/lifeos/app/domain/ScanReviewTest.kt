package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class ScanReviewTest {
    @Test fun draftsShowWhatWasFound() {
        val bill = ScanReview.draft(Extracted.Bill("LESCO", "Electricity", "07 11234", 7450, 8195, LocalDate.of(2026, 12, 18)))
        assertEquals(ReviewDraft.Bill("LESCO", "07 11234", "7450", "18 Dec 2026", "8195", BillKind.Electricity), bill)
        val rx = ScanReview.draft(
            Extracted.Prescription("Dr. Ali", listOf(RxMedicine("Metformin", "500mg", "Tablet", listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)), "After food", 30))),
        ) as ReviewDraft.Prescription
        assertEquals(MedDraft("Metformin", "500mg", "08:00, 20:00", "After food, 30 days"), rx.medicines.single())
        // Nothing is ticked as checked for the user.
        assertEquals(false, rx.checked)
    }

    @Test fun amountsAndDates() {
        assertEquals(7450L, ScanReview.parseAmount("Rs 7,450/-"))
        assertEquals(2310L, ScanReview.parseAmount("2310.00"))
        assertNull(ScanReview.parseAmount(" "))
        assertEquals(-1L, ScanReview.parseAmount("seven"))
        assertEquals(LocalDate.of(2026, 12, 18), ScanReview.parseDate("18/12/2026"))
        assertEquals(LocalDate.MIN, ScanReview.parseDate("soon"))
        assertNull(ScanReview.parseDate(""))
        assertEquals(listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)), ScanReview.times("20:00, 8"))
        assertNull(ScanReview.times("8, 25:00"))
    }

    @Test fun prescriptionNeedsEveryCheck() {
        val good = ReviewDraft.Prescription("Dr. Ali", listOf(MedDraft("Metformin", "500mg", "08:00", "")), checked = true)
        assertTrue(ScanReview.check(good, memberChosen = true).isEmpty())
        assertEquals(listOf(ReviewProblem.NotChecked, ReviewProblem.NoMember), ScanReview.check(good.copy(checked = false), memberChosen = false))
        val badTimes = good.copy(medicines = listOf(MedDraft("Metformin", "", "morning", "")))
        assertEquals(listOf(ReviewProblem.MedicineTimes), ScanReview.check(badTimes, true))
        // A left-out medicine is not checked at all.
        val skipped = good.copy(medicines = good.medicines + MedDraft("", "", "", "", include = false))
        assertTrue(ScanReview.check(skipped, true).isEmpty())
        assertEquals(listOf(ReviewProblem.NoMedicines), ScanReview.check(good.copy(medicines = emptyList()), true))
    }

    @Test fun otherTypes() {
        assertEquals(listOf(ReviewProblem.TitleMissing, ReviewProblem.AmountBad, ReviewProblem.DateBad), ScanReview.check(ReviewDraft.Bill("", "", "abc", "later", ""), false))
        assertEquals(listOf(ReviewProblem.DateBad), ScanReview.check(ReviewDraft.Bill("LESCO", "", "7450", "", ""), false))
        assertEquals(listOf(ReviewProblem.TitleMissing, ReviewProblem.NoMember), ScanReview.check(ReviewDraft.Report("", ""), false))
        assertTrue(ScanReview.check(ReviewDraft.Document("CNIC", "", "", "12.03.2031"), false).isEmpty())
        assertEquals(listOf(ReviewProblem.TitleMissing), ScanReview.check(ReviewDraft.Document("", "", "", ""), false))
        assertEquals(listOf(ReviewProblem.DateBad), ScanReview.check(ReviewDraft.Document("CNIC", "", "", "soon"), false))
    }

    @Test fun medicinesCanBeSavedOneByOne() {
        val ok = MedDraft("Metformin", "500 mg", "08:00, 20:00", "")
        assertEquals(true, ScanReview.canSaveOne(ok))
        assertEquals(false, ScanReview.canSaveOne(ok.copy(name = " ")))
        assertEquals(false, ScanReview.canSaveOne(ok.copy(times = "sometime")))
        assertEquals(false, ScanReview.canSaveOne(ok.copy(saved = true)))

        // One saved on its own, the other still to check: only the unsaved one is looked at.
        val d = ReviewDraft.Prescription("Dr. A", listOf(ok.copy(saved = true), MedDraft("", "", "", "")), checked = true)
        assertEquals(listOf(ReviewProblem.MedicineName, ReviewProblem.MedicineTimes), ScanReview.check(d, memberChosen = true))
        // All saved one by one: nothing left that stops finishing.
        val all = d.copy(medicines = listOf(ok.copy(saved = true)))
        assertEquals(emptyList<ReviewProblem>(), ScanReview.check(all, memberChosen = true))
    }
}

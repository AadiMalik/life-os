package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalTime

class TodayPlanTest {
    private fun dose(name: String, time: String, taken: Boolean = false, member: String = "Ayesha", self: Boolean = true) =
        DoseEntry(1, name, "500 mg", member, self, LocalTime.parse(time), taken)

    @Test fun itemsAreSortedByTime() {
        val items = TodayPlan.fromDoses(listOf(dose("B", "20:00"), dose("A", "08:00")))
        assertEquals(listOf("A 500 mg", "B 500 mg"), items.map { it.title })
    }

    @Test fun namesShowOnlyWhenFamilyMedicinesAreMixedIn() {
        assertEquals("Medicine", TodayPlan.fromDoses(listOf(dose("A", "08:00"))).single().detail)
        val mixed = TodayPlan.fromDoses(listOf(dose("A", "08:00"), dose("B", "09:00", member = "Ammi", self = false)))
        assertEquals(listOf("Medicine · You", "Medicine · Ammi"), mixed.map { it.detail })
    }

    @Test fun nextSkipsTakenAndMissedDoses() {
        val items = TodayPlan.fromDoses(listOf(dose("A", "08:00"), dose("B", "13:00", taken = true), dose("C", "14:00")))
        assertEquals("C 500 mg", TodayPlan.next(items, LocalTime.of(13, 30))?.title)
    }

    @Test fun aDoseIsStillNextWithinTheHourAfterItsTime() {
        val items = TodayPlan.fromDoses(listOf(dose("A", "08:00")))
        assertEquals("A 500 mg", TodayPlan.next(items, LocalTime.of(8, 45))?.title)
        assertNull(TodayPlan.next(items, LocalTime.of(9, 30)))
    }

    @Test fun statusesForTheTimeline() {
        val items = TodayPlan.fromDoses(listOf(dose("A", "08:00"), dose("B", "09:00", taken = true), dose("C", "14:00"), dose("D", "20:00")))
        val now = LocalTime.of(12, 0)
        assertEquals(
            listOf(PlanStatus.Missed, PlanStatus.Done, PlanStatus.Next, PlanStatus.Later),
            items.map { TodayPlan.status(it, items, now) },
        )
    }

    @Test fun lateEveningDoseIsNotMissedRightAway() {
        val items = TodayPlan.fromDoses(listOf(dose("A", "23:30")))
        assertEquals("A 500 mg", TodayPlan.next(items, LocalTime.of(23, 45))?.title)
    }
}

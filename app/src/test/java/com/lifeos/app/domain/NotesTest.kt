package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesTest {
    @Test fun pastedListsBecomeItems() {
        val items = Notes.linesToItems("- doodh\n* [x] anday\n\n[ ] aata 5kg\n• sabzi\nchai patti")
        assertEquals(listOf("doodh", "anday", "aata 5kg", "sabzi", "chai patti"), items.map { it.text })
        assertEquals(listOf(false, true, false, false, false), items.map { it.done })
    }

    @Test fun titleFallsBackToFirstLine() {
        assertEquals("Shopping", Notes.title(" Shopping ", "x"))
        assertEquals("Call the plumber", Notes.title("", "\n  Call the plumber \nabout the tap"))
    }

    @Test fun progressAndSearch() {
        assertEquals(2 to 3, Notes.progress(listOf(true, false, true)))
        assertTrue(Notes.matches("ATA", "Grocery", "", listOf("aata 5kg")))
        assertTrue(Notes.matches("", "x", "", emptyList()))
        assertFalse(Notes.matches("milk", "Grocery", "eggs", listOf("aata")))
    }
}

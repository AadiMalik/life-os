package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmergencyTest {
    @Test fun sosTextWithLocation() {
        val text = Emergency.sosText("Ayesha", Fix(24.86081, 67.00113, 18.4f), "B+")
        assertEquals(
            "SOS from Ayesha. I need help. My location: https://maps.google.com/?q=24.86081,67.00113 (within 18 m). Blood group B+.",
            text,
        )
        assertTrue(text.length < 300)
    }

    @Test fun sosTextWithoutLocation() {
        assertEquals("SOS from Ayesha. I need help. Location not available; please call me.", Emergency.sosText("Ayesha", null, null))
    }

    @Test fun smsGoesToEveryContact() {
        val uri = Emergency.smsUri(listOf(SosContact("Bhai", "+923001234567"), SosContact("Abbu", "03211234567")))
        assertEquals("smsto:+923001234567;03211234567", uri)
    }

    @Test fun contactsNeedARealNumber() {
        assertEquals(SosContact("Bhai", "+923001234567"), Emergency.contact(" Bhai ", "+92 300 1234567"))
        assertEquals(SosContact("03001234567", "03001234567"), Emergency.contact("", "0300-1234567"))
        assertNull(Emergency.contact("Bhai", "123"))
        assertNull(Emergency.contact("Bhai", ""))
    }

    @Test fun lockScreenLinesSkipEmptyParts() {
        val lines = Emergency.lockScreenLines("Ayesha", "B+", null, "Diabetes", listOf("Metformin 500 mg"), listOf(SosContact("Bhai", "+923001234567")))
        assertEquals(
            listOf("Blood group: B+", "Conditions: Diabetes", "Medicines: Metformin 500 mg", "Call Bhai: +923001234567"),
            lines,
        )
        assertEquals(listOf("Emergency card of Ayesha"), Emergency.lockScreenLines("Ayesha", null, "", null, emptyList(), emptyList()))
    }

    @Test fun helplines() {
        assertEquals(listOf("1122", "15", "115"), Helpline.entries.map { it.number })
    }
}

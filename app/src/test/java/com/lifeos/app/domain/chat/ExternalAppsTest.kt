package com.lifeos.app.domain.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExternalAppsTest {
    @Test fun numbers() {
        assertEquals("923001234567", ExternalApps.whatsAppNumber("+92 300 1234567", "IN"))
        assertEquals("923001234567", ExternalApps.whatsAppNumber("0300-1234567", "pk"))
        assertEquals("923001234567", ExternalApps.whatsAppNumber("0092 300 1234567", null))
        assertEquals("923001234567", ExternalApps.whatsAppNumber("3001234567", "PK"))
        assertEquals("919876543210", ExternalApps.whatsAppNumber("919876543210", "PK"))
        assertNull(ExternalApps.whatsAppNumber("0300-1234567", null))
        assertNull(ExternalApps.whatsAppNumber("1122", "PK"))
        assertEquals("https://wa.me/923001234567", ExternalApps.whatsAppLink("923001234567"))
    }
}

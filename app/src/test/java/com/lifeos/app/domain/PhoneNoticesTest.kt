package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneNoticesTest {
    private val list = listOf(
        PhoneNotice("com.google.android.dialer", "Phone", "missed_call", "Missed call", "Ammi", atMillis = 10),
        PhoneNotice("com.samsung.android.dialer", "Phone", null, "Bilal", "Missed call", atMillis = 20),
        PhoneNotice("com.whatsapp", "WhatsApp", "call", "Sara", "Missed voice call", atMillis = 30),
        PhoneNotice("com.whatsapp", "WhatsApp", "msg", "Family", "", lines = listOf("Abbu" to "Khana kha liya?", "Sara" to "Haan"), atMillis = 40),
        PhoneNotice("com.whatsapp", "WhatsApp", "msg", "WhatsApp", "3 new messages", atMillis = 41, summary = true),
        PhoneNotice("com.google.android.apps.messaging", "Messages", "msg", "Zain", "Kal aa raha hoon", atMillis = 5),
        PhoneNotice("com.lifeos.app", "Life OS", "msg", "Bilal", "secret", atMillis = 50),
        PhoneNotice("com.android.vending", "Play Store", null, "Updates", "3 apps updated", atMillis = 60),
    )

    @Test fun missedCallsFromAnyDialerOrWhatsApp() =
        assertEquals(listOf("Sara", "Bilal", "Ammi"), PhoneNotices.missedCalls(list).map { it.who })

    @Test fun messagesSkipSummariesCallsAndLifeOsItself() =
        assertEquals(
            listOf("Abbu: Khana kha liya?", "Sara: Haan", "Zain: Kal aa raha hoon"),
            PhoneNotices.messages(list, "com.lifeos.app").map { "${it.from}: ${it.text}" },
        )
}

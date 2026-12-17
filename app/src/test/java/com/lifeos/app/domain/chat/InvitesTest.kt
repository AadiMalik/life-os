package com.lifeos.app.domain.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class InvitesTest {
    @Test fun invitesOnlyThoseNotFound() {
        val contacts = listOf(
            PhoneContact("Sara", "Sara@Mail.pk"), PhoneContact("Zain", "zain@mail.pk"), PhoneContact("zain work", "ZAIN@mail.pk "),
            PhoneContact("", "bilal@mail.pk"), PhoneContact("Junk", "not-an-email"),
        )
        val left = Invites.notOnLifeOs(contacts, listOf("sara@mail.pk"))
        assertEquals(listOf("bilal@mail.pk" to "bilal@mail.pk", "Zain" to "zain@mail.pk"), left.map { it.name to it.email })
    }
}

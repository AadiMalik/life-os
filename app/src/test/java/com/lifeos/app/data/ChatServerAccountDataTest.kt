package com.lifeos.app.data

import com.lifeos.app.data.account.ChatServerAccountData
import com.lifeos.app.data.account.NoServerYet
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatServerAccountDataTest {
    @Test fun noServerConfiguredMeansNothingToDelete() {
        assertSame(NoServerYet, ChatServerAccountData.forBuild("") { "t" })
        assertTrue(runBlocking { NoServerYet.deleteAll() }.isSuccess)
    }

    @Test fun callsDeleteAccountWithTheIdToken() = runBlocking {
        var seen: Pair<String, String>? = null
        val server = ChatServerAccountData("https://chat.example.com", { "id-token" }) { url, token -> seen = url to token; 200 }
        assertTrue(server.deleteAll().isSuccess)
        assertEquals("https://chat.example.com/v1/account" to "id-token", seen)
    }

    @Test fun failuresAreReported() = runBlocking {
        assertTrue(ChatServerAccountData("https://x", { null }) { _, _ -> 200 }.deleteAll().isFailure)
        assertTrue(ChatServerAccountData("https://x", { "t" }) { _, _ -> 401 }.deleteAll().exceptionOrNull()!!.message!!.contains("sign in again"))
        assertTrue(ChatServerAccountData("https://x", { "t" }) { _, _ -> 500 }.deleteAll().isFailure)
        assertTrue(ChatServerAccountData("https://x", { "t" }) { _, _ -> throw java.io.IOException("offline") }.deleteAll().isFailure)
    }
}

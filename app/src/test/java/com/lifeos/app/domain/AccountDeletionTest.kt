package com.lifeos.app.domain

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountDeletionTest {
    private val calls = mutableListOf<String>()

    private fun deleter(
        server: Result<Unit> = Result.success(Unit),
        user: Result<UserDeleteOutcome> = Result.success(UserDeleteOutcome.Deleted),
    ) = AccountDeleter(
        deleteServerData = { calls += "server"; server },
        deleteUser = { calls += "user"; user },
        eraseThisPhone = { calls += "phone" },
    )

    @Test fun deletesServerDataThenAccount() = runTest {
        assertEquals(DeleteAccountResult.Deleted, deleter().delete(alsoErasePhone = false))
        assertEquals(listOf("server", "user"), calls)
    }

    @Test fun erasesThePhoneOnlyWhenAskedAndOnlyAtTheEnd() = runTest {
        deleter().delete(alsoErasePhone = true)
        assertEquals(listOf("server", "user", "phone"), calls)
    }

    @Test fun serverFailureKeepsTheAccount() = runTest {
        val r = deleter(server = Result.failure(RuntimeException("offline"))).delete(alsoErasePhone = true)
        assertTrue(r is DeleteAccountResult.Failed)
        assertEquals(listOf("server"), calls)
    }

    @Test fun recentSignInNeededLeavesThePhoneAlone() = runTest {
        val r = deleter(user = Result.success(UserDeleteOutcome.NeedsRecentSignIn)).delete(alsoErasePhone = true)
        assertEquals(DeleteAccountResult.NeedsRecentSignIn, r)
        assertEquals(listOf("server", "user"), calls)
    }

    @Test fun accountFailureIsReported() = runTest {
        val r = deleter(user = Result.failure(RuntimeException("boom"))).delete(alsoErasePhone = false)
        assertTrue(r is DeleteAccountResult.Failed)
    }
}

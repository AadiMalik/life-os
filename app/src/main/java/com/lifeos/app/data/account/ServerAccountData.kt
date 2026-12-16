package com.lifeos.app.data.account

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** The account's data on the Life OS chat server (profile, keys, messages, media). */
interface ServerAccountData {
    suspend fun deleteAll(): Result<Unit>
}

/** No chat server configured in this build: nothing of the user's is stored on one. */
object NoServerYet : ServerAccountData {
    override suspend fun deleteAll(): Result<Unit> = Result.success(Unit)
}

/**
 * Calls the chat server's `DELETE /v1/account` with the user's Firebase ID token. The server
 * deletes everything it holds for the user, and the call is safe to repeat.
 */
class ChatServerAccountData(
    private val baseUrl: String,
    private val idToken: suspend () -> String?,
    private val call: suspend (url: String, token: String) -> Int = ::httpDelete,
) : ServerAccountData {
    override suspend fun deleteAll(): Result<Unit> = runCatching {
        val token = idToken() ?: error("Not signed in")
        when (val status = call("$baseUrl/v1/account", token)) {
            200 -> Unit
            401 -> error("The chat server did not accept the sign-in; sign in again")
            else -> error("The chat server answered $status")
        }
    }

    companion object {
        /** The server for this build, or [NoServerYet] when none is set. */
        fun forBuild(baseUrl: String, idToken: suspend () -> String?): ServerAccountData =
            if (baseUrl.isBlank()) NoServerYet else ChatServerAccountData(baseUrl, idToken)

        suspend fun httpDelete(url: String, token: String): Int = withContext(Dispatchers.IO) {
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.requestMethod = "DELETE"
                c.connectTimeout = 15_000
                c.readTimeout = 30_000
                c.setRequestProperty("Authorization", "Bearer $token")
                c.responseCode
            } finally {
                c.disconnect()
            }
        }
    }
}

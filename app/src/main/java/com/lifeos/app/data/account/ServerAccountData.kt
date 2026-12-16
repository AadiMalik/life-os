package com.lifeos.app.data.account

/**
 * The account's data on the Life OS chat server (messages, media, keys, backups index).
 * The chat server is not built yet (backlog phase 5), so there is nothing to delete; when it
 * is, this calls its delete-account endpoint with the user's Firebase ID token.
 */
interface ServerAccountData {
    suspend fun deleteAll(): Result<Unit>
}

/** Used until the chat server exists. */
object NoServerYet : ServerAccountData {
    override suspend fun deleteAll(): Result<Unit> = Result.success(Unit)
}

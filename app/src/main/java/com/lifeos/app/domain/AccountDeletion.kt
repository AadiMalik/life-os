package com.lifeos.app.domain

/** What happened when the user asked to delete their account. */
sealed interface DeleteAccountResult {
    data object Deleted : DeleteAccountResult
    /** Firebase only deletes an account after a recent sign-in; the user must sign in again. */
    data object NeedsRecentSignIn : DeleteAccountResult
    /** [stage] says what failed; [detail] is the technical reason, if any. */
    data class Failed(val stage: Stage, val detail: String?) : DeleteAccountResult
    enum class Stage { ServerData, Account }
}

/** Result of deleting the sign-in account itself. */
enum class UserDeleteOutcome { Deleted, NeedsRecentSignIn }

/**
 * Deletes everything tied to the account, in a safe order:
 * 1. server data (chats, media, keys, backups) — while we can still prove who we are;
 * 2. the sign-in account;
 * 3. optionally, everything on this phone.
 * Server deletion can be repeated safely, so a retry after "sign in again" is fine.
 */
class AccountDeleter(
    private val deleteServerData: suspend () -> Result<Unit>,
    private val deleteUser: suspend () -> Result<UserDeleteOutcome>,
    private val eraseThisPhone: suspend () -> Unit,
) {
    suspend fun delete(alsoErasePhone: Boolean): DeleteAccountResult {
        deleteServerData().exceptionOrNull()?.let {
            return DeleteAccountResult.Failed(DeleteAccountResult.Stage.ServerData, it.message)
        }
        val outcome = deleteUser().getOrElse {
            return DeleteAccountResult.Failed(DeleteAccountResult.Stage.Account, it.message)
        }
        if (outcome == UserDeleteOutcome.NeedsRecentSignIn) return DeleteAccountResult.NeedsRecentSignIn
        if (alsoErasePhone) eraseThisPhone()
        return DeleteAccountResult.Deleted
    }
}

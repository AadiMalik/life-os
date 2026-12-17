package com.lifeos.app.domain.backup

enum class PasswordProblem { Short, Mismatch, Weak }

object BackupRules {
    /** A backup password must be long enough to hold up against guessing, and typed the same twice. */
    fun problem(password: String, again: String): PasswordProblem? = when {
        password.length < BackupCrypto.MIN_PASSWORD -> PasswordProblem.Short
        password.toSet().size < 4 -> PasswordProblem.Weak
        password != again -> PasswordProblem.Mismatch
        else -> null
    }
}

package com.lifeos.app.domain

/** A problem with what the user typed; the screen shows it in the user's language. */
enum class AuthProblem { NoName, BadEmail, PasswordTooShort, PasswordNoLetter, PasswordNoNumber, PasswordsDiffer, NoPassword }

/** Checks sign-up and sign-in input before anything is sent to the server. */
object AuthValidation {
    private val emailRegex = Regex("""^[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}$""")

    fun isValidEmail(email: String): Boolean = emailRegex.matches(email.trim())

    /** Returns a problem with the password, or null if it is acceptable. */
    fun passwordProblem(password: String): AuthProblem? = when {
        password.length < 8 -> AuthProblem.PasswordTooShort
        password.none { it.isLetter() } -> AuthProblem.PasswordNoLetter
        password.none { it.isDigit() } -> AuthProblem.PasswordNoNumber
        else -> null
    }

    fun signUpProblem(name: String, email: String, password: String, confirm: String): AuthProblem? = when {
        name.isBlank() -> AuthProblem.NoName
        !isValidEmail(email) -> AuthProblem.BadEmail
        passwordProblem(password) != null -> passwordProblem(password)
        password != confirm -> AuthProblem.PasswordsDiffer
        else -> null
    }

    fun signInProblem(email: String, password: String): AuthProblem? = when {
        !isValidEmail(email) -> AuthProblem.BadEmail
        password.isEmpty() -> AuthProblem.NoPassword
        else -> null
    }
}

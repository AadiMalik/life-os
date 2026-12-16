package com.lifeos.app.domain

/** Checks sign-up and sign-in input before anything is sent to the server. */
object AuthValidation {
    private val emailRegex = Regex("""^[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}$""")

    fun isValidEmail(email: String): Boolean = emailRegex.matches(email.trim())

    /** Returns a problem with the password, or null if it is acceptable. */
    fun passwordProblem(password: String): String? = when {
        password.length < 8 -> "Password must be at least 8 characters"
        password.none { it.isLetter() } -> "Password needs at least one letter"
        password.none { it.isDigit() } -> "Password needs at least one number"
        else -> null
    }

    fun signUpProblem(name: String, email: String, password: String, confirm: String): String? = when {
        name.isBlank() -> "Enter your name"
        !isValidEmail(email) -> "Enter a valid email address"
        passwordProblem(password) != null -> passwordProblem(password)
        password != confirm -> "Passwords do not match"
        else -> null
    }

    fun signInProblem(email: String, password: String): String? = when {
        !isValidEmail(email) -> "Enter a valid email address"
        password.isEmpty() -> "Enter your password"
        else -> null
    }
}

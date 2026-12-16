package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthValidationTest {
    @Test fun emails() {
        assertTrue(AuthValidation.isValidEmail("ayesha.khan@gmail.com"))
        assertTrue(AuthValidation.isValidEmail("  a+b@x.pk "))
        assertFalse(AuthValidation.isValidEmail("ayesha@"))
        assertFalse(AuthValidation.isValidEmail("no-at-sign.com"))
    }

    @Test fun passwords() {
        assertEquals(AuthProblem.PasswordTooShort, AuthValidation.passwordProblem("ab1"))
        assertEquals(AuthProblem.PasswordNoNumber, AuthValidation.passwordProblem("abcdefgh"))
        assertEquals(AuthProblem.PasswordNoLetter, AuthValidation.passwordProblem("12345678"))
        assertNull(AuthValidation.passwordProblem("lifeos2026"))
    }

    @Test fun signUp() {
        assertEquals(AuthProblem.NoName, AuthValidation.signUpProblem(" ", "a@b.com", "lifeos2026", "lifeos2026"))
        assertEquals(AuthProblem.PasswordsDiffer, AuthValidation.signUpProblem("Ayesha", "a@b.com", "lifeos2026", "lifeos2027"))
        assertNull(AuthValidation.signUpProblem("Ayesha", "a@b.com", "lifeos2026", "lifeos2026"))
    }

    @Test fun signIn() {
        assertEquals(AuthProblem.NoPassword, AuthValidation.signInProblem("a@b.com", ""))
        assertNull(AuthValidation.signInProblem("a@b.com", "x"))
    }
}

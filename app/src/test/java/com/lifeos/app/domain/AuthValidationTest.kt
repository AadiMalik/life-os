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
        assertEquals("Password must be at least 8 characters", AuthValidation.passwordProblem("ab1"))
        assertEquals("Password needs at least one number", AuthValidation.passwordProblem("abcdefgh"))
        assertEquals("Password needs at least one letter", AuthValidation.passwordProblem("12345678"))
        assertNull(AuthValidation.passwordProblem("lifeos2026"))
    }

    @Test fun signUp() {
        assertEquals("Enter your name", AuthValidation.signUpProblem(" ", "a@b.com", "lifeos2026", "lifeos2026"))
        assertEquals("Passwords do not match", AuthValidation.signUpProblem("Ayesha", "a@b.com", "lifeos2026", "lifeos2027"))
        assertNull(AuthValidation.signUpProblem("Ayesha", "a@b.com", "lifeos2026", "lifeos2026"))
    }

    @Test fun signIn() {
        assertEquals("Enter your password", AuthValidation.signInProblem("a@b.com", ""))
        assertNull(AuthValidation.signInProblem("a@b.com", "x"))
    }
}

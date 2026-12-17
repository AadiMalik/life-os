package com.lifeos.app.domain.backup

import org.junit.Assert.assertEquals
import org.junit.Test

class BackupRulesTest {
    @Test fun passwords() {
        assertEquals(PasswordProblem.Short, BackupRules.problem("abc123", "abc123"))
        assertEquals(PasswordProblem.Weak, BackupRules.problem("aaaaaaaa", "aaaaaaaa"))
        assertEquals(PasswordProblem.Weak, BackupRules.problem("12121212", "12121212"))
        assertEquals(PasswordProblem.Mismatch, BackupRules.problem("Ammi1234", "Ammi1235"))
        assertEquals(null, BackupRules.problem("Ammi1234", "Ammi1234"))
    }
}

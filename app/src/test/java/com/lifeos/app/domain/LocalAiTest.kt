package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAiTest {
    @Test fun onlyBigArmPhones() {
        assertTrue(LocalAi.capable(8_000_000_000, listOf("arm64-v8a", "armeabi-v7a")))
        assertFalse(LocalAi.capable(4_000_000_000, listOf("arm64-v8a")))
        assertFalse(LocalAi.capable(8_000_000_000, listOf("armeabi-v7a")))
    }

    @Test fun promptHoldsFactsAndRules() {
        val p = LocalAi.prompt(listOf("Today: Thu 17 Dec 2026", "Ammi takes Metformin 500 mg at 08:00, 20:00"), "Ammi ki dawai kab hai?", urdu = false)
        assertTrue(p.startsWith("<start_of_turn>user\n"))
        assertTrue(p.endsWith("<start_of_turn>model\n"))
        assertTrue(p.contains("- Ammi takes Metformin 500 mg at 08:00, 20:00"))
        assertTrue(p.contains("Never give medical advice"))
        assertTrue(p.contains("Question: Ammi ki dawai kab hai?"))
        assertEquals(LocalAi.MAX_FACTS, LocalAi.prompt(List(100) { "f$it" }, "q", false).lines().count { it.startsWith("- f") })
    }

    @Test fun medicalDecisionsAreNotLeftToTheModel() {
        assertTrue(LocalAi.asksForMedicalAdvice("Should I stop taking metformin?"))
        assertTrue(LocalAi.asksForMedicalAdvice("how much insulin should I take"))
        assertTrue(LocalAi.asksForMedicalAdvice("dawai band karun?"))
        assertFalse(LocalAi.asksForMedicalAdvice("When is Ammi's next medicine?"))
        assertFalse(LocalAi.asksForMedicalAdvice("How much did I spend on bills?"))
    }

    @Test fun cleansTemplateTokens() {
        assertEquals("Next dose at 8 PM.", LocalAi.clean("Next dose at 8 PM.<end_of_turn>\n"))
    }
}

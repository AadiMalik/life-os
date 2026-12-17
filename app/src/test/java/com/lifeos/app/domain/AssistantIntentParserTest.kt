package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class AssistantIntentParserTest {
    private fun p(s: String) = AssistantIntentParser.parse(s)

    @Test fun whoCalledRomanUrdu() = assertEquals(AssistantIntent.WhoCalled, p("Kis ki call aayi thi?"))
    @Test fun whoCalledEnglish() = assertEquals(AssistantIntent.WhoCalled, p("Who called me"))
    @Test fun readMessages() = assertEquals(AssistantIntent.ReadMessages, p("mere messages parh do"))

    @Test fun callContactUrdu() = assertEquals(AssistantIntent.CallContact("Ammi", false), p("Ammi ko call karo"))
    @Test fun videoCallUrdu() = assertEquals(AssistantIntent.CallContact("Ammi", true), p("ammi ko video call karo"))
    @Test fun callContactEnglish() = assertEquals(AssistantIntent.CallContact("Bilal", false), p("call Bilal"))

    @Test fun medicineWithBaje() =
        assertEquals(AssistantIntent.MedicineReminder(LocalTime.of(14, 0)), p("Ammi ki dawai ka alert 2 baje laga do"))

    @Test fun medicineMorningBaje() =
        assertEquals(AssistantIntent.MedicineReminder(LocalTime.of(8, 0)), p("subah 8 baje dawai"))

    @Test fun medicineNight() =
        assertEquals(AssistantIntent.MedicineReminder(LocalTime.of(22, 0)), p("raat 10 baje medicine yaad dilana"))

    @Test fun medicinePm() =
        assertEquals(AssistantIntent.MedicineReminder(LocalTime.of(21, 30)), p("medicine at 21:30"))

    @Test fun bills() = assertEquals(AssistantIntent.BillsDue, p("is mahine ke bills kitne hain"))
    @Test fun scan() = assertEquals(AssistantIntent.OpenScan, p("scan a document"))
    @Test fun report() = assertEquals(AssistantIntent.LastReport, p("meri last sugar report kya thi"))

    @Test fun vitals() {
        assertEquals(AssistantIntent.LastVital(VitalType.Sugar), p("meri sugar kitni thi"))
        assertEquals(AssistantIntent.LastVital(VitalType.BloodPressure), p("Ammi ka last BP"))
        assertEquals(AssistantIntent.LastVital(VitalType.Weight), p("mera wazan"))
    }
    @Test fun urduScriptFromVoice() {
        assertEquals(AssistantIntent.WhoCalled, p("کس نے کال کی؟"))
        assertEquals(AssistantIntent.MedicineReminder(LocalTime.of(22, 0)), p("رات ۱۰ بجے دوائی"))
        assertEquals(AssistantIntent.BillsDue, p("اس مہینے کے بل"))
        assertEquals(AssistantIntent.LastVital(VitalType.BloodPressure), p("امی کا بی پی"))
        assertEquals(AssistantIntent.CallContact("Ammi", true), p("امی کو ویڈیو کال کرو"))
        // "Bilal" in Urdu is not the word "bill".
        assertTrue(p("بلال") is AssistantIntent.Unknown)
    }
    @Test fun unknown() = assertTrue(p("hello there") is AssistantIntent.Unknown)
}

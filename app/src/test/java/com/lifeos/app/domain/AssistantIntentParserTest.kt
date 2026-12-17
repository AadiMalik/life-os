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
    @Test fun unknown() = assertTrue(p("purple elephants dance") is AssistantIntent.Unknown)

    @Test fun wholeWordsOnly() {
        // "Bilal" holds the letters of "bill"; "update" holds "date". Neither is that word.
        assertTrue(p("bilal") is AssistantIntent.Unknown)
        assertTrue(p("update") is AssistantIntent.Unknown)
        assertEquals(AssistantIntent.BillsDue, p("bills"))
    }

    @Test fun help() {
        assertEquals(AssistantIntent.Help, p("help"))
        assertEquals(AssistantIntent.Help, p("Assalam o alaikum"))
        assertEquals(AssistantIntent.Help, p("tum kya kar sakte ho"))
    }

    @Test fun calendarQuestions() {
        assertEquals(AssistantIntent.NextAppointment, p("meri next appointment kab hai"))
        assertEquals(AssistantIntent.Agenda, p("aaj kya hai?"))
        assertEquals(AssistantIntent.Agenda, p("what is on this week"))
        assertEquals(AssistantIntent.Birthdays, p("agli salgirah kis ki hai"))
        assertEquals(AssistantIntent.VaccinesDue, p("bachon ke teeke"))
        assertEquals(AssistantIntent.DocumentsExpiring, p("passport kab expire hoga"))
    }

    @Test fun family() {
        assertEquals(AssistantIntent.FamilyInfo("Ammi"), p("ammi ka blood group"))
        assertEquals(AssistantIntent.FamilyInfo(null), p("mera blood group kya hai"))
        assertEquals(AssistantIntent.FamilyInfo("Bilal"), p("Bilal ki allergies"))
    }

    @Test fun moneyStockPrayerTime() {
        assertEquals(AssistantIntent.Spending, p("is mahine ka kharcha kitna hua"))
        assertEquals(AssistantIntent.MedicineStock, p("dawai ka stock"))
        assertEquals(AssistantIntent.NextPrayer, p("agli namaz kab hai"))
        assertEquals(AssistantIntent.DateTime, p("kitne baje hain"))
        assertEquals(AssistantIntent.DateTime, p("aaj date kya hai"))
    }

    @Test fun notes() {
        assertEquals(AssistantIntent.AddNote("doodh lana"), p("note likho doodh lana"))
        assertEquals(AssistantIntent.AddNote("Call the plumber"), p("Note: Call the plumber"))
        assertEquals(AssistantIntent.AddNote("bijli ka bill"), p("yaad rakho bijli ka bill"))
        assertEquals(AssistantIntent.Open(AssistantIntent.Screen.Notes), p("notes kholo"))
    }

    @Test fun openScreens() {
        assertEquals(AssistantIntent.Open(AssistantIntent.Screen.Settings), p("settings kholo"))
        assertEquals(AssistantIntent.Open(AssistantIntent.Screen.Calendar), p("open calendar"))
        assertEquals(AssistantIntent.Open(AssistantIntent.Screen.Prayer), p("namaz ka time kholo"))
        assertEquals(AssistantIntent.OpenScan, p("open scan"))
    }

    @Test fun callStillWorks() {
        assertEquals(AssistantIntent.CallContact("Bilal", true), p("video call Bilal"))
        assertEquals(AssistantIntent.CallContact("Ammi", false), p("ammi ko phone karo"))
    }

    @Test fun addAndRemoveCommandsDoNotStealOtherQuestions() {
        val today = java.time.LocalDate.of(2026, 12, 17)
        val r = AssistantIntentParser.parse("remind me to call Ammi tomorrow", today)
        assertEquals(AssistantIntent.AddReminder("call Ammi", today.plusDays(1), null, Repeat.None), r)
        assertEquals(AssistantIntent.RemoveReminder("plants"), AssistantIntentParser.parse("plants wala reminder hatao", today))
        assertEquals(AssistantIntent.AddGrocery(listOf("Doodh", "Anday")), AssistantIntentParser.parse("doodh aur anday grocery mein dalo", today))
        assertEquals(AssistantIntent.RemoveGrocery(listOf("Doodh")), AssistantIntentParser.parse("grocery se doodh hatao", today))
        assertEquals(AssistantIntent.AddTask("send invoice", null), AssistantIntentParser.parse("add task send invoice", today))
        // Questions stay questions.
        assertEquals(AssistantIntent.Agenda, AssistantIntentParser.parse("aaj kya hai", today))
        assertEquals(AssistantIntent.CallContact("Bilal", false), AssistantIntentParser.parse("call Bilal", today))
        assertEquals(AssistantIntent.AddNote("doodh lana"), AssistantIntentParser.parse("note likho doodh lana", today))
    }
}

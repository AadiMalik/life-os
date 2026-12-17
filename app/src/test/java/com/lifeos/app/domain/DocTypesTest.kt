package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DocTypesTest {
    private fun type(t: String) = DocTypes.guess(t).type

    @Test fun electricityBill() = assertEquals(
        DocType.Bill,
        type("LAHORE ELECTRIC SUPPLY COMPANY LESCO\nBILLING MONTH DEC 26\nREFERENCE NO 07 11234 5678900\nUNITS CONSUMED 312\nPAYABLE WITHIN DUE DATE 7,450\nDUE DATE 18 DEC 26"),
    )

    @Test fun urduBill() = assertEquals(DocType.Bill, type("بجلی کا بل\nواجب الادا رقم 7450\nآخری تاریخ 18 دسمبر"))

    @Test fun prescription() = assertEquals(
        DocType.Prescription,
        type("Dr. Kamran Ali MBBS, FCPS\nRx\nTab Metformin 500mg 1+0+1 after meal\nTab Amlodipine 5 mg OD\nFollow up 2 weeks"),
    )

    @Test fun urduPrescription() = assertEquals(DocType.Prescription, type("Rx\nگولی صبح شام کھانے کے بعد\nSyp Brufen 5 ml"))

    @Test fun labReport() = assertEquals(
        DocType.Report,
        type("Chughtai Lab\nComplete Blood Count (CBC)\nTest  Result  Unit  Reference Range\nHaemoglobin 11.2 g/dl 12-16\nWBC 7.1 x10^9/L\nVerified by: Pathologist"),
    )

    @Test fun cnic() = assertEquals(
        DocType.Document,
        type("ISLAMIC REPUBLIC OF PAKISTAN\nNational Identity Card\nName Usman Tariq\nFather Name Tariq Mehmood\nIdentity Number 35202-1234567-1\nDate of Expiry 12.03.2031"),
    )

    @Test fun carRegistration() = assertEquals(DocType.Document, type("Vehicle Registration Certificate\nRegistration No LEB-21-4471\nChassis No NZE141-123\nToken Tax paid upto 30-06-2027"))

    @Test fun unclearPagesPickNothing() {
        assertNull(type("Hello, see you tomorrow at 5."))
        assertNull(type(""))
        // A doctor's clinic bill mixes both: not clear enough to choose.
        assertNull(type("Dr. Saima clinic bill\nConsultation 2000\nTab Panadol"))
    }

    @Test fun wordsAreMatchedWhole() {
        // "billion" and "tablet computer" style false hits must not count as "bill" / "tab".
        assertEquals(0, DocTypes.guess("Pakistan has a billion dreams").scores[DocType.Bill])
    }

    @Test fun listsAreNeverGuessed() {
        // "List / note" is always the user's choice.
        assertEquals(false, DocTypes.guess("1. Milk\n2. Eggs\n3. Bread").type == DocType.Note)
    }
}

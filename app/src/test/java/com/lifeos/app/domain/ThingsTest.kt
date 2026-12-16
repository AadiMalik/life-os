package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ThingsTest {
    @Test fun rupeesTheWayTheyAreSaid() {
        assertEquals("Rs 7,450", Rupees.short(7450))
        assertEquals("Rs 1.6 lac", Rupees.short(160_000))
        assertEquals("Rs 52 lac", Rupees.short(5_200_000))
        assertEquals("Rs 2.4 crore", Rupees.short(24_000_000))
        assertEquals("Rs 1 crore", Rupees.short(10_000_000))
        assertEquals("Rs 5,200,000", Rupees.full(5_200_000))
    }

    @Test fun parsing() {
        assertEquals(5_200_000L, Rupees.parse("52 lac"))
        assertEquals(5_200_000L, Rupees.parse("52 Lakh"))
        assertEquals(24_000_000L, Rupees.parse("2.4 crore"))
        assertEquals(160_000L, Rupees.parse("1,60,000"))
        assertEquals(7450L, Rupees.parse("Rs. 7450/-"))
        assertEquals(15_000L, Rupees.parse("15k"))
        assertEquals(5_200_000L, Rupees.parse("52 لاکھ"))
        assertNull(Rupees.parse("  "))
        assertEquals(-1L, Rupees.parse("expensive"))
    }

    @Test fun warranty() {
        val today = LocalDate.of(2026, 12, 16)
        assertNull(Things.warranty(null, today))
        assertEquals(Warranty(WarrantyState.Active, 105), Things.warranty(LocalDate.of(2027, 3, 31), today))
        assertEquals(WarrantyState.EndingSoon, Things.warranty(LocalDate.of(2026, 12, 28), today)!!.state)
        assertEquals(WarrantyState.Ended, Things.warranty(LocalDate.of(2026, 12, 1), today)!!.state)
    }

    @Test fun worthByKind() {
        val (total, kinds) = Things.worth(listOf(AssetKind.Car to 5_200_000L, AssetKind.Gold to 1_000_000L, AssetKind.Car to 300_000L, AssetKind.House to null))
        assertEquals(6_500_000L, total)
        assertEquals(listOf(AssetKind.Car to 5_500_000L, AssetKind.Gold to 1_000_000L), kinds)
    }

    @Test fun worthSummary() {
        val s = Things.summary(
            listOf(AssetKind.Car to 5_200_000L, AssetKind.Gold to 1_000_000L, AssetKind.Car to 300_000L, AssetKind.House to null),
            listOf(7_450L, null, 2_180L),
        )
        assertEquals(6_500_000L, s.total)
        assertEquals(listOf(KindWorth(AssetKind.Car, 5_500_000, 2), KindWorth(AssetKind.Gold, 1_000_000, 1), KindWorth(AssetKind.House, 0, 1)), s.kinds)
        assertEquals(1, s.unvalued)
        assertEquals(9_630L, s.owed)
        assertEquals(6_490_370L, s.net)
    }

    @Test fun assetForm() {
        assertEquals(Things.AssetProblem.TitleMissing, Things.checkAsset(" ", "", "", ""))
        assertEquals(Things.AssetProblem.BadValue, Things.checkAsset("TV", "lots", "", ""))
        assertEquals(Things.AssetProblem.BadDate, Things.checkAsset("TV", "1.6 lac", "", "next year"))
        assertNull(Things.checkAsset("TV", "1.6 lac", "2025-03-01", "Mar 31, 2027"))
    }
}

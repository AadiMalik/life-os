package com.lifeos.app.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Kinds of asset, with the short tag shown on each row (as in the design). */
enum class AssetKind(val tag: String) {
    Car("CAR"), Motorbike("BIKE"), House("HOME"), Plot("PLOT"), Gold("GOLD"), Electronics("TECH"), Appliance("APPL"), Furniture("FURN"), Other("ITEM");

    companion object {
        fun fromName(name: String?): AssetKind = entries.firstOrNull { it.name == name } ?: Other
    }
}

/** Rupee amounts the way people in Pakistan say them: Rs 7,450 · Rs 1.6 lac · Rs 2.4 crore. */
object Rupees {
    const val LAC = 100_000L
    const val CRORE = 10_000_000L

    fun full(v: Long): String = "Rs " + NumberFormat.getIntegerInstance(Locale.ENGLISH).format(v)

    fun short(v: Long): String = when {
        v >= CRORE -> "Rs ${oneDecimal(v, CRORE)} crore"
        v >= LAC -> "Rs ${oneDecimal(v, LAC)} lac"
        else -> full(v)
    }

    private fun oneDecimal(v: Long, unit: Long) =
        BigDecimal(v).divide(BigDecimal(unit), 1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    /** "52 lac", "52 lakh", "2.4 crore", "1,60,000", "Rs 7450", "15k". Blank gives null, nonsense gives -1. */
    fun parse(text: String): Long? {
        val t = text.trim().lowercase(Locale.ENGLISH).replace(Regex("rs\\.?|pkr|/-"), "").replace(",", "").trim()
        if (t.isEmpty()) return null
        val m = Regex("^(\\d+(?:\\.\\d+)?)\\s*(crore|cr|lakh|lac|lacs|lakhs|l|thousand|k|hazar|hazaar|کروڑ|لاکھ|ہزار)?$").matchEntire(t) ?: return -1
        val n = BigDecimal(m.groupValues[1])
        val unit = when (m.groupValues[2]) {
            "crore", "cr", "کروڑ" -> CRORE
            "lakh", "lac", "lacs", "lakhs", "l", "لاکھ" -> LAC
            "thousand", "k", "hazar", "hazaar", "ہزار" -> 1_000L
            else -> 1L
        }
        val v = n.multiply(BigDecimal(unit)).setScale(0, RoundingMode.HALF_UP)
        return if (v > BigDecimal(1_000_000_000_000L)) -1 else v.toLong()
    }
}

enum class WarrantyState { Active, EndingSoon, Ended }

data class Warranty(val state: WarrantyState, val daysLeft: Long)

object Things {
    const val SOON_DAYS = 30L

    fun warranty(until: LocalDate?, today: LocalDate): Warranty? {
        until ?: return null
        val left = ChronoUnit.DAYS.between(today, until)
        val state = when {
            left < 0 -> WarrantyState.Ended
            left <= SOON_DAYS -> WarrantyState.EndingSoon
            else -> WarrantyState.Active
        }
        return Warranty(state, left)
    }

    /** Total value and each kind's share of it, biggest first. Assets without a value count as zero. */
    fun worth(values: List<Pair<AssetKind, Long?>>): Pair<Long, List<Pair<AssetKind, Long>>> {
        val total = values.sumOf { it.second ?: 0L }
        val byKind = values.groupBy({ it.first }, { it.second ?: 0L }).mapValues { it.value.sum() }
            .filter { it.value > 0 }.toList().sortedByDescending { it.second }
        return total to byKind
    }

    /**
     * The Worth screen: value by kind (with how many assets), assets without a value, unpaid bills
     * (what is owed now) and worth after paying them.
     */
    fun summary(assets: List<Pair<AssetKind, Long?>>, unpaidBills: List<Long?>): WorthSummary {
        val (total, _) = worth(assets)
        val kinds = assets.groupBy { it.first }.map { (k, l) -> KindWorth(k, l.sumOf { it.second ?: 0L }, l.size) }
            .sortedWith(compareByDescending<KindWorth> { it.value }.thenByDescending { it.count })
        val owed = unpaidBills.sumOf { it ?: 0L }
        return WorthSummary(total, kinds, assets.count { it.second == null || it.second == 0L }, owed, total - owed)
    }

    enum class AssetProblem { TitleMissing, BadValue, BadDate }

    fun checkAsset(title: String, value: String, purchase: String, warranty: String): AssetProblem? = when {
        title.isBlank() -> AssetProblem.TitleMissing
        Rupees.parse(value) == -1L -> AssetProblem.BadValue
        ScanReview.parseDate(purchase) == LocalDate.MIN || ScanReview.parseDate(warranty) == LocalDate.MIN -> AssetProblem.BadDate
        else -> null
    }
}

data class KindWorth(val kind: AssetKind, val value: Long, val count: Int)

data class WorthSummary(val total: Long, val kinds: List<KindWorth>, val unvalued: Int, val owed: Long, val net: Long)

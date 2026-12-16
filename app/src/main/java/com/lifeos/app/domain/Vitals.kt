package com.lifeos.app.domain

import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** What a reading measures. Stored by name. Units are fixed: mg/dL, mmHg and kg are what Pakistani labs and clinics use. */
enum class VitalType(val unit: String) {
    Sugar("mg/dL"), BloodPressure("mmHg"), Weight("kg"), Height("cm");

    companion object {
        fun fromName(name: String?): VitalType? = entries.firstOrNull { it.name == name }
    }
}

/** When a sugar reading was taken; the same number means different things before and after food. */
enum class SugarTiming {
    Fasting, BeforeMeal, AfterMeal, Random;

    companion object {
        fun fromName(name: String?): SugarTiming? = entries.firstOrNull { it.name == name }
    }
}

enum class VitalProblem { Empty, NotANumber, OutOfRange, BpOrder, BadTime, FutureTime }

data class VitalReading(val value: Double, val value2: Double? = null)

/** One reading on the chart. [value2] is the diastolic number for blood pressure. */
data class VitalPoint(val at: LocalDateTime, val value: Double, val value2: Double? = null)

data class VitalSummary(val count: Int, val average: Double, val average2: Double?, val lowest: VitalPoint, val highest: VitalPoint)

/**
 * Input checks and chart maths for the vitals log. The limits only catch typing mistakes
 * (a sugar of 1200, a weight of 0); they never say whether a reading is good or bad:
 * the app gives no medical advice.
 */
object Vitals {
    private val sugarRange = 20.0..600.0
    private val systolicRange = 50.0..260.0
    private val diastolicRange = 30.0..180.0
    private val weightRange = 1.0..300.0
    private val heightRange = 30.0..250.0
    val DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    /** Blood pressure may be typed as "120/80" in the first box. */
    fun parse(type: VitalType, first: String, second: String = ""): Pair<VitalReading?, VitalProblem?> {
        var a = first.trim()
        var b = second.trim()
        if (type == VitalType.BloodPressure && b.isEmpty() && '/' in a) {
            b = a.substringAfter('/').trim(); a = a.substringBefore('/').trim()
        }
        if (a.isEmpty() || (type == VitalType.BloodPressure && b.isEmpty())) return null to VitalProblem.Empty
        val v1 = a.replace(',', '.').toDoubleOrNull() ?: return null to VitalProblem.NotANumber
        val v2 = if (type == VitalType.BloodPressure) b.replace(',', '.').toDoubleOrNull() ?: return null to VitalProblem.NotANumber else null
        val ok = when (type) {
            VitalType.Sugar -> v1 in sugarRange
            VitalType.Weight -> v1 in weightRange
            VitalType.Height -> v1 in heightRange
            VitalType.BloodPressure -> v1 in systolicRange && v2!! in diastolicRange
        }
        if (!ok) return null to VitalProblem.OutOfRange
        if (type == VitalType.BloodPressure && v1 <= v2!!) return null to VitalProblem.BpOrder
        return VitalReading(v1, v2) to null
    }

    /** "2026-12-16 08:10". A few minutes ahead is allowed for a phone clock that is slightly behind. */
    fun parseTime(text: String, now: LocalDateTime): Pair<LocalDateTime?, VitalProblem?> {
        val t = try { LocalDateTime.parse(text.trim(), DATE_TIME) } catch (_: DateTimeParseException) { return null to VitalProblem.BadTime }
        return if (t.isAfter(now.plusMinutes(5))) null to VitalProblem.FutureTime else t to null
    }

    /** "132", "128/82", "72.5". Latin digits in every language, like the units. */
    fun format(type: VitalType, value: Double, value2: Double? = null): String = when (type) {
        VitalType.Weight, VitalType.Height -> String.format(Locale.US, "%.1f", value).removeSuffix(".0")
        VitalType.BloodPressure -> "${value.toInt()}/${value2?.toInt() ?: "?"}"
        VitalType.Sugar -> value.toInt().toString()
    }

    /** Readings from the last [days] days, oldest first (the order the chart draws them). */
    fun window(points: List<VitalPoint>, days: Long, now: LocalDateTime): List<VitalPoint> {
        val from = now.minusDays(days)
        return points.filter { !it.at.isBefore(from) && !it.at.isAfter(now.plusMinutes(5)) }.sortedBy { it.at }
    }

    /** Lowest and highest go by the first number (systolic for blood pressure). */
    fun summary(points: List<VitalPoint>): VitalSummary? {
        if (points.isEmpty()) return null
        val seconds = points.mapNotNull { it.value2 }
        return VitalSummary(
            count = points.size,
            average = points.map { it.value }.average(),
            average2 = if (seconds.isEmpty()) null else seconds.average(),
            lowest = points.minBy { it.value },
            highest = points.maxBy { it.value },
        )
    }

    /** A y-axis from a round number below the data to a round number above it, in [ticks] even steps. */
    fun axis(values: List<Double>, ticks: Int = 4): List<Double> {
        if (values.isEmpty()) return emptyList()
        var lo = values.min()
        var hi = values.max()
        if (hi - lo < 1e-9) { lo -= 5; hi += 5 }
        val raw = (hi - lo) / ticks
        val mag = 10.0.pow(floor(log10(raw)))
        val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * mag }.first { it >= raw }
        val start = floor(lo / step) * step
        val end = ceil(hi / step) * step
        val n = ((end - start) / step).toInt().coerceAtLeast(1)
        return (0..n).map { start + it * step }
    }

    /** Where [at] sits between the start and end of the window, 0 to 1, for the x position. */
    fun fraction(at: LocalDateTime, from: LocalDateTime, to: LocalDateTime): Float {
        val total = Duration.between(from, to).seconds.toDouble()
        if (total <= 0) return 1f
        return (Duration.between(from, at).seconds / total).toFloat().coerceIn(0f, 1f)
    }
}

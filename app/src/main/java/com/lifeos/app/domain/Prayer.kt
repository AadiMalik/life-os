package com.lifeos.app.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

enum class PrayerName { Fajr, Sunrise, Dhuhr, Asr, Maghrib, Isha }

/** Twilight angles (or a fixed gap after sunset for Isha) of the common calculation methods. */
enum class PrayerMethod(val fajr: Double, val isha: Double, val ishaMinutes: Int = 0) {
    Karachi(18.0, 18.0), MuslimWorldLeague(18.0, 17.0), Isna(15.0, 15.0), UmmAlQura(18.5, 0.0, 90), Egypt(19.5, 17.5)
}

/** Asr when a shadow is twice (Hanafi) or once (Shafi'i, Maliki, Hanbali) an object's length. */
enum class AsrRule(val factor: Double) { Hanafi(2.0), Shafii(1.0) }

data class Place(val name: String, val lat: Double, val lng: Double, val zone: String)

/**
 * Prayer times from the sun's position: no internet, no data files. The standard method
 * (as in PrayTimes.org): sun declination and equation of time for the day, then the time the
 * sun reaches each angle. Good to a minute or two, like printed timetables.
 */
object PrayerTimes {
    fun forDay(date: LocalDate, place: Place, method: PrayerMethod = PrayerMethod.Karachi, asr: AsrRule = AsrRule.Hanafi): Map<PrayerName, LocalDateTime> {
        val zone = ZoneId.of(place.zone)
        val offset = zone.rules.getOffset(date.atTime(12, 0)).totalSeconds / 3600.0
        val jd = julian(date) - place.lng / (15 * 24)
        // First guesses (hours), then one refinement with the sun's position at those times.
        var t = doubleArrayOf(5.0, 6.0, 12.0, 13.0, 18.0, 18.0)
        repeat(2) { t = compute(jd, t.map { it / 24 }.toDoubleArray(), place.lat, method, asr) }
        val sunset = t[4]
        val night = 24 - (sunset - t[1])
        // Far north or south the sun may never reach the angle: use a share of the night instead.
        if (t[0].isNaN()) t[0] = t[1] - method.fajr / 60 * night
        if (method.ishaMinutes > 0) t[5] = sunset + method.ishaMinutes / 60.0
        else if (t[5].isNaN()) t[5] = sunset + method.isha / 60 * night
        return PrayerName.entries.mapIndexed { i, p ->
            val hours = t[i] + offset - place.lng / 15
            p to toDateTime(date, hours)
        }.toMap()
    }

    /** The next prayer (not sunrise) after [now], looking into tomorrow if needed. */
    fun next(now: LocalDateTime, place: Place, method: PrayerMethod, asr: AsrRule): Pair<PrayerName, LocalDateTime> {
        for (d in 0L..1L) {
            val times = forDay(now.toLocalDate().plusDays(d), place, method, asr)
            times.entries.filter { it.key != PrayerName.Sunrise }.sortedBy { it.value }.firstOrNull { it.value.isAfter(now) }?.let { return it.key to it.value }
        }
        error("no prayer in two days")
    }

    private fun compute(jd: Double, t: DoubleArray, lat: Double, m: PrayerMethod, asr: AsrRule) = doubleArrayOf(
        sunAngleTime(jd, m.fajr, t[0], lat, ccw = true),
        sunAngleTime(jd, 0.833, t[1], lat, ccw = true),
        midDay(jd, t[2]),
        asrTime(jd, asr.factor, t[3], lat),
        sunAngleTime(jd, 0.833, t[4], lat, ccw = false),
        sunAngleTime(jd, m.isha, t[5], lat, ccw = false),
    )

    private fun toDateTime(date: LocalDate, hours: Double): LocalDateTime {
        val minutes = Math.round(hours * 60).toInt()
        return date.atStartOfDay().plusMinutes(minutes.toLong())
    }

    private fun julian(d: LocalDate): Double {
        var y = d.year; var m = d.monthValue
        if (m <= 2) { y -= 1; m += 12 }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + d.dayOfMonth + b - 1524.5
    }

    /** Declination and equation of time for a Julian date. */
    private fun sun(jd: Double): Pair<Double, Double> {
        val d = jd - 2451545.0
        val g = fix(357.529 + 0.98560028 * d, 360.0)
        val q = fix(280.459 + 0.98564736 * d, 360.0)
        val l = fix(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g), 360.0)
        val e = 23.439 - 0.00000036 * d
        val ra = fix(datan2(dcos(e) * dsin(l), dcos(l)) / 15, 24.0)
        val eqt = q / 15 - ra
        return dasin(dsin(e) * dsin(l)) to eqt
    }

    private fun midDay(jd: Double, t: Double): Double = fix(12 - sun(jd + t).second, 24.0)

    private fun sunAngleTime(jd: Double, angle: Double, t: Double, lat: Double, ccw: Boolean): Double {
        val decl = sun(jd + t).first
        val noon = midDay(jd, t)
        val v = (-dsin(angle) - dsin(decl) * dsin(lat)) / (dcos(decl) * dcos(lat))
        if (v < -1 || v > 1) return Double.NaN
        val h = dacos(v) / 15
        return noon + if (ccw) -h else h
    }

    private fun asrTime(jd: Double, factor: Double, t: Double, lat: Double): Double {
        val decl = sun(jd + t).first
        val angle = -Math.toDegrees(atan(1 / (factor + tan(Math.toRadians(abs(lat - decl))))))
        return sunAngleTime(jd, angle, t, lat, ccw = false)
    }

    private fun fix(a: Double, b: Double): Double { val r = a - b * floor(a / b); return if (r < 0) r + b else r }
    private fun dsin(d: Double) = sin(Math.toRadians(d))
    private fun dcos(d: Double) = cos(Math.toRadians(d))
    private fun dasin(x: Double) = Math.toDegrees(asin(x))
    private fun dacos(x: Double) = Math.toDegrees(acos(x))
    private fun datan2(y: Double, x: Double) = Math.toDegrees(atan2(y, x))
}

object Qibla {
    private const val KAABA_LAT = 21.4225
    private const val KAABA_LNG = 39.8262

    /** Direction to the Kaaba in degrees from true north, clockwise (great-circle start bearing). */
    fun bearing(lat: Double, lng: Double): Double {
        val p1 = Math.toRadians(lat)
        val p2 = Math.toRadians(KAABA_LAT)
        val dl = Math.toRadians(KAABA_LNG - lng)
        val b = Math.toDegrees(atan2(sin(dl) * cos(p2), cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)))
        return (b + 360) % 360
    }

    /** "N", "NE", "WSW"…: a 16-point compass word for a bearing. */
    fun compassPoint(deg: Double): String {
        val names = listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
        return names[(((deg % 360) + 360) % 360 / 22.5 + 0.5).toInt() % 16]
    }
}

/** Cities to choose from without location access (the phone's location can be used too). */
object PrayerCities {
    val all = listOf(
        Place("Lahore", 31.5204, 74.3587, "Asia/Karachi"), Place("Karachi", 24.8607, 67.0011, "Asia/Karachi"),
        Place("Islamabad", 33.6844, 73.0479, "Asia/Karachi"), Place("Rawalpindi", 33.5651, 73.0169, "Asia/Karachi"),
        Place("Faisalabad", 31.4504, 73.1350, "Asia/Karachi"), Place("Multan", 30.1575, 71.5249, "Asia/Karachi"),
        Place("Peshawar", 34.0151, 71.5249, "Asia/Karachi"), Place("Quetta", 30.1798, 66.9750, "Asia/Karachi"),
        Place("Hyderabad", 25.3960, 68.3578, "Asia/Karachi"), Place("Gujranwala", 32.1877, 74.1945, "Asia/Karachi"),
        Place("Sialkot", 32.4945, 74.5229, "Asia/Karachi"), Place("Bahawalpur", 29.3956, 71.6836, "Asia/Karachi"),
        Place("Sargodha", 32.0836, 72.6711, "Asia/Karachi"), Place("Sukkur", 27.7052, 68.8574, "Asia/Karachi"),
        Place("Abbottabad", 34.1688, 73.2215, "Asia/Karachi"), Place("Muzaffarabad", 34.3700, 73.4711, "Asia/Karachi"),
        Place("Gilgit", 35.9208, 74.3080, "Asia/Karachi"), Place("Mingora", 34.7717, 72.3600, "Asia/Karachi"),
        Place("Makkah", 21.4225, 39.8262, "Asia/Riyadh"), Place("Madinah", 24.4672, 39.6111, "Asia/Riyadh"),
        Place("Riyadh", 24.7136, 46.6753, "Asia/Riyadh"), Place("Jeddah", 21.4858, 39.1925, "Asia/Riyadh"),
        Place("Dubai", 25.2048, 55.2708, "Asia/Dubai"), Place("Abu Dhabi", 24.4539, 54.3773, "Asia/Dubai"),
        Place("Doha", 25.2854, 51.5310, "Asia/Qatar"), Place("Kuwait City", 29.3759, 47.9774, "Asia/Kuwait"),
        Place("Muscat", 23.5880, 58.3829, "Asia/Muscat"), Place("Manama", 26.2285, 50.5860, "Asia/Bahrain"),
        Place("London", 51.5074, -0.1278, "Europe/London"), Place("Birmingham", 52.4862, -1.8904, "Europe/London"),
        Place("Manchester", 53.4808, -2.2426, "Europe/London"), Place("Bradford", 53.7960, -1.7594, "Europe/London"),
        Place("New York", 40.7128, -74.0060, "America/New_York"), Place("Chicago", 41.8781, -87.6298, "America/Chicago"),
        Place("Houston", 29.7604, -95.3698, "America/Chicago"), Place("Toronto", 43.6532, -79.3832, "America/Toronto"),
        Place("Sydney", -33.8688, 151.2093, "Australia/Sydney"), Place("Kuala Lumpur", 3.1390, 101.6869, "Asia/Kuala_Lumpur"),
        Place("Istanbul", 41.0082, 28.9784, "Europe/Istanbul"), Place("Oslo", 59.9139, 10.7522, "Europe/Oslo"),
    )
}

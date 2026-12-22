package com.zirakusa.calendario.data

import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

/** A day of the Chinese lunar calendar: year (the one its New Year opened), month 1–12 (and if it is the leap one) and day 1–30. */
data class LunarDate(val year: Int, val month: Int, val leap: Boolean, val day: Int) {
    /** 0–59 in the sixty-year cycle (0 = jiǎzǐ): stem = cycle % 10, branch (animal) = cycle % 12. */
    val cycle: Int get() = Math.floorMod(year - 4, 60)
    val stem: Int get() = cycle % 10
    val animal: Int get() = cycle % 12
}

/** Traditional days of the lunar calendar. */
enum class LunarFestival(val month: Int, val day: Int) {
    NEW_YEAR(1, 1), LANTERN(1, 15), DRAGON_BOAT(5, 5), QIXI(7, 7), GHOST(7, 15), MID_AUTUMN(8, 15), DOUBLE_NINTH(9, 9),
    LABA(12, 8), NEW_YEARS_EVE(12, 30),
}

/**
 * The Chinese lunar calendar computed on the phone (no tables, no network): new moons and the sun's longitude from
 * the classic formulas of astronomical almanacs (mean new moon with the main periodic terms; the sun with its equation
 * of centre), with the rules of the calendar: Beijing's day (UTC+8), month 11 holds the winter solstice, and in a year
 * of 13 months the first month without a principal solar term is the leap one. Good from 1900 to 2100; a new moon or
 * a solar term within minutes of midnight could fall on the neighbouring day.
 */
object Lunar {
    private const val SYNODIC = 29.530588861
    private const val TZ = 8.0 / 24
    private const val RAD = PI / 180

    /** Julian Day Number of a date (noon). */
    fun jdn(d: LocalDate): Long = d.toEpochDay() + 2440588L

    /** Julian Ephemeris Day of the new moon number [k] (k = 0 near 6 Jan 2000). */
    fun newMoon(k: Double): Double {
        val t = k / 1236.85; val t2 = t * t; val t3 = t2 * t
        val jde = 2451550.09766 + SYNODIC * k + 0.00015437 * t2 - 0.000000150 * t3 + 0.00000000073 * t2 * t2
        val e = 1 - 0.002516 * t - 0.0000074 * t2
        val m = (2.5534 + 29.10535670 * k - 0.0000014 * t2 - 0.00000011 * t3) * RAD
        val mp = (201.5643 + 385.81693528 * k + 0.0107582 * t2 + 0.00001238 * t3) * RAD
        val f = (160.7108 + 390.67050284 * k - 0.0016118 * t2 - 0.00000227 * t3) * RAD
        val om = (124.7746 - 1.56375588 * k + 0.0020672 * t2 + 0.00000215 * t3) * RAD
        val c = -0.40720 * sin(mp) + 0.17241 * e * sin(m) + 0.01608 * sin(2 * mp) + 0.01039 * sin(2 * f) +
            0.00739 * e * sin(mp - m) - 0.00514 * e * sin(mp + m) + 0.00208 * e * e * sin(2 * m) - 0.00111 * sin(mp - 2 * f) -
            0.00057 * sin(mp + 2 * f) + 0.00056 * e * sin(2 * mp + m) - 0.00042 * sin(3 * mp) + 0.00042 * e * sin(m + 2 * f) +
            0.00038 * e * sin(m - 2 * f) - 0.00024 * e * sin(2 * mp - m) - 0.00017 * sin(om) - 0.00007 * sin(mp + 2 * m) +
            0.00004 * sin(2 * mp - 2 * f) + 0.00004 * sin(3 * m) + 0.00003 * sin(mp + m - 2 * f) + 0.00003 * sin(2 * mp + 2 * f) -
            0.00003 * sin(mp + m + 2 * f) + 0.00003 * sin(mp - m + 2 * f) - 0.00002 * sin(mp - m - 2 * f) - 0.00002 * sin(3 * mp + m) +
            0.00002 * sin(4 * mp)
        return jde + c - deltaT(jde) / 86400
    }

    /** Terrestrial minus universal time, in seconds (a smooth fit, enough for whole days). */
    private fun deltaT(jd: Double): Double {
        val y = 2000 + (jd - 2451545) / 365.25
        val u = y - 2000
        return if (y < 1986) 45.45 + 1.067 * (y - 1975) - (y - 1975) * (y - 1975) / 260 else 62.92 + 0.32217 * u + 0.005589 * u * u
    }

    /** The sun's apparent longitude, in degrees 0–360, at Julian Day [jd]. */
    fun sunLongitude(jd: Double): Double {
        val t = (jd - 2451545.0) / 36525
        val l0 = 280.46646 + 36000.76983 * t + 0.0003032 * t * t
        val m = (357.52911 + 35999.05029 * t - 0.0001537 * t * t) * RAD
        val c = (1.914602 - 0.004817 * t - 0.000014 * t * t) * sin(m) + (0.019993 - 0.000101 * t) * sin(2 * m) + 0.000289 * sin(3 * m)
        val om = (125.04 - 1934.136 * t) * RAD
        return Math.floorMod(((l0 + c - 0.00569 - 0.00478 * sin(om)) * 1e6).toLong(), 360_000_000L) / 1e6
    }

    /** The Beijing day number (JDN) on which new moon [k] falls. */
    private fun newMoonDay(k: Long): Long = floor(newMoon(k.toDouble()) + 0.5 + TZ).toLong()

    /** The sun's longitude at the start (Beijing midnight) of day [jdn]. */
    private fun sunAtDayStart(jdn: Long): Double = sunLongitude(jdn - 0.5 - TZ)

    /** Which 30° sign the sun is in at the start of day [jdn] (a principal term is passed when it changes). */
    private fun sign(jdn: Long): Int = (sunAtDayStart(jdn) / 30).toInt()

    private fun kOf(jdn: Long): Long = floor((jdn - 2451550.09766) / SYNODIC).toLong()

    /** The first day of month 11 (the one with the winter solstice) of Gregorian [year]. */
    private fun month11(year: Int): Long {
        val dec31 = jdn(LocalDate.of(year, 12, 31))
        var k = kOf(dec31) + 1
        while (newMoonDay(k) > dec31) k--
        // If the sun is already past the solstice at that new moon, month 11 began one moon earlier.
        return if (sign(newMoonDay(k)) >= 9) newMoonDay(k - 1) else newMoonDay(k)
    }

    /** In a 13-month year from [a11], how many months after it the leap month comes. */
    private fun leapOffset(a11: Long): Int {
        var k = kOf(a11) + 1
        while (newMoonDay(k) > a11) k--
        var i = 1
        var arc = sign(newMoonDay(k + i))
        var last: Int
        do { last = arc; i++; arc = sign(newMoonDay(k + i)) } while (arc != last && i < 14)
        return i - 1
    }

    /** [date] in the Chinese lunar calendar, or null outside 1900–2100. */
    fun of(date: LocalDate): LunarDate? {
        if (date.year !in 1900..2100) return null
        val day = jdn(date)
        var k = kOf(day) + 1
        var start = newMoonDay(k)
        while (start > day) { k--; start = newMoonDay(k) }
        var a11 = month11(date.year)
        var b11 = a11
        var year: Int
        if (a11 >= start) { year = date.year; a11 = month11(date.year - 1) } else { year = date.year + 1; b11 = month11(date.year + 1) }
        val lunarDay = (day - start + 1).toInt()
        val diff = floor((start - a11) / 29.0).toInt()
        var leap = false
        var month = diff + 11
        if (b11 - a11 > 365) {
            val leapDiff = leapOffset(a11)
            if (diff >= leapDiff) { month = diff + 10; if (diff == leapDiff) leap = true }
        }
        if (month > 12) month -= 12
        if (month >= 11 && diff < 4) year -= 1
        return LunarDate(year, month, leap, lunarDay)
    }

    /** The traditional festival on [date], if any (New Year's Eve is the last day of month 12, 29 or 30). */
    fun festival(date: LocalDate): LunarFestival? {
        val l = of(date) ?: return null
        if (l.leap) return null
        if (l.month == 12 && of(date.plusDays(1))?.let { it.month == 1 && it.day == 1 } == true) return LunarFestival.NEW_YEARS_EVE
        return LunarFestival.entries.firstOrNull { it != LunarFestival.NEW_YEARS_EVE && it.month == l.month && it.day == l.day }
    }

    /**
     * The solar term that begins on [date] (Beijing day), 0–23 counted from «Inicio de la primavera» (sun at 315°), or null.
     * Even numbers are the 12 «nodes», odd ones the 12 principal terms.
     */
    fun solarTerm(date: LocalDate): Int? {
        val day = jdn(date)
        val a = sunAtDayStart(day); val b = sunAtDayStart(day + 1)
        val ia = (a / 15).toInt(); val ib = (b / 15).toInt() % 24
        if (ia == ib) return null
        return Math.floorMod(ib - 21, 24)
    }
}

/** The Islamic (Hijri, Umm al-Qura) date of a day, moved [adjust] days («Ajuste del Ramadán», −2 to +2). Null out of range. */
object Hijri {
    data class Date(val year: Int, val month: Int, val day: Int)

    fun of(date: LocalDate, adjust: Int = 0): Date? = runCatching {
        val h = HijrahDate.from(date.plusDays(adjust.coerceIn(-2, 2).toLong()))
        Date(h.get(ChronoField.YEAR), h.get(ChronoField.MONTH_OF_YEAR), h.get(ChronoField.DAY_OF_MONTH))
    }.getOrNull()
}

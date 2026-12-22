package com.zirakusa.calendario.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** When a series happens and where it ends («Fin de repetición»: nunca, hasta una fecha, tras N veces). Pure. */
object Recurrence {
    /** Whether the rule of [e] lands on [day] (ignoring its end and the days taken out). */
    fun matches(e: Event, day: LocalDate): Boolean {
        val first = e.firstDay
        if (day.isBefore(first)) return false
        return when (e.recur) {
            Recur.NONE -> day == first
            Recur.DAILY -> true
            Recur.WEEKLY -> day.dayOfWeek == first.dayOfWeek
            // Monthly on the 31st skips shorter months; yearly on 29 Feb, other years.
            Recur.MONTHLY -> day.dayOfMonth == first.dayOfMonth
            Recur.YEARLY -> day.dayOfMonth == first.dayOfMonth && day.month == first.month
        }
    }

    /** The [n]th start of the rule (0 = the first), counting the days taken out too (as calendars do). */
    fun nth(e: Event, n: Int): LocalDate {
        val first = e.firstDay
        return when (e.recur) {
            Recur.NONE -> first
            Recur.DAILY -> first.plusDays(n.toLong())
            Recur.WEEKLY -> first.plusWeeks(n.toLong())
            Recur.MONTHLY, Recur.YEARLY -> {
                var found = -1; var step = 0L; var day = first
                while (found < n) {
                    val candidate = if (e.recur == Recur.MONTHLY) first.withDayOfMonth(1).plusMonths(step) else first.withDayOfMonth(1).plusYears(step)
                    if (first.dayOfMonth <= candidate.lengthOfMonth()) { found++; day = candidate.withDayOfMonth(first.dayOfMonth) }
                    step++
                }
                day
            }
        }
    }

    /** The day of the last start, or null when it never ends. */
    fun lastStart(e: Event): LocalDate? = when {
        e.recur == Recur.NONE -> e.firstDay
        e.count != null -> nth(e, (e.count - 1).coerceAtLeast(0)).let { last -> e.until?.let { minOf(it, last) } ?: last }
        else -> e.until
    }

    /** Whether a time of [e] starts on [day]: the rule, before its end, not taken out. [last] is [lastStart] (pass it when looping). */
    fun startsOn(e: Event, day: LocalDate, last: LocalDate? = lastStart(e)): Boolean =
        matches(e, day) && (last == null || !day.isAfter(last)) && day !in e.skip

    /** How many starts of the rule come before [day] (for «este y los siguientes» of a series with a count). */
    fun startsBefore(e: Event, day: LocalDate): Int {
        if (!day.isAfter(e.firstDay)) return 0
        return when (e.recur) {
            Recur.NONE -> 1
            Recur.DAILY -> ChronoUnit.DAYS.between(e.firstDay, day).toInt()
            Recur.WEEKLY -> ((ChronoUnit.DAYS.between(e.firstDay, day) + 6) / 7).toInt()
            else -> generateSequence(0) { it + 1 }.takeWhile { nth(e, it).isBefore(day) }.count()
        }
    }
}

/**
 * The zones to show times in: events are written in their own zone (or the phone's, [phone]) and shown in [display]
 * (the phone's, or «Zona horaria de casa»).
 */
data class TimeView(val phone: ZoneId, val display: ZoneId = phone)

/** Time zones: moving a wall clock time between zones and the list to pick from, with search. Pure. */
object Zones {
    fun shift(t: LocalDateTime, from: ZoneId, to: ZoneId): LocalDateTime =
        if (from == to) t else t.atZone(from).withZoneSameInstant(to).toLocalDateTime()

    /** «GMT-5», «GMT+5:30» at [at]. */
    fun offset(zone: ZoneId, at: java.time.Instant): String {
        val secs = zone.rules.getOffset(at).totalSeconds
        if (secs == 0) return "GMT"
        val sign = if (secs < 0) "-" else "+"; val abs = kotlin.math.abs(secs)
        return "GMT$sign${abs / 3600}" + if (abs % 3600 != 0) ":%02d".format(abs % 3600 / 60) else ""
    }

    /** Region/City zones (no «Etc/», no old aliases), by name. */
    fun all(ids: Set<String> = ZoneId.getAvailableZoneIds()): List<String> = ids
        .filter { id -> id.contains('/') && REGIONS.any { id.startsWith("$it/") } && !id.startsWith("Etc/") && !id.contains("GMT") }
        .sortedBy { city(it) }

    /** «America/Argentina/Buenos_Aires» → «Buenos Aires». */
    fun city(id: String) = id.substringAfterLast('/').replace('_', ' ')

    /** «Buscar ciudad o región»: by city or region, accents and case ignored. */
    fun search(query: String, ids: List<String> = all()): List<String> {
        val q = Calendar.fold(query)
        if (q.isEmpty()) return ids
        return ids.filter { Calendar.fold(it.replace('_', ' ')).contains(q) }
    }

    private val REGIONS = listOf("Africa", "America", "Antarctica", "Asia", "Atlantic", "Australia", "Europe", "Indian", "Pacific")
}

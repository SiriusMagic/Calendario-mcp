package com.zirakusa.calendario.data

import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields

/**
 * One time an event happens, in the zone it is shown in: its start and end then. [origin] is the day of the series it
 * comes from, in the event's own zone (what «solo este» and «este y los siguientes» cut at).
 */
data class Occurrence(val event: Event, val start: LocalDateTime, val end: LocalDateTime, val origin: LocalDate = start.toLocalDate()) {
    val day: LocalDate get() = start.toLocalDate()
    val lastDay: LocalDate get() = if (event.allDay) day.plusDays(event.extraDays) else maxOf(day, end.minusNanos(1).toLocalDate())
    fun covers(date: LocalDate) = !date.isBefore(day) && !date.isAfter(lastDay)
    /** «(2/3)» for an event over several days: which of its days [date] is, and how many. */
    fun dayOf(date: LocalDate): Pair<Int, Int>? {
        val total = ChronoUnit.DAYS.between(day, lastDay).toInt() + 1
        return if (total < 2 || !covers(date)) null else ChronoUnit.DAYS.between(day, date).toInt() + 1 to total
    }
}

/** When events happen and how the months and weeks are laid out. Pure. */
object Calendar {
    /** Whether a repetition of [e] starts on [day] (its end and the days taken out included). */
    fun startsOn(e: Event, day: LocalDate): Boolean = Recurrence.startsOn(e, day)

    /**
     * Every occurrence that touches the days [from]..[to] (both included), by start. With [view], timed events written
     * in another zone are moved to the zone shown; without it, times stay as written.
     */
    fun between(events: List<Event>, from: LocalDate, to: LocalDate, view: TimeView? = null): List<Occurrence> {
        if (to.isBefore(from)) return emptyList()
        return events.flatMap { e ->
            val zone = view?.let { if (e.allDay) null else e.zoneOr(it.phone).takeIf { z -> z != it.display } }
            // Another zone can move a time a day either way: look one day wider, then keep what touches the range.
            val (a, b) = if (zone == null) from to to else from.minusDays(1) to to.plusDays(1)
            val length = ChronoUnit.MINUTES.between(e.start, e.end)
            val last = Recurrence.lastStart(e)
            var day = maxOf(e.firstDay, a.minusDays(e.extraDays))
            val stop = if (last == null) b else minOf(b, last)
            val out = ArrayList<Occurrence>()
            while (!day.isAfter(stop)) {
                if (Recurrence.startsOn(e, day, last)) {
                    val s = day.atTime(e.start.toLocalTime())
                    out += if (zone == null) Occurrence(e, s, s.plusMinutes(length), day)
                    else Occurrence(e, Zones.shift(s, zone, view!!.display), Zones.shift(s.plusMinutes(length), zone, view.display), day)
                }
                day = if (e.recur == Recur.NONE) stop.plusDays(1) else day.plusDays(1)
            }
            if (zone == null) out else out.filter { !it.lastDay.isBefore(from) && !it.day.isAfter(to) }
        }.sortedWith(compareBy<Occurrence>({ it.day }, { !it.event.allDay }, { it.start }, { it.event.id }))
    }

    /** What is on [date]: events that cover it (all-day first, then by time). */
    fun on(events: List<Event>, date: LocalDate, view: TimeView? = null) = between(events, date, date, view).filter { it.covers(date) }

    /** The days of [month] in weeks starting on [firstDay]; null where the week has days of other months. */
    fun weeks(month: YearMonth, firstDay: DayOfWeek): List<List<LocalDate?>> {
        val lead = (month.atDay(1).dayOfWeek.value - firstDay.value + 7) % 7
        val cells = List(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
        return cells.chunked(7).map { it + List(7 - it.size) { null } }
    }

    /** The week (7 days) that holds [day]. */
    fun week(day: LocalDate, firstDay: DayOfWeek): List<LocalDate> {
        val start = day.minusDays(((day.dayOfWeek.value - firstDay.value + 7) % 7).toLong())
        return (0L until 7L).map { start.plusDays(it) }
    }

    /** ISO week number («Mostrar los números de la semana»). */
    fun weekNumber(day: LocalDate) = day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)

    /** The week number when weeks start on [firstDay]: ISO's rule for Monday, else the week holding 1 January is the first. */
    fun weekNumber(day: LocalDate, firstDay: DayOfWeek): Int =
        if (firstDay == DayOfWeek.MONDAY) weekNumber(day) else day.get(java.time.temporal.WeekFields.of(firstDay, 1).weekOfWeekBasedYear())

    /** Days from [today] to the next time [e] happens (0 = today), for «Días importantes»; null if never again. */
    fun daysUntil(e: Event, today: LocalDate): Long? =
        between(listOf(e), today, today.plusDays(400)).firstOrNull { !it.day.isBefore(today) }?.let { ChronoUnit.DAYS.between(today, it.day) }

    /** Without accents or case: «reunion» finds «Reunión». */
    fun fold(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase().trim()

    /** «Buscar»: events whose title, place or notes contain [query]. */
    fun search(events: List<Event>, query: String): List<Event> {
        val q = fold(query)
        if (q.isEmpty()) return emptyList()
        return events.filter { fold(it.title).contains(q) || fold(it.location).contains(q) || fold(it.notes).contains(q) }
    }
}

/** Ecuador's national holidays (Ajustes › Fiestas nacionales): dates of the law, Carnaval and Viernes Santo from Easter. */
enum class Holiday { NEW_YEAR, CARNIVAL, GOOD_FRIDAY, LABOUR, PICHINCHA, INDEPENDENCE, GUAYAQUIL, SOULS, CUENCA, CHRISTMAS }

object Holidays {
    fun ecuador(year: Int): List<Pair<LocalDate, Holiday>> {
        val easter = easter(year)
        return listOf(
            LocalDate.of(year, 1, 1) to Holiday.NEW_YEAR, easter.minusDays(48) to Holiday.CARNIVAL, easter.minusDays(47) to Holiday.CARNIVAL,
            easter.minusDays(2) to Holiday.GOOD_FRIDAY, LocalDate.of(year, 5, 1) to Holiday.LABOUR, LocalDate.of(year, 5, 24) to Holiday.PICHINCHA,
            LocalDate.of(year, 8, 10) to Holiday.INDEPENDENCE, LocalDate.of(year, 10, 9) to Holiday.GUAYAQUIL, LocalDate.of(year, 11, 2) to Holiday.SOULS,
            LocalDate.of(year, 11, 3) to Holiday.CUENCA, LocalDate.of(year, 12, 25) to Holiday.CHRISTMAS,
        )
    }

    /** The holidays between two days, when they are shown. */
    fun between(on: Boolean, from: LocalDate, to: LocalDate): List<Pair<LocalDate, Holiday>> = if (!on) emptyList()
        else (from.year..to.year).flatMap(::ecuador).filter { !it.first.isBefore(from) && !it.first.isAfter(to) }

    /** Easter Sunday (Gregorian, anonymous algorithm). */
    fun easter(year: Int): LocalDate {
        val a = year % 19; val b = year / 100; val c = year % 100
        val d = b / 4; val e = b % 4; val f = (b + 8) / 25; val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30; val i = c / 4; val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7; val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31; val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }
}


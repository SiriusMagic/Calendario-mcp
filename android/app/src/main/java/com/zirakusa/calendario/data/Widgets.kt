package com.zirakusa.calendario.data

import java.time.LocalDate
import java.time.LocalDateTime

/** What the home screen widgets list. Pure. */
object Widgets {
    /** «Próximos»: what has not ended yet from [now], for [days] days, at most [max]. */
    fun upcoming(occ: List<Occurrence>, now: LocalDateTime, max: Int): List<Occurrence> =
        occ.filter { o -> if (o.event.allDay) !o.lastDay.isBefore(now.toLocalDate()) else o.end.isAfter(now) || o.start == o.end && !o.start.isBefore(now) }
            .take(max)

    /** «Hoy»: today's (all-day first), the first [max] and how many more («+N»). */
    fun today(occ: List<Occurrence>, day: LocalDate, max: Int): Pair<List<Occurrence>, Int> {
        val list = occ.filter { it.covers(day) }
        return list.take(max) to (list.size - max).coerceAtLeast(0)
    }
}

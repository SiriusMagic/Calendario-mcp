package com.zirakusa.calendario.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime

/** One reminder that comes due: the occurrence, how many minutes before it was asked for, and when (phone's time). */
data class Due(val occurrence: Occurrence, val minutes: Int, val at: LocalDateTime)

/** «Posponer»: the reminder of event [eventId] for its time of [day] comes back at [at] (phone's time). */
data class Snooze(val eventId: Long, val day: LocalDate, val at: LocalDateTime) {
    fun json(): JSONObject = JSONObject().put("event", eventId).put("day", day.toString()).put("at", at.toString())
}

/** When reminders are due, and the snoozed ones. Pure; times are the phone's wall clock. */
object Remind {
    /** «Posponer» always waits ten minutes. */
    const val SNOOZE_MINUTES = 10L

    /** The moment [o] is reminded [minutes] before (all-day: from 9:00 of its day). */
    fun at(o: Occurrence, minutes: Int): LocalDateTime =
        (if (o.event.allDay) o.day.atTime(Event.ALL_DAY_HOUR, 0) else o.start).minusMinutes(minutes.toLong())

    /** Every reminder of [o], earliest first. */
    fun times(o: Occurrence): List<Due> = o.event.reminders.filter { it >= 0 }.map { Due(o, it, at(o, it)) }.sortedBy { it.at }

    /**
     * Reminders due after [after] and up to [upTo], in order. Only Calendario's own events (the phone's calendars
     * remind their own). [view] moves events written in another zone to the phone's.
     */
    fun due(events: List<Event>, after: LocalDateTime, upTo: LocalDateTime, view: TimeView? = null): List<Due> =
        Calendar.between(events.filter { !it.isSystem }, after.toLocalDate(), upTo.toLocalDate().plusDays(29), view)
            .flatMap(::times).filter { it.at.isAfter(after) && !it.at.isAfter(upTo) }.sortedBy { it.at }

    /** The next reminder or snooze after [after], looking a year ahead. */
    fun next(events: List<Event>, after: LocalDateTime, snoozes: List<Snooze> = emptyList(), view: TimeView? = null): LocalDateTime? =
        listOfNotNull(due(events, after, after.plusDays(370), view).firstOrNull()?.at, snoozes.map { it.at }.filter { it.isAfter(after) }.minOrNull()).minOrNull()

    /** The snooze for [o] pressed at [now]: ten minutes later. Replaces any earlier snooze of the same time of the event. */
    fun snooze(list: List<Snooze>, eventId: Long, day: LocalDate, now: LocalDateTime): List<Snooze> =
        list.filterNot { it.eventId == eventId && it.day == day } + Snooze(eventId, day, now.withNano(0).plusMinutes(SNOOZE_MINUTES))

    /** The snoozes due up to [now] and those still waiting. */
    fun splitSnoozes(list: List<Snooze>, now: LocalDateTime): Pair<List<Snooze>, List<Snooze>> = list.partition { !it.at.isAfter(now) }

    fun parseSnoozes(text: String?): List<Snooze> = runCatching {
        val a = JSONArray(text ?: "[]")
        (0 until a.length()).mapNotNull { i ->
            val o = a.getJSONObject(i)
            runCatching { Snooze(o.getLong("event"), LocalDate.parse(o.getString("day")), LocalDateTime.parse(o.getString("at"))) }.getOrNull()
        }
    }.getOrDefault(emptyList())

    fun writeSnoozes(list: List<Snooze>): String = JSONArray(list.map { it.json() }).toString()
}

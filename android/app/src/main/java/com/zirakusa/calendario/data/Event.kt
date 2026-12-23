package com.zirakusa.calendario.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** «Evento» or «Días importantes» (a birthday, an anniversary: all day, every year by default). */
enum class Kind(val key: String) {
    EVENT("event"), IMPORTANT("important");
    companion object { fun from(key: String?) = entries.firstOrNull { it.key == key } ?: EVENT }
}

/** «Repetición». */
enum class Recur(val key: String) {
    NONE("none"), DAILY("daily"), WEEKLY("weekly"), MONTHLY("monthly"), YEARLY("yearly");
    companion object { fun from(key: String?) = entries.firstOrNull { it.key == key } }
}

/**
 * One event. A timed event runs from [start] to [end]; an all-day one covers the days from [start] to [end] (both
 * included, times ignored). Times are the wall clock of [zone] (null = the phone's zone).
 * - [reminders]: minutes before the start (all-day events count from 9:00 of the day), up to [MAX_REMINDERS].
 * - [alarm]: «Estilo de recordatorio» alarm (full screen with sound) instead of a notification.
 * - [until] / [count]: «Fin de repetición» (last day included, or how many times; null = never ends).
 * - [skip]: days of the series taken out («solo este» deleted or edited apart).
 * - [color]: its own colour (ARGB), or null for its calendar's.
 * - [calendar]: [LOCAL] (this phone's own store) or the id of a calendar of the phone (Android's calendar provider).
 * - [byArka]: Arka created it (it says so on the phone), whoever changed it later.
 * - [rule]: for the phone's events, their repetition as written there (RRULE); never stored by Calendario.
 */
data class Event(
    val id: Long = 0, val title: String = "", val kind: Kind = Kind.EVENT, val allDay: Boolean = false,
    val start: LocalDateTime, val end: LocalDateTime = start.plusHours(1), val recur: Recur = Recur.NONE,
    val reminders: List<Int> = listOf(10), val location: String = "", val notes: String = "",
    val until: LocalDate? = null, val count: Int? = null, val skip: Set<LocalDate> = emptySet(),
    val zone: String? = null, val color: Int? = null, val alarm: Boolean = false, val calendar: Long = LOCAL,
    val rule: String? = null, val byArka: Boolean = false,
) {
    val firstDay: LocalDate get() = start.toLocalDate()
    /** The end comes before the start: the editor marks «Fin» and saving moves it (see CalState.saveDraft). */
    val endsBeforeStart: Boolean get() = end.isBefore(start)
    /** Days it covers each time it happens, minus one (0 = a single day). */
    val extraDays: Long get() {
        val last = if (allDay) end.toLocalDate() else end.minusNanos(1).toLocalDate()
        return (last.toEpochDay() - firstDay.toEpochDay()).coerceAtLeast(0)
    }
    val repeats: Boolean get() = recur != Recur.NONE
    /** It lives in one of the phone's calendars (Android's provider), not in Calendario's own store. */
    val isSystem: Boolean get() = calendar != LOCAL
    /** A repetition of the phone's that Calendario can't edit (every other week, some weekdays…): only «Todos» and «Solo este». */
    val complexRule: Boolean get() = rule != null && Ics.readRule(rule) == null
    /** The zone of its times; an unknown id falls back to [phone]. All-day events have none. */
    fun zoneOr(phone: ZoneId): ZoneId = zone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: phone

    fun json(): JSONObject = JSONObject().put("id", id).put("title", title).put("kind", kind.key).put("allDay", allDay)
        .put("start", start.toString()).put("end", end.toString()).put("recur", recur.key).put("reminders", JSONArray(reminders))
        .put("location", location).put("notes", notes).put("alarm", alarm)
        .apply {
            until?.let { put("until", it.toString()) }; count?.let { put("count", it) }; zone?.let { put("zone", it) }; color?.let { put("color", it) }
            if (byArka) put("byArka", true)
            if (skip.isNotEmpty()) put("skip", JSONArray(skip.sorted().map { it.toString() }))
        }

    companion object {
        const val LOCAL = 0L
        const val NO_REMINDER = -1
        const val TITLE_MAX = 100
        const val TEXT_MAX = 2000
        const val MAX_REMINDERS = 5
        const val MAX_COUNT = 999
        /** Reminder choices, in minutes before: timed events and all-day ones (counted from 9:00 of the day). */
        val REMINDERS = listOf(0, 5, 10, 15, 30, 60, 120, 1440, 2880, 10080)
        val ALL_DAY_REMINDERS = listOf(0, 1440, 2880, 4320, 10080)
        /** All-day events are reminded from this hour of their day. */
        const val ALL_DAY_HOUR = 9

        /** Reminders kept: valid minutes (0 to four weeks), no repeats, in order, at most [MAX_REMINDERS]. */
        fun cleanReminders(list: List<Int>) = list.filter { it in 0..40320 }.distinct().sorted().take(MAX_REMINDERS)

        fun parse(o: JSONObject): Event? = runCatching {
            val start = LocalDateTime.parse(o.getString("start"))
            val end = LocalDateTime.parse(o.getString("end")).let { if (it.isBefore(start)) start else it }
            // 0.8.0 kept one «reminder» (-1 = none); now a list.
            val reminders = o.optJSONArray("reminders")?.let { a -> (0 until a.length()).map { a.optInt(it, -1) } }
                ?: listOf(o.optInt("reminder", 10))
            val skip = o.optJSONArray("skip")?.let { a -> (0 until a.length()).mapNotNull { runCatching { LocalDate.parse(a.getString(it)) }.getOrNull() } }
            Event(o.getLong("id"), o.optString("title").take(TITLE_MAX), Kind.from(o.optString("kind")), o.optBoolean("allDay"), start, end,
                Recur.from(o.optString("recur")) ?: Recur.NONE, cleanReminders(reminders), o.optString("location").take(TITLE_MAX),
                o.optString("notes").take(TEXT_MAX),
                until = o.optString("until").takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                count = if (o.has("count")) o.optInt("count").takeIf { it in 1..MAX_COUNT } else null,
                skip = skip?.toSet() ?: emptySet(), zone = o.optString("zone").takeIf { it.isNotEmpty() },
                color = if (o.has("color")) o.optInt("color") else null, alarm = o.optBoolean("alarm"), byArka = o.optBoolean("byArka"))
        }.getOrNull()

        /** A new «Días importantes»: all day, every year, reminded that morning. */
        fun important(day: LocalDate, title: String = "") = Event(title = title, kind = Kind.IMPORTANT, allDay = true,
            start = day.atStartOfDay(), end = day.atStartOfDay(), recur = Recur.YEARLY, reminders = listOf(0))
    }
}

/** The events, as JSON in the preferences. */
class EventStore(private val kv: KeyValues) {
    fun list(): List<Event> = runCatching {
        val a = JSONArray(kv.get(KEY) ?: "[]")
        (0 until a.length()).mapNotNull { Event.parse(a.getJSONObject(it)) }
    }.getOrDefault(emptyList()).sortedWith(compareBy({ it.start }, { it.id }))

    fun get(id: Long) = list().firstOrNull { it.id == id }

    /** Adds ([Event.id] 0 gets a new id) or replaces it. */
    fun save(event: Event): Event {
        val all = list()
        val saved = (if (event.id != 0L) event else event.copy(id = (all.maxOfOrNull { it.id } ?: 0) + 1)).copy(calendar = Event.LOCAL)
        write(all.filterNot { it.id == saved.id } + saved)
        return saved
    }

    fun delete(id: Long): Boolean {
        val all = list()
        if (all.none { it.id == id }) return false
        write(all.filterNot { it.id == id }); return true
    }

    /** «Borrar todos los eventos caducados»: events whose last time ended before [today] (ended series too). Returns how many. */
    fun deleteExpired(today: LocalDate): Int {
        val all = list()
        val keep = all.filterNot { e -> Recurrence.lastStart(e)?.plusDays(e.extraDays)?.isBefore(today) == true }
        write(keep); return all.size - keep.size
    }

    private fun write(list: List<Event>) = kv.put(KEY, JSONArray(list.map { it.json() }).toString())

    private companion object { const val KEY = "events" }
}

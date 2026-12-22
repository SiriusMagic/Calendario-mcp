package com.zirakusa.calendario.data

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * iCalendar (.ics, RFC 5545) in and out, for «Exportar» and «Importar» (files the person picks; nothing goes online).
 * What Calendario keeps survives the trip: title, all day, start and end with their zone, daily to yearly repetition
 * with its end and the days taken out, place, notes, reminders and «Día importante». Pure.
 */
object Ics {
    /** What an import found: the events (id 0, ready to save) and how many came with a repetition Calendario can't follow. */
    data class Import(val events: List<Event>, val simplified: Int)

    const val MAX_EVENTS = 5000
    private val DATE = DateTimeFormatter.ofPattern("yyyyMMdd")
    private val LOCAL = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

    fun export(events: List<Event>, now: Instant = Instant.now()): String {
        val out = StringBuilder()
        fun line(text: String) { fold(text).forEach { out.append(it).append("\r\n") } }
        line("BEGIN:VCALENDAR"); line("VERSION:2.0"); line("PRODID:-//Calendario//ES"); line("CALSCALE:GREGORIAN")
        val stamp = LOCAL.format(now.atOffset(ZoneOffset.UTC)) + "Z"
        events.forEach { e ->
            line("BEGIN:VEVENT")
            line("UID:calendario-${e.id}-${e.start.toLocalDate()}@telefono")
            line("DTSTAMP:$stamp")
            line("SUMMARY:${escape(e.title)}")
            if (e.allDay) {
                line("DTSTART;VALUE=DATE:${DATE.format(e.firstDay)}")
                line("DTEND;VALUE=DATE:${DATE.format(e.end.toLocalDate().plusDays(1))}")
            } else {
                val tz = e.zone?.let { ";TZID=$it" } ?: ""
                line("DTSTART$tz:${LOCAL.format(e.start)}"); line("DTEND$tz:${LOCAL.format(e.end)}")
            }
            if (e.repeats) {
                line("RRULE:" + rule(e))
                e.skip.sorted().forEach { day ->
                    if (e.allDay) line("EXDATE;VALUE=DATE:${DATE.format(day)}")
                    else line("EXDATE${e.zone?.let { ";TZID=$it" } ?: ""}:${LOCAL.format(day.atTime(e.start.toLocalTime()))}")
                }
            }
            if (e.location.isNotBlank()) line("LOCATION:${escape(e.location)}")
            if (e.notes.isNotBlank()) line("DESCRIPTION:${escape(e.notes)}")
            if (e.kind == Kind.IMPORTANT) line("X-CALENDARIO-KIND:important")
            e.reminders.forEach { m ->
                line("BEGIN:VALARM"); line("ACTION:DISPLAY"); line("DESCRIPTION:${escape(e.title)}")
                line("TRIGGER:" + duration(if (e.allDay) Event.ALL_DAY_HOUR * 60L - m else -m.toLong())); line("END:VALARM")
            }
            line("END:VEVENT")
        }
        line("END:VCALENDAR")
        return out.toString()
    }

    /** Reads every VEVENT of [text]. Times in UTC («Z») are moved to [phone]; unknown zones stay as written. */
    fun parse(text: String, phone: ZoneId): Import {
        val lines = text.replace("\r\n", "\n").replace("\r", "\n").replace(Regex("\n[ \t]"), "").split("\n")
        val events = ArrayList<Event>(); var simplified = 0
        var props: MutableList<Prop>? = null; var alarms = ArrayList<String>(); var inAlarm = false
        for (raw in lines) {
            val p = Prop.of(raw) ?: continue
            when {
                p.name == "BEGIN" && p.value == "VEVENT" -> { props = ArrayList(); alarms = ArrayList() }
                p.name == "BEGIN" && p.value == "VALARM" -> inAlarm = true
                p.name == "END" && p.value == "VALARM" -> inAlarm = false
                p.name == "END" && p.value == "VEVENT" -> {
                    props?.let { read(it, alarms, phone) }?.let { (e, simple) -> if (events.size < MAX_EVENTS) events += e; if (!simple) simplified++ }
                    props = null
                }
                inAlarm && p.name == "TRIGGER" && p.params["VALUE"] == null -> alarms += p.value
                props != null && !inAlarm -> props.add(p)
            }
        }
        return Import(events, simplified)
    }

    private class Prop(val name: String, val params: Map<String, String>, val value: String) {
        companion object {
            fun of(line: String): Prop? {
                val colon = line.indexOf(':').takeIf { it > 0 } ?: return null
                val head = line.substring(0, colon).split(';')
                val params = head.drop(1).mapNotNull { it.split('=', limit = 2).takeIf { kv -> kv.size == 2 }?.let { kv -> kv[0].uppercase() to kv[1].trim('"') } }.toMap()
                return Prop(head[0].uppercase().trim(), params, line.substring(colon + 1))
            }
        }
    }

    private fun read(props: List<Prop>, alarms: List<String>, phone: ZoneId): Pair<Event, Boolean>? {
        fun get(name: String) = props.firstOrNull { it.name == name }
        val startProp = get("DTSTART") ?: return null
        val (start, allDay, zone) = time(startProp, phone) ?: return null
        val endProp = get("DTEND")
        var end = endProp?.let { time(it, phone)?.first } ?: get("DURATION")?.let { d -> runCatching { start.plus(Duration.parse(d.value)) }.getOrNull() }
            ?: if (allDay) start.plusDays(1) else start
        if (allDay) end = end.minusDays(1).let { if (it.isBefore(start)) start else it }
        if (end.isBefore(start)) end = start
        var recur = Recur.NONE; var until: LocalDate? = null; var count: Int? = null; var simple = true
        get("RRULE")?.value?.let { rule ->
            val r = readRule(rule)
            if (r == null) simple = false else { recur = r.recur; until = r.until; count = r.count }
        }
        val skip = if (recur == Recur.NONE) emptySet() else props.filter { it.name == "EXDATE" }
            .flatMap { p -> p.value.split(',').mapNotNull { v -> time(Prop("EXDATE", p.params, v), phone)?.first?.toLocalDate() } }.toSet()
        val reminders = alarms.mapNotNull(::minutes).map { m -> if (allDay) (Event.ALL_DAY_HOUR * 60 - m).toInt() else (-m).toInt() }
        val important = get("X-CALENDARIO-KIND")?.value == "important"
        return Event(title = unescape(get("SUMMARY")?.value ?: "").take(Event.TITLE_MAX), kind = if (important) Kind.IMPORTANT else Kind.EVENT,
            allDay = allDay, start = start, end = end, recur = recur, reminders = Event.cleanReminders(reminders),
            location = unescape(get("LOCATION")?.value ?: "").take(Event.TITLE_MAX), notes = unescape(get("DESCRIPTION")?.value ?: "").take(Event.TEXT_MAX),
            until = until, count = count, skip = skip, zone = zone) to simple
    }

    /** A daily to yearly repetition with its end. */
    data class Rule(val recur: Recur, val until: LocalDate?, val count: Int?)

    /** «FREQ=WEEKLY;COUNT=4» → the repetition, or null when Calendario can't follow it (intervals, weekdays…). */
    fun readRule(rule: String): Rule? {
        val parts = rule.removePrefix("RRULE:").split(';').mapNotNull { it.split('=', limit = 2).takeIf { kv -> kv.size == 2 }?.let { kv -> kv[0].uppercase() to kv[1] } }.toMap()
        val freq = Recur.entries.firstOrNull { it != Recur.NONE && it.name == parts["FREQ"]?.uppercase() } ?: return null
        val extra = parts.keys - setOf("FREQ", "UNTIL", "COUNT", "WKST") - if (parts["INTERVAL"] == "1") setOf("INTERVAL") else emptySet()
        if (extra.isNotEmpty()) return null
        return Rule(freq, parts["UNTIL"]?.let { u -> runCatching { LocalDate.parse(u.take(8), DATE) }.getOrNull() },
            parts["COUNT"]?.toIntOrNull()?.coerceIn(1, Event.MAX_COUNT))
    }

    /** The RRULE of [e] (null when it doesn't repeat). [utcUntil]: the end as the last second of that day in UTC (calendar providers want it so). */
    fun rule(e: Event, utcUntil: ZoneId? = null): String? {
        if (!e.repeats) return null
        val end = e.count?.let { ";COUNT=$it" } ?: e.until?.let { u ->
            ";UNTIL=" + when {
                e.allDay -> DATE.format(u)
                utcUntil != null -> LOCAL.format(u.atTime(23, 59, 59).atZone(utcUntil).withZoneSameInstant(ZoneOffset.UTC)) + "Z"
                else -> DATE.format(u) + "T235959"
            }
        } ?: ""
        return "FREQ=${e.recur.name}$end"
    }

    /** A DTSTART-like value: its wall time, whether it is a date only, and its zone (null = floating or the phone's). */
    private fun time(p: Prop, phone: ZoneId): Triple<LocalDateTime, Boolean, String?>? = runCatching {
        val v = p.value.trim()
        if (p.params["VALUE"] == "DATE" || v.length == 8) return Triple(LocalDate.parse(v.take(8), DATE).atStartOfDay(), true, null)
        val t = LocalDateTime.parse(v.take(15), LOCAL)
        when {
            v.endsWith("Z") -> Triple(t.atOffset(ZoneOffset.UTC).atZoneSameInstant(phone).toLocalDateTime(), false, null)
            p.params["TZID"] != null -> Triple(t, false, runCatching { ZoneId.of(p.params.getValue("TZID")).id }.getOrNull())
            else -> Triple(t, false, null)
        }
    }.getOrNull()

    /** «-PT15M» → -15 (minutes from the start). */
    private fun minutes(trigger: String): Long? = runCatching {
        val t = trigger.trim()
        val negative = t.startsWith("-")
        val body = t.removePrefix("-").removePrefix("+")
        // java.time's Duration reads days only before T («P1DT2H»); weeks are turned into days.
        val d = Regex("^P(\\d+)W$").matchEntire(body)?.let { Duration.ofDays(it.groupValues[1].toLong() * 7) } ?: Duration.parse(body)
        if (negative) -d.toMinutes() else d.toMinutes()
    }.getOrNull()

    private fun duration(minutes: Long): String {
        val sign = if (minutes < 0) "-" else ""
        val m = kotlin.math.abs(minutes)
        return when {
            m == 0L -> "PT0M"
            m % 1440 == 0L -> "${sign}P${m / 1440}D"
            else -> "${sign}PT${m}M"
        }
    }

    fun escape(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n")
    fun unescape(s: String) = s.replace(Regex("\\\\([\\\\;,nN])")) { if (it.groupValues[1].lowercase() == "n") "\n" else it.groupValues[1] }

    /** Lines longer than 75 bytes are folded (a space starts each continuation), never inside a character. */
    private fun fold(text: String): List<String> {
        val out = ArrayList<String>(); val cur = StringBuilder(); var bytes = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i); val ch = String(Character.toChars(cp)); val size = ch.toByteArray().size
            val limit = if (out.isEmpty()) 75 else 74
            if (bytes + size > limit) { out += (if (out.isEmpty()) "" else " ") + cur; cur.clear(); bytes = 0 }
            cur.append(ch); bytes += size; i += ch.length
        }
        out += (if (out.isEmpty()) "" else " ") + cur
        return out
    }
}

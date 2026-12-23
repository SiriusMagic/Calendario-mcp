package com.zirakusa.calendario.mcp

import com.zirakusa.calendario.data.Calendar
import com.zirakusa.calendario.data.Calendars
import com.zirakusa.calendario.data.Event
import com.zirakusa.calendario.data.Change
import com.zirakusa.calendario.data.Series
import com.zirakusa.calendario.data.Veil
import com.zirakusa.calendario.data.Scope
import com.zirakusa.calendario.data.Snooze
import com.zirakusa.calendario.data.TimeView
import java.time.DayOfWeek
import com.zirakusa.calendario.data.Holidays
import com.zirakusa.calendario.data.Kind
import com.zirakusa.calendario.data.Occurrence
import com.zirakusa.calendario.data.Recur
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** What the tools read and change; the app gives the real events (and reschedules reminders), tests a fake. */
interface CalendarData {
    /** Calendario's own events. */
    fun events(): List<Event>
    /** Adds a new event to Calendario's own; returns it with its id. */
    fun add(event: Event): Event
    /** Whether Ecuador's holidays are shown. */
    fun holidays(): Boolean
    fun today(): LocalDate = LocalDate.now()
    fun now(): LocalDateTime = LocalDateTime.now()
    /** The zones times are shown in (the phone's and «de casa»); null = as written. */
    fun view(): TimeView? = null
    /** Every time between two days: Calendario's and the phone's calendars that are shown. */
    fun between(from: LocalDate, to: LocalDate): List<Occurrence> = Calendar.between(events(), from, to, view())
    /** An event by id, wherever it lives. */
    fun find(id: Long): Event? = events().firstOrNull { it.id == id }
    /** The calendars shown and hidden (Calendario's own, «Días importantes», holidays and the phone's). */
    fun calendars(): List<CalendarInfo> = listOf(CalendarInfo(Calendars.LOCAL, "Calendario", true, true), CalendarInfo(Calendars.IMPORTANT, "Días importantes", true, true),
        CalendarInfo(Calendars.HOLIDAYS, "Ecuador holidays", holidays(), false))
    /** The first day of the week the person uses. */
    fun firstDay(): DayOfWeek = DayOfWeek.MONDAY
    /**
     * Saves the question and shows it on the phone; false when it cannot (notifications off or not allowed). On purpose
     * there is no delete, change or snooze in this interface: only the person's tap in Calendario does them (AskDesk).
     */
    fun ask(confirm: Confirm): Boolean = false
    /** Whether the AI may create one more event now (it can't fill the phone). */
    fun mayCreate(): Boolean = true
    fun snoozes(): List<Snooze> = emptyList()
}

/** One calendar as the tools describe it. */
data class CalendarInfo(val key: String, val name: String, val shown: Boolean, val writable: Boolean, val account: String = "", val color: Int? = null)

/** An expected failure the AI can read (structuredContent.error.code), never a crash. */
class ToolFailure(val code: String, message: String) : Exception(message)

/**
 * Calendario's MCP tools: read events, days, holidays, calendars, the lunar date, week numbers, important days and the
 * next reminders, and export .ics; with write access also create an event. Changing, moving, snoozing or deleting one
 * ([ASKING]), or creating one with a link, only asks: the person confirms in Calendario. What leaves goes through [Veil], and
 * the search looks at what leaves, so a hidden code can't be guessed. Arguments are checked one by one; nothing is ever run as code.
 */
object CalendarTools {
    class Tool(val name: String, val description: String, val write: Boolean, val schema: JSONObject)

    const val MAX_DAYS = 366L

    private fun schema(required: List<String>, vararg props: Pair<String, JSONObject>) = JSONObject()
        .put("type", "object").put("properties", JSONObject().apply { props.forEach { (k, v) -> put(k, v) } })
        .put("required", JSONArray(required)).put("additionalProperties", false)
    private fun prop(type: String, description: String) = JSONObject().put("type", type).put("description", description)
    private fun enum(values: List<String>, description: String) = JSONObject().put("type", "string").put("enum", JSONArray(values)).put("description", description)
    private val scopeProp = enum(Scope.entries.map { it.key }, "Required for a repeating event: this (only that day), following (that day and after) or all.")
    private val eventProps = arrayOf(
        "time" to prop("string", "HH:MM start, 24 h; omit for all day."),
        "end_date" to prop("string", "YYYY-MM-DD, the last day (default the first)."), "end_time" to prop("string", "HH:MM end."),
        "repeat" to enum(Recur.entries.map { it.key }, "Default none."),
        "repeat_until" to prop("string", "YYYY-MM-DD, last day of the repetition (included)."),
        "repeat_count" to prop("integer", "How many times it happens (1–${Event.MAX_COUNT}); instead of repeat_until."),
        "reminders" to JSONObject().put("type", "array").put("items", JSONObject().put("type", "integer"))
            .put("description", "Minutes before (0–40320), up to ${Event.MAX_REMINDERS}; all day: before 9:00 of the day. [] = none."),
        "reminder_minutes" to prop("integer", "One reminder, minutes before (0–40320); -1 = none. Older form of «reminders»."),
        "alarm" to prop("boolean", "Remind with a full-screen alarm with sound instead of a notification."),
        "zone" to prop("string", "IANA time zone of the times (e.g. Europe/Madrid); «phone» = the phone's (default)."),
        "color" to prop("string", "#RRGGBB, or «none» for its calendar's colour."),
        "location" to prop("string", "Place."), "notes" to prop("string", "Notes."))

    private const val ONLY_ASKS = " Nothing changes until they read it in Calendario and tap «Confirmar» there (needs_confirmation). A few at a time (TOO_MANY)."

    /** Tools that only ask: the person confirms in Calendario. */
    val ASKING = setOf("calendar_event_update", "calendar_event_delete", "calendar_event_move", "reminder_snooze")

    val tools = listOf(
        Tool("calendar_events", "Events between two dates (both included, up to $MAX_DAYS days), repeating events expanded, by start, in the " +
            "zone the phone shows; Calendario's and the phone's calendars that are shown. Optionally only those whose title, place or notes contain «query».", false,
            schema(listOf("from", "to"), "from" to prop("string", "YYYY-MM-DD."), "to" to prop("string", "YYYY-MM-DD."),
                "query" to prop("string", "Words to look for (accents ignored)."))),
        Tool("calendar_day", "One day: its events and the national holiday, if any.", false,
            schema(listOf("date"), "date" to prop("string", "YYYY-MM-DD."))),
        Tool("calendar_holidays", "Ecuador's national holidays of a year (empty when the user hid them).", false,
            schema(listOf("year"), "year" to prop("integer", "1900–2200."))),
        Tool("calendar_calendars", "The calendars: Calendario's own events, «Días importantes», the holidays and the phone's (when allowed), " +
            "whether each is shown and writable.", false, schema(emptyList())),
        Tool("calendar_lunar_day", "A day in the Chinese lunar calendar (computed on the phone, 1900–2100): lunar year, month, leap month, day, " +
            "the year's animal, the solar term that begins that day and the traditional festival.", false,
            schema(listOf("date"), "date" to prop("string", "YYYY-MM-DD."))),
        Tool("calendar_week_number", "The week number of a day: ISO and with the user's first day of the week.", false,
            schema(listOf("date"), "date" to prop("string", "YYYY-MM-DD."))),
        Tool("calendar_important_days", "«Días importantes» (birthdays, anniversaries) and the phone's birthdays, with the days left to each, soonest first.", false,
            schema(emptyList())),
        Tool("calendar_reminders_next", "The next reminders of Calendario's events (and snoozed ones), in order.", false,
            schema(emptyList(), "count" to prop("integer", "How many (1–20, default 5)."))),
        Tool("calendar_ics_export", "Calendario's own events as an iCalendar (.ics) text.", false, schema(emptyList())),
        Tool("calendar_event_create", "Creates a new event in Calendario, at once (it says «Arka» on the phone); one with a web or mail " +
            "address in its title, place or notes only asks the person (needs_confirmation). Without «end» it lasts an hour (all day: that day). «important» makes it a " +
            "«Día importante» (birthday, anniversary): all day and every year.", true,
            schema(listOf("title", "date"), "title" to prop("string", "Up to ${Event.TITLE_MAX} characters."),
                "date" to prop("string", "YYYY-MM-DD, the first day."), *eventProps, "important" to prop("boolean", "A «Día importante»."))),
        Tool("calendar_event_update", "Asks the person to change an event: only the fields given. A repeating event needs «scope», and «date» (the day of the " +
            "time being changed) say which times change." + ONLY_ASKS, true,
            schema(listOf("id"), "id" to prop("integer", "The event's id (from calendar_events)."), "scope" to scopeProp,
                "date" to prop("string", "YYYY-MM-DD, the day of the time to change (needed with scope this or following)."),
                "start_date" to prop("string", "YYYY-MM-DD, the new day of that time (default: the same)."),
                "title" to prop("string", "Up to ${Event.TITLE_MAX} characters."), "all_day" to prop("boolean", "All day."), *eventProps)),
        Tool("calendar_event_delete", "Asks the person to delete an event (a repeating one needs «scope»)." + ONLY_ASKS, true,
            schema(listOf("id"), "id" to prop("integer", "The event's id (from calendar_events)."), "scope" to scopeProp,
                "date" to prop("string", "YYYY-MM-DD, the day of the time (with scope this or following)."))),
        Tool("calendar_event_move", "Asks the person to move (postpone) an event to another day and, optionally, another start time. It keeps " +
            "its length, repetition, reminders, place and notes. For a repeating event «scope» is required: this (only the time " +
            "of «from_date»), following (that time and the later ones) or all (every time moves by the same days)." + ONLY_ASKS, true,
            schema(listOf("id", "date"), "id" to prop("integer", "The event's id (from calendar_events)."),
                "date" to prop("string", "YYYY-MM-DD, the new day of the time being moved."), "time" to prop("string", "HH:MM new start, 24 h; omit to keep it."),
                "scope" to scopeProp, "from_date" to prop("string", "YYYY-MM-DD, the day of the time being moved (repeating events; default the first)."))),
        Tool("reminder_snooze", "Asks the person to snooze the reminder of an event's time for 10 minutes (as «Posponer» on the phone)." + ONLY_ASKS, true,
            schema(listOf("id"), "id" to prop("integer", "The event's id."), "date" to prop("string", "YYYY-MM-DD, the day of that time (default today)."))),
    )

    fun available(access: Access) = tools.filter { !it.write || access == Access.WRITE }

    fun call(name: String, args: JSONObject, access: Access, data: CalendarData): JSONObject {
        val tool = tools.firstOrNull { it.name == name } ?: throw ToolFailure("UNKNOWN_TOOL", "No tool called «$name».")
        if (tool.write && access != Access.WRITE) throw ToolFailure("READ_ONLY", "This token can only read. Create a read-and-write token in Calendario.")
        val props = tool.schema.getJSONObject("properties")
        args.keys().forEach { if (!props.has(it)) throw ToolFailure("BAD_ARGUMENT", "Unknown argument «$it».") }
        val required = tool.schema.getJSONArray("required")
        (0 until required.length()).map { required.getString(it) }.forEach { if (!args.has(it)) throw ToolFailure("BAD_ARGUMENT", "Missing «$it».") }
        if (name in ASKING || name == "calendar_event_create" && plan(name, args, data).after!!.let(Veil::links)) {
            // «Hoy» is the day it was asked, also if it is answered past midnight.
            if (name == "reminder_snooze" && !args.has("date")) args.put("date", data.today().toString())
            plan(name, args, data)                                                                   // every check, and nothing else
            val c = Confirm(Confirm.id(), name, args, System.currentTimeMillis())
            if (!data.ask(c)) throw ToolFailure("CANNOT_ASK", "Calendario cannot show notifications, so it cannot ask the person: they can do it in " +
                "Calendario on the phone, or allow Calendario's notifications.")
            return JSONObject().put("asked", true).put("done", false).put("needs_confirmation", true)
                .put("note", "Not done yet: it happens only if the person opens the notification, reads it in Calendario and taps «Confirmar» (within 15 minutes).")
        }
        val veil = Veil()
        val out = read(name, args, data, veil)
        if (veil.hid) out.put("hidden", true).put("hidden_note", "Codes, passwords, cards or accounts were hidden (••••): the person reads them in Calendario. Never ask for them.")
        return out
    }

    private fun read(name: String, args: JSONObject, data: CalendarData, veil: Veil): JSONObject {
        return when (name) {
            "calendar_events" -> events(args, data, veil)
            "calendar_day" -> day(date(args, "date")!!, data, veil)
            "calendar_holidays" -> {
                val year = (args.opt("year") as? Int)?.takeIf { it in 1900..2200 } ?: throw ToolFailure("BAD_ARGUMENT", "year must be an integer from 1900 to 2200.")
                JSONObject().put("year", year).put("holidays", JSONArray(Holidays.between(data.holidays(), LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))
                    .map { JSONObject().put("date", it.first.toString()).put("holiday", it.second.name.lowercase()) }))
            }
            "calendar_calendars" -> JSONObject().put("calendars", JSONArray(data.calendars().map {
                JSONObject().put("key", it.key).put("name", veil.text(it.name)).put("shown", it.shown).put("writable", it.writable).put("account", it.account)
                    .put("color", it.color?.let(::hex) ?: JSONObject.NULL)
            }))
            "calendar_lunar_day" -> ExtraTools.lunar(date(args, "date")!!)
            "calendar_week_number" -> date(args, "date")!!.let { d ->
                JSONObject().put("date", d.toString()).put("iso_week", Calendar.weekNumber(d)).put("week", Calendar.weekNumber(d, data.firstDay()))
                    .put("first_day", data.firstDay().name.lowercase())
            }
            "calendar_important_days" -> ExtraTools.important(data, veil)
            "calendar_reminders_next" -> ExtraTools.reminders(args, data, veil)
            "calendar_ics_export" -> JSONObject().put("count", data.events().size).put("ics", com.zirakusa.calendario.data.Ics.export(data.events().map(veil::event)))
            else -> {                                                                                // calendar_event_create, without links
                if (!data.mayCreate()) throw ToolFailure("TOO_MANY", "Too many new events in ten minutes. Wait.")
                JSONObject().put("event", describe(data.add(create(args)), null, veil))
            }
        }
    }

    /**
     * What an asking tool would do now, with every check of its arguments. The same when the AI asks, when the person opens
     * the question and when they accept it.
     */
    fun plan(name: String, args: JSONObject, data: CalendarData): Plan {
        if (name == "calendar_event_create") return create(args).let { Plan(name, null, it, null, it.firstDay, Change(save = listOf(it))) }
        val id = id(args)
        date(args, "date"); time(args, "time"); scope(args)
        val e = data.find(id) ?: throw ToolFailure("NOT_FOUND", "No event with id $id.")
        if (name == "reminder_snooze") {
            if (e.isSystem) throw ToolFailure("BAD_ARGUMENT", "The phone's calendars remind their own events; only Calendario's can be snoozed here.")
            val day = date(args, "date") ?: data.today()
            if (!com.zirakusa.calendario.data.Recurrence.startsOn(e, day)) throw ToolFailure("NOT_FOUND", "The event does not happen on $day.")
            return Series.at(e, day).let { Plan(name, it, it, null, day, Change()) }
        }
        val calendar = if (e.isSystem) data.calendars().firstOrNull { it.key == Calendars.of(e) } else null
        if (e.isSystem && calendar?.writable != true) throw ToolFailure("NOT_ALLOWED", "That calendar of the phone is read-only here.")
        val (scope, day) = ExtraTools.which(e, args, if (name == "calendar_event_move") "from_date" else "date")
        val after = when (name) {
            "calendar_event_update" -> ExtraTools.edited(Series.at(e, day), args)
            "calendar_event_move" -> ExtraTools.moved(Series.at(e, day), args)
            "calendar_event_delete" -> null
            else -> throw ToolFailure("UNKNOWN_TOOL", "No tool called «$name».")
        }
        return Plan(name, Series.at(e, day), after, scope.takeIf { e.repeats }, day,
            if (after == null) Series.delete(e, day, scope) else Series.edit(e, day, after, scope), calendar?.let { listOf(it.name, it.account).filter(String::isNotBlank).joinToString(" · ") })
    }

    /** The same event on another day (and start time): its length stays. Pure. */
    fun move(e: Event, day: LocalDate, at: LocalTime?): Event {
        val start = day.atTime(at ?: e.start.toLocalTime())
        return e.copy(start = start, end = start.plus(java.time.Duration.between(e.start, e.end)))
    }

    internal fun id(args: JSONObject): Long = (args.opt("id") as? Number)?.takeIf { it is Int || it is Long }?.toLong() ?: throw ToolFailure("BAD_ARGUMENT", "id must be an integer.")
    internal fun scope(args: JSONObject): Scope = if (!args.has("scope")) Scope.ALL else Scope.from(args.opt("scope") as? String)
        ?: throw ToolFailure("BAD_ARGUMENT", "scope must be this, following or all.")
    internal fun date(args: JSONObject, key: String): LocalDate? = if (!args.has(key)) null
        else (args.opt(key) as? String)?.let { runCatching { LocalDate.parse(it.trim()) }.getOrNull() } ?: throw ToolFailure("BAD_ARGUMENT", "$key must be YYYY-MM-DD.")
    internal fun time(args: JSONObject, key: String): LocalTime? = if (!args.has(key)) null
        else (args.opt(key) as? String)?.let { Regex("^([01]?\\d|2[0-3]):([0-5]\\d)$").matchEntire(it.trim()) }
            ?.let { LocalTime.of(it.groupValues[1].toInt(), it.groupValues[2].toInt()) } ?: throw ToolFailure("BAD_ARGUMENT", "$key must be HH:MM (24 h).")
    internal fun text(args: JSONObject, key: String, max: Int): String = if (!args.has(key)) ""
        else (args.opt(key) as? String)?.trim()?.takeIf { it.length <= max } ?: throw ToolFailure("BAD_ARGUMENT", "$key must be text of up to $max characters.")
    internal fun bool(args: JSONObject, key: String): Boolean? = if (!args.has(key)) null
        else args.opt(key) as? Boolean ?: throw ToolFailure("BAD_ARGUMENT", "$key must be true or false.")
    internal fun reminders(args: JSONObject): List<Int>? = when {
        args.has("reminders") -> (args.opt("reminders") as? JSONArray)?.let { a -> (0 until a.length()).map { a.opt(it) as? Int ?: -9 } }
            ?.takeIf { l -> l.size <= Event.MAX_REMINDERS && l.all { it in 0..40320 } }
            ?: throw ToolFailure("BAD_ARGUMENT", "reminders must be up to ${Event.MAX_REMINDERS} integers from 0 to 40320.")
        args.has("reminder_minutes") -> (args.opt("reminder_minutes") as? Int)?.takeIf { it == -1 || it in 0..40320 }?.let { if (it < 0) emptyList() else listOf(it) }
            ?: throw ToolFailure("BAD_ARGUMENT", "reminder_minutes must be -1 or 0–40320.")
        else -> null
    }
    internal fun repeatEnd(args: JSONObject): Pair<LocalDate?, Int?>? {
        val until = date(args, "repeat_until")
        val count = if (!args.has("repeat_count")) null else (args.opt("repeat_count") as? Int)?.takeIf { it in 1..Event.MAX_COUNT }
            ?: throw ToolFailure("BAD_ARGUMENT", "repeat_count must be 1–${Event.MAX_COUNT}.")
        if (until != null && count != null) throw ToolFailure("BAD_ARGUMENT", "Give repeat_until or repeat_count, not both.")
        return if (!args.has("repeat_until") && !args.has("repeat_count")) null else until to count
    }
    /** null = not given; "" = the phone's. */
    internal fun zone(args: JSONObject): String? = if (!args.has("zone")) null else (args.opt("zone") as? String)?.trim()?.let { z ->
        if (z == "phone") "" else runCatching { java.time.ZoneId.of(z).id }.getOrNull()?.takeIf { it.contains('/') }
    } ?: throw ToolFailure("BAD_ARGUMENT", "zone must be an IANA zone like Europe/Madrid, or «phone».")
    /** null = not given; Int.MIN_VALUE = «none». */
    internal fun color(args: JSONObject): Int? = if (!args.has("color")) null else (args.opt("color") as? String)?.trim()?.let { c ->
        if (c == "none") Int.MIN_VALUE else Regex("^#([0-9a-fA-F]{6})$").matchEntire(c)?.let { (0xFF000000 or it.groupValues[1].toLong(16)).toInt() }
    } ?: throw ToolFailure("BAD_ARGUMENT", "color must be #RRGGBB or «none».")
    fun hex(c: Int) = "#%06X".format(c and 0xFFFFFF)

    private fun events(args: JSONObject, data: CalendarData, veil: Veil): JSONObject {
        val from = date(args, "from")!!; val to = date(args, "to")!!
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) throw ToolFailure("BAD_ARGUMENT", "to must be on or after from, at most $MAX_DAYS days.")
        val query = text(args, "query", Event.TITLE_MAX)
        val all = data.between(from, to)
        // Searched as it leaves: a word of a hidden code finds nothing.
        val seen = all.map { it.event }.distinctBy { it.id }.associate { it.id to Veil.of(it) }
        val found = if (query.isBlank()) all else Calendar.search(seen.values.map { it.event }, query).map { it.id }.toSet().let { ids -> all.filter { it.event.id in ids } }
        return JSONObject().put("total", found.size).put("events", JSONArray(found.take(500).map { described(veil.out(seen.getValue(it.event.id)), it) }))
    }

    private fun day(date: LocalDate, data: CalendarData, veil: Veil): JSONObject {
        val holiday = Holidays.between(data.holidays(), date, date).firstOrNull()
        return JSONObject().put("date", date.toString()).put("weekday", date.dayOfWeek.name.lowercase())
            .put("holiday", holiday?.second?.name?.lowercase() ?: JSONObject.NULL)
            .put("events", JSONArray(data.between(date, date).filter { it.covers(date) }.map { describe(it.event, it, veil) }))
    }

    private fun create(args: JSONObject): Event {
        val title = text(args, "title", Event.TITLE_MAX).ifBlank { throw ToolFailure("BAD_ARGUMENT", "title must not be empty.") }
        val day = date(args, "date")!!
        val important = bool(args, "important") ?: false
        val start = time(args, "time"); val endTime = time(args, "end_time")
        val endDay = date(args, "end_date") ?: day
        val recur = if (!args.has("repeat")) null else Recur.from(args.opt("repeat") as? String)
            ?: throw ToolFailure("BAD_ARGUMENT", "repeat must be ${Recur.entries.joinToString { it.key }}.")
        val reminders = reminders(args)
        val (until, count) = repeatEnd(args) ?: (null to null)
        val zone = zone(args); val color = color(args); val alarm = bool(args, "alarm") ?: false
        val location = text(args, "location", Event.TITLE_MAX); val notes = text(args, "notes", Event.TEXT_MAX)
        val extras = { e: Event -> e.copy(alarm = alarm, color = color?.takeIf { it != Int.MIN_VALUE }, location = location, notes = notes, byArka = true) }
        if (important) return extras(Event.important(day, title).copy(reminders = Event.cleanReminders(reminders ?: listOf(0)), until = until, count = count))
        val allDay = start == null
        val begin = day.atTime(start ?: LocalTime.MIDNIGHT)
        val end: LocalDateTime = when {
            allDay -> endDay.atStartOfDay()
            endTime != null -> endDay.atTime(endTime)
            else -> begin.plusHours(1).let { if (endDay.isAfter(day)) endDay.atTime(start) else it }
        }
        if (end.isBefore(begin) || (!allDay && end == begin && endTime != null)) throw ToolFailure("BAD_ARGUMENT", "The end must be after the start.")
        val r = recur ?: Recur.NONE
        return extras(Event(title = title, allDay = allDay, start = begin, end = end, recur = r,
            reminders = Event.cleanReminders(reminders ?: listOf(if (allDay) 0 else 10)), until = if (r == Recur.NONE) null else until,
            count = if (r == Recur.NONE) null else count, zone = if (allDay) null else zone?.ifEmpty { null }))
    }

    fun describe(e: Event, o: Occurrence?, veil: Veil): JSONObject = described(veil.event(e), o)

    /** [e] as it may leave. */
    private fun described(e: Event, o: Occurrence?): JSONObject {
        val start = o?.start ?: e.start; val end = o?.end ?: e.end
        return JSONObject().put("id", e.id).put("title", e.title).put("kind", if (e.kind == Kind.IMPORTANT) "important" else "event")
            .put("all_day", e.allDay).put("start", if (e.allDay) start.toLocalDate().toString() else start.toString())
            .put("end", if (e.allDay) start.toLocalDate().plusDays(e.extraDays).toString() else end.toString())
            .put("repeat", e.repeat()).put("repeat_until", e.until?.toString() ?: JSONObject.NULL).put("repeat_count", e.count ?: JSONObject.NULL)
            .put("reminders", JSONArray(e.reminders)).put("reminder_minutes", e.reminders.firstOrNull() ?: -1).put("alarm", e.alarm)
            .put("zone", e.zone ?: JSONObject.NULL).put("color", e.color?.let(::hex) ?: JSONObject.NULL)
            .put("calendar", Calendars.of(e)).put("location", e.location).put("notes", e.notes).put("by_arka", e.byArka)
            .apply { if (o != null && e.repeats) put("date", o.origin.toString()) }
    }

    private fun Event.repeat() = if (complexRule) "custom" else recur.key
}

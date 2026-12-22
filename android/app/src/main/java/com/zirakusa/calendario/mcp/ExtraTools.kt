package com.zirakusa.calendario.mcp

import com.zirakusa.calendario.data.Event
import com.zirakusa.calendario.data.Kind
import com.zirakusa.calendario.data.Lunar
import com.zirakusa.calendario.data.Recur
import com.zirakusa.calendario.data.Recurrence
import com.zirakusa.calendario.data.Remind
import com.zirakusa.calendario.data.Scope
import com.zirakusa.calendario.data.Series
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** The tools of 1.0.0 that need more than a few lines: lunar day, important days, next reminders and changing an event. */
internal object ExtraTools {
    private val ANIMALS = listOf("rat", "ox", "tiger", "rabbit", "dragon", "snake", "horse", "goat", "monkey", "rooster", "dog", "pig")
    private val STEMS = listOf("jia", "yi", "bing", "ding", "wu", "ji", "geng", "xin", "ren", "gui")
    private val BRANCHES = listOf("zi", "chou", "yin", "mao", "chen", "si", "wu", "wei", "shen", "you", "xu", "hai")
    private val TERMS = listOf("start_of_spring", "rain_water", "insects_awaken", "spring_equinox", "pure_brightness", "grain_rain", "start_of_summer",
        "grain_buds", "grain_in_ear", "summer_solstice", "minor_heat", "major_heat", "start_of_autumn", "end_of_heat", "white_dew", "autumn_equinox",
        "cold_dew", "frost_descent", "start_of_winter", "minor_snow", "major_snow", "winter_solstice", "minor_cold", "major_cold")

    fun lunar(d: LocalDate): JSONObject {
        val l = Lunar.of(d) ?: throw ToolFailure("NOT_FOUND", "The lunar calendar is computed from 1900 to 2100.")
        return JSONObject().put("date", d.toString()).put("lunar_year", l.year).put("month", l.month).put("leap_month", l.leap).put("day", l.day)
            .put("year_name", STEMS[l.stem] + "-" + BRANCHES[l.animal]).put("animal", ANIMALS[l.animal])
            .put("solar_term", Lunar.solarTerm(d)?.let { TERMS[it] } ?: JSONObject.NULL)
            .put("festival", Lunar.festival(d)?.name?.lowercase() ?: JSONObject.NULL)
    }

    fun important(data: CalendarData): JSONObject {
        val today = data.today()
        val list = data.between(today, today.plusDays(400)).filter { it.event.kind == Kind.IMPORTANT }.distinctBy { it.event.id }
            .map { o ->
                JSONObject().put("id", o.event.id).put("title", o.event.title).put("next", o.day.toString()).put("days_left", ChronoUnit.DAYS.between(today, o.day))
                    .put("since", o.event.firstDay.toString()).put("from_phone", o.event.isSystem)
            }
        return JSONObject().put("today", today.toString()).put("important_days", JSONArray(list))
    }

    fun reminders(args: JSONObject, data: CalendarData): JSONObject {
        val count = if (!args.has("count")) 5 else (args.opt("count") as? Int)?.takeIf { it in 1..20 } ?: throw ToolFailure("BAD_ARGUMENT", "count must be 1–20.")
        val now = data.now()
        val due = Remind.due(data.events(), now, now.plusDays(60), data.view()).take(count).map { d ->
            JSONObject().put("id", d.occurrence.event.id).put("title", d.occurrence.event.title).put("at", d.at.toString())
                .put("minutes_before", d.minutes).put("event_start", CalendarTools.describe(d.occurrence.event, d.occurrence).getString("start"))
                .put("alarm", d.occurrence.event.alarm).put("snoozed", false)
        }
        val snoozed = data.snoozes().filter { it.at.isAfter(now) }.mapNotNull { s ->
            data.find(s.eventId)?.let { e -> JSONObject().put("id", e.id).put("title", e.title).put("at", s.at.toString()).put("alarm", e.alarm).put("snoozed", true) }
        }
        return JSONObject().put("reminders", JSONArray((due + snoozed).sortedBy { it.getString("at") }.take(count)))
    }

    fun update(args: JSONObject, data: CalendarData): JSONObject {
        val id = CalendarTools.id(args)
        val e = data.find(id) ?: throw ToolFailure("NOT_FOUND", "No event with id $id.")
        val (scope, day) = which(e, args, "date")
        val base = Series.at(e, day)
        val title = if (args.has("title")) CalendarTools.text(args, "title", Event.TITLE_MAX).ifBlank { throw ToolFailure("BAD_ARGUMENT", "title must not be empty.") } else base.title
        val allDay = CalendarTools.bool(args, "all_day") ?: base.allDay
        val newDay = CalendarTools.date(args, "start_date") ?: base.firstDay
        val time = CalendarTools.time(args, "time"); val endTime = CalendarTools.time(args, "end_time"); val endDay = CalendarTools.date(args, "end_date")
        if (allDay && (time != null || endTime != null)) throw ToolFailure("BAD_ARGUMENT", "An all-day event has no time.")
        val start = if (allDay) newDay.atStartOfDay() else newDay.atTime(time ?: base.start.toLocalTime())
        val length = Duration.between(base.start, base.end)
        val end = when {
            allDay -> (endDay ?: newDay.plusDays(if (base.allDay) base.extraDays else 0)).atStartOfDay()
            endTime != null || endDay != null -> (endDay ?: newDay).atTime(endTime ?: base.end.toLocalTime())
            base.allDay -> start.plusHours(1)
            else -> start.plus(length)
        }
        if (end.isBefore(start)) throw ToolFailure("BAD_ARGUMENT", "The end must be after the start.")
        val recur = if (!args.has("repeat")) base.recur else Recur.from(args.opt("repeat") as? String)
            ?: throw ToolFailure("BAD_ARGUMENT", "repeat must be ${Recur.entries.joinToString { it.key }}.")
        val (until, count) = CalendarTools.repeatEnd(args) ?: (base.until to base.count)
        val zone = CalendarTools.zone(args)?.let { it.ifEmpty { null } } ?: if (args.has("zone")) null else base.zone
        val color = CalendarTools.color(args)?.let { if (it == Int.MIN_VALUE) null else it } ?: if (args.has("color")) null else base.color
        val edited = base.copy(title = title, allDay = allDay, start = start, end = end, recur = recur,
            until = if (recur == Recur.NONE) null else until, count = if (recur == Recur.NONE) null else count,
            reminders = CalendarTools.reminders(args)?.let(Event::cleanReminders) ?: base.reminders, alarm = CalendarTools.bool(args, "alarm") ?: base.alarm,
            zone = if (allDay) null else zone, color = color,
            location = if (args.has("location")) CalendarTools.text(args, "location", Event.TITLE_MAX) else base.location,
            notes = if (args.has("notes")) CalendarTools.text(args, "notes", Event.TEXT_MAX) else base.notes)
        return apply(e, day, edited, scope, data)
    }

    /** «Mover»: the time of «from_date» (or the first) to «date» and maybe «time»; a repeating event needs its scope. */
    fun move(args: JSONObject, data: CalendarData): JSONObject {
        val id = CalendarTools.id(args)
        val newDay = CalendarTools.date(args, "date")!!; val at = CalendarTools.time(args, "time")
        val e = data.find(id) ?: throw ToolFailure("NOT_FOUND", "No event with id $id.")
        if (at != null && e.allDay) throw ToolFailure("BAD_ARGUMENT", "An all-day event has no time; give only «date».")
        val (scope, day) = which(e, args, "from_date")
        return apply(e, day, CalendarTools.move(Series.at(e, day), newDay, at), scope, data)
    }

    /**
     * Which times of [e] change: a repeating event must say its scope (no default, so a whole series is never changed by
     * mistake), and «this» / «following» the day of the time ([dayKey]). Returns the scope and that day.
     */
    private fun which(e: Event, args: JSONObject, dayKey: String): Pair<Scope, LocalDate> {
        if (e.repeats && !args.has("scope")) throw ToolFailure("BAD_ARGUMENT", "This event repeats: give «scope» (this, following or all).")
        val scope = if (e.repeats) CalendarTools.scope(args) else Scope.ALL
        val given = CalendarTools.date(args, dayKey)
        if (scope != Scope.ALL && given == null) throw ToolFailure("BAD_ARGUMENT", "Give «$dayKey» with scope ${scope.key}.")
        if (e.complexRule && scope == Scope.FOLLOWING) throw ToolFailure("BAD_ARGUMENT", "This repetition comes from the phone's calendar: use scope this or all.")
        val day = given ?: e.firstDay
        if (!Recurrence.startsOn(e, day)) throw ToolFailure("NOT_FOUND", "The event does not happen on $day.")
        return scope to day
    }

    /** Saves a series change. A change that would remove an event is never applied here: it becomes a question on the phone. */
    private fun apply(e: Event, day: LocalDate, edited: Event, scope: Scope, data: CalendarData): JSONObject {
        val change = Series.edit(e, day, edited, scope)
        val asked = change.delete.mapNotNull { id -> data.find(id)?.let { data.askDelete(it, null, Scope.ALL) } }
        val saved = change.save.map { data.save(it) }
        return JSONObject().put("scope", if (e.repeats) scope.key else "all").put("events", JSONArray(saved.map { CalendarTools.describe(it, null) }))
            .apply { if (saved.size == 1) put("event", CalendarTools.describe(saved[0], null)) }
            .apply { if (asked.isNotEmpty()) put("pending_deletes", asked.size) }
    }
}

package com.zirakusa.calendario

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.provider.CalendarContract.Reminders as ProviderReminders
import androidx.core.content.ContextCompat
import com.zirakusa.calendario.data.Event
import com.zirakusa.calendario.data.Ics
import com.zirakusa.calendario.data.Kind
import com.zirakusa.calendario.data.Occurrence
import com.zirakusa.calendario.data.PhoneCalendar
import com.zirakusa.calendario.data.PhoneEvents
import com.zirakusa.calendario.data.PhoneEvents.Companion.SYSTEM_IDS
import com.zirakusa.calendario.data.Recurrence
import com.zirakusa.calendario.data.Settings
import com.zirakusa.calendario.data.SharedValues
import com.zirakusa.calendario.data.TimeView
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * The phone's calendars through Android's calendar provider (CalendarContract), only with READ_CALENDAR (and
 * WRITE_CALENDAR to change them), asked for at run time with an explanation, and only when the person turned
 * «Calendarios del teléfono» on. Any failure reads as «nothing there»: Calendario keeps its own store either way.
 */
class SystemCalendar(context: Context) : PhoneEvents {
    private val app = context.applicationContext
    private val resolver = app.contentResolver

    private fun granted(p: String) = ContextCompat.checkSelfPermission(app, p) == PackageManager.PERMISSION_GRANTED
    override val available: Boolean get() = Settings(SharedValues(app)).systemCalendars && granted(Manifest.permission.READ_CALENDAR)
    private val canWrite: Boolean get() = available && granted(Manifest.permission.WRITE_CALENDAR)

    override fun calendars(): List<PhoneCalendar> = if (!available) emptyList() else query(Calendars.CONTENT_URI,
        arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.CALENDAR_COLOR, Calendars.CALENDAR_ACCESS_LEVEL,
            Calendars.OWNER_ACCOUNT), null) { c ->
        val name = c.getString(1) ?: ""; val owner = c.getString(5) ?: ""
        PhoneCalendar(c.getLong(0), name, c.getString(2) ?: "", c.getInt(3), c.getInt(4) >= Calendars.CAL_ACCESS_CONTRIBUTOR && canWrite,
            owner.contains("#contacts@") || BIRTHDAY.containsMatchIn(name))
    }

    override fun between(from: LocalDate, to: LocalDate, view: TimeView): List<Occurrence> {
        if (!available) return emptyList()
        val calendars = calendars().associateBy { it.id }
        val begin = from.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val end = to.plusDays(2).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val uri = Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, begin); ContentUris.appendId(it, end) }.build()
        val cache = HashMap<Long, Event?>()
        return query(uri, arrayOf(Instances.EVENT_ID, Instances.BEGIN, Instances.END, Instances.ALL_DAY), null) { c ->
            val e = cache.getOrPut(c.getLong(0)) { event(SYSTEM_IDS + c.getLong(0), calendars) } ?: return@query null
            val allDay = c.getInt(3) == 1
            val s = time(c.getLong(1), allDay, view.display); val f = time(c.getLong(2), allDay, view.display)
            val origin = if (allDay) s.toLocalDate() else Instant.ofEpochMilli(c.getLong(1)).atZone(e.zoneOr(view.phone)).toLocalDate()
            Occurrence(e, s, if (allDay) maxOf(s, f.minusDays(1)) else f, origin)
        }.filterNotNull().filter { !it.lastDay.isBefore(from) && !it.day.isAfter(to) }
    }

    override fun event(id: Long): Event? = if (!available || id < SYSTEM_IDS) null else event(id, calendars().associateBy { it.id })

    private fun event(id: Long, calendars: Map<Long, PhoneCalendar>): Event? = query(ContentUris.withAppendedId(Events.CONTENT_URI, id - SYSTEM_IDS),
        arrayOf(Events.TITLE, Events.DTSTART, Events.DTEND, Events.DURATION, Events.ALL_DAY, Events.EVENT_TIMEZONE, Events.RRULE, Events.EVENT_LOCATION,
            Events.DESCRIPTION, Events.CALENDAR_ID, Events.EVENT_COLOR, Events.DELETED), null) { c ->
        if (c.getInt(11) == 1) return@query null
        val allDay = c.getInt(4) == 1
        val phone = ZoneId.systemDefault()
        val zone = c.getString(5)?.let { runCatching { ZoneId.of(it) }.getOrNull() }?.takeIf { !allDay && it != phone }
        val start = time(c.getLong(1), allDay, zone ?: phone)
        val length = if (!c.isNull(2)) c.getLong(2) - c.getLong(1) else c.getString(3)?.let(::duration) ?: if (allDay) DAY else HOUR
        val end = time(c.getLong(1) + length, allDay, zone ?: phone).let { if (allDay) maxOf(start, it.minusDays(1)) else it }
        val rule = c.getString(6)?.takeIf { it.isNotBlank() }
        val parsed = rule?.let { Ics.readRule(it) }
        val calendar = calendars[c.getLong(9)]
        Event(id, c.getString(0) ?: "", if (calendar?.birthdays == true) Kind.IMPORTANT else Kind.EVENT, allDay, start, end,
            parsed?.recur ?: com.zirakusa.calendario.data.Recur.NONE, reminders(id), c.getString(7) ?: "", c.getString(8) ?: "",
            until = parsed?.until, count = parsed?.count, zone = zone?.id, color = if (c.isNull(10)) null else c.getInt(10),
            calendar = c.getLong(9), rule = rule)
    }.firstOrNull()

    private fun reminders(id: Long): List<Int> = query(ProviderReminders.CONTENT_URI, arrayOf(ProviderReminders.MINUTES),
        "${ProviderReminders.EVENT_ID} = ?", arrayOf((id - SYSTEM_IDS).toString())) { it.getInt(0) }.let(Event::cleanReminders)

    override fun save(event: Event): Event? {
        if (!canWrite || event.calendar == Event.LOCAL) return null
        val phone = ZoneId.systemDefault()
        val zone = if (event.allDay) ZoneOffset.UTC else event.zoneOr(phone)
        val start = event.start.atZone(zone).toInstant().toEpochMilli()
        val end = (if (event.allDay) event.end.toLocalDate().plusDays(1).atStartOfDay() else event.end).atZone(zone).toInstant().toEpochMilli()
        val keepRule = event.complexRule
        val values = ContentValues().apply {
            put(Events.TITLE, event.title); put(Events.DTSTART, start); put(Events.ALL_DAY, if (event.allDay) 1 else 0)
            put(Events.EVENT_TIMEZONE, if (event.allDay) "UTC" else zone.id); put(Events.EVENT_LOCATION, event.location); put(Events.DESCRIPTION, event.notes)
            if (event.color != null) put(Events.EVENT_COLOR, event.color) else putNull(Events.EVENT_COLOR)
            if (event.repeats || keepRule) {
                putNull(Events.DTEND); put(Events.DURATION, "P${(end - start) / 1000}S")
                if (!keepRule) put(Events.RRULE, Ics.rule(event, zone))
            } else { put(Events.DTEND, end); putNull(Events.DURATION); putNull(Events.RRULE) }
        }
        return runCatching {
            val id = if (event.id >= SYSTEM_IDS) {
                resolver.update(ContentUris.withAppendedId(Events.CONTENT_URI, event.id - SYSTEM_IDS), values, null, null)
                event.id - SYSTEM_IDS
            } else {
                values.put(Events.CALENDAR_ID, event.calendar)
                ContentUris.parseId(resolver.insert(Events.CONTENT_URI, values) ?: return null)
            }
            resolver.delete(ProviderReminders.CONTENT_URI, "${ProviderReminders.EVENT_ID} = ?", arrayOf(id.toString()))
            event.reminders.forEach { m ->
                resolver.insert(ProviderReminders.CONTENT_URI, ContentValues().apply {
                    put(ProviderReminders.EVENT_ID, id); put(ProviderReminders.MINUTES, m); put(ProviderReminders.METHOD, ProviderReminders.METHOD_ALERT)
                })
            }
            // «Solo este» taken out: a cancelled exception for each day of the series that has none yet.
            event.skip.filter { Recurrence.matches(event, it) }.forEach { day ->
                val original = day.atTime(event.start.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
                resolver.insert(ContentUris.withAppendedId(Events.CONTENT_EXCEPTION_URI, id), ContentValues().apply {
                    put(Events.ORIGINAL_INSTANCE_TIME, original); put(Events.STATUS, Events.STATUS_CANCELED)
                })
            }
            event.copy(id = SYSTEM_IDS + id, skip = emptySet())
        }.getOrNull()
    }

    override fun delete(id: Long): Boolean = canWrite && id >= SYSTEM_IDS &&
        runCatching { resolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, id - SYSTEM_IDS), null, null) > 0 }.getOrDefault(false)

    private fun <T> query(uri: android.net.Uri, columns: Array<String>, where: String?, args: Array<String>? = null, read: (Cursor) -> T): List<T> =
        runCatching {
            resolver.query(uri, columns, where, args, null)?.use { c -> buildList { while (c.moveToNext()) add(read(c)) } } ?: emptyList()
        }.getOrDefault(emptyList())

    private fun time(millis: Long, allDay: Boolean, zone: ZoneId): LocalDateTime =
        if (allDay) Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay()
        else Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime()

    /** «P3600S», «PT1H», «P1D» → milliseconds. */
    private fun duration(text: String): Long? = runCatching { java.time.Duration.parse(text.replace(Regex("^P(\\d+)S$"), "PT$1S")).toMillis() }.getOrNull()

    private companion object {
        const val HOUR = 3_600_000L
        const val DAY = 86_400_000L
        val BIRTHDAY = Regex("birthday|cumplea", RegexOption.IGNORE_CASE)
    }
}

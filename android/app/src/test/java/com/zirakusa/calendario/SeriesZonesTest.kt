package com.zirakusa.calendario

import com.zirakusa.calendario.data.Calendar
import com.zirakusa.calendario.data.Deletions
import com.zirakusa.calendario.data.Event
import com.zirakusa.calendario.data.EventStore
import com.zirakusa.calendario.data.Ics
import com.zirakusa.calendario.data.Kind
import com.zirakusa.calendario.data.MapValues
import com.zirakusa.calendario.data.Recur
import com.zirakusa.calendario.data.Recurrence
import com.zirakusa.calendario.data.Remind
import com.zirakusa.calendario.data.Scope
import com.zirakusa.calendario.data.Series
import com.zirakusa.calendario.data.Settings
import com.zirakusa.calendario.data.TimeView
import com.zirakusa.calendario.data.Widgets
import com.zirakusa.calendario.data.Zones
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** (Robolectric only for org.json.) Ends of repetition, the three scopes, zones, several reminders and snoozes, .ics, pending deletions and widgets. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeriesZonesTest {
    private fun d(m: Int, day: Int, y: Int = 2026) = LocalDate.of(y, m, day)
    private fun t(m: Int, day: Int, h: Int, min: Int = 0, y: Int = 2026) = LocalDateTime.of(y, m, day, h, min)
    private val weekly = Event(1, "Yoga", start = t(11, 2, 18), end = t(11, 2, 19), recur = Recur.WEEKLY)
    private fun days(e: Event, from: LocalDate, to: LocalDate) = Calendar.between(listOf(e), from, to).map { it.day }

    @Test fun endOfRepetition() {
        assertEquals(listOf(d(11, 2), d(11, 9), d(11, 16)), days(weekly.copy(count = 3), d(11, 1), d(12, 31)))
        assertEquals(listOf(d(11, 2), d(11, 9)), days(weekly.copy(until = d(11, 15)), d(11, 1), d(12, 31)))
        assertEquals(listOf(d(11, 2), d(11, 16)), days(weekly.copy(count = 3, skip = setOf(d(11, 9))), d(11, 1), d(12, 31)))   // a day taken out still counts
        val monthly31 = Event(2, "Pago", start = t(1, 31, 9), recur = Recur.MONTHLY, count = 3)
        assertEquals(d(5, 31), Recurrence.lastStart(monthly31))                                                       // Jan, Mar, May
        assertEquals(2, Recurrence.startsBefore(monthly31, d(5, 31)))
        assertEquals(2, Recurrence.startsBefore(weekly, d(11, 16))); assertEquals(3, Recurrence.startsBefore(weekly, d(11, 17)))
        assertNull(Recurrence.lastStart(weekly))
        val store = EventStore(MapValues())
        store.save(weekly.copy(until = d(11, 9))); store.save(weekly.copy(id = 0, title = "Siempre"))
        assertEquals(1, store.deleteExpired(d(11, 21))); assertEquals("Siempre", store.list().single().title)
    }

    @Test fun deleteOneFollowingOrAll() {
        val one = Series.delete(weekly, d(11, 9), Scope.THIS).save.single()
        assertEquals(setOf(d(11, 9)), one.skip)
        assertEquals(listOf(d(11, 2), d(11, 16)), days(one, d(11, 1), d(11, 16)))
        val following = Series.delete(weekly, d(11, 16), Scope.FOLLOWING).save.single()
        assertEquals(d(11, 15), following.until); assertEquals(listOf(d(11, 2), d(11, 9)), days(following, d(11, 1), d(12, 31)))
        assertEquals(listOf(1L), Series.delete(weekly, d(11, 2), Scope.FOLLOWING).delete)    // from the first: all of it
        assertEquals(listOf(1L), Series.delete(weekly, d(11, 9), Scope.ALL).delete)
        assertEquals(listOf(5L), Series.delete(Event(5, "Una vez", start = t(11, 3, 9)), d(11, 3), Scope.THIS).delete)
    }

    @Test fun editOneFollowingOrAll() {
        val at16 = Series.at(weekly, d(11, 16))
        assertEquals(t(11, 16, 18), at16.start)
        val later = at16.copy(start = t(11, 16, 20), end = t(11, 16, 21), title = "Yoga tarde")
        // Solo este: the series skips that day and a single event takes it.
        val c1 = Series.edit(weekly, d(11, 16), later, Scope.THIS)
        assertEquals(setOf(d(11, 16)), c1.save[0].skip)
        assertEquals(Recur.NONE, c1.save[1].recur); assertEquals(0L, c1.save[1].id); assertEquals(t(11, 16, 20), c1.save[1].start)
        // Este y los siguientes: cut the day before, a new series from there (with what is left of the count).
        val c2 = Series.edit(weekly.copy(count = 5), d(11, 16), later.copy(count = 5), Scope.FOLLOWING)
        assertEquals(d(11, 15), c2.save[0].until); assertNull(c2.save[0].count)
        assertEquals(3, c2.save[1].count); assertEquals(t(11, 16, 20), c2.save[1].start); assertEquals(Recur.WEEKLY, c2.save[1].recur)
        // Todos: same first day, the new time and title.
        val c3 = Series.edit(weekly, d(11, 16), later, Scope.ALL).save.single()
        assertEquals(1L, c3.id); assertEquals(t(11, 2, 20), c3.start); assertEquals(t(11, 2, 21), c3.end); assertEquals("Yoga tarde", c3.title)
    }

    @Test fun zones() {
        val guayaquil = ZoneId.of("America/Guayaquil"); val madrid = ZoneId.of("Europe/Madrid")
        // 18:00 in Madrid is 12:00 in Guayaquil (winter): shown in the phone's zone.
        val call = Event(1, "Llamada", start = t(11, 23, 18), end = t(11, 23, 19), zone = "Europe/Madrid")
        val o = Calendar.between(listOf(call), d(11, 23), d(11, 23), TimeView(guayaquil)).single()
        assertEquals(t(11, 23, 12), o.start); assertEquals(d(11, 23), o.origin)
        // 01:00 Madrid is the day before in Guayaquil.
        val early = call.copy(start = t(11, 24, 1), end = t(11, 24, 2))
        assertEquals(t(11, 23, 19), Calendar.on(listOf(early), d(11, 23), TimeView(guayaquil)).single().start)
        assertTrue(Calendar.on(listOf(early), d(11, 24), TimeView(guayaquil)).isEmpty())
        // «Zona horaria de casa»: an event in the phone's zone shown in Madrid.
        val local = Event(2, "Cena", start = t(11, 23, 20))
        assertEquals(t(11, 24, 2), Calendar.between(listOf(local), d(11, 23), d(11, 24), TimeView(guayaquil, madrid)).single().start)
        assertEquals(t(11, 23, 20), Calendar.between(listOf(local), d(11, 23), d(11, 24)).single().start)      // no view: as written
        assertEquals("GMT-5", Zones.offset(guayaquil, Instant.parse("2026-11-23T00:00:00Z")))
        assertEquals("GMT+5:30", Zones.offset(ZoneId.of("Asia/Kolkata"), Instant.parse("2026-11-23T00:00:00Z")))
        assertTrue(Zones.search("guaya").contains("America/Guayaquil")); assertTrue(Zones.search("sao paulo").contains("America/Sao_Paulo"))
        assertTrue(Zones.all().none { it.startsWith("Etc/") }); assertEquals("Buenos Aires", Zones.city("America/Argentina/Buenos_Aires"))
        val s = Settings(MapValues()); assertNull(s.homeZone); s.homeZone = "Nowhere/City"; assertNull(s.homeZone); s.homeZone = "Europe/Madrid"; assertEquals("Europe/Madrid", s.homeZone)
        assertEquals(47, Calendar.weekNumber(d(11, 21))); assertEquals(47, Calendar.weekNumber(d(11, 21), DayOfWeek.SUNDAY))
        assertEquals(48, Calendar.weekNumber(d(11, 22), DayOfWeek.SUNDAY)); assertEquals(47, Calendar.weekNumber(d(11, 22)))
    }

    @Test fun severalRemindersAndSnooze() {
        val meeting = Event(1, "Reunión", start = t(11, 23, 9), reminders = listOf(10, 60, 1440))
        assertEquals(listOf(t(11, 22, 9), t(11, 23, 8), t(11, 23, 8, 50)), Remind.due(listOf(meeting), t(11, 21, 0), t(11, 24, 0)).map { it.at })
        val allDay = Event.important(d(12, 2)).copy(id = 2, reminders = listOf(0, 1440))
        assertEquals(listOf(t(12, 1, 9), t(12, 2, 9)), Remind.due(listOf(allDay), t(11, 30, 0), t(12, 3, 0)).map { it.at })
        val system = meeting.copy(id = 3, calendar = 7)
        assertTrue(Remind.due(listOf(system), t(11, 21, 0), t(11, 24, 0)).isEmpty())          // the phone's calendars remind their own
        val snoozes = Remind.snooze(emptyList(), 1, d(11, 23), t(11, 23, 8, 50, ).withSecond(12))
        assertEquals(t(11, 23, 9, 0).withSecond(12), snoozes.single().at)
        assertEquals(snoozes.single().at, Remind.next(emptyList(), t(11, 23, 8, 55), snoozes))
        assertEquals(1, Remind.snooze(snoozes, 1, d(11, 23), t(11, 23, 9, 1)).size)            // snoozing again replaces it
        val (due, waiting) = Remind.splitSnoozes(snoozes, t(11, 23, 9, 5))
        assertEquals(1, due.size); assertTrue(waiting.isEmpty())
        assertEquals(snoozes, Remind.parseSnoozes(Remind.writeSnoozes(snoozes)))
        // 0.8.0 stored one «reminder»: read as a list (-1 = none).
        val old = JSONObject().put("id", 4).put("title", "Viejo").put("start", "2026-11-23T09:00").put("end", "2026-11-23T10:00").put("reminder", 30)
        assertEquals(listOf(30), Event.parse(old)!!.reminders)
        assertEquals(emptyList<Int>(), Event.parse(old.put("reminder", -1))!!.reminders)
        assertEquals(listOf(0, 5, 10, 15, 30), Event.cleanReminders(listOf(30, 10, 10, -4, 0, 5, 15, 60)))
    }

    @Test fun icsRoundTrip() {
        val madrid = Event(1, "Congreso; día 1, sala B", start = t(11, 23, 18), end = t(11, 23, 19, 30), zone = "Europe/Madrid",
            recur = Recur.WEEKLY, count = 4, skip = setOf(d(11, 30)), reminders = listOf(10, 1440), location = "Centro", notes = "Línea 1\nLínea 2")
        val birthday = Event.important(d(12, 2, 1990), "Cumpleaños de Ana").copy(id = 2, reminders = listOf(0, 1440))
        val trip = Event(3, "Viaje", allDay = true, start = d(12, 20).atStartOfDay(), end = d(12, 27).atStartOfDay(), recur = Recur.YEARLY, until = d(12, 20, 2030))
        val text = Ics.export(listOf(madrid, birthday, trip), Instant.parse("2026-11-21T12:00:00Z"))
        assertTrue(text.contains("DTSTART;TZID=Europe/Madrid:20261123T180000\r\n")); assertTrue(text.contains("RRULE:FREQ=WEEKLY;COUNT=4"))
        assertTrue(text.contains("SUMMARY:Congreso\\; día 1\\, sala B")); assertTrue(text.contains("DTEND;VALUE=DATE:20261228"))
        assertTrue(text.lines().all { it.toByteArray().size <= 77 })
        val back = Ics.parse(text, ZoneId.of("America/Guayaquil"))
        assertEquals(0, back.simplified)
        val strip = { e: Event -> e.copy(id = 0) }
        assertEquals(listOf(madrid, birthday, trip).map(strip), back.events)
        // From another app: UTC times, a rule Calendario can't follow (kept as a single event), folded lines.
        val other = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nSUMMARY:Reunión con un tí\r\n tulo largo\r\nDTSTART:20261124T150000Z\r\nDURATION:PT45M\r\n" +
            "RRULE:FREQ=WEEKLY;BYDAY=MO,WE\r\nBEGIN:VALARM\r\nTRIGGER:-PT15M\r\nEND:VALARM\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
        val read = Ics.parse(other, ZoneId.of("America/Guayaquil"))
        assertEquals(1, read.simplified)
        val e = read.events.single()
        assertEquals("Reunión con un título largo", e.title); assertEquals(t(11, 24, 10), e.start); assertEquals(t(11, 24, 10, 45), e.end)
        assertEquals(Recur.NONE, e.recur); assertEquals(listOf(15), e.reminders); assertEquals(Kind.EVENT, e.kind)
        assertTrue(Ics.parse("no es un calendario", ZoneId.of("UTC")).events.isEmpty())
    }

    @Test fun pendingDeletionsAndWidgets() {
        val now = t(11, 21, 10)
        val (list, ask) = Deletions.ask(emptyList(), weekly, d(11, 9), Scope.THIS, now)
        assertEquals(1, ask.key); assertEquals(list, Deletions.parse(Deletions.write(list), now))
        assertTrue(Deletions.parse(Deletions.write(list), now.plusHours(25)).isEmpty())       // a day later the ask is gone
        assertEquals(1, Deletions.ask(list, weekly, d(11, 9), Scope.ALL, now).first.size)     // the same again replaces it
        val occ = Calendar.between(listOf(weekly, Event(2, "Ya pasó", start = t(11, 21, 8), end = t(11, 21, 9)), Event(3, "Hoy", allDay = true,
            start = d(11, 21).atStartOfDay(), end = d(11, 21).atStartOfDay())), d(11, 21), d(11, 30))
        assertEquals(listOf("Hoy", "Yoga"), Widgets.upcoming(occ, now, 2).map { it.event.title })
        val (today, more) = Widgets.today(occ, d(11, 21), 1)
        assertEquals(listOf("Hoy"), today.map { it.event.title }); assertEquals(1, more)
        assertFalse(Widgets.upcoming(occ, now, 1).size > 1)
    }
}

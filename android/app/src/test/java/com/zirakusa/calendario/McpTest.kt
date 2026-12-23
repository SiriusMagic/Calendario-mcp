package com.zirakusa.calendario

import com.zirakusa.calendario.data.Event
import com.zirakusa.calendario.data.EventStore
import com.zirakusa.calendario.data.MapValues
import com.zirakusa.calendario.data.Recur
import com.zirakusa.calendario.data.Remind
import com.zirakusa.calendario.data.NoPhone
import com.zirakusa.calendario.data.Writes
import com.zirakusa.calendario.mcp.CalendarTools
import com.zirakusa.calendario.mcp.Confirm
import com.zirakusa.calendario.data.Snooze
import java.time.LocalDate
import com.zirakusa.calendario.mcp.Access
import com.zirakusa.calendario.mcp.CalendarData
import com.zirakusa.calendario.mcp.McpHandler
import com.zirakusa.calendario.mcp.Token
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

/** Calendario's MCP: tools list, good calls, bad arguments, not found, read-only tokens, wrong tokens, hub link. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class McpTest {
    private val store = EventStore(MapValues())
    private val data = object : CalendarData {
        var shown = true
        val asks = ArrayList<Confirm>()
        var snoozes = listOf<Snooze>()
        override fun events() = store.list()
        override fun add(event: Event) = store.save(event)
        override fun holidays() = shown
        override fun today(): LocalDate = LocalDate.of(2026, 11, 21)
        override fun now(): LocalDateTime = LocalDateTime.of(2026, 11, 21, 10, 0)
        override fun ask(confirm: Confirm) = asks.add(confirm)
        override fun snoozes() = snoozes
    }
    private val writer = Token("cld_" + "w".repeat(40), Access.WRITE)
    private val reader = Token("cld_" + "r".repeat(40), Access.READ)
    private val handler = McpHandler({ listOf(writer, reader) }, data, "0.1.0")

    init {
        store.save(Event(title = "Yoga", start = LocalDateTime.of(2026, 11, 2, 18, 0), end = LocalDateTime.of(2026, 11, 2, 19, 0), recur = Recur.WEEKLY, location = "Parque"))
        store.save(Event.important(java.time.LocalDate.of(1990, 12, 2), "Cumpleaños de Ana"))
    }

    private fun rpc(token: Token, method: String, params: JSONObject = JSONObject()) = runBlocking {
        JSONObject(handler.handle("POST", "/mcp", mapOf("Authorization" to "Bearer ${token.secret}"), emptyMap(),
            JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", method).put("params", params).toString()).body).getJSONObject("result")
    }
    private fun tool(name: String, args: JSONObject, token: Token = writer) = rpc(token, "tools/call", JSONObject().put("name", name).put("arguments", args))
    private fun ok(name: String, args: JSONObject = JSONObject()) =
        tool(name, args).also { assertFalse(it.toString(), it.optBoolean("isError")) }.getJSONObject("structuredContent")
    private fun code(name: String, args: JSONObject = JSONObject(), token: Token = writer) = tool(name, args, token).also { assertTrue(it.optBoolean("isError")) }
        .getJSONObject("structuredContent").getJSONObject("error").getString("code")
    /**
     * An asking tool: the answer promises nothing and nothing changed; then the person's yes, as Calendario does it.
     * «events»: what was written, described as the tools do.
     */
    private fun yes(name: String, args: JSONObject = JSONObject()): JSONObject {
        val before = store.list() to data.snoozes
        assertTrue(ok(name, args).getBoolean("needs_confirmation")); assertEquals(before, store.list() to data.snoozes)
        val c = data.asks.removeAt(data.asks.lastIndex); val plan = CalendarTools.plan(c.tool, c.args, data)
        if (c.tool == "reminder_snooze") data.snoozes = Remind.snooze(data.snoozes, plan.before!!.id, plan.day, data.now())
        val saved = Writes.apply(plan.change, store, NoPhone).map { CalendarTools.describe(it, null, com.zirakusa.calendario.data.Veil()) }
        return JSONObject().put("events", JSONArray(saved)).apply { if (saved.size == 1) put("event", saved[0]) }
    }
    private fun names(token: Token) = rpc(token, "tools/list").getJSONArray("tools").let { t -> (0 until t.length()).map { t.getJSONObject(it).getString("name") } }

    @Test fun listsTheTools() {
        val reads = listOf("calendar_events", "calendar_day", "calendar_holidays", "calendar_calendars", "calendar_lunar_day", "calendar_week_number",
            "calendar_important_days", "calendar_reminders_next", "calendar_ics_export")
        assertEquals(reads + listOf("calendar_event_create", "calendar_event_update", "calendar_event_delete", "calendar_event_move", "reminder_snooze"), names(writer))
        assertEquals(reads, names(reader))
        val init = rpc(writer, "initialize")
        assertEquals("calendario", init.getJSONObject("serverInfo").getString("name"))
        assertEquals("redirect", init.getJSONObject("_meta").getJSONObject(McpHandler.TOKEN_META).getString("kind"))
    }

    @Test fun readsEventsDaysAndHolidays() {
        val nov = ok("calendar_events", JSONObject().put("from", "2026-11-01").put("to", "2026-11-30"))
        assertEquals(5, nov.getInt("total"))
        assertEquals("2026-11-02T18:00", nov.getJSONArray("events").getJSONObject(0).getString("start"))
        assertEquals(1, ok("calendar_events", JSONObject().put("from", "2026-12-01").put("to", "2026-12-06").put("query", "ana")).getInt("total"))
        val day = ok("calendar_day", JSONObject().put("date", "2026-11-02"))
        assertEquals("souls", day.getString("holiday")); assertEquals("monday", day.getString("weekday"))
        assertEquals("Yoga", day.getJSONArray("events").getJSONObject(0).getString("title"))
        assertEquals(11, ok("calendar_holidays", JSONObject().put("year", 2026)).getJSONArray("holidays").length())
        data.shown = false
        assertEquals(0, ok("calendar_holidays", JSONObject().put("year", 2026)).getJSONArray("holidays").length())
    }

    @Test fun createsAndDeletes() {
        val e = ok("calendar_event_create", JSONObject().put("title", "Dentista").put("date", "2026-11-24").put("time", "15:30")).getJSONObject("event")
        assertEquals("2026-11-24T15:30", e.getString("start")); assertEquals("2026-11-24T16:30", e.getString("end")); assertEquals(10, e.getInt("reminder_minutes"))
        val all = ok("calendar_event_create", JSONObject().put("title", "Vacaciones").put("date", "2026-12-20").put("end_date", "2026-12-27")).getJSONObject("event")
        assertTrue(all.getBoolean("all_day")); assertEquals("2026-12-27", all.getString("end"))
        val imp = ok("calendar_event_create", JSONObject().put("title", "Aniversario").put("date", "2015-06-14").put("important", true)).getJSONObject("event")
        assertEquals("important", imp.getString("kind")); assertEquals("yearly", imp.getString("repeat"))
        // Postponed: another day and time, the same hour long; without «time» it keeps its hour.
        val moved = yes("calendar_event_move", JSONObject().put("id", e.getLong("id")).put("date", "2026-11-27").put("time", "10:00")).getJSONObject("event")
        assertEquals("2026-11-27T10:00", moved.getString("start")); assertEquals("2026-11-27T11:00", moved.getString("end")); assertEquals(e.getLong("id"), moved.getLong("id"))
        assertEquals("2026-11-28T10:00", yes("calendar_event_move", JSONObject().put("id", e.getLong("id")).put("date", "2026-11-28")).getJSONObject("event").getString("start"))
        assertEquals("BAD_ARGUMENT", code("calendar_event_move", JSONObject().put("id", all.getLong("id")).put("date", "2026-12-21").put("time", "09:00")))
        assertEquals("2026-12-28", yes("calendar_event_move", JSONObject().put("id", all.getLong("id")).put("date", "2026-12-21")).getJSONObject("event").getString("end"))
        // Deleting only asks: the event stays until the person says yes on the phone.
        assertEquals(5, store.list().size); yes("calendar_event_delete", JSONObject().put("id", e.getLong("id")))
        assertEquals(4, store.list().size); assertTrue(store.list().none { it.id == e.getLong("id") })
    }

    @Test fun badArgumentsAreRefused() {
        assertEquals("BAD_ARGUMENT", code("calendar_events", JSONObject().put("from", "2026-11-01")))
        assertEquals("BAD_ARGUMENT", code("calendar_events", JSONObject().put("from", "2026-11-30").put("to", "2026-11-01")))
        assertEquals("BAD_ARGUMENT", code("calendar_events", JSONObject().put("from", "2026-01-01").put("to", "2027-06-01")))
        assertEquals("BAD_ARGUMENT", code("calendar_day", JSONObject().put("date", "mañana")))
        assertEquals("BAD_ARGUMENT", code("calendar_holidays", JSONObject().put("year", "2026")))
        assertEquals("BAD_ARGUMENT", code("calendar_event_create", JSONObject().put("title", " ").put("date", "2026-11-24")))
        assertEquals("BAD_ARGUMENT", code("calendar_event_create", JSONObject().put("title", "X").put("date", "2026-11-24").put("time", "25:00")))
        assertEquals("BAD_ARGUMENT", code("calendar_event_create", JSONObject().put("title", "X").put("date", "2026-11-24").put("time", "10:00").put("end_time", "09:00")))
        assertEquals("BAD_ARGUMENT", code("calendar_event_create", JSONObject().put("title", "X").put("date", "2026-11-24").put("repeat", "hourly")))
        assertEquals("BAD_ARGUMENT", code("calendar_event_create", JSONObject().put("title", "X").put("date", "2026-11-24").put("sql", "DROP")))
        assertEquals("BAD_ARGUMENT", code("calendar_event_delete", JSONObject().put("id", "1")))
        assertEquals("BAD_ARGUMENT", code("calendar_event_move", JSONObject().put("id", 1).put("date", "mañana")))
        assertEquals("BAD_ARGUMENT", code("calendar_event_move", JSONObject().put("id", 1).put("date", "2026-12-01").put("time", "25:00")))
        assertEquals("BAD_ARGUMENT", code("calendar_event_move", JSONObject().put("id", 1)))
        assertEquals("BAD_ARGUMENT", code("calendar_event_create", JSONObject().put("title", "X").put("date", "2026-11-24").put("reminders", JSONArray(listOf(5, -3)))))
        assertEquals("BAD_ARGUMENT", code("calendar_event_create", JSONObject().put("title", "X").put("date", "2026-11-24").put("repeat", "weekly")
            .put("repeat_until", "2026-12-24").put("repeat_count", 3)))
        assertEquals("BAD_ARGUMENT", code("calendar_event_create", JSONObject().put("title", "X").put("date", "2026-11-24").put("zone", "Mars/Base")))
        assertEquals("BAD_ARGUMENT", code("calendar_event_create", JSONObject().put("title", "X").put("date", "2026-11-24").put("color", "red")))
        assertEquals("BAD_ARGUMENT", code("calendar_event_update", JSONObject().put("id", 1).put("scope", "some")))
        assertEquals("BAD_ARGUMENT", code("calendar_event_update", JSONObject().put("id", 1).put("scope", "this")))          // no «date»
        assertEquals("BAD_ARGUMENT", code("calendar_event_delete", JSONObject().put("id", 1).put("scope", "following")))
        assertEquals("BAD_ARGUMENT", code("calendar_lunar_day", JSONObject().put("date", "luna")))
        assertEquals("BAD_ARGUMENT", code("calendar_week_number", JSONObject()))
        assertEquals("BAD_ARGUMENT", code("calendar_reminders_next", JSONObject().put("count", 50)))
        assertEquals("BAD_ARGUMENT", code("calendar_calendars", JSONObject().put("all", true)))
        assertEquals("BAD_ARGUMENT", code("calendar_important_days", JSONObject().put("x", 1)))
        assertEquals("BAD_ARGUMENT", code("calendar_ics_export", JSONObject().put("x", 1)))
        assertEquals("BAD_ARGUMENT", code("reminder_snooze", JSONObject().put("id", "1")))
        assertEquals(2, store.list().size); assertTrue(data.asks.isEmpty())
    }

    @Test fun notFoundUnknownAndReadOnly() {
        assertEquals("NOT_FOUND", code("calendar_event_delete", JSONObject().put("id", 99)))
        assertEquals("NOT_FOUND", code("calendar_event_move", JSONObject().put("id", 99).put("date", "2026-12-01")))
        assertEquals("NOT_FOUND", code("calendar_event_update", JSONObject().put("id", 99).put("title", "X")))
        assertEquals("NOT_FOUND", code("calendar_event_update", JSONObject().put("id", 1).put("scope", "this").put("date", "2026-11-03")))  // no yoga that Tuesday
        assertEquals("NOT_FOUND", code("reminder_snooze", JSONObject().put("id", 99)))
        assertEquals("NOT_FOUND", code("reminder_snooze", JSONObject().put("id", 1).put("date", "2026-11-03")))
        assertEquals("NOT_FOUND", code("calendar_lunar_day", JSONObject().put("date", "1850-01-01")))
        assertEquals("READ_ONLY", code("calendar_event_update", JSONObject().put("id", 1).put("title", "X"), reader))
        assertEquals("READ_ONLY", code("reminder_snooze", JSONObject().put("id", 1), reader))
        assertEquals("UNKNOWN_TOOL", code("calendar_shell"))
        assertEquals("READ_ONLY", code("calendar_event_delete", JSONObject().put("id", 1), reader))
        assertEquals("READ_ONLY", code("calendar_event_create", JSONObject().put("title", "X").put("date", "2026-11-24"), reader))
        assertEquals(0, ok("calendar_events", JSONObject().put("from", "2026-11-03").put("to", "2026-11-08")).getInt("total"))
    }

    @Test fun newReadTools() {
        val lunar = ok("calendar_lunar_day", JSONObject().put("date", "2026-02-17"))
        assertEquals(2026, lunar.getInt("lunar_year")); assertEquals(1, lunar.getInt("month")); assertEquals(1, lunar.getInt("day"))
        assertEquals("horse", lunar.getString("animal")); assertEquals("new_year", lunar.getString("festival")); assertEquals("bing-wu", lunar.getString("year_name"))
        val week = ok("calendar_week_number", JSONObject().put("date", "2026-11-22"))
        assertEquals(47, week.getInt("iso_week")); assertEquals(47, week.getInt("week"))
        val important = ok("calendar_important_days").getJSONArray("important_days").getJSONObject(0)
        assertEquals("Cumpleaños de Ana", important.getString("title")); assertEquals(11, important.getInt("days_left"))
        val next = ok("calendar_reminders_next", JSONObject().put("count", 2)).getJSONArray("reminders")
        assertEquals(2, next.length()); assertEquals("2026-11-23T17:50", next.getJSONObject(0).getString("at"))
        val calendars = ok("calendar_calendars").getJSONArray("calendars")
        assertEquals(listOf("local", "important", "holidays"), (0 until calendars.length()).map { calendars.getJSONObject(it).getString("key") })
        val ics = ok("calendar_ics_export")
        assertEquals(2, ics.getInt("count")); assertTrue(ics.getString("ics").contains("SUMMARY:Yoga"))
    }

    @Test fun updateScopesAndSnooze() {
        // Only the yoga of 16 Nov at 20:00: the series skips that day, a single event takes it.
        val one = yes("calendar_event_update", JSONObject().put("id", 1).put("scope", "this").put("date", "2026-11-16").put("time", "20:00")).getJSONArray("events")
        assertEquals(2, one.length()); assertEquals("2026-11-16T20:00", one.getJSONObject(1).getString("start")); assertEquals("none", one.getJSONObject(1).getString("repeat"))
        assertEquals(listOf("2026-11-09T18:00", "2026-11-16T20:00", "2026-11-23T18:00"),
            ok("calendar_events", JSONObject().put("from", "2026-11-09").put("to", "2026-11-23").put("query", "yoga")).getJSONArray("events").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("start") } })
        // From 30 Nov on, in another place and with two reminders, three more times.
        val following = yes("calendar_event_update", JSONObject().put("id", 1).put("scope", "following").put("date", "2026-11-30").put("location", "Gimnasio")
            .put("reminders", JSONArray(listOf(15, 60))).put("repeat_count", 3)).getJSONArray("events")
        assertEquals("2026-11-29", following.getJSONObject(0).getString("repeat_until"))
        val next = following.getJSONObject(1)
        assertEquals("Gimnasio", next.getString("location")); assertEquals(3, next.getInt("repeat_count")); assertEquals(JSONArray(listOf(15, 60)).toString(), next.getJSONArray("reminders").toString())
        // All: the title, colour and zone of the whole series.
        val all = yes("calendar_event_update", JSONObject().put("id", 1).put("scope", "all").put("title", "Yoga suave").put("color", "#30A46C").put("zone", "America/Guayaquil")).getJSONArray("events")
        assertEquals("Yoga suave", all.getJSONObject(0).getString("title")); assertEquals("#30A46C", all.getJSONObject(0).getString("color"))
        assertEquals("2026-11-02T18:00", all.getJSONObject(0).getString("start"))
        val created = ok("calendar_event_create", JSONObject().put("title", "Clase").put("date", "2026-12-01").put("time", "08:00").put("repeat", "daily")
            .put("repeat_until", "2026-12-05").put("reminders", JSONArray(listOf(5, 30))).put("alarm", true)).getJSONObject("event")
        assertTrue(created.getBoolean("alarm")); assertEquals("2026-12-05", created.getString("repeat_until"))
        assertEquals(5, ok("calendar_events", JSONObject().put("from", "2026-12-01").put("to", "2026-12-31").put("query", "clase")).getInt("total"))
        yes("reminder_snooze", JSONObject().put("id", 1).put("date", "2026-11-23"))
        assertEquals("2026-11-21T10:10", data.snoozes.single().at.toString())
        assertTrue(ok("calendar_reminders_next", JSONObject().put("count", 20)).getJSONArray("reminders").getJSONObject(0).getBoolean("snoozed"))
        // A repeating event: deleting one day only asks too.
        val size = store.list().size
        yes("calendar_event_delete", JSONObject().put("id", 1).put("scope", "this").put("date", "2026-11-09"))
        assertEquals(size, store.list().size); assertTrue(LocalDate.of(2026, 11, 9) in store.list().first { it.id == 1L }.skip)
        assertEquals("BAD_ARGUMENT", code("calendar_event_delete", JSONObject().put("id", 1)))                          // never the whole series by default
    }

    @Test fun repeatingEventsNeedScope() {
        val before = store.list()
        // Without «scope» a repeating event is never changed or moved (no «all» by default).
        assertEquals("BAD_ARGUMENT", code("calendar_event_update", JSONObject().put("id", 1).put("title", "Otro")))
        assertEquals("BAD_ARGUMENT", code("calendar_event_move", JSONObject().put("id", 1).put("date", "2026-11-10")))
        assertEquals("BAD_ARGUMENT", code("calendar_event_move", JSONObject().put("id", 1).put("date", "2026-11-10").put("scope", "this")))   // no «from_date»
        assertEquals("BAD_ARGUMENT", code("calendar_event_move", JSONObject().put("id", 1).put("date", "2026-11-10").put("scope", "every").put("from_date", "2026-11-09")))
        assertEquals("NOT_FOUND", code("calendar_event_move", JSONObject().put("id", 1).put("date", "2026-11-10").put("scope", "this").put("from_date", "2026-11-10")))
        assertEquals(before, store.list())
        // This: only the yoga of 9 Nov goes to Tuesday 10; the series skips the 9th.
        val one = yes("calendar_event_move", JSONObject().put("id", 1).put("date", "2026-11-10").put("scope", "this").put("from_date", "2026-11-09")).getJSONArray("events")
        assertEquals("2026-11-10T18:00", one.getJSONObject(1).getString("start")); assertEquals("none", one.getJSONObject(1).getString("repeat"))
        assertEquals(setOf(LocalDate.of(2026, 11, 9)), store.list().first { it.id == 1L }.skip)
        // All, by two days: the skipped day and «hasta» move with the times, so the same time stays skipped.
        store.save(store.list().first { it.id == 1L }.copy(until = LocalDate.of(2026, 12, 28)))
        val all = yes("calendar_event_move", JSONObject().put("id", 1).put("date", "2026-11-04").put("scope", "all")).getJSONObject("event")
        assertEquals("2026-11-04T18:00", all.getString("start")); assertEquals("2026-12-30", all.getString("repeat_until"))
        assertEquals(setOf(LocalDate.of(2026, 11, 11)), store.list().first { it.id == 1L }.skip)
        // Following, from 25 Nov, to Thursday 26: the old series ends on the 24th, the new one keeps its skipped days shifted.
        val following = yes("calendar_event_move", JSONObject().put("id", 1).put("date", "2026-11-26").put("scope", "following").put("from_date", "2026-11-25")).getJSONArray("events")
        assertEquals("2026-11-24", following.getJSONObject(0).getString("repeat_until"))
        assertEquals("2026-11-26T18:00", following.getJSONObject(1).getString("start")); assertEquals("2026-12-31", following.getJSONObject(1).getString("repeat_until"))
        // Single events need no scope; nothing was ever deleted or asked.
        val single = ok("calendar_event_create", JSONObject().put("title", "Dentista").put("date", "2026-11-24").put("time", "15:30")).getJSONObject("event").getLong("id")
        assertEquals("Muela", yes("calendar_event_update", JSONObject().put("id", single).put("notes", "Muela")).getJSONObject("event").getString("notes"))
        assertEquals("2026-11-25T15:30", yes("calendar_event_move", JSONObject().put("id", single).put("date", "2026-11-25")).getJSONObject("event").getString("start"))
        assertEquals("BAD_ARGUMENT", code("calendar_event_update", JSONObject().put("id", 2).put("notes", "Pastel")))  // a «Día importante» repeats too
        assertTrue(data.asks.isEmpty())
    }

    @Test fun wrongAndPausedTokensAreRefused() = runBlocking {
        val body = """{"jsonrpc":"2.0","id":1,"method":"tools/list"}"""
        assertEquals(401, handler.handle("POST", "/mcp", mapOf("Authorization" to "Bearer wrong_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"), emptyMap(), body).status)
        assertEquals(401, handler.handle("POST", "/mcp", mapOf("Authorization" to "Bearer cld_wrong"), emptyMap(), body).status)
        assertEquals(401, handler.handle("POST", "/mcp", emptyMap(), emptyMap(), body).status)
        assertEquals(200, handler.handle("POST", "/mcp", emptyMap(), mapOf("token" to reader.secret), body).status)
        assertEquals(404, handler.handle("POST", "/other", emptyMap(), emptyMap(), body).status)
        assertTrue(Token.secret().startsWith("cld_"))
    }

    /** Arka runs the tools through the signed IPC door (`familia` › hub): only Arka, only signed, only while the person lets it, no public link. */
    @Test fun arkaRunsToolsOverIpc() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        com.zirakusa.calendario.mcp.McpMode.load(app)
        val list = JSONObject(com.zirakusa.calendario.mcp.McpMode.local("""{"jsonrpc":"2.0","id":1,"method":"tools/list"}""")!!)
        assertTrue(list.getJSONObject("result").getJSONArray("tools").length() > 0)
        val hub = com.zirakusa.familia.hub.HubIpc
        hub.load(app)
        val key = ByteArray(32) { 7 }
        var n = 0
        fun ask(method: String, arka: Boolean = true, signed: Boolean = true): android.os.Bundle {
            val request = """{"jsonrpc":"2.0","id":2,"method":"tools/list"}"""; val at = System.currentTimeMillis()
            val session = com.zirakusa.familia.hub.HubSession
            val nonce = session.encode(ByteArray(16) { (n + it).toByte() }.also { n++ })
            return hub.answer(method, android.os.Bundle().apply {
                putString("request", request); putString("key", session.encode(key))
                if (signed) { putString("nonce", nonce); putLong("at", at); putString("mac", session.encode(session.hmac(key, session.request(nonce, at, request)))) }
            }, arka, "com.zirakusa.gatewayhub", run = { com.zirakusa.calendario.mcp.McpMode.local(it) })
        }
        hub.enable(false)
        assertEquals("NOT_SAME_DEVELOPER", ask("tool", arka = false).getString("error"))
        assertEquals("IPC_OFF", ask("tool").getString("error"))
        assertEquals("NEEDS_PERSON", ask("connect").getString("error")); assertFalse(hub.enabled)               // Arka can't switch it on
        hub.enable(true)
        assertEquals("NO_SESSION", ask("tool").getString("error"))
        assertTrue(ask("handshake").getBoolean("ok"))
        assertTrue(ask("tool", signed = false).getString("error") != null)                                        // never unsigned
        assertEquals(2, JSONObject(ask("tool").getString("response")!!).getInt("id"))
        assertEquals("IPC_ONLY", ask("link").getString("error"))
        hub.enable(false)
    }
}

package com.zirakusa.calendario

import com.zirakusa.calendario.data.Event
import com.zirakusa.calendario.data.EventStore
import com.zirakusa.calendario.data.MapValues
import com.zirakusa.calendario.data.Occurrence
import com.zirakusa.calendario.data.Veil
import com.zirakusa.calendario.mcp.Access
import com.zirakusa.calendario.mcp.CalendarData
import com.zirakusa.calendario.mcp.CalendarTools
import com.zirakusa.calendario.mcp.Confirm
import com.zirakusa.calendario.mcp.ToolFailure
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.LocalDateTime

/** Codes, passwords and accounts written in events never reach Arka or Inicio, nor can they be guessed; links never go in alone. */
@RunWith(RobolectricTestRunner::class)
class VeilTest {
    private val day = LocalDateTime.of(2026, 11, 23, 18, 0)
    private val store = EventStore(MapValues())
    private val data = object : CalendarData {
        val asked = ArrayList<Confirm>()
        override fun events() = store.list()
        override fun add(event: Event) = store.save(event)
        override fun holidays() = false
        override fun today(): LocalDate = LocalDate.of(2026, 11, 21)
        override fun now(): LocalDateTime = LocalDateTime.of(2026, 11, 21, 10, 0)
        override fun ask(confirm: Confirm) = asked.add(confirm)
    }
    private fun call(name: String, vararg args: Pair<String, Any>) = CalendarTools.call(name, JSONObject().apply { args.forEach { (k, v) -> put(k, v) } }, Access.WRITE, data)
    private fun list(vararg more: Pair<String, Any>) = call("calendar_events", "from" to "2026-11-01", "to" to "2026-11-30", *more)
    private fun event(title: String, location: String = "", notes: String = "") = Event(title = title, start = day, location = location, notes = notes)

    @Test fun codesNeverLeave() {
        listOf(event("PIN banco", notes = "4821"), event("Reunión", "Sala 2", "Zoom\nCódigo de acceso: 829104"), event("Pagar", notes = "Tarjeta 4539 1488 0343 6467"),
            event("Contraseñas", "perrito", "gmail: gatito88\nlorito"), event("Cita", notes = "clave: conejo")).forEach(store::save)
        store.save(Event.important(LocalDate.of(1990, 11, 25), "PIN 7731"))
        val out = listOf(list(), call("calendar_day", "date" to "2026-11-23"), call("calendar_important_days"), call("calendar_reminders_next", "count" to 20), call("calendar_ics_export"))
        val inicio = SummaryLines.today(store.list().map { Occurrence(it, it.start, it.end, it.firstDay) }, day.toLocalDate(), null, "", "") { _, _ -> "" }.joinToString()
        listOf("4821", "829104", "4539", "6467", "perrito", "gatito", "lorito", "conejo", "7731").forEach { s ->
            out.forEach { assertFalse("$s en $it", it.toString().contains(s)) }; assertFalse(inicio, s in inicio)
        }
        out.forEach { assertTrue(it.toString(), it.getBoolean("hidden")) }
    }

    @Test fun everydayEventsStayWhole() {
        listOf(event("Dentista", "Av. Amazonas 1234", "Llamar al 099 123 4567"), event("Vuelo", "Quito", "Sale 24/11/2026 a las 15:30"), event("Clavel", "Jardín", "roja"))
            .forEach { assertEquals(it, Veil.of(it).event) }
        store.save(event("Dentista", "Centro")); assertFalse(list().has("hidden"))
    }

    @Test fun hiddenTextCantBeGuessed() {
        store.save(event("PIN banco", notes = "4821"))
        (listOf("4", "48", "482", "4821") + ('0'..'9').map { it.toString() }).forEach { assertEquals(it, 0, list("query" to it).getInt("total")) }
        assertEquals(1, list("query" to "pin banco").getInt("total"))
        assertEquals(call("calendar_event_update", "id" to 1, "notes" to "4821").toString(), call("calendar_event_update", "id" to 1, "notes" to "0000").toString())
        // The AI writes back what it read: the dots would bury the real text.
        assertEquals("HIDDEN_TEXT", assertThrows(ToolFailure::class.java) { call("calendar_event_update", "id" to 1, "notes" to "•••• y más") }.code)
        assertEquals("4821", store.list().single().notes)
    }

    /** A new event is made at once, but never with something to tap later that the person didn't read. */
    @Test fun linksAskAndPlainEventsDont() {
        listOf("Mira https://x.co/a", "banco-seguro.com/entrar", "www.banco", "escribe a ana@correo.com", "HTTPS://X", "ba\u200Bnco.\u200Bcom", "tel:099", "192.168.0.1", "ｂanco．com",
            "geo:0,0", "intent://x", "банк.рф").forEach { bad ->
            listOf("title", "location", "notes").forEach { key ->
                val args = arrayOf("title" to "Cita", "date" to "2026-11-24", key to bad)
                assertTrue("$key $bad", call("calendar_event_create", *args).getBoolean("needs_confirmation"))
            }
        }
        assertTrue(store.list().isEmpty()); assertEquals(36, data.asked.size)
        listOf("Llevar informe.pdf", "A las 5.30 p. m.", "Av. Amazonas N24-03", "Pagar 45.20", "Sr. Pérez, piso 3", "Yoga: nivel 2").forEach {
            assertTrue(call("calendar_event_create", "title" to it, "date" to "2026-11-24").getJSONObject("event").getBoolean("by_arka"))
        }
        assertTrue(store.list().all { it.byArka }); assertFalse(Event.parse(event("x").copy(id = 1).json())!!.byArka)
    }

    @Test fun whatShowsNothingIsShown() = assertEquals("a\uFFFDb\n\tc\uFFFD", Veil.plain("a\u202Eb\n\tc\u200B"))
}

package com.zirakusa.calendario.mcp

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import com.zirakusa.calendario.Reminders
import com.zirakusa.calendario.BuildConfig
import com.zirakusa.calendario.data.Event
import com.zirakusa.calendario.data.EventStore
import com.zirakusa.calendario.data.Settings
import com.zirakusa.calendario.data.SharedValues
import com.zirakusa.calendario.AiDeletes
import com.zirakusa.calendario.SystemCalendar
import com.zirakusa.calendario.data.Calendar
import com.zirakusa.calendario.data.Calendars
import com.zirakusa.calendario.data.Occurrence
import com.zirakusa.calendario.data.PendingDelete
import com.zirakusa.calendario.data.PhoneEvents
import com.zirakusa.calendario.data.Remind
import com.zirakusa.calendario.data.Scope
import com.zirakusa.calendario.data.TimeView
import com.zirakusa.calendario.data.Writes
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.WeekFields

/**
 * This app's tools for Arka (Gateway Hub), answered on the phone over Android IPC only (FAMILIA.md §3): no server, port,
 * relay or stored token. [HubLinkProvider] (module `familia` › hub) checks it is Arka, the switch and the signature.
 */
object McpMode {
    /** Called on the main thread after a tool changed the events, so the screen reloads them. */
    var onChanged: () -> Unit = {}

    private var prefs: android.content.SharedPreferences? = null
    /** The handler's key, made fresh in memory each start: it never leaves the app (Arka is checked by `familia` › hub). */
    private val token = Token(Token.secret())

    fun load(context: Context) {
        if (prefs != null) return
        val app = context.applicationContext
        val p = app.getSharedPreferences("mcp", Context.MODE_PRIVATE)
        prefs = p
        // The old Modo MCP kept a hub token, the relay key and the device id here: gone with it.
        p.edit { listOf("arka", "relay", "device", "redirect", "tokens", "enabled").forEach(::remove) }
        data = LiveData(app)
    }

    private var data: CalendarData? = null

    /** One JSON-RPC request from Arka (through [HubLinkProvider]). Null before [load]. */
    fun local(body: String): String? {
        val d = data ?: return null
        return kotlinx.coroutines.runBlocking {
            McpHandler({ listOf(token) }, d, BuildConfig.VERSION_NAME).handle("POST", "/mcp", mapOf("Authorization" to "Bearer ${token.secret}"), emptyMap(), body).body
        }
    }

}

/**
 * The real events for the tools: the same preferences as the screens, plus the phone's calendars when the person allowed
 * them; every change reschedules reminders and is shown. Deleting only asks the person (see AiDeletes).
 */
class LiveData(private val context: Context) : CalendarData {
    private val values = SharedValues(context)
    private val store = EventStore(values)
    private val phone = SystemCalendar(context)
    private val main = Handler(Looper.getMainLooper())
    private val settings get() = Settings(values)
    override fun events() = store.list()
    override fun save(event: Event) = (if (event.isSystem) phone.save(event) ?: throw ToolFailure("NOT_ALLOWED", "Android did not let Calendario change that calendar.")
        else store.save(event)).also { changed() }
    override fun delete(id: Long) = (if (PhoneEvents.isSystemId(id)) phone.delete(id) else store.delete(id)).also { if (it) changed() }
    override fun holidays() = settings.holidays
    override fun view() = TimeView(ZoneId.systemDefault(), settings.homeZone?.let { ZoneId.of(it) } ?: ZoneId.systemDefault())
    override fun between(from: LocalDate, to: LocalDate): List<Occurrence> {
        val hidden = settings.hidden; val v = view()
        return (Calendar.between(events().filter { Calendars.of(it) !in hidden }, from, to, v) + phone.between(from, to, v).filter { Calendars.of(it.event) !in hidden })
            .sortedWith(compareBy<Occurrence>({ it.day }, { !it.event.allDay }, { it.start }, { it.event.id }))
    }
    override fun find(id: Long) = Writes.find(id, store, phone)
    override fun firstDay(): DayOfWeek = settings.firstDay.day ?: WeekFields.of(context.resources.configuration.locales[0]).firstDayOfWeek
    override fun calendars(): List<CalendarInfo> {
        val hidden = settings.hidden
        return listOf(CalendarInfo(Calendars.LOCAL, "Calendario", Calendars.LOCAL !in hidden, true),
            CalendarInfo(Calendars.IMPORTANT, "Días importantes", Calendars.IMPORTANT !in hidden, true),
            CalendarInfo(Calendars.HOLIDAYS, "Ecuador holidays", settings.holidays && Calendars.HOLIDAYS !in hidden, false)) +
            phone.calendars().map { CalendarInfo(Calendars.system(it.id), it.name, Calendars.system(it.id) !in hidden, it.writable, it.account, it.color) }
    }
    override fun askDelete(e: Event, day: LocalDate?, scope: Scope): PendingDelete = AiDeletes.ask(context, e, day, scope)
    override fun snooze(e: Event, day: LocalDate): LocalDateTime { Reminders.snooze(context, e.id, day); return snoozes().last { it.eventId == e.id }.at }
    override fun snoozes() = Remind.parseSnoozes(settings.snoozes)
    private fun changed() { Reminders.sync(context); main.post { McpMode.onChanged() } }
}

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
import com.zirakusa.calendario.SystemCalendar
import com.zirakusa.calendario.data.Calendar
import com.zirakusa.calendario.data.Calendars
import com.zirakusa.calendario.data.Occurrence
import com.zirakusa.calendario.data.Remind
import com.zirakusa.calendario.data.TimeView
import com.zirakusa.calendario.data.Writes
import java.time.DayOfWeek
import java.time.LocalDate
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
        // 1.0.0 asked for deletions with «Borrar» in the notification, which another app could press: gone, and what waited with it.
        app.getSharedPreferences("calendario", Context.MODE_PRIVATE).edit { remove("pending_deletes") }
        app.getSystemService(android.app.NotificationManager::class.java)?.deleteNotificationChannel("ai_deletes")
    }

    private var data: CalendarData? = null
    /** One handler for every IPC call, so its 120-a-minute window holds across calls (a new one each time would reset it). */
    private val handler by lazy { McpHandler({ listOf(token) }, data!!, BuildConfig.VERSION_NAME) }

    /** One JSON-RPC request from Arka (through [HubLinkProvider]). Null before [load]. */
    fun local(body: String): String? {
        if (data == null) return null
        return kotlinx.coroutines.runBlocking {
            handler.handle("POST", "/mcp", mapOf("Authorization" to "Bearer ${token.secret}"), emptyMap(), body).body
        }
    }

}

/**
 * The real events for the tools: the same preferences as the screens, plus the phone's calendars when the person allowed
 * them; a new event reschedules reminders and is shown. Anything else only asks the person ([AskNotes]).
 */
class LiveData(private val context: Context) : CalendarData {
    private val values = SharedValues(context)
    private val store = EventStore(values)
    private val phone = SystemCalendar(context)
    private val main = Handler(Looper.getMainLooper())
    private val settings get() = Settings(values)
    override fun events() = store.list()
    override fun add(event: Event) = store.save(event.copy(id = 0, calendar = Event.LOCAL)).also { changed() }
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
    override fun ask(confirm: Confirm) = AskNotes.post(context, confirm)
    override fun snoozes() = Remind.parseSnoozes(settings.snoozes)

    private val made = ArrayDeque<Long>()
    /** At most [CREATE_MAX] new events every ten minutes. */
    override fun mayCreate(): Boolean = synchronized(made) {
        val at = android.os.SystemClock.elapsedRealtime()
        while (made.isNotEmpty() && at - made.first() >= PendingAsks.WINDOW_MS) made.removeFirst()
        if (made.size >= CREATE_MAX) false else made.add(at)
    }

    private fun changed() { Reminders.sync(context); main.post { McpMode.onChanged() } }

    companion object { const val CREATE_MAX = 40 }
}

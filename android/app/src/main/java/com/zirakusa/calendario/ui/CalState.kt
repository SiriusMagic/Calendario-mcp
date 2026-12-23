package com.zirakusa.calendario.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zirakusa.calendario.data.AltCalendar
import com.zirakusa.calendario.data.Calendar
import com.zirakusa.calendario.data.Calendars
import com.zirakusa.calendario.data.Change
import com.zirakusa.calendario.data.Event
import com.zirakusa.calendario.data.EventColors
import com.zirakusa.calendario.data.EventStore
import com.zirakusa.calendario.data.FirstDay
import com.zirakusa.calendario.data.Holiday
import com.zirakusa.calendario.data.Holidays
import com.zirakusa.calendario.data.KeyValues
import com.zirakusa.calendario.data.Kind
import com.zirakusa.calendario.data.NoPhone
import com.zirakusa.calendario.data.Occurrence
import com.zirakusa.calendario.data.PhoneCalendar
import com.zirakusa.calendario.data.PhoneEvents
import com.zirakusa.calendario.data.Recur
import com.zirakusa.calendario.data.Scope
import com.zirakusa.calendario.data.Series
import com.zirakusa.calendario.data.Settings
import com.zirakusa.calendario.data.TimeView
import com.zirakusa.calendario.data.View
import com.zirakusa.calendario.data.Writes
import com.zirakusa.calendario.ui.theme.Accent
import com.zirakusa.calendario.ui.theme.ThemeMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

/** Pages over the calendar. */
enum class Page { MAIN, EDITOR, SEARCH, IMPORTANT, SETTINGS, CALENDARS }

/** A question the editor asks before writing: which times of a repeating event a save reaches, or «¿Eliminar?». */
enum class Ask { SAVE, DELETE }

/** Which zone «Zona horaria» is choosing: the event's or «Zona horaria de casa». */
enum class ZoneTarget { EVENT, HOME }

/**
 * The only owner of what the screens show: the view, the day chosen, the events and the one being edited, and the
 * settings. [today] gives the date (fixed in tests); [regionFirstDay] is the phone's first day of the week; [onChanged]
 * plans the reminders again; [phone] the phone's calendars (none in tests unless given). The screens only read and call.
 */
class CalState(values: KeyValues, private val today: () -> LocalDate = LocalDate::now, private val regionFirstDay: DayOfWeek = DayOfWeek.MONDAY,
    private val onChanged: () -> Unit = {}, val phone: PhoneEvents = NoPhone, private val phoneZone: () -> ZoneId = ZoneId::systemDefault) {
    private val settings = Settings(values)
    private val store = EventStore(values)

    var page by mutableStateOf(Page.MAIN)
    var view by mutableStateOf(settings.view); private set
    /** The row of views (Año, Mes, Semana, Agenda) under the top buttons. */
    var showViews by mutableStateOf(false)
    var selected by mutableStateOf(today()); private set
    var now by mutableStateOf(today()); private set
    var h24 by mutableStateOf(false)
    var goingTo by mutableStateOf(false)

    var events by mutableStateOf(store.list()); private set
    var draft by mutableStateOf<Event?>(null); private set
    /** The event as saved when the editor opened (null for a new one) and the day of the series being edited. */
    var original by mutableStateOf<Event?>(null); private set
    var editingDay by mutableStateOf<LocalDate?>(null); private set
    var ask by mutableStateOf<Ask?>(null)
    var zonePicker by mutableStateOf<ZoneTarget?>(null)
    /** «Nuevo evento rápido» on a long-pressed day. */
    var quickDay by mutableStateOf<LocalDate?>(null)
    /** An .ics read but not saved yet: it waits for «Importar». */
    var pendingImport by mutableStateOf<PendingImport?>(null)
    /** What an AI asked, to read and decide. */
    val asks = AskDesk(this)
    /** Ajustes opens on «Conexión IPC con Gateway Hub» (from the notification Arka's request leaves). */
    var openHub by mutableStateOf(false)
    private var opened: Event? = null
    /** An event is being written and not saved: nothing from outside may close it (it would be lost). */
    val writing: Boolean get() = page == Page.EDITOR && draft != opened

    /** Writes what the person accepted, where each event lives; false when Android refused some of it. */
    internal fun apply(change: Change): Boolean {
        val saved = Writes.apply(change, store, phone)
        changed()
        return saved.size == change.save.size && change.delete.all { Writes.find(it, store, phone) == null }
    }
    var version by mutableIntStateOf(0); private set

    var firstDaySetting by mutableStateOf(settings.firstDay); private set
    var weekNumbers by mutableStateOf(settings.weekNumbers); private set
    var holidays by mutableStateOf(settings.holidays); private set
    var reminders by mutableStateOf(settings.reminders); private set
    var altCalendar by mutableStateOf(settings.altCalendar); private set
    var hijriAdjust by mutableIntStateOf(settings.hijriAdjust); private set
    var homeZone by mutableStateOf(settings.homeZone); private set
    var systemCalendars by mutableStateOf(settings.systemCalendars); private set
    var hidden by mutableStateOf(settings.hidden); private set
    var phoneCalendars by mutableStateOf(if (phone.available) phone.calendars() else emptyList()); private set
    var themeMode by mutableStateOf(settings.theme?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.BLACK); private set
    var accent by mutableStateOf(settings.accent?.let { runCatching { Accent.valueOf(it) }.getOrNull() } ?: Accent.ROJO); private set

    val firstDay: DayOfWeek get() = firstDaySetting.day ?: regionFirstDay
    val month: YearMonth get() = YearMonth.from(selected)
    val important get() = events.filter { it.kind == Kind.IMPORTANT }
    val timeView: TimeView get() = TimeView(phoneZone(), homeZone?.let { ZoneId.of(it) } ?: phoneZone())
    /** The phone's calendars Calendario may write in (for «Calendario» in the editor). */
    val writableCalendars: List<PhoneCalendar> get() = phoneCalendars.filter { it.writable }
    /** An event of a read-only calendar of the phone (birthdays, an account's holidays…): shown, not changed. */
    val readOnly: Boolean get() = draft?.let { d -> d.isSystem && phoneCalendars.firstOrNull { it.id == d.calendar }?.writable != true } ?: false

    fun refreshToday() { now = today() }
    fun reload() { events = store.list(); phoneCalendars = if (phone.available) phone.calendars() else emptyList(); version++ }

    // Moving around
    fun changeView(next: View) { view = next; settings.view = next; showViews = false }
    fun select(day: LocalDate) { selected = day }
    fun goToday() { now = today(); selected = now }
    fun shiftMonth(by: Long) { selected = selected.plusMonths(by).let { if (it.month == now.month && it.year == now.year) now else it.withDayOfMonth(1) } }
    fun shiftWeek(by: Long) { selected = selected.plusWeeks(by) }
    fun shiftYear(by: Long) { selected = selected.plusYears(by) }
    fun openMonth(m: YearMonth) { selected = if (m == YearMonth.from(now)) now else m.atDay(1); changeView(View.MONTH) }

    // What is on: Calendario's events and the phone's, without the hidden calendars, in the zone shown.
    private val cache = HashMap<Pair<LocalDate, LocalDate>, List<Occurrence>>()
    private var cacheKey = -1
    fun between(from: LocalDate, to: LocalDate): List<Occurrence> {
        val key = listOf(version, events, hidden, homeZone, systemCalendars).hashCode()
        if (key != cacheKey) { cache.clear(); cacheKey = key }
        return cache.getOrPut(from to to) {
            val tv = timeView
            val local = Calendar.between(events.filter { Calendars.of(it) !in hidden }, from, to, tv)
            val fromPhone = if (systemCalendars && phone.available) phone.between(from, to, tv).filter { Calendars.of(it.event) !in hidden } else emptyList()
            (local + fromPhone).sortedWith(compareBy<Occurrence>({ it.day }, { !it.event.allDay }, { it.start }, { it.event.id }))
        }
    }
    fun on(day: LocalDate): List<Occurrence> = between(day, day).filter { it.covers(day) }
    fun holidaysBetween(from: LocalDate, to: LocalDate): List<Pair<LocalDate, Holiday>> =
        Holidays.between(holidays && Calendars.HOLIDAYS !in hidden, from, to)
    fun holidayOn(day: LocalDate) = holidaysBetween(day, day).firstOrNull()?.second

    // Colours: the event's own, else its calendar's (chosen in «Calendarios a mostrar», else its default).
    fun calendarColor(key: String): Int {
        @Suppress("UNUSED_VARIABLE") val repaint = version
        return settings.color(key) ?: when {
            key == Calendars.IMPORTANT -> EventColors.IMPORTANT
            key == Calendars.HOLIDAYS -> EventColors.HOLIDAYS
            key.startsWith("sys:") -> phoneCalendars.firstOrNull { Calendars.system(it.id) == key }?.color ?: EventColors.LOCAL
            else -> EventColors.LOCAL
        }
    }
    /** The colour chosen in Calendario for a calendar, or null for its own. */
    fun chosenCalendarColor(key: String): Int? { @Suppress("UNUSED_VARIABLE") val repaint = version; return settings.color(key) }
    fun colorOf(e: Event): Int = e.color ?: calendarColor(Calendars.of(e))
    fun changeCalendarColor(key: String, color: Int?) { settings.setColor(key, color); version++ }
    fun toggleCalendar(key: String) { hidden = if (key in hidden) hidden - key else hidden + key; settings.hidden = hidden }

    // «Nuevo» / editing
    fun newEvent(kind: Kind = Kind.EVENT, day: LocalDate = selected) {
        original = null; editingDay = null
        draft = if (kind == Kind.IMPORTANT) Event.important(day) else {
            val hour = if (day == now) (LocalDateTime.now().hour + 1).coerceAtMost(23) else 9
            Event(start = day.atTime(hour, 0), end = day.atTime(hour, 0).plusHours(1))
        }
        opened = draft; page = Page.EDITOR
    }
    /** Opens [event] (its first time) in the editor. */
    fun edit(event: Event) { original = event; editingDay = event.firstDay; draft = event; opened = event; page = Page.EDITOR }
    /** Opens the time [o] of its event: a repeating one asks, on saving, which times change. */
    fun edit(o: Occurrence) {
        val e = (if (o.event.isSystem) phone.event(o.event.id) else store.get(o.event.id)) ?: o.event
        original = e; editingDay = o.origin; draft = Series.at(e, o.origin); opened = draft; page = Page.EDITOR
    }
    fun change(f: (Event) -> Event) { draft = draft?.let(f) }
    /** «Evento» ↔ «Días importantes», keeping the title and the day. */
    fun changeKind(kind: Kind) = change { e ->
        if (e.kind == kind) e else if (kind == Kind.IMPORTANT) Event.important(e.firstDay, e.title).copy(id = e.id, location = e.location, notes = e.notes)
        else e.copy(kind = Kind.EVENT, recur = Recur.NONE, until = null, count = null)
    }
    /** The editor was opened from «Días importantes», so closing it goes back there. */
    var returnToImportant = false
    fun closeEditor() { draft = null; original = null; editingDay = null; ask = null; zonePicker = null
        page = if (returnToImportant) Page.IMPORTANT else Page.MAIN; returnToImportant = false; asks.resume() }

    /** «Guardar». A repeating event being edited first asks which times change ([scope] then answers). */
    fun saveDraft(scope: Scope? = null): Event? {
        val d = draft ?: return null
        if (readOnly) return null
        val o = original
        if (o != null && o.repeats && !o.complexRule && scope == null) { ask = Ask.SAVE; return null }
        val fixed = (if (d.endsBeforeStart) d.copy(end = if (d.allDay) d.start else d.start.plusHours(1)) else d).let {
            it.copy(title = it.title.trim(), reminders = Event.cleanReminders(it.reminders), count = if (it.repeats) it.count else null,
                until = if (it.repeats) it.until else null)
        }
        val change = if (o == null) Change(save = listOf(fixed))
            else Series.edit(o, editingDay ?: o.firstDay, fixed, if (o.complexRule) Scope.ALL else scope ?: Scope.ALL)
        val saved = Writes.apply(change, store, phone).lastOrNull()
        if (d.kind != Kind.IMPORTANT) selected = fixed.firstDay
        closeEditor(); changed()
        return saved
    }

    /** «Eliminar»: a single event asks «¿Eliminar?», a repeating one which times. */
    fun requestDelete() { if (!readOnly) ask = Ask.DELETE }
    fun delete(scope: Scope = Scope.ALL) {
        val o = original ?: return
        Writes.apply(Series.delete(o, editingDay ?: o.firstDay, if (o.complexRule && scope == Scope.FOLLOWING) Scope.ALL else scope), store, phone)
        closeEditor(); changed()
    }
    fun deleteExpired(): Int = store.deleteExpired(now).also { changed() }

    /** «Nuevo evento rápido»: title, colour and calendar on [quickDay]; «Más opciones» opens the full editor with them. */
    fun quickSave(title: String, color: Int?, calendar: Long, more: Boolean) {
        val day = quickDay ?: return
        quickDay = null; selected = day
        newEvent(Kind.EVENT, day)
        change { it.copy(title = title.trim().take(Event.TITLE_MAX), color = color, calendar = calendar) }
        if (!more) saveDraft()
    }

    private fun changed() { events = store.list(); version++; onChanged() }

    // «Ajustes»
    fun changeFirstDay(v: FirstDay) { firstDaySetting = v; settings.firstDay = v }
    fun changeWeekNumbers(on: Boolean) { weekNumbers = on; settings.weekNumbers = on }
    fun changeHolidays(on: Boolean) { holidays = on; settings.holidays = on }
    fun changeReminders(on: Boolean) { reminders = on; settings.reminders = on; onChanged() }
    fun changeAltCalendar(v: AltCalendar) { altCalendar = v; settings.altCalendar = v }
    fun changeHijriAdjust(v: Int) { hijriAdjust = v.coerceIn(-2, 2); settings.hijriAdjust = hijriAdjust }
    fun changeHomeZone(id: String?) { homeZone = id; settings.homeZone = id }
    fun changeSystemCalendars(on: Boolean) { systemCalendars = on; settings.systemCalendars = on; reload() }
    fun changeTheme(mode: ThemeMode) { themeMode = mode; settings.theme = mode.name }
    fun changeAccent(next: Accent) { accent = next; settings.accent = next.name }

    /** «Importar»: saves what an .ics brought, as new events of Calendario. Returns how many. */
    /** «Importar» in the question: only now are the events saved. */
    fun confirmImport(): Int { val p = pendingImport ?: return 0; pendingImport = null; return import(p.events) }
    fun import(list: List<Event>): Int { list.forEach { store.save(it.copy(id = 0, calendar = Event.LOCAL)) }; changed(); return list.size }
    /** «Exportar»: Calendario's own events. */
    fun ownEvents(): List<Event> = store.list()
}

/** The events of an .ics file waiting for the person's «Importar»; [simplified] repetitions became single events. */
data class PendingImport(val events: List<Event>, val simplified: Int, val file: String)

package com.zirakusa.calendario.data

import androidx.core.content.edit
import java.time.DayOfWeek

/** Where the settings live: the phone's preferences in the app, a map in the tests. */
interface KeyValues {
    fun get(key: String): String?
    fun put(key: String, value: String?)
}

class MapValues(private val map: MutableMap<String, String> = mutableMapOf()) : KeyValues {
    override fun get(key: String) = map[key]
    override fun put(key: String, value: String?) { if (value == null) map.remove(key) else map[key] = value }
}

/** «Primer día de la semana»: the region's, or a fixed one. */
enum class FirstDay(val day: DayOfWeek?) { REGION(null), MONDAY(DayOfWeek.MONDAY), SUNDAY(DayOfWeek.SUNDAY), SATURDAY(DayOfWeek.SATURDAY) }

/** The four ways to look at the calendar. */
enum class View { YEAR, MONTH, WEEK, AGENDA }

/** «Otros calendarios»: the subtitle under each day number. */
enum class AltCalendar { NONE, CHINESE, ISLAMIC }

/** The calendars Calendario shows: its own events, «Días importantes», the holidays and each calendar of the phone. */
object Calendars {
    const val LOCAL = "local"
    const val IMPORTANT = "important"
    const val HOLIDAYS = "holidays"
    fun system(id: Long) = "sys:$id"
    /** Which calendar an event belongs to. */
    fun of(e: Event) = when { e.isSystem -> system(e.calendar); e.kind == Kind.IMPORTANT -> IMPORTANT; else -> LOCAL }
}

/** The colours to pick from (events and calendars): Calendario's own, none taken from another app. */
object EventColors {
    val colors = listOf(0xFFE5484D, 0xFFF76B15, 0xFFFFC53D, 0xFF8BC34A, 0xFF30A46C, 0xFF12A594, 0xFF0EA5E9, 0xFF3E63DD,
        0xFF8E4EC6, 0xFFD6409F, 0xFF8D6E63, 0xFF8B8D98).map { it.toInt() }
    /** The default colour of each calendar: own events red, «Días importantes» violet, holidays amber, the phone's their own. */
    const val LOCAL = 0xFFE5484D.toInt()
    const val IMPORTANT = 0xFFC77DFF.toInt()
    const val HOLIDAYS = 0xFFF2B36B.toInt()
}

/** Every setting of Calendario, typed. Unknown or broken values fall back to the defaults. */
class Settings(private val kv: KeyValues) {
    private fun flag(key: String, default: Boolean) = kv.get(key)?.let { it == "1" } ?: default
    private fun setFlag(key: String, on: Boolean) = kv.put(key, if (on) "1" else "0")

    var firstDay: FirstDay get() = kv.get("first_day")?.let { runCatching { FirstDay.valueOf(it) }.getOrNull() } ?: FirstDay.REGION
        set(v) = kv.put("first_day", v.name)
    var weekNumbers: Boolean get() = flag("week_numbers", false); set(v) = setFlag("week_numbers", v)
    /** «Fiestas nacionales»: Ecuador's holidays on the calendar. */
    var holidays: Boolean get() = flag("holidays", true); set(v) = setFlag("holidays", v)
    var reminders: Boolean get() = flag("reminders", true); set(v) = setFlag("reminders", v)
    var view: View get() = kv.get("view")?.let { runCatching { View.valueOf(it) }.getOrNull() } ?: View.MONTH; set(v) = kv.put("view", v.name)
    /** The last reminder already shown (local time, ISO), so none is shown twice. */
    var reminded: String? get() = kv.get("reminded"); set(v) = kv.put("reminded", v)
    var theme: String? get() = kv.get("theme"); set(v) = kv.put("theme", v)
    var altCalendar: AltCalendar get() = kv.get("alt_calendar")?.let { runCatching { AltCalendar.valueOf(it) }.getOrNull() } ?: AltCalendar.NONE
        set(v) = kv.put("alt_calendar", v.name)
    /** «Ajuste del Ramadán»: −2 to +2 days on the Islamic date. */
    var hijriAdjust: Int get() = kv.get("hijri_adjust")?.toIntOrNull()?.coerceIn(-2, 2) ?: 0; set(v) = kv.put("hijri_adjust", v.coerceIn(-2, 2).toString())
    /** «Zona horaria de casa»: show every time in this zone (null = the phone's). */
    var homeZone: String? get() = kv.get("home_zone")?.takeIf { id -> runCatching { java.time.ZoneId.of(id) }.isSuccess }; set(v) = kv.put("home_zone", v)
    /** «Calendarios del teléfono»: the person asked to see Android's calendars (still needs the permission). */
    var systemCalendars: Boolean get() = flag("system_calendars", false); set(v) = setFlag("system_calendars", v)
    /** Calendars hidden in «Calendarios a mostrar» (keys of [Calendars]). */
    var hidden: Set<String> get() = kv.get("hidden")?.split('\n')?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
        set(v) = kv.put("hidden", v.sorted().joinToString("\n"))
    /** A colour chosen for a calendar (keys of [Calendars]); null = its own. */
    fun color(key: String): Int? = kv.get("color_$key")?.toIntOrNull()
    fun setColor(key: String, color: Int?) = kv.put("color_$key", color?.toString())
    /** «Posponer»: the snoozed reminders waiting (JSON, see Remind). */
    var snoozes: String? get() = kv.get("snoozes"); set(v) = kv.put("snoozes", v)
    /** Deletions the AI asked for, waiting for the person to confirm on the phone (JSON, see Deletions). */
    var pendingDeletes: String? get() = kv.get("pending_deletes"); set(v) = kv.put("pending_deletes", v)
    var accent: String? get() = kv.get("accent"); set(v) = kv.put("accent", v)
}

/** The phone's preferences file «calendario» (kept out of backups). The reminder receiver and the MCP tools read the same. */
class SharedValues(context: android.content.Context) : KeyValues {
    private val prefs = context.applicationContext.getSharedPreferences("calendario", android.content.Context.MODE_PRIVATE)
    override fun get(key: String): String? = prefs.getString(key, null)
    override fun put(key: String, value: String?) {
        prefs.edit(commit = true) { if (value == null) remove(key) else putString(key, value) }
    }
}

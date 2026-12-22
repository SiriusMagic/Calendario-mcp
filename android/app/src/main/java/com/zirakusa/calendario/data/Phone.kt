package com.zirakusa.calendario.data

import java.time.LocalDate

/** A calendar of the phone (Android's calendar provider): its account, colour, whether Calendario may write in it. */
data class PhoneCalendar(val id: Long, val name: String, val account: String, val color: Int, val writable: Boolean, val birthdays: Boolean)

/**
 * The phone's calendars, read and written with the person's permission (READ/WRITE_CALENDAR). Without it, or turned off
 * in Ajustes, everything is empty and Calendario keeps working with its own store.
 */
interface PhoneEvents {
    /** The permission is granted and the person turned «Calendarios del teléfono» on. */
    val available: Boolean
    fun calendars(): List<PhoneCalendar>
    /** The times of the phone's events between two days (repetitions already expanded by Android), in [view]. */
    fun between(from: LocalDate, to: LocalDate, view: TimeView): List<Occurrence>
    /** One event of the phone by its id in Calendario ([SYSTEM_IDS] + its id there). */
    fun event(id: Long): Event?
    /** Adds (id 0, in [Event.calendar]) or replaces one; null if Android refused. */
    fun save(event: Event): Event?
    fun delete(id: Long): Boolean

    companion object {
        /** Ids of the phone's events in Calendario start here, so they never meet Calendario's own. */
        const val SYSTEM_IDS = 1_000_000_000_000L
        fun isSystemId(id: Long) = id >= SYSTEM_IDS
    }
}

/** No phone calendars: tests, and the app without the permission. */
object NoPhone : PhoneEvents {
    override val available = false
    override fun calendars() = emptyList<PhoneCalendar>()
    override fun between(from: LocalDate, to: LocalDate, view: TimeView) = emptyList<Occurrence>()
    override fun event(id: Long): Event? = null
    override fun save(event: Event): Event? = null
    override fun delete(id: Long) = false
}

/** Writes a [Change] where each event lives: Calendario's store or the phone's calendars. Returns what was saved. */
object Writes {
    fun apply(change: Change, store: EventStore, phone: PhoneEvents): List<Event> {
        change.delete.forEach { id -> if (PhoneEvents.isSystemId(id)) phone.delete(id) else store.delete(id) }
        return change.save.mapNotNull { e -> if (e.isSystem) phone.save(e) else store.save(e) }
    }

    /** The event with that id, wherever it lives. */
    fun find(id: Long, store: EventStore, phone: PhoneEvents): Event? = if (PhoneEvents.isSystemId(id)) phone.event(id) else store.get(id)
}

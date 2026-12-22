package com.zirakusa.calendario.data

import java.time.Duration
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Which times of a repeating event a change reaches: «Solo este», «Este y los siguientes» or «Todos». */
enum class Scope(val key: String) {
    THIS("this"), FOLLOWING("following"), ALL("all");
    companion object { fun from(key: String?) = entries.firstOrNull { it.key == key } }
}

/** What to write after a change: events to save (id 0 = new) and ids to delete. */
data class Change(val save: List<Event> = emptyList(), val delete: List<Long> = emptyList())

/** Editing or deleting one, the following or all the times of a series. Pure. */
object Series {
    /** The event as its time of [day] (series day, in its zone) looks: what the editor opens. */
    fun at(e: Event, day: LocalDate): Event {
        val shift = ChronoUnit.DAYS.between(e.firstDay, day)
        return e.copy(start = e.start.plusDays(shift), end = e.end.plusDays(shift))
    }

    fun delete(e: Event, day: LocalDate, scope: Scope): Change = when {
        !e.repeats || scope == Scope.ALL -> Change(delete = listOf(e.id))
        scope == Scope.THIS -> Change(save = listOf(e.copy(skip = e.skip + day)))
        !day.isAfter(e.firstDay) -> Change(delete = listOf(e.id))
        else -> Change(save = listOf(cut(e, day)))
    }

    /**
     * [edited] is the time of [day] after the editor ([at] then changes). «Todos» keeps the series' first day and moves
     * every time as that one moved; «Solo este» takes it out of the series as a single event; «Este y los siguientes»
     * ends the series the day before and starts a new one there. Moving times by some days moves their skipped days and
     * their «hasta» by as many days, so the same times stay skipped and the series keeps its length.
     */
    fun edit(original: Event, day: LocalDate, edited: Event, scope: Scope): Change {
        if (!original.repeats) return Change(save = listOf(edited.copy(id = original.id)))
        return when (scope) {
            Scope.ALL -> {
                val moved = ChronoUnit.DAYS.between(day, edited.firstDay)
                val start = original.firstDay.plusDays(moved).atTime(edited.start.toLocalTime())
                Change(save = listOf(edited.copy(id = original.id, start = start, end = start.plus(Duration.between(edited.start, edited.end)),
                    skip = original.skip.map { it.plusDays(moved) }.toSet(), until = shiftUntil(original, edited, moved))))
            }
            Scope.THIS -> Change(save = listOf(original.copy(skip = original.skip + day),
                edited.copy(id = 0, recur = Recur.NONE, until = null, count = null, skip = emptySet())))
            Scope.FOLLOWING -> if (!day.isAfter(original.firstDay)) edit(original, day, edited, Scope.ALL) else {
                val left = original.count?.let { it - Recurrence.startsBefore(original, day) }
                val count = if (edited.count == original.count) left?.coerceAtLeast(1) else edited.count
                val moved = ChronoUnit.DAYS.between(day, edited.firstDay)
                Change(save = listOf(cut(original, day), edited.copy(id = 0, count = count, until = shiftUntil(original, edited, moved),
                    skip = original.skip.filter { !it.isBefore(day) }.map { it.plusDays(moved) }.toSet())))
            }
        }
    }

    /** «Hasta» moves with the times unless the edit set another one. */
    private fun shiftUntil(original: Event, edited: Event, moved: Long) = if (edited.until == original.until) original.until?.plusDays(moved) else edited.until

    /** The series up to the day before [day]. */
    private fun cut(e: Event, day: LocalDate) = e.copy(until = day.minusDays(1), count = null, skip = e.skip.filter { it.isBefore(day) }.toSet())
}

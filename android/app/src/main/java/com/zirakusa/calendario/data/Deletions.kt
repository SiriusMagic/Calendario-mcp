package com.zirakusa.calendario.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime

/** A deletion the AI asked for: nothing is deleted until the person says yes on the phone. */
data class PendingDelete(val key: Int, val eventId: Long, val title: String, val day: LocalDate?, val scope: Scope, val asked: LocalDateTime) {
    fun json(): JSONObject = JSONObject().put("key", key).put("event", eventId).put("title", title).put("scope", scope.key)
        .put("asked", asked.toString()).apply { day?.let { put("day", it.toString()) } }
}

/** The deletions waiting for a yes. They expire after a day; asking again for the same thing replaces the old ask. Pure. */
object Deletions {
    const val MAX = 20
    const val HOURS = 24L

    fun parse(text: String?, now: LocalDateTime): List<PendingDelete> = runCatching {
        val a = JSONArray(text ?: "[]")
        (0 until a.length()).mapNotNull { i ->
            val o = a.getJSONObject(i)
            runCatching {
                PendingDelete(o.getInt("key"), o.getLong("event"), o.optString("title"), o.optString("day").takeIf { it.isNotEmpty() }?.let(LocalDate::parse),
                    Scope.from(o.optString("scope")) ?: Scope.ALL, LocalDateTime.parse(o.getString("asked")))
            }.getOrNull()
        }
    }.getOrDefault(emptyList()).filter { it.asked.plusHours(HOURS).isAfter(now) }

    fun write(list: List<PendingDelete>): String = JSONArray(list.map { it.json() }).toString()

    /** Adds the ask (a fresh key) and returns the list and the ask. */
    fun ask(list: List<PendingDelete>, e: Event, day: LocalDate?, scope: Scope, now: LocalDateTime): Pair<List<PendingDelete>, PendingDelete> {
        val key = (list.maxOfOrNull { it.key } ?: 0) + 1
        val ask = PendingDelete(key, e.id, e.title, day, scope, now.withNano(0))
        return (list.filterNot { it.eventId == e.id && it.day == day } + ask).takeLast(MAX) to ask
    }
}

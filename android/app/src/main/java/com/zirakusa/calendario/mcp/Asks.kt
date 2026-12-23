package com.zirakusa.calendario.mcp

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom

/**
 * Something an AI asked that changes what the person already has (([CalendarTools.ASKING], and a new event with a link)). It never changes once made, and
 * nothing happens until the person reads it in Calendario and taps «Confirmar» there ([Plan]).
 */
data class Confirm(val id: String, val tool: String, val args: JSONObject, val at: Long) {
    fun same(o: Confirm) = json().toString() == o.json().toString()
    fun json(): JSONObject = JSONObject().put("id", id).put("tool", tool).put("args", args).put("at", at)

    companion object {
        fun id(): String = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        fun from(o: JSONObject) = Confirm(o.getString("id"), o.getString("tool"), o.getJSONObject("args"), o.getLong("at"))
    }
}

/**
 * The questions waiting for the person, in the app's private folder, so no other app can add one. Few at a time
 * ([PENDING]) and few in a while ([RECENT] every [WINDOW_MS]), so an AI can't flood the phone with notices. Each one is
 * used once and expires after [TTL_MS].
 */
class PendingAsks(private val file: File, private val now: () -> Long = System::currentTimeMillis) {
    /** False: too many. */
    fun add(confirm: Confirm): Boolean = synchronized(LOCK) {
        val all = alive(); val recent = times()
        if (all.size >= PENDING || recent.size >= RECENT) return false
        save(all + confirm, recent + now()); true
    }

    fun get(id: String): Confirm? = synchronized(LOCK) { alive().firstOrNull { it.id == id } }

    /** The question [id], removed so it can never run twice; null when unknown or expired. */
    fun take(id: String): Confirm? = synchronized(LOCK) {
        val all = alive()
        val found = all.firstOrNull { it.id == id } ?: return null
        save(all - found, times())
        found
    }

    private fun alive(): List<Confirm> = runCatching {
        val a = JSONObject(file.readText()).getJSONArray("asks")
        (0 until a.length()).map { Confirm.from(a.getJSONObject(it)) }
    }.getOrDefault(emptyList()).filter { now() - it.at in 0..TTL_MS }

    /** When the last ones were asked, answered or not. */
    private fun times(): List<Long> = runCatching {
        val a = JSONObject(file.readText()).getJSONArray("times")
        (0 until a.length()).map(a::getLong)
    }.getOrDefault(emptyList()).filter { now() - it in 0 until WINDOW_MS }

    private fun save(list: List<Confirm>, times: List<Long>) {
        file.parentFile?.mkdirs()
        file.writeText(JSONObject().put("asks", JSONArray(list.map { it.json() })).put("times", JSONArray(times)).toString())
    }

    companion object {
        const val TTL_MS = 15 * 60_000L
        const val PENDING = 3
        const val RECENT = 5
        const val WINDOW_MS = 10 * 60_000L
        /** One lock for every instance: [AskNotes.pending] makes a new one each time, on the same file. */
        private val LOCK = Any()
    }
}

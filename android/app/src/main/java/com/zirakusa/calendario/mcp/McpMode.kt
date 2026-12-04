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

/** The real events for the tools: the same preferences as the screens; every change reschedules reminders and is shown. */
class LiveData(private val context: Context) : CalendarData {
    private val values = SharedValues(context)
    private val store = EventStore(values)
    private val main = Handler(Looper.getMainLooper())
    override fun events() = store.list()
    override fun save(event: Event) = store.save(event).also { changed() }
    override fun delete(id: Long) = store.delete(id).also { if (it) changed() }
    override fun holidays() = Settings(values).holidays
    private fun changed() { Reminders.sync(context); main.post { McpMode.onChanged() } }
}

package com.zirakusa.calendario.mcp

import android.content.Context
import com.zirakusa.familia.hub.HubIpcProvider
import com.zirakusa.reloj.mcp.McpMode as ClockMcpMode

/**
 * Arka's door for both modules: calendar_ and clock_. Routes by trying each handler in turn; each accepts only its own
 * token, so the right one answers and the other returns null.
 */
class HubLinkProvider : HubIpcProvider() {
    override fun run(context: Context, request: String): String? {
        McpMode.load(context)
        ClockMcpMode.load(context)
        return McpMode.local(request) ?: ClockMcpMode.local(request)
    }
}

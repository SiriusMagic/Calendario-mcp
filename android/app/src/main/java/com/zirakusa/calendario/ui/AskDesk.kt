package com.zirakusa.calendario.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zirakusa.calendario.R
import com.zirakusa.calendario.mcp.CalendarData
import com.zirakusa.calendario.mcp.CalendarTools
import com.zirakusa.calendario.mcp.Confirm
import com.zirakusa.calendario.mcp.PendingAsks
import com.zirakusa.calendario.mcp.Plan
import com.zirakusa.calendario.mcp.ToolFailure

/** A question on the screen: what the AI asked and what it would do, both as they were read when it opened. */
class Asked(val confirm: Confirm, val plan: Plan)

/** The AI's questions in the app: open one, and do exactly what was on the screen, once, or nothing. */
class AskDesk(private val state: CalState) {
    /** Where the questions wait, the calendar they are about and «Posponer» (the activity gives them). */
    var pending: PendingAsks? = null
    var data: CalendarData? = null
    var snooze: (Plan) -> Unit = {}
    var shown by mutableStateOf<Asked?>(null); private set
    /** What to tell the person (a text of the app), until it is shown. */
    var notice by mutableStateOf<Int?>(null)
    /** A question got its answer: its notification goes. */
    var onDecided: (String) -> Unit = {}
    private var waiting: String? = null

    /** Opens the question [id]; one that isn't there never closes the one being read, nor the event being written. */
    fun review(id: String) {
        val asks = pending ?: return
        if (shown != null) return
        val c = asks.get(id)
        if (c != null && state.page == Page.EDITOR) { waiting = id; notice = R.string.ask_editing; return }
        val plan = c?.let(::now)
        if (plan == null) { asks.take(id); onDecided(id); notice = R.string.ask_gone; return }
        shown = Asked(c, plan)
    }

    /** The editor closed: the question that came meanwhile. */
    internal fun resume() { waiting?.let { waiting = null; review(it) } }

    private fun now(c: Confirm): Plan? = try { data?.let { CalendarTools.plan(c.tool, c.args, it) } } catch (_: ToolFailure) { null }

    /** Not now: it stays in its notification. */
    fun close() { shown = null }

    /** The person's answer to [shown]; true when it was done. */
    fun decide(yes: Boolean): Boolean {
        val seen = shown ?: return false
        shown = null; onDecided(seen.confirm.id)
        val c = pending?.take(seen.confirm.id)
        if (!yes) return false
        if (c == null || !c.same(seen.confirm)) { notice = R.string.ask_gone; return false }
        // An event open in the editor would be written over the change when saved.
        if (state.page == Page.EDITOR || now(c) != seen.plan) { notice = R.string.ask_changed; return false }
        val done = if (c.tool == "reminder_snooze") { snooze(seen.plan); true } else state.apply(seen.plan.change)
        notice = if (done) R.string.ask_done else R.string.ask_failed
        return done
    }
}

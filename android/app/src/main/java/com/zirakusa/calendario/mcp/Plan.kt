package com.zirakusa.calendario.mcp

import com.zirakusa.calendario.data.Change
import com.zirakusa.calendario.data.Event
import com.zirakusa.calendario.data.Scope
import java.time.LocalDate

/**
 * What a question of an AI would do to the calendar as it is now, read whole when the person opens it: the event as its
 * time of [day] looks ([before], null for a new one) and how it would be ([after], null when it is deleted), which times
 * change ([scope], null when it doesn't repeat) and what is written ([change]). Two of them are equal only if nothing
 * changed in between, so what runs is what was on the screen. [account]: the phone's calendar it is in, which syncs.
 */
data class Plan(val tool: String, val before: Event?, val after: Event?, val scope: Scope?, val day: LocalDate, val change: Change, val account: String? = null)

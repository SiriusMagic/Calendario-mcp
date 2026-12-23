package com.zirakusa.calendario.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.zirakusa.calendario.R
import com.zirakusa.calendario.data.Event
import com.zirakusa.calendario.data.Kind
import com.zirakusa.calendario.data.Scope
import com.zirakusa.calendario.data.Veil
import com.zirakusa.calendario.mcp.AskNotes
import com.zirakusa.calendario.mcp.Plan
import com.zirakusa.calendario.ui.CalState
import com.zirakusa.calendario.ui.theme.CalColors
import com.zirakusa.familia.ui.GuardTouches

/** What the AI asked, whole: the event as it is and as it would be, every line of it. Only a tap here does it. */
@Composable fun AskDialog(state: CalState, toast: (String) -> Unit) {
    state.asks.notice?.let { id -> val text = stringResource(id); LaunchedEffect(id) { toast(text); state.asks.notice = null } }
    val asked = state.asks.shown ?: return
    Dialog(state.asks::close) {
        GuardTouches()
        Column(Modifier.clip(RoundedCornerShape(28.dp)).background(CalColors.Card).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(AskNotes.title(asked.confirm)), fontSize = 20.sp, color = CalColors.Text)
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(4.dp)) { parts(asked.plan, state) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton({ state.asks.decide(false) }, Modifier.weight(1f)) { Text(stringResource(R.string.ask_no), color = CalColors.Text) }
                TextButton({ state.asks.decide(true) }, Modifier.weight(1f).clip(CircleShape).background(if (asked.plan.after == null) CalColors.Danger else CalColors.Accent)) {
                    Text(stringResource(R.string.confirm), color = CalColors.OnAccent)
                }
            }
        }
    }
}

private fun LazyListScope.parts(p: Plan, state: CalState) {
    p.scope?.let { s -> item {
        val which = stringResource(when (s) { Scope.THIS -> R.string.scope_this; Scope.FOLLOWING -> R.string.scope_following; Scope.ALL -> R.string.scope_all })
        Text(stringResource(if (p.after == null) R.string.ask_scope_delete else R.string.ask_scope, which), color = CalColors.Text, fontSize = 16.sp)
    } }
    p.account?.let { item { Hint(stringResource(R.string.ask_account, Veil.plain(it))) } }
    when {
        p.before == null -> { label(R.string.ask_new); whole(p.after!!, state) }
        p.after == null -> { label(R.string.ask_event); whole(p.before, state); item { Hint(stringResource(R.string.ask_forever)) } }
        p.tool == "reminder_snooze" -> { label(R.string.ask_event); whole(p.before, state) }
        else -> { label(R.string.ask_now); whole(p.before, state); label(R.string.ask_then); whole(p.after, state) }
    }
}

private fun LazyListScope.label(text: Int) = item { Text(stringResource(text), Modifier.padding(top = 8.dp), color = CalColors.AccentText, fontSize = 13.sp) }

/** Everything an event has: title, when, repetition, reminders, place, colour and notes, line by line. */
private fun LazyListScope.whole(e: Event, state: CalState) {
    item { Text(Veil.plain(e.title).ifBlank { stringResource(R.string.no_title) }, color = CalColors.Text, fontSize = 18.sp) }
    item {
        val l = locale(); val am = stringResource(R.string.am); val pm = stringResource(R.string.pm)
        val at = { t: java.time.LocalDateTime -> dayFull(t.toLocalDate(), l) + if (e.allDay) "" else ", " + timeTextPlain(t, state.h24, am, pm) }
        Line(when {
            e.allDay && e.extraDays == 0L -> at(e.start) + " · " + stringResource(R.string.all_day)
            e.allDay -> at(e.start) + " – " + at(e.end) + " · " + stringResource(R.string.all_day)
            e.end.toLocalDate() == e.firstDay -> at(e.start) + " – " + timeTextPlain(e.end, state.h24, am, pm)
            else -> at(e.start) + " – " + at(e.end)
        })
        e.zone?.let { Line(zoneText(it)) }
    }
    if (e.kind == Kind.IMPORTANT) item { Line(stringResource(R.string.important_day)) }
    if (e.repeats || e.complexRule) item {
        Line(if (e.complexRule) e.rule.orEmpty() else stringResource(recurNames.getValue(e.recur)) + if (!e.repeats || e.until == null && e.count == null) "" else " · " + repeatEndText(e, locale()))
    }
    item {
        val texts = e.reminders.map { reminderText(it, e.allDay) }.ifEmpty { listOf(stringResource(R.string.reminder_none)) }
        Line(stringResource(R.string.reminders) + ": " + texts.joinToString(", ") + if (e.alarm) " · " + stringResource(R.string.style_alarm) else "")
    }
    if (e.location.isNotBlank()) item { Line(stringResource(R.string.location) + ": " + Veil.plain(e.location)) }
    e.color?.let { c -> item {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Line(stringResource(R.string.color)); Box(Modifier.size(18.dp).clip(CircleShape).background(Color(c)))
        }
    } }
    if (e.notes.isNotEmpty()) items(e.notes.split('\n')) { Line(Veil.plain(it)) }
}

@Composable private fun Line(text: String) = Text(text, color = CalColors.Text, fontSize = 16.sp)
@Composable private fun Hint(text: String) = Text(text, Modifier.padding(top = 8.dp), color = CalColors.Muted, fontSize = 14.sp)

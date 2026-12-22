package com.zirakusa.calendario.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.FormatColorReset
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.calendario.R
import com.zirakusa.calendario.data.Event
import com.zirakusa.calendario.data.EventColors
import com.zirakusa.calendario.data.Recur
import com.zirakusa.calendario.ui.CalState
import com.zirakusa.calendario.ui.theme.CalColors

/** What the editor asks of the phone: whether notifications (and full-screen alarms) are allowed, and the settings to fix it. */
class EditorActions(val notificationsOn: () -> Boolean = { true }, val openNotifications: () -> Unit = {},
    val fullScreenOn: () -> Boolean = { true }, val openFullScreen: () -> Unit = {})

/** «Repetición» (nunca, diaria… anual) and, when it repeats, «Fin de repetición»: nunca, hasta una fecha o tras unas veces. */
@Composable fun RepeatRows(state: CalState, e: Event, open: String?, toggle: (String) -> Unit, close: () -> Unit) {
    val l = locale()
    if (e.complexRule) { Item(stringResource(R.string.repeat), e.rule ?: "", onClick = null); return }
    Item(stringResource(R.string.repeat), stringResource(recurNames.getValue(e.recur)), expand = true) { toggle("repeat") }
    if (open == "repeat") Recur.entries.forEach { r -> ChoiceRow(stringResource(recurNames.getValue(r)), e.recur == r) { state.change { it.copy(recur = r) }; close() } }
    if (!e.repeats) return
    Divider()
    Item(stringResource(R.string.repeat_end), repeatEndText(e, l), expand = true) { toggle("repeat_end") }
    if (open != "repeat_end") return
    ChoiceRow(stringResource(R.string.end_never), e.until == null && e.count == null) { state.change { it.copy(until = null, count = null) } }
    ChoiceRow(stringResource(R.string.end_until), e.until != null) { state.change { it.copy(until = it.until ?: it.firstDay.plusMonths(1), count = null) } }
    e.until?.let { u -> DateWheels(u) { d -> state.change { it.copy(until = maxOf(d, it.firstDay)) } } }
    ChoiceRow(stringResource(R.string.end_count), e.count != null) { state.change { it.copy(count = it.count ?: 10, until = null) } }
    e.count?.let { n ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            RoundButton(Icons.Outlined.Remove, stringResource(R.string.fewer), enabled = n > 1) { state.change { it.copy(count = (n - 1).coerceAtLeast(1)) } }
            Text(pluralStringResource(R.plurals.end_count_value, n, n), Modifier.weight(1f), fontSize = 18.sp)
            RoundButton(Icons.Outlined.Add, stringResource(R.string.more_times), enabled = n < Event.MAX_COUNT) { state.change { it.copy(count = (n + 1).coerceAtMost(Event.MAX_COUNT)) } }
        }
    }
}

/** «Recordatorios»: each one with ✕, «Añadir recordatorio» (up to five) and «Estilo de recordatorio»: notificación o alarma. */
@Composable fun ReminderRows(state: CalState, e: Event, open: String?, toggle: (String) -> Unit, actions: EditorActions) {
    Text(stringResource(R.string.reminders), Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp), fontSize = 18.sp)
    if (e.reminders.isEmpty()) Text(stringResource(R.string.reminder_none), Modifier.padding(horizontal = 20.dp, vertical = 6.dp), color = CalColors.Muted, fontSize = 16.sp)
    e.reminders.forEach { m ->
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(reminderText(m, e.allDay), Modifier.weight(1f), fontSize = 17.sp)
            RoundButton(Icons.Outlined.Close, stringResource(R.string.remove_reminder), size = 40.dp) { state.change { it.copy(reminders = it.reminders - m) } }
        }
    }
    if (e.reminders.size < Event.MAX_REMINDERS) Item(stringResource(R.string.add_reminder), null, expand = true) { toggle("reminder") }
    else Text(stringResource(R.string.reminder_max), Modifier.padding(20.dp), color = CalColors.Muted, fontSize = 14.sp)
    if (open == "reminder") (if (e.allDay) Event.ALL_DAY_REMINDERS else Event.REMINDERS).filter { it !in e.reminders }.forEach { m ->
        ChoiceRow(reminderText(m, e.allDay), false) { state.change { it.copy(reminders = Event.cleanReminders(it.reminders + m)) }; toggle("reminder") }
    }
    if (e.reminders.isEmpty() || e.isSystem) return
    Divider()
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.reminder_style), fontSize = 18.sp)
        Segmented(listOf(stringResource(R.string.style_banner), stringResource(R.string.style_alarm)), if (e.alarm) 1 else 0, Modifier.fillMaxWidth()) { i ->
            state.change { it.copy(alarm = i == 1) }
        }
        if (e.alarm) Text(stringResource(R.string.alarm_hint), color = CalColors.Muted, fontSize = 14.sp)
    }
    if (!actions.notificationsOn()) Warning(stringResource(R.string.notifications_off), actions.openNotifications)
    else if (e.alarm && !actions.fullScreenOn()) Warning(stringResource(R.string.full_screen_off), actions.openFullScreen)
}

@Composable private fun Warning(text: String, fix: () -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically) {
    Text(text, Modifier.weight(1f), color = CalColors.Danger, fontSize = 14.sp)
    TextButton(fix) { Text(stringResource(R.string.allow), color = CalColors.AccentText) }
}

/** «Calendario» (this phone or one of the phone's, for a new event) and «Color» (its own or the calendar's). */
@Composable fun CalendarAndColorRows(state: CalState, e: Event, open: String?, toggle: (String) -> Unit) {
    val local = stringResource(R.string.calendar_local_name)
    val name = if (!e.isSystem) local else state.phoneCalendars.firstOrNull { it.id == e.calendar }?.let { "${it.name} · ${it.account}" } ?: ""
    val canPick = e.id == 0L && state.writableCalendars.isNotEmpty() && e.kind != com.zirakusa.calendario.data.Kind.IMPORTANT
    Item(stringResource(R.string.target_calendar), name, expand = canPick, onClick = if (canPick) ({ toggle("calendar") }) else null)
    if (open == "calendar" && canPick) {
        ChoiceRow(local, !e.isSystem) { state.change { it.copy(calendar = Event.LOCAL, alarm = it.alarm) }; toggle("calendar") }
        state.writableCalendars.forEach { c -> ChoiceRow(c.name, e.calendar == c.id, subtitle = c.account) { state.change { it.copy(calendar = c.id, alarm = false) }; toggle("calendar") } }
    }
    Divider()
    Text(stringResource(R.string.color), Modifier.padding(start = 20.dp, top = 14.dp), fontSize = 18.sp)
    ColorDots(e.color, state.calendarColor(com.zirakusa.calendario.data.Calendars.of(e))) { c -> state.change { it.copy(color = c) } }
}

/** The palette in a row: the first circle is «Color del calendario» (no colour of its own); the chosen one carries a check. */
@Composable fun ColorDots(chosen: Int?, calendarColor: Int, onPick: (Int?) -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Dot(Color(calendarColor), chosen == null, stringResource(R.string.color_restore), Icons.Outlined.FormatColorReset) { onPick(null) }
        EventColors.colors.forEachIndexed { i, c -> Dot(Color(c), chosen == c, stringResource(R.string.color_n, i + 1)) { onPick(c) } }
    }

@Composable private fun Dot(color: Color, on: Boolean, label: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) =
    Box(Modifier.size(36.dp).clip(CircleShape).background(color).border(if (on) 3.dp else 0.dp, CalColors.Text, CircleShape)
        .clickable(onClickLabel = label, onClick = onClick).semantics { contentDescription = label; selected = on }, contentAlignment = Alignment.Center) {
        when {
            on -> Icon(Icons.Outlined.Check, null, Modifier.size(20.dp), tint = Color.White)
            icon != null -> Icon(icon, null, Modifier.size(18.dp), tint = Color.White)
        }
    }

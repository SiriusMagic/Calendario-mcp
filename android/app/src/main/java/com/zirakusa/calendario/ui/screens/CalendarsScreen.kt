package com.zirakusa.calendario.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.zirakusa.calendario.R
import com.zirakusa.calendario.data.Calendars
import com.zirakusa.calendario.ui.CalState
import com.zirakusa.calendario.ui.Page
import com.zirakusa.calendario.ui.theme.CalColors

/**
 * «Calendarios a mostrar»: Calendario's own events, «Días importantes», the holidays and each calendar of the phone,
 * each with a check (shown or hidden) and its colour (tap to change it, only in Calendario).
 */
@Composable fun CalendarsScreen(state: CalState, onPhone: (Boolean) -> Unit) {
    var coloring by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().background(CalColors.Background).systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageTop(stringResource(R.string.calendars_shown)) { state.page = Page.MAIN }
        Caption(stringResource(R.string.app_name))
        Group {
            CalendarRow(state, Calendars.LOCAL, stringResource(R.string.calendar_local_name), null) { coloring = it }
            Divider()
            CalendarRow(state, Calendars.IMPORTANT, stringResource(R.string.important_days), null) { coloring = it }
            Divider()
            CalendarRow(state, Calendars.HOLIDAYS, stringResource(R.string.holidays_ecuador), null) { coloring = it }
        }
        Caption(stringResource(R.string.calendars_phone))
        Group {
            SwitchItem(stringResource(R.string.calendars_phone), stringResource(R.string.calendars_phone_hint), state.systemCalendars && state.phone.available, onChange = onPhone)
            state.phoneCalendars.forEach { c ->
                Divider()
                CalendarRow(state, Calendars.system(c.id), c.name, listOfNotNull(c.account.takeIf { it.isNotBlank() },
                    if (!c.writable) stringResource(R.string.calendar_read_only) else null).joinToString(" · ")) { coloring = it }
            }
        }
        Box(Modifier.padding(bottom = 24.dp))
    }
    coloring?.let { key ->
        Dialog({ coloring = null }) {
            Column(Modifier.clip(RoundedCornerShape(28.dp)).background(CalColors.Card).padding(vertical = 20.dp)) {
                Text(stringResource(R.string.change_color), Modifier.padding(horizontal = 24.dp), fontSize = 20.sp)
                val own = state.phoneCalendars.firstOrNull { Calendars.system(it.id) == key }?.color
                ColorDots(state.chosenCalendarColor(key), own ?: defaultOf(key)) { c -> state.changeCalendarColor(key, c); coloring = null }
            }
        }
    }
}

private fun defaultOf(key: String) = when (key) {
    Calendars.IMPORTANT -> com.zirakusa.calendario.data.EventColors.IMPORTANT
    Calendars.HOLIDAYS -> com.zirakusa.calendario.data.EventColors.HOLIDAYS
    else -> com.zirakusa.calendario.data.EventColors.LOCAL
}

@Composable private fun CalendarRow(state: CalState, key: String, name: String, subtitle: String?, onColor: (String) -> Unit) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.padding(start = 20.dp).size(28.dp).clip(CircleShape).background(Color(state.calendarColor(key))).clickable(
            onClickLabel = stringResource(R.string.change_color)) { onColor(key) })
        Box(Modifier.weight(1f)) { ChoiceRow(name, key !in state.hidden, square = true, subtitle = subtitle?.takeIf { it.isNotBlank() }) { state.toggleCalendar(key) } }
    }

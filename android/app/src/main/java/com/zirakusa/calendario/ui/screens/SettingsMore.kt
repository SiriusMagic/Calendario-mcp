package com.zirakusa.calendario.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.calendario.R
import com.zirakusa.calendario.data.AltCalendar
import com.zirakusa.calendario.ui.CalState
import com.zirakusa.calendario.ui.Page
import com.zirakusa.calendario.ui.ZoneTarget

/** What Ajustes asks of the phone: the calendar permission, and the files to export to or import from. */
class SettingsActions(val onPhone: (Boolean) -> Unit = {}, val exportIcs: () -> Unit = {}, val importIcs: () -> Unit = {})

/** «Bajo cada día»: nothing, the Chinese lunar date or the Islamic one (with its ±2 days adjustment). */
@Composable fun AltCalendarRows(state: CalState) {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.alt_calendar), fontSize = 18.sp)
        Segmented(listOf(R.string.alt_none, R.string.alt_chinese, R.string.alt_islamic).map { stringResource(it) }, state.altCalendar.ordinal,
            Modifier.fillMaxWidth()) { state.changeAltCalendar(AltCalendar.entries[it]) }
    }
    if (state.altCalendar == AltCalendar.ISLAMIC) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.hijri_adjust), Modifier.weight(1f), fontSize = 17.sp)
        RoundButton(Icons.Outlined.Remove, stringResource(R.string.fewer), size = 40.dp, enabled = state.hijriAdjust > -2) { state.changeHijriAdjust(state.hijriAdjust - 1) }
        Text(pluralStringResource(R.plurals.hijri_adjust_value, kotlin.math.abs(state.hijriAdjust), state.hijriAdjust), fontSize = 17.sp)
        RoundButton(Icons.Outlined.Add, stringResource(R.string.more_times), size = 40.dp, enabled = state.hijriAdjust < 2) { state.changeHijriAdjust(state.hijriAdjust + 1) }
    }
}

/** «Zona horaria de casa»: off (the phone's) or a zone every time is shown in. */
@Composable fun HomeZoneRows(state: CalState) {
    SwitchItem(stringResource(R.string.home_zone), stringResource(R.string.home_zone_hint), state.homeZone != null) { on ->
        if (on) state.zonePicker = ZoneTarget.HOME else state.changeHomeZone(null)
    }
    state.homeZone?.let { id -> Item(zoneText(id), null, onClick = { state.zonePicker = ZoneTarget.HOME }) }
}

/** «Calendarios a mostrar» and «Calendarios del teléfono» (asks for the permission, explained). */
@Composable fun CalendarsRows(state: CalState, onPhone: (Boolean) -> Unit) = Group {
    Item(stringResource(R.string.calendars_shown), null, onClick = { state.page = Page.CALENDARS })
    Divider()
    SwitchItem(stringResource(R.string.calendars_phone), stringResource(R.string.calendars_phone_hint), state.systemCalendars && state.phone.available, onChange = onPhone)
}

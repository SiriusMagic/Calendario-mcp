package com.zirakusa.calendario.ui.screens

import androidx.compose.foundation.background
import com.zirakusa.familia.hub.HubIpc
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.calendario.R
import com.zirakusa.calendario.data.FirstDay
import com.zirakusa.calendario.ui.CalState
import com.zirakusa.calendario.ui.Page
import com.zirakusa.calendario.ui.theme.CalColors
import androidx.compose.runtime.saveable.rememberSaveable
import com.zirakusa.familia.ui.FamiliaPage
import com.zirakusa.familia.ui.FamiliaPageScreen
import com.zirakusa.familia.ui.FamiliaSettingsRows
import com.zirakusa.familia.ui.FamiliaMcp

/**
 * «Ajustes»: the app's own options, then the family's settings from Stone (module `familia`): Temas y personalización,
 * Pantalla inmersiva, Idioma, Conexión IPC con Gateway Hub, Opiniones y sugerencias and Sobre Calendario.
 */
@Composable fun SettingsScreen(state: CalState, toast: (String) -> Unit, openArka: () -> Unit = {}, more: SettingsActions = SettingsActions()) {
    var page by rememberSaveable { mutableStateOf<FamiliaPage?>(null) }
    LaunchedEffect(state.openHub) { if (state.openHub) { page = FamiliaPage.HUB; state.openHub = false } }
    LaunchedEffect(Unit) { HubIpc.refresh() }
    page?.let { shown ->
        FamiliaPageScreen(shown, { page = it }) { AppLook(state.themeMode, state.accent, state::changeTheme, state::changeAccent) }
        return
    }
    if (state.zonePicker != null) return ZonePicker(state)
    var cleaning by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(CalColors.Background).systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageTop(stringResource(R.string.settings)) { state.page = Page.MAIN }
        Caption(stringResource(R.string.calendar))
        Group {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.first_day), fontSize = 18.sp)
                Segmented(listOf(R.string.first_region, R.string.first_monday, R.string.first_sunday, R.string.first_saturday).map { stringResource(it) },
                    state.firstDaySetting.ordinal, Modifier.fillMaxWidth()) { state.changeFirstDay(FirstDay.entries[it]) }
            }
            Divider()
            SwitchItem(stringResource(R.string.week_numbers), null, state.weekNumbers, onChange = state::changeWeekNumbers)
            Divider()
            AltCalendarRows(state)
            Divider()
            HomeZoneRows(state)
        }
        Caption(stringResource(R.string.calendars))
        CalendarsRows(state, more.onPhone)
        Caption(stringResource(R.string.region))
        Group { SwitchItem(stringResource(R.string.holidays), stringResource(if (state.holidays) R.string.ecuador else R.string.none), state.holidays,
            onChange = state::changeHolidays) }
        Caption(stringResource(R.string.notifications))
        Group { SwitchItem(stringResource(R.string.reminders), stringResource(R.string.reminders_hint), state.reminders, onChange = state::changeReminders) }
        Group { Item(stringResource(R.string.delete_expired), null, onClick = { cleaning = true }) }
        Caption(stringResource(R.string.backup))
        Group {
            Item(stringResource(R.string.export_ics), stringResource(R.string.export_ics_hint), onClick = more.exportIcs)
            Divider()
            Item(stringResource(R.string.import_ics), null, onClick = more.importIcs)
        }
        val status = stringResource(if (HubIpc.enabled) com.zirakusa.familia.R.string.familia_hub_status_on else R.string.mcp_status_off)
        FamiliaSettingsRows({ page = it }, FamiliaMcp(HubIpc.enabled, status, ipc = true) { page = FamiliaPage.HUB })
        Text("", Modifier.padding(bottom = 16.dp))
    }
    val deleted = stringResource(R.string.deleted_expired)
    if (cleaning) AlertDialog({ cleaning = false }, title = { Text(stringResource(R.string.delete_expired)) }, text = { Text(stringResource(R.string.delete_expired_text)) },
        confirmButton = { TextButton({ cleaning = false; toast(deleted.format(state.deleteExpired())) }) { Text(stringResource(R.string.delete), color = CalColors.Danger) } },
        dismissButton = { TextButton({ cleaning = false }) { Text(stringResource(R.string.cancel), color = CalColors.Text) } })
}

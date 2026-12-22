package com.zirakusa.calendario.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zirakusa.calendario.data.View
import androidx.compose.ui.res.stringResource
import com.zirakusa.calendario.R
import com.zirakusa.calendario.ui.screens.AgendaScreen
import com.zirakusa.calendario.ui.screens.AiDeleteDialog
import com.zirakusa.calendario.ui.screens.ImportDialog
import com.zirakusa.calendario.ui.screens.CalendarsScreen
import com.zirakusa.calendario.ui.screens.EditorActions
import com.zirakusa.calendario.ui.screens.QuickDialog
import com.zirakusa.calendario.ui.screens.SettingsActions
import com.zirakusa.calendario.ui.screens.BottomButtons
import com.zirakusa.calendario.ui.screens.EventEditor
import com.zirakusa.calendario.ui.screens.GoToDialog
import com.zirakusa.calendario.ui.screens.Header
import com.zirakusa.calendario.ui.screens.ImportantScreen
import com.zirakusa.calendario.ui.screens.MonthScreen
import com.zirakusa.calendario.ui.screens.SearchScreen
import com.zirakusa.calendario.ui.screens.SettingsScreen
import com.zirakusa.calendario.ui.screens.WeekScreen
import com.zirakusa.calendario.ui.screens.YearScreen
import com.zirakusa.calendario.ui.theme.CalColors

/** What the screens ask of the phone (the activity gives the real ones; tests leave the defaults). */
class AppActions(
    val saved: () -> Unit = {},
    val toast: (String) -> Unit = {},
    val copy: (String) -> Unit = {},
    val openArka: () -> Unit = {},
    val editor: EditorActions = EditorActions(),
    val settings: SettingsActions = SettingsActions(),
    /** The person's answer to a deletion the AI asked for. */
    val answerDelete: (Int, Boolean) -> Unit = { _, _ -> },
    /** After «Importar»: how many were saved and how many repetitions became single events. */
    val imported: (Int, Int) -> Unit = { _, _ -> },
)

/** The whole app: the chosen view under the header with «Hoy» and «+», or a page over it. */
@Composable fun CalendarApp(state: CalState, actions: AppActions = AppActions()) {
    when (state.page) {
        Page.EDITOR -> return EventEditor(state, actions.saved, actions.editor)
        Page.SEARCH -> return SearchScreen(state)
        Page.IMPORTANT -> return ImportantScreen(state)
        Page.SETTINGS -> return SettingsScreen(state, actions.toast, actions.openArka, actions.settings)
        Page.CALENDARS -> return CalendarsScreen(state, actions.settings.onPhone)
        Page.MAIN -> Unit
    }
    Box(Modifier.fillMaxSize().background(CalColors.Background)) {
        Column(Modifier.fillMaxSize()) {
            Header(state)
            Box(Modifier.weight(1f)) {
                when (state.view) {
                    View.YEAR -> YearScreen(state)
                    View.MONTH -> Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 96.dp)) { MonthScreen(state) }
                    View.WEEK -> WeekScreen(state)
                    View.AGENDA -> AgendaScreen(state)
                }
            }
        }
        BottomButtons(Modifier.align(Alignment.BottomCenter), if (state.view == View.YEAR) null else state::goToday) { state.newEvent() }
    }
    if (state.goingTo) GoToDialog(state)
    if (state.quickDay != null) QuickDialog(state)
    state.pendingImport?.let { p -> ImportDialog(p, state.h24, onCancel = { state.pendingImport = null }) { actions.imported(state.confirmImport(), p.simplified) } }
    state.pendingDeletes.firstOrNull()?.let { ask ->
        val scope = stringResource(when (ask.scope) {
            com.zirakusa.calendario.data.Scope.THIS -> R.string.scope_this; com.zirakusa.calendario.data.Scope.FOLLOWING -> R.string.scope_following
            com.zirakusa.calendario.data.Scope.ALL -> R.string.scope_all })
        AiDeleteDialog(ask, scope) { yes -> actions.answerDelete(ask.key, yes) }
    }
}

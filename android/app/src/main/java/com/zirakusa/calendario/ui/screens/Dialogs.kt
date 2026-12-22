package com.zirakusa.calendario.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import com.zirakusa.calendario.ui.PendingImport
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.calendario.R
import com.zirakusa.calendario.data.Calendars
import com.zirakusa.calendario.data.Event
import com.zirakusa.calendario.data.PendingDelete
import com.zirakusa.calendario.data.Scope
import com.zirakusa.calendario.ui.Ask
import com.zirakusa.calendario.ui.CalState
import com.zirakusa.calendario.ui.theme.CalColors


/** Before saving or deleting: a repeating event offers «Solo este», «Este y los siguientes» and «Todos»; a single one asks «¿Eliminar?». */
@Composable fun AskDialog(state: CalState, ask: Ask) {
    val repeats = state.original?.repeats == true
    val dismiss = { state.ask = null }
    if (ask == Ask.DELETE && !repeats) return AlertDialog(dismiss, title = { Text(stringResource(R.string.delete_confirm)) },
        confirmButton = { TextButton({ state.ask = null; state.delete(Scope.ALL) }) { Text(stringResource(R.string.delete), color = CalColors.Danger) } },
        dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.cancel), color = CalColors.Text) } })
    val scopes = if (state.original?.complexRule == true) listOf(Scope.THIS, Scope.ALL) else Scope.entries
    val labels = mapOf(Scope.THIS to R.string.scope_this_button, Scope.FOLLOWING to R.string.scope_following_button, Scope.ALL to R.string.scope_all_button)
    AlertDialog(dismiss, title = { Text(stringResource(if (ask == Ask.SAVE) R.string.scope_save_title else R.string.scope_delete_title)) },
        text = {
            Column {
                scopes.filter { ask == Ask.DELETE || state.original?.complexRule != true || it == Scope.ALL }.forEach { scope ->
                    TextButton({ state.ask = null; if (ask == Ask.SAVE) state.saveDraft(scope) else state.delete(scope) }, Modifier.fillMaxWidth()) {
                        Text(stringResource(labels.getValue(scope)), color = if (ask == Ask.DELETE) CalColors.Danger else CalColors.Text, fontSize = 17.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(dismiss) { Text(stringResource(R.string.cancel), color = CalColors.Text) } })
}

/** «Nuevo evento» on a long-pressed day: title, colour and calendar; «Guardar» or «Más opciones» (the full editor). */
// An overlay in the app's own window rather than a Dialog window, so the text field behaves the same in tests.
@Composable fun QuickDialog(state: CalState) = Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
    .clickable(interactionSource = null, indication = null) { state.quickDay = null }.imePadding(), contentAlignment = Alignment.Center) {
    BackHandler { state.quickDay = null }
    val day = state.quickDay ?: return@Box
    var title by remember { mutableStateOf("") }
    var color by remember { mutableStateOf<Int?>(null) }
    var calendar by remember { mutableLongStateOf(Event.LOCAL) }
    Column(Modifier.padding(24.dp).widthIn(max = 420.dp).clip(RoundedCornerShape(28.dp)).background(CalColors.Card)
        .clickable(interactionSource = null, indication = null) { }.padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.quick_title), Modifier.padding(horizontal = 24.dp), fontSize = 20.sp)
        Text(dayFull(day, locale()), Modifier.padding(horizontal = 24.dp), color = CalColors.Muted, fontSize = 15.sp)
        Box(Modifier.padding(horizontal = 8.dp)) { Field(title, stringResource(R.string.my_event), Event.TITLE_MAX) { title = it } }
        ColorDots(color, state.calendarColor(if (calendar == Event.LOCAL) Calendars.LOCAL else Calendars.system(calendar))) { color = it }
        if (state.writableCalendars.isNotEmpty()) {
            ChoiceRow(stringResource(R.string.calendar_local_name), calendar == Event.LOCAL) { calendar = Event.LOCAL }
            state.writableCalendars.forEach { c -> ChoiceRow(c.name, calendar == c.id, subtitle = c.account) { calendar = c.id } }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ state.quickSave(title, color, calendar, more = true) }, Modifier.weight(1f)) { Text(stringResource(R.string.more_options), color = CalColors.Text) }
            TextButton({ state.quickSave(title, color, calendar, more = false) }, Modifier.weight(1f).clip(CircleShape).background(CalColors.Accent)) {
                Text(stringResource(R.string.save), color = CalColors.OnAccent)
            }
        }
    }
}

/** The AI asked to delete: shown when Calendario opens (the same ask is also in a notification). */
@Composable fun AiDeleteDialog(ask: PendingDelete, scope: String, onAnswer: (Boolean) -> Unit) = AlertDialog({ },
    title = { Text(stringResource(R.string.ai_delete_title)) },
    text = { Text(stringResource(R.string.ai_delete_dialog, ask.title.ifBlank { stringResource(R.string.no_title) }, scope)) },
    confirmButton = { TextButton({ onAnswer(true) }) { Text(stringResource(R.string.delete), color = CalColors.Danger) } },
    dismissButton = { TextButton({ onAnswer(false) }) { Text(stringResource(R.string.ai_delete_no), color = CalColors.Text) } })

/** An .ics opened from Calendario or from another app: nothing is saved until «Importar». */
@Composable fun ImportDialog(p: PendingImport, h24: Boolean, onCancel: () -> Unit, onImport: () -> Unit) {
    val l = locale(); val am = stringResource(R.string.am); val pm = stringResource(R.string.pm)
    AlertDialog(onCancel,
        title = { Text(pluralStringResource(R.plurals.import_question, p.events.size, p.events.size, p.file)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                p.events.take(PREVIEW).forEach { e ->
                    Text(e.title.ifBlank { stringResource(R.string.no_title) }, fontSize = 16.sp)
                    Text(dayFull(e.firstDay, l) + if (e.allDay) "" else " " + timeTextPlain(e.start, h24, am, pm), color = CalColors.Muted, fontSize = 14.sp)
                }
                if (p.events.size > PREVIEW) Text(pluralStringResource(R.plurals.import_more, p.events.size - PREVIEW, p.events.size - PREVIEW), color = CalColors.Muted, fontSize = 14.sp)
                if (p.simplified > 0) Text(pluralStringResource(R.plurals.imported_simplified, p.simplified, p.simplified), color = CalColors.Muted, fontSize = 14.sp)
            }
        },
        confirmButton = { TextButton(onImport, enabled = p.events.isNotEmpty()) { Text(stringResource(R.string.import_yes), color = CalColors.AccentText) } },
        dismissButton = { TextButton(onCancel) { Text(stringResource(R.string.cancel), color = CalColors.Text) } })
}

private const val PREVIEW = 3

package com.zirakusa.calendario

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.zirakusa.calendario.data.AltCalendar
import com.zirakusa.calendario.data.Calendars
import com.zirakusa.calendario.data.Event
import com.zirakusa.calendario.data.EventColors
import com.zirakusa.calendario.data.EventStore
import com.zirakusa.calendario.data.Kind
import com.zirakusa.calendario.data.MapValues
import com.zirakusa.calendario.data.Occurrence
import com.zirakusa.calendario.data.PendingDelete
import com.zirakusa.calendario.data.PhoneCalendar
import com.zirakusa.calendario.data.PhoneEvents
import com.zirakusa.calendario.data.Recur
import com.zirakusa.calendario.data.Scope
import com.zirakusa.calendario.data.Settings
import com.zirakusa.calendario.data.TimeView
import com.zirakusa.calendario.ui.AppActions
import com.zirakusa.calendario.ui.CalState
import com.zirakusa.calendario.ui.CalendarApp
import com.zirakusa.calendario.ui.Page
import com.zirakusa.calendario.ui.screens.AlarmScreen
import com.zirakusa.calendario.ui.theme.CalTheme
import com.zirakusa.calendario.ui.theme.ThemeMode
import com.zirakusa.calendario.ui.theme.Accent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The screens of 1.0.0: editor rows, scope questions, quick event, calendars, lunar line, alarm, the AI's delete ask. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NewScreensTest {
    @get:Rule val compose = createComposeRule()
    private val values = MapValues()
    private val today = LocalDate.of(2026, 11, 21)
    private val guayaquil = ZoneId.of("America/Guayaquil")

    /** A phone with one writable calendar holding one event, and a read-only birthdays calendar. */
    private val phone = object : PhoneEvents {
        override val available = true
        override fun calendars() = listOf(PhoneCalendar(7, "Trabajo", "ana@correo", 0xFF3E63DD.toInt(), true, false),
            PhoneCalendar(8, "Cumpleaños", "ana@correo", 0xFF8E4EC6.toInt(), false, true))
        val meeting = Event(PhoneEvents.SYSTEM_IDS + 5, "Revisión trimestral", start = LocalDateTime.of(2026, 11, 24, 11, 0), calendar = 7)
        override fun between(from: LocalDate, to: LocalDate, view: TimeView) =
            if (!meeting.firstDay.isBefore(from) && !meeting.firstDay.isAfter(to)) listOf(Occurrence(meeting, meeting.start, meeting.end)) else emptyList()
        override fun event(id: Long) = meeting.takeIf { it.id == id }
        override fun save(event: Event) = event
        override fun delete(id: Long) = false
    }

    private fun state(withPhone: Boolean = false) = CalState(values, today = { today }, phone = if (withPhone) phone else com.zirakusa.calendario.data.NoPhone,
        phoneZone = { guayaquil })
    private fun shot(name: String) { compose.waitForIdle(); onView(isRoot()).captureRoboImage("build/screenshots/calendario-$name.png") }
    private fun show(state: CalState, actions: AppActions = AppActions()) = compose.setContent { CalTheme(state.themeMode, state.accent) { CalendarApp(state, actions) } }

    @Test fun editorRemindersRepeatEndZoneAndColour() {
        val state = state(); show(state)
        compose.onNodeWithContentDescription("Nuevo evento").performClick()
        compose.onNodeWithText("Mi evento").performTextInput("Clase de piano")
        compose.onNodeWithText("Añadir recordatorio").performScrollTo().performClick()
        compose.onNodeWithText("1 h antes").performScrollTo().performClick()
        compose.onNodeWithText("Alarma").performScrollTo().performClick()
        compose.onNodeWithText("Repetición").performScrollTo().performClick()
        compose.onNodeWithText("Cada semana").performScrollTo().performClick()
        compose.onNodeWithText("Fin de repetición").performScrollTo().performClick()
        compose.onNodeWithText("Tras unas veces").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Color 5").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals("tras el clic", EventColors.colors[4], state.draft?.color)
        shot("editor-new-rows")
        compose.onNodeWithText("Zona horaria").performScrollTo().performClick()
        compose.onNodeWithText("Buscar ciudad o región").performTextInput("madrid")
        shot("zone-picker")
        compose.onNodeWithText("Madrid", substring = true).performClick()
        compose.onNodeWithContentDescription("Guardar").performClick()
        val saved = EventStore(values).list().single()
        assertEquals("Clase de piano", saved.title); assertEquals(listOf(10, 60), saved.reminders); assertTrue(saved.alarm)
        assertEquals(Recur.WEEKLY, saved.recur); assertEquals(10, saved.count); assertEquals(EventColors.colors[4], saved.color)
        assertEquals("Europe/Madrid", saved.zone)
    }

    @Test fun repeatingEventAsksWhichTimes() {
        EventStore(values).save(Event(title = "Yoga", start = LocalDateTime.of(2026, 11, 2, 18, 0), end = LocalDateTime.of(2026, 11, 2, 19, 0), recur = Recur.WEEKLY))
        val state = state(); state.select(LocalDate.of(2026, 11, 16)); show(state)
        compose.onNodeWithText("Yoga").performClick()
        compose.onNodeWithText("Yoga").performTextReplacement("Yoga en el parque")
        compose.onNodeWithContentDescription("Guardar").performClick()
        compose.onNodeWithText("Este evento se repite. ¿Qué cambia?").assertExists()
        shot("scope-save")
        compose.onNodeWithText("Solo este evento").performClick()
        val events = EventStore(values).list()
        assertEquals(2, events.size); assertEquals(setOf(LocalDate.of(2026, 11, 16)), events.first { it.repeats }.skip)
        assertEquals("Yoga en el parque", events.first { !it.repeats }.title)
        // Delete the following times from 23 Nov.
        state.select(LocalDate.of(2026, 11, 23))
        compose.onNodeWithText("Yoga").performClick()
        compose.onNodeWithText("Eliminar evento").performScrollTo().performClick()
        shot("scope-delete")
        compose.onNodeWithText("Este y los siguientes").performClick()
        assertEquals(LocalDate.of(2026, 11, 22), EventStore(values).list().first { it.repeats }.until)
        // A single event asks «¿Eliminar este evento?».
        state.select(LocalDate.of(2026, 11, 16))
        compose.onNodeWithText("Yoga en el parque").performClick()
        compose.onNodeWithText("Eliminar evento").performScrollTo().performClick()
        compose.onNodeWithText("¿Eliminar este evento?").assertExists()
        compose.onNodeWithText("Eliminar").performClick()
        assertEquals(1, EventStore(values).list().size)
    }

    @Test fun quickEventOnLongPress() {
        val state = state(); show(state)
        compose.onNodeWithContentDescription("2026-11-25").performTouchInput { longClick() }
        assertEquals(LocalDate.of(2026, 11, 25), state.quickDay)
        compose.onNodeWithText("Nuevo evento").assertExists()
        compose.onNodeWithText("Mi evento").performTextInput("Llamar a mamá")
        compose.onNodeWithContentDescription("Color 3").performSemanticsAction(SemanticsActions.OnClick)
        shot("quick-event")
        compose.onNodeWithText("Guardar").performClick()
        val saved = EventStore(values).list().single()
        assertEquals("Llamar a mamá", saved.title); assertEquals(LocalDate.of(2026, 11, 25), saved.firstDay); assertEquals(EventColors.colors[2], saved.color)
    }

    @Test fun phoneCalendarsShownHiddenAndLunarLine() {
        Settings(values).systemCalendars = true
        val state = state(withPhone = true); state.changeAltCalendar(AltCalendar.CHINESE); state.select(LocalDate.of(2026, 11, 24)); show(state)
        compose.onNodeWithText("Revisión trimestral").assertExists()
        compose.onNodeWithText("Luna", substring = true).assertExists()
        shot("month-lunar-phone")
        state.page = Page.CALENDARS
        compose.onNodeWithText("Trabajo").assertExists(); compose.onNodeWithText("Cumpleaños").assertExists()
        compose.onNodeWithText("ana@correo · Solo lectura").assertExists()
        shot("calendars")
        compose.onNodeWithText("Trabajo").performClick()
        assertTrue(Calendars.system(7) in state.hidden)
        state.page = Page.MAIN
        compose.onNodeWithText("Revisión trimestral").assertDoesNotExist()
        // Islamic line instead.
        state.changeAltCalendar(AltCalendar.ISLAMIC)
        compose.onNodeWithText("de ŷumada", substring = true, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("1448", substring = true).assertExists()
    }

    @Test fun aiDeleteAskAndSettings() {
        val state = state()
        var answer: Pair<Int, Boolean>? = null
        state.pendingDeletes = listOf(PendingDelete(3, 1, "Dentista", null, Scope.ALL, LocalDateTime.of(2026, 11, 21, 9, 0)))
        show(state, AppActions(answerDelete = { k, yes -> answer = k to yes; state.pendingDeletes = emptyList() }))
        compose.onNodeWithText("Arka pidió borrar «Dentista» (todos). ¿Lo borras?").assertExists()
        shot("ai-delete")
        compose.onNodeWithText("No borrar").performClick()
        assertEquals(3 to false, answer)
        state.page = Page.SETTINGS
        compose.onNodeWithText("Lunar chino").performScrollTo().performClick()
        assertEquals(AltCalendar.CHINESE, state.altCalendar)
        compose.onNodeWithText("Exportar eventos (.ics)").performScrollTo().assertExists()
        compose.onNodeWithText("Calendarios del teléfono").performScrollTo().assertExists()
        shot("settings-new")
        compose.onNodeWithText("Zona horaria de casa").performScrollTo().performClick()
        compose.onNodeWithText("Buscar ciudad o región").performTextInput("tokio")
        compose.onNodeWithText("Tokyo", substring = true).assertDoesNotExist()
        state.changeHomeZone("Asia/Tokyo")
        assertEquals("Asia/Tokyo", Settings(values).homeZone)
        assertFalse(state.readOnly)
    }

    @Test fun fullScreenAlarm() {
        var snoozed = false; var stopped = false
        compose.setContent { CalTheme(ThemeMode.BLACK, Accent.ROJO) { AlarmScreen("Reunión de equipo", "sábado, 21 de noviembre de 2026 9:00", "Oficina", { snoozed = true }) { stopped = true } } }
        compose.onNodeWithText("Reunión de equipo").assertExists()
        shot("alarm")
        compose.onNodeWithText("Posponer 10 min").performClick(); assertTrue(snoozed)
        compose.onNodeWithContentDescription("Desliza hacia arriba para detener").performClick(); assertTrue(stopped)
        assertEquals(Kind.EVENT, Event(start = LocalDateTime.now()).kind)
    }
}


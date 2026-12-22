package com.zirakusa.calendario

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.zirakusa.calendario.data.EventStore
import com.zirakusa.calendario.data.SharedValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** An .ics opened from another app (ACTION_VIEW) saves nothing until the person taps «Importar». */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es")
class ImportTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun store() = EventStore(SharedValues(context))

    private fun file(): Uri {
        val ics = (1..5).joinToString("") { n ->
            "BEGIN:VEVENT\r\nUID:$n@prueba\r\nSUMMARY:Ensayo $n\r\nDTSTART:2026112${n}T180000\r\nDTEND:2026112${n}T190000\r\nEND:VEVENT\r\n"
        }
        val f = File(context.cacheDir, "coro.ics").apply { writeText("BEGIN:VCALENDAR\r\nVERSION:2.0\r\n${ics}END:VCALENDAR\r\n") }
        return Uri.fromFile(f)
    }

    private fun open(): ActivityScenario<MainActivity> = ActivityScenario.launch(
        Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setDataAndType(file(), "text/calendar"))

    @Test fun nothingIsSavedUntilImportar() {
        open().use {
            compose.onNodeWithText("¿Importar 5 eventos de coro.ics?").assertExists()
            compose.onNodeWithText("Ensayo 1").assertExists(); compose.onNodeWithText("Ensayo 3").assertExists()
            compose.onNodeWithText("y 2 más").assertExists()
            assertTrue(store().list().isEmpty())
            compose.onNodeWithText("Importar").performClick()
            assertEquals((1..5).map { "Ensayo $it" }, store().list().map { it.title }.sorted())
        }
    }

    @Test fun cancelSavesNothing() {
        open().use {
            compose.onNodeWithText("Cancelar").performClick()
            compose.onNodeWithText("¿Importar 5 eventos de coro.ics?").assertDoesNotExist()
            assertTrue(store().list().isEmpty())
        }
    }
}

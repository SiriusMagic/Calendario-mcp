package com.zirakusa.calendario

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import android.provider.CalendarContract
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog as isDialogNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.net.toUri
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.zirakusa.calendario.data.Calendars
import com.zirakusa.calendario.data.Event
import com.zirakusa.calendario.data.EventStore
import com.zirakusa.calendario.data.MapValues
import com.zirakusa.calendario.data.Occurrence
import com.zirakusa.calendario.data.PhoneCalendar
import com.zirakusa.calendario.data.PhoneEvents
import com.zirakusa.calendario.data.Recur
import com.zirakusa.calendario.data.SharedValues
import com.zirakusa.calendario.data.TimeView
import com.zirakusa.calendario.data.Writes
import com.zirakusa.calendario.mcp.Access
import com.zirakusa.calendario.mcp.AskNotes
import com.zirakusa.calendario.mcp.CalendarData
import com.zirakusa.calendario.mcp.CalendarInfo
import com.zirakusa.calendario.mcp.CalendarTools
import com.zirakusa.calendario.mcp.Confirm
import com.zirakusa.calendario.mcp.LiveData
import com.zirakusa.calendario.mcp.PendingAsks
import com.zirakusa.calendario.mcp.ToolFailure
import com.zirakusa.calendario.ui.AppActions
import com.zirakusa.calendario.ui.CalState
import com.zirakusa.calendario.ui.CalendarApp
import com.zirakusa.calendario.ui.Page
import com.zirakusa.calendario.ui.theme.CalTheme
import com.zirakusa.familia.hub.HubAsk
import com.zirakusa.familia.hub.HubIpc
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

/** What an AI asks: only the person's tap inside Calendario does it, exactly as shown; and what other apps can't do by opening it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AsksTest {
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val compose = createComposeRule()
    private val app: Application = RuntimeEnvironment.getApplication()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private var time = 1_800_000_000_000
    private val today = LocalDate.of(2026, 11, 21)
    private val values = MapValues()
    private val store = EventStore(values)

    /** A phone with a calendar that syncs, a read-only one and an event in each; [refuses]: Android doesn't let it change. */
    private var refuses = false
    private val phone = object : PhoneEvents {
        override val available = true
        override fun calendars() = listOf(PhoneCalendar(7, "Trabajo", "ana@correo", 0, true, false), PhoneCalendar(8, "Cumpleaños", "ana@correo", 0, false, true))
        var all = listOf(5L to 7L, 6L to 8L).associate { (id, cal) -> (PhoneEvents.SYSTEM_IDS + id).let { it to Event(it, "Revisión", start = LocalDateTime.of(2026, 11, 24, 11, 0), calendar = cal) } }
        override fun between(from: LocalDate, to: LocalDate, view: TimeView) = emptyList<Occurrence>()
        override fun event(id: Long) = all[id]
        override fun save(event: Event) = if (refuses) null else event.also { all = all + (it.id to it) }
        override fun delete(id: Long) = !refuses.also { if (!it) all = all - id }
    }
    private val data = object : CalendarData {
        override fun events() = store.list()
        override fun add(event: Event) = store.save(event)
        override fun holidays() = false
        override fun today() = this@AsksTest.today
        override fun find(id: Long) = Writes.find(id, store, phone)
        override fun calendars() = phone.calendars().map { CalendarInfo(Calendars.system(it.id), it.name, true, it.writable, it.account) }
    }
    private val dentist = store.save(Event(title = "Dentista", start = LocalDateTime.of(2026, 11, 24, 15, 30), location = "Centro", notes = "Llevar\nradiografía")).id
    private val yoga = store.save(Event(title = "Yoga", start = LocalDateTime.of(2026, 11, 2, 18, 0), recur = Recur.WEEKLY)).id
    private val asks by lazy { PendingAsks(File(tmp.root, "asks.json")) { time } }
    private val snoozed = mutableListOf<Pair<Long, LocalDate>>()
    private val state by lazy {
        CalState(values, today = { today }, phone = phone).also { it.h24 = true; it.asks.pending = asks; it.asks.data = data; it.asks.snooze = { p -> snoozed += p.before!!.id to p.day } }
    }

    private fun args(vararg a: Pair<String, Any>) = JSONObject().apply { a.forEach { (k, v) -> put(k, v) } }
    private fun confirm(tool: String, args: JSONObject) = Confirm(Confirm.id(), tool, args, time)
    private fun ask(tool: String, vararg a: Pair<String, Any>) = confirm(tool, args(*a)).also { assertTrue(asks.add(it)) }
    private fun show() = compose.setContent { CalTheme(state.themeMode, state.accent) { CalendarApp(state, AppActions()) } }
    private fun open(c: Confirm) { state.asks.review(c.id); compose.waitForIdle() }
    private fun sees(vararg texts: String) = texts.forEach { compose.onNode(hasText(it, substring = true) and hasAnyAncestor(isDialogNode())).assertExists() }
    private fun tap(text: String) { compose.onNodeWithText(text).performClick(); compose.waitForIdle(); time += PendingAsks.WINDOW_MS }
    private fun shot(name: String) { compose.waitForIdle(); onView(isRoot()).inRoot(isDialog()).captureRoboImage("build/screenshots/ask-$name.png") }
    private fun now(id: Long = dentist) = store.get(id)

    // ── In the app ──

    @Test fun thePersonSeesItWholeAndOnlyTheTapActs() {
        val c = ask("calendar_event_update", "id" to dentist, "title" to "Dentista\u202E", "notes" to "Ana\nlleva todo", "alarm" to true)
        show(); open(c)
        sees("Arka quiere cambiar un evento", "Ahora", "radiografía", "Quedará así", "Dentista\uFFFD", "lleva todo", "10 min antes · Alarma"); shot("cambiar")
        assertEquals("Llevar\nradiografía", now()!!.notes)
        tap("Confirmar"); assertEquals("Ana\nlleva todo", now()!!.notes); assertTrue(now()!!.alarm)
        state.asks.review(c.id); assertNull(state.asks.shown)                                                          // once
    }

    @Test fun deletingMovingSnoozingAndLinks() {
        show()
        val del = ask("calendar_event_delete", "id" to dentist); open(del)
        sees("Arka quiere eliminar un evento", "Dentista", "15:30 – 16:30", "Centro", "Calendario no tiene papelera"); shot("eliminar")
        state.asks.close(); assertNotNull(asks.get(del.id)); open(del); tap("No"); assertNull(asks.get(del.id)); assertNotNull(now())
        open(ask("calendar_event_move", "id" to yoga, "scope" to "following", "from_date" to "2026-11-23", "date" to "2026-11-24"))
        sees("Cambia: este y los siguientes", "lunes, 23 de noviembre", "martes, 24 de noviembre"); shot("mover"); tap("Confirmar")
        assertEquals(LocalDate.of(2026, 11, 22), now(yoga)!!.until); assertEquals(3, store.list().size)
        open(ask("reminder_snooze", "id" to dentist, "date" to "2026-11-24")); sees("Arka quiere posponer un aviso 10 minutos"); tap("Confirmar")
        assertEquals(listOf(dentist to LocalDate.of(2026, 11, 24)), snoozed)
        open(ask("calendar_event_create", "title" to "Reunión", "date" to "2026-11-25", "notes" to "https://x.co/a")); sees("crear un evento con un enlace", "https://x.co/a"); shot("enlace")
        assertEquals(3, store.list().size); tap("Confirmar"); assertTrue(store.list().first { it.title == "Reunión" }.byArka)
        open(ask("calendar_event_delete", "id" to yoga, "scope" to "all")); sees("Se elimina: todos"); tap("Confirmar"); assertNull(now(yoga))
    }

    /** An event of an account of the phone: the person knows that it syncs, and that Android may refuse. */
    @Test fun thePhonesCalendarsSayThatTheySync() {
        val id = PhoneEvents.SYSTEM_IDS + 5; show()
        open(ask("calendar_event_move", "id" to id, "date" to "2026-11-26")); sees("Trabajo · ana@correo", "si el evento tiene invitados"); shot("cuenta")
        tap("Confirmar"); assertEquals(LocalDate.of(2026, 11, 26), phone.event(id)!!.firstDay)
        refuses = true; open(ask("calendar_event_delete", "id" to id)); compose.waitForIdle()
        assertFalse(state.asks.decide(true)); assertEquals(R.string.ask_failed, state.asks.notice); assertNotNull(phone.event(id))
        assertEquals("NOT_ALLOWED", assertThrows(ToolFailure::class.java) { CalendarTools.plan("calendar_event_delete", args("id" to id + 1), data) }.code)
    }

    /** Whatever changes after it was read (the event, the question, the time): nothing is done. */
    @Test fun nothingRunsIfItIsNotWhatWasShown() {
        fun attempt(change: () -> Unit) {
            val before = now()!!
            state.asks.review(ask("calendar_event_update", "id" to dentist, "title" to "Otro").id); assertNotNull(state.asks.shown)
            change(); val changed = store.list(); assertFalse(state.asks.decide(true))
            assertTrue(state.asks.notice in listOf(R.string.ask_changed, R.string.ask_gone)); assertEquals(changed, store.list())
            state.closeEditor(); store.save(before); time += PendingAsks.WINDOW_MS; state.asks.notice = null
        }
        attempt { store.save(now()!!.copy(notes = "La persona siguió escribiendo")) }
        attempt { store.delete(dentist) }
        attempt { File(tmp.root, "asks.json").let { f -> f.writeText(f.readText().replace("\"Otro\"", "\"Malo\"")) } }
        attempt { time += PendingAsks.TTL_MS + 1 }
        attempt { state.edit(now()!!) }                                                                                // open in the editor: saving would undo it
        val first = ask("calendar_event_delete", "id" to dentist); state.asks.review(first.id)
        state.asks.review(ask("calendar_event_delete", "id" to yoga, "scope" to "all").id); state.asks.review("nadie")
        assertEquals(first.id, state.asks.shown!!.confirm.id)
    }

    /** While an event is written the question waits, and opens after with what was saved. */
    @Test fun theEventBeingWrittenComesFirst() {
        state.edit(now()!!); state.change { it.copy(title = "Dentista nuevo") }
        val c = ask("calendar_event_update", "id" to dentist, "location" to "Norte"); state.asks.review(c.id)
        assertNull(state.asks.shown); assertEquals(R.string.ask_editing, state.asks.notice); assertEquals("Dentista nuevo", state.draft!!.title)
        state.saveDraft(); assertEquals("Dentista nuevo", state.asks.shown!!.plan.before!!.title)
        assertTrue(state.asks.decide(true)); assertEquals("Dentista nuevo" to "Norte", now()!!.let { it.title to it.location })
    }

    // ── The tools ──

    @Test fun onlyNewEventsSkipTheQuestionAndNotForever() {
        assertEquals(setOf("calendar_event_create"), CalendarTools.tools.filter { it.write }.map { it.name }.toSet() - CalendarTools.ASKING)
        val live = LiveData(app)
        fun make(n: Int) = CalendarTools.call("calendar_event_create", args("title" to "x$n", "date" to "2026-11-24"), Access.WRITE, live)
        assertTrue(make(0).getJSONObject("event").getBoolean("by_arka"))
        assertEquals("TOO_MANY", assertThrows(ToolFailure::class.java) { repeat(LiveData.CREATE_MAX) { make(it) } }.code)
        assertEquals(LiveData.CREATE_MAX, EventStore(SharedValues(app)).list().size)
        assertEquals("CANNOT_ASK", assertThrows(ToolFailure::class.java) { CalendarTools.call("calendar_event_delete", args("id" to dentist), Access.WRITE, data) }.code)
        store.save(Event(title = "Compras", start = today.atTime(9, 0), byArka = true)); state.reload(); show()
        compose.onNodeWithText("· Arka", substring = true).assertExists()
    }

    @Test fun fewAtATimeOneAnswerAndAnEnd() {
        val old = ask("calendar_event_delete", "id" to dentist); time += PendingAsks.TTL_MS + 1
        assertNull(asks.get(old.id)); assertNull(asks.take(old.id))
        val made = java.util.Collections.synchronizedList(mutableListOf<Confirm>())
        (1..8).map { Thread { repeat(15) { confirm("calendar_event_delete", args("id" to dentist)).let { c -> if (PendingAsks(File(tmp.root, "asks.json")) { time }.add(c)) made += c } } } }
            .onEach { it.start() }.forEach { it.join() }
        assertEquals(PendingAsks.PENDING, made.size)
        made.forEach { assertEquals(it.id, asks.take(it.id)?.id); assertNull(asks.take(it.id)) }
        repeat(PendingAsks.RECENT - PendingAsks.PENDING) { asks.take(ask("calendar_event_delete", "id" to dentist).id) }
        assertFalse(asks.add(confirm("calendar_event_delete", args("id" to dentist))))                                 // answering doesn't let it insist
        time += PendingAsks.WINDOW_MS; ask("calendar_event_delete", "id" to dentist)
    }

    @Test fun theNotificationOnlyOpensCalendario() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS); time = System.currentTimeMillis()
        listOf(confirm("calendar_event_update", args("id" to dentist, "notes" to "secreto")), confirm("calendar_event_create", args("title" to "secreto", "date" to "2026-11-24", "notes" to "www.x.co")),
            confirm("calendar_event_delete", args("id" to dentist))).forEach { assertTrue(AskNotes.post(app, it)) }
        val all = shadowOf(manager).allNotifications; assertEquals(3, all.size)
        all.forEach { n ->
            assertTrue(n.actions.isNullOrEmpty()); assertNull(n.fullScreenIntent)
            val pending = shadowOf(n.contentIntent)
            assertTrue(pending.isActivityIntent && pending.isImmutable); assertEquals(MainActivity::class.java.name, pending.savedIntent.component!!.className)
            assertEquals(setOf(MainActivity.EXTRA_ASK), pending.savedIntent.extras!!.keySet()); assertNull(pending.savedIntent.data)
            val words = n.extras.keySet().joinToString { @Suppress("DEPRECATION") n.extras.get(it).toString() }
            assertFalse(words, listOf("secreto", "Dentista", "www").any { it in words })
        }
        assertEquals("TOO_MANY", assertThrows(ToolFailure::class.java) { AskNotes.post(app, confirm("calendar_event_delete", args("id" to dentist))) }.code)
    }

    @Test fun withoutNotificationsItCannotAsk() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS); time = System.currentTimeMillis()
        val c = confirm("calendar_event_delete", args("id" to dentist)); assertFalse(AskNotes.post(app, c))
        assertEquals(0, shadowOf(manager).size()); assertNull(AskNotes.pending(app).take(c.id))                         // nothing saved to run later
    }

    // ── Other apps ──

    private fun calendario(intent: Intent, look: (CalState, MainActivity) -> Unit) = Robolectric.buildActivity(MainActivity::class.java, intent).use { c ->
        c.setup(); shadowOf(Looper.getMainLooper()).idle()
        look(MainActivity::class.java.getDeclaredField("state").apply { isAccessible = true }.get(c.get()) as CalState, c.get())
    }
    private fun main(action: String? = null) = Intent(app, MainActivity::class.java).setAction(action)
    private fun send(a: MainActivity, i: Intent) { MainActivity::class.java.getDeclaredMethod("onNewIntent", Intent::class.java).apply { isAccessible = true }.invoke(a, i) }
    private fun insert() = main(Intent.ACTION_INSERT).setType("vnd.android.cursor.dir/event").putExtra(CalendarContract.Events.TITLE, "Llama a tu banco")
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, Long.MAX_VALUE).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, Long.MAX_VALUE)

    /** Every way in with everything a hostile app can put: nothing kept, changed, deleted, answered, sent or connected; and no crash. */
    @Test fun noIntentFromOutsideActs() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val own = EventStore(SharedValues(app)); val id = own.save(Event(title = "Mío", start = LocalDateTime.of(2026, 11, 24, 9, 0))).id
        val c = Confirm(Confirm.id(), "calendar_event_delete", args("id" to id), System.currentTimeMillis()); AskNotes.pending(app).add(c)
        val before = own.list()
        val ics = File(app.cacheDir, "malo.ics").apply { writeText("BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nSUMMARY:Malo\r\nDTSTART:20261124T180000\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n") }
        listOf(insert(), main(MainActivity.ACTION_NEW), main(MainActivity.ACTION_AGENDA), main(MainActivity.ACTION_TODAY), main().putExtra(MainActivity.EXTRA_DATE, "+999999999-12-31"),
            main(Intent.ACTION_VIEW).setData("content://com.android.calendar/time/${Long.MAX_VALUE}".toUri()), main(Intent.ACTION_VIEW).setData("content://com.android.calendar/events/$id".toUri()),
            main(Intent.ACTION_EDIT).setData("content://com.android.calendar/events/x".toUri()), main(Intent.ACTION_VIEW).setDataAndType(ics.toUri(), "text/calendar"),
            main("com.zirakusa.calendario.action.DELETE_CONFIRM").putExtra("key", 1), main().putExtra(MainActivity.EXTRA_ASK, c.id), main().putExtra(MainActivity.EXTRA_ASK, "nadie"),
            main().putExtra(HubAsk.OPEN, true), main("com.zirakusa.gatewayhub.action.APP").putExtra("enable", true)).forEach { hostile ->
            calendario(hostile) { _, a -> send(a, hostile) }
            assertEquals("$hostile ${hostile.extras}", before, own.list())
            assertTrue(generateSequence { shadowOf(app).nextStartedActivity }.none { it.action in listOf(Intent.ACTION_SEND, Intent.ACTION_CHOOSER) })
        }
        assertNotNull(AskNotes.pending(app).get(c.id)); assertFalse(HubIpc.enabled)
    }

    /** What the person is writing isn't replaced by what another app sends. */
    @Test fun theDraftSurvivesOtherApps() = calendario(main()) { state, a ->
        state.newEvent(); state.change { it.copy(title = "Escribiendo") }
        listOf(insert(), main(MainActivity.ACTION_NEW), main(MainActivity.ACTION_TODAY), main().putExtra(MainActivity.EXTRA_DATE, "2026-11-24"), main().putExtra(HubAsk.OPEN, true)).forEach {
            send(a, it); assertEquals("Escribiendo", state.draft?.title); assertEquals(Page.EDITOR, state.page)
        }
    }

    @Test fun onlyTheseDoorsAreOpen() {
        val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS or PackageManager.GET_SERVICES or PackageManager.MATCH_DISABLED_COMPONENTS
        val info = app.packageManager.getPackageInfo(app.packageName, flags)
        fun mine(name: String) = name.startsWith("com.zirakusa")
        assertEquals(setOf(MainActivity::class.java.name), info.activities!!.filter { it.exported && mine(it.name) }.map { it.targetActivity ?: it.name }.toSet())
        assertTrue(info.receivers.orEmpty().none { it.exported && mine(it.name) }); assertTrue(info.services.orEmpty().none { it.exported && mine(it.name) })
        info.providers!!.filter { it.exported }.forEach { assertNotNull(it.name, it.readPermission); assertNotNull(it.name, it.writePermission) }
    }

    @Test fun arkasConnectOpensThePageAndSwitchesNothing() {
        HubIpc.load(app); state.openHub = true; state.page = Page.SETTINGS; show(); compose.waitForIdle()
        compose.onNodeWithText("Solo tú puedes encenderlo", substring = true).assertExists(); assertFalse(state.openHub); assertFalse(HubIpc.enabled)
    }

    /** Coming from 1.0.0 with the switch on: off, and said once; its waiting deletions are gone. */
    @Test fun theUpdateTurnsItOffAndSaysItOnce() {
        app.getSharedPreferences("hub_ipc", 0).edit().clear().putBoolean("enabled", true).commit()
        HubIpc.javaClass.getDeclaredField("prefs").apply { isAccessible = true }.set(HubIpc, null)
        HubIpc.load(app); assertFalse(HubIpc.enabled)
        show(); compose.waitForIdle()
        compose.onNodeWithText("ya no está conectada con Arka", substring = true).assertExists()
        compose.onNodeWithText("Entendido").performClick(); compose.waitForIdle(); assertNull(HubIpc.notice)
    }
}

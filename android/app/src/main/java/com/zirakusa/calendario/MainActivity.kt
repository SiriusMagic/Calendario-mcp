package com.zirakusa.calendario

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.OpenableColumns
import android.provider.Settings as AndroidSettings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import com.zirakusa.calendario.data.Ics
import com.zirakusa.calendario.data.SharedValues
import com.zirakusa.calendario.data.View
import com.zirakusa.calendario.mcp.AskNotes
import com.zirakusa.calendario.mcp.LiveData
import com.zirakusa.calendario.mcp.McpMode
import com.zirakusa.familia.hub.HubAsk
import com.zirakusa.familia.hub.HubIpc
import com.zirakusa.calendario.ui.AppActions
import com.zirakusa.calendario.ui.CalState
import com.zirakusa.calendario.ui.CalendarApp
import com.zirakusa.calendario.ui.Page
import com.zirakusa.calendario.ui.PendingImport
import com.zirakusa.calendario.ui.screens.EditorActions
import com.zirakusa.calendario.ui.screens.SettingsActions
import com.zirakusa.calendario.ui.theme.CalColors
import com.zirakusa.calendario.ui.theme.CalTheme
import com.zirakusa.familia.Languages
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.WeekFields

/**
 * Creates the state, plans the reminders and does what the screens ask: notifications and calendar permissions,
 * the .ics files, and what other apps, widgets and shortcuts open (a day, the Agenda, a new event, an event).
 */
class MainActivity : ComponentActivity() {
    /** Ajustes › Idioma (family module, as in Stone). */
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Languages.wrap(newBase))

    private lateinit var state: CalState
    private var asked = 0
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { asked++ }
    private val calendarPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val granted = result[Manifest.permission.READ_CALENDAR] == true || has(Manifest.permission.READ_CALENDAR)
        if (!granted) toast(getString(R.string.calendars_denied))
        state.changeSystemCalendars(granted)
    }
    private val exportFile = registerForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri -> uri?.let(::export) }
    private val importFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::import) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppIcon.load(this)
        enableEdgeToEdge()
        val region = WeekFields.of(resources.configuration.locales[0]).firstDayOfWeek
        state = CalState(SharedValues(this), regionFirstDay = region, onChanged = { Reminders.sync(this) }, phone = SystemCalendar(this))
        McpMode.onChanged = { state.reload() }
        state.asks.run {
            pending = AskNotes.pending(this@MainActivity); data = LiveData(this@MainActivity)
            snooze = { p -> Reminders.snooze(this@MainActivity, p.before!!.id, p.day) }
            onDecided = { id -> AskNotes.cancel(this@MainActivity, id) }
        }
        HubIpc.load(this)
        McpMode.load(this)
        Reminders.sync(this)
        open(intent)
        val actions = AppActions(saved = ::askNotifications, toast = ::toast, openArka = ::openArka,
            editor = EditorActions(notificationsOn = { NotificationManagerCompat.from(this).areNotificationsEnabled() }, openNotifications = ::openNotificationSettings,
                fullScreenOn = ::fullScreenAllowed, openFullScreen = ::openFullScreenSettings),
            settings = SettingsActions(onPhone = ::phoneCalendars, exportIcs = { exportFile.launch("calendario.ics") },
                importIcs = { importFile.launch(arrayOf("text/calendar", "text/x-vcalendar", "application/octet-stream", "text/plain")) }),
            imported = { n, simplified -> state.page = Page.MAIN
                toast(resources.getQuantityString(R.plurals.imported, n, n) + if (simplified > 0) " " + resources.getQuantityString(R.plurals.imported_simplified, simplified, simplified) else "") })
        setContent {
            CalTheme(state.themeMode, state.accent) {
                // Arka's questions come as notifications: asked for once, when the person turns the connection on.
                LaunchedEffect(HubIpc.enabled) {
                    val prefs = getSharedPreferences("calendario", MODE_PRIVATE)
                    if (HubIpc.enabled && Build.VERSION.SDK_INT >= 33 && !AskNotes.allowed(this@MainActivity) && !prefs.getBoolean(ASKED_NOTIFICATIONS, false)) {
                        prefs.edit { putBoolean(ASKED_NOTIFICATIONS, true) }; notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                val light = CalColors.isLight
                SideEffect { WindowCompat.getInsetsController(window, window.decorView).run { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light } }
                BackHandler(state.page != Page.MAIN || state.showViews || state.view == View.YEAR, ::back)
                CalendarApp(state, actions)
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); open(intent) }

    override fun onResume() {
        super.onResume()
        HubIpc.refresh()
        state.h24 = DateFormat.is24HourFormat(this)
        state.refreshToday()
        state.reload()
    }

    /**
     * A reminder, a widget, a shortcut or another app: open a day, the Agenda, a new event (filled in) or an event. Any app can send all of
     * this, so it only opens pages: nothing is saved, answered or turned on without a tap here, and the event being
     * written stays.
     */
    private fun open(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(EXTRA_ASK)?.let { state.asks.review(it); return }
        if (state.writing) return
        if (HubAsk.opens(intent)) { intent.removeExtra(HubAsk.OPEN); state.closeEditor(); state.openHub = true; state.page = Page.SETTINGS; return }
        intent.getStringExtra(EXTRA_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.takeIf(::shown)?.let { state.select(it); state.page = Page.MAIN }
        val data = intent.data
        when (intent.action) {
            ACTION_AGENDA -> { state.goToday(); state.changeView(View.AGENDA); state.page = Page.MAIN }
            ACTION_TODAY -> { state.goToday(); state.changeView(View.MONTH); state.page = Page.MAIN }
            ACTION_NEW -> { state.page = Page.MAIN; state.newEvent() }
            Intent.ACTION_INSERT -> insert(intent)
            Intent.ACTION_VIEW, Intent.ACTION_EDIT -> when {
                intent.type?.contains("calendar") == true || data?.lastPathSegment?.endsWith(".ics") == true -> data?.let(::import)
                data?.authority == CalendarContract.AUTHORITY && data.pathSegments.firstOrNull() == "time" ->
                    data.lastPathSegment?.toLongOrNull()?.let { day(it) }?.takeIf(::shown)?.let { state.select(it); state.page = Page.MAIN }
                data?.authority == CalendarContract.AUTHORITY && data.pathSegments.firstOrNull() == "events" ->
                    data.lastPathSegment?.toLongOrNull()?.let { id -> state.phone.event(com.zirakusa.calendario.data.PhoneEvents.SYSTEM_IDS + id)?.let(state::edit) }
            }
        }
    }

    /** ACTION_INSERT from another app: the editor opens filled in; nothing is saved until the person taps Guardar. */
    private fun insert(intent: Intent) {
        val begin = intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, -1).takeIf { it > 0 && shown(day(it)) }
        val end = intent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, -1).takeIf { it > 0 && shown(day(it)) }
        val allDay = intent.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false)
        state.page = Page.MAIN
        begin?.let { state.select(day(it, allDay)) }
        state.newEvent()
        state.change { e ->
            val zone = ZoneId.systemDefault()
            val start = begin?.let { if (allDay) day(it, true).atStartOfDay() else Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() } ?: e.start
            val finish = end?.let { if (allDay) day(it - 1, true).atStartOfDay() else Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() }
                ?: if (allDay) start else start.plusHours(1)
            e.copy(title = (intent.getStringExtra(CalendarContract.Events.TITLE) ?: "").take(com.zirakusa.calendario.data.Event.TITLE_MAX), allDay = allDay,
                start = start, end = maxOf(start, finish), location = (intent.getStringExtra(CalendarContract.Events.EVENT_LOCATION) ?: "").take(100),
                notes = (intent.getStringExtra(CalendarContract.Events.DESCRIPTION) ?: "").take(2000))
        }
    }

    /** Dates of other apps far outside the calendar would make it count forever. */
    private fun shown(day: LocalDate) = day.year in 1900..2200
    private fun day(millis: Long, utc: Boolean = false): LocalDate = Instant.ofEpochMilli(millis).atZone(if (utc) java.time.ZoneOffset.UTC else ZoneId.systemDefault()).toLocalDate()

    private fun back() = when {
        state.zonePicker != null -> state.zonePicker = null
        state.page == Page.EDITOR -> state.closeEditor()
        state.page != Page.MAIN -> state.page = Page.MAIN
        state.showViews -> state.showViews = false
        else -> state.changeView(View.MONTH)
    }

    private fun has(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    /** «Calendarios del teléfono»: asks for the calendar permission (its reason is on the switch); off just stops reading. */
    private fun phoneCalendars(on: Boolean) {
        if (!on) return state.changeSystemCalendars(false)
        if (has(Manifest.permission.READ_CALENDAR) && has(Manifest.permission.WRITE_CALENDAR)) return state.changeSystemCalendars(true)
        toast(getString(R.string.calendars_permission))
        calendarPermission.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
    }

    private fun export(uri: Uri) = runCatching {
        val events = state.ownEvents()
        contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Ics.export(events).toByteArray()) }
        toast(resources.getQuantityString(R.plurals.exported, events.size, events.size))
    }.onFailure { toast(getString(R.string.ics_error)) }

    /** An .ics (chosen in Ajustes or opened from another app) is only read here: «¿Importar…?» asks before anything is saved. */
    private fun import(uri: Uri) = runCatching {
        val text = contentResolver.openInputStream(uri)!!.use { read(it).decodeToString() }
        val read = Ics.parse(text, ZoneId.systemDefault())
        state.page = Page.MAIN
        state.pendingImport = PendingImport(read.events, read.simplified, fileName(uri))
    }.onFailure { toast(getString(R.string.ics_error)) }

    /** At most [MAX_ICS]: another app chooses the file, and one without end would fill the memory. */
    private fun read(from: java.io.InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val part = ByteArray(64 shl 10)
        while (out.size() < MAX_ICS) { val n = from.read(part, 0, minOf(part.size, MAX_ICS - out.size())); if (n < 0) break; out.write(part, 0, n) }
        return out.toByteArray()
    }

    private fun fileName(uri: Uri): String = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "calendario.ics"

    /** After saving an event: ask for notifications (Android 13+), which carry the reminders. */
    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && asked < 2 && state.reminders && !has(Manifest.permission.POST_NOTIFICATIONS))
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun openNotificationSettings() {
        if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS) && asked < 2) return notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        runCatching { startActivity(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, packageName)) }
    }

    /** Android 14+ can withhold full-screen alarms from apps that are not alarm clocks. */
    private fun fullScreenAllowed(): Boolean = Build.VERSION.SDK_INT < 34 || getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() != false

    private fun openFullScreenSettings() {
        if (Build.VERSION.SDK_INT >= 34) runCatching {
            startActivity(Intent(AndroidSettings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, "package:$packageName".toUri()))
        }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    /** «Modo MCP» in Ajustes: it is turned on, allowed on the phone and given tokens in Arka, so this opens Arka. */
    private fun openArka() {
        val open = packageManager.getLaunchIntentForPackage("com.zirakusa.gatewayhub")
        if (open != null) startActivity(open) else Toast.makeText(this, R.string.mcp_no_arka, Toast.LENGTH_LONG).show()
    }

    companion object {
        const val EXTRA_DATE = "date"
        /** What an AI asked, to read and decide ([com.zirakusa.calendario.mcp.PendingAsks]). */
        const val EXTRA_ASK = "ask"
        private const val ASKED_NOTIFICATIONS = "asked_notifications"
        const val ACTION_AGENDA = "com.zirakusa.calendario.action.SHOW_AGENDA"
        const val ACTION_TODAY = "com.zirakusa.calendario.action.SHOW_TODAY"
        const val ACTION_NEW = "com.zirakusa.calendario.action.NEW_EVENT"
        const val MAX_ICS = 4 shl 20
    }
}

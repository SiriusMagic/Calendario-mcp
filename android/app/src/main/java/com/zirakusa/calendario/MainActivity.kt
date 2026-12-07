package com.zirakusa.calendario

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.AlarmClock
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.zirakusa.calendario.data.SharedValues
import com.zirakusa.calendario.data.View
import com.zirakusa.calendario.mcp.McpMode as CalMcpMode
import com.zirakusa.calendario.ui.AppActions as CalActions
import com.zirakusa.calendario.ui.CalState
import com.zirakusa.calendario.ui.CalendarApp
import com.zirakusa.calendario.ui.Page as CalPage
import com.zirakusa.calendario.ui.theme.CalColors
import com.zirakusa.calendario.ui.theme.CalTheme
import com.zirakusa.familia.Languages
import com.zirakusa.reloj.AlarmScheduler
import com.zirakusa.reloj.Sounds
import com.zirakusa.reloj.data.SharedValues as ClockValues
import com.zirakusa.reloj.data.Sound
import com.zirakusa.reloj.data.Vibration
import com.zirakusa.reloj.mcp.McpMode as ClockMcpMode
import com.zirakusa.reloj.ui.AppActions as ClockActions
import com.zirakusa.reloj.ui.ClockState
import com.zirakusa.reloj.ui.EditorPage as ClockEditorPage
import com.zirakusa.reloj.ui.Issue
import com.zirakusa.reloj.ui.Page as ClockPage
import com.zirakusa.reloj.ui.RelojApp
import com.zirakusa.reloj.ui.SoundSource
import com.zirakusa.reloj.ui.Tab as ClockTab
import com.zirakusa.reloj.ui.theme.Accent as ClockAccent
import com.zirakusa.reloj.ui.theme.ClockTheme
import com.zirakusa.reloj.ui.theme.ThemeMode as ClockThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.temporal.WeekFields

enum class AppTab { CALENDAR, CLOCK }

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Languages.wrap(newBase))

    // — Calendar —
    private lateinit var calState: CalState
    private var calAsked = 0
    private val calNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { calAsked++ }

    // — Clock —
    private lateinit var clockState: ClockState
    private val clockPreview by lazy { com.zirakusa.reloj.Player(this) }
    private val clockTone by lazy { runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 60) }.getOrNull() }
    private var soundPicked: ((Sound?) -> Unit)? = null
    private var clockAsked = 0
    private val clockNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { clockAsked++; checkClockIssues() }
    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        val done = soundPicked.also { soundPicked = null } ?: return@registerForActivityResult
        if (uri == null) { done(null); return@registerForActivityResult }
        lifecycleScope.launch {
            val sound = withContext(Dispatchers.IO) { Sounds.import(this@MainActivity, uri) }
            if (sound == null) Toast.makeText(this@MainActivity, R.string.sound_failed, Toast.LENGTH_LONG).show()
            done(sound)
        }
    }

    // Tab selected at launch (may be overridden by an incoming intent)
    private var startTab = AppTab.CALENDAR

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppIcon.load(this)
        enableEdgeToEdge()

        val region = WeekFields.of(resources.configuration.locales[0]).firstDayOfWeek
        calState = CalState(com.zirakusa.calendario.data.SharedValues(this), regionFirstDay = region, onChanged = { Reminders.sync(this) })
        CalMcpMode.onChanged = { calState.reload() }
        CalMcpMode.load(this)
        Reminders.sync(this)

        clockState = ClockState(ClockValues(this), onChanged = { AlarmScheduler.sync(this); checkClockIssues() })
        ClockMcpMode.onChanged = { clockState.reload() }
        ClockMcpMode.load(this)
        AlarmScheduler.sync(this)

        startTab = handleIntent(intent, fromCreate = true)

        val calActions = CalActions(
            saved = ::askCalNotifications,
            toast = { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() },
            openArka = ::openArka,
        )
        val clockSounds = object : SoundSource {
            private val system by lazy { Sounds.system(this@MainActivity) }
            override fun system() = system
            override fun custom() = Sounds.custom(this@MainActivity)
            override fun defaultName() = Sounds.defaultName(this@MainActivity)
            override fun preview(sound: Sound) = clockPreview.play(sound, loop = false)
            override fun stop() = clockPreview.stop()
            override fun remove(sound: Sound) { clockPreview.stop(); Sounds.remove(this@MainActivity, sound) }
        }
        val clockActions = ClockActions(
            sounds = clockSounds,
            addSound = ::addClockSound,
            feel = ::feel,
            tick = { clockTone?.startTone(ToneGenerator.TONE_PROP_BEEP, 40) },
            alarmSaved = ::askClockNotifications,
            fix = ::fixClockIssue,
            openArka = ::openArka,
        )

        setContent {
            var tab by rememberSaveable { mutableStateOf(startTab) }

            // Calendar theme wraps everything; clock section gets its own theme on top
            CalTheme(calState.themeMode, calState.accent) {
                val light = CalColors.isLight
                SideEffect {
                    WindowCompat.getInsetsController(window, window.decorView).run {
                        isAppearanceLightStatusBars = light
                        isAppearanceLightNavigationBars = light
                    }
                }

                BackHandler(
                    enabled = when (tab) {
                        AppTab.CALENDAR -> calState.page != CalPage.MAIN || calState.showViews || calState.view == View.YEAR
                        AppTab.CLOCK -> clockState.page != ClockPage.MAIN || clockState.tab != ClockTab.ALARMS
                    }
                ) {
                    when (tab) {
                        AppTab.CALENDAR -> backCalendar()
                        AppTab.CLOCK -> backClock()
                    }
                }

                Scaffold(
                    contentWindowInsets = WindowInsets(0),
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(
                                selected = tab == AppTab.CALENDAR,
                                onClick = { tab = AppTab.CALENDAR },
                                icon = { Icon(Icons.Outlined.CalendarMonth, contentDescription = null) },
                                label = { Text(getString(R.string.nav_calendar)) },
                            )
                            NavigationBarItem(
                                selected = tab == AppTab.CLOCK,
                                onClick = { tab = AppTab.CLOCK },
                                icon = { Icon(Icons.Outlined.Alarm, contentDescription = null) },
                                label = { Text(getString(R.string.nav_clock)) },
                            )
                        }
                    }
                ) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding)) {
                        when (tab) {
                            AppTab.CALENDAR -> CalendarApp(calState, calActions)
                            AppTab.CLOCK -> {
                                val clockMode = calState.themeMode.toClockMode()
                                val clockAccent = calState.accent.toClockAccent()
                                ClockTheme(clockMode, clockAccent) {
                                    LaunchedEffect(com.zirakusa.reloj.Ringing.revision) { clockState.reload() }
                                    RelojApp(clockState, clockActions)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val tab = handleIntent(intent, fromCreate = false)
        startTab = tab
    }

    override fun onResume() {
        super.onResume()
        calState.h24 = DateFormat.is24HourFormat(this)
        calState.refreshToday()
        calState.reload()
        clockState.h24 = DateFormat.is24HourFormat(this)
        clockState.reload()
        checkClockIssues()
    }

    override fun onStop() { super.onStop(); clockPreview.stop() }
    override fun onDestroy() { super.onDestroy(); clockTone?.release() }

    /** Routes incoming intents; returns which tab to show. */
    private fun handleIntent(intent: Intent?, fromCreate: Boolean): AppTab {
        // Reminder notification → open calendar on that date
        intent?.getStringExtra(EXTRA_DATE)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?.let { calState.select(it); calState.page = CalPage.MAIN; return AppTab.CALENDAR }
        // AlarmClock standard intents → open clock tab
        return when (intent?.action) {
            AlarmClock.ACTION_SET_ALARM, AlarmClock.ACTION_SET_TIMER,
            AlarmClock.ACTION_SHOW_ALARMS, AlarmClock.ACTION_SHOW_TIMERS -> {
                clockOrder(intent)
                AppTab.CLOCK
            }
            else -> if (fromCreate) AppTab.CALENDAR else startTab
        }
    }

    private fun clockOrder(intent: Intent) {
        val skip = intent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false)
        when (intent.action) {
            AlarmClock.ACTION_SET_ALARM -> {
                if (!intent.hasExtra(AlarmClock.EXTRA_HOUR)) { clockState.newAlarm(); return }
                val a = clockState.alarmFromOrder(
                    intent.getIntExtra(AlarmClock.EXTRA_HOUR, -1),
                    intent.getIntExtra(AlarmClock.EXTRA_MINUTES, 0),
                    intent.getStringExtra(AlarmClock.EXTRA_MESSAGE),
                    intent.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS),
                ) ?: return
                askClockNotifications()
                Toast.makeText(this, getString(R.string.order_alarm, a.time), Toast.LENGTH_SHORT).show()
                if (skip) finish()
            }
            AlarmClock.ACTION_SET_TIMER -> {
                if (!intent.hasExtra(AlarmClock.EXTRA_LENGTH)) { clockState.tab = ClockTab.TIMER; return }
                val s = intent.getIntExtra(AlarmClock.EXTRA_LENGTH, 0)
                if (clockState.timerFromOrder(s, intent.getStringExtra(AlarmClock.EXTRA_MESSAGE))) {
                    Toast.makeText(this, getString(R.string.order_timer, "%d:%02d".format(s / 60, s % 60)), Toast.LENGTH_SHORT).show()
                    if (skip) finish()
                }
            }
            AlarmClock.ACTION_SHOW_ALARMS -> { clockState.tab = ClockTab.ALARMS; clockState.page = ClockPage.MAIN }
            AlarmClock.ACTION_SHOW_TIMERS -> { clockState.tab = ClockTab.TIMER; clockState.page = ClockPage.MAIN }
        }
    }

    private fun backCalendar() = when {
        calState.page == CalPage.EDITOR -> calState.closeEditor()
        calState.page != CalPage.MAIN -> calState.page = CalPage.MAIN
        calState.showViews -> calState.showViews = false
        else -> calState.changeView(View.MONTH)
    }

    private fun backClock() = when {
        clockState.page == ClockPage.EDITOR && clockState.editorPage != ClockEditorPage.MAIN -> clockState.editorPage = ClockEditorPage.MAIN
        clockState.page == ClockPage.EDITOR -> clockState.closeEditor()
        clockState.page != ClockPage.MAIN -> clockState.page = ClockPage.MAIN
        else -> clockState.tab = ClockTab.ALARMS
    }

    private fun askCalNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && calAsked < 2 && calState.reminders &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            calNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun askClockNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && clockAsked < 2 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            clockNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun addClockSound(done: (Sound?) -> Unit) {
        clockPreview.stop()
        soundPicked = done
        val pick = Intent(Intent.ACTION_GET_CONTENT).setType("audio/*").addCategory(Intent.CATEGORY_OPENABLE)
        val filem = Intent(pick).setPackage("com.zirakusa.filem")
        val intent = when {
            filem.resolveActivity(packageManager) != null -> filem
            pick.resolveActivity(packageManager) != null -> Intent.createChooser(pick, getString(R.string.pick_sound_with))
            else -> Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*").addCategory(Intent.CATEGORY_OPENABLE)
        }
        try { picker.launch(intent) } catch (_: ActivityNotFoundException) {
            soundPicked = null; done(null); Toast.makeText(this, R.string.no_file_app, Toast.LENGTH_LONG).show()
        }
    }

    private fun feel(v: Vibration) {
        if (v == Vibration.NONE) return
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) getSystemService(VibratorManager::class.java)?.defaultVibrator
            else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
        vibrator?.vibrate(VibrationEffect.createWaveform(v.pattern + v.pattern.drop(1), -1))
    }

    private fun checkClockIssues() {
        val needed = clockState.alarms.any { it.enabled } || clockState.timer.running
        val alarmMgr = getSystemService(AlarmManager::class.java)
        val notifMgr = getSystemService(NotificationManager::class.java)
        clockState.issue = when {
            !needed -> null
            !NotificationManagerCompat.from(this).areNotificationsEnabled() -> Issue.NOTIFICATIONS
            Build.VERSION.SDK_INT >= 34 && notifMgr?.canUseFullScreenIntent() == false -> Issue.FULL_SCREEN
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && alarmMgr?.canScheduleExactAlarms() == false -> Issue.EXACT
            else -> null
        }
    }

    private fun fixClockIssue(issue: Issue) {
        val app = "package:$packageName".toUri()
        val intent = when (issue) {
            Issue.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 33 && clockAsked < 2) { askClockNotifications(); return }
                else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            Issue.FULL_SCREEN -> if (Build.VERSION.SDK_INT >= 34) Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, app) else return
            Issue.EXACT -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app) else return
        }
        try { startActivity(intent) } catch (_: ActivityNotFoundException) { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)) }
    }

    private fun openArka() {
        val open = packageManager.getLaunchIntentForPackage("com.zirakusa.gatewayhub")
        if (open != null) startActivity(open) else Toast.makeText(this, R.string.mcp_no_arka, Toast.LENGTH_LONG).show()
    }

    companion object { const val EXTRA_DATE = "date" }
}

// Convert calendar theme/accent to clock equivalents (same values, different packages)
private fun com.zirakusa.calendario.ui.theme.ThemeMode.toClockMode() = when (this) {
    com.zirakusa.calendario.ui.theme.ThemeMode.SYSTEM -> ClockThemeMode.SYSTEM
    com.zirakusa.calendario.ui.theme.ThemeMode.LIGHT  -> ClockThemeMode.LIGHT
    com.zirakusa.calendario.ui.theme.ThemeMode.DARK   -> ClockThemeMode.DARK
    com.zirakusa.calendario.ui.theme.ThemeMode.BLACK  -> ClockThemeMode.BLACK
}

private fun com.zirakusa.calendario.ui.theme.Accent.toClockAccent() = when (this) {
    com.zirakusa.calendario.ui.theme.Accent.ROJO    -> ClockAccent.NARANJA  // Reloj has no red; fall back to orange
    com.zirakusa.calendario.ui.theme.Accent.NARANJA -> ClockAccent.NARANJA
    com.zirakusa.calendario.ui.theme.Accent.LIMA    -> ClockAccent.LIMA
    com.zirakusa.calendario.ui.theme.Accent.AMARILLO -> ClockAccent.AMARILLO
    com.zirakusa.calendario.ui.theme.Accent.ROSA    -> ClockAccent.ROSA
    com.zirakusa.calendario.ui.theme.Accent.AZUL    -> ClockAccent.AZUL
    com.zirakusa.calendario.ui.theme.Accent.VERDE   -> ClockAccent.VERDE
}

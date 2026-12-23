package com.zirakusa.calendario

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.zirakusa.calendario.data.EventStore
import com.zirakusa.calendario.data.Settings
import com.zirakusa.calendario.data.SharedValues
import com.zirakusa.calendario.ui.screens.AlarmScreen
import com.zirakusa.calendario.ui.theme.Accent
import com.zirakusa.calendario.ui.theme.CalTheme
import com.zirakusa.calendario.ui.theme.ThemeMode
import com.zirakusa.familia.Languages
import java.time.LocalDate

/**
 * The full-screen alarm of an event with «Estilo: alarma»: over the lock screen, title, time and place, «Posponer»
 * (10 minutes) and «Desliza hacia arriba para detener». It rings the phone's alarm sound and vibrates for a minute at
 * most. Opened only by the reminder's notification (full-screen intent).
 */
class AlarmActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Languages.wrap(newBase))

    private var ringtone: Ringtone? = null
    private val stopper = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        val id = intent.getLongExtra(Reminders.EXTRA_EVENT, -1)
        val day = intent.getStringExtra(Reminders.EXTRA_DAY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val values = SharedValues(this)
        val event = EventStore(values).get(id)
        if (event == null || day == null) { finish(); return }
        val o = Reminders.occurrence(event, day)
        ring()
        val settings = Settings(values)
        setContent {
            CalTheme(settings.theme?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.BLACK,
                settings.accent?.let { runCatching { Accent.valueOf(it) }.getOrNull() } ?: Accent.ROJO) {
                AlarmScreen(event.title.ifBlank { getString(R.string.no_title) }, Reminders.whenText(o), listOf(event.location, if (event.byArka) getString(R.string.made_by_arka) else "").filter { it.isNotBlank() }.joinToString(" · "),
                    onSnooze = { Reminders.snooze(this, id, day); finish() }, onStop = { Reminders.dismiss(this, id, day); finish() })
            }
        }
    }

    private fun ring() {
        runCatching {
            ringtone = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))?.apply {
                audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
                if (Build.VERSION.SDK_INT >= 28) isLooping = true
                play()
            }
        }
        @Suppress("DEPRECATION") val vibrator = getSystemService(Vibrator::class.java)
        runCatching { vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 400), 0)) }
        stopper.postDelayed(::quiet, RING_MILLIS)
    }

    private fun quiet() {
        runCatching { ringtone?.stop() }
        runCatching { getSystemService(Vibrator::class.java)?.cancel() }
    }

    override fun onDestroy() { stopper.removeCallbacksAndMessages(null); quiet(); super.onDestroy() }

    companion object { const val RING_MILLIS = 60_000L }
}

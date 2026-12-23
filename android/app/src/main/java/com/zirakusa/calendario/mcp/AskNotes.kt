package com.zirakusa.calendario.mcp

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.zirakusa.calendario.MainActivity
import com.zirakusa.calendario.R
import java.io.File

/**
 * What an AI asks waits in the app's private folder ([PendingAsks]) and the phone shows a notification that only opens it
 * in Calendario, where the person reads it whole and decides. It has no button that acts and says neither which event nor what
 * it holds, so an app that reads or presses notifications gets nowhere. Without notifications Calendario cannot ask, and the
 * tool answers CANNOT_ASK.
 */
object AskNotes {
    const val CHANNEL = "arka_requests"

    fun pending(context: Context) = PendingAsks(File(context.applicationContext.filesDir, "asks.json"))

    fun allowed(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /** Saves [c] and posts the question; false (nothing saved) when Calendario cannot show notifications. */
    fun post(context: Context, c: Confirm): Boolean {
        val app = context.applicationContext
        if (!allowed(app)) return false
        val asks = pending(app)
        if (!asks.add(c)) throw ToolFailure("TOO_MANY", "Too many requests: ${PendingAsks.PENDING} may wait at once and ${PendingAsks.RECENT} be made every ten minutes. Ask the person to answer the ones on the phone.")
        app.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, app.getString(R.string.channel_arka), NotificationManager.IMPORTANCE_HIGH))
        val review = PendingIntent.getActivity(app, c.id.hashCode(), Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_ASK, c.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val hint = app.getString(R.string.ask_hint)
        val n = NotificationCompat.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_stat_event).setContentTitle(app.getString(title(c)))
            .setContentText(hint).setStyle(NotificationCompat.BigTextStyle().bigText(hint)).setOnlyAlertOnce(true).setAutoCancel(false)
            .setTimeoutAfter(PendingAsks.TTL_MS).setContentIntent(review).build()
        return try { NotificationManagerCompat.from(app).notify(TAG, c.id.hashCode(), n); true } catch (_: SecurityException) { asks.take(c.id); false }
    }

    /** «Arka quiere cambiar un evento»: what, never which. */
    fun title(c: Confirm): Int = when (c.tool) {
        "calendar_event_create" -> R.string.ask_create
        "calendar_event_delete" -> R.string.ask_delete
        "calendar_event_move" -> R.string.ask_move
        "reminder_snooze" -> R.string.ask_snooze
        else -> R.string.ask_update
    }

    fun cancel(context: Context, id: String) = NotificationManagerCompat.from(context).cancel(TAG, id.hashCode())

    /** Apart from the reminders, which are numbered by event. */
    private const val TAG = "ask"
}

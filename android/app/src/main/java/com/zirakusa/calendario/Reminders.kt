package com.zirakusa.calendario

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.zirakusa.calendario.data.Event
import com.zirakusa.calendario.data.EventStore
import com.zirakusa.calendario.data.Occurrence
import com.zirakusa.calendario.data.Remind
import com.zirakusa.calendario.data.Series
import com.zirakusa.calendario.data.Settings
import com.zirakusa.calendario.data.SharedValues
import com.zirakusa.calendario.data.TimeView
import com.zirakusa.calendario.data.Zones
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * «Recordatorios»: one exact alarm (the same API as 0.8.0: USE_EXACT_ALARM, or SCHEDULE_EXACT_ALARM up to Android 12)
 * is set for the next reminder or snooze; when it fires, every reminder due since the last one is shown — as a
 * notification, or for events with «Estilo: alarma» as a full-screen alarm with sound — and the next is set. Planned
 * again after every change, at boot and when the clock or zone change. Only Calendario's own events: the phone's
 * calendars remind their own.
 */
object Reminders {
    private const val CHANNEL = "reminders"
    private const val ALARM_CHANNEL = "alarms"
    const val ACTION_REMIND = "com.zirakusa.calendario.action.REMIND"
    const val ACTION_SNOOZE = "com.zirakusa.calendario.action.SNOOZE"
    const val ACTION_DISMISS = "com.zirakusa.calendario.action.DISMISS"
    const val EXTRA_EVENT = "event"
    const val EXTRA_DAY = "day"

    @Synchronized fun sync(context: Context, fire: Boolean = false) {
        val app = context.applicationContext
        val values = SharedValues(app)
        val settings = Settings(values)
        val events = EventStore(values).list()
        val now = LocalDateTime.now()
        val view = TimeView(ZoneId.systemDefault())
        val last = settings.reminded?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }?.takeIf { it.isBefore(now) } ?: now
        val (dueSnoozes, waiting) = Remind.splitSnoozes(Remind.parseSnoozes(settings.snoozes), now)
        if (fire) {
            if (settings.reminders) {
                Remind.due(events, last.minusSeconds(1), now, view).distinctBy { it.occurrence.event.id to it.occurrence.origin }.forEach { show(app, it.occurrence) }
                dueSnoozes.forEach { s -> events.firstOrNull { it.id == s.eventId }?.let { e -> show(app, occurrence(e, s.day)) } }
            }
            settings.snoozes = Remind.writeSnoozes(waiting)
        }
        settings.reminded = now.toString()
        val manager = app.getSystemService(AlarmManager::class.java) ?: return
        val pending = PendingIntent.getBroadcast(app, 0, Intent(app, ReminderReceiver::class.java).setAction(ACTION_REMIND),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val snoozes = Remind.parseSnoozes(settings.snoozes)
        // A snooze already due (the alarm was missed) fires at once.
        val next = if (settings.reminders) (Remind.next(events, now, snoozes, view) ?: snoozes.minOfOrNull { it.at })?.let { maxOf(it, now.plusSeconds(1)) } else null
        HomeWidgets.update(app)
        if (next == null) { manager.cancel(pending); return }
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !manager.canScheduleExactAlarms()) manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        else manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
    }

    /** «Posponer»: the reminder of [eventId] for its time of [day] comes back in ten minutes. */
    fun snooze(context: Context, eventId: Long, day: LocalDate) {
        val settings = Settings(SharedValues(context))
        settings.snoozes = Remind.writeSnoozes(Remind.snooze(Remind.parseSnoozes(settings.snoozes), eventId, day, LocalDateTime.now()))
        dismiss(context, eventId, day)
        sync(context)
    }

    fun dismiss(context: Context, eventId: Long, day: LocalDate) {
        context.getSystemService(NotificationManager::class.java)?.cancel(notificationId(eventId, day))
    }

    fun notificationId(eventId: Long, day: LocalDate) = (eventId * 31 + day.toEpochDay()).toInt()

    /** The time of [e] whose series day is [day], in the phone's zone. */
    fun occurrence(e: Event, day: LocalDate): Occurrence {
        val at = Series.at(e, day); val zone = ZoneId.systemDefault(); val own = if (e.allDay) zone else e.zoneOr(zone)
        return Occurrence(e, Zones.shift(at.start, own, zone), Zones.shift(at.end, own, zone), day)
    }

    private fun channels(context: Context, manager: NotificationManager) {
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.channel_reminders), NotificationManager.IMPORTANCE_HIGH))
        manager.createNotificationChannel(NotificationChannel(ALARM_CHANNEL, context.getString(R.string.channel_alarms), NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            enableVibration(true)
        })
    }

    fun whenText(o: Occurrence): String = if (o.event.allDay) DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).format(o.day)
        else DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).format(o.start)

    private fun show(context: Context, o: Occurrence) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        channels(context, manager)
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val id = notificationId(o.event.id, o.origin)
        val open = PendingIntent.getActivity(context, id, Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_DATE, o.day.toString()), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun action(name: String, code: Int) = PendingIntent.getBroadcast(context, id * 4 + code, Intent(context, ReminderReceiver::class.java).setAction(name)
            .putExtra(EXTRA_EVENT, o.event.id).putExtra(EXTRA_DAY, o.origin.toString()), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val text = listOf(whenText(o), o.event.location).filter { it.isNotBlank() }.joinToString(" · ")
        val title = o.event.title.ifBlank { context.getString(R.string.no_title) }
        val n = NotificationCompat.Builder(context, if (o.event.alarm) ALARM_CHANNEL else CHANNEL).setSmallIcon(R.drawable.ic_stat_event)
            .setContentTitle(title).setContentText(text).setSubText(if (o.event.byArka) context.getString(R.string.made_by_arka) else null).setPriority(NotificationCompat.PRIORITY_HIGH).setContentIntent(open)
            .addAction(0, context.getString(R.string.snooze), action(ACTION_SNOOZE, 1))
        if (o.event.alarm) {
            // «Estilo: alarma»: over the lock screen, with sound, until stopped or snoozed (Android may show it as a banner instead).
            val screen = PendingIntent.getActivity(context, id, Intent(context, AlarmActivity::class.java).putExtra(EXTRA_EVENT, o.event.id)
                .putExtra(EXTRA_DAY, o.origin.toString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            n.setCategory(NotificationCompat.CATEGORY_ALARM).setFullScreenIntent(screen, true).setOngoing(true).setTimeoutAfter(AlarmActivity.RING_MILLIS)
                .addAction(0, context.getString(R.string.stop), action(ACTION_DISMISS, 2))
        } else n.setCategory(NotificationCompat.CATEGORY_EVENT).setAutoCancel(true)
        runCatching { manager.notify(id, n.build()) }
    }
}

/** A reminder is due: show it and set the next. «Posponer» and «Detener» from the notification. The clock changed or the phone started: plan again. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val day = intent.getStringExtra(Reminders.EXTRA_DAY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val event = intent.getLongExtra(Reminders.EXTRA_EVENT, -1)
        when (intent.action) {
            Reminders.ACTION_SNOOZE -> if (day != null) Reminders.snooze(context, event, day)
            Reminders.ACTION_DISMISS -> if (day != null) Reminders.dismiss(context, event, day)
            else -> Reminders.sync(context, fire = intent.action == Reminders.ACTION_REMIND)
        }
    }
}

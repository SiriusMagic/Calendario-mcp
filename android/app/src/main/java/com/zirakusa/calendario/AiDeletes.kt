package com.zirakusa.calendario

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.zirakusa.calendario.data.Deletions
import com.zirakusa.calendario.data.Event
import com.zirakusa.calendario.data.EventStore
import com.zirakusa.calendario.data.PendingDelete
import com.zirakusa.calendario.data.Scope
import com.zirakusa.calendario.data.Series
import com.zirakusa.calendario.data.Settings
import com.zirakusa.calendario.data.SharedValues
import com.zirakusa.calendario.data.Writes
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * The AI never deletes by itself: `calendar_event_delete` only asks. The ask waits (a day at most) for the person to
 * say «Borrar» on the phone: in a notification, or in Calendario when it opens.
 */
object AiDeletes {
    private const val CHANNEL = "ai_deletes"
    const val ACTION_CONFIRM = "com.zirakusa.calendario.action.DELETE_CONFIRM"
    const val ACTION_REFUSE = "com.zirakusa.calendario.action.DELETE_REFUSE"
    const val EXTRA_KEY = "key"
    /** Called on the main thread when the asks changed (Calendario shows them). */
    var onChanged: () -> Unit = {}

    fun pending(context: Context): List<PendingDelete> = Deletions.parse(Settings(SharedValues(context)).pendingDeletes, LocalDateTime.now())

    @Synchronized fun ask(context: Context, e: Event, day: LocalDate?, scope: Scope): PendingDelete {
        val settings = Settings(SharedValues(context))
        val (list, ask) = Deletions.ask(pending(context), e, day, scope, LocalDateTime.now())
        settings.pendingDeletes = Deletions.write(list)
        notify(context, ask)
        android.os.Handler(android.os.Looper.getMainLooper()).post { onChanged() }
        return ask
    }

    /** «Borrar» (true) or «No borrar»: the ask goes away either way. Returns whether something was deleted. */
    @Synchronized fun answer(context: Context, key: Int, yes: Boolean): Boolean {
        val settings = Settings(SharedValues(context))
        val list = pending(context)
        val ask = list.firstOrNull { it.key == key } ?: return false
        settings.pendingDeletes = Deletions.write(list - ask)
        context.getSystemService(NotificationManager::class.java)?.cancel(notificationId(key))
        if (!yes) return false
        val store = EventStore(SharedValues(context)); val phone = SystemCalendar(context)
        val e = Writes.find(ask.eventId, store, phone) ?: return false
        Writes.apply(Series.delete(e, ask.day ?: e.firstDay, ask.scope), store, phone)
        Reminders.sync(context)
        return true
    }

    private fun notificationId(key: Int) = 900_000 + key

    private fun notify(context: Context, ask: PendingDelete) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.channel_ai_deletes), NotificationManager.IMPORTANCE_HIGH))
        fun action(name: String, code: Int) = PendingIntent.getBroadcast(context, ask.key * 2 + code, Intent(context, AiDeleteReceiver::class.java)
            .setAction(name).putExtra(EXTRA_KEY, ask.key), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(context, notificationId(ask.key), Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val title = ask.title.ifBlank { context.getString(R.string.no_title) }
        val n = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_event)
            .setContentTitle(context.getString(R.string.ai_delete_title))
            .setContentText(context.getString(R.string.ai_delete_text, title, scopeText(context, ask)))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_REMINDER).setContentIntent(open)
            .addAction(0, context.getString(R.string.delete), action(ACTION_CONFIRM, 0))
            .addAction(0, context.getString(R.string.ai_delete_no), action(ACTION_REFUSE, 1)).build()
        runCatching { manager.notify(notificationId(ask.key), n) }
    }

    fun scopeText(context: Context, ask: PendingDelete): String = context.getString(when (ask.scope) {
        Scope.THIS -> R.string.scope_this; Scope.FOLLOWING -> R.string.scope_following; Scope.ALL -> R.string.scope_all
    })
}

/** «Borrar» / «No borrar» from the notification of an AI's ask. */
class AiDeleteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getIntExtra(AiDeletes.EXTRA_KEY, -1)
        AiDeletes.answer(context, key, intent.action == AiDeletes.ACTION_CONFIRM)
        android.os.Handler(android.os.Looper.getMainLooper()).post { AiDeletes.onChanged() }
    }
}

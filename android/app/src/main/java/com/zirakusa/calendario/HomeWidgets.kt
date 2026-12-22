package com.zirakusa.calendario

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import com.zirakusa.calendario.data.Calendar
import com.zirakusa.calendario.data.Calendars
import com.zirakusa.calendario.data.EventStore
import com.zirakusa.calendario.data.Occurrence
import com.zirakusa.calendario.data.EventColors
import com.zirakusa.calendario.data.Settings
import com.zirakusa.calendario.data.SharedValues
import com.zirakusa.calendario.data.TimeView
import com.zirakusa.calendario.data.Widgets
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/**
 * The two home screen widgets: «Próximos» (weekday, date and the next events; opens the Agenda) and «Hoy» (small:
 * today's events and «+N»; opens today). Redrawn after every change, when the clock, zone or language change, and
 * every half hour.
 */
object HomeWidgets {
    private const val LIST_ROWS = 6
    private const val TODAY_ROWS = 3

    fun update(context: Context) {
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app) ?: return
        val list = manager.getAppWidgetIds(ComponentName(app, ListWidget::class.java))
        val today = manager.getAppWidgetIds(ComponentName(app, TodayWidget::class.java))
        if (list.isEmpty() && today.isEmpty()) return
        val values = SharedValues(app); val settings = Settings(values)
        val zone = ZoneId.systemDefault(); val now = LocalDateTime.now(zone); val day = now.toLocalDate()
        val hidden = settings.hidden
        val phone = SystemCalendar(app)
        val view = TimeView(zone)
        val occ = (Calendar.between(EventStore(values).list().filter { Calendars.of(it) !in hidden }, day, day.plusDays(30), view) +
            phone.between(day, day.plusDays(30), view).filter { Calendars.of(it.event) !in hidden }).sortedWith(compareBy({ it.day }, { !it.event.allDay }, { it.start }))
        val colors = phone.calendars().associate { it.id to it.color }
        val color = { o: Occurrence -> o.event.color ?: settings.color(Calendars.of(o.event)) ?: when {
            o.event.isSystem -> colors[o.event.calendar] ?: EventColors.LOCAL
            o.event.kind == com.zirakusa.calendario.data.Kind.IMPORTANT -> EventColors.IMPORTANT
            else -> EventColors.LOCAL
        } }
        val locale = app.resources.configuration.locales[0]
        list.forEach { id ->
            val v = RemoteViews(app.packageName, R.layout.widget_list)
            v.setTextViewText(R.id.weekday, day.dayOfWeek.getDisplayName(TextStyle.FULL, locale).replaceFirstChar { it.titlecase(locale) })
            v.setTextViewText(R.id.date, DateTimeFormatter.ofPattern(if (locale.language == "es") "d 'de' MMMM" else "MMMM d", locale).format(day))
            val rows = Widgets.upcoming(occ, now, LIST_ROWS)
            fill(app, v, rows, color) { o -> (if (o.day != day) DateTimeFormatter.ofPattern("EEE d", locale).format(o.day).replace(".", "") + " · " else "") + line(app, o, day) }
            v.setViewVisibility(R.id.empty, if (rows.isEmpty()) View.VISIBLE else View.GONE)
            v.setOnClickPendingIntent(R.id.root, open(app, MainActivity.ACTION_AGENDA, 1))
            manager.updateAppWidget(id, v)
        }
        today.forEach { id ->
            val v = RemoteViews(app.packageName, R.layout.widget_today)
            v.setTextViewText(R.id.date, DateTimeFormatter.ofPattern("EEE d MMM", locale).format(day).replace(".", "").replaceFirstChar { it.titlecase(locale) })
            val (rows, more) = Widgets.today(occ, day, TODAY_ROWS)
            fill(app, v, rows, color) { line(app, it, day) }
            v.setViewVisibility(R.id.empty, if (rows.isEmpty()) View.VISIBLE else View.GONE)
            v.setTextViewText(R.id.more, if (more > 0) app.resources.getQuantityString(R.plurals.widget_more, more, more) else "")
            v.setViewVisibility(R.id.more, if (more > 0) View.VISIBLE else View.GONE)
            v.setOnClickPendingIntent(R.id.root, open(app, MainActivity.ACTION_TODAY, 2))
            manager.updateAppWidget(id, v)
        }
    }

    private fun fill(app: Context, v: RemoteViews, rows: List<Occurrence>, color: (Occurrence) -> Int, text: (Occurrence) -> String) {
        v.removeAllViews(R.id.rows)
        rows.forEach { o ->
            val row = RemoteViews(app.packageName, R.layout.widget_row)
            row.setTextViewText(R.id.text, text(o))
            row.setTextColor(R.id.dot, color(o))
            v.addView(R.id.rows, row)
        }
    }

    private fun line(app: Context, o: Occurrence, day: LocalDate): String {
        val title = o.event.title.ifBlank { app.getString(R.string.no_title) }
        if (o.event.allDay || o.day != day && o.day.isBefore(day)) return app.getString(R.string.all_day) + " · " + title
        val t = o.start
        val time = if (DateFormat.is24HourFormat(app)) "%02d:%02d".format(t.hour, t.minute)
            else "%d:%02d %s".format((t.hour % 12).let { if (it == 0) 12 else it }, t.minute, app.getString(if (t.hour < 12) R.string.am else R.string.pm))
        return "$time  $title"
    }

    private fun open(app: Context, action: String, code: Int) = PendingIntent.getActivity(app, code,
        Intent(app, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

/** «Próximos» (3×3, resizable). */
class ListWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = HomeWidgets.update(context)
}

/** «Hoy» (2×2). */
class TodayWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = HomeWidgets.update(context)
}

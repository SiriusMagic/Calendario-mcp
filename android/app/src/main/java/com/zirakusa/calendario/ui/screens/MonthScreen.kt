package com.zirakusa.calendario.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.calendario.R
import com.zirakusa.calendario.data.Calendar
import com.zirakusa.calendario.data.Calendars
import com.zirakusa.calendario.ui.CalState
import com.zirakusa.calendario.ui.theme.CalColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** «Mes»: the month's grid (swipe for the next or previous), then the chosen day's line, holiday and events. */
@Composable fun MonthScreen(state: CalState) = Column {
    val l = locale()
    Title(monthName(state.month.month, l), state.month.year.toString())
    Column(Modifier.swipe(state::shiftMonth)) {
        WeekdayRow(state)
        val month = state.month
        val occ = state.between(month.atDay(1), month.atEndOfMonth())
        // The first colour of each day (its dot), holidays in theirs.
        val dots = HashMap<LocalDate, Color>()
        occ.forEach { o -> (0..ChronoUnit.DAYS.between(o.day, o.lastDay)).forEach { dots.putIfAbsent(o.day.plusDays(it), barColor(state, o)) } }
        val holidayColor = Color(state.calendarColor(Calendars.HOLIDAYS))
        state.holidaysBetween(month.atDay(1), month.atEndOfMonth()).forEach { dots.putIfAbsent(it.first, holidayColor) }
        Calendar.weeks(month, state.firstDay).forEach { week ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.weekNumbers) Text(Calendar.weekNumber(week.firstNotNullOf { it }, state.firstDay).toString(), Modifier.width(24.dp),
                    fontSize = 11.sp, color = CalColors.Muted, textAlign = TextAlign.Center)
                week.forEach { day -> DayCell(day, state, day?.let { dots[it] }, Modifier.weight(1f)) }
            }
        }
    }
    val line = listOfNotNull(dayLine(state.selected, l) + if (state.selected == state.now) ", ${stringResource(R.string.today_lower)}" else "",
        if (state.weekNumbers) stringResource(R.string.week_n, Calendar.weekNumber(state.selected, state.firstDay)) else null).joinToString(" · ")
    Text(line, Modifier.padding(start = 28.dp, top = 16.dp), color = CalColors.Muted, fontSize = 17.sp)
    altLine(state.altCalendar, state.hijriAdjust, state.selected)?.let { Text(it, Modifier.padding(start = 28.dp, end = 20.dp, top = 2.dp), color = CalColors.Muted, fontSize = 14.sp) }
    Box(Modifier.padding(top = 8.dp))
    DayList(state, state.selected)
}

/** «lun mar mié…» in the phone's order, the weekend dimmed, over a thin line. */
@Composable fun WeekdayRow(state: CalState) {
    val l = locale()
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (state.weekNumbers) Box(Modifier.width(24.dp))
        Calendar.week(state.selected, state.firstDay).forEach { d ->
            Text(dayShort(d.dayOfWeek, l), Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 15.sp,
                color = if (weekend(d.dayOfWeek)) CalColors.Muted else CalColors.Text)
        }
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = CalColors.Chip)
}

fun weekend(d: DayOfWeek) = d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY

/**
 * One day: its number (today in a filled accent circle, the chosen day in grey), the lunar or Islamic line under it when
 * chosen in Ajustes, and a dot in the colour of its first event. A long press opens «Nuevo evento» for that day.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun DayCell(day: LocalDate?, state: CalState, dot: Color?, modifier: Modifier, height: Int = 64) {
    val sub = day?.let { altSubtitle(state.altCalendar, state.hijriAdjust, it) }
    Column(modifier.height((if (sub != null) height + 14 else height).dp)
        .then(if (day != null) Modifier.combinedClickable(onLongClick = { state.select(day); state.quickDay = day }) { state.select(day) } else Modifier)
        .semantics { if (day != null) contentDescription = day.toString() }, horizontalAlignment = Alignment.CenterHorizontally) {
        if (day == null) return@Column
        val today = day == state.now; val chosen = day == state.selected
        Box(Modifier.padding(top = 6.dp).size(42.dp).clip(CircleShape).background(when {
            today -> CalColors.Accent; chosen -> CalColors.Chip; else -> Color.Transparent }), contentAlignment = Alignment.Center) {
            Text(day.dayOfMonth.toString(), fontSize = 21.sp, color = when {
                today -> CalColors.OnAccent; weekend(day.dayOfWeek) -> CalColors.Muted; else -> CalColors.Text })
        }
        if (sub != null) Text(sub, fontSize = 10.sp, color = CalColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        if (dot != null) Box(Modifier.padding(top = 3.dp).size(5.dp).clip(CircleShape).background(dot))
    }
}

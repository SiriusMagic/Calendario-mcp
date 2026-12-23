package com.zirakusa.calendario.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.calendario.R
import com.zirakusa.calendario.data.Holiday
import com.zirakusa.calendario.data.Kind
import com.zirakusa.calendario.data.Occurrence
import com.zirakusa.calendario.ui.CalState
import com.zirakusa.calendario.ui.theme.CalColors
import java.time.LocalDate

/** «Días importantes» violet and holidays amber by default (each calendar's colour can be changed in «Calendarios a mostrar»). */
val Violet = Color(0xFFC77DFF)
val Amber = Color(0xFFF2B36B)
/** The colour of an occurrence: its own, else its calendar's. */
fun barColor(state: CalState, o: Occurrence) = Color(state.colorOf(o.event))

/** One event: the coloured bar, its title and when (or that it is a «Día importante»); «día 2 de 3» on long ones; its place. */
@Composable fun EventRow(o: Occurrence, h24: Boolean, color: Color, day: LocalDate = o.day, onClick: () -> Unit) {
    val part = o.dayOf(day)?.let { (n, total) -> " · " + stringResource(R.string.day_of, n, total) } ?: ""
    val sub = (if (o.event.kind == Kind.IMPORTANT) stringResource(R.string.important_day) else spanText(o, h24, day)) + part +
        (if (o.event.location.isNotBlank()) " · ${o.event.location}" else "") + if (o.event.byArka) " · " + stringResource(R.string.by_arka) else ""
    Line(color, eventTitle(o.event), sub, if (o.event.kind == Kind.IMPORTANT) Icons.Outlined.Cake else Icons.Outlined.Schedule, onClick)
}

@Composable fun HolidayRow(h: Holiday, color: Color = Amber) = Line(color, holidayName(h), stringResource(R.string.holidays_ecuador), Icons.Outlined.Bookmark, null)

@Composable private fun Line(bar: Color, title: String, sub: String, icon: ImageVector, onClick: (() -> Unit)?) =
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 10.dp)) {
        Box(Modifier.width(3.dp).height(52.dp).clip(RoundedCornerShape(2.dp)).background(bar))
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, fontSize = 19.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(16.dp), tint = CalColors.Muted)
                Text(sub, Modifier.padding(start = 6.dp), color = CalColors.Muted, fontSize = 15.sp, maxLines = 2)
            }
        }
    }

/** A day's holiday and events, or «No hay eventos para mostrar» with the empty calendar picture. */
@Composable fun DayList(state: CalState, day: LocalDate) =
    Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp)) {
        val holiday = state.holidayOn(day); val items = state.on(day)
        holiday?.let { HolidayRow(it, Color(state.calendarColor(com.zirakusa.calendario.data.Calendars.HOLIDAYS))) }
        items.forEach { o -> EventRow(o, state.h24, barColor(state, o), day) { state.edit(o) } }
        if (holiday == null && items.isEmpty()) Empty(stringResource(R.string.no_events))
    }

@Composable fun Empty(text: String, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth().padding(vertical = 32.dp),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
    Box(Modifier.size(96.dp).clip(CircleShape).background(CalColors.Card), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.EventAvailable, null, Modifier.size(52.dp), tint = CalColors.Muted)
    }
    Text(text, color = CalColors.Muted, fontSize = 17.sp, textAlign = TextAlign.Center)
}

/** Swipe left or right: [onSwipe] gets +1 (next) or -1 (previous). */
fun Modifier.swipe(onSwipe: (Long) -> Unit): Modifier = pointerInput(Unit) {
    var total = 0f
    detectHorizontalDragGestures(onDragStart = { total = 0f }, onDragEnd = {
        if (total < -80.dp.toPx()) onSwipe(1) else if (total > 80.dp.toPx()) onSwipe(-1)
    }) { _, dx -> total += dx }
}

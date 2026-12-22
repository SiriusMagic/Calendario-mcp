package com.zirakusa.calendario.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AlarmOn
import androidx.compose.material.icons.outlined.KeyboardDoubleArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.calendario.R
import com.zirakusa.calendario.ui.theme.CalColors
import kotlin.math.roundToInt

/** The alarm of an event: what and when, «Posponer 10 min» and a handle to slide up to stop (a tap on it stops too, for TalkBack). */
@Composable fun AlarmScreen(title: String, time: String, place: String, onSnooze: () -> Unit, onStop: () -> Unit) =
    Column(Modifier.fillMaxSize().background(CalColors.Background).systemBarsPadding().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Spacer(Modifier.weight(0.6f))
        Icon(Icons.Outlined.AlarmOn, null, Modifier.size(64.dp), tint = CalColors.AccentText)
        Text(title, fontSize = 34.sp, textAlign = TextAlign.Center)
        Text(time, fontSize = 18.sp, color = CalColors.Muted, textAlign = TextAlign.Center)
        if (place.isNotBlank()) Text(place, fontSize = 18.sp, color = CalColors.Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.weight(1f))
        Text(stringResource(R.string.snooze), Modifier.clip(CircleShape).background(CalColors.Card).clickable(onClick = onSnooze)
            .padding(horizontal = 32.dp, vertical = 16.dp), fontSize = 18.sp)
        val stop = stringResource(R.string.slide_to_stop)
        var lift by remember { mutableFloatStateOf(0f) }
        Box(Modifier.fillMaxWidth().padding(top = 24.dp).offset { IntOffset(0, lift.roundToInt()) }
            .pointerInput(Unit) {
                detectVerticalDragGestures(onDragEnd = { if (lift < -120.dp.toPx()) onStop() else lift = 0f }) { _, dy -> lift = (lift + dy).coerceAtMost(0f) }
            }.clickable(onClickLabel = stop, onClick = onStop), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(CalColors.Accent), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.KeyboardDoubleArrowUp, stop, Modifier.size(36.dp), tint = CalColors.OnAccent)
                }
                Text(stop, Modifier.padding(top = 10.dp), color = CalColors.Muted, fontSize = 15.sp)
            }
        }
    }

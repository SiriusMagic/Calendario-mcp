package com.zirakusa.calendario.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.calendario.R
import com.zirakusa.calendario.data.Zones
import com.zirakusa.calendario.ui.CalState
import com.zirakusa.calendario.ui.ZoneTarget
import com.zirakusa.calendario.ui.theme.CalColors
import java.time.Instant

/** «Zona horaria»: the phone's on top, then every city and region with its offset, with search. For the event or «de casa». */
@Composable fun ZonePicker(state: CalState) {
    val target = state.zonePicker ?: return
    val done = { id: String? ->
        if (target == ZoneTarget.EVENT) state.change { it.copy(zone = id) } else state.changeHomeZone(id)
        state.zonePicker = null
    }
    Sheet(stringResource(if (target == ZoneTarget.EVENT) R.string.zone else R.string.home_zone), onBack = { state.zonePicker = null }) {
        var query by rememberSaveable { mutableStateOf("") }
        val all = remember { Zones.all() }
        val found = remember(query) { Zones.search(query, all) }
        val now = remember { Instant.now() }
        Column(Modifier.imePadding()) {
            OutlinedTextField(query, { query = it.take(40) }, Modifier.fillMaxWidth().padding(horizontal = 20.dp), singleLine = true,
                placeholder = { Text(stringResource(R.string.zone_search)) })
            LazyColumn(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                if (query.isBlank()) item { ChoiceRow(stringResource(R.string.zone_phone, zoneText(java.time.ZoneId.systemDefault().id, now)),
                    (if (target == ZoneTarget.EVENT) state.draft?.zone else state.homeZone) == null) { done(null) } }
                if (found.isEmpty()) item { Text(stringResource(R.string.zone_none_found), Modifier.padding(24.dp), color = CalColors.Muted, fontSize = 16.sp) }
                items(found, key = { it }) { id ->
                    Column(Modifier.fillMaxWidth().clickable { done(id) }.padding(horizontal = 24.dp, vertical = 12.dp)) {
                        Text(zoneText(id, now), fontSize = 17.sp)
                        Text(id.substringBeforeLast('/').replace('_', ' '), color = CalColors.Muted, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

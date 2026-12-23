# Arquitectura de Calendario

Carpeta = package (`android/app/src/main/java/com/zirakusa/calendario/`):

| Carpeta | Qué hay |
|---|---|
| `data/` | Lógica pura, con pruebas. `Event` (evento o «Día importante», todo el día, inicio y fin, `Recur` con fin `until`/`count` y días saltados, varios recordatorios y alarma, zona, color, calendario, regla del teléfono) y `EventStore` (JSON en las preferencias «calendario»); `Recurrence` (qué días empieza, la n-ésima vez, `TimeView` y `Zones`); `Calendar` (`Occurrence`, entre dos fechas en la zona que se muestra, cuadrícula, número de semana, búsqueda); `Series` (`Scope`: solo este, siguientes, todos); `Remind` (cuándo avisa, posponer 10 min); `Lunar` (lunar chino calculado, términos solares, fiestas) y `Hijri`; `Ics` (importar y exportar RFC 5545); `Secrets` y `Veil` (lo que se tapa antes de salir, y los enlaces); `Widgets` (filas de los widgets); `Phone` (`PhoneEvents`, `Writes`: guardar en Calendario o en el teléfono); `Holidays`; `Settings` (`FirstDay`, `View`, `AltCalendar`, `Calendars`, `EventColors`). |
| `ui/` | `CalState` (único dueño del estado: vista, día elegido, eventos propios y del teléfono, el que se edita, preguntas de alcance y ajustes) y `CalendarApp` (vista elegida con «Hoy» y «+», páginas encima, evento rápido y preguntas de la IA; `AppActions`), `AskDesk` (abre y decide lo que pide la IA) y `HubTold`. |
| `ui/screens/` | `Header`, `MonthScreen`, `WeekScreen`, `YearAgenda`, `EventRows`, `EventEditor` con `EditorRows` (repetición y su fin, recordatorios, calendario y color) y `EditorParts`, `ZonePicker`, `Dialogs` (alcance, evento rápido), `AskScreen` (lo que pide la IA), `CalendarsScreen`, `AlarmScreen`, `Pages`, `SettingsScreen`, `SettingsMore` y `SettingsParts`, `Wheel`, `Texts` y `Chrome`. Solo pintan y avisan. |
| `ui/theme/` | `Theme`: `ThemeMode` (Sistema, Claro, Oscuro, Negro de fábrica), `Accent` (rojo de fábrica…) y `CalColors`. |
| `mcp/` | Herramientas para Arka por IPC firmado (`HubLinkProvider` sobre `familia` › hub, `FAMILIA.md` §3; `McpMode` las responde): `CalendarTools` y `ExtraTools` (lectura `calendar_events`, `calendar_day`, `calendar_holidays`, `calendar_calendars`, `calendar_lunar_day`, `calendar_week_number`, `calendar_important_days`, `calendar_reminders_next`, `calendar_ics_export`; escritura `calendar_event_create`; solo preguntan `calendar_event_update`, `calendar_event_move`, `reminder_snooze` y `calendar_event_delete`; todo a través de `CalendarData`), `McpHandler`, `McpMode` (`LiveData`: Calendario más el teléfono, guarda, reprograma y avisa a la pantalla). |
| `Reminders.kt` | Una alarma exacta para el próximo recordatorio o pospuesto; al sonar muestra las notificaciones (o la alarma a pantalla completa) y pone la siguiente. `ReminderReceiver`: posponer, detener, arranque y cambio de hora. |
| `AlarmActivity.kt` | La alarma sobre la pantalla de bloqueo: sonido, vibración, posponer o deslizar para detener. |
| `SystemCalendar.kt` | `PhoneEvents` sobre `CalendarContract` (calendarios, instancias, recordatorios, excepciones), solo con permiso y el ajuste encendido. |
| `HomeWidgets.kt` | Widgets «Próximos eventos» y «Hoy». |
| `Summary.kt` | `SummaryLines` (líneas de hoy, pura, con prueba) y `SummaryProvider`: el resumen de familia para Inicio (`FAMILIA.md` de Inicio), solo para apps con la misma firma. |
| `MainActivity.kt` | Crea el estado, programa recordatorios, pide notificaciones y calendario, exporta e importa `.ics`, atiende widgets, accesos directos y «añadir evento» de otras apps, e «Ir al Hub». |

Reglas:
- Texto visible en `res/values/strings.xml` (español) y `values-en`.
- Colores siempre de `CalColors` (más `Violet` para días importantes y `Amber` para feriados, en `EventRows`).
- Archivos de pantalla de unas 150 líneas como mucho; si crece, se divide.
- `ScreenshotsTest` y `NewScreensTest` usan el sábado 21 de noviembre de 2026 como hoy.
- La IA nunca cambia ni borra: lo que está en `CalendarTools.ASKING`, y un evento nuevo con un enlace (`Veil.links`), solo deja
  una pregunta (`mcp/Asks.kt`: 3 a la vez, 5 cada diez minutos, 15 minutos, un solo uso; `mcp/AskNotes.kt`: la notificación,
  que solo abre `MainActivity` con `EXTRA_ASK`). `mcp/Plan.kt` es qué haría, antes y después; `ui/AskDesk.kt` lo recalcula al
  aceptar y, si no es lo que se vio, no hace nada. `CalendarData` no tiene ninguna función para cambiar o borrar.
- Lo creado por la IA lleva `Event.byArka` y se ve en la lista, el editor, el aviso y la alarma; 40 cada diez minutos.
- Un evento que se repite solo cambia, se mueve o se borra por MCP con `scope` explícito.
- Todo texto que sale a Arka o a Inicio pasa por `data/Veil.kt`; la búsqueda de la IA mira el texto ya tapado.
- `MainActivity.open`: cualquier app puede mandar esos intents, así que solo abren pantallas y nunca pisan lo que se escribe
  (`AsksTest`).
- Un `.ics` (de Ajustes o de otra app) solo se lee: `CalState.pendingImport` espera a «Importar» (`ImportTest`).
- `app/src/main/assets/familia/privacy_*.md` sustituye la privacidad común de `familia` con lo propio de Calendario.

## Ajustes compartidos (módulo `familia/`)
`android/familia` trae los Ajustes que toda la familia copia de Stone: Temas y personalización (`LookPage`: vista previa,
tema, acento con «Mío», tamaño de letra, icono), Pantalla inmersiva, Idioma, Conexión IPC con Gateway Hub, Opiniones y sugerencias (con
«Agitar para reportar» y captura) y «Sobre Calendario». El tema de la app lo envuelve con `FamiliaHost` y le pasa sus colores;
Ajustes pinta `FamiliaSettingsRows` y abre `FamiliaPageScreen`. **No se edita aquí**: el original vive en Inicio
(`laucher-mcp/android/familia`) y se copia con `python3 tools/sync_familia.py`. Sus pruebas corren con
`:app:testDebugUnitTest`.

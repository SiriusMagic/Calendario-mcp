# Calendario (calendario MCP): reglas para agentes

- Lee `ARQUITECTURA.md` y abre solo los archivos que necesites.
- Pruebas: `cd android && ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease` (debe pasar todo).
  Nunca desactives ni saltes una prueba. Lint sin avisos nuevos.
- Cada versión: sube `versionCode` y `versionName`, copia el APK a `android/Calendario-<versión>.apk` (borra el anterior)
  y anótalo en `CHANGELOG.md`.
- Reglas puras (repeticiones, días que cubre un evento, cuadrícula del mes, semanas, feriados de Ecuador, recordatorios,
  búsqueda) en `data/`, sin Android y con pruebas. Las pantallas solo pintan y avisan.
- Todo evento pasa por `EventStore` y, tras cada cambio, por `Reminders.sync` (también desde MCP).
- Privacidad: eventos y ajustes viven solo en el teléfono (fuera de copias). Nada sale salvo a Arka por IPC firmado (`familia` › hub, `FAMILIA.md` §3) con el interruptor que la persona enciende; sin permiso de internet.
- Cada herramienta MCP nueva lleva su prueba en `McpTest`: lista de herramientas, llamada correcta, argumentos malos y
  «no encontrado». Las que cambian algo exigen acceso de escritura (`READ_ONLY` si no).
- Prohibido: `eval`, motores de scripts, SQL concatenado.
- Firma: la de depuración del entorno, igual que Stone, Luma, Calculadora, Notas, Filem, Nivel, Reloj y Gateway Hub.
- Cada función nueva llega con **su herramienta MCP y su intención en Arka** (o el motivo de no tenerla), y se anota en el mapa: `laucher-mcp/MCP-MAPA.md` (`FAMILIA.md` §13; `python3 tools/mcp_map.py`).

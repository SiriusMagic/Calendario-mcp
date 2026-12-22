# Calendario (calendario MCP)

Calendario para Android en negro con acento rojo. Parte de la familia de Stone, Luma, Calculadora, Notas, Filem, Nivel y
Reloj: tu IA (Claude, ChatGPT…) puede **leer y crear tus eventos** por MCP.

## Estado (1.0.0)

> **Sin probar en un teléfono real**: compila y pasa las pruebas automáticas, nada más. Ver `CHANGELOG.md`.

- **Vistas:** Año, Mes, Semana y Agenda (botón del calendario arriba). Deslizar cambia de mes, semana o año; «Hoy»
  vuelve a hoy y «+» crea un evento. Mantener pulsado un día abre un **evento rápido**.
- **Mes:** hoy en rojo, el día elegido en gris, un punto del color del evento; opcionalmente, bajo cada número, el día
  **lunar chino** (con términos solares y fiestas) o el **islámico**. Debajo, el día elegido con sus eventos («día 2
  de 3» en los largos). Números de semana opcionales.
- **Nuevo / Editar:** título, todo el día, inicio y fin, **zona horaria**, repetición con **fin** (fecha o número de
  veces), **hasta 5 recordatorios** con estilo notificación o **alarma a pantalla completa**, calendario, **color**,
  ubicación y comentario. Cambiar o borrar un evento que se repite pregunta: solo este, este y los siguientes, o todos.
- **Recordatorios** a la hora exacta, también tras reiniciar, con **Posponer 10 min**.
- **Calendarios** (⋮): mostrar u ocultar y colorear los propios, Días importantes, feriados y, con permiso, los del
  teléfono (cuentas de Android, cumpleaños incluidos). Sin el permiso todo lo demás funciona.
- **Días importantes:** cumpleaños y aniversarios cada año, con los días que faltan.
- **Feriados de Ecuador** (se pueden ocultar). **Buscar** por título, lugar o comentario. **Ir a** una fecha.
- **Ajustes:** primer día de la semana, números de semana, bajo cada día, zona horaria de casa, calendarios del
  teléfono, exportar e importar `.ics` (importar siempre pregunta antes de guardar), recordatorios, borrar caducados, Conexión IPC con Gateway Hub, temas.
- **Widgets** «Próximos eventos» y «Hoy»; accesos directos Nuevo evento y Agenda; otras apps pueden pedir «añadir
  evento».
- **Herramientas para Arka (IPC firmado):** lectura `calendar_events`, `calendar_day`, `calendar_holidays`,
  `calendar_calendars`, `calendar_lunar_day`, `calendar_week_number`, `calendar_important_days`,
  `calendar_reminders_next`, `calendar_ics_export`; con escritura `calendar_event_create`, `calendar_event_update`,
  `calendar_event_move`, `reminder_snooze` (cambiar o mover uno que se repite exige decir qué veces) y
  `calendar_event_delete`, que **solo pregunta**: borra la persona en el teléfono. Crear, cambiar, mover y posponer sí
  ocurren sin tocar el teléfono, como en toda la familia, con estos límites: la conexión IPC está apagada de fábrica,
  solo responde a una app con la firma de Arka, escribir necesita un token de escritura y borrar siempre pregunta.
- **Resumen para Inicio:** la tarjeta «Hoy en tu calendario» en la pantalla «Hoy» de Inicio.
- Sin anuncios ni estadísticas; sin permiso de internet ni de contactos.

APK: [`android/Calendario-1.0.0.apk`](android/Calendario-1.0.0.apk) (`com.zirakusa.calendario`), firmado con la clave
de depuración del entorno de compilación, distinta de la de 0.8.0: **hay que desinstalar 0.8.0 antes, y con ello se
pierden los eventos, días importantes y ajustes propios de Calendario** (0.8.0 no sabe exportar: pide antes a Arka la
lista con `calendar_events` o apúntalos). No se pierden los eventos de los calendarios del teléfono. La protección del
IPC con Arka depende de esa clave. Detalles en `CHANGELOG.md`.

Licencia: Apache 2.0 ([`LICENSE`](LICENSE)).

## Compilar y probar

```bash
cd android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

## Siguiente

Ver [`ROADMAP.md`](ROADMAP.md).

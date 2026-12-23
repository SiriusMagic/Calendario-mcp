# Calendario 1.0.1: Arka propone, tú confirmas dentro de Calendario

> **No probado en un teléfono real.** Pasa las pruebas en el ordenador, con eventos inventados y ataques simulados.
>
> **Reduce el riesgo, no lo elimina.** Los códigos se reconocen por patrones: una clave que parece una frase normal, sin
> ninguna palabra que la anuncie («clave», «PIN», «código»…), o escrita de una forma no prevista, puede salir. Los enlaces de
> reuniones que ya tienes salen tal cual. Una app con permiso de **accesibilidad** puede leer la pantalla y tocar por ti, y
> una con permiso de **calendario** puede cambiar los calendarios del teléfono sin pasar por aquí: contra eso Calendario no
> puede hacer nada.

**Lo que pide la IA**
- **Cambiar, mover, eliminar un evento o posponer su aviso: todo se confirma dentro de Calendario.** Antes, cambiar, mover y
  posponer pasaban solos, y borrar se confirmaba con un botón en la notificación, que otra app con acceso a notificaciones
  podía pulsar. Ese botón ya no existe.
- Ves el evento entero, cómo está y cómo quedará, y qué veces cambia si se repite; los caracteres invisibles se ven como
  «�». Si algo cambia después de verlo, no se hace nada. Eliminar uno que se repite exige decir qué veces.
- Si está en un calendario del teléfono, avisa de que se sincroniza y de que sus invitados pueden enterarse.
- La notificación solo abre Calendario: no tiene botones que actúen ni dice qué evento es. Como mucho 3 peticiones esperando y
  5 cada diez minutos (`TOO_MANY`); caducan en 15 minutos (antes, un día). Sin notificaciones, la IA no puede pedir nada
  (`CANNOT_ASK`).
- **Crear un evento sigue siendo inmediato,** porque no pisa nada y queda solo en este teléfono: lleva la palabra «Arka», también
  en su aviso y su alarma, y como mucho son 40 cada diez minutos. **Con una dirección web o de correo dentro, también se
  confirma.** La IA no puede invitar a nadie: no hay herramienta.

**Lo que puede leer**
- **Título, lugar y comentario pasan por el detector de códigos de SMS:** claves, códigos, tarjetas y cuentas salen como
  `••••`, y la respuesta lo dice (`hidden`), también en el `.ics` que se le da a la IA. Puede tapar algo que no era secreto; en
  Calendario lo sigues viendo entero, y el `.ics` que exportas tú va completo.
- Buscar mira lo mismo que sale: probar cifras no sirve para adivinar un código. La IA no puede reescribir un texto tapado
  (`HIDDEN_TEXT`).
- Las líneas que se ven en Inicio también salen tapadas.

**Fallos corregidos**
- Otra app podía cerrar o cambiar por otro el evento que estabas escribiendo, y se perdía. Ya no.
- Otra app podía cerrar Calendario mandando una fecha absurda o un archivo `.ics` sin fin.
- El límite de 120 peticiones por minuto de Arka no llegaba a actuar.
- Se comprobó que ninguna app puede guardar, cambiar ni borrar un evento sin tu toque: «añadir evento» solo rellena el editor.

**Conexión con Arka**
- **Solo tú la enciendes, dentro de Calendario** (Ajustes › Conexión IPC con Gateway Hub). Arka solo puede pedirlo con una
  notificación que abre esa pantalla.
- **Dura 1, 7 o 30 días** (7 de fábrica). **Al actualizar queda apagada** y la app lo explica una vez. Los borrados que
  esperaban respuesta se olvidan.
- **Toda petición va firmada**, siempre. Las versiones de Arka que no firman (0.8.3 y anteriores) dejan de funcionar.

**Lo que pierdes:** un toque más para cada cambio que pida la IA (también posponer), y encender de nuevo la conexión cada
cierto tiempo. Si usas una app que pinta sobre la pantalla (un filtro de luz azul), esos toques no cuentan mientras esté encima.

# Calendario 1.0.0

> **Nada de esta versión se ha probado en un teléfono real.** Está compilada y pasa las pruebas automáticas
> (Robolectric, sin dispositivo): alarmas, notificaciones, pantalla completa, widgets, calendarios del teléfono y
> archivos `.ics` solo se han visto en pruebas. Avisa de lo que falle.

## Firma y reinstalación
Este APK está firmado con la clave de depuración de este entorno (SHA-256 `63:C0:40:4F…:86:CD`), que **no es la de
0.8.0** (`34:B8:87:16…:82:D4`). Por eso Android pedirá **desinstalar Calendario 0.8.0 una vez** antes de instalar 1.0.0.
- **Se pierden** los eventos, días importantes y ajustes propios de Calendario (viven dentro de la app). El 0.8.0 no
  sabe exportar: antes de desinstalarlo pide a Arka «lista mis eventos de este año» (`calendar_events`) o apúntalos, y
  recréalos en 1.0.0. Desde 1.0.0 puedes guardar una copia con **Ajustes › Copia de tus eventos › Exportar (.ics)**.
- **No se pierden** los eventos de los calendarios del teléfono (son de Android y sus cuentas) ni los `.ics` exportados.
- **La protección del IPC depende de esa clave:** la conexión con Arka y el resumen para Inicio usan permisos de firma,
  que solo obtienen apps firmadas con la misma clave. Al ser la clave de depuración del entorno de compilación, protege
  igual que la de cualquier app hermana compilada aquí, pero no más: quien tenga esa clave puede firmar una app que
  Android trate como de la familia.

Cada función con su frase para Arka (la IA usa la herramienta MCP entre paréntesis):

- **Varios recordatorios por evento** (hasta 5: a la hora, 5, 10, 15, 30 min, 1 y 2 h, 1 y 2 días, 1 semana; en los de
  todo el día, a las 9:00 del día o días antes). «Recuérdame la cita 1 día y 1 hora antes» (`calendar_event_create`,
  `reminders`).
- **Posponer 10 min** en la notificación y en la alarma; sigue tras reiniciar. «Pospón el aviso de la reunión»
  (`reminder_snooze`). «¿Cuál es mi próximo aviso?» (`calendar_reminders_next`).
- **Estilo de recordatorio: alarma.** Con sonido de alarma, vibración y **pantalla completa** sobre la pantalla de bloqueo;
  «Posponer 10 min» o deslizar hacia arriba para detener; se calla sola al minuto. «Ponme una alarma para la clase de
  las 8» (`calendar_event_create`, `alarm: true`). Si Android 14+ no deja la pantalla completa, el editor lo avisa y
  abre el ajuste.
- **Fin de repetición:** nunca, hasta una fecha o tras unas veces (1–999). «Clase de piano los martes hasta junio»
  (`repeat_until`), «10 sesiones de fisio» (`repeat_count`).
- **Cambiar o eliminar un evento que se repite pregunta qué cambia:** solo este, este y los siguientes, o todos. «Mueve
  solo el yoga del día 16 a las 20:00» (`calendar_event_update`, `scope: this`). Nueva herramienta
  `calendar_event_update` para cambiar cualquier campo. Para un evento que se repite, la IA **tiene que** decir el
  alcance (`scope`): sin él, la herramienta responde con error y no cambia nada.
- **Mover (posponer) un evento** a otro día u hora, con su duración. «Pasa el dentista al viernes a las 10»
  (`calendar_event_move`). En uno que se repite también exige `scope` (`this` con `from_date`, `following` o `all`); al
  mover la serie, los días saltados y el «hasta» se mueven con ella.
- **Zona horaria por evento** (buscador de ciudades y regiones) y **zona horaria de casa** en Ajustes: los eventos se
  muestran en la hora de casa. «Llamada a las 9 hora de Madrid» (`calendar_event_create`, `zone`).
- **Color por evento** (12 colores propios o el del calendario) y **color por calendario**. «Ponlo en verde»
  (`calendar_event_update`, `color`).
- **Calendarios a mostrar** (⋮ › Calendarios): mostrar u ocultar Mis eventos, Días importantes, Feriados y cada
  calendario del teléfono, y cambiar su color. «¿Qué calendarios tengo?» (`calendar_calendars`).
- **Calendarios del teléfono** (apagado de fábrica; Ajustes o Calendarios): con permiso de calendario, Calendario
  muestra los eventos de las cuentas del teléfono y puede crear, cambiar y borrar en los que se dejan escribir; los de
  solo lectura se ven sin poder cambiarse. Sin el permiso, todo lo demás funciona igual. Las cuentas y su
  sincronización son cosa de Android, no de Calendario. Las frases de arriba sirven también para esos eventos.
- **Cumpleaños de tus contactos** sin permiso de contactos: si el teléfono tiene un calendario de cumpleaños, salen en
  el mes y en Días importantes. «¿Qué cumpleaños vienen?» (`calendar_important_days`).
- **Bajo cada día: calendario lunar chino o calendario islámico** (Ajustes › Bajo cada día). El lunar se calcula en el
  teléfono (fases de la luna y del sol, 1900–2100) con el mes, el día, los 24 términos solares y las fiestas
  tradicionales; el islámico usa el de Umm al-Qura de Java, con ajuste de ±2 días. Debajo del día elegido, su línea
  completa. «¿Qué día lunar es hoy?» (`calendar_lunar_day`). El islámico no tiene herramienta: es una línea de
  pantalla y la IA puede calcularlo sola.
- **Números de semana** con el primer día elegido. «¿En qué semana estamos?» (`calendar_week_number`).
- **Evento rápido:** mantener pulsado un día abre «Nuevo evento» con título, color y calendario; «Más opciones» abre el
  editor completo. Por IA: `calendar_event_create`.
- **Varios días:** un evento largo muestra «día 2 de 3» en cada día.
- **Importar y exportar `.ics`** (Ajustes › Copia de tus eventos, y abrir un `.ics` desde Archivos u otra app).
  Importar **siempre pregunta** «¿Importar N eventos de archivo.ics?» con los primeros eventos, y no guarda nada hasta
  «Importar». Lo que Calendario no sabe repetir se importa como un solo evento y lo dice. «Hazme una copia de mi calendario» (`calendar_ics_export`).
  Importar no tiene herramienta: lo elige la persona con el selector de archivos de Android.
- **Widgets:** «Próximos eventos» (lista) y «Hoy» (compacto, con «+N más»). **Accesos directos** al mantener el icono:
  Nuevo evento y Agenda. Sin herramienta MCP: son cosas de la pantalla de inicio.
- **Otras apps** pueden pedir «añadir evento» (se abre el editor relleno, guarda la persona) y abrir un día o un evento
  del teléfono. Sin herramienta MCP: lo piden otras apps, no la IA.
- **La IA ya no borra sola.** `calendar_event_delete` deja una pregunta: notificación «Arka pidió borrar…» con
  «Borrar» / «No borrar», y la misma pregunta al abrir Calendario. Caduca en un día. «Borra el dentista del jueves».
- **Herramientas nuevas:** `calendar_calendars`, `calendar_lunar_day`, `calendar_week_number`,
  `calendar_important_days`, `calendar_reminders_next`, `calendar_ics_export` (lectura); `calendar_event_update`,
  `reminder_snooze` (escritura), y `calendar_event_move` (ya existía sin anunciarse; ahora exige `scope` en los que se
  repiten). Crear y cambiar aceptan `reminders`, `alarm`, `repeat_until`, `repeat_count`, `zone`
  y `color`. Siguen llegando solo a Arka por IPC firmado.
- **Borrar todos los eventos caducados:** su texto ahora dice lo que hace: borra los eventos de una sola vez ya
  terminados y las repeticiones que llegaron a su fin; las que siguen repitiéndose y los días importantes se quedan.
- **También:** Días importantes vacío dice qué va ahí y trae «Añadir día importante»; Buscar sin escribir explica qué
  se puede buscar; en el editor, si el fin queda antes del inicio, lo dice debajo de «Fin».

**Sin herramienta MCP, con el motivo:**
- **Zona horaria de casa:** es cómo la persona ve su calendario; la IA ya recibe las horas en esa zona y puede dar
  `zone` a cada evento.
- **Color y visibilidad de cada calendario:** son preferencias de pantalla; la IA las lee en `calendar_calendars` (con
  `shown` y `color`) pero no las cambia, para que no oculte calendarios a la persona.
- **«Día n de m»:** es una etiqueta de pantalla; la IA tiene el inicio y el fin de cada evento.
- **Días importantes vacío, Buscar sin escribir y el aviso de fin antes del inicio:** son textos de ayuda de la
  pantalla. La IA tiene `calendar_important_days`, `calendar_events` con `query`, y las herramientas de crear y cambiar
  rechazan un fin antes del inicio con `BAD_ARGUMENT`.
- **Ir a una fecha** y las **vistas Año, Mes, Semana y Agenda:** son formas de mirar la pantalla; la IA consulta
  cualquier fecha o rango con `calendar_day` y `calendar_events`.
- **Borrar todos los eventos caducados:** borra muchos eventos de una vez, y la IA nunca borra sin el «Borrar» de la
  persona en el teléfono; queda solo en Ajustes.
- **Ajustes** (Temas, Pantalla inmersiva, Idioma, Opiniones y sugerencias, Agitar para reportar, Sobre Calendario,
  primer día de la semana, línea bajo cada día, interruptor de Recordatorios): son preferencias de la persona sobre su
  propia pantalla y sus avisos, y la IA no las cambia. El primer día de la semana se lee en `calendar_week_number`
  (`first_day`), y el día lunar en `calendar_lunar_day`.

**Qué puede hacer Arka sin que toques nada:** crear, cambiar, mover eventos y posponer avisos por IPC se acepta como
diseño de la familia, con estos límites: la conexión IPC con Gateway Hub está **apagada de fábrica**; solo responde a
una app con **la firma de Arka**; las escrituras necesitan un **token de escritura**; y **borrar siempre pregunta** en el
teléfono (el código de las herramientas ni siquiera tiene una forma de borrar).

**Permisos nuevos y por qué:**
- `READ_CALENDAR` / `WRITE_CALENDAR`: solo si enciendes «Calendarios del teléfono»; se piden en ese momento con una
  explicación. Sin ellos la app funciona entera.
- `USE_FULL_SCREEN_INTENT`: solo para el estilo «Alarma», que debe verse aunque el teléfono esté bloqueado (como un
  despertador). Los recordatorios normales siguen siendo notificaciones.
- `VIBRATE`: la vibración de la alarma.
- Las **alarmas exactas** (`USE_EXACT_ALARM`, y `SCHEDULE_EXACT_ALARM` hasta Android 12) ya estaban: un recordatorio que
  llega minutos tarde no sirve, y ahora además las alarmas y «Posponer 10 min» dependen de ellas.
- Sigue **sin permiso de internet** ni de contactos.

# Calendario 0.8.0: conexión IPC con Gateway Hub

- **Sin Modo MCP, relay ni tokens:** las herramientas de Calendario solo llegan a **Arka (Gateway Hub)** por IPC nativo de
  Android firmado (`FAMILIA.md` §3): solo el paquete oficial de Arka con la misma firma, cada petición firmada con
  HMAC-SHA256 por sesión y sin puertos ni enlace público.
- **Ajustes › «Conexión IPC con Gateway Hub»:** un interruptor (apagado de fábrica), «Ir al Hub» y las últimas llamadas
  (cuándo, qué herramienta, resultado; nunca argumentos ni respuestas). Si Arka deja de llegar a Calendario, enciéndelo.
- Se borran del teléfono el token y la clave del relay que guardaba la versión anterior.
- **Sin permiso de internet:** Calendario ya no lo necesita.

# Calendario 0.7.0

- **Historial de accesos del Modo MCP:** cada petición que llega por el enlace público, o desde otra app del
  teléfono, queda anotada: cuándo, desde qué dirección, la respuesta (401 token equivocado, 429 demasiadas…) y qué
  herramienta se pidió; nunca el token ni los argumentos. Las últimas 200, solo en el teléfono y fuera de copias.
  Solo Arka (misma firma) lo lee y lo muestra en MCP › Puertos, con aviso si alguien insiste. Esta app no abre
  ningún puerto: solo el hub, con su token, llega a ella por el relay.

# Calendario 0.6.0

- **Ajustes de Stone, compartidos por toda la familia** (módulo `familia`, el mismo código en todas las apps): Ajustes
  suma **Personalización** (Temas y personalización, **Pantalla inmersiva**, Idioma), **Sistema** (Modo MCP, que abre Arka) y **Ayuda y
  acerca de Calendario** (**Opiniones y sugerencias**, **Sobre Calendario**).
- **Temas y personalización** en su propia página, como en Stone: vista previa en vivo, tema, color de acento con la
  paleta y el mezclador **«Mío»** (cualquier color), **tamaño de letra**, icono de la app y «Restablecer personalización».
- **Nueva: Pantalla inmersiva**: oculta las barras del sistema en toda la app (apagada de fábrica). Android las muestra
  un instante al deslizar desde el borde.
- **Nuevo: Idioma** dentro de la app (Español o English); se abre de nuevo en el elegido.
- **Nueva: Opiniones y sugerencias** (de Stone): reportar error (con categoría), sugerir función o enviar opinión, hasta
  4 capturas y, si quieres, versión, Android y pantalla. Nada se envía solo: eliges la app para compartirlo.
- **Nuevo: Agitar para reportar** (encendido de fábrica, se apaga en Opiniones y sugerencias): una sacudida deliberada
  abre «Reportar error» con la captura de lo que estabas viendo ya adjunta (queda en la memoria temporal de la app).
- **Nueva: Sobre Calendario**: icono, versión, Calificarnos (GitHub), Política de privacidad, Términos de servicio y Licencias
  de código abierto.


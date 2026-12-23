# Hoja de ruta

## Pendiente (se puede hacer sin internet)
- Probar en un teléfono real lo de 1.0.1 (notificaciones de lo que pide Arka, su confirmación y la conexión que caduca) y lo de 1.0.0: alarmas a pantalla completa, posponer, widgets, calendarios del teléfono, `.ics`.
- Feriados de Ecuador trasladados por decreto (hoy se calculan con las reglas fijas).
- Repeticiones complejas propias («el segundo martes», «cada 3 días», días sueltos de la semana): hoy solo se
  conservan tal cual si vienen de un calendario del teléfono o de un `.ics` (en este caso, como evento único).
- Horario de clases escrito a mano y su widget.
- Otros calendarios bajo cada día (budista, etíope, japonés, hebreo, persa, indio…): el lunar chino y el islámico ya
  están.
- Widget del mes.

## Diferencia declarada
- **«Borrar todos los eventos caducados» no toca las series que se repiten** mientras les queden veces por delante (aunque sus
  primeras veces ya pasaran): solo borra eventos sueltos ya terminados y series que terminaron del todo. Quitar las
  veces pasadas de una serie cambiaría su primer día y su cuenta de veces; se deja así a propósito.

## Fuera, con el motivo
- **Estado de sincronización de las cuentas:** cuándo sincronizó por última vez cada cuenta y su error son cosa de
  Android y de la app de cada cuenta; Calendario no tiene una forma fiable y local de leerlo. Sin alternativa honesta.
- **Feriados descargados de otros países, tiempo, suscripciones a calendarios por enlace:** necesitan internet y
  Calendario no tiene ese permiso.
- **Cuenta propia, sincronización en la nube, invitados:** sin cuentas ni servidores. Para sincronizar, usa
  «Calendarios del teléfono» con las cuentas que ya tiene Android.
- **Horario de clases a partir de una foto con IA:** necesita un servicio externo.
- **Cuenta del fabricante, widget de pantalla siempre encendida, ajustes de plegables, búsqueda del sistema y copia
  del sistema:** dependen de servicios del fabricante o de Android que no son de Calendario. Los eventos quedan fuera
  de las copias de Android a propósito (privacidad); la copia es «Exportar (.ics)».

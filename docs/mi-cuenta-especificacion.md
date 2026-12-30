# «Mi cuenta» — especificación funcional

- **Estado:** APROBADA por el PO el 30/12/2026.
- **Origen:** `ARCH-006` del [`TECHNICAL_BACKLOG.md`](TECHNICAL_BACKLOG.md); decisiones del PO del 27/11/2026.
- **Cambia:** la especificación [v0.4](hito-2a-especificacion-funcional-v0.4.md) §11 (flechas de las tarjetas), como ya se anotó allí.

## 1. Qué es

Un sitio propio de cada usuario con sesión, «Mi cuenta», donde cambia sus datos y sus preferencias sin depender del administrador.

## 2. Qué contiene

### 2.1 Cambiar la contraseña

- Se pide la contraseña actual y la nueva dos veces (P5).
- La nueva tiene al menos 8 caracteres (la misma regla que hoy al crear la cuenta).
- Si la actual no es correcta: «La contraseña actual no es correcta», junto al campo, y no cambia nada.
- Al terminar: «Contraseña cambiada. Se han cerrado tus sesiones en otros dispositivos». La sesión actual sigue abierta (P4).
- El servidor ya lo permite; falta la pantalla.

### 2.2 Cambiar el nombre visible

- Es el nombre que ven los demás (lista de miembros, cabecera).
- Obligatorio, hasta 100 caracteres (la misma regla que hoy usa el administrador).
- Al guardar se ve al momento en la propia pantalla. Los demás lo ven la próxima vez que se relea su pantalla.
- El administrador puede seguir cambiándolo desde «Administrar usuarios».
- El nombre de usuario (el de entrar) no se cambia.

### 2.3 Opciones de la interfaz

- Se guardan en el servidor con el usuario, así que le siguen en cualquier dispositivo y navegador.
- Se aplican al momento en la pantalla donde se cambian; en otras pestañas o dispositivos ya abiertos, al recargar o volver a entrar (P6).
- El ADMIN no ve la opción de flechas, porque no mueve tareas (P2).
- **Primera opción, de accesibilidad: «Mostrar flechas para mover tareas»**, desactivada por defecto.
  - **Apagada:** las tarjetas no muestran ← ↑ ↓ →. Las tareas se mueven arrastrando (o manteniendo pulsada la tarjeta en táctil).
  - **Encendida:** las tarjetas muestran las flechas como hasta ahora.
  - La opción solo decide si se ven. Quién puede usarlas lo sigue decidiendo el permiso «Mover tareas» (`TASK_MOVE`): sin él no se ven aunque la opción esté encendida.
  - Las flechas se quitan en esta misma unidad, junto con la opción. Nunca hay un momento en que no se pueda mover una tarea sin arrastrar.
  - Consecuencia ya aceptada: con la opción apagada no se mueven tareas con el teclado ni con un lector de pantalla.
- Todos los usuarios empiezan con la opción apagada, también los que ya existen.

### 2.4 Correo

- Cambiar el propio correo **no** va aquí: va con el bloque de correo (`ARCH-005`), porque hay que confirmarlo en la dirección nueva. Hasta entonces lo sigue cambiando el administrador, y «Mi cuenta» no lo muestra (P1).

## 3. Decisiones del PO (30/12/2026)

| Nº | Pregunta | Decisión |
|----|----------|----------|
| P1 | ¿Se muestra el correo en «Mi cuenta»? | **No.** Llegará con el bloque de correo (`ARCH-005`). |
| P2 | ¿El ADMIN también tiene «Mi cuenta»? | **Sí**, con contraseña y nombre. **Sin** la opción de flechas: no mueve tareas. |
| P3 | ¿Dónde va? | **Un botón con tu nombre arriba a la derecha**, en todas las pantallas con sesión (también en el tablero y en el Archivo), que abre un menú: «Mi cuenta», «Administrar usuarios» (solo ADMIN) y «Cerrar sesión». «Mi cuenta» es una página propia. |
| P4 | ¿Cambiar la contraseña cierra las otras sesiones? | **Sí**: las de otros dispositivos y navegadores; en la que la cambia sigue dentro. |
| P5 | ¿Se pide la nueva contraseña dos veces? | **Sí**: «Nueva contraseña» y «Repite la nueva contraseña»; si no coinciden, no se envía. |
| P6 | Otra pestaña o dispositivo abierto al cambiar la opción de flechas | Se pone al día **al recargar o volver a entrar**. La pestaña donde se cambia, al momento. |
| P7 | Reparto en unidades | **Una sola unidad**, servidor y pantalla juntos, con un solo PR. |

## 4. Criterios de aceptación

1. Cualquier usuario con sesión, también el ADMIN, llega a «Mi cuenta» desde el menú con su nombre en todas las pantallas con sesión; el menú tiene «Mi cuenta», «Administrar usuarios» (solo ADMIN) y «Cerrar sesión».
2. Cambia su contraseña dando la actual y la nueva dos veces; después entra con la nueva y no con la antigua. Si las dos nuevas no coinciden, no se envía.
3. Con la contraseña actual mal, no cambia nada y lo dice junto al campo.
4. Una contraseña nueva de menos de 8 caracteres no se acepta.
5. Cambia su nombre visible y se ve al momento en su cabecera; otro miembro lo ve en la lista de miembros.
6. Un nombre vacío o de más de 100 caracteres no se acepta.
7. Un usuario nuevo o existente no ve flechas en las tarjetas.
8. Al encender la opción, ve las flechas y puede mover con ellas; al apagarla, dejan de verse.
9. La opción se conserva al cerrar sesión y entrar desde otro navegador.
10. Con la opción encendida pero sin el permiso «Mover tareas» (Lector, tablero archivado), no hay flechas.
11. Nadie puede cambiar los datos ni las opciones de otro usuario desde «Mi cuenta»; el servidor lo rechaza aunque se intente a mano.
12. Funciona igual en móvil.
13. Al cambiar la contraseña, sus sesiones en otros navegadores se cierran (la siguiente petición pide entrar de nuevo) y la actual sigue abierta.
14. El ADMIN ve contraseña y nombre, pero no la opción de flechas.
15. «Mi cuenta» no muestra el correo.

## 5. Fuera de esta unidad

- Cambiar el correo (`ARCH-005`).
- Recuperar la contraseña olvidada (`ARCH-004`, bloque de correo).
- Otras opciones de la interfaz: se añadirán cuando se decidan, en el mismo sitio.
- Foto o avatar.

# Hito 3 — Alcance aproximado

- **Estado:** BORRADOR de trabajo (30/12/2026), con lo elegido por el PO. **No es una especificación aprobada.** **Sustituido por [`hito-3-especificacion-funcional-v1.0.md`](hito-3-especificacion-funcional-v1.0.md)**, que recoge todo lo de aquí con las decisiones del PO. Sirve para que el primer rediseño visual deje sitio en la tarjeta y en la ficha a lo que vendrá. Cada punto tendrá después su especificación, su diseño y sus pruebas.
- **Referencia visual del PO:** `C:\dev\ejemplos_disenho_tablero\ejemplo_detalle_tarjeta.jpg` (ficha de una tarea). Solo como idea de distribución: **todos los textos de la aplicación van en español** («Creada», «Miembros», «Fecha límite», «Comentarios»…, nunca «Created», «Members», «Due date», «Comments»).

## 1. Qué entra (elegido por el PO el 30/12/2026)

| Funcionalidad | Qué es | Dónde se ve |
|---|---|---|
| Descripción | Texto largo de la tarea. | Ficha, bajo el título. |
| Color de la tarea | Elegir el color entre una paleta. Hoy todas las tarjetas usan el mismo. | Tarjeta: **barrita lateral**. Ficha: **barrita en la parte superior**. El fondo de la tarjeta y de la ficha no se tiñe. |
| Fecha límite | Fecha y hora, con una nota corta opcional (en el ejemplo, «pendiente de entorno»). | Ficha; en la tarjeta, la fecha resumida. |
| Comentarios | Lista con autor, fecha y texto. | Ficha, en su propio apartado; en la tarjeta, su número. |
| Asignar miembros | Responsables de la tarea, elegidos entre los miembros del tablero. | Ficha y tarjeta, con sus iniciales. |
| Prioridad | Por ejemplo, baja, media y alta (los niveles se deciden al especificarla). | Ficha y tarjeta. |
| Filtros avanzados | Filtrar el tablero por persona, prioridad, fecha límite o color. | Cabecera del tablero. |

En la ficha, bajo el título, va una línea con **la columna donde está la tarea** y la fecha de creación (en el ejemplo, «pend. resp. func.» es el nombre de la columna, no una etiqueta).

## 2. Qué no entra por ahora

Etiquetas, seguir una tarea (avisos de cambios), historial de cambios, subtareas y temporizador. Se pueden retomar más adelante con su propia decisión.

## 3. Lo que necesita el primer rediseño

Aunque estas funciones lleguen después, el rediseño debe prever su sitio, sin programarlas:

- **Tarjeta del tablero:** barrita lateral de color; código y título; una fila inferior con hueco para prioridad, fecha límite, número de comentarios e iniciales de los responsables.
- **Ficha de la tarea:** barrita de color en la parte superior; código y título grandes; línea con la columna y la fecha de creación; fila de datos (color, responsables, fecha límite); descripción; apartado de comentarios.
- **Cabecera del tablero:** sitio para los filtros, junto al buscador actual.

## 4. Pendiente de decidir al especificar cada punto

- Paleta de colores y si el color tiene significado o es libre.
- Niveles de prioridad y cómo se muestran.
- Qué permiso de los 12 pide cada cambio (por ejemplo, asignar o comentar), o si hace falta uno nuevo.
- Si los comentarios se pueden editar o borrar, y por quién.
- Formato de la fecha límite y qué pasa cuando vence.
- Orden de las unidades del Hito 3.

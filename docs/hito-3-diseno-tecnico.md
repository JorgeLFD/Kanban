# Hito 3 — Diseño técnico (unidad 3-0)

- **Estado:** APROBADO por el PO el 31/12/2026, con la decisión PO-1 de §12.
- **Parte de:** [`hito-3-especificacion-funcional-v1.0.md`](hito-3-especificacion-funcional-v1.0.md) (aprobada). Respeta [`ADR-001`](ADR-001-coordinacion-por-tablero.md) (coordinación por tablero), [`ADR-002`](ADR-002-modelo-de-trabajo.md), [`ADR-003`](ADR-003-testcontainers-y-ci.md) y el diseño del 2b ([`hito-2b-diseno-tecnico.md`](hito-2b-diseno-tecnico.md)): puerta única `lockForWrite` y avisos tras el commit.
- **Marcas:** **[PO-n]** lo decidió el PO durante este diseño (§12). Lo demás es decisión técnica que no cambia lo que ve el usuario (especificación §14).

## 1. Punto de partida (código en `052719e`)

- `task` (V5, V8, V9) guarda código, título, columna, swimlane, posición y archivado. Una sola `@Version`: la suben editar código y título, mover entre columnas y reordenar (forzado con `PESSIMISTIC_FORCE_INCREMENT`); `position` y `updated_at` están fuera del bloqueo optimista (ADR-001 D2).
- Todas las escrituras empiezan con `BoardChildAccessService.lockForWrite(board, principal, permisos…)` (lock de `board_coordination`) y terminan con `finishWrite(...)`, que registra un `BoardEvent` y lo envía tras el commit.
- El aviso solo dice qué cambió (tipo, id, versión, quién). La pantalla **relee el tablero entero** con cualquier aviso (`board-page.ts`, `onBoardEvent`), salvo con una tarjeta en el aire, que relee al soltarla.
- La ficha vive dentro de `board-page.ts` (746 líneas): un solo formulario con código y título y un «Guardar» al pie. Al chocar, pide la tarea (`getTask`), la rellena con lo de la otra persona y avisa dentro (cierre del 2b).
- El Archivo (`task-archive`) lista las tareas archivadas con código, título y columna; no abre ninguna ficha.
- La plantilla ya marca los huecos del Hito 3 en la tarjeta, la cabecera y la ficha, y `--color-task` (`_tokens.scss`) es hoy el amarillo de marca para todas.
- Librerías: el servidor no tiene ningún limpiador de HTML; la pantalla, ningún editor de texto.

## 2. Datos nuevos y migraciones

Una migración por unidad, para que cada unidad se publique sola (§13 de la especificación).

**Orden de las migraciones al trabajar en paralelo (31/12/2026).** El PO decidió hacer la 3-2 (prioridad y fecha límite) y la 3-4 (comentarios) a la vez, para acortar el calendario. Para que sus migraciones no choquen, la de comentarios pasa a ser **V14** y la de responsables (3-3), **V15**: es solo un cambio de numeración y de orden, no cambia nada de lo que ve el usuario. Como la de comentarios va ahora antes, la restricción `uq_task_id_board`, que necesitan las dos tablas para su clave ajena a `task`, la crea V14 y V15 ya la encuentra hecha.

### 2.1 `V12__task_description_color.sql` (3-1)

```sql
ALTER TABLE task
    ADD COLUMN description         TEXT,
    ADD COLUMN description_version BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN title_version       BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN color               VARCHAR(16),
    ADD CONSTRAINT chk_task_description_size CHECK (description IS NULL OR char_length(description) <= 100000),
    ADD CONSTRAINT chk_task_color CHECK (color IS NULL OR color IN
        ('RED','ORANGE','YELLOW','GREEN','TEAL','BLUE','PURPLE','PINK')),
    ADD CONSTRAINT chk_task_description_version CHECK (description_version >= 0),
    ADD CONSTRAINT chk_task_title_version CHECK (title_version >= 0);
```

- `description` guarda el HTML **ya limpio** (§8). El límite de la especificación (10 000 caracteres de texto) lo comprueba el servicio; el `CHECK` es solo una barrera contra textos absurdos.
- `title_version` es la versión de «código y título» (§3).

### 2.2 `V13__task_priority_deadline.sql` (3-2)

```sql
ALTER TABLE task
    ADD COLUMN priority         VARCHAR(10) NOT NULL DEFAULT 'MEDIUM',
    ADD COLUMN due_date         DATE,
    ADD COLUMN due_at           TIMESTAMPTZ,
    ADD COLUMN due_note         VARCHAR(100),
    ADD COLUMN deadline_version BIGINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT chk_task_priority CHECK (priority IN ('LOW','MEDIUM','HIGH','URGENT')),
    ADD CONSTRAINT chk_task_due_one CHECK (due_date IS NULL OR due_at IS NULL),
    ADD CONSTRAINT chk_task_due_note CHECK (due_note IS NULL OR due_date IS NOT NULL OR due_at IS NOT NULL),
    ADD CONSTRAINT chk_task_deadline_version CHECK (deadline_version >= 0);
```

- El `DEFAULT 'MEDIUM'` deja todas las tareas existentes en «media» (criterio 4) sin un `UPDATE` aparte.
- **Fecha sin hora** → `due_date` (un día del calendario, sin zona horaria: vence al terminar ese día **en el ordenador de quien mira**). **Fecha con hora** → `due_at` (un instante; cada uno lo ve en su hora). Nunca las dos. Así no hay que guardar la zona horaria de nadie.
- La nota solo puede existir con fecha.

### 2.3 `V15__task_assignee.sql` (3-3)

Antes era V14; pasa a V15 por el orden de §2 (la 3-4 se hizo antes). La restricción `uq_task_id_board` ya la crea V14.

```sql
CREATE TABLE task_assignee (
    task_id     UUID        NOT NULL,
    board_id    UUID        NOT NULL,
    user_id     UUID        NOT NULL,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT pk_task_assignee PRIMARY KEY (task_id, user_id),
    CONSTRAINT fk_task_assignee_task FOREIGN KEY (task_id, board_id)
        REFERENCES task (id, board_id) ON DELETE CASCADE,
    CONSTRAINT fk_task_assignee_member FOREIGN KEY (board_id, user_id)
        REFERENCES board_member (board_id, user_id) ON DELETE CASCADE
);
CREATE INDEX ix_task_assignee_board ON task_assignee (board_id);
```

- **La clave ajena a `board_member` hace el trabajo de §8:** solo se puede asignar a un miembro, y al retirar a alguien o al salir él, la base borra sola sus asignaciones de todas las tareas de ese tablero, también de las archivadas, en la misma transacción que la retirada (que ya va bajo el lock del tablero). No hace falta código nuevo en `BoardMemberService` ni un trigger.
- Al eliminar una tarea, sus asignaciones se van con ella.
- Sin versión: los responsables son un conjunto y se añaden o quitan de uno en uno (§3).
- `Task` no mapea los responsables como colección (para que Hibernate no tenga una lista desfasada cuando la base borra en cascada): `TaskAssigneeRepository` con SQL propio (`INSERT … ON CONFLICT DO NOTHING`, `DELETE`, y una lectura por tablero).

### 2.4 `V14__task_comment.sql` (3-4)

Antes era V15; pasa a V14 por el orden de §2, y crea también la restricción `uq_task_id_board` (antes en la de responsables).

```sql
ALTER TABLE task ADD CONSTRAINT uq_task_id_board UNIQUE (id, board_id);

CREATE TABLE task_comment (
    id         UUID        NOT NULL,
    task_id    UUID        NOT NULL,
    board_id   UUID        NOT NULL,
    author_id  UUID        NOT NULL,
    body       TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    edited_at  TIMESTAMPTZ,
    version    BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT pk_task_comment PRIMARY KEY (id),
    CONSTRAINT fk_task_comment_task FOREIGN KEY (task_id, board_id)
        REFERENCES task (id, board_id) ON DELETE CASCADE,
    CONSTRAINT fk_task_comment_author FOREIGN KEY (author_id) REFERENCES app_user (id) ON DELETE RESTRICT,
    CONSTRAINT chk_task_comment_body CHECK (btrim(body) <> '' AND char_length(body) <= 5000),
    CONSTRAINT chk_task_comment_version CHECK (version >= 0)
);
CREATE INDEX ix_task_comment_task ON task_comment (task_id, created_at DESC);
CREATE INDEX ix_task_comment_board ON task_comment (board_id);
```

- El autor apunta a `app_user`, no a `board_member`: si sale del tablero o se desactiva, sus comentarios se quedan con su nombre (§9). Los usuarios no se borran nunca, así que `RESTRICT` no molesta.
- Borrar un comentario es un `DELETE` de verdad (§9, PO 15). Eliminar la tarea borra sus comentarios.
- `edited_at` solo se pone si el texto cambia de verdad.

### 2.5 Qué recibe la pantalla

`TaskResponse` (lista del tablero, Archivo, buscador y respuesta de cada escritura) añade:

| Campo | Unidad | Notas |
|---|---|---|
| `titleVersion`, `descriptionVersion`, `deadlineVersion` | 3-1 / 3-2 | Versiones de cada dato (§3) |
| `color` | 3-1 | `"RED"`… o `null` |
| `priority` | 3-2 | `"LOW"`, `"MEDIUM"`, `"HIGH"`, `"URGENT"` |
| `dueDate`, `dueAt`, `dueNote` | 3-2 | Como mucho uno de los dos primeros |
| `assignees` | 3-3 | `[{ userId, displayName, active }]`, por orden de asignación |
| `commentCount` | 3-4 | Número de comentarios |

- **La descripción no va en la lista**, porque la tarjeta no la muestra y se relee el tablero con cada aviso. Va en `TaskDetailResponse` (los campos de `TaskResponse` más `description`), que devuelven `GET …/tasks/{id}` y la escritura de la descripción.
- Responsables y recuentos de comentarios se leen con **una consulta más cada uno para todo el tablero**, no una por tarea.
- `version` se queda y pasa a ser solo la versión del **sitio** de la tarea (§3).

## 3. Choques solo en el mismo dato

### 3.1 Una versión por dato

| Dato (especificación §3.1) | Cómo se guarda | Versión | Si dos lo cambian a la vez |
|---|---|---|---|
| Código y título | «Guardar» | `title_version` | El segundo recibe 409 |
| Descripción | «Guardar» | `description_version` | El segundo recibe 409 |
| Fecha límite: fecha y hora | Al elegir | Sube `deadline_version` | Queda lo último que llegó |
| Fecha límite: nota | «Guardar» | Comprueba `deadline_version` | El segundo recibe 409 |
| Quitar la fecha (y la nota) | Al pulsar | Sube `deadline_version` | Queda lo último que llegó |
| Color | Al elegir | Ninguna | Queda lo último que llegó |
| Prioridad | Al elegir | Ninguna | Queda lo último que llegó |
| Responsables | Al marcar, de uno en uno | Ninguna | Se suman: añadir y quitar personas distintas no se pisa |
| Sitio: columna, swimlane, orden, archivado | Mover, archivar, restaurar | `version` (la `@Version` de siempre) | Como hoy |
| Comentarios | Aparte (§5) | La del comentario | No tocan la tarea |

- La fecha, la hora y la nota cuentan como un mismo dato (§3.1 de la especificación): si Ana cambia la fecha mientras Luis escribe la nota, a Luis le choca al guardarla.
- Todas las columnas de datos (`code`, `title`, `description`, `color`, `priority`, `due_*`) **y sus versiones** (`title_version`, `description_version`, `deadline_version`) se marcan `@OptimisticLock(excluded = true)`, como ya está `position`. Así **ningún cambio de datos sube `version`**, y ningún movimiento sube las versiones de los datos. Mover la tarea mientras otro escribe su título no le provoca un choque (criterio 9), y arrastrar una tarjeta justo después de que otro cambie su color tampoco.
- Las versiones de datos no pueden ser `@Version` (solo hay una por entidad). Las sube el propio método de la entidad (`task.changeDescription(html)` hace `descriptionVersion++` si el texto cambia). Es seguro porque toda escritura pasa antes por el lock del tablero (ADR-001 D1): leer, comparar y subir la versión ocurre con las demás escrituras del tablero en fila. Por la misma razón no hace falta `@DynamicUpdate`: la tarea se lee después del lock, así que el `UPDATE` completo que escribe Hibernate lleva los valores vigentes de las demás columnas.
- Guardar el mismo valor que ya había no sube nada ni envía aviso (como al cambiar permisos en el 2b).
- **Cambio respecto a hoy, coherente con §3.1:** hoy, cambiar el título sube `version` y un movimiento con la versión anterior da 409. Desde 3-1 ya no. Mover, archivar, restaurar y eliminar siguen comprobando `version` exactamente igual. Las pruebas actuales que esperan que editar suba `version` se ajustan en 3-1.

### 3.2 Comentar no choca con nada

Escribir, editar o borrar un comentario no modifica la fila de `task`: ni versión ni `updated_at`. Solo toca `board.updated_at` (`finishWrite`), que no es la versión del tablero. Nadie que esté editando la tarea puede recibir un 409 por un comentario.

## 4. Contratos REST de la tarea

Todas bajo `/api/boards/{boardId}/tasks/{taskId}`. Todas empiezan con `lockForWrite(boardId, principal, TASK_EDIT)` y exigen la tarea **activa**: archivada o inexistente da 404 `TASK_NOT_FOUND` (ADR-001 D3); tablero archivado, 409 `BOARD_ARCHIVED`; Lector y ADMIN, 403. Las nuevas responden 200 `TaskDetailResponse` (la tarea entera, con su descripción), que es con lo que la ficha se pone al día; el `PUT` de código y título sigue respondiendo `TaskMutationResponse`, como hoy.

| Método y ruta | Cuerpo | Unidad | Errores propios |
|---|---|---|---|
| `PUT` (ya existe) | `{ expectedVersion, code, title }`; `expectedVersion` pasa a ser `titleVersion` | 3-1 | 409 `RESOURCE_VERSION_CONFLICT`, 409 `TASK_CODE_ALREADY_EXISTS` |
| `PUT …/description` | `{ expectedVersion, description }` (HTML; vacío o `null` la quita) | 3-1 | 409 versión; 400 `VALIDATION_ERROR` si pasa de 10 000 caracteres de texto o de 100 000 en bruto |
| `PUT …/color` | `{ color }` (`null` = sin color) | 3-1 | 400 si no es de la paleta |
| `PUT …/priority` | `{ priority }` | 3-2 | 400 si falta o no existe |
| `PUT …/deadline` | `{ date }` o `{ at }`, exactamente uno | 3-2 | 400 si van los dos o ninguno. Conserva la nota |
| `DELETE …/deadline` | — | 3-2 | Quita fecha, hora y nota |
| `PUT …/deadline/note` | `{ expectedVersion, note }` (≤ 100, recortada; vacía = sin nota) | 3-2 | 409 versión; 400 sin fecha |
| `PUT …/assignees/{userId}` | — | 3-3 | 404 `MEMBER_NOT_FOUND`; 409 `MEMBER_INACTIVE`; 409 `TASK_ASSIGNEE_LIMIT` (más de 10) |
| `DELETE …/assignees/{userId}` | — | 3-3 | Quitar a quien no está no es un error |

- **Código de error nuevo:** `TASK_ASSIGNEE_LIMIT` (409). Los demás ya existen.
- Asignar y quitar son idempotentes: repetirlos no cambia nada ni avisa. Asignar a un desactivado se rechaza; uno ya asignado que se desactiva se queda (§8).
- `GET …/tasks/{taskId}` y `GET …/tasks/archived/{taskId}` (ya existen) devuelven `TaskDetailResponse`.
- La regla del 2b se mantiene: todo método de escritura empieza con `lockForWrite` y sus permisos.

## 5. Comentarios

Bajo `/api/boards/{boardId}/tasks/{taskId}/comments`.

| Operación | Quién | Notas |
|---|---|---|
| `GET` | Cualquier miembro y el ADMIN; tarea activa o archivada | `[{ id, authorId, authorName, authorActive, body, createdAt, editedAt, version, mine }]`, el más reciente primero. Lectura sin lock |
| `POST` `{ body }` | `TASK_EDIT`, tarea activa | 201. Texto recortado, de 1 a 5 000 caracteres; si no, 400 |
| `PUT /{commentId}` `{ expectedVersion, body }` | `TASK_EDIT` **y** ser el autor | 200. Pone `edited_at` si cambia el texto |
| `DELETE /{commentId}?expectedVersion=` | `TASK_EDIT` **y** ser el autor | 204. Desaparece del todo |

- Orden de comprobaciones: el de `lockForWrite` (2b §3.1); después, tarea activa (404 `TASK_NOT_FOUND`), comentario de esa tarea (404 `COMMENT_NOT_FOUND`, **código nuevo**), autor (403 `INSUFFICIENT_PERMISSIONS`: tampoco el propietario, PO 8) y versión (409).
- `mine` evita que la pantalla compare ids para decidir si enseña «Editar» y «Borrar»; el servidor lo vuelve a comprobar siempre.
- Las escrituras pasan por el lock del tablero, así que un miembro retirado no puede comentar después de su retirada (2b §3.1).
- El texto se guarda tal cual y la pantalla lo pinta como texto (interpolación de Angular, con `white-space: pre-line` para los saltos de línea), nunca como HTML.

## 6. Tiempo real

- **Datos de la tarea:** se reutiliza `TASK_UPDATED`, con `payload.field` = `TITLE`, `DESCRIPTION`, `COLOR`, `PRIORITY`, `DEADLINE` o `ASSIGNEES`. `finishWrite` gana una variante con `payload`.
- **Comentarios, avisos nuevos:** `COMMENT_CREATED`, `COMMENT_UPDATED` y `COMMENT_DELETED`, con `entityId` = comentario, `version` = la suya (o `null` al borrar) y `payload.taskId`.
- **Responsables quitados al salir del tablero:** no hace falta aviso nuevo. Ya llegan `MEMBER_REMOVED` o `MEMBER_LEFT`, y con ellos la pantalla relee el tablero, que ya trae las tareas sin esa persona.
- Como hoy, los avisos solo salen tras el commit, y un rollback no avisa.
- **En pantalla:** con cualquier aviso se sigue releyendo el tablero (tarjetas, recuentos, columnas). Además, si la ficha está abierta, relee su tarea (`GET …/tasks/{id}`) cuando el aviso es de esa tarea (`entityId` o `payload.taskId`) o de miembros, y relee los comentarios con los avisos `COMMENT_*` de esa tarea. Si la tarea ya no existe o está archivada (404), la ficha lo dice y queda de solo lectura, como hoy.

## 7. La ficha en pantalla

### 7.1 Componente propio

En 3-1 la ficha sale de `board-page.ts` a `TaskSheetComponent` (`features/boards/task-sheet/`). Hace falta por tres motivos: `board-page` ya es muy grande; cada unidad del hito le añade una parte; y el Archivo tiene que poder **abrir la ficha en solo lectura** para que en una tarea archivada «todo se vea» (§3 y criterio 12), lo que hoy no hace. «Nueva tarea» sigue siendo el formulario corto de `board-page`. Los estilos siguen en `_task-sheet.scss` (global), por el límite de 4 kB por componente.

### 7.2 Partes que se escriben y partes que se eligen

- La ficha guarda la **tarea vigente** (la última leída del servidor) y, aparte, un **borrador por cada parte que se escribe**: código y título, descripción y nota. Cada borrador tiene el texto, el valor que había al empezar y la **versión del dato al empezar**.
- Al empezar a escribir en una parte se abre su borrador. «Guardar» manda el borrador con esa versión; «Cancelar» lo cierra y vuelve a la tarea vigente. Guardar una parte no toca las demás.
- **Al releer la tarea** (§6), las partes sin borrador muestran el valor nuevo y las que tienen borrador no cambian, ni el texto ni su versión. Si otro cambió ese mismo dato, la versión guardada ya no coincide y el aviso llega al guardar (criterio 9).
- **Choque al guardar una parte (409):** se relee la tarea, se cierra **solo ese** borrador, se muestra lo que guardó la otra persona y el aviso de siempre dentro de la ficha. Los demás borradores siguen abiertos.
- **Lo que se elige** (color, prioridad, fecha y hora, quitar la fecha, responsables) se manda al momento, sin versión, y la ficha se pone con la respuesta. Mientras va la petición, ese control queda desactivado para no mandar dos a la vez desde la misma pantalla.
- **Cerrar (×, Escape o pulsar fuera):** si hay algún borrador distinto de su valor inicial, se pregunta «¿Descartar los cambios?» (`confirm()`, como el resto de confirmaciones de la aplicación). Si se responde que no, todo sigue igual.
- **Escape dentro de una parte que se está escribiendo** cancela ese borrador y no deja que el evento llegue a la ficha; un segundo Escape ya la cierra.
- **Sin `TASK_EDIT`** (Lector, ADMIN, tablero archivado, Archivo): la ficha muestra todo en solo lectura, sin borradores ni controles.

## 8. Descripción: editor y limpieza del formato

### 8.1 En el servidor: jsoup — librería nueva

- **`org.jsoup:jsoup`** (licencia MIT, sin dependencias; 1.21.1 o la última estable al empezar 3-1). Es la forma habitual en Java de limpiar HTML con una lista de lo permitido.
- `TaskDescriptionSanitizer` con un `Safelist` hecho a medida: solo `p`, `br`, `strong`, `em`, `ul`, `ol`, `li` y `a`; en `a`, solo `href` con `http`, `https` o `mailto`, y siempre `target="_blank"` y `rel="noopener noreferrer nofollow"` (los pone el limpiador, no se fían del cliente). Sin dirección base, así que los enlaces relativos se pierden. Todo lo demás (`script`, `style`, `on…`, `javascript:`, `data:`, imágenes, tablas, colores, tamaños) desaparece y queda su texto.
- Orden: rechazar más de 100 000 caracteres en bruto (400); limpiar; contar el texto (solo los caracteres de texto, sin etiquetas, igual que la pantalla) y rechazar más de 10 000 (400); si no queda texto, la descripción se guarda vacía (`null`).
- La limpieza se hace **siempre en el servidor**, también con lo que llega a mano (criterio 2). El editor de la pantalla no puede producir otra cosa, pero no se confía en él.

### 8.2 En la pantalla: Tiptap 3 — librería nueva

- **Tiptap 3** (licencia MIT; montado sobre ProseMirror). Se usa sin capa de framework: un `Editor` de `@tiptap/core` sobre un `div` del componente, creado al empezar a editar y destruido al terminar. Paquetes, todos de la misma versión (hoy 3.35): `@tiptap/core`, `@tiptap/pm`, `@tiptap/extension-document`, `-paragraph`, `-text`, `-hard-break`, `-bold`, `-italic`, `-link`, `@tiptap/extension-list` (viñetas, numerada y teclado de listas) y `@tiptap/extensions` (deshacer, texto de ayuda y contador).
- **Solo se cargan esas extensiones**, así que el editor no sabe hacer nada más: al pegar desde Word o una web, lo que no sea negrita, cursiva, lista o enlace se queda en texto. `Link` va con `isAllowedUri` limitado a `http`, `https` y `mailto`, `openOnClick: false` mientras se edita y los mismos `target` y `rel` que el servidor.
- **Barra de botones** (`role="toolbar"`): Negrita, Cursiva, Lista con viñetas, Lista numerada y Enlace, cada uno con su nombre y `aria-pressed`. Ctrl+B y Ctrl+I funcionan solos. «Enlace» abre un campo pequeño bajo la barra para escribir la dirección, con «Aplicar» y «Quitar enlace»; una dirección no permitida se avisa allí.
- **Contador:** al pasar de 10 000 caracteres se avisa bajo el cuadro y «Guardar» queda desactivado (§4 de la especificación). Pantalla y servidor cuentan igual: caracteres de texto, en unidades de JavaScript y de Java, que coinciden.
- **Peso:** el editor va en un trozo aparte que solo se descarga al pulsar para editar una descripción (`import()` dinámico). Abrir el tablero o la ficha no lo descarga, y no cuenta para el límite de 500 kB del arranque. El tamaño real se mide en 3-1.
- **Para mostrarla** no hace falta el editor: el HTML ya limpio se pinta con `[innerHTML]`, y Angular lo vuelve a limpiar con su propio limpiador, que conserva `href`, `target` y `rel` (comprobado en Angular 22). **Nunca** se usa `bypassSecurityTrustHtml`.
- **Descartados:** `contenteditable` con `execCommand` (obsoleto y cada navegador produce un HTML distinto); Quill (más pesado, con su propio formato interno); `ngx-editor` (envuelve ProseMirror y suele ir por detrás de las versiones de Angular); Markdown (no es lo que aprobó el PO: botones con formato); OWASP Java HTML Sanitizer (válido, pero jsoup es más sencillo de configurar y leer).

## 9. Colores, prioridad y vencida

### 9.1 Los 8 colores

Criterio: la barrita es un elemento gráfico sin texto, así que se pide **3 : 1** (WCAG 1.4.11) contra la tarjeta blanca y contra el fondo de las columnas (`#e8ecf3`), que es lo que la rodea. Contrastes calculados con la fórmula de WCAG.

| Color | Código | Tono | Sobre blanco | Sobre columna |
|---|---|---|---|---|
| Rojo | `RED` | `#d92d20` | 4,8 : 1 | 4,1 : 1 |
| Naranja | `ORANGE` | `#dd5a0b` | 3,8 : 1 | 3,2 : 1 |
| Amarillo | `YELLOW` | `#fec706` (el de los botones, `--color-brand`) [PO-2] | 1,6 : 1 | 1,3 : 1 |
| Verde | `GREEN` | `#1a8a45` | 4,4 : 1 | 3,7 : 1 |
| Turquesa | `TEAL` | `#0f8a80` | 4,2 : 1 | 3,6 : 1 |
| Azul | `BLUE` | `#2563eb` | 5,2 : 1 | 4,4 : 1 |
| Morado | `PURPLE` | `#7c3aed` | 5,7 : 1 | 4,8 : 1 |
| Rosa | `PINK` | `#db2777` | 4,6 : 1 | 3,9 : 1 |
| Sin color | `null` | `#b3bccb` (gris claro, `--color-neutral-strong`) | 1,9 : 1 | — |

- **Sin color pasa a gris claro [PO-1].** Hoy la barrita de todas es el amarillo de marca (`#fec706`, 1,6 : 1), que se confundiría con el «Amarillo» de la paleta. El gris claro no llega a 3 : 1 a propósito: «sin color» no es información, y así las tareas con color destacan.
- **El amarillo es el de los botones [PO-2, 31/12/2026].** Al principio era mostaza (`#ad7f00`) para llegar a 3 : 1; al verlo en la app el PO lo encontró demasiado oscuro y pidió el amarillo de marca. No llega a 3 : 1, pero se distingue por su tono y el color no significa nada (PO 3).
- Rojo y rosa, o verde y turquesa, se parecen en luminosidad y se distinguen por el tono. Se acepta porque el color no significa nada (PO 3) y cada muestra lleva su nombre al pasar el ratón y para los lectores de pantalla.
- El rojo de «Vencida» es `--color-danger` (`#b42318`), no el rojo de la paleta.
- En `_tokens.scss`: `--task-color-red` … `--task-color-pink` y `--task-color-none`. La tarjeta y la ficha ponen `--color-task` según `task.color`. El fondo no cambia (criterio 3).
- **Selector:** grupo de 9 botones de radio con su nombre (`role="radiogroup"`; flechas para moverse e Intro o espacio para elegir).

### 9.2 Prioridad en la tarjeta

- **Alta:** icono de flecha hacia arriba y la palabra «Alta» en `--color-warning-text` (`#b45309`, 5,0 : 1 sobre blanco).
- **Urgente:** insignia rellena, texto blanco sobre `--color-danger` (6,6 : 1), con icono de exclamación y la palabra «Urgente». Destaca más que alta y no depende solo del color.
- **En la ficha:** `<select>` nativo (va bien con teclado y en móvil).

### 9.3 Fecha límite y «Vencida»

- **Controles nativos:** `<input type="date">` y `<input type="time">` (vacío = sin hora). Sin librería: funcionan con teclado, en móvil y en el idioma del navegador. Con hora, la pantalla junta fecha y hora locales y manda el instante (`{ at }`); sin hora, manda el día (`{ date }`).
- Funciones puras en `shared/deadline.ts`: momento de vencimiento (con `dueDate`, el final de ese día en la hora local; con `dueAt`, ese instante), `isOverdue(task, now)` y `dueWithinDays(task, now, 7)`. Las tareas archivadas no se marcan nunca.
- **Se actualiza sola:** la pantalla del tablero tiene una señal `now` que avanza cada 30 s, y «Vencida» se calcula a partir de ella.
- Fecha resumida en la tarjeta («12 dic», o «12 dic 2027» si no es de este año) con el mismo `Intl` que `shared/format-date`.

## 10. Filtros y arrastre

### 10.1 Filtros, solo en la pantalla

- El tablero ya trae todas sus tareas activas, así que filtrar no necesita servidor. `board-filters.ts` tiene el estado (cuatro conjuntos: personas, prioridades, fechas y colores) y la función pura `matches(task, filtros, now, yo)`: dentro de un grupo vale cualquiera de los marcados, y entre grupos tienen que cumplirse todos (§10 de la especificación).
- El estado es una señal de `board-page`: **no se guarda en ningún sitio** y se pierde al recargar (PO 10).
- `board-page` separa los **grupos completos** (todas las tareas, para el WIP y las posiciones) de los **grupos visibles** (las que cumplen el filtro, que son las que se pintan). Columnas y swimlanes se pintan siempre, aunque queden vacíos.
- La lista de personas sale de la de miembros (`GET …/members`, que ya existe), leída al abrir el panel y releída con los avisos de miembros. «Asignadas a mí» usa el id de la sesión.
- Como se recalcula con cada lectura del tablero, una tarea que deja de cumplir el filtro desaparece al momento, por un cambio propio o de otro. Al crear una tarea que no los cumple, el mensaje es «Tarea creada. No se ve porque no cumple los filtros».
- El buscador no cambia: es otra lista, sin filtrar.

### 10.2 Arrastre y flechas con tarjetas ocultas

El CDK solo conoce las tarjetas visibles, así que el índice donde se suelta es un índice **entre las visibles**. El servidor espera la posición dentro del grupo completo. `visibleDropTarget(...)` la traduce así (V = visibles del destino sin la arrastrada; C = el grupo completo sin la arrastrada):

- se suelta delante de la visible `V[i]` → posición = la de `V[i]` en C (justo delante de ella);
- se suelta después de la última visible → justo detrás de ella en C;
- no hay ninguna visible en el destino → al final de C.

Así **las ocultas nunca cambian de orden entre sí ni respecto a las visibles que no se mueven**: la tarjeta se coloca junto a la visible que tenía al lado al soltarla. Sin filtros, V y C coinciden y el resultado es exactamente el de hoy (una prueba lo fija comparándolo con `dropTarget`).

Las flechas ↑ ↓ (con la opción de «Mi cuenta») saltan a la anterior o siguiente **visible**, con la misma traducción; ← → siguen llevando la tarea al final del grupo de la columna contigua. Si no, con un filtro puesto la flecha parecería no hacer nada al saltar por encima de una oculta.

## 11. Plan de pruebas

Pruebas HTTP sin `@Transactional`, contra el PostgreSQL de Testcontainers (ADR-003). Cada prueba nueva se comprueba rompiendo el código a propósito, como en las unidades anteriores. Cada unidad termina con su prueba en la app real, con dos usuarios en dos navegadores, contra un PostgreSQL desechable.

### 3-1 — Descripción y color

- `TaskDescriptionSanitizerTest` (unitaria): se conservan negrita, cursiva, listas, saltos de línea y enlaces `http`, `https` y `mailto`, con `target` y `rel` puestos por el servidor. Se quitan `<script>`, `onerror`, `style`, `<img>`, `<iframe>`, `<svg>`, tablas, `javascript:` (también en mayúsculas, con espacios o con entidades), `data:` y enlaces relativos. Se cuentan bien 10 000 y 10 001 caracteres, con emojis incluidos.
- `TaskDescriptionColorHttpIntegrationTest`: guardar y leer; peticiones a mano con HTML peligroso, que se guardan limpias; los límites; vacía = sin descripción; paleta y `null`; tarea archivada 404, tablero archivado 409; la descripción no va en la lista y sí en la lectura de una tarea.
- **Choques por dato** (`TaskFieldConflictIntegrationTest`): título y descripción con la misma versión de partida, cada uno de una persona, dan 200 los dos; dos descripciones a la vez, 200 y 409; cambiar el color o mover la tarea no hace chocar a quien guarda el título; editar ya no sube `version` (ajustar las pruebas que lo esperaban); repetir el mismo valor no sube nada ni avisa.
- La matriz de permisos del 2b (`BoardPermissionMatrixHttpIntegrationTest`) se amplía con cada escritura nueva: con `TASK_EDIT` funciona; sin él, Lector o ADMIN, 403 sin cambios y sin aviso. Lo mismo en 3-2, 3-3 y 3-4.
- `V12MigrationIntegrationTest`: las tareas existentes quedan sin descripción, sin color y con las versiones a 0.
- Tiempo real: `TASK_UPDATED` con su `field`; un rollback no avisa.
- Pantalla: `task-sheet.spec.ts` (cada parte se guarda sola; un aviso actualiza lo que no se escribe y respeta el borrador y su versión; choque de una parte que no cierra las demás; «¿Descartar los cambios?» con ×, Escape y pulsar fuera, y respondiendo que no; el primer Escape cancela el texto y el segundo cierra; solo lectura sin permiso y en el Archivo); editor (los botones producen el HTML esperado; el contador desactiva «Guardar»; un enlace no permitido se rechaza); barrita según el color, con el gris para «sin color», y el fondo sin teñir. El editor necesita el DOM de verdad: si alguna parte de ProseMirror no funciona en jsdom, esa prueba pasa a la prueba en la app real con Playwright y se dice en el informe.

### 3-2 — Prioridad y fecha límite

- HTTP: prioridad obligatoria y válida; fecha con y sin hora, nunca las dos; nota ≤ 100 y solo con fecha; quitar la fecha quita la nota; la nota choca si otro cambió la fecha, y la fecha elegida no choca nunca.
- `V13MigrationIntegrationTest`: las tareas existentes quedan en «media» y sin fecha (criterio 4).
- Pantalla: `deadline.spec.ts` con el reloj simulado (vencida con y sin hora, justo antes y justo después del final del día, archivada nunca, la marca aparece sola al pasar el momento); tarjeta con solo alta y urgente, cada una con su palabra; fecha resumida de este año y de otro.

### 3-3 — Responsables

- HTTP: solo miembros (404 para quien no lo es); desactivado 409; más de 10, 409; repetir no cambia nada; retirar y salir del tablero quita a la persona de sus tareas activas y archivadas, en la misma transacción, y sin tocar las versiones de datos de esas tareas.
- Concurrencia con PostgreSQL real: dos personas asignan a la vez a gente distinta y la tarea queda con las dos.
- Pantalla: iniciales, hasta 3 círculos y «+N»; nombre al pasar el ratón; «desactivado»; la lista de miembros no ofrece desactivados; un aviso de retirada quita los círculos sin recargar.

### 3-4 — Comentarios

- HTTP: matriz de quién puede qué (`TASK_EDIT` comenta; Lector y ADMIN leen y reciben 403 al escribir; el autor edita y borra; el propietario y cualquier otro, 403, también a mano); «Editado» solo si cambia el texto; borrar no deja rastro; tarea archivada (se lee, no se escribe) y tablero archivado; eliminar la tarea borra sus comentarios; el autor que sale del tablero conserva sus comentarios con su nombre; comentar no cambia ninguna versión de la tarea (criterio 9).
- Tiempo real: los tres `COMMENT_*`, con su `taskId`.
- Pantalla: orden, «Editado 12 dic 2026» con la fecha completa al pasar el ratón, confirmación al borrar, botones solo en los propios, recuento en la tarjeta, texto con saltos de línea que nunca se pinta como HTML, y un comentario de otro no provoca aviso en quien edita la ficha.

### 3-5 — Filtros

- `board-filters.spec.ts`: «o» dentro de un grupo e «y» entre grupos; «Asignadas a mí», «Sin responsable», «Vencidas», «próximos 7 días» (sin las vencidas), «Sin fecha» y «Sin color»; contador de filtros y «Quitar filtros».
- `board-layout.spec.ts`: `visibleDropTarget` sin filtros da lo mismo que `dropTarget`; con ocultas, delante, detrás, en un grupo sin visibles y en el mismo grupo; las ocultas conservan su orden. Flechas que saltan ocultas.
- `board-page`: una tarea que deja de cumplir el filtro desaparece con un aviso; columnas, swimlanes y WIP siguen; la tarea recién creada y oculta avisa; recargar pierde los filtros; Lector y ADMIN filtran.

### Tabla por criterio (§12 de la especificación)

| Criterio | Dónde se demuestra |
|---|---|
| 1 Cambiar datos con «editar tareas»; sin él, rechazo también a mano | Matriz de permisos ampliada en 3-1 a 3-3; pantalla sin controles en `task-sheet.spec.ts` |
| 2 Formato permitido y limpieza en el servidor | `TaskDescriptionSanitizerTest` y HTTP de 3-1; editor en pantalla |
| 3 Barrita de color sin teñir el fondo | Pantalla 3-1; app real |
| 4 Tareas existentes: «media» y sin datos; alta y urgente en la tarjeta | Migraciones V12 y V13; pantalla 3-2 |
| 5 Vencida en rojo con y sin hora; archivada no | `deadline.spec.ts` (3-2) |
| 6 Solo miembros; quien sale desaparece al momento | HTTP y concurrencia de 3-3; aviso de miembros en pantalla |
| 7 Comentar con «editar tareas»; Lector y ADMIN solo leen | HTTP y pantalla de 3-4 |
| 8 Cada autor, solo lo suyo; «Editado»; borrar | HTTP y pantalla de 3-4 |
| 9 Sin choques por otro dato ni por comentarios; ficha que se actualiza sola; descartar | `TaskFieldConflictIntegrationTest` (3-1), versiones intactas al comentar (3-4) y `task-sheet.spec.ts` |
| 10 Filtros: combinación, quitar, recargar, desaparecer | `board-filters.spec.ts` y `board-page` (3-5) |
| 11 Dos miembros a la vez | Tiempo real de 3-1 a 3-4; prueba manual con dos personas en 3-6 |
| 12 Archivado: todo se ve y nada se cambia; restaurar conserva todo | HTTP de cada unidad (404 o 409); ficha de solo lectura en el Archivo (3-1); restaurar en 3-6 |
| 13 Móvil, teclado y español | Pruebas de teclado en cada unidad (selector de color, barra del editor, Escape); app real en móvil emulado en cada unidad; repaso completo en 3-6 |

## 12. Decisiones del PO

| # | Pregunta | Decisión |
|---|---|---|
| **PO-1** | ¿Cómo se ve la barrita de una tarea «sin color», si la paleta ya tiene un «Amarillo»? | **Gris claro** (31/12/2026), en lugar del amarillo de marca de hoy. Anotado en la especificación, §5. |
| **PO-2** | El amarillo mostaza de la paleta se ve demasiado oscuro. | **El amarillo de los botones** (`#fec706`, 31/12/2026), aunque no llegue a 3 : 1. Visto en la app real durante la 3-1. |

## 13. Fuera de este diseño y riesgos

- **Fuera:** todo lo que la especificación deja fuera (§2): avisos, etiquetas, historial, recordar los filtros, colores o prioridades por tablero.
- **Varias instancias del servidor:** igual que hasta ahora, el broker es en memoria.
- **Riesgo, editor en jsdom:** ver 3-1. Si sale, se cubre en la app real con Playwright.
- **Riesgo, tamaño del editor:** se mide en 3-1. Si el trozo aparte resultara exagerado, se estudia con el PO antes de seguir.
- **Riesgo, contar caracteres:** pantalla y servidor tienen que contar igual. Lo fija una prueba con 10 000 caracteres justos.

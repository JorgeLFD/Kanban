# Diseño técnico — Hito 2a, Incremento 4
## Ciclo de vida mínimo de tareas — Revisión 18

**Proyecto:** Kanban  
**Ruta:** `C:\dev\kanban`  
**Especificación funcional:** [`hito-2a-especificacion-funcional-v0.4.md`](hito-2a-especificacion-funcional-v0.4.md)  
**Referencia técnica aprobada:** [`hito-2a-incremento-1-diseno-tecnico-rev-3.4.md`](hito-2a-incremento-1-diseno-tecnico-rev-3.4.md)  
**Revisiones anteriores:** Rev1–Rev17, sustituidas por esta revisión definitiva  
**Estado:** APROBADA — REFERENCIA TÉCNICA DEFINITIVA  
**Fecha de elaboración:** 17/11/2026

> **Sustitución parcial (24/11/2026).** Desde el 24/11/2026 rige [`ADR-001-coordinacion-por-tablero.md`](ADR-001-coordinacion-por-tablero.md) para:
> - el protocolo de coordinación y locks: §5 (primer párrafo), §7.1, §7.4–7.6 y los pasos de locks de §8–§10;
> - el versionado de `position`: §7.2, último párrafo;
> - el código de error de tarea inexistente: §6.6, que pasa a `TASK_NOT_FOUND`.
>
> Si hay contradicción, prevalece la ADR-001. El resto de este documento sigue vigente.

> La especificación funcional v0.4 es la autoridad funcional y la Rev. 3.4 es la autoridad técnica. Esta auditoría global de cierre conserva las decisiones aprobadas, resuelve las contradicciones reales de orden de locks y separa con precisión el protocolo normativo del estado aún no implementado. No se ha implementado ninguna funcionalidad como parte de esta revisión.

---

## 1. Propósito, alcance y autoridad

Este documento define el diseño implementable del ciclo de vida mínimo de `Task`: crear, consultar, editar, mover, reordenar, archivar, consultar archivadas, buscar, restaurar y eliminar definitivamente, incluyendo WIP, concurrencia, autorización y sincronización WebSocket.

Quedan fuera descripción extensa, prioridades, etiquetas, asignación, comentarios, historial funcional, subtareas, fechas límite, filtros avanzados, colores avanzados, informes y permisos granulares del Hito 2b.

La especificación funcional v0.4 establece que:

- El propietario USER es el único operador del tablero en Hito 2a.
- Un USER no miembro no puede consultar ni modificar el tablero.
- El ADMIN global puede consultar cualquier tablero, activo o archivado, en solo lectura, aunque no sea miembro.
- El ADMIN global no se convierte en miembro operativo, no crea tableros por este rol y no puede modificar tareas, columnas, swimlanes ni el tablero.
- Un tablero archivado es de solo lectura hasta restaurarse.

El catálogo, nombres de paquetes y métodos no fijados por las fuentes pueden adaptarse a las convenciones existentes, manteniendo la semántica y las garantías descritas.

## 2. Fuentes y auditoría del estado real

### 2.1 Jerarquía documental

| Fuente | Estado | Uso |
|---|---|---|
| `hito-2a-especificacion-funcional-v0.4.md` | Aprobada | Fuente de verdad funcional |
| `hito-2a-incremento-1-diseno-tecnico-rev-3.4.md` | Aprobada como referencia técnica | Arquitectura, persistencia, locks, concurrencia y WebSocket |
| Rev1–Rev17 | Revisiones anteriores sustituidas | No son autoridad; Rev18 es la referencia técnica definitiva |
| `TECHNICAL_BACKLOG.md` | Apoyo | No sustituye a las fuentes aprobadas |
| `README.md` | Índice documental | Clasificación y navegación |

El backlog describe permisos por tablero para el hito correspondiente; no adelanta esos permisos en este incremento.

### 2.2 Estado comprobado

- Existe `Task` con UUID, tablero, columna, swimlane nullable, código, título, `position`, fechas, archivado, `ArchiveOrigin` y `@Version`. La inspección real confirma que V5 define `task.position BIGINT NOT NULL` (línea 79), que V6 y V7 no modifican esa nulabilidad, y que `Task.position` está mapeado como `long` con `@Column(nullable = false)` en `backend/src/main/java/com/kanban/boards/entity/Task.java` (líneas 22 y 39). `archived_position` todavía no existe en la entidad ni en V5–V7: será una columna nullable de una migración futura del Incremento 4, no un campo disponible actualmente.
- Por tanto, antes de implementar el archivado con `position=NULL` será necesaria una migración Flyway futura que permita `NULL` en `task.position`, y el mapeo JPA deberá admitir valores nulos (por ejemplo, un tipo envolvente nullable en lugar de `long` y `@Column(nullable = true)`). Esta modificación queda pendiente de implementación; no se crea ahora la migración ni se modifica código. También deberá verificarse la compatibilidad del esquema y del nuevo mapeo con Hibernate `ddl-auto: validate`.
- V5 define `ix_task_column_swimlane_position` (línea 106) exactamente como `CREATE INDEX ix_task_column_swimlane_position ON task (column_id, swimlane_id, position) NULLS NOT DISTINCT;`. Es un índice no único, no tiene el predicado `WHERE archived_at IS NULL` y por sí solo no garantiza la unicidad de las posiciones de las tareas activas. V6 y V7 no añaden ni modifican un índice de posiciones. El índice único existente `ux_task_active_code` es una garantía distinta y correcta para el código activo: `CREATE UNIQUE INDEX ux_task_active_code ON task (board_id, lower(btrim(code))) WHERE archived_at IS NULL;`.
- Por tanto, el esquema actual todavía no garantiza mediante un índice la unicidad de `(column_id, swimlane_id, position)` para tareas activas. Antes de implementar las operaciones que dependan de esa barrera deberá crearse una futura migración Flyway, sin modificar V1–V7, que incorpore exactamente un índice único parcial con columnas `(column_id, swimlane_id, position)`, predicado `WHERE archived_at IS NULL` y tratamiento `NULLS NOT DISTINCT` para `swimlane_id`. Antes de crear ese índice será necesario detectar y resolver cualquier duplicado existente de esas posiciones activas; la migración futura no puede darse por ejecutable sin esa comprobación. No se crea ahora la migración ni se modifica SQL.
- Las posiciones negativas solo podrán utilizarse temporalmente dentro de una transacción: ninguna tarea archivada puede conservar una posición negativa al finalizarla. Las tareas archivadas terminarán con `position=NULL`, `archived_position` conservará la posición lógica necesaria para restaurar y el archivado junto con la normalización será atómico.
- V5 define el índice parcial de código activo `lower(btrim(code))`, el índice no único de grupo con `NULLS NOT DISTINCT` y las relaciones compuestas; V6 corrige el `ON DELETE SET NULL` de `swimlane_id`; V7 refuerza la pertenencia del propietario.
- Existen `BoardRepository`, `BoardCoordinationRepository`, `BoardColumnRepository`, `SwimlaneRepository`, `TaskRepository`, `BoardChildAccessService`, `BoardService`, `ColumnService` y `SwimlaneService`.
- `BoardRepository` dispone de bloqueo del tablero y `touchUpdatedAt()` con reloj de PostgreSQL; `BoardCoordinationRepository` dispone de SQL explícito `FOR SHARE` y `FOR UPDATE`.
- No existen todavía `TaskService`, `TaskController`, DTOs HTTP de tareas ni publisher WebSocket.
- El frontend Angular standalone contiene autenticación, administración y home, pero no feature de boards/tareas ni cliente STOMP.
- El catálogo real de `ErrorCode` incluye `BOARD_NOT_FOUND`, `BOARD_ARCHIVED`, `RESOURCE_VERSION_CONFLICT`, `COLUMN_NOT_FOUND`, `COLUMN_ARCHIVED`, `SWIMLANE_NOT_FOUND`, `WIP_LIMIT_EXCEEDED`, `WIP_LIMIT_BELOW_CURRENT`, `TASK_CODE_ALREADY_EXISTS`, `INVALID_OPERATION`, `VALIDATION_ERROR` e `INTERNAL_ERROR`, entre otros. `WIP_LIMIT_BELOW_CURRENT` existe en el enum y tiene traducción en `GlobalExceptionHandler`; no es un código nuevo de esta revisión.
- Las pruebas actuales cubren boards, columnas, swimlanes, rollback, restauración de columnas y coordinación PostgreSQL; no existe todavía una suite de tareas.
- Hay archivos de boards, migraciones V5–V7, pruebas y documentos no versionados o modificaciones previas en Git. La regularización es un requisito previo de trazabilidad, no parte de esta tarea.

## 3. Arquitectura propuesta

Se mantiene el monolito modular: controlador REST → servicio transaccional → repositorios/entidades JPA → PostgreSQL. Las entidades no se exponen directamente.

Componentes:

1. `TaskController`: rutas, binding, validación de DTOs, `@PreAuthorize` y códigos HTTP.
2. `TaskService`: casos de uso, locks, WIP, unicidad, posiciones, restauración y publicación de eventos.
3. `TaskRepository`: consultas activas/archivadas, conteos, grupo, locks de tareas y detección de código.
4. Repositorios existentes de board, coordinación, columnas y swimlanes, ampliados solo durante implementación si faltan consultas necesarias.
5. `BoardChildAccessService`: autorización común; no se duplican reglas de acceso.
6. Publicador de eventos de dominio y listener `@TransactionalEventListener(phase = AFTER_COMMIT)`.
7. Frontend Angular standalone con servicios REST, estado por signals y cliente STOMP.

No se introducen microservicios, Redis, Kafka, replay histórico, CQRS ni permisos de Hito 2b.

## 4. Modelo de datos e invariantes

### 4.1 Tarea

La entidad mantiene `id`, `boardId`, `columnId`, `swimlaneId`, `code`, `title`, `position`, fechas, `archivedAt`, `archiveOrigin` y `version`.

Durante la implementación del Incremento 4 se deberá añadir mediante una nueva migración Flyway, sin modificar V1–V7, un dato nullable de posición lógica archivada, por ejemplo `archived_position`. El nombre puede adaptarse, pero debe cumplir estas garantías:

- Solo se usa para tareas archivadas.
- Es independiente de `position`, que representa exclusivamente la posición activa normalizada.
- No se publica como posición negativa ni se acepta desde el cliente.
- Conserva el índice lógico que ocupaba la tarea cuando fue archivada.
- Se limpia al restaurar definitivamente la tarea.

La columna original y el swimlane original se conservan en `columnId` y `swimlaneId` mientras la tarea está archivada. Si la columna se elimina, sus tareas —activas y archivadas— se eliminan definitivamente dentro de la eliminación transaccional de la columna; por tanto, esas tareas ya no pueden restaurarse.

### 4.2 Invariantes

- Una tarea activa pertenece al mismo tablero que su columna y, si existe, su swimlane.
- Una tarea activa nunca pertenece a una columna archivada.
- Un grupo es `(columnId, swimlaneId)`, incluyendo `null` como “Sin asignar”.
- Las posiciones activas de cada grupo son enteras no negativas, consecutivas y sin huecos, desde cero. Al eliminar un swimlane, por cada columna el grupo `swimlane_id=NULL` queda ordenado como la concatenación exacta de las tareas que ya estaban sin asignar y las que procedían del swimlane eliminado.
- Las tareas archivadas no participan en unicidad ni WIP. Al confirmar una transacción, una tarea archivada nunca conserva una posición negativa: `position` queda en un valor coherente con el modelo persistente de tareas archivadas (en esta revisión, `NULL`), y su posición lógica histórica se conserva exclusivamente en `archived_position`.
- El código activo es único por tablero usando `lower(btrim(code))`.
- `Board.version` no se incrementa por modificar tareas; sí se actualiza `Board.updated_at` con el protocolo aprobado.

La fila de `BoardColumn` es el recurso físico de coordinación de los grupos de tareas de esa columna. No se crea una entidad de bloqueo de grupo. Las operaciones ordinarias de tareas, swimlanes y WIP usan coordinación compartida; las mutaciones de topología de columnas y la restauración individual de tareas usan la excepción exclusiva definida en §7.1. El SQL exacto generado por las anotaciones JPA debe observarse en PostgreSQL real; la coordinación explícita del tablero usa SQL nativo `FOR SHARE`/`FOR UPDATE`.

### 4.3 Respuestas

`TaskResponse` contiene datos de tarea: `id`, `boardId`, `columnId`, `swimlaneId`, `code`, `title`, `position` si está activa, `archived`, `archivedAt`, `archiveOrigin`, `createdAt`, `updatedAt` y `version`.

No contiene `readOnly` ni `wipWarning` como propiedades permanentes. El contexto de operación se separa:

```json
{
  "task": { "id": "uuid", "columnId": "uuid", "swimlaneId": null, "code": "K-1", "title": "Preparar", "position": 0, "version": 3 },
  "operation": { "wipWarning": false, "locationChanged": false, "alternativeColumnId": null }
}
```

Los listados pueden devolver `TaskResponse[]`; las mutaciones devuelven la tarea y, cuando aplique, contexto operativo, grupos afectados y WIP.

## 5. Autorización

La coordinación se adquiere antes de las comprobaciones de acceso. El modo depende de la operación y se fija antes de iniciar la transacción lógica: las lecturas y mutaciones ordinarias usan `board_coordination FOR SHARE`; las mutaciones de topología de columnas y la restauración individual usan `board_coordination FOR UPDATE`. No se adquiere `FOR SHARE` para después promocionarlo a `FOR UPDATE`.

- USER propietario: puede leer y modificar mientras el tablero esté activo.
- USER no miembro: 404/resultado equivalente de no visibilidad; no consulta ni modifica.
- ADMIN global: puede leer cualquier tablero, sea miembro o no, activo o archivado; nunca se añade a `board_member` y cualquier mutación se rechaza con `INSUFFICIENT_PERMISSIONS`.
- Tablero archivado: cualquier lectura autorizada es de solo lectura; las mutaciones del propietario se rechazan con `BOARD_ARCHIVED`.

En REST, las lecturas usan `@PreAuthorize("isAuthenticated()")` y el servicio aplica la excepción de ADMIN; las mutaciones usan la convención existente `@PreAuthorize("hasRole('USER')")` y además verifican propietario.

En WebSocket, handshake y suscripción validan autenticación y acceso al tablero: propietario USER y ADMIN global pueden suscribirse; USER no miembro no puede; la suscripción nunca concede escritura.

## 6. API REST

Base: `/api/boards/{boardId}/tasks`. UUID en paths y JSON. Las rutas estáticas se registran antes de `/{taskId}`.

### 6.1 Lectura, archivo y búsqueda

`GET /api/boards/{boardId}/tasks`

Devuelve tareas activas del ámbito solicitado. Query opcional:

- `q`: búsqueda simple por código o título, recortada.
- `columnId`: restringe columna.
- `swimlaneId`: restringe swimlane.
- `unassigned=true`: restringe a `swimlaneId IS NULL`.

Sin `unassigned` ni `swimlaneId`, se devuelven todas las tareas activas del ámbito. `unassigned=true` no se combina con `swimlaneId`.

`GET /api/boards/{boardId}/tasks/{taskId}` devuelve detalle activo autorizado.

`GET /api/boards/{boardId}/tasks/archived?q=...` devuelve solo archivadas, incluidas las archivadas por columna, con búsqueda independiente. Las tareas de columnas archivadas no aparecen en el listado activo.

### 6.2 Crear

`POST /api/boards/{boardId}/tasks`

```json
{ "columnId": "uuid", "swimlaneId": null, "code": "K-1", "title": "Preparar" }
```

No existe `position`. La columna procede del botón `+`; `swimlaneId` puede ser `null`; la tarea se inserta al final del grupo. Un campo `position` enviado por el cliente se rechaza como entrada no permitida o se ignora exclusivamente mediante un DTO que no lo enlace; nunca se utiliza.

### 6.3 Editar

`PATCH /api/boards/{boardId}/tasks/{taskId}`

```json
{ "expectedVersion": 3, "code": "K-1", "title": "Nuevo título" }
```

Solo se editan código y título de tareas activas. `expectedVersion` es obligatorio, no negativo y se comprueba bajo locks.

### 6.4 Mover/reordenar

`POST /api/boards/{boardId}/tasks/{taskId}/move`

```json
{ "expectedVersion": 3, "columnId": "uuid", "swimlaneId": null, "position": 2 }
```

`position` es índice cero-based dentro del grupo destino después de retirar la tarea del origen. Es obligatorio, entero y no negativo. Un valor mayor que el tamaño se limita al final. Dentro del mismo grupo se interpreta después de retirar la tarea. Se normalizan origen y destino; nunca se crean huecos.

### 6.5 Acciones sin cuerpo

- `POST /api/boards/{boardId}/tasks/{taskId}/archive?expectedVersion=3`
- `POST /api/boards/{boardId}/tasks/{taskId}/restore?expectedVersion=3`
- `DELETE /api/boards/{boardId}/tasks/{taskId}?expectedVersion=3`

Las acciones sin cuerpo llevan `expectedVersion` en query parameter, conforme a los controladores existentes. Todas las mutaciones sobre tarea existente lo exigen.

### 6.6 Errores

Se reutilizan códigos reales:

| Situación | Código | HTTP |
|---|---|---:|
| Tarea inexistente/fuera del tablero | `INVALID_OPERATION` | 404 |
| Tablero inexistente | `BOARD_NOT_FOUND` | 404 |
| Columna inexistente | `COLUMN_NOT_FOUND` | 404 |
| Swimlane inexistente/no perteneciente | `SWIMLANE_NOT_FOUND` | 404 |
| Tablero archivado | `BOARD_ARCHIVED` | 409 |
| Sin permiso de escritura | `INSUFFICIENT_PERMISSIONS` | 403 |
| Versión obsoleta | `RESOURCE_VERSION_CONFLICT` | 409 |
| WIP STRICT superado | `WIP_LIMIT_EXCEEDED` | 409 |
| Nuevo límite inferior al uso actual | `WIP_LIMIT_BELOW_CURRENT` | 409 |
| Código activo duplicado | `TASK_CODE_ALREADY_EXISTS` | 409 |
| Datos inválidos | `VALIDATION_ERROR` | 400 |

No se usa `RESOURCE_VERSION_CONFLICT` para WIP. `INVALID_OPERATION` es el código único para una tarea inexistente o que no pertenece al tablero. `WIP_LIMIT_BELOW_CURRENT` se utiliza únicamente al reducir un límite por debajo del número actual de tareas activas. Los restantes códigos del catálogo actual pertenecen a otros dominios y no se utilizan por estas operaciones de tareas.

### 6.7 Eliminación de columnas y permisos

La eliminación de una columna está permitida aunque contenga tareas y también está permitida cuando es la última columna del tablero. La confirmación de interfaz es normal si está vacía; si contiene tareas, advierte el número total de tareas activas y archivadas que se eliminarán. No se trasladan tareas a otra columna.

La operación requiere simultáneamente el permiso de eliminar columnas y el permiso de eliminar tareas. En Hito 2a ambos permisos los posee el propietario; el requisito se expresa separadamente para conservar la semántica del modelo futuro de permisos. La ausencia de cualquiera de los dos permisos rechaza la operación antes de modificar entidades.

El servicio adquiere coordinación `FOR UPDATE`, carga la columna y todas sus tareas, bloquea columnas y tareas en el orden global, elimina explícitamente las dependencias asociadas y después elimina las tareas activas y archivadas y la columna. Todo ocurre en una única transacción; cualquier error revierte dependencias, tareas y columna. El endpoint y el contrato concreto de columnas conservan las rutas ya definidas para el dominio de boards; la respuesta debe comunicar la confirmación requerida y el conteo de tareas afectadas, sin inventar un código de error no existente.

## 7. Protocolo global de locks y transacciones

### 7.1 Orden obligatorio y modos de coordinación

El modo de coordinación se decide antes de adquirir el primer lock. No existe promoción de `FOR SHARE` a `FOR UPDATE` dentro de una transacción.

El mecanismo normativo para bloquear filas `BoardColumn` es siempre SQL explícito mediante `SELECT ... FOR UPDATE`; no se sustituye por `@Lock(PESSIMISTIC_WRITE)` ni por otra abstracción JPA. `@Lock(PESSIMISTIC_WRITE)` puede utilizarse en otras entidades solo cuando la implementación verifique el SQL generado y no se presente como equivalente del protocolo de `BoardColumn`. La elección de `FOR UPDATE`, y no `FOR NO KEY UPDATE`, es deliberada: debe ser incompatible también con `FOR KEY SHARE`, que PostgreSQL puede adquirir durante comprobaciones de claves foráneas en inserciones.

Usan `board_coordination FOR UPDATE` desde el inicio y lo mantienen hasta commit o rollback: crear, eliminar, archivar, restaurar o reordenar una columna, y restaurar individualmente una tarea archivada, incluso cuando finalmente vuelva a su columna original.

Usan `board_coordination FOR SHARE` las operaciones WIP ordinarias y las operaciones ordinarias de tareas —crear, consultar, editar código/título, mover, reordenar, archivar individualmente y eliminar— y de swimlane que no cambien la topología de columnas. Las operaciones WIP adquieren después las filas `BoardColumn` afectadas mediante SQL explícito `SELECT ... FOR UPDATE`; comprobar WIP no cambia por sí mismo el modo de coordinación. La restauración individual de tarea es la excepción expresa: empieza y permanece con `board_coordination FOR UPDATE`. La restauración de columna conserva su protocolo exclusivo definido en §8.8.

Todas las operaciones siguen esta secuencia, cambiando solo el modo del paso 2:

1. Iniciar transacción.
2. Adquirir directamente `board_coordination FOR SHARE` o `board_coordination FOR UPDATE`, según la clasificación anterior.
3. Comprobar acceso, pertenencia, autorización y estado del tablero.
4. Leer relaciones y estado iniciales; esa lectura no autoriza a modificar ni sustituye los locks posteriores.
5. En la ruta `FOR UPDATE`, volver a consultar bajo coordinación exclusiva el conjunto de columnas y su orden antes de seleccionar destinos o modificar la topología. En la ruta `FOR SHARE`, determinar las columnas afectadas sin asumir protección frente a inserciones de columnas.
6. Cuando la operación necesite proteger o modificar una relación con un `Swimlane`, bloquear primero las filas `Swimlane` afectadas mediante `SELECT ... FOR UPDATE`, en UUID ascendente, después de autorización/estado y antes de cualquier `BoardColumn`. En la eliminación de un swimlane se bloquea primero la fila objetivo; las operaciones que crean o mueven tareas con `swimlaneId` no nulo bloquean el destino (y, en un movimiento que cambia de relación, también el origen) con el mismo protocolo. Las operaciones que no usan ni modifican esa relación, como editar código/título o mover sin cambiar de swimlane, omiten este nivel. Ese lock coordina la propia fila y no sustituye a los locks de columnas.
7. En la eliminación de un swimlane, bloquear **todas las filas `BoardColumn` del tablero con `SELECT ... FOR UPDATE`**, en UUID ascendente. En las demás operaciones, bloquear las filas `BoardColumn` afectadas con el mismo SQL explícito, en UUID ascendente, después del `Swimlane` condicional y antes de modificar tareas; la creación bloquea la columna de destino, el movimiento bloquea origen y destino, y la reordenación, el archivado, la restauración y la eliminación de tareas bloquean las columnas que correspondan a sus grupos afectados. La fila de cada columna protege todos sus grupos, incluido `swimlaneId=null`, y su WIP.
8. Bloquear las tareas afectadas por UUID ascendente. En la eliminación de un swimlane, el conjunto definitivo de tareas activas y archivadas se vuelve a consultar después de adquirir todos los locks de `Swimlane` y `BoardColumn`; la lectura inicial solo identifica el tablero y el swimlane y nunca determina ese conjunto.
9. Revalidar ubicación, estado y versión bajo los locks. En la ruta exclusiva, la revalidación incluye la topología completa y la candidata efectiva; no se usa una lectura tomada antes del `FOR UPDATE`.
10. Validar invariantes, permisos combinados, WIP y restricciones del conjunto completo.
11. Modificar entidades gestionadas individualmente y asignar posiciones temporales solo cuando sea necesario, conforme a §7.2.
12. Hacer el `flush` intermedio requerido para liberar posiciones antiguas sin violar índices.
13. Normalizar posiciones finales y hacer el `flush` final de entidades gestionadas.
14. Bloquear Board con el mecanismo de escritura definido para Board (la verificación de su SQL efectivo queda pendiente) para el timestamp; esta regla no sustituye el SQL explícito obligatorio de `BoardColumn`.
15. Ejecutar:

```sql
UPDATE board
SET updated_at = GREATEST(updated_at, clock_timestamp())
WHERE id = :boardId
RETURNING updated_at
```

16. Sincronizar `updated_at` en la entidad Board gestionada.
17. Commit.
18. Publicar evento únicamente `AFTER_COMMIT`.

No se bloquea primero una tarea y después una columna. La lectura inicial sin lock no es autorización para modificar ni bloquear fuera del orden. El modo elegido se mantiene hasta commit o rollback. El lock SQL de fila `FOR UPDATE` sobre `BoardColumn` es incompatible en PostgreSQL con los locks de fila `FOR UPDATE`, `FOR NO KEY UPDATE`, `FOR SHARE` y `FOR KEY SHARE` sobre la misma fila; por ello toda creación, movimiento, reordenación, archivado, restauración o eliminación de tareas que afecte una columna debe adquirir el `FOR UPDATE` de sus columnas antes de modificar tareas. Así, una vez que la eliminación del swimlane ha adquirido todas las columnas del tablero, ninguna de esas operaciones puede introducir, sacar o modificar tareas de los grupos protegidos hasta el final de la transacción. La coordinación `board_coordination FOR SHARE` de la eliminación se mantiene y es un recurso distinto de los locks de las filas `BoardColumn`; no se promociona ni se convierte en `FOR UPDATE`.

El ciclo de vida completo del tablero conserva `board_coordination FOR UPDATE` → lock de Board (implementado/verificado según la estrategia de persistencia) → comprobaciones → modificaciones → flush → touch SQL → sincronización → commit. Las operaciones de swimlane y WIP no se elevan automáticamente a coordinación exclusiva; las filas `Swimlane` o `BoardColumn` que modifiquen sí se bloquean con el SQL explícito indicado.

Los cambios de tareas no incrementan `Board.version`. El timestamp se actualiza después del flush y del lock de Board, no mediante una actualización simplificada.

### 7.2 Posiciones temporales y versionado

El esquema actual todavía no tiene el índice único parcial de grupo. La futura migración deberá crear la barrera que impida que dos tareas activas compartan `(column_id, swimlane_id, position)`, también cuando `swimlane_id` sea `NULL`. Hasta que esa migración exista, el servicio debe mantener la normalización descrita, pero no se puede atribuir esa garantía al esquema actual. Antes de retirar o insertar una tarea se libera el espacio lógico de todos los grupos afectados mediante cambios individuales sobre entidades gestionadas.

El procedimiento es determinista:

1. Con todas las filas `BoardColumn` afectadas bloqueadas en UUID ascendente y todas las tareas afectadas bloqueadas en UUID ascendente, construir el conjunto exacto de entidades. No se limita a una consulta de tareas activas: incluye las tareas activas de todos los grupos origen/destino que vayan a renumerarse, las tareas archivadas que vayan a incorporarse en una restauración, y las tareas que abandonen un grupo por archivo o eliminación.
2. Para **todas las tareas actualmente activas afectadas por la operación**, incluidas las que vayan a archivarse o eliminarse, guardar primero la posición lógica en `archived_position` cuando corresponda y asignar una posición temporal negativa única `-(i + 1)`, donde `i` es el índice de la lista ordenada por `(columnId UUID, swimlaneId NULL primero/UUID, taskId UUID)`. Así se liberan las posiciones originales sin asignar todavía `NULL` a varias filas que siguen siendo activas bajo el índice parcial.
3. Hacer el primer `flush` de estas entidades gestionadas para liberar índices. En este momento las tareas que van a archivarse siguen activas, pero ya tienen posiciones negativas distintas; por tanto, el `flush` puede escribir temporalmente esas posiciones en PostgreSQL sin colisión. El `flush` no confirma la transacción: la transacción sigue abierta y cualquier error posterior debe revertir también esas escrituras. Hibernate ejecutará actualizaciones individuales y aplicará `@Version`; no se usa `UPDATE` masivo ni consulta bulk que eluda el versionado.
4. Marcar como archivadas las tareas correspondientes, estableciendo `archivedAt`/`archived_at` y `position=NULL`. Al quedar archivadas dejan de pertenecer al índice parcial de tareas activas. Las tareas activas restantes conservan temporalmente su posición negativa hasta la normalización.
5. Normalizar también los grupos origen que hayan perdido tareas. El orden de escritura final es `(columnId, swimlaneId, taskId)`.
6. Hacer un segundo `flush` final y verificar que ninguna tarea activa conserva una posición negativa, que todas las tareas archivadas tienen `position=NULL` y que las tareas activas mantienen posiciones consecutivas, no negativas y válidas, sin duplicados conforme al índice futuro requerido. La normalización completa debe terminar antes del commit. Las posiciones negativas solo pueden existir temporalmente dentro de la transacción, aunque el primer `flush` las haya escrito en PostgreSQL; nunca se devuelven por REST ni WebSocket y nunca se confirma una transacción con ellas como estado persistente.

El mismo procedimiento se usa al archivar individualmente y al archivar una columna. En cualquier archivado se guarda primero la posición activa de cada tarea que vaya a archivarse en `archived_position`; después se asignan posiciones negativas temporales, únicas y sin colisiones a **todas las tareas actualmente activas afectadas**, incluidas las que van a archivarse. El primer `flush` se ejecuta mientras siguen activas y puede escribir esas posiciones negativas en PostgreSQL, pero no confirma. A continuación se marcan las tareas correspondientes como archivadas y se establece `position=NULL`; finalmente se renumeran las tareas activas restantes, se ejecuta el `flush` final y se valida el estado antes del commit. En la restauración se libera temporalmente el grupo destino y se inserta según §9.2.

La eliminación individual de una tarea activa sigue la misma estrategia para no depender del orden SQL que Hibernate elija dentro de un `flush`: se identifican la tarea objetivo y todas las tareas activas restantes de su grupo, se asignan posiciones negativas únicas a todas ellas y se ejecuta un primer `flush` mientras todas siguen activas. Después se elimina definitivamente la tarea objetivo de las entidades gestionadas; se normalizan las tareas activas restantes a `0..n-1`, se ejecuta el `flush` final y se verifican las invariantes antes del commit. La tarea eliminada no conserva `archived_position` ni participa en la normalización posterior. Si la tarea ya estaba archivada, se elimina definitivamente sin asignar posiciones temporales ni normalizar grupos activos, porque no participa en el índice de posiciones; solo se bloquean y eliminan sus dependencias necesarias dentro de la misma transacción.

Si una entidad cambia dos veces durante la operación, Hibernate incrementa su `@Version` en el `flush`; `expectedVersion` se valida antes de modificar y cualquier `OptimisticLockException`/conflicto se traduce a `RESOURCE_VERSION_CONFLICT`. No se usa SQL nativo de actualización de posiciones ni una operación bulk que eluda `@Version`.

#### Conjunto por operación

| Operación | Entidades que reciben posición temporal o participan en la renumeración |
|---|---|
| Crear | Todas las tareas activas del grupo destino si la inserción no es al final; para alta al final solo la nueva tarea y la normalización/verificación del grupo. |
| Editar sin cambiar grupo/posición | Ninguna posición temporal; solo la tarea editada y su `@Version`. |
| Mover columna/swimlane | Todas las tareas activas de los grupos origen y destino, más la tarea movida aunque inicialmente esté activa; si el destino cambia de columna se incluyen ambos conjuntos completos. |
| Reordenar | Todas las tareas activas del grupo afectado. |
| Archivar individualmente | Todas las tareas activas del grupo origen que quedará normalizado, incluida la tarea antes de marcarla archivada; se guarda primero `archived_position`. |
| Restaurar individualmente | Todas las tareas activas del grupo destino y la tarea archivada que se incorpora, aunque no sea activa al inicio. Si cambia de columna/swimlane también se incluye el grupo lógico de origen solo para sus tareas activas, si procede. |
| Archivar columna | Todas las tareas activas de la columna, agrupadas por swimlane, antes de marcar la columna archivada. Las tareas `INDIVIDUAL` ya archivadas no participan. |
| Restaurar columna | Todas las tareas activas existentes de cada grupo destino y todas las tareas archivadas con `ArchiveOrigin=COLUMN` que se restaurarán; se agrupan separadamente por swimlane y por `null`. |
| Eliminar tarea | La tarea activa eliminada y todas las tareas activas restantes del grupo origen reciben posiciones temporales antes del primer `flush`; después se elimina la objetivo, se normaliza el grupo y se hace el `flush` final. Una tarea ya archivada se elimina sin posiciones temporales ni normalización activa. |
| Eliminar columna | Todas las tareas activas y archivadas de la columna, además de sus dependencias asociadas. Se eliminan definitivamente en la misma transacción; no se trasladan a otra columna y no se convierten en activas. |
| Eliminar swimlane | La lectura inicial no fija el conjunto definitivo. Tras adquirir `board_coordination FOR SHARE`, se bloquea la fila `Swimlane` objetivo con `SELECT ... FOR UPDATE` y después todas las `BoardColumn` del tablero en UUID ascendente; luego se vuelven a consultar y bloquean todas las tareas activas y archivadas del swimlane, también en UUID ascendente. Por cada columna, las tareas activas del swimlane pasan a `swimlane_id=NULL` y se añaden al final del grupo activo que ya tenía `swimlane_id=NULL`, conservando el orden relativo de ambos grupos y renumerando el resultado desde cero. Las archivadas se actualizan únicamente en `swimlane_id`, conservan `position=NULL`, `archived_position`, `archived_at`, `archive_origin` y demás metadatos, y no participan en la ordenación activa. No se restauran, archivan ni eliminan tareas ni se cambia su columna. |

Un grupo que queda sin tareas no requiere una fila persistente ni una posición temporal residual: se considera normalizado con cardinalidad cero. En una restauración, las tareas archivadas se incorporan a la lista antes de calcular las posiciones finales; nunca se intenta asignarles una posición final mientras las tareas activas que serán desplazadas aún conservan sus posiciones originales. En la eliminación de un swimlane, las tareas activas ya sin asignar forman primero el prefijo del grupo resultante y las tareas activas procedentes del swimlane eliminado forman después el sufijo, ambos en su orden relativo original.

La secuencia común es: cargar y bloquear el conjunto completo → asignar posiciones negativas únicas a todas las entidades activas afectadas cuando la operación retire, archive o reorganice tareas → primer `flush` individual versionado → cambiar estados/relaciones y, para tareas archivadas, escribir `position=NULL` conservando `archived_position`, o eliminar definitivamente la tarea objetivo → calcular por grupo las posiciones activas finales `0..n-1` → segundo `flush` individual versionado → validar grupos, WIP y estado final → touch de Board. Una operación que falle en cualquier punto hace rollback de todos los cambios, incluidos los anteriores al primer `flush`. Ninguna posición negativa se confirma ni queda en una tarea archivada.

### 7.3 Lectura inicial y revalidación

Para movimiento, restauración, archivado, eliminación y edición puede hacerse una lectura inicial sin lock para identificar `columnId`, `swimlaneId`, posición y grupos. Después se calculan todos los afectados y se adquieren los locks globales. Bajo lock se vuelve a cargar la tarea y se verifica:

- Sigue perteneciendo al tablero y a la ubicación leída.
- Mantiene estado activo/archivado esperado.
- Mantiene la versión esperada.
- Sus grupos/columnas no cambiaron durante la lectura.

Si cambió la ubicación o el estado, se rechaza con conflicto de versión/estado o se reinicia internamente la selección completa antes de modificar; nunca se aplican datos antiguos. El comportamiento público no realiza reintentos silenciosos que puedan sorprender al cliente.

### 7.4 Protocolo normativo completo: matriz de operaciones

La siguiente matriz es normativa y prevalece sobre cualquier abreviatura de los algoritmos posteriores. `CO` significa la fila `board_coordination`; `BC` las filas `BoardColumn`; `SL` las filas `Swimlane`; `T` las filas `Task`. Todos los locks se mantienen hasta commit o rollback. El SQL de filas padre se ejecutará explícitamente antes del DML que pueda activar la FK; el `flush` no se usa para adquirir por primera vez un lock de protocolo.

| Operación | CO | Filas explícitas, modo SQL y orden | Lectura definitiva / validación | Modificación y flush | Garantía y errores |
|---|---|---|---|---|---|
| Crear tarea | SHARE | `CO → SL` destino si no nulo, UUID → destino `BC FOR UPDATE` UUID → `T` del grupo UUID | Tras todos los locks | Validar código/WIP; insertar al final; normalizar; un flush final | Serializa grupo, FK y WIP; código/WIP/estado/409 |
| Editar tarea | SHARE | `CO → BC FOR UPDATE` grupo UUID → tarea UUID; no modifica la relación con `Swimlane` ni adquiere `SL` por ese motivo | Bajo locks | Validar versión/estado; cambiar únicamente código/título; flush | Evita sobrescritura; 409 versión/estado/código |
| Mover tarea | SHARE | `CO → SL` origen/destino UUID → `BC` origen/destino UUID → `T` afectadas UUID | Bajo todos los locks | Validar destino/WIP; temporales; flush; relaciones; finales; flush | Sin duplicados; WIP/estado/versión/409 |
| Reordenar tareas | SHARE | `CO → SL` si aplica → `BC` del grupo → `T` del grupo UUID | Bajo locks | Validar índice; temporales; flush; finales; flush | Orden consecutivo; 400/409 |
| Archivar tarea | SHARE | `CO → SL` solo si la operación modifica/protege su relación, UUID → `BC` grupo UUID → `T` grupo UUID | Bajo locks | Guardar `archived_position`; temporales; flush; `position=NULL`; normalizar; flush | No cuenta WIP; 409 versión/estado |
| Restaurar tarea | UPDATE | `CO → SL` destino si la restauración conserva/establece esa relación, UUID → `BC` candidata/original UUID → `T` afectadas UUID | Destino, código y WIP solo aquí | Validar; temporales; flush; restaurar posición; limpiar metadatos; flush | Atómica; código/WIP/columna/409 |
| Eliminar tarea | SHARE | `CO → SL` solo si la operación modifica/protege su relación, UUID → `BC` grupo UUID → `T` grupo UUID | Bajo locks | Activa: temporales, flush, delete, normalizar, flush; archivada: delete, flush | Integridad/rollback; 409/estado |
| Crear swimlane | SHARE | `CO → SL` existentes UUID | Bajo locks | Insertar posición final; flush; touch Board | Serializa posiciones; estado/409 |
| Renombrar swimlane | SHARE | `CO → SL` objetivo UUID | Bajo lock | Validar versión; cambiar; flush | 409 versión/estado |
| Reordenar swimlanes | SHARE | `CO → SL` todas UUID | Bajo lock | Temporales; flush; finales; flush | Orden consecutivo; 409 |
| Eliminar swimlane | SHARE | `CO → SL` objetivo UUID → **todas** `BC FOR UPDATE` UUID → **todas** `T FOR UPDATE` UUID | Releer todo después de locks | Temporales solo activas; flush; cambiar relaciones; finales; borrar SL; flush | Fusiona sin carreras; 404/409 |
| Crear columna | UPDATE | `CO → BC` activas UUID | Bajo locks | Insertar; flush; touch Board | Topología serializada; 409 |
| Renombrar columna | UPDATE | `CO → BC` objetivo UUID | Bajo lock | Validar versión; cambiar; flush | 409 versión/estado |
| Reordenar columnas | UPDATE | `CO → BC` todas UUID | Bajo lock | Temporales; flush; finales; flush | Orden consecutivo; 409 |
| Cambiar WIP | SHARE | `CO → BC` objetivo `FOR UPDATE` | Recontar tareas activas bajo lock | Validar nuevo límite; cambiar; flush | No carrera WIP; `WIP_LIMIT_BELOW_CURRENT`/409 |
| Archivar columna | UPDATE | `CO → BC` objetivo UUID → tareas de columna UUID | Bajo locks | Guardar posiciones; temporales; flush; archivar tareas/columna; flush | Lote atómico; WIP/estado/409 |
| Restaurar columna | UPDATE | `CO → BC` objetivo UUID → tareas columna UUID → tareas activas tablero UUID | Bajo locks | Validar lote/códigos/WIP; restaurar; normalizar; flush | Sin restauración parcial; código/WIP/409 |
| Eliminar columna | UPDATE | `CO → BC` objetivo UUID → tareas columna UUID | Bajo locks | Delete tareas/dependencias/columna; flush | Cascada atómica; 409/estado |
| Archivar tablero | UPDATE | `CO → Board FOR UPDATE` | Estado/version tras lock | Archivar Board; flush; `touch` no sustituye @Version | Solo lectura; 409 versión |
| Restaurar tablero | UPDATE | `CO → Board FOR UPDATE` | Estado/version tras lock | Restaurar Board; flush; touch | Reabre tablero; 409 versión |
| Modificar nombre/descripción | UPDATE | `CO → Board FOR UPDATE` | Estado/version tras lock | Cambiar Board; flush; touch después del lock | @Version y timestamp; 409 |

En todos los casos, la lectura inicial previa a los locks es solo una prevalidación. Las lecturas definitivas y todas las validaciones que dependan de topología, WIP, relación o posición se ejecutan después del último lock de la fila relevante. El `flush` final precede a la validación de invariantes, al touch de `Board` y al commit; los eventos se publican únicamente `AFTER_COMMIT`.

### 7.5 Auditoría de bloqueos implícitos PostgreSQL 16

PostgreSQL adquiere `ROW EXCLUSIVE` de tabla para `INSERT`, `UPDATE` y `DELETE`, y locks de fila propios del DML. Las comprobaciones FK pueden tomar `FOR KEY SHARE` sobre la fila referenciada; `FOR UPDATE` entra en conflicto con `FOR KEY SHARE`, mientras `FOR NO KEY UPDATE` no lo hace. Por ello el protocolo usa `SELECT ... FOR UPDATE` explícito para `BoardColumn`, `Swimlane` y `Board` cuando la topología o la eliminación debe quedar serializada. `FOR SHARE` no es una protección suficiente frente a DML de la fila padre ni frente a la promoción posterior.

Los locks de fila se conservan hasta el final de la transacción. Un `flush` de Hibernate solo adelanta la ejecución del DML pendiente: puede adquirir locks implícitos y comprobar índices/FK en ese instante, pero no confirma ni libera locks. Consecuencia normativa: todas las filas padre que puedan ser esperadas por FK se bloquean explícitamente antes del primer `flush`; nunca se depende de que el primer `INSERT`, `UPDATE` o `DELETE` descubra el orden correcto. Las consultas de lectura que no modifican ni deciden una relación no necesitan lock; una relación usada para seleccionar o conservar un destino sí lo necesita.

No queda un ciclo de locks en el protocolo: dos columnas siempre se ordenan por UUID; dos swimlanes por UUID; tareas por UUID; la eliminación de swimlane adquiere `SL` antes de columnas, y ninguna operación válida adquiere una columna antes de adquirir un `SL` que después vaya a necesitar. Dos operaciones sobre swimlanes distintos pueden serializarse al compartir columnas, pero no se interbloquean: ambas toman todas las columnas en el mismo orden.

### 7.6 Matriz de conflictos concurrentes y escenarios

| Interacción | Resultado normativo | Deadlock/integridad |
|---|---|---|
| Eliminar SL / crear tarea | Con swimlane: la creación espera en `SL` antes de adquirir `BC`; sin swimlane: espera directamente en `BC`; relectura posterior; si SL eliminado, `SWIMLANE_NOT_FOUND` | No se declara descartado empíricamente; el protocolo no permite inversión; sin FK inválida |
| Eliminar SL / mover o restaurar tarea | Si usan la relación, esperan primero en `SL` y solo después en `BC`; se serializa y revalida | No se declara descartado empíricamente; WIP/código se decide de nuevo |
| Eliminar SL / eliminar tarea | Espera en `BC` o `T`; una confirma y la otra relee | Sin duplicados |
| Eliminar SL / eliminar SL | Mismo tablero: `SL` UUID y después todas `BC`; una confirma, otra 404 | Sin deadlock |
| Eliminar columna / crear-mover-restaurar tarea | `CO UPDATE` y `BC` bloquean; tarea revalida columna | Sin tarea huérfana |
| Archivar/restaurar columna / tarea ordinaria | Topología UPDATE espera o hace esperar; revalidación final | Sin tarea activa en columna archivada |
| WIP / crear-mover-restaurar | Mismo `BC FOR UPDATE`; serializa recuento y escritura | STRICT rechaza; FLEXIBLE advierte |
| Dos movimientos mismas columnas | Columnas UUID; serializados | Sin deadlock |
| Dos movimientos columnas distintas | Concurrencia permitida; coordinación SHARE compatible; locks disjuntos | Sin deadlock |
| Dos restauraciones de tareas | `CO UPDATE` las serializa; segunda relee código/WIP | 409 funcional o código/WIP |
| Tarea / archivar-restaurar tablero | Tarea espera `CO`; tras commit revalida estado | `BOARD_ARCHIVED`, sin cambio parcial |

Escenario que Rev18 descarta explícitamente: T1 no puede poseer `BC` y luego esperar `SL` mientras T2 posee `SL` y espera `BC`, porque toda operación que necesitará ambos adquiere primero `SL` y después `BC`. Si T1 ya posee solo `BC`, no es una operación válida del protocolo y constituye un defecto de implementación, no un caso permitido. Las FK pueden añadir espera al DML, pero no invierten el orden porque sus filas padre ya están bloqueadas explícitamente.

Escenarios representativos, con el punto exacto de serialización:

1. **T1 elimina swimlane / T2 crea tarea en la misma columna.** T1 adquiere `CO SHARE`, `SL FOR UPDATE` y `BC FOR UPDATE`; si T2 crea con swimlane no nulo, adquiere `CO SHARE` y espera primero en `SL`, sin mantener `BC`; si crea sin swimlane, espera directamente en `BC`. T1 relee tareas, fusiona, hace flush, elimina `SL`, hace flush y confirma. T2 obtiene sus locks en el orden normativo, relee el estado y recibe `SWIMLANE_NOT_FOUND` si el swimlane solicitado ya no existe, sin insertar.
2. **T1 mueve tarea A→B / T2 elimina swimlane.** Si el movimiento cambia de swimlane y empieza primero, adquiere los `SL` necesarios y después las columnas A/B en UUID; T2 espera en la primera fila que corresponda. Si T2 empieza primero, adquiere `SL`, todas las columnas y tareas; T1 espera en `SL` y no conserva una columna mientras espera. Si el movimiento no cambia de swimlane, omite `SL` y adquiere únicamente sus columnas en UUID.
3. **T1 configura WIP / T2 crea o mueve tarea a la columna.** Ambas adquieren `CO SHARE` y la misma `BC FOR UPDATE`; una espera. La segunda cuenta bajo el lock, revalida el límite y recibe `WIP_LIMIT_EXCEEDED` si procede. No hay ventana entre conteo y escritura.
4. **T1 archiva tablero / T2 modifica tarea.** T1 adquiere `CO UPDATE`; T2 puede leer `CO SHARE` pero espera al intentar el lock exclusivo de la operación de tarea o, como máximo, al paso de revalidación definido por el servicio. Tras el commit de T1, T2 valida `archived_at` y revierte con `BOARD_ARCHIVED`; no se publica evento de tarea.
5. **T1 y T2 mueven tareas entre dos columnas.** Ambas ordenan las columnas por UUID. La primera obtiene ambas y la segunda espera en la menor; al finalizar, la segunda relee posiciones y versiones. El caso inverso de solicitud produce el mismo orden físico y no deadlock.

La prueba de concurrencia válida debe mantener cada transacción abierta con una barrera después del primer lock, observar `pg_stat_activity`/`pg_locks`, liberar la barrera y comprobar el estado persistido tras ambos commits. Una prueba que solo inicia dos hilos sin barrera en el punto de lock no demuestra solapamiento.

### 7.7 Migración futura V8 y estado de integridad

V5–V7 no contienen `archived_position`, permiten temporalmente valores de posición que el modelo objetivo no acepta y solo tienen un índice **no único** de `(column_id, swimlane_id, position)`. V8 o posteriores, sin modificar V1–V7, deberá ejecutarse en este orden: (1) detectar duplicados activos por tablero/columna/swimlane/posición y resolverlos determinísticamente; (2) detectar códigos activos duplicados y resolverlos antes de depender de `ux_task_active_code`; (3) añadir `archived_position`; (4) copiar a `archived_position` la posición lógica de cada archivada; (5) convertir `task.position` a nullable y ponerla a `NULL` en archivadas; (6) adaptar la entidad JPA a un tipo nullable; (7) crear el índice único parcial de posiciones activas con `WHERE archived_at IS NULL` y `NULLS NOT DISTINCT` para `swimlane_id`; y (8) validar invariantes y `ddl-auto=validate`. La migración no puede crear el índice antes de sanear duplicados ni puede afirmar que un índice no único actual garantiza integridad.

La nulabilidad es necesaria para que una tarea archivada no participe en posiciones activas. Las posiciones negativas solo se escriben dentro de la transacción y antes del primer flush de una operación que necesita evitar colisiones; nunca se confirman. Hibernate debe mantener las entidades gestionadas coherentes con el SQL: después de cualquier SQL nativo de touch o migración no se reutilizará una entidad cuyo estado contradiga la base sin refrescarla o actualizarla explícitamente.

## 8. Algoritmos de operaciones

### 8.1 Crear

`FOR SHARE` → autorización/estado → si `swimlaneId` no es nulo, `Swimlane` destino con `SELECT ... FOR UPDATE` en UUID → `BoardColumn` de destino con `SELECT ... FOR UPDATE` → tareas del grupo UUID → validar entrada, código y WIP → posición final `count` → insertar → normalizar/flush → Board lock/touch → commit/evento `TASK_CREATED`. Si `swimlaneId` es nulo, se omite el lock de `Swimlane` y se pasa directamente a `BoardColumn`.

### 8.2 Editar

Lectura inicial de tarea → `FOR SHARE` → autorización/estado → `BoardColumn` del grupo con `SELECT ... FOR UPDATE` → tarea UUID → revalidar ubicación, estado y `expectedVersion` → validar únicamente código/título → modificar/flush → Board lock/touch → commit/evento `TASK_UPDATED`. Esta operación no cambia la relación con `Swimlane` y no adquiere ese lock por ese motivo.

### 8.3 Mover y reordenar

Lectura inicial → `FOR SHARE` → acceso/estado → si cambia la asignación de swimlane, bloquear primero las filas `Swimlane` de origen/destino con `SELECT ... FOR UPDATE` en UUID ascendente → `BoardColumn` de origen y destino con `SELECT ... FOR UPDATE`, en UUID ascendente → grupos origen/destino → tareas afectadas UUID → revalidar tarea/versiones → validar destino, swimlane y WIP si cambia columna → retirar con posiciones temporales → insertar en índice limitado → normalizar ambos grupos → flush → Board lock/touch → commit/evento `TASK_MOVED` o `TASK_REORDERED`. Si no cambia swimlane, se omite el lock de `Swimlane`.

### 8.4 Eliminar un swimlane

La eliminación de un swimlane usa `board_coordination FOR SHARE`, como operación ordinaria de swimlanes. La lectura inicial sin bloqueos identifica únicamente el tablero y el swimlane solicitado y realiza las comprobaciones preliminares que procedan; no identifica ni fija el conjunto definitivo de columnas o tareas. Después se adquiere la coordinación compartida, se comprueban acceso, permisos y estado funcional del tablero y del swimlane, y se bloquea la fila `Swimlane` objetivo mediante `SELECT ... FOR UPDATE`. A continuación se bloquean **todas las filas `BoardColumn` del tablero mediante `SELECT ... FOR UPDATE`**, ordenadas por UUID ascendente, respetando el orden global de locks. Este es un lock de fila PostgreSQL incompatible con `FOR UPDATE`, `FOR NO KEY UPDATE`, `FOR SHARE` y `FOR KEY SHARE` sobre la misma fila. Solo después de adquirir el lock de `Swimlane` y todos esos bloqueos se vuelven a consultar todas las tareas activas y archivadas del swimlane en todas las columnas del tablero y se bloquean las tareas resultantes en orden de UUID ascendente. Se revalida la ubicación, estado y versión de las entidades relevantes antes de modificar. La operación se ejecuta por columna y no cambia el `column_id` de ninguna tarea.

Esta segunda consulta bajo el lock de `Swimlane` y todos los locks de columnas es obligatoria: el resultado de la lectura inicial nunca se reutiliza como conjunto definitivo de tareas. El lock de `Swimlane` serializa la eliminación con cualquier operación que modifique esa misma fila; los locks de todas las columnas serializan la eliminación con las operaciones ordinarias de creación y movimiento, que deben adquirir `FOR UPDATE` sobre la columna de destino o sobre las columnas de origen y destino, respectivamente, antes de modificar tareas. Reordenación, archivado, restauración y eliminación de tareas deben adquirir el mismo lock incompatible sobre las columnas de sus grupos afectados. Si una operación concurrente ya posee uno de esos locks, la eliminación espera; cuando adquiere finalmente todos los locks definidos, vuelve a leer el estado definitivo. El orden `Swimlane UUID → BoardColumn UUID → Task UUID` es global para estas operaciones y evita inversiones de orden y ciclos de bloqueo.

Si el movimiento adquiere primero `Swimlane` y después sus `BoardColumn`, la eliminación espera en la primera fila que corresponda; al obtener finalmente todos sus locks, relee e incluye la tarea si el movimiento confirmó su estado antes de continuar. Si la eliminación adquiere primero `Swimlane` y las columnas, el movimiento espera en `Swimlane` y no mantiene ninguna `BoardColumn` mientras espera; después revalida el tablero y el swimlane dentro de su transacción. Como el swimlane ya no existe, el servicio rechaza explícitamente la operación con `SWIMLANE_NOT_FOUND` —el error funcional previsto para un swimlane inexistente o no perteneciente—, sin depender de la FK `ON DELETE SET NULL`, sin cambios parciales y sin evento.

Una vez obtenidas y bloqueadas las tareas definitivas, para cada columna se separan las tareas activas que ya tenían `swimlane_id=NULL` y las tareas activas procedentes del swimlane eliminado. Cada lista se ordena por `(position, taskId UUID)` y se concatena exactamente como `sinAsignarExistente + procedentesDelSwimlane`; por tanto, las tareas ya sin asignar forman el prefijo y las procedentes del swimlane eliminado el sufijo. No se intercala ni se mezcla ninguna lista de otra forma. Si el grupo `Sin asignar` estaba vacío, las procedentes ocupan directamente las posiciones desde cero.

Antes del primer `flush`, se recorre la lista combinada resultante de cada columna —primero `sinAsignarExistente` y después `procedentesDelSwimlane`— y se asigna una única secuencia negativa temporal, por ejemplo `-1, -2, ..., -n`, usando un contador común para ambos grupos, con entidades gestionadas y sin actualización masiva. La secuencia es única dentro del conjunto combinado y no se reutiliza al pasar del prefijo al sufijo. Así se liberan las posiciones originales antes de cambiar las tareas procedentes a `swimlane_id=NULL`, evitando colisiones con el índice único parcial de posiciones activas, incluido el tratamiento `NULLS NOT DISTINCT` de `swimlane_id`. El primer `flush` ocurre mientras las tareas siguen activas y antes de cambiar cualquier relación; no confirma la transacción. Después se cambia `swimlane_id` a `NULL` en las tareas procedentes del swimlane, se asignan a la lista concatenada posiciones finales consecutivas desde cero, se ejecuta el `flush` final y se validan las invariantes antes del commit. Las tareas archivadas quedan fuera de esta secuencia y solo se actualiza su `swimlane_id`. Si no hay tareas activas en ninguno de los dos grupos, no se renumera nada.

Las tareas archivadas procedentes del swimlane también pasan a `swimlane_id=NULL` y se actualizan únicamente en ese atributo; no participan en la lista ni en la renumeración de tareas activas. Conservan `column_id`, `position`, `archived_position`, `archived_at`, `archive_origin` y el resto de metadatos de archivado. No se archiva, restaura ni elimina ninguna tarea. Un fallo en cualquier comprobación, actualización, `flush` o validación produce rollback completo, incluidos el primer `flush`, las posiciones temporales y los cambios de `swimlane_id`; el evento se publica únicamente después del commit.

### 8.5 Archivar individualmente

Lectura inicial → `FOR SHARE` → acceso/estado → columna actual → grupo actual → tarea y tareas afectadas UUID → revalidar activa y versión → guardar `archived_position = position` → asignar posiciones negativas temporales, únicas y sin colisiones a todas las tareas actualmente activas afectadas, incluida la que va a archivarse → primer `flush` mientras siguen activas (puede escribir negativos en PostgreSQL, pero no confirma) → marcar `archivedAt` y `archiveOrigin=INDIVIDUAL`, establecer `position=NULL` en la tarea archivada → normalizar el grupo restante a `0..n-1` → verificar que no quedan posiciones negativas, que las activas son consecutivas y que la archivada tiene `position=NULL` → segundo `flush` → Board lock/touch → commit/evento `TASK_ARCHIVED`.

El grupo se protege bloqueando la fila `BoardColumn` y se normaliza siempre. La posición lógica guardada no es una posición activa y no cambia cuando otras tareas se reordenan mientras esta está archivada.

### 8.6 Archivar una columna

Tras adquirir directamente `board_coordination FOR UPDATE` desde el inicio de la transacción, se comprueba el acceso, la autorización funcional y el estado del tablero. Después se bloquean las filas `BoardColumn` afectadas en UUID ascendente y las tareas afectadas en UUID ascendente, y se revalidan las condiciones que dependen del estado protegido por esos bloqueos. Para cada tarea activa que vaya a archivarse se guarda primero `archived_position = position`; después, todas las tareas actualmente activas afectadas reciben posiciones temporales negativas únicas y sin colisiones, incluidas las que serán archivadas. Se hace el primer `flush` mientras continúan activas, que puede escribir esos negativos en PostgreSQL sin confirmar la transacción; después se marca cada tarea que corresponda con `archivedAt`, `archiveOrigin=COLUMN` y `position=NULL`. Se normaliza el conjunto activo residual (vacío al finalizar), se marca la columna archivada y se verifica que ninguna tarea activa conserva una posición negativa, que todas las archivadas tienen `position=NULL` y que las activas mantienen posiciones consecutivas y válidas antes del `flush` final. Las tareas que ya estaban archivadas individualmente no se modifican, no cambian a origen `COLUMN` y conservan sus metadatos, incluida su posición lógica individual. Solo después de la normalización completa, el `flush` final y la validación del estado se hace touch de Board y commit.

El archivado de columna no sobrescribe `archived_position` ni `archiveOrigin` de tareas ya archivadas. No queda ninguna tarea activa en una columna archivada.

### 8.7 Eliminar definitivamente

Lectura inicial sin bloqueo para identificar ubicación → `board_coordination FOR SHARE` → comprobar acceso, permisos y estado del tablero → bloquear la fila `BoardColumn` afectada → determinar el conjunto completo de tareas activas del grupo → bloquear **todas las tareas afectadas, incluida la tarea objetivo, en una única secuencia ordenada por UUID ascendente** → revalidar estado, ubicación y versión de la tarea objetivo → si activa, asignar posiciones negativas únicas, primer `flush`, eliminar definitivamente la tarea objetivo, normalizar el grupo restante a `0..n-1`, verificar invariantes y hacer el `flush` final → Board lock/touch → commit/evento `TASK_DELETED`. Nunca se bloquea primero la tarea objetivo para después intentar bloquear el resto del grupo. Si está archivada, no se normalizan posiciones activas ni se bloquean las demás tareas activas del grupo: se bloquea la tarea objetivo y las dependencias realmente necesarias, respetando el orden global, y se elimina definitivamente sin `archived_position` ni posiciones temporales.

### 8.8 Restaurar una columna

La restauración de una columna adquiere directamente `board_coordination FOR UPDATE`. Después se comprueban acceso, autorización funcional y estado; se bloquean la fila de la columna y sus tareas por el orden global, se revalida la versión y se identifica `toRestore = archivedAt IS NOT NULL AND archiveOrigin=COLUMN`. Las tareas archivadas individualmente se excluyen: permanecen archivadas y sus metadatos no se alteran.

Se agrupa `toRestore` por `swimlaneId`, tratando `null` como un grupo independiente. Dentro de cada grupo se ordena por `archived_position` ascendente y, como desempate determinista, por UUID de tarea ascendente. Se comprueba la unicidad activa y el WIP del conjunto completo antes de modificar la columna. En modo STRICT, si el conteo actual más el número total de tareas a restaurar supera el límite, se rechaza toda la operación con `WIP_LIMIT_EXCEEDED`; no se restaura ninguna tarea ni se activa la columna. En modo FLEXIBLE se restaura el conjunto completo y se devuelve/publica un aviso de exceso.

Si procede, se activa la columna y se restaura únicamente `toRestore`. Primero se asignan posiciones temporales a las tareas activas existentes que puedan colisionar y se hace el primer `flush`. Después se limpia `archivedAt`, `archiveOrigin` y `archived_position` de cada tarea restaurada, se establece su posición final `0..n-1` según el orden del lote y se hace el segundo `flush`. No se mezclan swimlanes ni se restauran tareas parcialmente. Cualquier error revierte atómicamente columna, tareas, metadatos y posiciones.

Una tarea con `ArchiveOrigin=COLUMN` restaurada individualmente mientras la columna ya está activa deja de pertenecer a `toRestore`: se limpian su `archiveOrigin` y `archived_position`, se le asigna una posición activa no negativa y se renumera el grupo. Por ello una restauración posterior de la columna no la vuelve a procesar. Si la columna sigue archivada, la restauración individual se rechaza sin cambiar nada.

### 8.8.1 Restauración alternativa y concurrencia

La primera columna activa horizontal no puede garantizarse bloqueando solo la columna original y la candidata inicial. Una nueva columna puede insertarse como primera, una columna puede eliminarse o archivarse, y una reordenación puede cambiar posiciones sin que un lock de una fila concreta proteja el predicado global “primera columna activa”.

La solución técnicamente suficiente es tratar el conjunto y orden de columnas como un recurso de tablero: adquirir `board_coordination FOR UPDATE` antes de leer la candidata, bloquear las filas `BoardColumn` existentes en UUID ascendente, consultar de nuevo las columnas activas y ordenar por `(position, id)`, y mantener esos locks hasta commit. Creación, eliminación, archivo y reordenación de columnas deben adquirir el mismo `FOR UPDATE` antes de cambiar el conjunto u orden; de lo contrario la garantía no existe frente a inserciones. La candidata inicial se usa solo como sugerencia; la candidata efectiva es la segunda lectura bajo coordinación exclusiva. Si desaparece o deja de ser la primera, se recalcula dentro de la misma transacción; si no hay columna activa, se rechaza atómicamente.

No se permite bloquear primero la candidata horizontal y después adquirir coordinación: eso invierte el orden global y puede producir interbloqueo. El orden es coordinación → autorización/estado → columnas UUID → tareas UUID → revalidación → modificación. Bloquear únicamente todas las filas actuales de `BoardColumn` es una alternativa insuficiente frente a `INSERT`; un predicado o advisory lock nuevo tampoco forma parte de la arquitectura aprobada.

Este protocolo formaliza la excepción autorizada respecto a Rev3.4: las mutaciones de topología de columnas y las restauraciones individuales adquieren coordinación exclusiva aunque no sean operaciones de ciclo de vida completo del tablero. No se intenta promocionar un `FOR SHARE`; cada servicio selecciona su modo antes de iniciar la transacción.

### 8.9 Archivado/restauración de columna

Es una mutación de topología y usa `board_coordination FOR UPDATE` desde el inicio: coordinación exclusiva → autorización del propietario → columnas afectadas en UUID → tareas en UUID → revalidación → archivado/restauración selectiva de tareas → WIP y permisos aplicables → normalización → flush intermedio → posiciones finales y flush final → Board lock/touch → commit y evento. No usa primero `FOR SHARE` ni intenta promocionarlo.

### 8.10 Crear, eliminar y reordenar columnas

Crear una columna, eliminarla y reordenarla adquieren `board_coordination FOR UPDATE` antes de consultar autorización, estado o topología. Después se bloquean las filas `BoardColumn` necesarias en UUID ascendente, se revalida el tablero y se modifica la entidad gestionada. La creación asigna la posición horizontal normalizada; la reordenación libera temporalmente las posiciones afectadas, hace `flush`, asigna la secuencia final y hace el `flush` final.

Eliminar una columna sigue este algoritmo atómico:

1. Adquirir directamente `board_coordination FOR UPDATE`; nunca `FOR SHARE`.
2. Comprobar propietario, tablero activo y, simultáneamente, permiso de eliminar columnas y permiso de eliminar tareas. Si falta cualquiera, rechazar sin modificar entidades.
3. Cargar la columna y contar/cargar todas sus tareas activas y archivadas, además de sus dependencias, con locks en el orden global. La confirmación vacía no requiere advertencia; con tareas debe mostrar el total activo + archivado.
4. Permitir la eliminación aunque sea la última columna. Tras la confirmación, no trasladar tareas ni restaurarlas en otra columna.
5. Eliminar explícitamente dependencias, tareas activas y archivadas y finalmente la columna, usando entidades gestionadas o cascadas explícitas que respeten el modelo; no usar una actualización masiva que omita `@Version` en entidades que deban versionarse.
6. Hacer `flush` para validar integridad, normalizar únicamente la topología horizontal restante si procede, hacer el `flush` final, actualizar `Board.updated_at`, sincronizar la entidad Board y confirmar.

Un error en cualquier comprobación, eliminación, restricción o `flush` revierte la columna, todas las tareas, dependencias y posiciones. Solo después del commit se publica el evento de eliminación de columna; un rollback no publica ningún evento.

## 9. Restauración determinista

### 9.1 Selección de columna
1. Realizar únicamente las lecturas preliminares estrictamente necesarias para identificar la tarea, su columna original y el tablero; esas lecturas no seleccionan definitivamente el destino ni autorizan ninguna modificación.
2. Iniciar la transacción y adquirir directamente `board_coordination FOR UPDATE` desde el inicio de la operación, antes de la comprobación definitiva de autorización, estado o selección de destino. Nunca se adquiere primero `FOR SHARE` ni se promociona un lock.
3. Comprobar autorización, pertenencia y estado del tablero y de la tarea bajo la coordinación exclusiva. Si la operación no está autorizada o el tablero no permite la restauración, rechazar sin adquirir locks de entidades modificables.
4. Leer bajo esa coordinación la columna original y el swimlane original, y determinar todas las columnas que podrían verse afectadas. Si la restauración conserva o establece una relación con un swimlane válido, bloquear primero sus filas `Swimlane` en UUID ascendente; después bloquear las filas `BoardColumn` en UUID ascendente, no en orden horizontal; finalmente bloquear grupos lógicos mediante esas filas y tareas por UUID. Si la relación efectiva es `null`, se omite el nivel `Swimlane`. Nunca se bloquea la tarea primero.
5. Revalidar bajo todos los locks `expectedVersion`, estado archivado, columna original, swimlane original y topología completa. La selección preliminar de columna solo sirve como sugerencia; la columna alternativa efectiva se vuelve a consultar y seleccionar bajo la coordinación exclusiva y los locks condicionales de swimlane y columnas, y nunca se basa en una lectura preliminar obsoleta.
6. Si `ArchiveOrigin` es `COLUMN` y la columna original sigue archivada, rechazar: primero debe restaurarse la columna. No se modifica la tarea.
7. Si la columna original existe, pertenece al tablero y está activa, es el único destino permitido:
   - STRICT y la restauración supera el límite: rechazar directamente con `WIP_LIMIT_EXCEEDED`, informando que se debe quitar o incrementar el límite.
8. Si la columna original no existe o está archivada, consultar bajo `FOR UPDATE` las columnas activas y ordenar por `(position, id)`; esa lectura bajo coordinación exclusiva determina la candidata efectiva al commit. Si la revalidación no encuentra columnas activas, rechazar sin cambios. No se admite una inserción, eliminación, archivo o reordenación concurrente entre la selección y el commit porque esas mutaciones usan el mismo `FOR UPDATE`; si una lectura gestionada detecta una modificación inesperada, devolver `RESOURCE_VERSION_CONFLICT` y hacer rollback. Informar `locationChanged=true` y la columna alternativa efectiva.
9. Resolver swimlane: conservarlo si existe, pertenece al tablero y es válido; si fue eliminado o no es válido, usar `null` (“Sin asignar”). Esto se aplica tanto al destino original como al alternativo.
10. Si la columna está activa, permitir restauración individual tanto con `ArchiveOrigin=INDIVIDUAL` como con `ArchiveOrigin=COLUMN`; el origen no es motivo de rechazo si la columna ya está activa.
11. Comprobar código activo duplicado bajo lock. Si existe, rechazar con `TASK_CODE_ALREADY_EXISTS`; no cambiar de columna para evitarlo.
12. Validar WIP del destino bajo el lock exclusivo de `BoardColumn`, en la misma transacción y después de la revalidación. En FLEXIBLE se permite superar el límite con advertencia; en STRICT se rechaza si el destino alternativo supera el límite.
13. La regla de rechazo directo sin alternativas solo aplica al caso de columna original activa.

### 9.2 Posición lógica y algoritmo de inserción

La posición archivada (`archived_position`) es el índice que tenía la tarea justo antes de salir del grupo activo. Se conserva aunque el grupo activo se reordene, crezca, disminuya o cambie mientras la tarea está archivada. En archivado por columna se guarda para cada tarea activa antes de cambiar su estado; las tareas que ya eran `INDIVIDUAL` conservan su valor y no se transforman.

Al restaurar:

1. Obtener bajo lock, después de revalidar la columna destino efectiva, las tareas activas del grupo destino ordenadas por `position` y UUID como desempate.
2. Si el destino es la misma columna y swimlane originales, y `archived_position` existe, calcular `targetIndex = min(archived_position, activeGroupSize)`. Esto conserva el orden original cuando los cambios permiten aproximarlo y coloca al final si el índice ya no existe.
3. Si el destino es alternativo, o el swimlane original fue eliminado, usar `targetIndex = activeGroupSize` (final del grupo), porque no existe una posición original válida en ese grupo lógico.
4. Retirar/insertar con posiciones temporales negativas internas si el índice único exige liberar valores; no exponerlas.
5. Renumerar todo el grupo destino desde cero y, si procede, el grupo origen lógico que haya quedado afectado.
6. Limpiar `archived_position`, `archivedAt` y `archiveOrigin` tras validar todas las reglas. En restauración de columna solo se limpian esos metadatos de las tareas con `ArchiveOrigin=COLUMN` que realmente se restauran; una tarea restaurada individualmente ya no coincide con la selección posterior de la columna.

Así no se confunde la posición lógica archivada con la posición activa normalizada. No se conservan huecos ni posiciones duplicadas. Si falla cualquier paso, rollback completo: tarea archivada, posiciones y relaciones sin cambios y sin evento.

### 9.3 Tabla de decisión

| Condición | Resultado |
|---|---|
| Original activa, WIP válido | Restaurar en original; posición lógica limitada y normalizada |
| Original activa, STRICT excedido | Rechazo directo `WIP_LIMIT_EXCEEDED`; no alternativa; informar aumentar/quitar límite |
| Original activa, FLEXIBLE excedido | Restaurar en original con `wipWarning=true` |
| Original archivada/inexistente, alternativa activa | Restaurar en primera columna activa horizontal; informar cambio |
| Original archivada/inexistente, sin columnas activas | Rechazo atómico; permanece archivada |
| Swimlane válido | Conservar relación |
| Swimlane eliminado/no válido | `swimlaneId=null` |
| Código activo duplicado | 409 `TASK_CODE_ALREADY_EXISTS`; permanece archivada; no cambiar destino |
| `ArchiveOrigin=INDIVIDUAL`, columna activa | Puede restaurarse |
| `ArchiveOrigin=COLUMN`, columna archivada | Rechazo; primero restaurar columna |
| `ArchiveOrigin=COLUMN`, columna activa | Puede restaurarse individualmente |
| Error tras flush | Rollback completo, sin evento |

## 10. WIP y unicidad

El WIP cuenta todas las tareas activas de una columna, con independencia de swimlane, incluyendo “Sin asignar”. Excluye archivadas y tareas de columnas archivadas.

- Sin límite: se permite.
- STRICT: se rechaza si el resultado supera el límite.
- FLEXIBLE: se permite y se informa `wipWarning=true`.
- Aplicar al crear, mover a otra columna, restaurar tarea y restaurar columna.
- Archivar reduce el recuento.
- Reducir límite por debajo del uso actual usa `WIP_LIMIT_BELOW_CURRENT`.

Toda operación WIP ordinaria que compruebe o modifique WIP adquiere, después de `board_coordination FOR SHARE`, un lock exclusivo de la fila `BoardColumn` correspondiente mediante SQL explícito `SELECT ... FOR UPDATE`, y lo mantiene hasta el commit o rollback. La restauración individual es la excepción expresa: adquiere `board_coordination FOR UPDATE` desde el inicio y después, si corresponde, bloquea `Swimlane`, `BoardColumn` y `Task` conforme al orden global. El recuento y la decisión STRICT/FLEXIBLE se realizan dentro de esa misma transacción y bajo el lock de `BoardColumn`; no se considera suficiente bloquear solo el grupo lógico ni leer el recuento antes del lock. El cambio del propio límite WIP utiliza el mismo mecanismo: coordinación compartida, lock exclusivo de la `BoardColumn`, revalidación del estado y del límite, comprobación de que el nuevo límite no queda por debajo del uso actual y modificación atómica. Cuando una operación afecta a dos columnas, adquiere sus locks exclusivos de `BoardColumn` en UUID ascendente y conserva ambos hasta terminar. `PESSIMISTIC_WRITE` no es el mecanismo normativo de `BoardColumn`.

La creación bloquea la columna de destino antes de contar e insertar; el movimiento bloquea origen y destino en UUID ascendente antes de validar el WIP del destino; la restauración de tarea y de columna bloquea las columnas afectadas antes de comprobar el conjunto completo; y el cambio del límite WIP bloquea la única columna afectada. En las operaciones WIP ordinarias, `board_coordination FOR SHARE` y el lock exclusivo de la fila `BoardColumn` son mecanismos distintos: el primero coordina la operación ordinaria y el segundo serializa el recuento y la mutación de WIP. La restauración individual mantiene su `board_coordination FOR UPDATE` desde el inicio y usa el lock exclusivo de `BoardColumn` después de los locks condicionales de `Swimlane`. El índice único parcial existente `ux_task_active_code` es la barrera definitiva para el código activo; la unicidad de posiciones requerirá el índice único parcial futuro descrito en §2.2. La violación de la restricción de código se traduce a `TASK_CODE_ALREADY_EXISTS`.

## 11. WebSocket/STOMP

### 11.1 Contrato

Se propone Spring WebSocket/STOMP con las dependencias administradas por la versión efectiva de Spring Boot. No se añaden dependencias en esta revisión.

Destino único para todos los eventos del tablero, incluidos tareas:

`/topic/boards/{boardId}`

No existe destino `/topic/boards/{boardId}/tasks`. Los eventos `TASK_*` descritos aquí amplían el contrato WebSocket del tablero ya aprobado, compartiendo su destino, envelope, publicación `AFTER_COMMIT` y reglas de autorización; no sustituyen ni renombran los eventos ya definidos para configuración de columnas y swimlanes. La implementación debe reutilizar esos tipos y payloads del contrato existente y no inventar eventos paralelos de configuración.

Envelope obligatorio:

```json
{
  "type": "TASK_RESTORED",
  "boardId": "uuid",
  "entityId": "uuid",
  "version": 4,
  "occurredAt": "2026-11-15T10:00:00Z",
  "payload": {}
}
```

Tipos mínimos de tareas: `TASK_CREATED`, `TASK_UPDATED`, `TASK_MOVED`, `TASK_REORDERED`, `TASK_ARCHIVED`, `TASK_RESTORED`, `TASK_DELETED`.

### 11.2 Payload

El payload incluye snapshot completo de la tarea afectada, no un delta incompleto. Según la operación incluye:

- `task`: código, título, ubicación, posición activa si existe, archivado, origen y versión.
- `sourceGroup` y `destinationGroup` cuando proceda.
- Para cada grupo afectado: `columnId`, `swimlaneId`, lista de tareas activas ordenadas y posiciones.
- `wip`: `activeCount`, `limit`, `mode`, `warning` para columnas afectadas.
- Restauración: `locationChanged`, `alternativeColumnId`, `restoredColumnId`, `restoredSwimlaneId`, `wipWarning` y mensaje funcional estable cuando corresponda.
- Eliminación: `deletedTaskId`, grupos y WIP resultantes.

Esto permite actualizar tarjeta, grupos, posiciones y cabeceras WIP sin consultar cada delta individual.

### 11.3 Publicación y reconexión

Los eventos se publican únicamente mediante listener `AFTER_COMMIT`; rollback no produce evento. No se implementa replay histórico. Al reconectar, el cliente obtiene el estado completo del tablero por REST y sustituye el estado local. El evento no resuelve concurrencia: PostgreSQL y el servicio determinan qué operación confirma.

El handshake y la suscripción permiten al ADMIN global leer cualquier tablero sin añadirlo como miembro. Un USER no miembro no puede suscribirse. Ningún mensaje WebSocket se convierte en operación de escritura.

## 12. Frontend Angular

El árbol real usa Angular standalone, signals, `inject()`, rutas lazy, `HttpClient`, RxJS y `ApiErrorService`. No existen aún componentes de tablero/tareas ni dependencia STOMP.

### 12.1 Feature y componentes propuestos

- `BoardPageComponent`: ruta `/boards/:boardId`, carga completa, permisos, conexión y layout.
- `BoardColumnComponent`: columna, contador WIP, botón `+`, lista de grupos y tarjetas.
- `TaskCardComponent`: código, título, color lateral, menú accesible y versión.
- `TaskFormComponent`: creación/edición; creación recibe columna y no muestra posición; edición usa versión.
- `TaskArchiveComponent`: búsqueda de archivo, restauración y eliminación con confirmación.
- `TaskMoveControlComponent`: selección de columna, swimlane e índice para móvil/teclado.

Son componentes propuestos, no existentes. Se incorporarán como standalone y se cargarán lazy desde `app.routes.ts`.

### 12.2 Servicios y estado

- `TaskApiService`: GET activo/archivo/detalle, POST crear/mover/archivar/restaurar, PATCH editar y DELETE.
- `BoardStateService`: signals de tablero, columnas, swimlanes, tareas por grupo, WIP, carga y errores.
- `BoardRealtimeService`: cliente STOMP, suscripción al destino común, reconexión y cierre.
- Reutilizar `ApiErrorService`; no crear traducciones paralelas.

El estado aplica snapshots de grupos y WIP de eventos de otros usuarios. Ante un evento cuyo contexto local no sea compatible, solicita GET completo en lugar de inventar un delta.

### 12.3 Operaciones y UX funcional

- Crear desde `+`, con columna preseleccionada, swimlane opcional y alta al final.
- Editar código/título con validación próxima al campo.
- Escritorio: drag & drop genera índice no negativo; el teclado dispone de acciones equivalentes.
- Móvil/tablet: seleccionar tarea → columna → swimlane → posición, más acciones subir/bajar/mover al final; no depender exclusivamente de drag & drop.
- Archivar retira tarjeta y actualiza WIP.
- Archivo separado con búsqueda; restaurar muestra “Sin asignar” si procede, WIP y columna alternativa.
- Eliminar exige confirmación explícita.
- Mensaje STRICT: límite alcanzado/superado y necesidad de incrementar o quitar el límite cuando sea restauración en columna original.
- Mensaje FLEXIBLE: operación permitida con advertencia.
- Mensaje de restauración alternativa: columna original no disponible; se restauró en la primera columna activa.

### 12.4 Errores y conexión

HTTP 409 no se reintenta automáticamente. Se conserva el formulario, se muestra el mensaje de `ApiErrorService`, se descarta la posición local obsoleta y se recarga el tablero o tarea vigente. `TASK_CODE_ALREADY_EXISTS`, `WIP_LIMIT_EXCEEDED` y `RESOURCE_VERSION_CONFLICT` se muestran con tratamiento específico.

La pérdida WebSocket muestra aviso discreto; la reconexión vuelve a suscribirse y ejecuta GET completo. La UI no declara sincronización hasta completar esa carga.

## 13. Pruebas y criterios de aceptación

Todas las siguientes son pruebas propuestas; no se afirma ejecución.

| ID | Caso | Resultado esperado |
|---|---|---|
| TSK-001 | Crear tarea válida | 201, activa |
| TSK-002 | Crear sin swimlane | `swimlaneId=null` |
| TSK-003 | Crear siempre al final | Posiciones normalizadas |
| TSK-004 | Crear sin `position` | DTO no usa posición |
| TSK-005 | Validar código/título | 400 `VALIDATION_ERROR` |
| TSK-006 | Código activo duplicado | 409 `TASK_CODE_ALREADY_EXISTS` |
| TSK-007 | Reutilizar código archivado | Permitido |
| TSK-008 | Editar código/título | Versión Task incrementa |
| TSK-009 | Editar versión obsoleta | 409 sin pérdida |
| TSK-010 | Editar archivada | Rechazo de estado |
| TSK-011 | Listar activas | Solo activas del ámbito |
| TSK-012 | Listar archivadas | Solo archivo |
| TSK-013 | Buscar código/título | Ámbito correcto |
| TSK-014 | `unassigned=true` | Solo swimlane null |
| TSK-015 | Mover columna | Grupos/WIP correctos |
| TSK-016 | Cambiar swimlane/null | Relación correcta |
| TSK-017 | Reordenar mismo grupo | Orden consecutivo |
| TSK-018 | Posición mayor al rango | Se limita al final |
| TSK-019 | Posición negativa | 400 |
| TSK-020 | Archivado individual | Guarda posición lógica y normaliza |
| TSK-021 | WIP FLEXIBLE | Permite y advierte |
| TSK-022 | WIP STRICT crear/mover | 409 `WIP_LIMIT_EXCEEDED` |
| TSK-023 | WIP por columna completa | Incluye todos los swimlanes |
| TSK-024 | Restaurar original | Ubicación y posición lógica |
| TSK-025 | Swimlane eliminado | Restaura en Sin asignar |
| TSK-026 | Columna original archivada | Primera columna activa |
| TSK-027 | Columna original inexistente | Primera columna activa |
| TSK-028 | Original activa + STRICT excedido | Rechazo directo, sin alternativa |
| TSK-029 | Original activa + FLEXIBLE | Restaura con warning |
| TSK-030 | Alternativa + STRICT válido | Restaura alternativa |
| TSK-031 | Alternativa + STRICT excedido | Rechazo atómico |
| TSK-032 | Sin columnas activas | Permanece archivada |
| TSK-033 | Código duplicado al restaurar | 409 específico, sin cambiar destino |
| TSK-034 | `INDIVIDUAL` + columna activa | Restaura |
| TSK-035 | `COLUMN` + columna archivada | Rechaza hasta restaurar columna |
| TSK-036 | `COLUMN` + columna activa | Restaura individualmente |
| TSK-037 | Restauración normaliza posiciones | Sin huecos/duplicados |
| TSK-038 | Rollback después de flush | Sin cambios ni evento |
| TSK-039 | Eliminación definitiva | La tarea activa se elimina tras bloquear BoardColumn y el conjunto completo de tareas afectadas en UUID ascendente, usar posiciones temporales, primer `flush`, DELETE, normalización y `flush` final; la archivada no normaliza ni bloquea las demás activas |
| TSK-066 | Eliminación de swimlane con fusión ordenada | Por cada columna, las activas ya sin asignar conservan su orden como prefijo y las activas del swimlane eliminado su orden como sufijo, exactamente sin intercalado; toda la lista combinada recibe una única secuencia negativa temporal sin colisiones, después se hace el primer `flush`, se cambian relaciones, se renumera consecutivamente, se hace el `flush` final y se verifica rollback atómico |
| TSK-067 | Eliminación de swimlane con archivadas | Las archivadas pasan a `swimlane_id=NULL`, conservan `archived_position`, `archive_origin`, `archived_at` y metadatos, y no participan en la ordenación activa |
| TSK-068 | Eliminación de swimlane sin grupo `NULL` previo | Las activas procedentes del swimlane ocupan `0..n-1` por columna en su orden relativo; no se crea una mezcla alternativa |
| TSK-069 | Eliminación de swimlane en varias columnas | Cada columna aplica independientemente la concatenación `sinAsignarExistente + procedentesDelSwimlane`; ninguna tarea cambia de columna |
| TSK-070 | Eliminación de swimlane frente a movimiento concurrente en columna inicialmente no afectada | Prueba PostgreSQL real con lectura inicial incompleta: se bloquean todas las columnas con `FOR UPDATE`, se serializan ambos órdenes de adquisición, se relee el conjunto definitivo y se comprueba que la secuencia negativa temporal es única sobre la lista combinada antes del primer `flush`; nunca quedan tareas fuera de la fusión ni posiciones duplicadas o no consecutivas; si el movimiento espera a la eliminación, revalida el swimlane y recibe `SWIMLANE_NOT_FOUND` sin cambios |
| TSK-071 | Eliminación de swimlane frente a creación concurrente | Prueba PostgreSQL real con dos conexiones, transacciones independientes, barreras y timeouts finitos: si la creación usa swimlane, adquiere primero `Swimlane FOR UPDATE` y después `BoardColumn FOR UPDATE`; si confirma primero, la eliminación espera, relee y la incluye. Si la eliminación confirma primero, la creación espera en `Swimlane`, sin mantener `BoardColumn`, revalida el swimlane inexistente y recibe `SWIMLANE_NOT_FOUND` sin cambios ni evento. La creación sin swimlane omite `Swimlane` y espera directamente en `BoardColumn`. |
| TSK-040 | USER propietario | Lee y modifica |
| TSK-041 | USER no miembro | No consulta ni modifica |
| TSK-042 | ADMIN global | Consulta cualquier board, solo lectura |
| TSK-043 | Tablero archivado | Lectura, mutación rechazada |
| TSK-044 | Board updated_at | Touch SQL, Board.version sin incremento por tarea |
| TSK-045 | Eventos/reconexión | AFTER_COMMIT, GET completo, sin replay |
| TSK-046 | Frontend crear/editar | Formularios, versiones, errores |
| TSK-047 | Frontend mover escritorio/móvil | Mismo contrato REST |
| TSK-048 | Frontend restaurar/archivo | Alternativa, WIP, Sin asignar y confirmación |
| TSK-049 | Frontend 409 | Mensaje, recarga y no sobrescritura |
| TSK-050 | WebSocket ADMIN | Suscripción de lectura sin membresía ni escritura |
| TSK-051 | Restauración alternativa frente a inserción concurrente | La selección se recalcula bajo `board_coordination FOR UPDATE`; no se usa una fila de columna como protección del predicado |
| TSK-052 | Restauración de columna completa | Todas las tareas `ArchiveOrigin=COLUMN` se restauran o ninguna; orden por grupo, `archived_position` y UUID |
| TSK-053 | Restauración STRICT con varias tareas | El WIP se valida sobre el conjunto completo; rechazo atómico si excede |
| TSK-054 | Restauración FLEXIBLE con varias tareas | Se restaura el conjunto completo y se informa un único warning coherente |
| TSK-055 | Dos `flush` y `@Version` | Se observa la versión real en PostgreSQL/Hibernate y un conflicto revierte toda la transacción |
| TSK-056 | Topología concurrente | Crear, eliminar, archivar y reordenar columnas usan `FOR UPDATE` desde el inicio y la operación concurrente se serializa |
| TSK-057 | Dos mutaciones concurrentes de topología | Las dos adquieren `FOR UPDATE` desde el inicio; se serializan, no promocionan desde `FOR SHARE` y dejan topología válida |
| TSK-058 | Topología frente a tarea ordinaria | La topología usa `FOR UPDATE` y la tarea `FOR SHARE`; se observa espera/orden determinista y estado final válido |
| TSK-059 | Restauración individual frente a topología | Ambas respetan el orden global; la restauración comienza con `FOR UPDATE`, incluso para columna original |
| TSK-060 | Archivadas sin posiciones negativas | Tras commit, todas las archivadas tienen `position=NULL` y `archived_position` lógico; pueden haber tenido una posición negativa mientras seguían activas antes del primer `flush`, pero nunca se persiste un valor negativo |
| TSK-061 | Archivado de columna frente a movimiento/edición ordinaria de tarea | El archivo de columna es una mutación de topología y adquiere `board_coordination FOR UPDATE` desde el inicio; el movimiento y la edición ordinaria de tarea adquieren `FOR SHARE`. Si concurren, el bloqueo exclusivo las serializa y la operación que lo obtiene después realiza sus comprobaciones funcionales y de estado sobre el estado vigente, sin basarse en datos obsoletos |
| TSK-062 | Eliminar columna con tareas | Confirmación con conteo, eliminación definitiva de activas/archivadas y dependencias, sin traslado; se permite última columna |
| TSK-063 | Fallo en eliminación de columna | Error en cualquier dependencia, tarea o columna produce rollback completo y ningún evento |
| TSK-064 | Permisos combinados de columna con tareas | Falta permiso de columnas o de tareas rechaza; solo ambos permiten eliminar |
| TSK-065 | Ausencia de promoción de lock | SQL/logs/`pg_locks` demuestran que nunca se ejecuta `FOR SHARE` antes de `FOR UPDATE` en las rutas exclusivas |

### 13.1 Concurrencia PostgreSQL real

Se usarán PostgreSQL real, dos conexiones y transacciones independientes. Se mantendrán barreras, timeouts finitos, `TransactionTemplate`, cleanup en `finally` y fixtures aislados; no mocks para estas garantías.

- Movimiento simultáneo en sentidos opuestos entre dos columnas: ambas bloquean columnas UUID ascendente; no hay deadlock; posiciones finales válidas.
- Dos entradas a columna STRICT con una plaza: locks de coordinación/columnas/grupos; una confirma y la otra recibe WIP 409; nunca se supera el límite.
- Dos entradas FLEXIBLE: ambas pueden confirmar; cada resultado/evento informa WIP correcto.
- WIP frente a creación, movimiento y restauración: creación y movimiento mantienen `board_coordination FOR SHARE`; la restauración individual mantiene `board_coordination FOR UPDATE` desde el inicio. Cada operación adquiere mediante SQL explícito `SELECT ... FOR UPDATE` el lock exclusivo de las `BoardColumn` afectadas antes de contar; con dos columnas se observa el orden UUID ascendente y ninguna validación usa un recuento fuera de la transacción.
- Cambio concurrente del límite WIP frente a creación/movimiento: ambas rutas bloquean la misma fila `BoardColumn` con el mecanismo exclusivo, validan el uso actual y el nuevo límite dentro de la transacción, y solo una decisión confirmada puede quedar vigente; un límite inferior al uso se rechaza con `WIP_LIMIT_BELOW_CURRENT`.
- Archivado individual frente a movimiento: ambos respetan coordinación → autorización/estado → columna → grupo → tarea; una operación espera o recibe conflicto y el grupo final queda normalizado.
- Eliminación individual de tarea activa: tras `board_coordination FOR SHARE`, se bloquea BoardColumn y después el conjunto completo de tareas afectadas, incluida la objetivo, en UUID ascendente; el primer `flush` ocurre antes del DELETE, después se normaliza el grupo restante y el `flush` final deja posiciones consecutivas sin depender del orden SQL interno de Hibernate.
- Eliminación individual de tarea archivada: se bloquea la tarea objetivo y las dependencias realmente necesarias, sin bloquear las demás tareas activas ni normalizar posiciones; después se ejecuta el DELETE definitivo.
- Eliminación de swimlane con tareas activas y sin asignar: por cada columna, con A(0), B(1) sin asignar y C(0), D(1) en el swimlane eliminado, el resultado exacto es A(0), B(1), C(2), D(3); antes de cambiar relaciones, A, B, C y D reciben una única secuencia negativa temporal común, se ejecuta el primer `flush`, después se cambia el `swimlane_id` y se asignan las posiciones finales; no se intercala ninguna tarea.
- Eliminación de swimlane sin tareas previamente sin asignar: las tareas activas procedentes del swimlane ocupan `0..n-1` conservando su orden relativo.
- Eliminación de swimlane con tareas activas y archivadas: solo las activas participan en la fusión; todas las archivadas pasan a `swimlane_id=NULL`, conservan estado, `archived_position`, `archive_origin`, `archived_at` y metadatos, y no alteran la secuencia activa.
- Eliminación de swimlane con varias columnas: cada columna se fusiona de forma independiente y ninguna tarea cambia de `column_id`.
- Eliminación de swimlane y unicidad: la secuencia temporal negativa es única dentro de toda la lista combinada activa de cada columna, antes del cambio de relaciones; tras el `flush` final no hay posiciones activas duplicadas ni huecos dentro del grupo `swimlane_id=NULL` de ninguna columna; el índice parcial futuro puede comprobar la unicidad con `NULLS NOT DISTINCT`. Las archivadas quedan fuera de ambas secuencias.
- Rollback de eliminación de swimlane: un fallo después del `flush` temporal, del cambio de `swimlane_id` o de la normalización revierte posiciones, relaciones, metadatos y asociaciones, sin evento.
- Concurrencia de eliminación de swimlane con movimiento, reordenación, archivado, restauración o eliminación de tareas: se respeta `board_coordination FOR SHARE`, el orden de locks y la revalidación; solo se confirma un estado que mantenga la fusión y las invariantes.
- TSK-070, eliminación de swimlane frente a movimiento concurrente: en PostgreSQL real se crea un tablero con varias columnas y un swimlane objetivo; la lectura inicial de la eliminación observa el swimlane sin tareas en una de las columnas. En paralelo, otra transacción intenta mover una tarea desde otra columna al swimlane y a esa columna inicialmente no afectada. La eliminación adquiere `board_coordination FOR SHARE`, bloquea primero el `Swimlane FOR UPDATE` objetivo y después todas las `BoardColumn` del tablero mediante `SELECT ... FOR UPDATE`, en UUID ascendente. Si el movimiento obtiene primero sus locks en el orden `Swimlane → BoardColumn`, la eliminación espera y, tras adquirir todos los locks, relee e incluye la tarea si el movimiento confirmó antes de continuar. Si la eliminación obtiene primero los locks, el movimiento espera en `Swimlane` sin mantener `BoardColumn`; la eliminación relee, fusiona y confirma, y el movimiento revalida explícitamente el tablero y el swimlane y recibe `SWIMLANE_NOT_FOUND` porque el swimlane ya no existe. La prueba usa dos conexiones, transacciones independientes, barreras y timeouts finitos, no mocks. En ambos órdenes se verifica que no queda ninguna tarea fuera de la fusión, que se conserva `sinAsignarExistente + procedentesDelSwimlane`, que las posiciones activas son únicas y consecutivas, que el rechazo no deja cambios parciales y que no se publica evento antes del commit; la ausencia de deadlock solo se podrá afirmar tras la ejecución real.
- TSK-071, eliminación de swimlane frente a creación concurrente: en PostgreSQL real se crea un tablero con varias columnas y el swimlane objetivo. La eliminación adquiere `board_coordination FOR SHARE`, bloquea primero su `Swimlane FOR UPDATE` y después todas las `BoardColumn` del tablero con `SELECT ... FOR UPDATE`, en UUID ascendente. Otra conexión intenta crear una tarea en una columna y swimlane incluidos en el ámbito de eliminación. Si la creación adquiere primero `Swimlane` y después la columna, confirma y la eliminación espera, vuelve a consultar el conjunto definitivo después de obtener todas las columnas e incluye la tarea en la fusión. Si la eliminación adquiere primero sus locks, la creación espera en `Swimlane` sin mantener `BoardColumn`, revalida explícitamente tablero y swimlane y recibe `SWIMLANE_NOT_FOUND`, sin depender de la FK, sin cambios parciales y sin evento. Una creación sin swimlane omite `Swimlane` y espera directamente en `BoardColumn`. La prueba usa dos conexiones PostgreSQL reales, transacciones independientes, barreras y timeouts finitos; verifica ambos órdenes, registra SQL y `pg_locks`, y no convierte la ausencia de deadlock en una garantía hasta ejecutar la prueba real.
- Restauraciones concurrentes: locks de columnas/grupos/tareas y unicidad/WIP; solo se confirman resultados válidos.
- Restauración alternativa frente a creación concurrente de una primera columna: ambas rutas usan `FOR UPDATE` desde el inicio, se serializan y la restauración confirma la candidata determinada bajo coordinación exclusiva.
- Dos mutaciones de topología concurrentes: creación, eliminación, archivado y reordenación adquieren `FOR UPDATE` directamente y se serializan sin promoción de lock.
- Mutación de topología frente a crear/mover/archivar/eliminar una tarea: la primera usa `FOR UPDATE`, la operación ordinaria `FOR SHARE`; se comprueba la espera y la revalidación posterior.
- Restauración individual concurrente frente a mutación de topología: ambas adquieren su modo desde el principio, la restauración individual usa `FOR UPDATE` aunque el destino original siga activo.
- Restauración alternativa frente a eliminación, archivo y reordenación concurrentes: la candidata se lee de nuevo bajo coordinación exclusiva y el resultado se determina por `(position, id)` confirmado.
- Restauración de columna con varias tareas `COLUMN`: una transacción restaura el lote completo o ninguna tarea, incluyendo rollback después del primer `flush`.
- Dos `flush` de la misma tarea: comprobar incrementos opacos de `@Version`, valores gestionados y respuesta final sin exponer versiones intermedias.
- Reordenaciones concurrentes del mismo grupo: no hay posiciones duplicadas ni huecos.
- TSK-061, archivado de columna frente a movimiento/edición ordinaria de tarea: el archivo de columna es una mutación de topología y adquiere `board_coordination FOR UPDATE` desde el inicio; el movimiento y la edición ordinaria adquieren `FOR SHARE`. Si concurren, el `FOR UPDATE` exclusivo serializa ambas operaciones; la que obtiene el bloqueo después realiza sus comprobaciones funcionales y de estado sobre el estado vigente, sin usar datos obsoletos. El movimiento y la edición ordinaria no usan `FOR UPDATE`, y el estado final no deja tarea activa en columna archivada.
- Archivado y restauración de columna con tareas activas, archivadas por columna y archivadas individualmente: el archivado asigna primero posiciones negativas únicas a todas las tareas activas afectadas, incluidas las que van a archivarse; el primer `flush` ocurre antes de cambiar `archivedAt` y `position=NULL`, y no quedan posiciones negativas persistidas.
- Eliminación confirmada de columna vacía y con tareas activas/archivadas, incluida la última columna; fallo inducido en cada etapa verifica rollback completo y ausencia de evento.
- Verificación de los dos permisos necesarios para eliminar una columna con tareas.
- Operación hija frente a archivado/restauración del tablero: la operación de tablero usa coordinación `FOR UPDATE`; la hija que espera revalida estado confirmado.
- Código concurrente: PostgreSQL decide la única confirmación y la otra recibe `TASK_CODE_ALREADY_EXISTS`.

Los tests registrarán locks/SQL cuando sea necesario y verificarán explícitamente que los escenarios ejecutados no presentan deadlock. No se generalizará esa conclusión a escenarios no ejecutados.

## 14. Trazabilidad

| Requisito | Decisión técnica | Componente | Pruebas |
|---|---|---|---|
| Crear al final y swimlane opcional | DTO sin posición, inserción final | Controller/TaskService/Angular | TSK-001–004, TSK-046 |
| Editar código/título | Task lock en orden global, `@Version` | TaskService/Repository | TSK-008–010, TSK-049 |
| Mover/reordenar | Índice cero-based, columnas UUID, normalización | TaskService/Angular | TSK-015–019, TSK-037, TSK-047 |
| Archivar y guardar posición | `archived_position`, grupo normalizado | TaskService/migración futura | TSK-020, TSK-037 |
| Restauración individual de tarea | §9.1–§9.2: `board_coordination FOR UPDATE` desde el inicio, destino alternativo bajo coordinación exclusiva, locks de columnas/grupos/tareas y rollback atómico | TaskService/TaskRepository | TSK-024–038, TSK-055, TSK-059 |
| Restauración de columna | §8.8–§8.8.1: coordinación exclusiva, lote completo `ArchiveOrigin=COLUMN`, selección alternativa determinista y rollback atómico | ColumnService/TaskRepository | TSK-052–055, TSK-060 |
| WIP por columna | `board_coordination FOR SHARE` más `SELECT ... FOR UPDATE` explícito de `BoardColumn`, recuento en la misma transacción y UUID ascendente para dos columnas | TaskService/ColumnRepository | TSK-021–023, TSK-028–031, TSK-056, TSK-059 |
| Unicidad activa | Índice parcial + traducción constraint | PostgreSQL/handler | TSK-006–007, TSK-033 |
| Permisos | propietario, no miembro, ADMIN lectura | AccessService/Controller/STOMP | TSK-040–043, TSK-050 |
| Coordinación | `board_coordination FOR SHARE` para tareas ordinarias, swimlanes y WIP; después de autorización/estado, `Swimlane FOR UPDATE` solo cuando la operación usa o modifica esa relación, luego `BoardColumn FOR UPDATE` y `Task` en UUID; `FOR UPDATE` directo para tablero, topología de columnas y restauración individual | CoordinationRepository/BoardColumnRepository | TSK-044, TSK-057–059, TSK-065, TSK-070–071 |
| Eliminación de columna con tareas | Confirmación, permisos combinados, dependencias y borrado atómico de activas/archivadas | ColumnService/TaskRepository | TSK-062–064 |
| Eliminación de swimlane | `FOR SHARE`; todas las `BoardColumn` del tablero con `SELECT ... FOR UPDATE` en UUID ascendente antes de releer y bloquear tareas activas y archivadas; fusión por columna de activas con prefijo `NULL` existente y sufijo procedente, una única secuencia temporal negativa para la lista combinada antes del primer `flush`, relaciones después del `flush`, archivadas fuera de la ordenación y normalización atómica; revalidación explícita del swimlane en operaciones que despiertan después del commit | SwimlaneService/TaskRepository | TSK-066–071 |
| Timestamp | flush, Board lock, `GREATEST/clock_timestamp/RETURNING` | BoardRepository/TaskService | TSK-044 |
| Eventos | `TASK_*` amplía el contrato WebSocket de tablero existente; envelope, destino común y `AFTER_COMMIT`, sin sustituir eventos de columnas/swimlanes | Publisher/STOMP | TSK-045, TSK-050 |
| Frontend | signals, REST, STOMP, alternativa móvil | Angular feature | TSK-046–049 |

## 15. Decisiones cerradas

1. El modo de coordinación depende de la operación, por lo que no existe un único modo que comience siempre igual. Las operaciones ordinarias de tareas, las operaciones de swimlanes y las operaciones WIP ordinarias adquieren `board_coordination FOR SHARE`; las mutaciones de topología de columnas —creación, eliminación, archivo, restauración y reordenación— adquieren `board_coordination FOR UPDATE` desde el inicio; y la restauración individual adquiere también `FOR UPDATE` desde el inicio. En todos los casos el orden normativo restante es `autorización/estado → Swimlane condicional → BoardColumn condicional → Task`, con cada conjunto en UUID ascendente. La eliminación de swimlane adquiere el `Swimlane` objetivo y todas las columnas del tablero.
2. No se permite adquirir primero `FOR SHARE` y después promocionarlo a `FOR UPDATE`. Tras adquirir la coordinación correspondiente, una operación que use o modifique una relación con swimlane bloquea primero sus filas `Swimlane`; solo después bloquea sus `BoardColumn` mediante `SELECT ... FOR UPDATE` y luego las tareas. Una operación que no use esa relación omite `Swimlane`, no lo adquiere innecesariamente y puede pasar directamente a `BoardColumn`. En PostgreSQL el lock de columna es incompatible con `FOR UPDATE`, `FOR NO KEY UPDATE`, `FOR SHARE` y `FOR KEY SHARE` sobre la misma fila. La eliminación de swimlane mantiene todos sus locks hasta commit o rollback; por ello ninguna operación válida mantiene una columna mientras espera después por un swimlane.
3. Archivar tarea, individualmente o como parte del archivado de columna, normaliza el grupo y conserva una posición lógica separada en `archived_position`; las tareas ya archivadas individualmente no se transforman.
4. ADMIN global lee cualquier tablero sin ser miembro; no modifica ni se convierte en miembro operativo.
5. Restauración en columna activa con STRICT excedido se rechaza directamente, sin alternativa.
6. Columna original archivada/inexistente usa la primera columna activa horizontal, determinada en una segunda lectura bajo coordinación exclusiva; si no se obtiene esa coordinación, la garantía alternativa no se considera válida.
7. Swimlane eliminado se convierte en `null`.
8. `ArchiveOrigin=COLUMN` se puede restaurar individualmente si la columna ya está activa.
9. WIP usa `WIP_LIMIT_EXCEEDED`; unicidad usa `TASK_CODE_ALREADY_EXISTS`.
10. Creación no acepta posición; movimiento/reordenación sí, con índice no negativo normalizado.
11. WebSocket usa exclusivamente `/topic/boards/{boardId}`, snapshots completos, `AFTER_COMMIT` y GET tras reconexión.
12. `TaskResponse` no contiene `readOnly` ni `wipWarning` permanentes.
13. Una tarea restaurada individualmente se incorpora al grupo según `archived_position`; una restauración de columna restaura atómicamente todas las tareas `ArchiveOrigin=COLUMN`, agrupadas por `swimlaneId`, `archived_position` y UUID.
14. La semántica de `@Version` es opaca para el contrato: cada `flush` puede incrementar la versión una vez por entidad modificada; el servicio no promete al cliente la versión intermedia y debe traducir cualquier conflicto posterior a `RESOURCE_VERSION_CONFLICT`.
15. Las posiciones negativas solo son temporales dentro de una transacción. En un archivado se asignan también a las tareas activas que van a archivarse, antes del primer `flush`; después se establece `archivedAt` y `position=NULL`, se normalizan las tareas activas restantes y solo entonces se confirma. Una tarea archivada confirma `position=NULL` y conserva su posición lógica exclusivamente en `archived_position`; nunca se persiste una posición negativa.
16. Eliminar una columna con tareas está permitido, incluida la última columna: con confirmación y ambos permisos se eliminan atómicamente la columna, todas sus tareas activas y archivadas y sus dependencias, sin trasladarlas.
17. Al eliminar un swimlane, la lectura inicial no determina el conjunto definitivo: tras `board_coordination FOR SHARE` se bloquea primero la fila `Swimlane` objetivo con `SELECT ... FOR UPDATE`, después todas las `BoardColumn` del tablero con `SELECT ... FOR UPDATE` en UUID ascendente y se vuelven a consultar y bloquear, también en UUID ascendente, todas sus tareas activas y archivadas. Todas las tareas del swimlane pasan a `swimlane_id=NULL`, preservando columna, estado de archivo y metadatos; por cada columna, las activas ya sin asignar forman el prefijo y las procedentes del swimlane eliminado el sufijo. La lista activa combinada recibe una única secuencia negativa temporal antes del primer `flush`; solo después se cambian relaciones y se asignan posiciones finales consecutivas desde cero. Las archivadas se actualizan únicamente en `swimlane_id` y no participan en ninguna secuencia de posiciones.
18. Las operaciones WIP ordinarias mantienen `board_coordination FOR SHARE` y serializan el recuento y la modificación mediante `SELECT ... FOR UPDATE` explícito de las filas `BoardColumn`, mantenido hasta commit o rollback; la restauración individual es la excepción y mantiene `board_coordination FOR UPDATE` desde el inicio. Si una operación WIP ordinaria afecta dos columnas, las bloquea en UUID ascendente. El cambio del propio límite WIP usa el mismo mecanismo y valida el uso actual dentro de la misma transacción.

## 16. Verificaciones técnicas previas a implementación

No son decisiones funcionales pendientes, sino comprobaciones de implementación:

- Verificar la dependencia/versiones administradas para Spring WebSocket/STOMP antes de añadirla.
- Comprobar con SQL/logs y `pg_locks` que cada consulta JPA produce el orden y modo de lock descrito.
- Verificar que el SQL explícito de cada consulta `BoardColumn` contiene `SELECT ... FOR UPDATE`, que se mantiene hasta commit o rollback y que no se sustituye accidentalmente por `FOR NO KEY UPDATE`; cualquier uso de `@Lock(PESSIMISTIC_WRITE)` en otras entidades deberá verificarse separadamente y no se considerará prueba del protocolo de `BoardColumn`.
- Verificar para cada operación WIP ordinaria que `board_coordination FOR SHARE` se adquiere antes del `SELECT ... FOR UPDATE` explícito de `BoardColumn`, que ese lock se mantiene hasta commit o rollback, que el recuento y el cambio de límite ocurren en la misma transacción y que dos columnas se bloquean en UUID ascendente. Verificar por separado que la restauración individual adquiere `board_coordination FOR UPDATE` desde el inicio y que, si corresponde, bloquea `Swimlane FOR UPDATE` antes de `BoardColumn FOR UPDATE`; sin relación de swimlane, verificar que ese nivel se omite.
- Ejecutar dos conexiones reales para validar que `board_coordination FOR SHARE` se mantiene para swimlanes y que, cuando una creación/movimiento usa la relación, `Swimlane FOR UPDATE` precede a `BoardColumn FOR UPDATE` en UUID ascendente; sin esa relación, la operación omite `Swimlane`. Registrar SQL y `pg_locks`, sin tratar como garantía una simulación con mocks.
- Instrumentar dos `flush` en una misma transacción y comprobar el número real de incrementos de `@Version`, el estado del contexto de persistencia y el mapeo de una excepción de optimistic locking posterior.
- Confirmar la excepción anidada de PostgreSQL/Hibernate para mapear unicidad a `TASK_CODE_ALREADY_EXISTS`.
- Definir la migración nueva para `archived_position` sin modificar V1–V7 y validar su compatibilidad con Hibernate `ddl-auto: validate`.
- Crear en una migración futura el índice único parcial de posiciones descrito en §2.2, previa detección y resolución de duplicados, y verificar en PostgreSQL que la normalización con la banda negativa temporal descrita en §7.2 respeta ese índice y el tratamiento `NULLS NOT DISTINCT` requerido, y que ninguna tarea archivada confirma una posición negativa.
- Confirmar handshake, CSRF, autorización STOMP y lifecycle del cliente con Angular/RxJS existentes.
- Confirmar cleanup y aislamiento de las pruebas PostgreSQL reales.
- Regularizar antes de implementar el estado de Git de boards, migraciones, pruebas y documentos.
- La eliminación de swimlane mantiene `board_coordination FOR SHARE`, bloquea primero su fila `Swimlane` con `SELECT ... FOR UPDATE` y después todas las filas `BoardColumn` del tablero con `SELECT ... FOR UPDATE` en UUID ascendente; las operaciones que modifican la misma fila siguen el orden `Swimlane UUID → BoardColumn UUID → Task UUID`. Este protocolo y las revalidaciones posteriores de movimiento y creación deben validarse con PostgreSQL real mediante TSK-066, TSK-070 y TSK-071, incluidos ambos órdenes de adquisición de locks, barreras y timeouts finitos.
- Verificar en TSK-066, TSK-070 y TSK-071 que la secuencia negativa temporal se asigna una sola vez sobre la lista activa combinada de cada columna, que el primer `flush` ocurre antes del cambio de `swimlane_id`, y que las tareas archivadas no reciben posiciones temporales.

## 17. Riesgos y limitaciones

- El dominio de boards y V5–V7 no está versionado en el estado auditado; se debe regularizar antes de implementación.
- WebSocket/STOMP no existe todavía en backend ni frontend.
- La posición lógica archivada requiere una migración futura del incremento; esta revisión no modifica migraciones.
- El protocolo fuerte de restauración alternativa y de topología usa coordinación exclusiva como excepción autorizada; la garantía está diseñada, pero no se declara implementada hasta medirla en PostgreSQL real.
- El SQL efectivo y la evolución de `@Version` con varios `flush` siguen siendo hechos de implementación que deben medirse en PostgreSQL/Hibernate reales.
- No existe todavía feature Angular de tareas; los nombres frontend son diseño, no inventario existente.
- No hay replay histórico; la recuperación es GET completo.
- La búsqueda será simple por código/título, sin paginación ni ranking.
- Ninguna prueba de tareas, WebSocket o concurrencia de tareas se declara ejecutada.

## 18. Criterios de aprobación

La auditoría de Rev18 no deja contradicciones conocidas en el diseño documental. El protocolo normativo es: coordinación `FOR SHARE` para operaciones ordinarias y WIP; coordinación `FOR UPDATE` para topología, restauración individual y tablero; después, siempre `Swimlane → BoardColumn → Task` cuando esos niveles participan, con cada conjunto ordenado por UUID. `BoardColumn` se bloquea exclusivamente mediante SQL explícito `SELECT ... FOR UPDATE`; `@Lock(PESSIMISTIC_WRITE)` no se considera evidencia equivalente. La eliminación de swimlane bloquea primero su fila, después todas las columnas y finalmente relee y bloquea tareas. Las operaciones que puedan modificar un swimlane respetan el mismo prefijo de orden; las que no tocan esa relación omiten el nivel.

La auditoría documental del protocolo está cerrada y el diseño queda **APROBADO — REFERENCIA TÉCNICA DEFINITIVA**. Esto no significa que la implementación esté probada: el estado actual V5–V7, las entidades y servicios existentes todavía requieren la implementación autorizada, V8, pruebas de tareas y pruebas concurrentes reales. Esta aprobación autoriza esa fase posterior, pero no permite declarar ahora ningún requisito implementado.

La aprobación documental no implica que la funcionalidad esté implementada. Una fase separada deberá crear código, migración y dependencias autorizadas, ejecutar las pruebas descritas y presentar resultados reales.

---

**Fin del documento — Revisión 18, aprobada como referencia técnica definitiva**
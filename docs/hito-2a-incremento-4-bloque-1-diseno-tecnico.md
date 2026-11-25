# Diseño técnico — Hito 2a, Incremento 4, Bloque 1
## Lecturas de tareas, contratos REST y coordinación de acceso

**Proyecto:** Kanban  
**Especificación funcional:** [`hito-2a-especificacion-funcional-v0.4.md`](hito-2a-especificacion-funcional-v0.4.md)  
**Referencia técnica normativa:** [`hito-2a-incremento-4-diseno-tecnico-rev-18.md`](hito-2a-incremento-4-diseno-tecnico-rev-18.md)  
**Estado:** diseño aprobado para preparar la implementación; no implementado ni validado  
**Fecha:** 21/11/2026

> Este documento concreta la aplicación de Rev18 al Bloque 1. Rev18 sigue siendo la referencia normativa completa del Incremento 4 y no se reproduce íntegramente aquí.

> **Sustitución parcial (24/11/2026).** [`ADR-001-coordinacion-por-tablero.md`](ADR-001-coordinacion-por-tablero.md) sustituye en este documento:
> - la regla de que las lecturas adquieren `board_coordination FOR SHARE`: las lecturas pasan a no bloquear;
> - la §7 completa;
> - el código de tarea no encontrada, que pasa a `TASK_NOT_FOUND`.
>
> Las correcciones se implementan según [`cline/UC-01-unidad-correctiva-incremento-4.md`](cline/UC-01-unidad-correctiva-incremento-4.md).

---

## 1. Objetivo y alcance

El Bloque 1 cubre la base de las operaciones de tareas: contratos REST de lectura, DTO de respuesta, consultas activas y archivadas, autorización, ordenación visual y coordinación transaccional. También incluye las correcciones transversales de locks necesarias para que las operaciones de configuración existentes respeten Rev18.

### Decisiones aprobadas

- Se implementan cuatro lecturas: listado activo, detalle activo, listado archivado y detalle archivado.
- El listado activo admite los filtros `q`, `columnId`, `swimlaneId` y `unassigned`.
- El listado archivado admite únicamente el filtro `q`.
- No se incorpora paginación.
- `unassigned=true` combinado con `swimlaneId` devuelve HTTP 400.
- Un filtro inexistente o perteneciente a otro tablero devuelve HTTP 404 con `COLUMN_NOT_FOUND` o `SWIMLANE_NOT_FOUND`.
- Un USER miembro puede leer; un ADMIN global puede leer cualquier tablero en solo lectura.
- Los tableros archivados son legibles, pero no modificables.
- Se utiliza un único `TaskResponse`, sin `archivedPosition` ni entidades JPA.
- «Sin asignar» (`swimlaneId = null`) aparece siempre al final de los swimlanes nombrados de su columna.
- Las lecturas adquieren `board_coordination FOR SHARE` en la misma transacción que autorización, validación y consulta.

### Se implementará

- `TaskResponse`, servicio de consultas y controlador REST.
- Proyecciones o consultas DTO con joins de columna y swimlane.
- Validación de filtros y reutilización de errores existentes.
- Ordenación visual y determinista.
- Selección explícita del modo de coordinación SHARE/UPDATE.
- Correcciones de `ColumnService` y `SwimlaneService` exigidas por Rev18.

### Dependencias, correcciones y exclusiones

`BoardChildAccessService` debe permitir SHARE/UPDATE sin promocionar SHARE a UPDATE. Cada operación de configuración debe usar el modo de coordinación que Rev18 le asigna; en particular, WIP usa `board_coordination FOR SHARE` y bloquea la fila `BoardColumn` mediante SQL explícito `SELECT ... FOR UPDATE`. Las restantes operaciones conservarán el modo específico exigido por Rev18.

Quedan fuera la creación, edición, movimiento, reordenación, archivado, restauración y eliminación de tareas; eventos `AFTER_COMMIT`, WebSocket/STOMP, frontend, permisos granulares de Hito 2b y migraciones nuevas. Las mutaciones se abordarán en bloques posteriores.

---

## 2. Estado actual de la implementación

La comprobación estática contra código y migraciones confirma:

- `Task` existe con tablero, columna, `swimlaneId` nullable, código, título, `position`, `archivedPosition`, fechas, archivado, origen y `@Version`.
- Las migraciones V5–V9 existen. V8 añade `archived_position`, permite `position` nula para archivadas y crea el índice parcial de posiciones activas; V9 exige posición para activas.
- `BoardColumn.position` y `Swimlane.position` son persistentes y no nulas. Las columnas archivadas conservan su posición.
- No existe todavía `TaskService` ni `TaskController` para el ciclo de vida de tareas.
- `TaskRepository` es parcial: sus consultas actuales no cubren todos los contratos ni el orden visual con joins. El listado actual usa el identificador de columna, no su posición ni la posición del swimlane.
- `BoardChildAccessService` siempre adquiere `board_coordination FOR SHARE`; debe ampliarse para seleccionar SHARE o UPDATE.
- `ColumnService` y `SwimlaneService` contienen desviaciones de locks y secuencias que deben corregirse conforme a Rev18, incluido el uso actual de `@Lock(PESSIMISTIC_WRITE)` en repositorios.
- No se requiere una migración para las consultas ni para la ordenación de este bloque.

Estas son desviaciones pendientes, no adaptaciones silenciosas del diseño.

---

## 3. Contratos REST de lectura

### 3.1. Listado activo

```http
GET /api/boards/{boardId}/tasks
```

Devuelve tareas activas del tablero, excluyendo tareas archivadas y tareas de columnas archivadas.

Filtros opcionales:

| Parámetro | Semántica |
|---|---|
| `q` | Busca por código o título, tras recortar espacios exteriores. |
| `columnId` | Restringe a una columna del tablero. |
| `swimlaneId` | Restringe a un swimlane del tablero. |
| `unassigned` | Con `true`, restringe a `swimlane_id IS NULL`. |

No existe ruta específica por columna; se utiliza `columnId`.

Reglas:

- `unassigned=true` con `swimlaneId`: HTTP 400, `VALIDATION_ERROR`.
- `columnId` inexistente o de otro tablero: HTTP 404, `COLUMN_NOT_FOUND`.
- `swimlaneId` inexistente o de otro tablero: HTTP 404, `SWIMLANE_NOT_FOUND`.
- No se revela la existencia o pertenencia de recursos de otro tablero.
- Filtro válido sin tareas: HTTP 200 con `[]`.
- Sin paginación.

### 3.2. Detalle activo

```http
GET /api/boards/{boardId}/tasks/{taskId}
```

Devuelve una tarea activa visible perteneciente al tablero. Una tarea archivada, inexistente, de otro tablero o no visible se trata como no disponible mediante el formato de error existente.

### 3.3. Listado archivado

```http
GET /api/boards/{boardId}/tasks/archived
```

Devuelve tareas archivadas del tablero, incluidas las procedentes de columnas archivadas. Acepta `q` por código o título y no filtra por el estado actual de la columna.

### 3.4. Detalle archivado

```http
GET /api/boards/{boardId}/tasks/archived/{taskId}
```

Devuelve exclusivamente una tarea archivada perteneciente al tablero, aunque proceda de una columna archivada. Una tarea activa no se devuelve por esta ruta. La ruta separada evita ambigüedad con el detalle activo.

### 3.5. Autorización

- USER propietario o miembro autorizado: lectura permitida.
- USER no miembro: recurso no disponible.
- ADMIN global: lectura de cualquier tablero, activo o archivado, aunque no sea miembro.
- ADMIN no se registra como miembro operativo y solo tiene acceso de lectura.
- Un tablero archivado puede leerse, pero no modificarse.

El formato existente es `{ "code": "...", "message": "..." }`, gestionado por `GlobalExceptionHandler` y `ErrorCode`. No se crean códigos nuevos.

---

## 4. DTO de respuesta

Se utilizará un único `TaskResponse` para listados y detalles activos y archivados:

```text
id
boardId
columnId
swimlaneId
code
title
position
archived
archivedAt
archiveOrigin
createdAt
updatedAt
version
```

Reglas:

- `archived` se deriva de `archivedAt != null`.
- `position` puede ser nula para archivadas.
- `archivedPosition` no se expone.
- Posiciones y UUID auxiliares de ordenación no se exponen.
- No se serializan entidades JPA ni relaciones completas.
- No se incorporan permisos, eventos, avisos WIP ni campos posteriores.

La forma concreta seguirá las convenciones DTO existentes, como los `record` `ColumnResponse` y `SwimlaneResponse`.

---

## 5. Consultas y estrategia de persistencia

Las consultas serán proyecciones o consultas DTO con los campos del contrato y los auxiliares de ordenación. La estrategia es:

```text
Task JOIN BoardColumn LEFT JOIN Swimlane
```

El `LEFT JOIN` conserva tareas sin swimlane. Las condiciones deben mantener:

```text
task.board_id = :boardId
task.column_id = board_column.id
board_column.board_id = task.board_id
task.swimlane_id = swimlane.id, cuando no sea null
swimlane.board_id = task.board_id
```

Listado activo:

```text
task.archived_at IS NULL
board_column.archived_at IS NULL
```

Listado archivado:

```text
task.archived_at IS NOT NULL
```

El archivo no excluye columnas archivadas.

Campos auxiliares:

```text
board_column.position
board_column.id
swimlane.position
swimlane.id
task.position o task.archived_position
task.id
```

No se cargarán entidades completas ni se accederá posteriormente a relaciones lazy. La validación de filtros se acota al `boardId` antes del listado. Así se evitan accesos N+1 y filtrados cruzados.

---

## 6. Ordenación contractual

La ordenación respeta la posición visual. Los UUID son desempates únicamente cuando coinciden posiciones.

### Columnas

```text
board_column.position ASC
board_column.id ASC
```

V5 solo crea un índice no único sobre `(board_id, position)`, por lo que dos columnas pueden compartir posición.

### Swimlanes nombrados

```text
swimlane.position ASC
swimlane.id ASC
```

V5 solo crea un índice no único sobre `(board_id, position)`, por lo que dos swimlanes pueden compartir posición.

### Tareas activas

```text
board_column.position ASC
board_column.id ASC
grupo de swimlane (nombrados antes que NULL)
swimlane.position ASC
swimlane.id ASC
task.position ASC
task.id ASC
```

`swimlaneId = null` va siempre al final de los swimlanes nombrados de su columna. El grupo debe expresarse explícitamente, no depender del orden implícito de `NULL`.

V8 crea:

```sql
UNIQUE (column_id, swimlane_id, position) NULLS NOT DISTINCT
WHERE archived_at IS NULL
```

La posición activa es única solo dentro de cada combinación de columna y swimlane, incluido el grupo NULL de cada columna.

### Tareas archivadas

```text
board_column.position ASC
board_column.id ASC
grupo de swimlane (nombrados antes que NULL)
swimlane.position ASC
swimlane.id ASC
task.archived_position ASC
task.id ASC
```

`archivedPosition` no tiene restricción de unicidad; el UUID de tarea garantiza estabilidad ante empates o valores nulos.

Las columnas archivadas conservan `board_column.position`, suficiente para ordenar sus tareas archivadas. No se necesita posición archivada de columna, cambio de modelo ni migración. El tratamiento de NULL debe ser explícito.

---

## 7. Protocolo transaccional y locks

Rev18 es la referencia normativa. Para lecturas:

```text
board_coordination FOR SHARE
→ autorización del tablero
→ validación de filtros
→ consulta de tareas
```

Todo se ejecuta en una única transacción de solo lectura; no se adquiere el lock en una transacción distinta.

No se necesitan locks de fila de `BoardColumn`, `Swimlane` o `Task` en estas consultas si las mutaciones respetan Rev18. Las lecturas adquieren SHARE y las mutaciones que puedan cambiar orden o pertenencia adquieren primero `board_coordination FOR UPDATE`; el SHARE impide que obtengan el exclusivo hasta terminar la lectura.

Esta protección depende del protocolo y no cubre actualizaciones arbitrarias que no bloqueen coordinación.

Correcciones transversales pendientes:

- `BoardChildAccessService` debe seleccionar SHARE o UPDATE.
- Las mutaciones de configuración deben usar `board_coordination FOR UPDATE` cuando Rev18 lo exige.
- No usar SHARE para después promover a UPDATE.
- `BoardColumn` debe bloquearse con SQL explícito `SELECT ... FOR UPDATE`, no sustituyéndolo por `@Lock(PESSIMISTIC_WRITE)`.
- Mantener el orden global:

```text
board_coordination
→ Swimlane
→ BoardColumn (UUID ascendente)
→ Task (UUID ascendente)
```

Si una operación posterior requiere una decisión que Rev18 deja abierta, se resolverá al analizar esa operación concreta.

---

## 8. Criterios de aceptación

### Verificables en este bloque

- Funcionan las cuatro rutas con autorización y errores acordados.
- USER miembro y ADMIN obtienen la visibilidad correspondiente.
- Tableros archivados son legibles y no modificables.
- Filtros, errores 400/404 y listas vacías cumplen el contrato.
- «Sin asignar» aparece al final.
- El orden respeta posiciones visuales y UUID de desempate, incluso con posiciones repetidas.
- Archivadas se ordenan mediante `archivedPosition`.
- No se exponen `archivedPosition` ni entidades JPA.
- No hay N+1 evitable.
- SHARE, autorización, validación y consulta se ejecutan en una sola transacción.
- No se introducen migraciones innecesarias.

### Validación de concurrencia posterior

Requiere pruebas posteriores: lectura frente a mutación UPDATE, ausencia de promoción SHARE→UPDATE, orden global de locks, serialización de archivado/restauración/reordenación/eliminación y relectura bajo locks Rev18.

---

## 9. Pruebas previstas

No se ejecutan pruebas en esta tarea documental.

### Unitarias

Lecturas activas y archivadas; filtros y combinaciones inválidas; autorización por rol y pertenencia; recursos inexistentes o de otro tablero; posiciones repetidas; «Sin asignar» al final; derivación de `archived`; y ausencia de `archivedPosition` en la serialización.

### Integración

Con PostgreSQL real y base aislada: joins y pertenencia, orden activo y archivado, filtros, estados de columna archivada, ausencia de N+1 y transacción única de coordinación y lectura.

### Concurrencia posterior

Se mantiene como validación posterior del Incremento 4 con PostgreSQL real, transacciones independientes, barreras, timeouts finitos y comprobación de locks efectivos.

---

## 10. Exclusiones y cuestiones posteriores

Este documento no adelanta ni sustituye los bloques posteriores ni cambia el alcance de los cinco bloques aprobados. El ciclo de vida mutacional de tareas, WIP aplicado a tareas, archivado/restauración, conflictos de código, eventos, WebSocket, frontend, permisos granulares y pruebas completas de concurrencia quedan para fases posteriores.

No se declara implementada, probada, validada, consolidada ni publicada ninguna capacidad sin evidencia correspondiente.

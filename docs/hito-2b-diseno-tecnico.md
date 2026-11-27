# Hito 2b — Diseño técnico (unidad 2b-0)

- **Estado:** APROBADO por el PO el 27/11/2026, con las decisiones PO-1 a PO-9 de §10.
- **Parte de:** [`hito-2b-especificacion-funcional-v1.0.md`](hito-2b-especificacion-funcional-v1.0.md) (aprobada). Respeta [`ADR-001`](ADR-001-coordinacion-por-tablero.md) (coordinación por tablero), [`ADR-002`](ADR-002-modelo-de-trabajo.md) y [`ADR-003`](ADR-003-testcontainers-y-ci.md).
- **Marcas:** **[PO-n]** es algo que la especificación no fijaba y que ha decidido el PO (§10). Lo demás es decisión técnica. Resumen de las decisiones en §10.

## 1. Punto de partida (código en `530bce2`)

- `board_member` (V5) solo guarda `board_id`, `user_id` y `joined_at`. Cada tablero tiene una única fila: la de su propietario.
- El trigger diferido `kanban_validate_board_owner_membership` (V5, reescrito en V7) exige que el propietario sea miembro. Se dispara en `board` (`INSERT`, `UPDATE OF owner_id`) y en `board_member` (`INSERT`, `DELETE`, `UPDATE OF board_id, user_id`).
- Escrituras: `BoardChildAccessService.lockForWrite` (17 llamadas: 7 en `ColumnService`, 4 en `SwimlaneService`, 6 en `TaskService`) y `BoardService.lockForModification` (3). Las dos exigen ser USER y propietario. Con la creación de tableros salen las 21 escrituras que cita la especificación (§11 dice «18 + 3»; son 17 + 3 + crear tablero, que no depende de ningún tablero existente).
- Lecturas: `authorizeRead` deja pasar a cualquier miembro o al ADMIN. Ya sirve tal cual para el 2b, y también `BoardSubscriptionInterceptor`, que la usa.
- `BoardResponse.accessType` vale siempre `"OWNER"`; el frontend no lo usa. La pantalla decide con `canEdit() = ownerId === yo` (en `board-page.ts` y `task-archive.ts`).

## 2. Cómo se guardan los permisos

### 2.1 Doce columnas booleanas en `board_member`

| Grupo | Permiso (§4) | `BoardPermission` | Columna |
|---|---|---|---|
| Tareas | Crear y editar tareas | `TASK_EDIT` | `perm_task_edit` |
| | Mover tareas | `TASK_MOVE` | `perm_task_move` |
| | Archivar y restaurar tareas | `TASK_ARCHIVE` | `perm_task_archive` |
| | Eliminar tareas | `TASK_DELETE` | `perm_task_delete` |
| Configuración | Gestionar columnas | `COLUMN_MANAGE` | `perm_column_manage` |
| | Eliminar columnas | `COLUMN_DELETE` | `perm_column_delete` |
| | Gestionar swimlanes | `SWIMLANE_MANAGE` | `perm_swimlane_manage` |
| | Eliminar swimlanes | `SWIMLANE_DELETE` | `perm_swimlane_delete` |
| Administración | Editar el tablero | `BOARD_EDIT` | `perm_board_edit` |
| | Archivar y restaurar el tablero | `BOARD_ARCHIVE` | `perm_board_archive` |
| Colaboración | Añadir y retirar miembros | `MEMBERS_MANAGE` | `perm_members_manage` |
| | Cambiar permisos de otros miembros | `PERMISSIONS_MANAGE` | `perm_permissions_manage` |

- Todas `BOOLEAN NOT NULL DEFAULT FALSE`: una fila insertada sin permisos es un Lector, que es lo más seguro.
- Se añade `version BIGINT NOT NULL DEFAULT 0` a `board_member` (`@Version` en la entidad), para el «dos personas a la vez» de §6.
- **No se guarda el perfil** (§5: se guardan los permisos, no la plantilla). El perfil que se muestra se deduce: si los permisos coinciden exactamente con Lector, Básico o Colaborador, ese nombre; si no, «A medida». **[PO-1]**
- En Java: `enum BoardPermission` con los 12 valores; `BoardMember` mapea las 12 columnas y ofrece `EnumSet<BoardPermission> permissions()` y `setPermissions(Set<BoardPermission>)`. Fábrica `BoardMember.owner(board, user)` con los 12 activos.
- Perfiles fijos en `enum BoardProfile { READER, BASIC, COLLABORATOR }` con sus permisos (§5, D4); `CUSTOM` es lo que no coincide con ninguno.
- Descartado: una lista (`text[]`) o una máscara de bits, que se leen peor en SQL y complican el trigger; una tabla hija con una fila por permiso, que obliga a versionar 12 filas como una sola cosa. Añadir un permiso en el futuro es una columna más con `DEFAULT FALSE` y la misma migración pone `TRUE` a los propietarios.

### 2.2 El propietario lo tiene todo, garantizado por la base

Su fila de `board_member` tiene los 12 permisos activos. El servicio nunca le deja tocarla (§6, regla 2), y el trigger del propietario lo vigila como última barrera: el propietario debe ser miembro **y** tener los 12 permisos. Así la comprobación de permisos (§3) solo lee la fila del miembro, sin un caso especial para el propietario, y pasar la propiedad (§4.7) deja al antiguo propietario con todo sin hacer nada más, como pide §6.

### 2.3 Migración `V10__board_member_permissions.sql`

```sql
ALTER TABLE board_member
    ADD COLUMN perm_task_edit          BOOLEAN NOT NULL DEFAULT FALSE,
    -- ... las 12 columnas de la tabla de §2.1 ...
    ADD COLUMN perm_permissions_manage BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN version                 BIGINT  NOT NULL DEFAULT 0,
    ADD CONSTRAINT chk_board_member_version_non_negative CHECK (version >= 0);

-- Tableros existentes: su única fila es la del propietario, que conserva todo.
UPDATE board_member bm
   SET perm_task_edit = TRUE, /* ... las 12 ... */ perm_permissions_manage = TRUE
  FROM board b
 WHERE b.id = bm.board_id AND b.owner_id = bm.user_id;

-- Nueva condición del propietario: miembro con los 12 permisos.
CREATE OR REPLACE FUNCTION kanban_board_owner_ok(p_board UUID) RETURNS boolean
LANGUAGE sql STABLE AS $$
    SELECT NOT EXISTS (
        SELECT 1 FROM board b
        WHERE b.id = p_board
          AND NOT EXISTS (
              SELECT 1 FROM board_member bm
              WHERE bm.board_id = b.id AND bm.user_id = b.owner_id
                AND bm.perm_task_edit AND /* ... las 12 ... */ bm.perm_permissions_manage))
$$;

-- kanban_validate_board_owner_membership: misma estructura que V7 (tablero nuevo y antiguo
-- en un UPDATE de board_member), pero llama a kanban_board_owner_ok(...) en los dos ramales.
CREATE OR REPLACE FUNCTION kanban_validate_board_owner_membership() ... ;

-- El trigger de board_member tiene que vigilar también los cambios de permisos.
DROP TRIGGER trg_board_owner_member_from_member ON board_member;
CREATE CONSTRAINT TRIGGER trg_board_owner_member_from_member
AFTER INSERT OR DELETE OR UPDATE ON board_member
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW EXECUTE FUNCTION kanban_validate_board_owner_membership();
```

- No inserta filas: los tableros existentes siguen con un solo miembro (criterio 12).
- Una fila que no sea del propietario no puede existir hoy (la aplicación no las crea); si alguien la hubiera puesto a mano, queda como Lector.
- El trigger de `board` (`UPDATE OF owner_id`) no cambia: con la función nueva ya comprueba que el nuevo propietario lo tenga todo.
- Al borrar un tablero, las filas de `board_member` se borran en cascada y la función no encuentra el tablero: sigue sin fallar, como en V7.
- Consecuencia para las pruebas: las que insertan la fila del propietario con JDBC o con `new BoardMember(board, user)` y confirman la transacción (por ejemplo `SwimlaneRollbackIntegrationTest`) fallarían en el commit. En 2b-1 pasan a usar `BoardMember.owner(...)` o un ayudante de prueba común.

## 3. Comprobación de permisos en un solo sitio

### 3.1 `BoardChildAccessService` pasa a ser la única puerta de escritura

`BoardService.lockForModification` desaparece y las 20 operaciones que dependen de un tablero usan:

```java
Board lockForWrite(UUID boardId, UserDetails principal, BoardPermission... required);
Board lockForBoardRestore(UUID boardId, UserDetails principal);          // solo restaurar el tablero
BoardWriteAccess lockForMembership(UUID boardId, UserDetails principal,  // operaciones de miembros (§4)
                                   ArchivedBoard rule, BoardPermission... required);
```

Orden fijo de las comprobaciones, todas dentro de la misma transacción:

1. `board_coordination FOR UPDATE` (ADR-001 D1). Si no existe: 404 `BOARD_NOT_FOUND`.
2. Usuario de la sesión. Si no hay: 401 `AUTHENTICATION_REQUIRED`.
3. ADMIN global: 403 `INSUFFICIENT_PERMISSIONS` (como hoy: solo lee).
4. Fila de `board_member` del usuario. Si no es miembro: 404 `BOARD_NOT_FOUND` (no se revela que el tablero existe).
5. Le falta **cualquiera** de los permisos pedidos: 403 `INSUFFICIENT_PERMISSIONS`.
6. Tablero archivado: 409 `BOARD_ARCHIVED`. `lockForBoardRestore` hace lo contrario: lo exige archivado (si no, 409 `BOARD_ALREADY_ACTIVE`).

Como los permisos se leen **después** del lock del tablero, una escritura y la retirada o el recorte de ese mismo miembro se ponen en fila: o la escritura termina antes, o ve ya los permisos nuevos. No hay ventana en la que alguien retirado escriba.

Cambios de comportamiento: un miembro sin permiso recibe 403 donde hoy un no propietario recibiría 404 (antes no había miembros que no fueran propietarios). En un tablero archivado, editar con versión vieja da ahora `BOARD_ARCHIVED` en lugar de `RESOURCE_VERSION_CONFLICT`, y archivarlo otra vez da `BOARD_ARCHIVED` en lugar de `BOARD_ALREADY_ARCHIVED`; todos son 409 y ninguna prueba ni la pantalla dependen de esa diferencia.

### 3.2 Qué pide cada operación

| # | Operación | Servicio | Permisos |
|---|---|---|---|
| 1 | Editar el tablero | `BoardService.update` | `BOARD_EDIT` |
| 2 | Archivar el tablero | `BoardService.archive` | `BOARD_ARCHIVE` |
| 3 | Restaurar el tablero | `BoardService.restore` | `BOARD_ARCHIVE` (con `lockForBoardRestore`) |
| 4 | Crear columna | `ColumnService.create` | `COLUMN_MANAGE` |
| 5 | Renombrar columna | `ColumnService.rename` | `COLUMN_MANAGE` |
| 6 | Reordenar columna | `ColumnService.reorder` | `COLUMN_MANAGE` |
| 7 | Configurar WIP | `ColumnService.configureWip` | `COLUMN_MANAGE` |
| 8 | Archivar columna | `ColumnService.archive` | `COLUMN_MANAGE` + `TASK_ARCHIVE` (siempre, aunque esté vacía: «no hay atajos») |
| 9 | Restaurar columna | `ColumnService.restore` | `COLUMN_MANAGE` + `TASK_ARCHIVE` (siempre) |
| 10 | Eliminar columna | `ColumnService.delete` | `COLUMN_DELETE`; además `TASK_DELETE` si `expectedTaskCount > 0` |
| 11 | Crear swimlane | `SwimlaneService.create` | `SWIMLANE_MANAGE` |
| 12 | Renombrar swimlane | `SwimlaneService.rename` | `SWIMLANE_MANAGE` |
| 13 | Reordenar swimlane | `SwimlaneService.reorder` | `SWIMLANE_MANAGE` |
| 14 | Eliminar swimlane | `SwimlaneService.delete` | `SWIMLANE_DELETE` (sus tareas pasan a «Sin asignar», no se borran) |
| 15 | Crear tarea | `TaskService.create` | `TASK_EDIT` |
| 16 | Editar tarea | `TaskService.update` | `TASK_EDIT` |
| 17 | Mover o reordenar tarea | `TaskService.move` | `TASK_MOVE` |
| 18 | Archivar tarea | `TaskService.archive` | `TASK_ARCHIVE` |
| 19 | Restaurar tarea | `TaskService.restore` | `TASK_ARCHIVE` |
| 20 | Eliminar tarea (activa o archivada) | `TaskService.delete` | `TASK_DELETE` |
| 21 | Crear tablero | `BoardService.create` | Ninguno de tablero: cualquier USER, como hoy |

**Eliminar columna:** la regla «con tareas exige también Eliminar tareas» se decide con `expectedTaskCount`, que el cliente ya manda (ADR-001 D4), y no con el recuento real. Así los dos permisos se piden en la misma llamada de entrada. Es seguro: si el recuento real no coincide con el enviado, la operación se rechaza igualmente con 409 sin borrar nada. Si se manda 0 y la columna tiene tareas, hay 409; si se mandan 3 sin `TASK_DELETE`, hay 403.

**Regla verificable en revisión (amplía ADR-001, regla 1):** todo método de escritura sobre un tablero empieza llamando a `lockForWrite`, `lockForBoardRestore` o `lockForMembership` con sus permisos, y ningún servicio vuelve a comparar `ownerId` para autorizar.

## 4. Miembros: contratos REST

Todas las escrituras empiezan con `lockForMembership` (coordinación por tablero, ADR-001 D1), terminan con `finishWrite` (avisos tras el commit, §5) y validan versión como el resto. El orden de las comprobaciones es el de §3.1, y después: miembro objetivo (404), reglas de §6 (409) y versión (409).

**`MemberResponse`:** `{ userId, username, displayName, active, owner, permissions: [BoardPermission], profile: "OWNER"|"READER"|"BASIC"|"COLLABORATOR"|"CUSTOM", version, joinedAt }`. Nunca el correo.

**Códigos de error nuevos** (con su mensaje en `GlobalExceptionHandler`):

| Código | HTTP | Cuándo |
|---|---|---|
| `MEMBER_NOT_FOUND` | 404 | El usuario indicado no es miembro del tablero |
| `MEMBER_ALREADY_EXISTS` | 409 | Ya es miembro |
| `MEMBER_INACTIVE` | 409 | Pasar la propiedad a un usuario desactivado |
| `BOARD_OWNER_PROTECTED` | 409 | Retirar al propietario, cambiarle permisos o que el propietario salga |
| `SELF_MEMBERSHIP_CHANGE` | 409 | Cambiarse los propios permisos, retirarse con `DELETE` (para eso está «salir») o pasarse la propiedad a uno mismo |

Se reutilizan `BOARD_NOT_FOUND`, `INSUFFICIENT_PERMISSIONS`, `BOARD_ARCHIVED`, `USER_NOT_FOUND`, `RESOURCE_VERSION_CONFLICT` y `VALIDATION_ERROR`.

### 4.1 Listar miembros — `GET /api/boards/{boardId}/members`

- Cualquier miembro y el ADMIN **[PO-4]**. No miembro: 404. Sin lock (lectura, ADR-001 D1.4).
- 200 `[MemberResponse]`: el propietario primero y después por nombre. Incluye a los desactivados con `active: false` (§3).

### 4.2 Perfiles — `GET /api/board-profiles`

- 200 `[{ code: "READER"|"BASIC"|"COLLABORATOR", permissions: [...] }]`. El servidor es la única fuente de las plantillas; la pantalla las usa para rellenar el diálogo.

### 4.3 Buscar usuarios — `GET /api/boards/{boardId}/member-candidates?q=`

- Exige `MEMBERS_MANAGE` (sin él, o ADMIN: 403). Lectura sin lock.
- Busca `q` sin distinguir mayúsculas dentro de `username` y `display_name`. Devuelve como mucho 10, ordenados por nombre: `[{ userId, username, displayName }]`.
- Excluye a los desactivados (§6), a los ADMIN y a quien ya es miembro; `q` debe tener al menos 2 caracteres tras quitar espacios (si no, 400 `VALIDATION_ERROR`). **[PO-2]**

### 4.4 Añadir — `POST /api/boards/{boardId}/members`

- Cuerpo `{ userId, permissions: [BoardPermission] }`. La pantalla envía los permisos del perfil elegido.
- Exige `MEMBERS_MANAGE`. Si los permisos no coinciden con un perfil fijo («A medida»), exige además `PERMISSIONS_MANAGE`. **[PO-5]**
- 201 `MemberResponse`. Errores: 404 `USER_NOT_FOUND` (no existe, está desactivado o es ADMIN), 409 `MEMBER_ALREADY_EXISTS`, 400 `VALIDATION_ERROR` (permiso desconocido o lista ausente).
- El duplicado se detecta bajo el lock del tablero; la clave primaria `(board_id, user_id)` es la barrera final.

### 4.5 Cambiar permisos — `PUT /api/boards/{boardId}/members/{userId}/permissions`

- Cuerpo `{ permissions: [BoardPermission], expectedVersion }`. Sustituye el conjunto entero.
- Exige `PERMISSIONS_MANAGE`. Puede dar cualquier permiso aunque no lo tenga (§6, regla 4, D3).
- 200 `MemberResponse`. Errores: 404 `MEMBER_NOT_FOUND`, 409 `SELF_MEMBERSHIP_CHANGE`, 409 `BOARD_OWNER_PROTECTED`, 409 `RESOURCE_VERSION_CONFLICT` (§6: «se aplica el primero»).
- Si el conjunto no cambia, no sube la versión ni se envía aviso.

### 4.6 Retirar — `DELETE /api/boards/{boardId}/members/{userId}?expectedVersion=`

- Exige `MEMBERS_MANAGE`. Puede retirar a cualquiera salvo al propietario (§6, regla 3).
- 204. Errores: 404 `MEMBER_NOT_FOUND`, 409 `SELF_MEMBERSHIP_CHANGE`, 409 `BOARD_OWNER_PROTECTED`, 409 `RESOURCE_VERSION_CONFLICT` si alguien cambió ese miembro desde que se cargó la lista **[PO-6]**.
- Corta su tiempo real (§5.2).

### 4.7 Salir — `POST /api/boards/{boardId}/leave`

- Cualquier miembro, sin permiso. El propietario: 409 `BOARD_OWNER_PROTECTED`. ADMIN: 403.
- 204. Sin versión: es sobre uno mismo. Corta su tiempo real en ese tablero (sus otras pestañas).

### 4.8 Pasar la propiedad — `POST /api/boards/{boardId}/transfer-ownership`

- Cuerpo `{ newOwnerId, expectedVersion }`, con la versión **del tablero**: el propietario se guarda en `board.owner_id`.
- Solo el propietario actual: cualquier otro, aunque tenga los 12 permisos, recibe 403 `INSUFFICIENT_PERMISSIONS` (criterio 13).
- Errores: 409 `SELF_MEMBERSHIP_CHANGE` (a uno mismo), 404 `MEMBER_NOT_FOUND`, 409 `MEMBER_INACTIVE`, 409 `RESOURCE_VERSION_CONFLICT`.
- Pasos, bajo el lock: el nuevo propietario recibe los 12 permisos (sube su versión de miembro); `board.owner_id` cambia (sube la versión del tablero, porque `owner_id` deja de ser `updatable = false` y sí cuenta para `@Version`). El antiguo conserva su fila con los 12 permisos y desde ese momento es un miembro más (§6, D5). El trigger diferido comprueba todo en el commit.
- 200 `BoardResponse` desde el punto de vista de quien llama (ya no `OWNER`).

### 4.9 Tablero archivado

Añadir, cambiar permisos, retirar y pasar la propiedad: 409 `BOARD_ARCHIVED` («solo lectura para todos», §4). Salir sí se permite, porque no cambia el contenido del tablero y si no el tablero se quedaría para siempre en su lista de archivados. **[PO-3]**

## 5. Tiempo real

### 5.1 Avisos nuevos

`BoardEventType` añade `MEMBER_ADDED`, `MEMBER_PERMISSIONS_CHANGED`, `MEMBER_REMOVED`, `MEMBER_LEFT` y `OWNERSHIP_TRANSFERRED`. Mismo formato que los demás (`entityId` = usuario afectado; para el traspaso, el nuevo propietario; `version` = versión de su fila, o `null` si ya no es miembro). Se envían solo tras el commit, como todos.

Al recibirlos, la pantalla relee el tablero, que trae los permisos propios (§6), y la lista de miembros si está abierta. Con eso se ajustan solos los botones (§7, criterio 9).

### 5.2 Corte de la suscripción al retirar o salir

`authorizeRead` ya impide que alguien retirado vuelva a suscribirse, pero no cierra una suscripción que ya estaba abierta. Diseño:

1. **`BoardSessionRegistry`** (nuevo, en memoria, como el broker): `BoardSubscriptionInterceptor` apunta `sesión → (usuario, tablero)` al recibir el `SUBSCRIBE`, **antes** de llamar a `authorizeRead`. Se borra con `UNSUBSCRIBE`, `DISCONNECT` y `SessionDisconnectEvent` (cierres bruscos).
2. Un `WebSocketHandlerDecoratorFactory` registrado en `WebSocketConfig.configureWebSocketTransport` guarda la `WebSocketSession` de cada conexión, para poder cerrarla. (En 2b-2 se comprueba que el id de sesión STOMP coincide con el de la `WebSocketSession`, como en la implementación actual de Spring.)
3. Retirar y salir registran `BoardAccessRevoked(boardId, username)`. Un `@TransactionalEventListener(AFTER_COMMIT)` cierra cada conexión de ese usuario suscrita a ese tablero con el código **4403** (`BOARD_ACCESS_REVOKED`). Si hay rollback, no se corta nada. Sus conexiones a otros tableros siguen abiertas: hay una conexión por pantalla de tablero.
4. El cliente, al ver el cierre 4403, no reintenta: relee el tablero. Si responde 404, avisa «Ya no eres miembro de este tablero» y vuelve a la lista (§6). Si responde 200 (le han vuelto a añadir entretanto), vuelve a conectar.

Por qué apuntar antes de autorizar: si una suscripción se autoriza con datos anteriores a la retirada, su apunte ya estaba hecho antes del commit, así que el corte la encuentra. Si el apunte llega después, la autorización ve ya la retirada y la rechaza.

Ventana aceptada: entre el commit de la retirada y el cierre (milisegundos) podría colarse un aviso de otra escritura. Los avisos no llevan contenido del tablero (tipo, ids, versión y usuario que actuó), y la relectura que provocarían ya responde 404. No hace falta filtrar cada mensaje de salida.

Al cambiar permisos no se corta nada: quien sigue siendo miembro sigue viendo el tablero.

## 6. Qué recibe la pantalla

### 6.1 `BoardResponse`

| Campo | Hoy | 2b |
|---|---|---|
| `accessType` | siempre `"OWNER"` | `"OWNER"`, `"READER"`, `"BASIC"`, `"COLLABORATOR"`, `"CUSTOM"` o `"ADMIN"` (ADMIN global que consulta sin ser miembro) |
| `permissions` | — | Permisos guardados de quien pide, `[BoardPermission]`; `[]` para el ADMIN |
| `readOnly` | `true` para el ADMIN | Sin cambios: sigue significando «ADMIN global» |
| `memberCount` | 1 | Todos los miembros, activos o no |

Sirve para la lista de tableros (tipo de acceso de cada uno, §7) y para la pantalla del tablero. En la lista, los permisos de cada tablero se leen en una sola consulta (`board_member` del usuario para los tableros listados), no una por tablero.

### 6.2 Botones según permisos (2b-3)

`canEdit()` se sustituye por una función pura `can(board, permission)` en un archivo propio, con la misma regla que el servidor: `!readOnly && !archivedAt && permissions.includes(p)`. Restaurar el tablero: `!readOnly && archivedAt && permissions.includes('BOARD_ARCHIVE')`.

| Elemento de pantalla | Permiso |
|---|---|
| `+` de columna, diálogo de edición de tarea | `TASK_EDIT` (sin él, la tarjeta no abre la edición) |
| Flechas ← ↑ ↓ → y arrastre | `TASK_MOVE` |
| Archivar tarea; Restaurar en el Archivo | `TASK_ARCHIVE` |
| Eliminar tarea en el Archivo | `TASK_DELETE` |
| Añadir columna; «⋯» de columna: renombrar, WIP, reordenar | `COLUMN_MANAGE` |
| Archivar columna; restaurar columna en el Archivo | `COLUMN_MANAGE` + `TASK_ARCHIVE` |
| Eliminar columna | `COLUMN_DELETE`, y `TASK_DELETE` si tiene tareas |
| Añadir swimlane; «⋯» de swimlane | `SWIMLANE_MANAGE` |
| Eliminar swimlane | `SWIMLANE_DELETE` |
| Ajustes del tablero: renombrar | `BOARD_EDIT` |
| Archivar / restaurar tablero | `BOARD_ARCHIVE` |
| «Gestionar miembros» | `MEMBERS_MANAGE` o `PERMISSIONS_MANAGE` (cada parte del diálogo, con el suyo) |
| Pasar la propiedad | `accessType === 'OWNER'` |
| Salir del tablero | Ni `OWNER` ni `ADMIN` |

Un 403 (permiso retirado mientras tenía el diálogo abierto) se trata como el 409: mensaje claro, sin reintento, y se relee el tablero (§7 de la especificación).

## 7. Plan de pruebas (2b-1 a 2b-3)

Pruebas HTTP sin `@Transactional`, contra el PostgreSQL de Testcontainers (ADR-003), para que el trigger diferido se ejecute.

### 2b-1 — Permisos en el servidor

- **`BoardPermissionMatrixHttpIntegrationTest`**, parametrizada con las 20 operaciones de §3.2. Para cada una: un miembro con exactamente sus permisos la completa; con los 12 menos uno de los que pide, 403 `INSUFFICIENT_PERMISSIONS`, sin cambios en la base y sin aviso. Incluye los dobles: eliminar columna con tareas sin `TASK_DELETE`; con 0 tareas basta `COLUMN_DELETE`; archivar y restaurar columna sin cualquiera de los dos. (Criterios 2 y 3.)
- **Lector:** las 20 escrituras dan 403; tablero, columnas, swimlanes, tareas, búsqueda y Archivo dan 200. (Criterio 4, servidor.)
- **ADMIN:** las 20 dan 403; `accessType = "ADMIN"`, `permissions = []`. (Criterio 10, parte 1.)
- **Tablero archivado:** con los 12 permisos, las 19 escrituras dan 409 `BOARD_ARCHIVED`; restaurar funciona con `BOARD_ARCHIVE` y da 403 sin él. (Criterio 11.)
- **`V10MigrationIntegrationTest`:** Flyway hasta V9 en una base propia del contenedor, tableros con su propietario, migrar a V10: los propietarios tienen los 12 permisos, `version = 0`, ninguna fila nueva. Trigger: quitar un permiso al propietario, borrarlo o cambiar `owner_id` a un miembro sin todo falla en el commit. (Criterio 12.)
- **Las 162 pruebas actuales siguen pasando** con propietarios (criterio 12), tras ajustar las que insertan miembros (§2.3).
- `BoardResponse`: el propietario recibe `accessType = "OWNER"` y los 12 permisos.

### 2b-2 — Miembros en el servidor

- **`BoardMembersHttpIntegrationTest`:**
  - Listar: miembro y ADMIN 200, no miembro 404; sin correo en el JSON.
  - Buscar: exige `MEMBERS_MANAGE`; excluye desactivados, ADMIN y miembros; máximo 10; `q` corto da 400.
  - Añadir: el nuevo miembro ve el tablero en `GET /api/boards` con su tipo de acceso (criterio 1); duplicado 409; ADMIN o desactivado 404; «A medida» según la decisión PO-5.
  - Cambiar permisos: dar un permiso que quien cambia no tiene (D3); propios 409; al propietario 409 (criterio 5). El cambio se nota en la siguiente escritura del afectado.
  - Retirar y salir: el retirado recibe 404 en lecturas y escrituras (criterio 7, servidor); el propietario no puede ser retirado ni salir (criterio 6).
  - Pasar la propiedad: el nuevo tiene `OWNER` y los 12; el antiguo, miembro con los 12, al que el nuevo puede recortar y retirar; otro miembro con los 12 recibe 403; a un desactivado, 409 (criterio 13).
  - Tablero archivado: según la decisión PO-3. ADMIN: 403 en todas las escrituras de miembros (criterio 10, parte 2).
- **Concurrencia con PostgreSQL real:** dos cambios de permisos del mismo miembro con la misma versión, uno 200 y otro 409 (criterio 8, servidor). Un miembro lanza varias escrituras mientras otro lo retira: cada escritura termina antes de la retirada o recibe 404; ninguna después.
- **`BoardMembersRealtimeIntegrationTest`** (servidor, sesión y WebSocket reales): los cinco avisos llegan a los suscritos; un miembro no propietario se suscribe; al retirarlo, su conexión se cierra con 4403 en menos de 2 s y no recibe más avisos; una nueva suscripción se rechaza; su conexión a otro tablero sigue viva; un rollback no avisa ni corta. (Criterios 7 y 8, servidor.)

### 2b-3 — Miembros en pantalla

- Pruebas de `can()` y de la deducción del perfil mostrado.
- `board-page.spec.ts`: un Lector no ve `+`, flechas, arrastre ni «⋯»; un Básico ve `+` y flechas pero no Archivar; un aviso `MEMBER_PERMISSIONS_CHANGED` relee y cambia los botones (criterio 9); el cierre 4403 seguido de 404 avisa y vuelve a la lista (criterio 7, pantalla); un 403 muestra el mensaje y relee.
- Diálogo de miembros: el perfil rellena las casillas; la fila propia y la del propietario no se pueden tocar; pasar la propiedad pide confirmación.
- Lista de tableros con «Propietario», el nombre del perfil o «A medida» (criterio 1).
- `BoardRealtimeService`: un cierre 4403 no reintenta.
- Prueba manual con dos usuarios en dos navegadores: criterios 1, 4, 7, 8, 9 y 13. La prueba completa de los 13 criterios con dos personas reales es de 2b-4.

| Criterio §9 | Unidad y prueba |
|---|---|
| 1 Añadir y verlo en la lista | 2b-2 HTTP; 2b-3 lista |
| 2 Cada permiso, con y sin | 2b-1 matriz |
| 3 Operaciones con dos permisos | 2b-1 matriz |
| 4 Lector | 2b-1 servidor; 2b-3 pantalla |
| 5 Reglas de §6 a mano | 2b-2 HTTP |
| 6 Propietario intocable | 2b-1 trigger; 2b-2 HTTP |
| 7 Retirado deja de ver y recibir | 2b-2 HTTP y tiempo real; 2b-3 pantalla |
| 8 Dos a la vez | 2b-2 concurrencia y tiempo real; 2b-3 manual |
| 9 Pantalla según permisos | 2b-3 |
| 10 ADMIN en solo lectura | 2b-1 y 2b-2 |
| 11 Tablero archivado | 2b-1 |
| 12 Tableros existentes igual | 2b-1 migración y batería actual |
| 13 Pasar la propiedad | 2b-2 HTTP; 2b-3 diálogo |

## 8. Fuera de este diseño

- Perfiles editables y propios (D2), correo e invitaciones (`ARCH-005`).
- Varias instancias del servidor: el broker y el registro de sesiones son en memoria, como hasta ahora.

## 9. Administrador de la plataforma (aclaración del PO, 27/11/2026; ADR-004)

**Regla del PO:**

- Hay dos papeles que no se mezclan. El **administrador de la plataforma** (rol `ADMIN`) es una cuenta especial: lo ve todo, tableros incluidos, pero solo puede leer. No es miembro de ningún tablero, no crea tableros y no gestiona miembros. El **propietario de un tablero** es quien manda en ese tablero, y es siempre un usuario normal (`USER`).
- Al instalar la aplicación hay un solo administrador (`AdminInitializer`). Solo un administrador puede crear otros administradores.
- **Un usuario normal no puede convertirse jamás en administrador de la plataforma.**

**Contradicciones encontradas:**

| # | Dónde | Qué dice o hace hoy | Choca con la regla porque |
|---|---|---|---|
| C1 | Código: `UserService.updateUser`, `UpdateUserRequest.role` y el formulario de edición de `user-list` | El administrador puede cambiar el rol de cualquier usuario, de `USER` a `ADMIN` y al revés (solo impide quitar el último administrador) | Permite convertir a un usuario normal en administrador. Es lo único que contradice la regla de forma directa. |
| C2 | `TECHNICAL_BACKLOG.md`, `ARCH-005`; especificación 2b, §2; `PROJECT_STATUS.md` | «Cuando exista el registro libre, desaparece el alta de usuarios por el administrador» | Si desaparece, no hay forma de crear un segundo administrador, porque el registro libre solo creará usuarios normales. |
| C3 | `TECHNICAL_BACKLOG.md`, `ARCH-001` | «Cualquier usuario autenticado podrá crear tableros» | El administrador está autenticado y no crea tableros. La especificación v0.4 §2 y el código ya dicen «cualquier USER»; solo hay que corregir la frase. |
| C4 | PO-7 de la versión anterior de este diseño | Trataba el caso de un usuario convertido en administrador | Con la regla, ese caso no puede darse. Sale del diseño. |

Lo demás es coherente con la regla: la especificación v0.4 §2, la del 2b (§3 y criterio 10), `DEVELOPMENT_ROADMAP.md`, Rev3.4 y este diseño (§3.1, paso 3; en §4.3 y §4.4 el buscador y el alta excluyen a los administradores).

**Decidido por el PO (PO-7 a PO-9) y recogido en [`ADR-004`](ADR-004-roles-de-plataforma.md):** el rol de una cuenta no cambia nunca, en ningún sentido, y el alta de usuarios por el administrador se queda.

**C1, corregido el 27/11/2026 antes de 2b-1** (PO-8; detalle y pruebas en `PROJECT_STATUS.md`): `UpdateUserRequest` pierde el campo `role`, `UserService.updateUser` ya no lo toca, y en la pantalla de administración el rol solo se elige al crear la cuenta. Una base de datos con un usuario ya convertido no se toca: no hay forma de saber desde la base cómo se creó cada cuenta.

**C2 y C3, corregidos el 27/11/2026:** `ARCH-001` y `ARCH-005` del backlog, la especificación del 2b (§2, con la marca de cambio) y `PROJECT_STATUS.md`.

## 10. Decisiones del PO

| # | Pregunta | Decisión del PO (27/11/2026) |
|---|---|---|
| **PO-1** | Qué perfil se muestra si no se guarda el perfil | **Aprobada la propuesta:** Se deduce de los permisos: Lector, Básico o Colaborador si coinciden exactamente; si no, «A medida». Consecuencia: el antiguo propietario, con los 12 permisos, aparece como «A medida». |
| **PO-2** | Qué devuelve el buscador | **Aprobada la propuesta:** Solo usuarios activos que no sean ADMIN ni miembros ya; al menos 2 caracteres; máximo 10, por nombre. |
| **PO-3** | Miembros en un tablero archivado | **Aprobada la propuesta:** No se puede añadir, retirar, cambiar permisos ni pasar la propiedad; sí salir. |
| **PO-4** | ¿El ADMIN global ve la lista de miembros? | **Aprobada la propuesta:** Sí, en solo lectura, como el resto del tablero. |
| **PO-5** | ¿Con solo «Añadir y retirar miembros» se puede añadir «A medida»? | **Aprobada la propuesta:** No: con ese permiso se elige Lector, Básico o Colaborador; para «A medida» hace falta también «Cambiar permisos». Si se permitiera, quien solo puede añadir podría dar «Cambiar permisos» a otro y, a través de él, conseguirlo todo. |
| **PO-6** | Retirar a alguien cuyos permisos acaban de cambiar | **Aprobada la propuesta:** Se rechaza con el aviso de siempre («cambió, se recarga»), igual que en el resto de la aplicación. |
| **PO-7** | ¿Un administrador puede pasar a ser usuario normal? | **Decidido (27/11/2026): no, nunca.** El rol queda fijo desde que se crea la cuenta ([`ADR-004`](ADR-004-roles-de-plataforma.md)). |
| **PO-8** | ¿Cuándo se corrige que hoy se pueda cambiar el rol (§9, C1)? | **Decidido (27/11/2026): de inmediato,** antes de 2b-1. Hecho el mismo día. |
| **PO-9** | ¿Qué pasa con el alta de usuarios cuando llegue el registro libre (§9, C2)? | **Decidido (27/11/2026): se queda,** como mínimo para crear administradores y otros roles de plataforma futuros (por ejemplo, de soporte). |

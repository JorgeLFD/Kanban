# Informe de cierre — Hito 2a, Incremento 4

- **Fecha:** 26/11/2026.
- **Estado:** **implementado, probado y aprobado por el PO** el 26/11/2026; publicado en `master` (PR #8, y PR #9 para la CI) con la CI en verde.
- **Alcance:** ciclo de vida de tareas, WIP, archivado y restauración, concurrencia y tiempo real, sobre la base de tableros, columnas y swimlanes de los incrementos anteriores.
- **Referencias:** especificación [`v0.4`](hito-2a-especificacion-funcional-v0.4.md) (§13 criterios, §14 contenido de este informe), diseño [`Rev18`](hito-2a-incremento-4-diseno-tecnico-rev-18.md) (§13 pruebas TSK), [`ADR-001`](ADR-001-coordinacion-por-tablero.md) (sustituye el protocolo de locks de Rev18), [`ADR-003`](ADR-003-testcontainers-y-ci.md) (pruebas y CI).

## 1. Resultado

Los criterios 1 a 13 de la especificación §13 se cumplen en el servidor, con pruebas automáticas, y en la pantalla; el 14 (persistencia tras reinicio) queda como prueba manual pendiente. Faltan dos cosas que la especificación §11 pide para el hito y que se dejan como siguiente unidad, ya decididas por el PO: el **arrastre de tarjetas** en escritorio y una **alternativa táctil propia** en móvil. Hoy las tarjetas se mueven con botones (← ↑ ↓ →), que funcionan igual en escritorio, tableta y móvil.

## 2. Arquitectura implementada

- **Servidor:** Spring Boot 4.1, Java 25. Paquete `com.kanban.boards` por capas: `controller` → `service` → `repository` (Spring Data JPA y consultas nativas) → PostgreSQL 16. `BoardChildAccessService` centraliza la autorización y el lock de tablero; `GlobalExceptionHandler` traduce los errores a `{ code, message, conflictingCodes }`.
- **Coordinación (ADR-001 D1):** toda escritura empieza con `SELECT … FROM board_coordination WHERE board_id = ? FOR UPDATE` y no toma más locks de fila. Las lecturas no bloquean. `lock_timeout` de 5 s. Barreras finales: `@Version` con `expectedVersion`, índices únicos parciales y triggers.
- **Tiempo real:** STOMP sobre WebSocket en `/ws`, broker simple en memoria, destino `/topic/boards/{boardId}`. Los avisos se envían solo tras el commit (`@TransactionalEventListener(AFTER_COMMIT)`). El cliente relee el tablero por REST al recibir cada aviso (desviación consciente de Rev18 §11.2, registrada en `PROJECT_STATUS.md`).
- **Pantalla:** Angular 22, componentes independientes con signals. `BoardApiService` (REST), `BoardRealtimeService` (STOMP), `board-layout.ts` (agrupación, movimiento y textos de confirmación, sin dependencias de Angular). Pantallas: inicio, tablero (`/boards/:boardId`), archivo (`/boards/:boardId/archive`), administración de usuarios. Estilos comunes en `src/styles/` (`_tokens.scss`, `_base.scss`, `_components.scss`).

## 3. Migraciones de base de datos

| Migración | Contenido |
|---|---|
| V1–V4 | Usuarios, correo, invitaciones y contraseña opcional (Hito 1). |
| V5 | Dominio de tableros: `board`, `board_member`, `board_coordination`, `board_column`, `swimlane`, `task`, con índices y triggers. |
| V6 | Al borrar un swimlane, sus tareas pasan a «Sin asignar». |
| V7 | Trigger reforzado: el propietario es siempre miembro. |
| V8 | `task.archived_position` y unicidad de posición activa por grupo, incluido «Sin asignar». |
| V9 | Una tarea activa debe tener posición; una archivada, no. |

## 4. Entidades y relaciones

- `Board` (propietario, nombre, descripción, `archived_at`, `@Version`) — 1:1 `BoardCoordination` (fila del lock), 1:N `BoardMember`, `BoardColumn`, `Swimlane`, `Task`.
- `BoardColumn` (nombre, posición, `wip_limit`, `wip_mode` FLEXIBLE/STRICT, `archived_at`, `@Version`).
- `Swimlane` (nombre, posición, `@Version`).
- `Task` (columna, swimlane opcional, código, título, posición, `archived_at`, `archive_origin` INDIVIDUAL/COLUMN, `archived_position`, `@Version`). `position` y `updated_at` no participan en el bloqueo optimista (ADR-001 D2): renumerar vecinas no sube su versión.
- Código único entre tareas activas del tablero, sin distinguir mayúsculas (`lower(trim(code))`).

## 5. Endpoints HTTP

Todos bajo `/api/boards`. Las escrituras exigen USER propietario y tablero no archivado; ADMIN solo lee.

| Recurso | Endpoints |
|---|---|
| Tableros | `GET /`, `POST /`, `GET /{id}`, `PUT /{id}`, `POST /{id}/archive`, `POST /{id}/restore` |
| Columnas | `GET /{b}/columns[?archived=true]`, `POST`, `PUT /{c}`, `PUT /{c}/position`, `PUT /{c}/wip`, `POST /{c}/archive`, `POST /{c}/restore`, `DELETE /{c}?expectedTaskCount=` |
| Swimlanes | `GET /{b}/swimlanes`, `POST`, `PUT /{s}`, `PUT /{s}/position`, `DELETE /{s}?expectedTaskCount=` |
| Tareas | `GET /{b}/tasks[?q,columnId,swimlaneId,unassigned]`, `GET /{t}`, `GET /archived[?q]`, `GET /archived/{t}`, `POST`, `PATCH /{t}`, `POST /{t}/move`, `POST /{t}/archive`, `POST /{t}/restore`, `DELETE /{t}` |

Las escrituras de tareas responden `{ task, operation: { wipWarning, locationChanged, alternativeColumnId } }`.

## 6. Eventos y contrato WebSocket

- Conexión: `/ws` (STOMP). Exige sesión y origen permitido (`kanban.websocket.allowed-origins`). Suscripción a `/topic/boards/{boardId}` solo para quien puede leer el tablero (propietario o ADMIN). El cliente no puede enviar mensajes.
- Aviso: `{ type, boardId, entityId, version, occurredAt, actor, payload }`.
- Tipos (21): `BOARD_UPDATED`, `BOARD_ARCHIVED`, `BOARD_RESTORED`, `COLUMN_CREATED`, `COLUMN_UPDATED`, `COLUMN_REORDERED`, `COLUMN_WIP_CHANGED`, `COLUMN_ARCHIVED`, `COLUMN_RESTORED`, `COLUMN_DELETED`, `SWIMLANE_CREATED`, `SWIMLANE_UPDATED`, `SWIMLANE_REORDERED`, `SWIMLANE_DELETED`, `TASK_CREATED`, `TASK_UPDATED`, `TASK_MOVED`, `TASK_REORDERED`, `TASK_ARCHIVED`, `TASK_RESTORED`, `TASK_DELETED`.
- Reconexión: el cliente relee el tablero entero; no hay repetición de avisos.

## 7. Criterios de aceptación (especificación §13)

| # | Criterio | Pruebas automáticas | En pantalla |
|---|---|---|---|
| 1 | Crear y consultar un tablero vacío | `BoardControllerIntegrationTest` | Inicio |
| 2 | Columnas: crear, renombrar, reordenar, archivar, restaurar, eliminar | `ColumnSwimlaneIntegrationTest`, `ColumnLifecycleIntegrationTest`, `ColumnRestoreIntegrationTest`, `BoardDeletionIntegrationTest` | Diálogo de columna; columnas archivadas en el Archivo |
| 3 | Swimlanes: crear, renombrar, reordenar, eliminar | `ColumnSwimlaneIntegrationTest`, `BoardDeletionIntegrationTest`, `SwimlaneRollbackIntegrationTest` | Diálogo de swimlane |
| 4 | Tareas sin swimlane | `cv01`, `cv02`, `cv16` | Fila «Sin asignar» |
| 5 | Tareas: crear, editar, mover, reordenar, archivar, restaurar, eliminar | `TaskLifecycleHttpIntegrationTest`, `TaskRestoreDeleteHttpIntegrationTest` | Tablero y Archivo |
| 6 | Código único, con concurrencia y restauraciones | `cv04`, `cv14`, `rd07`, `rd13`, `uc1_09b`, `restaurarColumnaConCodigoDuplicado…` | Mensaje con los códigos ocupados |
| 7 | WIP en ambos modos | `cv05`, `cv10`, `cv14`, `rd07`, `rd13`, `wipRechazaLimiteInferior…`, `restaurarColumnaStrict/Flexible…` | Contador, columna marcada y avisos |
| 8 | Archivado y restauración conservan estado y relaciones | `cv12`, `rd01`–`rd06`, `uc1_05`, `uc1_07`, `uc1_08` | Archivo |
| 9 | Búsqueda normal y de archivo con sus ámbitos | `cv16` | Buscador del tablero y del Archivo |
| 10 | Cambios propagados por WebSocket | `BoardRealtimeIntegrationTest` (`rt01`–`rt05`), `board-realtime.service.spec.ts` | Probado con dos sesiones |
| 11 | ADMIN consulta sin modificar | `cv13`, `rd12`, `BoardReadHttpIntegrationTest`, `rt01` | «Solo lectura» |
| 12 | Tablero archivado de solo lectura | `cv13`, `rd12`, `uc1_12`, `propietarioPuedeModificarArchivarYRestaurar…` | «Archivado: solo lectura» y «Restaurar tablero» |
| 13 | Atomicidad de operaciones destructivas y múltiples | `uc1_03`, `uc1_06`, `SwimlaneRollbackIntegrationTest`, `ColumnRestoreIntegrationTest`, `rt02` | — |
| 14 | Persistencia tras reinicio | Sin prueba específica. Todo cambio confirmado está en PostgreSQL, la única fuente de verdad; no hay estado solo en memoria salvo los avisos de tiempo real | Paso manual pendiente (§12) |

## 8. Tabla TSK de Rev18 §13

ADR-001 sustituyó el protocolo de locks de Rev18 por un único lock de tablero. Por eso los casos que comprobaban el orden de locks de fila (`Swimlane → BoardColumn → Task`, `FOR SHARE` frente a `FOR UPDATE`, promoción de locks) ya no tienen objeto: se sustituyen por la comprobación de que dos escrituras del mismo tablero se serializan y una lectura no espera.

| Casos | Estado | Dónde |
|---|---|---|
| TSK-001–010 (crear, validar, código, editar) | Cubiertos | `cv01`–`cv07` |
| TSK-011–014 (listar, archivo, buscar, «Sin asignar») | **Cubiertos en esta unidad** | `cv16` |
| TSK-015–019 (mover, swimlane, reordenar, límites) | Cubiertos | `cv08`–`cv11` |
| TSK-020 (archivado individual) | Cubierto | `cv12`, `rd00` |
| TSK-021–023 (WIP) | Cubiertos | `cv05`, `cv10` |
| TSK-024–037 (restauración individual) | Cubiertos | `rd01`–`rd08` |
| TSK-038 (rollback sin evento) | Cubierto | `ColumnRestoreIntegrationTest`, `SwimlaneRollbackIntegrationTest`, `rt02` |
| TSK-039 (eliminación definitiva) | Cubierto | `rd09`–`rd11` |
| TSK-040–043 (permisos) | Cubiertos | `cv13`, `rd12`, `BoardReadHttpIntegrationTest` |
| TSK-044 (fecha del tablero sin subir su versión) | Cubierto | `operacionHijaActualizaTimestamp…`, `cv01` |
| TSK-045, TSK-050 (eventos, reconexión, ADMIN) | Cubiertos | `rt01`–`rt05`, `board-realtime.service.spec.ts` |
| TSK-046–049 (pantalla) | Cubiertos, con la salvedad del §1 | Pruebas de pantalla y prueba manual |
| TSK-051, TSK-056–059, TSK-061, TSK-065, TSK-070, TSK-071 (orden de locks) | Sustituidos por ADR-001 | `uc1_01`–`uc1_03`, `cv14`, `cv15`, `rd13`, `rd14` |
| TSK-052–054 (restaurar columna: lote, STRICT, FLEXIBLE) | Cubiertos | `ColumnRestoreIntegrationTest`, `uc1_09a`, `restaurarColumnaStrict/Flexible…` |
| TSK-055 (dos `flush` y `@Version`) | Cubierto | `cv08`, `rd00`, `uc1_04` |
| TSK-060 (sin posiciones negativas persistidas) | Cubierto | `uc1_05`, `uc1_07`, restricción de V9 |
| TSK-062–064 (eliminar columna con tareas) | Cubiertos | `eliminarColumnaEliminaSusTareasIncluidaLaUltima`, `uc1_06` |
| TSK-066–069 (eliminar swimlane: fusión) | Cubiertos | `uc1_04`, `uc1_05`, `eliminarSwimlaneNormalizaColisiones…` |

## 9. Cambios de esta unidad

- **Pantalla del tablero:**
  - buscador por código o título, con la ubicación de cada resultado (columna y swimlane);
  - reordenar columnas y swimlanes desde su diálogo;
  - eliminar columnas (avisa de cuántas tareas se pierden) y swimlanes (avisa de cuántas pasan a «Sin asignar»);
  - ajustes del tablero: renombrar y archivar;
  - con el tablero archivado, aviso «Archivado: solo lectura» y botón «Restaurar tablero» para el propietario.
- **Archivo:** sección «Columnas archivadas», con Restaurar y Eliminar. Antes la pantalla pedía «restaura antes la columna», pero no había forma de hacerlo. Si al restaurar hay códigos ocupados, el aviso dice cuáles.
- **Confirmación con recuento (ADR-001 D4):** si entre abrir el diálogo y confirmar alguien añade o quita una tarea, el servidor rechaza el borrado, la pantalla se recarga y la siguiente confirmación ya muestra la cifra nueva. Visto en la prueba manual.
- **Estilos:** los botones de los diálogos saltan de línea enteros en lugar de partir su texto.
- **Servidor:** sin cambios de código. Nueva prueba `cv16` (listados, filtros y búsqueda, TSK-011–014).

## 10. Pruebas ejecutadas y resultados

- **Servidor:** `./mvnw -o test` con Testcontainers (`postgres:16` efímero), Java 25: **162 pruebas, 0 fallos** (161 previas y `cv16`).
- **Pantalla:** `ng test --no-watch` (Vitest): **45 pruebas, 0 fallos, en 9 archivos** (36 previas y 9 nuevas: `board-page.spec.ts` nuevo, y ampliados `board-layout.spec.ts` y `task-archive.spec.ts`). Comprobado que la prueba del buscador vacío falla si se quita la comprobación correspondiente.
- **Compilación de producción:** `ng build` correcta, sin avisos de tamaño.
- **Concurrencia con PostgreSQL real:** `uc1_01`–`uc1_03` (serialización, lectura sin espera, `lock_timeout` a los 5 s), `cv14` (8 altas simultáneas contra WIP 3 y código único), `cv15` (6 movimientos simultáneos), `rd13` (6 restauraciones contra WIP 2 y código repetido), `rd14` (8 borrados y movimientos simultáneos). Sin deadlocks en los escenarios ejecutados.
- **Prueba manual (26/11/2026),** en la aplicación real contra un PostgreSQL desechable, ya eliminado:
  - buscar sin distinguir mayúsculas, con la ubicación de cada resultado;
  - reordenar una columna;
  - eliminar un swimlane vacío;
  - archivar una columna con una tarea y verla en el Archivo, con la tarea bloqueada hasta restaurar la columna;
  - restaurar con un código ocupado (rechazo con el código concreto) y sin él (vuelve al principio con su tarea);
  - eliminar una columna con tareas cuando otra sesión añade una entretanto (rechazo y nueva confirmación con la cifra correcta);
  - renombrar, archivar y restaurar el tablero.

  Vista de 1280 px y de móvil (375 px). `kanban-postgres` y `kanban-sonarqube`, intactos.
- **CI de GitHub Actions:** en el PR #8 fallaron 2 pruebas del frontend por cómo se ejecutaban los archivos de prueba, no por la aplicación; corregido en el PR #9 (`"isolate": true`). Verde sobre `9e87e30` (`master`).

## 11. Limitaciones conocidas

- ~~Mover tarjetas solo con botones~~ **Resuelto después del cierre** (rama `feat/arrastre-tarjetas`, 26/11/2026): las tarjetas se arrastran con el ratón y, en pantallas táctiles, manteniéndolas pulsadas un momento; los botones ← ↑ ↓ → se conservan como alternativa de teclado. Probado en la app real en escritorio y en móvil emulado; falta probarlo en tableta y móvil reales (§12).
- Los avisos de tiempo real no llevan el estado del tablero: cada aviso provoca una relectura completa. Suficiente para 5–15 usuarios.
- El broker STOMP está en memoria: con más de una instancia del servidor, los avisos no se repartirían entre ellas. Hoy hay una sola.
- La descripción del tablero existe en el servidor, pero la pantalla no permite editarla.
- Reordenar columnas y swimlanes se hace paso a paso (una posición por pulsación).
- Accesibilidad básica (etiquetas, foco, teclado) sin auditoría formal, como permite la especificación §11.

## 12. Pasos manuales pendientes

**Aplazados por el PO el 27/11/2026, sin prioridad.** La prueba en dispositivos reales exige montar una infraestructura de prueba que no compensa hoy; la de persistencia la hará el PO más adelante con su base de desarrollo.

- Prueba en **tableta** (768 px) y en un móvil real, además de la emulación de 375 px, incluido el arrastre con el dedo.
- Prueba de **persistencia tras reinicio** con la base de desarrollo del PO: crear datos, reiniciar el servidor y comprobarlos.

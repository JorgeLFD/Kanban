# Estado del proyecto Kanban

> Registro operativo principal para recuperar el contexto entre sesiones. Se mantiene breve: los diseños, decisiones y evidencias detalladas permanecen en sus documentos de referencia.

## A. Estado general

- **Proyecto:** Kanban, aplicación web de gestión de tableros para equipos de 5–15 usuarios.
- **Objetivo actual:** completar el Hito 2a, Incremento 4: ciclo de vida de tareas, WIP, archivado/restauración, concurrencia y sincronización en tiempo real.
- **Hito e incremento:** Hito 2a — Incremento 4, diseño técnico Rev18.
- **Estado general:** **EN DESARROLLO — HITO 2a TERMINADO; HITO 2b: UNIDAD 2b-1 (PERMISOS EN EL SERVIDOR) PUBLICADA EN `master` CON LA CI EN VERDE; UNIDAD 2b-2 (MIEMBROS EN EL SERVIDOR) PUBLICADA EN `master` CON LA CI EN VERDE; UNIDAD 2b-3 (MIEMBROS EN PANTALLA) IMPLEMENTADA Y PROBADA EN LOCAL, SIN COMMIT** (225/225 backend, 95/95 frontend). Informe: [`INFORME-CIERRE-INCREMENTO-4.md`](INFORME-CIERRE-INCREMENTO-4.md), aprobado por el PO el 26/11/2026.
- **Último commit publicado:** `c3018ca` en `master` (fusión del PR #13: unidad 2b-2, miembros en el servidor). CI en verde sobre ese commit.
- **Última actualización del registro:** 27/11/2026.
- **Modelo de trabajo:** [`ADR-002`](ADR-002-modelo-de-trabajo.md), vigente desde el 25/11/2026. Claude implementa el núcleo y sus pruebas, Cline hace las tareas mecánicas con prompts cortos, y se trabaja una unidad por sesión.

## Siguiente sesión — empezar aquí

**Estado:** unidad 2b-0 (diseño técnico, especificación del Hito 2b y `ADR-004`) y corrección del cambio de rol fusionadas en `master` por el PO el 27/11/2026 (PR #11), con la CI en verde sobre `c176f43`. **Unidad 2b-1 fusionada en `master` por el PO el 27/11/2026 (PR #12), con la CI en verde sobre `6d1a414`.** **Unidad 2b-2 fusionada en `master` por el PO el 27/11/2026 (PR #13), con la CI en verde sobre `c3018ca`.** **Unidad 2b-3 implementada y probada en local el 27/11/2026, en la rama `feat/miembros-pantalla`, sin commit.** Commit y PR, cuando el PO lo autorice.

1. **Hito 2b (colaboración y permisos por tablero).** Especificación [`hito-2b-especificacion-funcional-v1.0.md`](hito-2b-especificacion-funcional-v1.0.md), **aprobada por el PO el 27/11/2026**. Cinco unidades (§11). Si en el desarrollo o las pruebas sale algo mejorable, se estudia con el PO y se cambia la especificación.
   - **2b-0, diseño técnico: APROBADO por el PO el 27/11/2026.** [`hito-2b-diseno-tecnico.md`](hito-2b-diseno-tecnico.md) (27/11/2026). Resumen: 12 columnas booleanas y `version` en `board_member` (V10); los propietarios actuales reciben los 12 y el trigger del propietario exige que los tenga todos; una sola puerta `lockForWrite(boardId, principal, permisos…)` para las 20 escrituras de un tablero (tabla de §3.2); siete endpoints de miembros con cinco códigos de error nuevos; cinco avisos nuevos y cierre del WebSocket (código 4403) al retirar a alguien; `BoardResponse` con `accessType` real y `permissions`; plan de pruebas por criterio. Decisiones PO-1 a PO-9 en §10 del diseño; PO-7 a PO-9 son las de roles de plataforma ([`ADR-004`](ADR-004-roles-de-plataforma.md)).
   - **Roles de plataforma ([`ADR-004`](ADR-004-roles-de-plataforma.md), aprobada el 27/11/2026):** el administrador de la plataforma lo ve todo pero solo lee; el propietario de un tablero es siempre un usuario normal; el rol de una cuenta se elige al crearla y **no cambia nunca**; el alta de usuarios por el administrador se queda.
   - **Corrección del cambio de rol (PO-8, 27/11/2026, Claude): publicada en `master` (PR #11), CI en verde.**
     - **Servidor:** `UpdateUserRequest` ya no tiene `role`; `UserService.updateUser` no lo toca y deja de comprobar el «último administrador» (sigue al desactivar). `AppUser.role` pasa a `updatable = false` y pierde `setRole`, así que ningún código puede cambiarlo. Un cliente que siga mandando `role` recibe 200 y el rol no cambia (Jackson ignora el campo).
     - **Pantalla:** al editar, el rol se muestra como texto con la explicación «El rol se elige al crear la cuenta y no se puede cambiar»; al crear, el selector sigue igual.
     - **Pruebas:** `UserRoleImmutableHttpIntegrationTest` (3 casos HTTP sin `@Transactional`, rol leído de la base: USER no pasa a ADMIN, ADMIN no pasa a USER, editar sin `role` funciona); con el código anterior fallan las 3. `UserServiceTest`: el caso del último administrador al editar se sustituye por uno que comprueba que el rol no cambia. `user-list.spec.ts`, nuevo, 3 casos. Backend **165/165**, frontend **59/59**, `ng build` sin avisos.
     - **Prueba manual** en la app real contra un PostgreSQL desechable propio (`kanban-rol-pg`, puertos 8094/4302): editar sin selector de rol; guardar cambia solo el nombre; peticiones a mano con `role` en los dos sentidos, sin cambio en la base; crear un segundo administrador desde la pantalla. Contenedor y servidores eliminados; `kanban-postgres` y `kanban-sonarqube` intactos.
     - **No cambia:** las cuentas ya existentes; `POST /api/users` sigue aceptando cualquier rol, solo para el administrador.
   - **2b-1, permisos en el servidor (27/11/2026, Claude): publicada en `master` (PR #12), CI en verde.** No cambia nada para el usuario: hoy cada tablero solo tiene a su propietario, que conserva todo.
     - **Base de datos:** `V10__board_member_permissions.sql` añade a `board_member` los 12 permisos (`perm_*`, por defecto `FALSE`) y `version`; da los 12 a los propietarios existentes sin crear filas; el trigger diferido del propietario exige ahora que sea miembro **y** tenga los 12, y vigila cualquier `UPDATE` de `board_member`.
     - **Java:** `BoardPermission` (12) y `BoardProfile` (Lector, Básico, Colaborador; lo demás es `CUSTOM`). `BoardMember` mapea los 12 y `version`, con `BoardMember.owner(...)`.
     - **Puerta única:** `BoardChildAccessService.lockForWrite(boardId, principal, permisos…)` y `lockForBoardRestore`, con el orden de §3.1: lock (404), sesión (401), ADMIN (403), miembro (404), permisos (403), archivado (409). Las 20 escrituras de §3.2 pasan por ella con sus permisos; eliminar columna pide `TASK_DELETE` cuando `expectedTaskCount > 0`; archivar y restaurar columna piden siempre los dos. `BoardService.lockForModification` desaparece y ningún servicio compara ya `ownerId` para autorizar.
     - **`BoardResponse`:** `accessType` real (`OWNER`, `READER`, `BASIC`, `COLLABORATOR`, `CUSTOM` o `ADMIN`) y `permissions` (en el orden del catálogo; `[]` para el ADMIN). En la lista de tableros, permisos y recuentos de miembros en una consulta cada uno.
     - **Cambios de código de error previstos en §3.1:** en un tablero archivado, editar con versión vieja da `BOARD_ARCHIVED` (antes `RESOURCE_VERSION_CONFLICT`) y archivarlo otra vez da `BOARD_ARCHIVED` (antes `BOARD_ALREADY_ARCHIVED`); todos 409. La pantalla no depende de ellos.
     - **Pruebas nuevas (34):** `BoardPermissionMatrixHttpIntegrationTest` (28: las 20 operaciones más eliminar columna vacía y con tareas, cada una con sus permisos exactos y con los 12 menos cada uno de los que pide, comprobando 403, base sin cambios y sin aviso; Lector, ADMIN, no miembro, tablero archivado, restaurar con y sin `BOARD_ARCHIVE`, `accessType` y `permissions`). `V10MigrationIntegrationTest` (6, en una base propia dentro del contenedor: Flyway hasta V9, datos, V10; propietarios con los 12 y `version = 0`, ninguna fila nueva; el trigger rechaza quitar un permiso al propietario, borrar su fila o pasar la propiedad a un miembro sin todo, y acepta el traspaso con los 12). Comprobado que detectan fallos: quitando a propósito `TASK_DELETE` de eliminar columna, `TASK_ARCHIVE` de archivar columna y cambiando el permiso de mover, fallan exactamente esos 3 casos.
     - **Pruebas actuales ajustadas:** las que creaban la fila del propietario con `new BoardMember(...)` usan `BoardMember.owner(...)`; `SwimlaneRollbackIntegrationTest` usa el ayudante `BoardMemberSql.insertOwner`.
     - **Resultado:** backend **199/199** (`./mvnw test`, Testcontainers). Frontend sin cambios. Sin prueba manual: no hay nada visible que probar hasta 2b-3.
   - **2b-2, miembros en el servidor (27/11/2026, Claude): publicada en `master` (PR #13), CI en verde.** No cambia nada en pantalla hasta 2b-3.
     - **Puerta:** `BoardChildAccessService.lockForMembership(boardId, principal, ArchivedBoard, permisos…)` con el orden de §3.1 y devolviendo tablero, usuario y su fila (`BoardWriteAccess`); `ArchivedBoard.ALLOW` solo para salir y pasar la propiedad (que comprueba antes que quien llama es el propietario). `authorizeReadWith` para el buscador, sin lock.
     - **Siete endpoints de §4** en `BoardMemberController` / `BoardMemberService`: listar miembros (miembro o ADMIN; propietario primero y luego por nombre; inactivos con `active: false`; sin correo), `GET /api/board-profiles`, buscar candidatos (exige `MEMBERS_MANAGE`; activos, no ADMIN, no miembros; mínimo 2 caracteres; máximo 10; los comodines `%` y `_` se buscan como texto), añadir («A medida» exige también `PERMISSIONS_MANAGE`, PO-5), cambiar permisos (sin cambios, ni versión ni aviso), retirar (con `expectedVersion`, PO-6), salir y pasar la propiedad (versión del tablero; `owner_id` ya es modificable y cuenta para `@Version`). Tras el orden de §3.1: miembro objetivo (404), reglas de §6 (409) y versión (409). Tablero archivado: solo se puede salir (PO-3).
     - **Errores nuevos:** `MEMBER_NOT_FOUND` (404), `MEMBER_ALREADY_EXISTS`, `MEMBER_INACTIVE`, `BOARD_OWNER_PROTECTED` y `SELF_MEMBERSHIP_CHANGE` (409), con su mensaje en `GlobalExceptionHandler`.
     - **Tiempo real:** cinco avisos nuevos (`MEMBER_ADDED`, `MEMBER_PERMISSIONS_CHANGED`, `MEMBER_REMOVED`, `MEMBER_LEFT`, `OWNERSHIP_TRANSFERRED`). `BoardSessionRegistry` guarda las conexiones (decorador registrado en `configureWebSocketTransport`) y las suscripciones, apuntadas antes de autorizar; retirar y salir registran `BoardAccessRevoked` y, solo tras el commit, se cierran con **4403** las conexiones de ese usuario a ese tablero. Comprobado que el id de sesión STOMP es el de la conexión que se cierra. La pantalla actual relee el tablero con cualquier aviso, así que no se rompe; tratar el 4403 es de 2b-3.
     - **Pruebas nuevas (26):** `BoardMembersHttpIntegrationTest` (17: listar, perfiles, buscador, añadir y verlo en la lista con su tipo de acceso, «A medida», dar un permiso que no se tiene, reglas de uno mismo y del propietario, retirar y salir con 404 después en lecturas y escrituras, pasar la propiedad y que el nuevo recorte y retire al antiguo, tablero archivado, ADMIN y no miembros; cada rechazo comprueba que no cambia la base ni avisa ni corta). `BoardMembersConcurrencyIntegrationTest` (5, PostgreSQL real: dos cambios de permisos con la misma versión dan 200 y 409; tres altas del mismo usuario, una entra; escrituras que esperan detrás de una retirada reciben 404 y las que esperan delante terminan antes; carrera libre de 10 escrituras y una retirada). `BoardMembersRealtimeIntegrationTest` (4, servidor y WebSocket reales: llegan los cinco avisos; al retirar, cierre con 4403 en menos de 2 s, nada más le llega, su conexión a otro tablero sigue y una nueva suscripción se rechaza; al salir se cortan sus otras pestañas; un rollback ni avisa ni corta).
     - **Comprobado que detectan fallos:** rompiendo a propósito el código (quitar el corte al retirar, dejar añadir «A medida» sin `PERMISSIONS_MANAGE`, quitar la regla de uno mismo, no comprobar la versión al cambiar permisos, dejar pasar la propiedad a cualquiera y leer los permisos antes del lock del tablero) falla al menos una prueba en cada caso.
     - **Resultado:** backend **225/225** (`./mvnw test`, Testcontainers). Frontend sin cambios. Sin prueba manual: no hay nada visible hasta 2b-3.
   - **2b-3, miembros en pantalla (27/11/2026, Claude): implementada y probada en local, sin commit,** en `feat/miembros-pantalla`. Solo frontend; el servidor no cambia.
     - **Permisos en pantalla:** `board-permissions.ts` con la función pura `can(board, permiso)` de §6.2 (`!readOnly && !archivedAt && permissions.includes(p)`), las dobles (archivar columna, eliminar columna con tareas), restaurar tablero, gestionar miembros, pasar la propiedad (solo `OWNER`), salir (ni `OWNER` ni `ADMIN`; también archivado, PO-3), el catálogo de 12 permisos por grupos, `profileFor` (PO-1) y los textos de cada tipo de acceso. `canEdit()` desaparece de `board-page` y `task-archive`: cada botón de la tabla de §6.2 pide su permiso, también dentro de los «⋯» y en el Archivo.
     - **Lista de tableros:** cada tablero con «Propietario», el nombre del perfil o «A medida» (`accessType` del servidor), activos y archivados.
     - **Cabecera:** botón de miembros con su número (`memberCount`), que ven todos, también el Lector y el ADMIN. Abre `BoardMembersComponent`: lista con perfil, «(tú)» y «desactivado»; buscador (mínimo 2 letras); añadir con perfil; cambiar permisos con el perfil como plantilla y las 12 casillas por grupos; retirar y pasar la propiedad con confirmación; salir. Cada parte con su permiso: añadir y retirar con `MEMBERS_MANAGE`; casillas sueltas y «A medida» solo con `PERMISSIONS_MANAGE` (PO-5); la fila propia y la del propietario no se pueden tocar; no se ofrece pasar la propiedad a un desactivado.
     - **Tiempo real:** con un aviso de miembros se relee el tablero (y con él los permisos) y la lista si está abierta. `BoardRealtimeService` trata el cierre **4403**: se desactiva sin reintentar y avisa a la pantalla, que relee el tablero; con 404, vuelve a la lista con «Ya no eres miembro de este tablero» (`FlashMessageService`); con 200, vuelve a conectar. Al salir uno mismo, el 4403 que llega a la vez se ignora y el aviso es «Has salido del tablero».
     - **Errores:** un 403 muestra «Ya no tienes permiso para hacer esto: puede que te hayan cambiado los permisos», cierra el diálogo, no reintenta y relee (tablero, Archivo y diálogo de miembros). Un 404 del tablero en una escritura relee y, por tanto, vuelve a la lista. `BOARD_ARCHIVED` cuenta como dato desfasado.
     - **Pruebas nuevas (36):** `board-permissions.spec.ts` (9: `can()`, dobles, archivado, ADMIN, gestionar, pasar la propiedad, salir, deducción del perfil y textos). `board-page-permissions.spec.ts` (10: Lector sin `+`, flechas, arrastre ni «⋯»; Básico con `+` y flechas sin Archivar; botones dentro de los «⋯»; `MEMBER_PERMISSIONS_CHANGED` cambia los botones; un aviso de miembros relee la lista; 4403 + 404 avisa y vuelve sin reconectar; 4403 + 200 reconecta; 403 con mensaje, sin reintento y relectura; 404 en una escritura; salir). `board-members.spec.ts` (10: fila propia y del propietario intocables, Lector sin gestión, el perfil rellena las casillas, guardar con la versión, PO-5, buscador, pasar la propiedad con confirmación, desactivado, retirar, 409 y 403 sin reintento). `home.spec.ts` (2: tipo de acceso de cada tablero y aviso al volver). `task-archive.spec.ts` (+3: Lector sin botones, cada botón con su permiso, 403). `board-realtime.service.spec.ts` (+2: 4403 no reintenta; otro cierre sí). Ajustadas las actuales para los campos nuevos de `BoardResponse` (ayudante `test-boards.ts`).
     - **Comprobado que detectan fallos:** rompiendo a propósito `can()` (sin mirar permisos), Archivar con el permiso de mover, no releer la lista con un aviso de miembros, reintentar tras el 4403, no volver a la lista con el 404, dejar editarse a uno mismo, pasar la propiedad sin confirmar y quitar la etiqueta de la lista, falla al menos una prueba en cada caso.
     - **Prueba manual con dos usuarios en dos navegadores** (panel del navegador como `po-demo`, propietario; Edge aparte con su propia sesión como `bea`), contra un PostgreSQL desechable (`kanban-cv-pg` en el puerto 15433, porque Windows tenía reservado el 55433). Criterio 1: el propietario busca y añade a Bea como Lectora; Bea ve «Sprint 48 · Lector». Criterio 4: Bea ve el tablero sin `+`, flechas, arrastre, Archivar ni «⋯», busca (4 resultados) y consulta el Archivo sin botones. Criterio 9: el propietario la pasa a Básico y la pantalla de Bea muestra `+` y flechas sin recargar la página; Bea crea una tarea. Criterio 8: el propietario ve la tarea de Bea al momento; los dos editan la misma tarea, prevalece el primero y Bea recibe el aviso con la tarjeta ya actualizada. Criterio 13: pasar la propiedad pide confirmación; Bea queda como propietaria con todo y el antiguo como «A medida», sin botón de pasar la propiedad. Criterio 7: Bea lo retira con el tablero abierto y su pantalla vuelve a la lista con «Ya no eres miembro de este tablero». Además: salir del tablero con su aviso, y la lista de Bea baja a 1 miembro sola. Contenedor, servidores y navegador eliminados; `kanban-postgres` y `kanban-sonarqube` intactos.
     - **Resultado:** frontend **95/95** (`npm test`), `ng build` sin avisos, backend **225/225** (`./mvnw test`, sin cambios).
   - **Siguiente unidad: 2b-4, cierre del Hito 2b** (repaso de los 13 criterios de §9, prueba manual con dos personas reales e informe de cierre).
   - **Decisión del PO al revisar la 2b-3 (27/11/2026): flechas de las tarjetas y «Mi cuenta»** ([`ARCH-006`](TECHNICAL_BACKLOG.md)). Las flechas ← ↑ ↓ → **dejarán de mostrarse por defecto**, ni con el ratón ni con el teclado; las tareas se moverán arrastrando. Quien las quiera activará la opción de accesibilidad «Mostrar flechas para mover tareas» (desactivada por defecto) en un menú propio del usuario, «Mi cuenta», que tendrá además cambiar contraseña, cambiar el nombre visible y opciones de la interfaz guardadas en el servidor (cambiar el correo, con confirmación, va con el bloque de correo, `ARCH-005`). **Las flechas se quitan en esa unidad, junto con la opción, no antes**: mientras tanto siguen visibles para todos y la 2b-3 no las toca. Consecuencia aceptada por el PO: con la opción por defecto no se podrán mover tareas con el teclado ni con un lector de pantalla; anotado como cambio en la especificación v0.4 §11. «Mi cuenta» necesita una especificación corta aprobada por el PO antes de programarse; su orden respecto a la 2b-4 lo decide el PO.
   - **Cambio respecto a v0.4 §9 (PO, D3):** quien tiene el permiso de cambiar permisos puede dar cualquiera, aunque no lo tenga él; solo se mantiene que nadie se cambia los suyos ni toca al propietario.
   - **Correo electrónico (decisión del PO, 27/11/2026):** todo lo que lo necesita va en un bloque propio después del 2b: invitar al tablero por correo, registro libre con confirmación, y recuperación de contraseña. El alta de usuarios por el administrador se queda ([`ADR-004`](ADR-004-roles-de-plataforma.md)). Ver `ARCH-005` en el backlog. No implementar nada hasta que se apruebe.
2. Pasos manuales del informe (§12), **aplazados por el PO el 27/11/2026, sin prioridad:** tableta y móvil reales (exigen montar una infraestructura de prueba que no compensa hoy) y persistencia tras reinicio con la base de desarrollo (la hará el PO cuando le venga bien).
3. **Rediseño visual (cuando el PO lo pida):** se hace cambiando valores en `frontend/src/styles/_tokens.scss` y, si cambia la forma de botones, avisos o formularios, en `_components.scss`. La distribución de cada pantalla está en su propio `.scss`.
4. Leer este archivo, `ADR-001`, `ADR-002`, `ADR-003` y `ADR-004`. No hace falta releer la auditoría ni los prompts de `docs/cline/`.

## B. Situación actual

### Terminado en código

- Modelo base de tableros, columnas, swimlanes, coordinación y `Task`.
- Persistencia y migraciones Flyway V5–V9, incluida la posición archivada y las restricciones de posición activa.
- Operaciones principales de tableros, columnas y swimlanes, con DTOs, controladores, autorización y versionado optimista.
- Parte del archivado/restauración de columnas y swimlanes, WIP de columna y rollback atómico en los escenarios ya cubiertos.
- Pruebas escritas de persistencia, integración y servicios para la base anterior.

### Implementado pero todavía no validado para el estado actual

- Las garantías completas de transacción y concurrencia de Rev18: el Bloque 1 corrigió el uso de `@Lock(PESSIMISTIC_WRITE)` en `BoardColumn`, la selección SHARE/UPDATE de coordinación y el orden de locks de eliminación de swimlane; la validación completa sigue pendiente.
- La conformidad completa de archivado/restauración de columnas y swimlanes con todos los algoritmos y revalidaciones de Rev18.
- La regresión ejecutada el 21/11/2026 fue sobre el estado `c909c312...`; no se han ejecutado pruebas después de los commits posteriores hasta el HEAD actual.

### Pendiente

- Backend completo de tareas: crear, consultar, editar, mover, reordenar, archivar, restaurar, eliminar y buscar.
- Aplicación de WIP, unicidad, posiciones, permisos, versionado y errores funcionales a todas las operaciones de tareas.
- Ajuste y verificación del protocolo de locks y revalidaciones aprobado en Rev18.
- Batería específica de concurrencia de tareas con PostgreSQL real.
- Eventos `AFTER_COMMIT`, contrato de eventos y WebSocket/STOMP.
- Frontend del dominio Kanban, incluida la alternativa móvil, errores, WIP y sincronización.
- Validación final del incremento y pruebas manuales responsive.

### Bloque 1 — estado específico

- **Análisis estático:** cerrado.
- **Diseño técnico:** documentado en [`hito-2a-incremento-4-bloque-1-diseno-tecnico.md`](hito-2a-incremento-4-bloque-1-diseno-tecnico.md).
- **Implementación:** terminada para las cuatro lecturas REST: listado y detalle activo, listado y detalle archivado, con filtros, autorización, proyección con joins y ordenación contractual.
- **Locks corregidos:** `BoardChildAccessService` selecciona `FOR SHARE`/`FOR UPDATE`; `BoardColumnRepository` utiliza `SELECT ... FOR UPDATE`; la eliminación de swimlane adquiere primero swimlane y después columnas.
- **Corrección de autorización WIP implementada:** se añadió `CoordinationLock.SHARE/UPDATE` y `lockAndAuthorize` separa el lock de coordinación del nivel de autorización. `configureWip` usa `FOR SHARE` con autorización completa de escritura; conserva el bloqueo `BoardColumn FOR UPDATE`. Las comprobaciones de USER, propietario y tablero archivado siguen centralizadas y sin cambios semánticos.
- **Pruebas añadidas:** `TaskServiceTest` cubre combinación inválida de filtros, pertenencia de columna, conversión de archivado, detalle no disponible y listas vacías. Quedan pendientes pruebas de integración de endpoints, autorización USER/ADMIN, ordenación real, ausencia de N+1 y concurrencia/locks con PostgreSQL.
- **Pruebas ejecutadas:** ninguna.
- **Validación:** pendiente.
- **Consolidación y publicación:** pendientes.
- **Decisión de ordenación:** «Sin asignar» (`swimlaneId = null`) aparece siempre al final de los swimlanes nombrados de su columna.
- **Próximo paso:** revisar y validar el Bloque 1 con la infraestructura de pruebas autorizada; no iniciar el Bloque 2.
- **Auditoría técnica 24/11/2026:** [`AUDITORIA-2026-11-24.md`](AUDITORIA-2026-11-24.md). Identifica defectos que afectan al Bloque 1 y al código previo (H1: lecturas con `FOR SHARE` dentro de transacciones `readOnly`, muy probable fallo real; H2–H4 y H8, desviaciones confirmadas) y decisiones pendientes del Product Owner. Hasta resolverlas, el Bloque 1 no debe consolidarse.
- **H18 — desviación nueva (24/11/2026, deducida del código, pendiente de verificar con UC1-13):** los parámetros obligatorios ausentes y los tipos inválidos caen en el manejador genérico y responden 500 en vez de 400. Incluida en UC-01 §2.2.
- **Decisiones del Product Owner (24/11/2026):** aprobada la [`ADR-001`](ADR-001-coordinacion-por-tablero.md):
  - coordinación `FOR UPDATE` por tablero en todas las escrituras y lecturas sin locks;
  - `position` fuera de `@Version`;
  - `TASK_NOT_FOUND`;
  - borrado con `expectedTaskCount`;
  - prioridad de corte vertical tras la corrección;
  - la columna restaurada vuelve al principio (D6).
- **Siguiente unidad:** UC-01, según [`cline/UC-01-unidad-correctiva-incremento-4.md`](cline/UC-01-unidad-correctiva-incremento-4.md). Próximo paso: Fase 2 (implementación), autorizada el 25/11/2026; en curso hasta la PARADA 2. Después vendrán UC-02 (Testcontainers + CI) y el corte vertical (crear/editar/mover/archivar tareas + pantalla de tablero).
- **H16 (confirmado el 25/11/2026 por las líneas `DIAG`):** `backend/src/test/resources/application.yml` sustituye al `application.yml` principal en el classpath de pruebas, porque Spring carga el primero que encuentra. Por eso las pruebas no usan `open-in-view: false`, `ddl-auto: validate` ni el `lock_timeout` del principal. Indicio: el informe de condiciones de la ejecución del 24/11 registra `spring.jpa.open-in-view=true` como «matched», lo que suele significar que la propiedad no estaba definida. La Fase 1 lo confirma o lo descarta con las líneas `DIAG`. Tratamiento provisional: UC-01 §2.0. La solución de fondo se evaluará en UC-02.
- **H17 (confirmado por lectura del código):** `TestDatabaseGuard` valida el nombre de la base (`kanban_test`), no el host ni el puerto. El aislamiento de una ejecución depende de que las URL de prueba se sobrescriban bien. Mitigación en UC-01, Fase 0: usuario `kanban_uc01` que solo existe en el contenedor temporal, variables `SPRING_*` y comprobación de migraciones tras la ejecución. Corrección de fondo: pendiente de decisión.
- **UC-01 (25/11/2026):** implementación local completada, pendiente de revisión y no validada. En UC-01c se ejecutó el Paso 1: `BoardConcurrencyIntegrationTest` no contenía métodos `@Test` y comprobaba el protocolo antiguo de locks de columnas, por lo que se eliminó sin tocar producción; UC1-01–03 quedan sustituidas por la futura `BoardCoordinationIntegrationTest`.
- **Pruebas UC-01c (25/11/2026):** `mvnw -o -q test-compile` superado. `BoardDeletionIntegrationTest` se ejecutó dos veces en PostgreSQL temporal aislado; primera ejecución: 3 tests, 2 fallos (UC1-04/05 por aserción incorrecta sobre eliminación de tareas; UC1-06 pasó). Segunda ejecución tras corregir la expectativa a reasignación `unassigned`: 3 tests, 1 fallo (UC1-04: versión esperada `0`, observada `2`). Se activó la PARADA 2.A; UC1-05–13 y las suites completas quedaron omitidas. Bloque B ejecutado tras ambas ejecuciones y dejó limpios los recursos etiquetados. No se declara validación.
- **H21 (diagnóstico de la consultoría, 25/11/2026):** el fallo de UC1-04 es real y se debe al diseño, no a la prueba. `Task.position` está excluida del bloqueo optimista, pero el `@PreUpdate` de `Task` modifica `updatedAt`, que sí cuenta. En Hibernate 7.4.13 el `@PreUpdate` se ejecuta antes de decidir la versión, así que cualquier renumeración incrementa `version` (0 → 2 con la posición temporal y la definitiva). D2 queda aplicada a medias.
  - Corrección propuesta, pendiente de decisión: excluir `Task.updatedAt` del bloqueo optimista, como en `Board`, y actualizarlo solo cuando cambie el contenido de la tarea, no al renumerar.
  - Además, UC1-04 y UC1-05 no cubren lo que pide la tabla: faltan S0/S1 en UC1-04 y la comprobación de `position = null` y `archivedPosition` en UC1-05.

- **UC-01 — cierre (25/11/2026, Claude):**
  - **H21 corregido:** `Task.updatedAt` lleva `@OptimisticLock(excluded = true)`. Se eliminó el `@PreUpdate`; `updatedAt` solo cambia cuando cambian `code`, `title`, `swimlaneId` o `archivedAt`, no al renumerar.
  - **Pruebas UC1-01 a UC1-13 completas:** `BoardCoordinationIntegrationTest` (UC1-01–03, nueva), `BoardDeletionIntegrationTest` (UC1-04–06, ampliada con S0/S1, `position = null`, `archivedPosition` y borrado de columna con recuento correcto), `ColumnLifecycleIntegrationTest` (UC1-07–09, nueva), `BoardErrorContractIntegrationTest` (UC1-11 con tablero real del mismo usuario; UC1-12 con tablero archivado).
  - **Pruebas antiguas ajustadas al contrato vigente:** `TaskServiceTest` (`TASK_NOT_FOUND`, D3), `ColumnRestoreIntegrationTest` (posición normalizada a 0 al restaurar en grupo vacío), `SwimlaneRollbackIntegrationTest` (archivada con `position = null` y `archived_position`, como exige V9).
  - **Ejecución:** contenedor temporal `kanban-uc01-pg` (127.0.0.1:55432), 9 migraciones aplicadas allí. `mvnw -o test`: **123 tests, 0 fallos, BUILD SUCCESS**. Segunda ejecución de `BoardCoordinationIntegrationTest`: 3/3. UC1-03: el `lock_timeout` expiró a los 5123 ms. Vitest: **27/27 en 5 suites**. Bloque B ejecutado y verificado: sin recursos `kanban.uc01`; `kanban-postgres` y `kanban-sonarqube` intactos.
  - **Estado:** implementado, probado y publicado en `master` (PR #1).

- **UC-02 — Testcontainers + CI (25/11/2026, Claude):** [`ADR-003`](ADR-003-testcontainers-y-ci.md), aprobada.
  - **Testcontainers 2.0.5** (BOM de Spring Boot): `PostgresTestContainer` arranca un `postgres:16` efímero por JVM (puerto aleatorio, sin volúmenes; Ryuk lo elimina al terminar).
  - **H17 corregido:** `TestDatabaseGuardContextCustomizerFactory` inyecta la URL del contenedor y `TestDatabaseGuard` exige la URL JDBC completa, no solo el nombre de la base. `kanban_test` y la base de desarrollo quedan rechazadas.
  - **H16 corregido:** eliminados `src/test/resources/application.yml` y `application-diag-auth.yml`. `TestConfigurationIntegrationTest` comprueba `open-in-view=false`, `ddl-auto=validate` y `SHOW lock_timeout = 5s`.
  - **H7 corregido:** `.github/workflows/ci.yml` (backend con `./mvnw test` en Java 25; frontend con `npm ci` y `npm test -- --no-watch` en Node 24). `backend/mvnw` marcado como ejecutable en git.
  - **H19 corregido:** el README ya no pide variables de conexión para las pruebas.
  - **Ejecución local:** `mvnw -o test`: **125 tests, 0 fallos, BUILD SUCCESS**, sin variables `DB_*`, `SPRING_*` ni `ADMIN_*`. La guarda rechazó los dos contextos de prueba que apuntaban a `kanban_test` y `kanban`. Vitest: 27/27. Tras la ejecución no quedó ningún contenedor de Testcontainers; `kanban-postgres` y `kanban-sonarqube` intactos.
  - **Validado:** CI en verde en GitHub Actions sobre `916f8e3` (PR #2) y sobre `b65fffa` (`master`, tras la fusión).
  - **Estado:** publicado en `master` (PR #2).

- **Corte vertical (26/11/2026, Claude):** ADR-001 D5, rama `feat/corte-vertical-tareas`.
  - **Backend:** `POST /tasks` (crear al final del grupo), `PATCH /tasks/{id}` (código y título), `POST /tasks/{id}/move` (mover o reordenar; `position` se limita al final) y `POST /tasks/{id}/archive?expectedVersion=`. Todas empiezan con `lockForWrite` y no toman locks de fila (ADR-001 D1). Respuesta `{ task, operation: { wipWarning } }` (Rev18 §4.3). Código único entre activas sin distinguir mayúsculas, comparado en la base con `lower(trim())`, la misma función que el índice. WIP STRICT rechaza; FLEXIBLE avisa; solo cuenta al crear o al cambiar de columna. Al archivar se guarda `archived_position` y se renumera el grupo.
  - **D2 comprobado:** al reordenar dentro del grupo, la tarea movida sube exactamente una versión y las vecinas no cambian. Hallazgo: `PESSIMISTIC_FORCE_INCREMENT` (emite solo `update task set version`, sin `FOR UPDATE`) debe pedirse **antes** del primer `flush`; si la tarea ya se escribió en esa transacción, Hibernate no incrementa nada.
  - **Defecto previo corregido:** `GET /api/boards` sin búsqueda respondía 500 (`lower(bytea)`: PostgreSQL no infiere el tipo de un parámetro `null`). Ahora se pasa cadena vacía. Prueba de regresión en `BoardControllerIntegrationTest`, comprobada en rojo sin la corrección.
  - **Pruebas:** `TaskLifecycleHttpIntegrationTest`, 15 casos HTTP sin `@Transactional` (cubre el resto de H6): alta, validaciones, código único, WIP, edición, conflictos de versión, reordenar, mover entre columnas y swimlanes, archivar, permisos (ADMIN, no miembro, anónimo, tablero archivado) y dos de concurrencia con PostgreSQL real (8 altas simultáneas contra WIP 3 y código único; 6 movimientos simultáneos con posiciones consecutivas).
  - **Frontend:** `BoardApiService`, ruta `/boards/:boardId` con `BoardPageComponent` (columnas, swimlanes, «Sin asignar» solo si tiene tareas, contador WIP, `+` por columna, edición al pulsar la tarjeta, botones ← ↑ ↓ → y Archivar) y lista y alta de tableros en la página de inicio. Lógica de disposición y movimiento en `board-layout.ts` con 5 pruebas. Un 409 no se reintenta: se muestra el mensaje y se recarga el tablero.
  - **Ejecución local:** backend 141/141, frontend 32/32. Prueba manual en la app real contra un PostgreSQL desechable: crear tablero, columnas, swimlane y tareas; código duplicado rechazado con el formulario abierto; subir, mover de columna, editar y archivar; conflicto de versión desde otra sesión (aviso y recarga con el dato nuevo); aviso WIP flexible y columna marcada. Vista móvil: funciona con desplazamiento horizontal. Contenedor desechable eliminado; `kanban-postgres` y `kanban-sonarqube` intactos.
  - **Fuera de esta unidad:** restaurar y eliminar tareas, archivo con buscador, drag & drop, alternativa móvil propia, WebSocket.

- **Ajustes de columnas (26/11/2026, Cline; revisado y corregido por Claude):** rama `feat/ajustes-columnas`, sin commit.
  - **Cline:** botón «⋯» en columnas y swimlanes (solo con `canEdit()`); diálogo de columna (renombrar, límite WIP con modo Flexible/Estricto, archivar con confirmación) y de swimlane (renombrar); cuatro métodos nuevos en `BoardApiService`, todos con `expectedVersion`. No tocó backend, `board-layout.ts` ni el movimiento de tareas.
  - **Correcciones de Claude en `board-page.ts`:**
    - Guardar sin cambios enviaba igualmente las dos peticiones. Ahora solo se envía lo que cambia.
    - Con nombre y límite cambiados a la vez, si el límite fallaba el nombre quedaba guardado y el diálogo se quedaba con la versión vieja: el siguiente intento daba siempre «modificado por otro usuario». Ahora el límite por debajo de las tareas activas se rechaza antes de enviar nada, y si una petición falla se cierra el diálogo y se recarga el tablero (nuevo parámetro `onError` de `run`).
    - Vaciar el límite WIP no lo quitaba: el campo numérico entrega `null` y el código esperaba `''`.
  - **Pruebas:** frontend 32/32, `ng build` correcto. Prueba manual en la app contra un PostgreSQL desechable: guardar sin cambios, solo nombre, solo WIP, ambos, quitar límite, límite menor que las tareas, conflicto desde otra sesión, archivar columna y renombrar swimlane. Contenedor eliminado; `kanban-postgres` y `kanban-sonarqube` intactos.

- **Restaurar, eliminar y archivo (26/11/2026, Claude):** rama `feat/restaurar-eliminar-tareas`, sin commit.
  - **Backend:** `POST /tasks/{id}/restore?expectedVersion=` y `DELETE /tasks/{id}?expectedVersion=`, con `lockForWrite` y sin locks de fila (ADR-001 D1). `TaskMutationResponse.operation` añade `locationChanged` y `alternativeColumnId` (Rev18 §4.3).
    - Restaurar (Rev18 §9): vuelve a su columna si está activa; si no, a la primera columna activa, al final del grupo, con `locationChanged`. En su grupo vuelve a su `archived_position`, limitada al tamaño actual. Conserva el swimlane si existe; si no, «Sin asignar». Código ocupado → `TASK_CODE_ALREADY_EXISTS`; WIP STRICT → `WIP_LIMIT_EXCEEDED`; FLEXIBLE avisa. Limpia `archived_at`, `archive_origin` y `archived_position`.
    - **Decisiones de códigos de error:** tarea archivada con su columna mientras la columna siga archivada (especificación §4.2) → 409 `COLUMN_ARCHIVED`; sin ninguna columna activa → 409 `INVALID_OPERATION`. Una tarea activa pedida para restaurar → 404 `TASK_NOT_FOUND` (D3).
    - Eliminar (Rev18 §8.7): activa o archivada; si estaba activa, renumera su grupo.
  - **Defecto corregido:** archivar subía la versión de la tarea dos veces (0 → 2), porque `archived_position` se asignaba antes del `flush` de las posiciones temporales. Ahora sube una. La prueba `rd00` lo vigila.
  - **Pruebas:** `TaskRestoreDeleteHttpIntegrationTest`, 15 casos HTTP sin `@Transactional`: posición restaurada y limitada, swimlane conservado o eliminado, columna alternativa, bloqueo por columna archivada, sin columnas activas, código ocupado, WIP, versión obsoleta, borrado de activa y de archivada, permisos, y dos de concurrencia con PostgreSQL real (6 restauraciones contra WIP 2 y dos con el mismo código; 8 borrados y movimientos simultáneos).
  - **Frontend:** `TaskArchiveComponent` en `/boards/:boardId/archive` con buscador, Restaurar (desactivado, con explicación, si la columna sigue archivada) y Eliminar con confirmación. Avisos de columna alternativa y de WIP. Enlace «Archivo» en la cabecera del tablero. 2 pruebas del componente.
  - **Ejecución local:** backend 156/156, frontend 34/34. Prueba manual en la app contra un PostgreSQL desechable: listado con la tarea bloqueada por su columna, restaurar a su posición, buscar con y sin resultados, eliminar, y restaurar en la columna alternativa con el aviso. Contenedor eliminado; `kanban-postgres` y `kanban-sonarqube` intactos.

- **Base de estilos (26/11/2026, Claude):** rama `feat/base-estilos`, sin commit. Unidad de solo frontend; no cambia comportamiento.
  - **Estructura nueva en `frontend/src/styles/`:** `_tokens.scss` (todas las variables CSS: colores, radios, sombras, tipografía), `_base.scss` (reset y elementos sin clase) y `_components.scss` (botones, enlaces, avisos, formularios, diálogos, insignias). `styles.scss` solo los importa.
  - **Cada pantalla conserva únicamente su distribución** y usa `var(--…)`. Ya no queda ningún color escrito a mano en los `.scss` de las pantallas (antes, 63 apariciones; el azul principal, 18). Los estilos de pantalla pasan de 495 a 145 líneas cambiadas; la base común suma 322.
  - **Clases comunes:** `.btn` (+ `-primary`, `-secondary`, `-danger`, `-success`, `-outline-danger`, `-sm`, `-block`, `-icon`), `.link`, `.back-link`, `.alert` (+ `-error`, `-success`, `-info`), `.form-group`, `.input`, `.field-error`, `.form-actions`, `.dialog` y compañía, `.badge`, `.empty`, `.visually-hidden`. La pantalla de acceso pasa de `.field`/`.error-banner`/`.submit-button` a las comunes (prueba `login.spec.ts` ajustada).
  - **Verificación:** se midieron los estilos calculados por el navegador de cada elemento de 9 pantallas (acceso, inicio de admin y de usuario, administración con y sin formulario, tablero, diálogo de tarea, diálogo de columna, archivo) antes y después, a 1024×768. Diferencias que quedan, todas deliberadas al unificar:
    - el botón de acceso usa el azul principal en lugar de un azul algo más oscuro que solo existía allí;
    - la página de inicio usa la tipografía de toda la aplicación (antes forzaba `sans-serif`);
    - en administración, la cabecera de la tabla, la insignia «Activo» y el fondo de los botones pequeños toman los tonos comunes, casi idénticos a los anteriores; los campos del formulario se apilan con el mismo espaciado que el resto;
    - el texto de algunos botones pasa de negro puro a casi negro (`#1a1a1a`, el color de texto general).
  - **Pruebas:** frontend 34/34, `ng build` de producción sin avisos de tamaño. Contenedor desechable eliminado; `kanban-postgres` y `kanban-sonarqube` intactos.

- **Tiempo real (26/11/2026, Claude):** rama `feat/tiempo-real`, sin commit. Especificación §10, Rev18 §11, Rev3.4 §15.
  - **Backend:** STOMP sobre WebSocket en `/ws` con el broker simple en memoria (`spring-boot-starter-websocket`, versión de Spring Boot). Destino único `/topic/boards/{boardId}`. Las 21 operaciones de escritura (tablero, columnas, swimlanes y tareas) registran un aviso `BoardEvent` (`type`, `boardId`, `entityId`, `version`, `occurredAt`, `actor`, `payload`) que `BoardEventRelay` envía solo tras el commit (`@TransactionalEventListener(AFTER_COMMIT)`); un rollback no envía nada.
  - **Seguridad:** el handshake exige sesión (regla general de `SecurityConfig`) y solo acepta el propio origen o los de `kanban.websocket.allowed-origins` (variable `WEBSOCKET_ALLOWED_ORIGINS`, vacía en producción; en desarrollo, `dev-env.ps1` pone `http://localhost:4200` si `.env` no da otro valor, así que no hay que configurar nada; documentada como opcional en `.env.example`). `BoardSubscriptionInterceptor` solo deja suscribirse a quien puede leer el tablero (misma regla que REST: propietario o ADMIN) y rechaza cualquier SEND: el canal es de solo lectura.
  - **Decisión (desviación consciente de Rev18 §11.2):** los avisos no llevan el estado de grupos y WIP; el cliente relee el tablero por REST al recibir cada aviso. Para 5–15 usuarios basta, y evita duplicar en los eventos la lógica de lectura. Si hiciera falta reducir lecturas, se puede añadir el snapshot sin cambiar el contrato.
  - **Frontend:** `BoardRealtimeService` (`@stomp/stompjs` 7.5.0, licencia Apache-2.0), una conexión por pantalla de tablero. Cada aviso recarga el tablero; también los del propio usuario, porque puede tener el tablero abierto en otra pestaña. Al reconectar se relee entero (sin repetición de avisos). Aviso discreto «Sin conexión: reintentando» mientras no hay conexión. Si la sesión ya no existe (reinicio del servidor), vuelve a la pantalla de acceso en vez de reintentar para siempre (`AuthService.sessionExpired`). Proxies de desarrollo con `/ws`.
  - **Pruebas:** `BoardRealtimeIntegrationTest`, 5 casos con servidor HTTP real, sesión real y WebSocket real: el aviso llega al propietario y al ADMIN; una escritura rechazada no emite aviso; un USER no miembro no puede suscribirse (verificado que la prueba falla si se quita la comprobación); sin sesión no se abre el WebSocket; el cliente no puede enviar mensajes. Frontend: 2 pruebas de `BoardRealtimeService` (suscripción, pérdida y resincronización).
  - **Ejecución local:** backend 161/161, frontend 36/36, `ng build` de producción sin avisos. Prueba manual en la app contra un PostgreSQL desechable: una tarea creada desde otra sesión aparece sola en la pantalla abierta; el ADMIN, en solo lectura, ve desaparecer una tarea archivada por el propietario y el contador WIP se actualiza; al parar el servidor aparece el aviso de conexión perdida y, al volver sin sesión, la pantalla pasa al acceso. Contenedor eliminado; `kanban-postgres` y `kanban-sonarqube` intactos.
  - **Defecto encontrado y corregido durante la prueba manual:** sin lista de orígenes, Spring rechaza el handshake desde el servidor de desarrollo de Angular (otro puerto) con 403; las pruebas automáticas no lo veían porque su cliente no envía `Origin`.

- **Cierre del incremento 4 (26/11/2026, Claude):** rama `feat/cierre-incremento-4`, publicada con PR. Informe: [`INFORME-CIERRE-INCREMENTO-4.md`](INFORME-CIERRE-INCREMENTO-4.md).
  - **Repaso de la tabla TSK y de los 14 criterios de la especificación §13:** el servidor ya lo tenía todo; faltaban la prueba de listados y búsqueda (TSK-011–014, nueva `cv16`) y varias operaciones en la pantalla.
  - **Pantalla del tablero:** buscador (código o título, con la ubicación de cada resultado); reordenar columnas y swimlanes desde su diálogo; eliminar columnas y swimlanes, con el recuento de tareas en la confirmación (ADR-001 D4); ajustes del tablero (renombrar y archivar); con el tablero archivado, «Archivado: solo lectura» y «Restaurar tablero».
  - **Archivo:** sección «Columnas archivadas» con Restaurar y Eliminar. Si al restaurar hay códigos ocupados, se dice cuáles.
  - **Estilos:** los botones de los diálogos saltan de línea enteros en lugar de partir su texto.
  - **Pruebas:** backend 162/162; frontend 45/45 en 9 archivos (nuevo `board-page.spec.ts`); `ng build` sin avisos. Prueba manual en la app real contra un PostgreSQL desechable, a 1280 px y 375 px (detalle en el informe, §10). Contenedor eliminado; `kanban-postgres` y `kanban-sonarqube` intactos.
  - **Queda para la siguiente unidad:** arrastre de tarjetas y alternativa táctil en móvil.

- **Fallo de la CI tras el PR #8 (26/11/2026, Claude):** rama `fix/ci-aislamiento-pruebas-frontend`, publicada en `master` (PR #9).
  - **Síntoma:** en GitHub fallan las 2 pruebas de `board-realtime.service.spec.ts` (`Cannot read properties of undefined (reading 'config')`); en local pasaban las 45. La aplicación no tiene ningún defecto: es un problema de cómo se ejecutan las pruebas.
  - **Causa:** el ejecutor de pruebas de Angular comparte un mismo entorno entre archivos de prueba si no se pide aislamiento (`isolate` es `false` por defecto). Esa prueba sustituye la librería STOMP por una falsa con `vi.mock`, y la sustitución solo funciona si la librería no estaba ya cargada. El nuevo `board-page.spec.ts` carga la pantalla del tablero, que carga la librería real. En GitHub, con menos procesadores, los dos archivos caen en el mismo hilo y la prueba de tiempo real acaba usando la librería real. En esta máquina, con 8 hilos, caían separados. Reproducido en local forzando un solo hilo: 2 fallos idénticos.
  - **Arreglo:** `"isolate": true` en las opciones de `test` de `frontend/angular.json`: cada archivo de prueba arranca en limpio. Resultado: 45/45 en modo normal y 45/45 con un solo hilo. Coste: la batería pasa de unos 13 s a unos 30 s en un solo hilo.

- **Arrastre de tarjetas (26/11/2026, Claude):** rama `feat/arrastre-tarjetas`, publicada en `master` (PR #10). Especificación §11. Sin cambios en el servidor.
  - **Librería:** `@angular/cdk` 22.2.7 (`@angular/cdk/drag-drop`), licencia MIT, del equipo de Angular; admite Angular 22 y 23.
  - **Cómo funciona:** cada celda (columna × swimlane, «Sin asignar» incluido) admite soltar, y todas están conectadas. Con ratón, la tarjeta se arrastra en cuanto se mueve; un clic sin mover sigue abriendo la edición. En pantallas táctiles hay que **mantener pulsada la tarjeta unos 0,3 s** antes de moverla: un deslizamiento normal sigue desplazando el tablero. Al acercar la tarjeta al borde, el tablero se desplaza solo hacia la columna siguiente. Mientras se arrastra aparece «Sin asignar» aunque esté vacío, para poder soltar allí.
  - **Lógica:** `dropTarget` en `board-layout.ts` (función pura) calcula `{ expectedVersion, columnId, swimlaneId, position }` con el índice en el destino sin la propia tarea, limitado al tamaño del grupo; devuelve `null` si la tarjeta vuelve a su sitio. `applyMove` coloca la tarjeta en local mientras llega la respuesta.
  - **Errores:** un 409 (versión desfasada, WIP estricto) no se reintenta: la tarjeta vuelve a su sitio, se muestra el motivo y se recarga el tablero. El aviso WIP flexible se muestra como con las flechas.
  - **Tiempo real:** si llega un aviso de cambio con una tarjeta en el aire, la pantalla espera a que se suelte para releer el tablero; repintarlo debajo del dedo cortaba el arrastre.
  - **Permisos:** solo quien puede editar (`canEdit()`) puede arrastrar y soltar; en solo lectura las tarjetas no se mueven.
  - **Se mantienen** los botones ← ↑ ↓ →: son la alternativa de teclado y de accesibilidad. *Cambia con `ARCH-006` (decisión del PO del 27/11/2026): dejarán de mostrarse por defecto y pasarán a ser una opción de accesibilidad.*
  - **Estilos:** `frontend/src/styles/_drag-drop.scss` (global, porque la copia que sigue al puntero se coloca fuera del componente): cursor de mano, sombra de la copia, hueco donde caerá y celdas de destino marcadas con un borde discontinuo.
  - **Pruebas:** 4 de `dropTarget`/`applyMove`/`boardRows` en `board-layout.spec.ts` y 7 de pantalla en `board-page.spec.ts` (celdas y tarjetas activas, «Sin asignar» al arrastrar, envío del movimiento, soltar en su sitio, 409 sin reintento, solo lectura, aviso en tiempo real durante el arrastre). Frontend **56/56**; `ng build` sin avisos.
  - **Prueba manual en la app real** contra un PostgreSQL desechable propio (`kanban-dnd-pg`, puertos 8093/4301, para no tocar el entorno de prueba del PO), con eventos de ratón y táctiles reales del navegador: reordenar en el grupo (arriba y abajo), mover a otra columna, a otro swimlane y a «Sin asignar» vacío; posiciones y versiones comprobadas en el servidor; aviso WIP flexible con la columna marcada; WIP estricto rechazado y la tarjeta vuelve; conflicto de versión desde otra sesión (un solo intento, aviso y título nuevo tras recargar); cambio de otra sesión durante el arrastre; clic sigue abriendo la edición y las flechas siguen funcionando; tablero archivado sin arrastre. En móvil emulado (375 px): pulsación larga arrastra, deslizamiento rápido no; soltar en una columna fuera de pantalla con desplazamiento automático. Contenedor y servidores propios eliminados; `kanban-postgres`, `kanban-sonarqube` y el entorno del PO (`kanban-cv-pg`, 8092/4300) intactos.
  - **Probado también por el PO** (26/11/2026) en Chrome, en modo escritorio y emulando un móvil: funciona.
  - **No probado:** tableta y móvil reales (solo emulación), lector de pantalla.

## En curso

- Nada en curso.

### Bloqueos

- **UC-01, Fase 1 (intento 1, 24/11/2026): no concluyente.** `BoardReadHttpIntegrationTest` se creó y compila, pero no ejecutó ningún endpoint: PostgreSQL rechazó la autenticación del usuario `kanban` en `kanban_test` (SQLSTATE 28P01). Causa: credenciales del proceso de prueba, no código. No se crearon ni modificaron datos en `kanban_test`.
- **UC-01, Fase 1 (intento 2, 25/11/2026): H1 reproducido.** Ejecutada en el contenedor temporal `kanban-uc01-pg` (127.0.0.1:55432); Flyway aplicó 9 migraciones allí. `BoardReadHttpIntegrationTest`: `Tests run: 4, Failures: 3, Errors: 0`. Las tres pruebas de lectura recibieron 500 (esperaban 200, 200 y 404). El log registra `ERROR: cannot execute SELECT FOR SHARE in a read-only transaction` con `SQLState: 25006`. El USER no miembro también recibe 500, porque el lock se toma antes de comprobar la pertenencia. Evidencia: `backend/target/surefire-reports/TEST-com.kanban.boards.BoardReadHttpIntegrationTest.xml`.
- **H16 confirmado (25/11/2026):** `DIAG application.yml=…/target/test-classes/application.yml`, y `open-in-view`, `ddl-auto` y `connection-init-sql` salen `null` en las pruebas.
- **Pendiente de verificar:** la salida del Bloque B (limpieza del contenedor temporal). Cline afirma que se hizo, pero no la adjuntó, y Docker no estaba en marcha al revisarlo.
- **Estado de la Fase 2:** autorizada por el Product Owner el 25/11/2026. Condición: antes de empezar, Cline ejecuta el Bloque B y adjunta su salida.
- **Revisión de la consultoría de la PARADA 2 (25/11/2026): UC-01 no aceptada.** El código compila entero, incluidas las pruebas (`mvnw -o test-compile`), pero:
  - H2 sigue sin corregir: `SwimlaneService.delete` todavía intercala las tareas.
  - Al eliminar una columna o un swimlane no se renumeran los restantes.
  - `restore` pierde el aviso WIP en la respuesta.
  - Los listados hacen una consulta por elemento, en lugar de una agregada.
  - No existe ninguna prueba UC1-01 a UC1-13.
  - Las pruebas adaptadas de concurrencia ya no prueban nada, y `SwimlaneRollbackIntegrationTest` usa un recuento que impide llegar al rollback.
  - No se ha ejecutado la suite de backend después de la Fase 2.
- **Cierre:** [`cline/UC-01b-cierre-unidad-correctiva.md`](cline/UC-01b-cierre-unidad-correctiva.md). Entregado a Cline el 25/11/2026.
- **UC-01b, resultado (25/11/2026, revisado por la consultoría):**
  - Correcciones A.1–A.10 aplicadas y revisadas en el código. H2 queda corregido (prefijo + sufijo).
  - `GlobalExceptionHandlerTest` (UC1-10) y `BoardErrorContractIntegrationTest` (UC1-11, UC1-13 y UC1-12 parcial) creados.
  - Compila entero, incluidas las pruebas.
  - Faltan UC1-01 a UC1-09 y el caso de tablero archivado de UC1-12.
  - No se ha ejecutado ninguna suite de backend.
- **Continuación:** [`cline/UC-01c-pruebas-y-ejecucion.md`](cline/UC-01c-pruebas-y-ejecucion.md). Entregado a Cline el 25/11/2026.
- **Comprobación directa en PostgreSQL (24/11/2026):** `SELECT … FOR SHARE` dentro de `BEGIN READ ONLY` devuelve `25006`. Consulta de solo lectura sobre la base `kanban_test` persistente, sin escrituras. Confirma el mecanismo de H1 en el motor. Falta reproducirlo desde la aplicación: lo hará la Fase 1 del reintento.

## C. Hoja de ruta inmediata

1. **Implementación del Bloque 1 del backend de tareas**, conforme al diseño documentado en [`hito-2a-incremento-4-bloque-1-diseno-tecnico.md`](hito-2a-incremento-4-bloque-1-diseno-tecnico.md), una vez autorizada. Incluye las lecturas REST, consultas, DTO, autorización de lectura y correcciones transversales de locks previstas, pero no declara implementadas ni validadas las operaciones mutacionales posteriores.
2. **Pruebas de integración acompañando cada bloque del backend de tareas**, cubriendo las reglas funcionales implementadas en ese bloque. No se pospone la integración hasta el final de toda la unidad.
3. **Pruebas específicas de concurrencia con PostgreSQL real**, una vez disponibles los bloques funcionales necesarios, para verificar el comportamiento real de locks, WIP, posiciones, código, rollback y restauraciones.
4. **Corrección dentro del trabajo correspondiente de las desviaciones respecto a Rev18**, cuando el análisis o las pruebas las identifiquen. No se debe implementar primero sobre un protocolo incorrecto ni convertir estas correcciones en una refactorización desconectada.
5. **Eventos `AFTER_COMMIT` y WebSocket/STOMP**, después de estabilizar las operaciones REST y sus transacciones.
6. **Frontend Kanban y pruebas manuales responsive**, después de estabilizar REST, eventos y contrato de sincronización.
7. **Informe de cierre del incremento**, con pruebas ejecutadas, evidencias, limitaciones y estado publicado.

Para deuda técnica que no sea necesaria para cerrar este incremento, consultar [`TECHNICAL_BACKLOG.md`](TECHNICAL_BACKLOG.md).

## D. Siguiente paso concreto

### Unidad recomendada: backend completo de operaciones de tareas

- **Objetivo:** implementar el contrato REST y el servicio de aplicación del ciclo de vida mínimo de `Task` definido por la especificación y Rev18.
- **Incluye:** DTOs, respuestas, consultas, creación, consulta activa/archivada, edición, movimiento, reordenación, archivado, restauración, eliminación, búsqueda, autorización, versionado, unicidad, posiciones, WIP y locks/revalidaciones aprobados. Se dividirá internamente en bloques manejables definidos durante el análisis y planificación de esta unidad; cada bloque deberá fijar antes de implementarse su objetivo y alcance, dependencias, operaciones incluidas, criterios de aceptación y pruebas correspondientes.
- **Queda fuera:** WebSocket/STOMP, frontend, nuevas funcionalidades fuera de Hito 2a, rediseño de las decisiones aprobadas y cambios de infraestructura no imprescindibles.
- **Dependencias:** entidades, repositorios y migraciones existentes; decisiones de [`hito-2a-especificacion-funcional-v0.4.md`](hito-2a-especificacion-funcional-v0.4.md) y [`hito-2a-incremento-4-diseno-tecnico-rev-18.md`](hito-2a-incremento-4-diseno-tecnico-rev-18.md).
- **Terminada cuando:** existan los endpoints y servicio completos, las reglas funcionales y de autorización estén cubiertas, el protocolo de locks de Rev18 se aplique desde el inicio de cada operación, las desviaciones existentes se hayan corregido dentro del trabajo afectado, se traduzcan los conflictos previstos y cada bloque disponga de sus pruebas de integración. La batería específica de concurrencia con PostgreSQL real deberá ejecutarse y registrarse antes de considerar validado el resultado. Implementado no significa validado hasta ejecutar y registrar esas pruebas.

## E. Decisiones y referencias

- La autoridad funcional es [`hito-2a-especificacion-funcional-v0.4.md`](hito-2a-especificacion-funcional-v0.4.md), estado aprobada.
- La referencia técnica definitiva del Incremento 4 es [`hito-2a-incremento-4-diseno-tecnico-rev-18.md`](hito-2a-incremento-4-diseno-tecnico-rev-18.md), estado aprobada.
- Las decisiones y deudas técnicas no específicas del cierre inmediato están en [`TECHNICAL_BACKLOG.md`](TECHNICAL_BACKLOG.md).
- La evidencia de regresión de noviembre de 2026 está en [`regression-validation-november-2026.md`](regression-validation-november-2026.md).
- La auditoría estática del Incremento 4 realizada antes de este registro es la base del estado inicial; no se repite aquí ni se sustituye la documentación técnica.

## F. Validación y calidad

### Última ejecución registrada

- **Unidad 2b-3, miembros en pantalla (27/11/2026), en local, sin commit:** frontend 95/95, `ng build` sin avisos, backend 225/225 (Testcontainers), prueba manual con dos usuarios en dos navegadores (criterios 1, 4, 7, 8, 9 y 13). CI pendiente hasta que haya PR.
- **Unidad 2b-2, miembros en el servidor (27/11/2026), CI de GitHub Actions:** verde sobre `1038707` (PR #13) y sobre `c3018ca` (`master`). En local: backend 225/225 (Testcontainers); frontend sin cambios.
- **Unidad 2b-1, permisos en el servidor (27/11/2026), CI de GitHub Actions:** verde sobre `4a9ed61` (PR #12) y sobre `6d1a414` (`master`). En local: backend 199/199 (Testcontainers); frontend sin cambios.
- **Diseño 2b-0 y corrección del cambio de rol (27/11/2026), CI de GitHub Actions:** verde sobre `83386ce` (PR #11) y sobre `c176f43` (`master`). En local: backend 165/165, frontend 59/59, `ng build` sin avisos, prueba manual en la app real.
- **Arrastre de tarjetas (26/11/2026), CI de GitHub Actions:** verde sobre `1a0d7d6` (PR #10) y sobre `530bce2` (`master`). En local: frontend 56/56, `ng build` sin avisos, prueba manual en la app real (escritorio y móvil emulado). El backend no cambia.
- **Arreglo de la CI (26/11/2026), CI de GitHub Actions:** verde sobre `300e3e2` (PR #9) y sobre `9e87e30` (`master`). En local: frontend 45/45 en modo normal y 45/45 forzando un solo hilo.
- **Cierre del incremento 4 (26/11/2026), CI de GitHub Actions:** en rojo sobre `59f6742` (PR #8) y sobre `2401128` (`master`): el backend pasa (162/162) y fallan las 2 pruebas de `board-realtime.service.spec.ts`. En local: backend 162/162, frontend 45/45, `ng build` sin avisos, prueba manual en la app real.
- **Tiempo real (26/11/2026), CI de GitHub Actions:** verde sobre `b3c600c` (PR #7) y sobre `00a09d1` (`master`). En local: backend 161/161, frontend 36/36 en 8 suites, y prueba manual con dos sesiones.
- **Base de estilos (26/11/2026), CI de GitHub Actions:** verde sobre `7eab18d` (PR #6) y sobre `a2103a7` (`master`).
- **Restaurar, eliminar y archivo (26/11/2026), CI de GitHub Actions:** verde sobre `960813d` (PR #5) y sobre `1106815` (`master`).
- **Ajustes de columnas (26/11/2026), CI de GitHub Actions:** verde sobre `cef7e31` (PR #4) y sobre `dda0e40` (`master`).
- **Corte vertical (26/11/2026), CI de GitHub Actions:** verde sobre `a26deef` (PR #3). En local: backend 141/141, frontend 32/32 en 6 suites, y prueba manual en la app real.
- **UC-02 (25/11/2026), CI de GitHub Actions:** verde sobre `916f8e3` (PR #2, 1 min 30 s) y sobre `b65fffa` (`master`, 1 min 24 s). En local: backend 125/125 con Testcontainers (`postgres:16`), frontend 27/27. Java 25, Node 24.22.1.

### Ejecución de regresión de noviembre

- **Informe:** [`regression-validation-november-2026.md`](regression-validation-november-2026.md).
- **Fecha:** 21/11/2026.
- **Estado probado:** `c909c3128fc3cf93db9fed39f6be987bbd909aec`, con los cambios locales indicados en el informe.
- **Entorno:** Java 25.0.5.0.3, Maven 3.8.6, Node.js 24.22.1, Vitest 5.1.0, PostgreSQL temporal 16.15.
- **Comandos registrados:** `mvn test` con datasource/Flyway temporales y `npm test -- --no-watch`.
- **Backend:** 104/104 pruebas superadas en la validación final; `BUILD SUCCESS`.
- **Frontend:** 27/27 pruebas superadas en 5/5 suites; resultado correcto.
- **Evidencia adicional:** la ejecución dirigida de concurrencia registrada en el informe pasó cinco veces; la batería completa posterior obtuvo 3/3 en `BoardConcurrencyIntegrationTest`.

### Distinción de estados

- **Pruebas escritas:** existen para la base de tableros, columnas, swimlanes, persistencia y algunos escenarios de rollback/concurrencia.
- **Pruebas ejecutadas:** las descritas arriba, sobre `c909c312...` y no sobre el HEAD actual.
- **Pruebas superadas:** 104 backend y 27 frontend en la validación final documentada.
- **Pendiente de validar:** el HEAD actual; el ciclo de vida de tareas, su concurrencia completa, eventos/WebSocket, frontend Kanban y las pruebas manuales responsive.
- **Pendiente específico de la corrección WIP:** revisar y probar la combinación `board_coordination FOR SHARE` + autorización de escritura en `configureWip`, incluidos USER propietario, USER no propietario, ADMIN y tablero archivado. No se ejecutaron validaciones en esta sesión.

No se debe marcar una capacidad como validada solo porque exista código o una prueba escrita.

## G. Estado Git

- **Rama actual:** `feat/miembros-pantalla`, creada desde `master` en `c3018ca`; sin commit: la unidad 2b-3 (miembros en pantalla y sus pruebas) y la puesta al día de este archivo. Commit y PR, cuando el PO lo autorice.
- **Último commit publicado en `origin/master`:** `c3018ca` — `Merge pull request #13 from JorgeLFD/feat/miembros-servidor`. Fusionado por el PO el 27/11/2026.
- **Ramas fusionadas** (`fix/uc-01-coordinacion-tablero`, `feat/uc-02-testcontainers-ci`, `feat/corte-vertical-tareas`, `feat/ajustes-columnas`, `feat/restaurar-eliminar-tareas`, `feat/base-estilos`, `feat/tiempo-real`, `feat/cierre-incremento-4`, `fix/ci-aislamiento-pruebas-frontend`, `feat/arrastre-tarjetas`, `docs/hito-2b-diseno-tecnico`, `feat/permisos-servidor`, `feat/miembros-servidor`): borradas en local. En GitHub se conservan a propósito, como registro de trazabilidad (decisión del PO, 26/11/2026).
- **Cambios locales sin versionar:** `.clinerules/`, que se ha dejado fuera de los commits a propósito.
- **Autoría:** los commits y PR no llevan atribución a herramientas de IA.
- No se incluyen secretos ni credenciales.

# Informe de cierre — Hito 2b, colaboración y permisos por tablero

- **Fecha:** 30/11/2026.
- **Estado:** **implementado, probado y aprobado por el PO** el 30/11/2026, con la prueba manual de dos personas superada ese mismo día; publicado en `master` (PR #15) con la CI en verde sobre `e5bbfee`.
- **Alcance:** miembros de un tablero, 12 permisos por miembro con perfiles de plantilla, comprobación en el servidor de todas las escrituras, pasar la propiedad, pantalla según permisos y tiempo real entre usuarios distintos.
- **Referencias:** especificación [`hito-2b-especificacion-funcional-v1.0.md`](hito-2b-especificacion-funcional-v1.0.md) (§9 criterios, §11 unidades), diseño [`hito-2b-diseno-tecnico.md`](hito-2b-diseno-tecnico.md) (§7 plan de pruebas, §10 decisiones PO-1 a PO-9), [`ADR-001`](ADR-001-coordinacion-por-tablero.md) (lock por tablero), [`ADR-003`](ADR-003-testcontainers-y-ci.md) (pruebas y CI), [`ADR-004`](ADR-004-roles-de-plataforma.md) (roles de plataforma).

## 1. Resultado

Los 13 criterios de la especificación §9 están demostrados con pruebas automáticas y con una prueba manual entre dos personas reales distintas. El criterio 12 (tableros existentes) se demuestra con la prueba de migración y con la batería completa, que sigue pasando con tableros de un solo propietario.

En la prueba manual salieron dos defectos de pantalla, corregidos en esta unidad (§9): un Lector no podía abrir el detalle de una tarea, y el aviso de choque al guardar una tarea aparecía en la pantalla del tablero y no en la ficha que se estaba editando.

El análisis SonarQube, atrasado desde el 20/11/2026, se ha puesto al día (§10).

## 2. Unidades

| # | Unidad | PR | Qué dejó hecho |
|---|---|---|---|
| 2b-0 | Diseño técnico, especificación v1.0 y ADR-004 | #11 | Cómo se guardan y comprueban los permisos; corrección del cambio de rol (PO-8) |
| 2b-1 | Permisos en el servidor | #12 | V10, `BoardPermission`, `BoardProfile`, una sola puerta `lockForWrite(..., permisos)` para las 20 escrituras de un tablero; `accessType` y `permissions` reales |
| 2b-2 | Miembros en el servidor | #13 | Siete endpoints, cinco errores nuevos, cinco avisos nuevos y cierre del WebSocket con 4403 al retirar o salir |
| 2b-3 | Miembros en pantalla | #14 | `can()`, botones según permisos, tipo de acceso en la lista, diálogo de miembros, tratamiento del 4403 y del 403 |
| 2b-4 | Cierre | — | Repaso de criterios con 3 pruebas nuevas, prueba manual con dos personas, 2 defectos corregidos, SonarQube y este informe |

## 3. Arquitectura añadida

- **Base de datos:** `V10__board_member_permissions.sql` añade a `board_member` 12 columnas booleanas `perm_*` y `version`. Los propietarios existentes reciben los 12; no se crea ninguna fila. El trigger diferido del propietario exige que sea miembro **y** que tenga los 12, en cualquier `UPDATE` de `board_member`.
- **Permisos:** se guardan los permisos, no el perfil. El perfil que se muestra se deduce: Lector, Básico o Colaborador si coinciden exactamente; si no, «A medida» (PO-1).
- **Una sola puerta:** `BoardChildAccessService` comprueba, en este orden, lock del tablero (404), sesión (401), ADMIN (403), miembro (404), permisos (403) y archivado (409). `lockForWrite` para las escrituras, `lockForBoardRestore` para restaurar el tablero, `lockForMembership` para los miembros y `authorizeReadWith` para el buscador. Ningún servicio compara ya `ownerId` para autorizar.
- **Tiempo real:** `BoardSessionRegistry` apunta conexiones y suscripciones; al retirar o salir, y solo tras el commit, cierra con **4403** las conexiones de esa persona a ese tablero. Sus conexiones a otros tableros siguen.
- **Pantalla:** `board-permissions.ts` (`can(board, permiso)` y las reglas dobles) decide cada botón. `BoardMembersComponent` gestiona miembros. Con un aviso de miembros se relee el tablero, y con él los permisos, sin recargar la página.

## 4. Endpoints nuevos

| Endpoint | Quién | Notas |
|---|---|---|
| `GET /api/boards/{b}/members` | Miembro o ADMIN | Propietario primero, luego por nombre; desactivados con `active: false`; nunca el correo |
| `GET /api/board-profiles` | Cualquier sesión | Las tres plantillas fijas |
| `GET /api/boards/{b}/member-candidates?q=` | `MEMBERS_MANAGE` | Activos, no ADMIN, no miembros; mínimo 2 caracteres; máximo 10 |
| `POST /api/boards/{b}/members` | `MEMBERS_MANAGE`; «A medida» también `PERMISSIONS_MANAGE` (PO-5) | 201 |
| `PUT /api/boards/{b}/members/{u}/permissions` | `PERMISSIONS_MANAGE` | Con `expectedVersion`; puede dar permisos que no tiene (D3) |
| `DELETE /api/boards/{b}/members/{u}?expectedVersion=` | `MEMBERS_MANAGE` | Corta su tiempo real (PO-6) |
| `POST /api/boards/{b}/leave` | Cualquier miembro salvo el propietario | También en un tablero archivado (PO-3) |
| `POST /api/boards/{b}/transfer-ownership` | Solo el propietario | Con la versión del tablero; solo a un miembro activo |

Errores nuevos: `MEMBER_NOT_FOUND` (404), `MEMBER_ALREADY_EXISTS`, `MEMBER_INACTIVE`, `BOARD_OWNER_PROTECTED` y `SELF_MEMBERSHIP_CHANGE` (409). Avisos nuevos: `MEMBER_ADDED`, `MEMBER_PERMISSIONS_CHANGED`, `MEMBER_REMOVED`, `MEMBER_LEFT` y `OWNERSHIP_TRANSFERRED`.

## 5. Criterios de aceptación (especificación §9)

| # | Criterio | Pruebas automáticas | Prueba manual (§8) |
|---|---|---|---|
| 1 | El propietario añade un miembro y este ve el tablero en su lista, con su tipo de acceso | `BoardMembersHttpIntegrationTest.anadirConUnPerfilYElNuevoMiembroVeElTableroEnSuLista`; `home.spec.ts` | Paso 1 |
| 2 | Cada permiso permite su operación y, sin él, el servidor la rechaza | `BoardPermissionMatrixHttpIntegrationTest.cadaEscrituraPideSusPermisos` (21 casos: con exactamente sus permisos, 2xx, cambio y aviso; sin cada uno, 403 sin cambio ni aviso) | Pasos 3 y 5 |
| 3 | Las operaciones con dos permisos se rechazan si falta cualquiera | La misma matriz: `COLUMN_ARCHIVE`, `COLUMN_RESTORE`, `COLUMN_DELETE_WITH_TASKS`; `board-permissions.spec.ts` | Paso 5 |
| 4 | Un Lector ve, busca y consulta el Archivo, pero no cambia nada | `lectorNoEscribeNadaPeroLoLeeTodo`; `board-page-permissions.spec.ts` (Lector sin botones y ficha de solo lectura); `task-archive.spec.ts` | Paso 2 |
| 5 | Las reglas de §6 se cumplen con peticiones a mano | `nadieSeCambiaLosSuyosNiTocaAlPropietario`, `retirarRespetaLasReglasYLaVersion`, `anadirAMedidaExigeTambienCambiarPermisos`, `sePuedeDarUnPermisoQueNoSeTiene…` (MockMvc, sin la pantalla); `board-members.spec.ts` | Paso 6 |
| 6 | El propietario no pierde permisos, no es retirado y no sale | `V10MigrationIntegrationTest` (trigger), `unMiembroPuedeSalirYElPropietarioNo`, `retirarRespetaLasReglasYLaVersion` | Paso 6 |
| 7 | Un retirado deja de ver el tablero y de recibir avisos al momento | `elRetiradoDejaDeVerElTableroYDeEscribirEnEl`, `BoardMembersConcurrencyIntegrationTest` (3 casos de escrituras alrededor de la retirada), `alRetirarAUnMiembroSuConexionSeCierraCon4403…` (< 2 s), `board-page-permissions.spec.ts` (4403 + 404) | Paso 10 |
| 8 | Dos miembros ven los cambios del otro; si chocan, prevalece el primero | `dosCambiosDePermisosConLaMismaVersionPrevaleceElPrimero`, **`dosMiembrosVenLosCambiosDelOtroYSiChocanPrevaleceElPrimero` (nueva)**, `losCincoAvisosDeMiembrosLleganALosSuscritos`; **`board-page.spec.ts`, ficha de la tarea (nuevas)** | Pasos 3 y 4 |
| 9 | La pantalla muestra solo lo que cada uno puede hacer y se ajusta sola | `board-page-permissions.spec.ts` (Lector, Básico, «⋯», `MEMBER_PERMISSIONS_CHANGED`), `board-members.spec.ts` | Pasos 3, 5 y 9 |
| 10 | El ADMIN sigue en solo lectura y no gestiona miembros | `adminDeLaPlataformaSoloLee`, `elAdminDeLaPlataformaNoGestionaMiembros`, `buscarExigeAnadirYRetirarMiembros`; `board-permissions.spec.ts`; **`board-members.spec.ts`, ADMIN (nueva)** | Paso 8 |
| 11 | Un tablero archivado es de solo lectura para sus miembros | `tableroArchivadoEsDeSoloLecturaParaTodos`, `enUnTableroArchivadoSoloSePuedeSalir`; `board-permissions.spec.ts`; **`board-members.spec.ts`, tablero archivado (nueva)** | Paso 7 |
| 12 | Los tableros existentes siguen igual | `V10MigrationIntegrationTest` (propietarios con los 12, `version = 0`, ninguna fila nueva) y la batería anterior al 2b, que sigue pasando | — (sin paso propio; el PO puede comprobarlo con su base de desarrollo) |
| 13 | Al pasar la propiedad, el nuevo tiene todo y el antiguo es un miembro más; solo el propietario puede hacerlo | `alPasarLaPropiedadElNuevoTieneTodoYElAntiguoEsUnMiembroMas`, `soloElPropietarioPasaLaPropiedadYSoloAUnMiembroActivo`, `V10MigrationIntegrationTest`; `board-members.spec.ts` | Paso 9 |

## 6. Huecos encontrados en el repaso y cubiertos

- **Criterio 8, servidor:** los choques probados eran entre el propietario y un miembro. Nueva `dosMiembrosVenLosCambiosDelOtroYSiChocanPrevaleceElPrimero` (servidor, sesiones y WebSocket reales): dos miembros, ninguno propietario; cada uno recibe el aviso de la tarea que crea el otro; al editar a la vez la misma tarea con la misma versión, una petición da 200 y la otra 409 `RESOURCE_VERSION_CONFLICT`; en la base queda la primera y los dos reciben un único aviso, el del cambio que prevaleció.
- **Criterio 10, pantalla:** no se probaba que la lista de miembros del ADMIN saliera sin botones. Nueva prueba en `board-members.spec.ts`.
- **Criterio 11, pantalla:** tampoco la lista de miembros de un tablero archivado: nadie gestiona, un miembro puede salir y el propietario no puede pasar la propiedad (PO-3). Nueva prueba en `board-members.spec.ts`.
- **Comprobado que detectan fallos:** quitando la comprobación de versión al editar una tarea falla la prueba del servidor; dejando gestionar en un tablero archivado y salir al ADMIN fallan las dos de pantalla.

## 7. Pruebas ejecutadas y resultados

- **Servidor:** `./mvnw test` con Testcontainers (`postgres:16` efímero), Java 25: **226 pruebas, 0 fallos** (225 previas y 1 nueva).
- **Pantalla:** `ng test --no-watch` (Vitest): **100 pruebas, 0 fallos, en 14 archivos** (95 previas y 5 nuevas).
- **Compilación de producción:** `ng build` correcta, sin avisos de tamaño.
- **Rendimiento de la máquina:** una ejecución de la pantalla dio 2 fallos por tiempo agotado (5 s) mientras el procesador estaba al 100 % por otros programas. Repetida con la máquina en reposo pasó entera, con y sin los cambios: no es un defecto de la aplicación ni de las pruebas.

## 8. Prueba manual con dos personas (30/11/2026)

En la aplicación real (servidor y pantalla de desarrollo) contra un PostgreSQL desechable (`kanban-cv-pg`), ya eliminado. El PO como `po-demo` (propietario de «Sprint 48») y otra persona como `bea`, cada uno en su navegador y con su sesión; un administrador de la plataforma (`admin-demo`) para el criterio 10. Diez pasos:

1. Añadir a Bea como Lectora y verlo en su lista (criterio 1).
2. Como Lectora: sin `+`, flechas, arrastre, Archivar ni «⋯»; buscar; Archivo sin botones; ficha de tarea de solo lectura (criterio 4).
3. Pasarla a Básica: la pantalla de Bea muestra `+` y flechas sin recargar; crea una tarea y el PO la ve al momento (criterios 9, 2 y 8).
4. Los dos editan la misma tarea: prevalece el primero y el aviso sale en la ficha del segundo, con el dato vigente (criterio 8).
5. Gestionar columnas sin archivar tareas: puede renombrar, pero no archivar la columna; con los dos permisos, sí (criterios 2 y 3).
6. Con permisos de miembros: Bea no puede tocar su fila ni la del propietario; añade a otra persona y le cambia los permisos; el propietario no puede salir (criterios 5 y 6).
7. Tablero archivado: solo lectura para Bea, sin gestión de miembros, con «Salir»; restaurarlo (criterio 11).
8. El administrador ve el tablero y los miembros sin ningún botón de cambio (criterio 10).
9. Pasar la propiedad a Bea con confirmación: ella pasa a propietaria con todo; el PO, a «A medida» sin poder pasarla (criterio 13).
10. Bea retira al PO con el tablero abierto: su pantalla vuelve sola a la lista con «Ya no eres miembro de este tablero» (criterio 7).

**Resultado:** en la primera pasada fallaron los pasos 2 y 4 (§9). Tras corregirlos, el PO repitió esos pasos y siguió hasta el final: **todo bien**. `kanban-postgres` y `kanban-sonarqube`, intactos.

## 9. Defectos encontrados en la prueba manual y corregidos

Decisiones del PO del 30/11/2026: ficha de solo lectura, y aviso dentro de la ficha con el dato vigente.

- **El Lector no podía abrir el detalle de una tarea** (paso 2). La ficha solo existía para editar, y la tarjeta quedaba desactivada sin permiso `TASK_EDIT`. Ahora, sin ese permiso (Lector, ADMIN o tablero archivado), la tarjeta abre una ficha «Tarea» con código, título, columna y swimlane, con los campos de solo lectura y un único botón «Cerrar». No envía nada.
- **El aviso de choque salía en la pantalla de debajo** (paso 4). Ahora la ficha sigue abierta con el aviso dentro: «Otra persona ha cambiado esta tarea mientras la editabas. Abajo tienes lo que guardó; tus cambios no se han guardado.». Se relee la tarea (`GET /tasks/{id}`, nuevo `BoardApiService.getTask`) y la ficha muestra lo que guardó la otra persona, con su versión, así que al volver a guardar ya no choca. Si entretanto la tarea se archivó o se eliminó, la ficha lo dice y queda de solo lectura. Un 403 o la retirada del tablero siguen como antes (mensaje general y relectura). Sin cambios en el servidor.
- **Pruebas nuevas:** `board-page-permissions.spec.ts` (ficha de solo lectura del Lector) y `board-page.spec.ts` (choque con el dato vigente y nuevo guardado con la versión buena; tarea desaparecida). Comprobado que fallan las tres sin la corrección. Comprobado también en la app real con dos sesiones.

## 10. SonarQube (puesta al día)

Último análisis anterior: 20/11/2026, con 2 incidencias abiertas en el servidor (las dos siguen, revisadas antes: `S1452` en `AuthController` y `S3330`, la cookie `XSRF-TOKEN` sin `HttpOnly`, a propósito porque la pantalla la lee) y 0 en la pantalla.

Análisis del 30/11/2026: **47 nuevas en el servidor y 18 en la pantalla, ninguna un defecto real.** Revisadas con el PO antes de tocar nada:

| Grupo | Contenido | Nº | Decisión del PO |
|---|---|---|---|
| A | Campos, `import` y una variable sin uso (`ColumnService`, `SwimlaneService`, dos pruebas), restos del cambio de permisos | 6 | **Corregido** |
| B | `withFetch()` en desuso en Angular 22 (la API Fetch ya es la opción por defecto) | 2 | **Corregido** |
| C | Estilo o falsos positivos: varias sentencias por línea en `Task.java` (Sonar cree que dependen de un `if` y no dependen), la palabra «todo» de un comentario tomada como `TODO`, `Thread.sleep` deliberado en pruebas de concurrencia, aserciones que se podrían escribir más cortas, ternarios anidados, listas que podrían ser `Set`, tipos de retorno `EnumSet` | 57 | Se dejan como están |

Tras corregir A y B, y tras la corrección de la ficha: **43 abiertas en el servidor y 16 en la pantalla**, todas del grupo C o anteriores; ninguna nueva. El *quality gate* sigue en rojo por dos condiciones: incidencias nuevas (las del grupo C) y cobertura 0 %, porque el análisis no recibe datos de cobertura (no hay JaCoCo ni informe `lcov` configurados); no significa que falten pruebas.

`sonarqube/README.md` corregido: ya no dice que las pruebas usan `kanban_test` (desde ADR-003 usan Testcontainers) y explica cómo lanzar el análisis a mano cuando PowerShell no permite scripts sin firmar.

## 11. Limitaciones conocidas

- Los perfiles son fijos; perfiles editables y propios quedan para después del 2b (D2).
- Todo lo que necesita correo (invitar a quien no tiene cuenta, registro libre, recuperar contraseña) va en un bloque propio (`ARCH-005`).
- El broker STOMP y el registro de sesiones están en memoria: con más de una instancia del servidor, ni los avisos ni el corte con 4403 llegarían a las conexiones de la otra. Hoy hay una sola.
- Dar «Cambiar permisos de otros miembros» equivale a confiar el tablero entero, salvo al propietario (consecuencia aceptada de D3).
- Si dos personas editan la misma tarea, lo que escribió la segunda no se conserva: se le muestra lo que guardó la primera y tiene que volver a escribirlo (decisión del PO, 30/11/2026).
- Las flechas ← ↑ ↓ → siguen visibles para todos hasta la unidad «Mi cuenta» (`ARCH-006`).
- El *quality gate* de SonarQube sigue en rojo (§10).

## 12. Pasos manuales pendientes

- Los aplazados del Incremento 4 (tableta y móvil reales; persistencia tras reinicio con la base de desarrollo), sin prioridad.
- Criterio 12 en la base de desarrollo del PO: comprobar que sus tableros siguen como estaban tras migrar a V10. Opcional: la prueba de migración ya lo demuestra.

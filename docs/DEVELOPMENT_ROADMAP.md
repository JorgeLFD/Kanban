# Hoja de ruta de desarrollo — Kanban

> Documento maestro de planificación. Describe el recorrido desde el estado documental y técnico actual hasta una primera versión estable y utilizable, sin sustituir las especificaciones funcionales, los diseños técnicos ni el registro operativo del proyecto.

**Última actualización documental:** 30/12/2026 (tras publicar «Mi cuenta», PR #17; la versión anterior era del 30/11/2026)  
**Estado del roadmap:** APROBADO como mapa documental de trabajo; no constituye por sí mismo aprobación de nuevas funcionalidades, fechas, estimaciones ni cambios de diseño. El estado al día de cada unidad está en [`PROJECT_STATUS.md`](PROJECT_STATUS.md).

## Índice

1. [Visión y objetivos del producto](#1-visión-y-objetivos-del-producto)
2. [Estado de partida](#2-estado-de-partida)
3. [Hoja de ruta por hitos](#3-hoja-de-ruta-por-hitos)
4. [Frontend y experiencia de usuario](#4-frontend-y-experiencia-de-usuario)
5. [Arquitectura y calidad técnica](#5-arquitectura-y-calidad-técnica)
6. [Validación y consolidación](#6-validación-y-consolidación)
7. [Backlog y decisiones pendientes](#7-backlog-y-decisiones-pendientes)
8. [Criterios de finalización del producto](#8-criterios-de-finalización-del-producto)
9. [Documentos de referencia](#9-documentos-de-referencia)

## Convención de estados

Los estados no son equivalentes:

- **PROPUESTA:** idea o alternativa todavía no aprobada.
- **APROBADO:** decisión o alcance aceptado documentalmente.
- **IMPLEMENTADO:** existe código o configuración, sin implicar pruebas suficientes.
- **VALIDADO:** las pruebas o evidencias previstas se ejecutaron sobre el estado de código correspondiente y cumplen su objetivo.
- **CONSOLIDADO:** el resultado está recogido en un commit identificado.
- **PUBLICADO:** el commit o resultado está disponible en el remoto o mecanismo de entrega correspondiente.
- **EN CURSO:** trabajo iniciado pero no terminado.
- **PENDIENTE:** trabajo conocido que aún no se ha realizado o validado.
- **POR DEFINIR:** falta una decisión o criterio explícito.

## 1. Visión y objetivos del producto

### 1.1. Producto

Kanban es una aplicación web propia de gestión de tableros Kanban, concebida como alternativa mantenible a KanbanFlow para equipos de aproximadamente **5–15 usuarios**. El producto debe permitir organizar trabajo mediante tableros, columnas, swimlanes y tareas, con persistencia fiable y colaboración progresiva.

El objetivo de la primera versión utilizable es entregar un producto sencillo, robusto y ampliable, evitando complejidad arquitectónica que no responda a una necesidad real. La especificación funcional de Hito 2a fija la base funcional sobre la que se construirá la colaboración y los permisos granulares de Hito 2b.

### 1.2. Usuarios y escenario de uso

- **USER:** usuario operativo. Crea tableros, es su propietario y puede ser miembro de los de otros con los permisos que le den (Hito 2b).
- **ADMIN:** administrador de la plataforma. Ve todos los tableros en solo lectura, no es miembro de ninguno y no gestiona miembros. El rol de una cuenta se elige al crearla y no cambia nunca ([`ADR-004`](ADR-004-roles-de-plataforma.md)).
- **Escenario:** un equipo pequeño trabaja sobre tableros compartidos, con PostgreSQL como fuente de verdad y los cambios de cada uno visibles al momento para los demás (tiempo real).

La entidad `Team`/`Workspace` no forma parte del MVP; la colaboración se organiza directamente por tablero.

### 1.3. Alcance funcional comprometido de la primera base utilizable

El alcance aprobado de Hito 2a comprende:

- autenticación y sesión;
- gestión inicial de usuarios y administración;
- tableros, columnas y swimlanes;
- tareas mínimas con código, título, ubicación y posición;
- archivado/restauración;
- límites WIP flexible y estricto;
- búsqueda normal y del archivo;
- sincronización en tiempo real mediante WebSocket/STOMP, después del commit;
- interfaz web adaptable con alternativas táctiles para las operaciones que no sean adecuadas para arrastre en móvil.

A ello se suma el Hito 2b: miembros de un tablero, 12 permisos por miembro con perfiles de plantilla, pasar la propiedad y tiempo real entre usuarios distintos. **Los Hitos 2a y 2b están terminados**, así que esta primera base ya es utilizable en local; falta prepararla para producción (§3, fases transversales). La evolución funcional de tareas que no esté decidida no se incluye por anticipado.

## 2. Estado de partida

### 2.1. Arquitectura y tecnologías

El repositorio contiene un **monolito modular** con:

- backend Spring Boot 4.1.2, Java 25, Spring Security, Spring Data JPA e Hibernate;
- frontend Angular 22 y TypeScript 6;
- PostgreSQL 16 como fuente de verdad;
- Flyway para migraciones;
- Docker Compose para PostgreSQL local;
- sesiones HTTP y CSRF con Spring Security;
- SonarQube for IDE y SonarQube Community local como herramientas de calidad.

La referencia técnica aprobada excluye, salvo decisión expresa posterior, microservicios, Redis, Kafka, Kubernetes, CQRS, event sourcing y complejidad de infraestructura equivalente.

### 2.2. Situación real por estado (30/12/2026)

«Validado» significa, desde la [`ADR-003`](ADR-003-testcontainers-y-ci.md), CI de GitHub Actions en verde sobre el commit publicado; las pruebas de servidor usan un PostgreSQL efímero (Testcontainers).

| Área | Estado | Evidencia |
|---|---|---|
| Entorno, backend base, PostgreSQL, Flyway y CI | PUBLICADO y VALIDADO | CI en verde en cada PR y en `master` desde el PR #2 |
| Autenticación, sesiones, CSRF y administración de usuarios | PUBLICADO y VALIDADO | Pruebas de servidor y de pantalla en la CI; rol inmutable ([`ADR-004`](ADR-004-roles-de-plataforma.md)) |
| Hito 2a: tableros, columnas, swimlanes, tareas, WIP, archivado y restauración, búsqueda, tiempo real, pantalla del tablero y arrastre | PUBLICADO y VALIDADO; aprobado por el PO el 26/11/2026 | [`INFORME-CIERRE-INCREMENTO-4.md`](INFORME-CIERRE-INCREMENTO-4.md); PR #1 a #10 |
| Hito 2b: miembros, permisos, pasar la propiedad y pantalla según permisos | PUBLICADO y VALIDADO; aprobado por el PO el 30/11/2026 | [`INFORME-CIERRE-HITO-2B.md`](INFORME-CIERRE-HITO-2B.md); PR #11 a #15 |
| Crear columnas y swimlanes en el sitio | PUBLICADO y VALIDADO el 30/11/2026 | PR #16 |
| «Mi cuenta»: contraseña, nombre visible, opción de flechas y menú de usuario | PUBLICADO y VALIDADO el 30/12/2026 | [`mi-cuenta-especificacion.md`](mi-cuenta-especificacion.md); PR #17 |
| Pasos manuales aplazados por el PO | PENDIENTE, sin prioridad | Tableta y móvil reales; persistencia tras reinicio con la base de desarrollo (`PROJECT_STATUS.md`, punto 2) |

Últimas cifras: servidor 253/253 pruebas, pantalla 147/147, `ng build` sin avisos. SonarQube al día: ninguna incidencia nueva pendiente; el *quality gate* sigue en rojo por las de estilo aceptadas y por la cobertura 0 % (`QUAL-003`).

### 2.3. Estado operativo inmediato

No hay ninguna unidad en curso. **Orden decidido por el PO (30/12/2026):** 1) primer rediseño visual: tablero, ficha de la tarea, pantalla de acceso, lista de tableros y una **página de presentación nueva** (pública, antes del acceso); 2) Hito 3, sobre el aspecto nuevo; 3) puesta en producción y bloque de correo, juntos al final, porque el correo necesita la dirección real y los secretos del servidor de producción. Para que el rediseño deje sitio a lo que vendrá, el alcance aproximado del Hito 3 está en [`hito-3-alcance-aproximado.md`](hito-3-alcance-aproximado.md) (borrador, no aprobado). Sustituye a la decisión del 30/11/2026 de dejar el rediseño para el final.

## 3. Hoja de ruta por hitos

La secuencia siguiente combina los hitos reconocidos en la documentación histórica con el agrupamiento funcional aprobado. Los nombres antiguos del README (`Hito 1b`, `Hito 2`, `Hito 3`, etc.) se conservan como trazabilidad, pero no se interpretan como una nueva planificación temporal.

### Hito 0 — Base técnica y entorno

- **Objetivo:** disponer de repositorio, entorno de desarrollo, backend, base de datos, migraciones y esqueleto Angular funcionando.
- **Alcance:** Hito 0a entorno; 0b Spring Boot + PostgreSQL + Flyway; 0c repositorio; 0d publicación inicial; 0e esqueleto Angular y conexión end-to-end. Después se añadieron las pruebas con Testcontainers y la CI ([`ADR-003`](ADR-003-testcontainers-y-ci.md)).
- **Estado actual:** **TERMINADO y PUBLICADO.**

### Hito 1 — Autenticación, usuarios y gestión inicial de tableros

- **Objetivo:** establecer la identidad, sesiones, seguridad inicial, usuarios administrativos y la entrada al dominio de tableros.
- **Alcance aprobado/conocido:** autenticación login/logout/sesión/CSRF; roles globales USER/ADMIN; gestión inicial de usuarios; creación y gestión inicial de tableros conforme a la especificación cuando sus operaciones se integran con el dominio. El propietario USER es miembro operativo inicial; ADMIN no lo es automáticamente.
- **Unidades identificadas:** Hito 1a autenticación backend; Hito 1b interfaz Angular de login/logout; Hito 1c decisiones de usuarios, roles y permisos por tablero para el hito correspondiente.
- **Dependencias:** Hito 0; Spring Security y persistencia de usuarios.
- **Estado actual:** **TERMINADO y PUBLICADO**, con pruebas en la CI: login/logout, sesión, CSRF, pantalla de acceso y administración de usuarios. El cambio de rol de una cuenta existente se quitó el 27/11/2026 ([`ADR-004`](ADR-004-roles-de-plataforma.md)).
- **Aprobado:** roles globales, separación de roles globales y permisos por tablero, sesión HTTP, CSRF, token de invitación de contraseña inicial. Recuperación por correo tiene diseño aprobado, pero el envío real queda fuera del MVP.
- **Criterios de finalización conocidos:** autenticación y sesión segura; autorización backend; creación administrativa de usuarios y establecimiento de contraseña mediante token según el diseño; pruebas pertinentes ejecutadas; no considerar el código por sí solo como terminado.
- **Pendientes heredados:** endurecimiento de cookies para producción (`SEC-001`), invalidación inmediata de sesiones con varias instancias (`SEC-002`) y recuperación de contraseña, que va en el bloque de correo (`ARCH-004`, `ARCH-005`).

### Hito 2a — Fundamentos funcionales de tableros

- **Objetivo:** entregar la base funcional real del tablero sobre la que se apoya la colaboración.
- **Alcance aprobado:** tableros, columnas, swimlanes, tareas mínimas, posiciones, archivado/restauración, WIP, búsqueda, reglas de visibilidad, atomicidad, persistencia y sincronización en tiempo real; pantalla del tablero con arrastre en escritorio y alternativa táctil. Especificación [`v0.4`](hito-2a-especificacion-funcional-v0.4.md); diseño [`Rev18`](hito-2a-incremento-4-diseno-tecnico-rev-18.md), con el protocolo de locks sustituido por [`ADR-001`](ADR-001-coordinacion-por-tablero.md).
- **Unidades:** UC-01 y UC-02 (correcciones de la auditoría y Testcontainers), corte vertical de tareas, ajustes de columnas, restaurar y eliminar tareas, base de estilos, tiempo real, cierre del Incremento 4 y arrastre de tarjetas (PR #1 a #10).
- **Estado actual:** **TERMINADO y PUBLICADO.** Informe [`INFORME-CIERRE-INCREMENTO-4.md`](INFORME-CIERRE-INCREMENTO-4.md), aprobado por el PO el 26/11/2026.
- **Pendiente sin prioridad (aplazado por el PO):** prueba en tableta y móvil reales, y persistencia tras reinicio con la base de desarrollo.
- **Cambios posteriores a la especificación:** flechas de las tarjetas desactivadas por defecto, como opción de accesibilidad de «Mi cuenta» (`ARCH-006`, v0.4 §11; hecho en el PR #17); columnas y swimlanes creados en el hueco elegido, no siempre al final (v0.4 §4 y §5, 30/11/2026).

### Hito 2b — Colaboración completa y permisos granulares

- **Objetivo:** convertir el tablero en un espacio colaborativo con miembros y permisos efectivos por tablero.
- **Alcance aprobado:** especificación [`hito-2b-especificacion-funcional-v1.0.md`](hito-2b-especificacion-funcional-v1.0.md) y diseño [`hito-2b-diseno-tecnico.md`](hito-2b-diseno-tecnico.md): miembros, 12 permisos con perfiles de plantilla (Lector, Básico, Colaborador y «A medida»), comprobación en el servidor de todas las escrituras, pasar la propiedad, pantalla según permisos y tiempo real entre usuarios distintos. Sin Team/Workspace (`ARCH-003`).
- **Unidades:** 2b-0 diseño técnico, 2b-1 permisos en el servidor, 2b-2 miembros en el servidor, 2b-3 miembros en pantalla, 2b-4 cierre (PR #11 a #15).
- **Estado actual:** **TERMINADO y PUBLICADO.** Los 13 criterios de aceptación demostrados con pruebas automáticas y una prueba manual con dos personas reales. Informe [`INFORME-CIERRE-HITO-2B.md`](INFORME-CIERRE-HITO-2B.md), aprobado por el PO el 30/11/2026.
- **Queda fuera, en el bloque de correo (`ARCH-005`):** invitar a un tablero por correo a quien no tiene cuenta.

### Unidades sueltas posteriores

- **Crear columnas y swimlanes en el sitio** (30/11/2026, PR #16): PUBLICADO.
- **«Mi cuenta»** ([`ARCH-006`](TECHNICAL_BACKLOG.md), 30/12/2026, PR #17): PUBLICADO. Menú con el nombre en todas las pantallas con sesión; cambiar contraseña (cierra las demás sesiones) y nombre visible; opción de accesibilidad «Mostrar flechas para mover tareas», desactivada por defecto y guardada en el servidor. Especificación [`mi-cuenta-especificacion.md`](mi-cuenta-especificacion.md).

### Bloques decididos por el PO, pendientes de especificación

- **Correo electrónico** ([`ARCH-005`](TECHNICAL_BACKLOG.md)): servicio de envío, registro libre con confirmación, invitar a un tablero por correo, recuperación de contraseña (`ARCH-004`) y cambiar el propio correo. No se implementa nada hasta que se apruebe.
- **Primer rediseño visual (siguiente, decisión del PO del 30/12/2026):** tablero (cabecera, columnas, tarjetas y ficha de la tarea), pantalla de acceso, lista de tableros y una página de presentación nueva. Las demás pantallas heredan los colores y las letras. Se hace sobre `frontend/src/styles/_tokens.scss` y `_components.scss`. Encargos apuntados: el «⊕» de insertar columnas y swimlanes y su línea, más translúcidos; el color de la tarea como barrita lateral en la tarjeta y barrita superior en la ficha (sin teñir el fondo); todos los textos en español; dejar sitio a lo del Hito 3. Necesita una especificación corta aprobada por el PO.

### Hito 3 — Evolución de las funcionalidades de tareas

- **Objetivo:** ampliar las tareas después de estabilizar el ciclo de vida mínimo de Hito 2a.
- **Alcance aproximado elegido por el PO (30/12/2026, borrador):** descripción, color de la tarea, fecha límite, comentarios, asignar miembros, prioridad y filtros avanzados; quedan fuera etiquetas, seguir una tarea, historial, subtareas y temporizador. Ver [`hito-3-alcance-aproximado.md`](hito-3-alcance-aproximado.md). Va después del primer rediseño.
- **Alcance conocido:** la especificación pospone a Hito 3 el historial funcional de tareas, filtros avanzados y personalización avanzada del color; el README histórico también enumera búsqueda/filtros e informes/exportación CSV como trabajo posterior. Solo se consideran comprometidos los elementos que la documentación aprobada atribuye expresamente a este hito.
- **Incrementos/unidades:** no hay descomposición aprobada en las fuentes revisadas. **POR DEFINIR.**
- **Dependencias:** Hitos 2a y 2b, ya terminados; decisiones funcionales específicas de cada ampliación. Las funciones nuevas que cambien un tablero tendrán que decir qué permiso de los 12 piden, o si hace falta uno nuevo.
- **Estado actual:** POR DEFINIR; no se atribuyen características adicionales.
- **Aprobado:** únicamente las posposiciones y atribuciones explícitas citadas. No están aprobados aquí comentarios, etiquetas, prioridades, asignación, subtareas, fechas límite, informes, temporizador u otras capacidades excluidas de Hito 2a.
- **Criterios de finalización conocidos:** no definidos para el conjunto del hito. Cada ampliación deberá tener especificación, diseño, pruebas y aceptación propios antes de declararse comprometida.
- **Decisiones pendientes:** alcance exacto, orden, contratos, UX, compatibilidad con permisos y criterios verificables.

### Fases transversales todavía no constituidas como hitos aprobados

Despliegue, operación, recuperación, observabilidad y publicación estable aparecen como necesidades del producto, pero no se ha encontrado un hito independiente aprobado que fije su alcance, arquitectura, objetivos de disponibilidad, copias de seguridad, monitorización, estrategia de hosting o procedimiento de rollback. Se mantienen como trabajo transversal **PENDIENTE / POR DEFINIR**, no como Hito 4 inventado.

## 4. Frontend y experiencia de usuario

El frontend se integra dentro de los hitos, no como una especificación paralela.

### Ya aprobado y aplicable a Hito 2a

- Cabecera de tablero compacta y minimalista.
- Columnas de anchura uniforme; desplazamiento horizontal cuando no quepan.
- Swimlanes opcionales y zona «Sin asignar» solo cuando corresponda.
- Tarjetas compactas con código, título e indicador lateral de color.
- Mensajes de validación próximos al campo y confirmaciones explícitas para operaciones destructivas.
- Avisos discretos para WIP y conectividad.
- Estados de carga y error comprensibles.
- Arrastre y soltado en escritorio y alternativas táctiles para mover/reordenar en móvil.
- Paridad funcional prevista en escritorio, tablet y móvil.
- Accesibilidad básica: teclado, foco visible, etiquetas, contraste razonable, controles de tamaño adecuado y soporte básico para lectores de pantalla; no se exige certificación formal.

### Integración por hito

- **Hito 1:** login/logout, sesión, errores de autenticación y administración de usuarios. TERMINADO.
- **Hito 2a:** tablero, columnas, swimlanes, tarjetas, ficha de la tarea, arrastre, WIP, archivo, búsqueda, errores, carga, responsive y reconexión. TERMINADO.
- **Hito 2b:** lista de tableros con su tipo de acceso, diálogo de miembros con perfiles, pasar la propiedad y botones según permisos, que se ajustan solos al cambiar los permisos. TERMINADO.
- **Después:** crear columnas y swimlanes en el sitio y «Mi cuenta» (TERMINADOS); rediseño visual (pendiente); Hito 3, solo después de aprobar cada funcionalidad.

### Tiempo real y conflictos

PostgreSQL sigue siendo la fuente de verdad. Los eventos se publican solo `AFTER_COMMIT`; el cliente reconecta y descarga el estado completo del tablero, sin replay histórico. En un conflicto prevalece el primer cambio confirmado, la segunda operación recibe el aviso y la interfaz se actualiza con el estado vigente (al guardar una tarea, dentro de la propia ficha). Implementado con STOMP sobre WebSocket; al retirar a un miembro, su conexión a ese tablero se cierra con el código 4403.

No se fijan aquí pantallas, componentes, wireframes ni flujos no aprobados. Las decisiones de interacción que excedan lo anterior requieren diseño funcional.

## 5. Arquitectura y calidad técnica

### Principios transversales

- Monolito modular; no microservicios ni infraestructura adicional sin necesidad demostrable.
- Backend Spring Boot y frontend Angular; API con DTOs, sin exponer entidades JPA.
- PostgreSQL como fuente de verdad; Flyway como mecanismo de esquema.
- Validaciones críticas en backend y restricciones relevantes también en base de datos.
- Seguridad y autorización en backend, no solo en Angular; no JWT ni tokens en `localStorage` sin decisión expresa.
- Sesiones HTTP, `JSESSIONID` y CSRF con el patrón SPA existente.

### Transacciones, concurrencia y locks

La referencia normativa es la [`ADR-001`](ADR-001-coordinacion-por-tablero.md), que sustituye el protocolo de locks de Rev18:

- toda escritura sobre un tablero adquiere primero `board_coordination FOR UPDATE` de ese tablero, por una sola puerta (`BoardChildAccessService.lockForWrite`) que además comprueba sesión, ADMIN, pertenencia, permisos y archivado;
- después no se toman locks de fila, y las lecturas no toman ninguno;
- `@Version` con `expectedVersion`, índices únicos y triggers siguen como barreras finales; `lock_timeout` de 5 s;
- la posición de una tarea no cuenta para su versión (D2); la de columnas y swimlanes sí.

### WebSocket/STOMP

STOMP sobre WebSocket con handshake y suscripción autorizados, un destino por tablero, eventos después del commit, reconexión con descarga completa del estado y cierre con 4403 al dejar de ser miembro. Implementado y probado en los Hitos 2a y 2b.

### Pruebas y calidad

- unitarias para reglas de servicio y autorización;
- integración por HTTP con PostgreSQL real y efímero (Testcontainers, [`ADR-003`](ADR-003-testcontainers-y-ci.md)) para restricciones, transacciones, permisos y contratos;
- concurrencia con transacciones independientes, barreras, timeouts finitos y observación de locks efectivos;
- pruebas de pantalla (Vitest) y pruebas manuales en la app real contra un PostgreSQL desechable, también en móvil emulado;
- CI de GitHub Actions en cada PR y en cada push a `master`;
- comprobar que las pruebas nuevas fallan rompiendo el código a propósito;
- SonarQube local al cerrar cada unidad; las incidencias nuevas se revisan con el PO antes de corregir nada.

La cobertura JaCoCo para SonarQube está en backlog (`QUAL-003`); no se debe perseguir artificialmente un porcentaje sin valor técnico.

### Observabilidad y despliegue

La necesidad de un despliegue mantenible y recuperable forma parte del cierre del producto, pero los documentos revisados no fijan todavía proveedor, hosting, reverse proxy, copias de seguridad, objetivos de disponibilidad, métricas, alertas, retención de logs ni procedimiento de recuperación. Estos aspectos son **POR DEFINIR** y no se convierten en requisitos inventados.

## 6. Validación y consolidación

Cada unidad debe recorrer este ciclo, sin confundir estados:

1. **Análisis y alcance:** confirmar objetivo, dependencias, decisiones aprobadas y criterios de aceptación.
2. **Implementación:** modificar solo el alcance autorizado y documentar desviaciones objetivas.
3. **Revisión estática:** revisar código, contratos, seguridad, SonarQube for IDE y conformidad con el diseño; distinguir bug, vulnerabilidad y code smell.
4. **Pruebas pertinentes:** unitarias, integración, frontend, regresión y concurrencia según la unidad. Las pruebas escritas no equivalen a pruebas ejecutadas.
5. **Evidencia:** registrar comando, fecha, entorno, resultado, logs/informe y estado exacto de código. Una prueba sobre otro commit no valida el HEAD actual.
6. **Aprobación:** revisar resultados, limitaciones y criterios; marcar VALIDADO solo cuando la evidencia corresponda.
7. **Consolidación:** commit/push solo con autorización expresa. Registrar hashes locales y remotos por separado; no afirmar PUBLICADO sin comprobar el remoto.

### Aislamiento y protección

- Las pruebas que dependan de PostgreSQL deben usar PostgreSQL real y una base/instancia temporal o aislada.
- No usar bases persistentes de desarrollo o datos del equipo para pruebas destructivas.
- Mantener `TestDatabaseGuard` y las protecciones existentes.
- No ejecutar una validación que requiera modificar código, configuración permanente o migraciones para sortear un problema sin aprobación.
- Limpiar exclusivamente los recursos temporales creados para la ejecución; no usar limpiezas globales como `docker prune`.
- Preservar siempre los cambios locales preexistentes y los ficheros explícitamente excluidos.

## 7. Backlog y decisiones pendientes

### Previsto y aprobado

- ARCH-001 y ARCH-002: roles de plataforma separados de los permisos por tablero; implementado en el Hito 2b.
- ARCH-003: sin Team/Workspace en el MVP.
- ARCH-004 y ARCH-005: recuperación de contraseña y todo lo que necesita correo, en un bloque propio, pendiente de especificación.
- ARCH-006: «Mi cuenta», publicada (PR #17); cambiar el propio correo queda en el bloque de correo.
- ADR-001 a ADR-004 vigentes: coordinación por tablero, modelo de trabajo, Testcontainers y CI, roles de plataforma.

### Trabajo pendiente o decisiones abiertas

| Elemento | Estado | Fuente/relación |
|---|---|---|
| Bloque de correo (registro, invitación por correo, recuperación y cambio de correo) | Decidido; especificación PENDIENTE | `ARCH-005`, `ARCH-004` |
| Primer rediseño visual (tablero, ficha, acceso, lista de tableros y página de presentación) | SIGUIENTE; especificación PENDIENTE | Decisión del PO del 30/12/2026 |
| Prueba en tableta y móvil reales; persistencia tras reinicio | Aplazado por el PO, sin prioridad | `PROJECT_STATUS.md`, punto 2 |
| Alcance e incrementos de Hito 3 | Alcance aproximado elegido (borrador); incrementos POR DEFINIR | [`hito-3-alcance-aproximado.md`](hito-3-alcance-aproximado.md) |
| Cookies seguras, HTTPS, SameSite, proxy y CSRF de producción | PENDIENTE / POR DEFINIR según decisión de despliegue | `SEC-001`, `QUAL-002` |
| Invalidación inmediata multiinstancia / Spring Session | PENDIENTE | `SEC-002` |
| JaCoCo y cobertura en SonarQube | PENDIENTE | `QUAL-003` |
| Configuración local flexible de puertos | PENDIENTE, prioridad baja | `DEV-001` |
| Observabilidad, backups, recuperación, hosting y publicación | POR DEFINIR | No hay decisión aprobada localizada |

### Mejoras aplazadas y fuera de alcance

Hito 2a excluye expresamente descripción extensa, prioridades configurables, etiquetas, asignación, comentarios, historial funcional, subtareas, fechas límite, filtros avanzados, colores avanzados, informes/estadísticas, temporizador y eliminación definitiva de tableros. La especificación también excluye introducir anticipadamente estas capacidades.

No se comprometen como características de Hito 3 por el mero hecho de aparecer en listas históricas del README. Deben aprobarse alcance y diseño antes de incorporarlas al roadmap operativo.

## 8. Criterios de finalización del producto

Estos criterios describen la primera versión estable y utilizable. Cuando la documentación no fija un umbral, se marca **POR DEFINIR** en lugar de inventarlo.

### Funcionalidad

- **APROBADO como objetivo:** autenticación, usuarios, tableros, columnas, swimlanes, tareas mínimas, WIP, archivado/restauración, búsqueda y colaboración prevista por el alcance aprobado.
- **Verificación:** todos los criterios de aceptación de Hito 2a y los criterios específicos aprobados para Hito 2b deben estar demostrados. **Cumplido** (informes de cierre del 26/11/2026 y del 30/11/2026), salvo los pasos manuales aplazados por el PO.
- **Umbrales adicionales de uso, volumen o rendimiento:** POR DEFINIR.

### Seguridad y autorización

- **APROBADO:** autorización en backend, separación USER/ADMIN, ADMIN de solo lectura sobre tableros, tablero archivado de solo lectura, CSRF y pertenencia/permisos por tablero.
- **PENDIENTE:** configuración de cookies, HTTPS, SameSite, reverse proxy y eventual multiinstancia según despliegue.
- **Criterios de seguridad de producción adicionales:** POR DEFINIR.

### Integridad de datos y transacciones

- **APROBADO:** PostgreSQL como fuente de verdad, Flyway, constraints/índices necesarios, versionado, atomicidad y rollback de operaciones multi-entidad.
- **Verificación:** migraciones reproducibles desde base vacía y estado actual; ninguna operación deja estados parciales confirmados.

### Concurrencia

- **APROBADO:** coordinación por tablero ([`ADR-001`](ADR-001-coordinacion-por-tablero.md)), WIP protegido, conflictos traducidos y eventos solo tras commit.
- **Cumplido:** pruebas de concurrencia con PostgreSQL real para tareas, WIP, posiciones, archivado/restauración, conflictos y miembros, en la CI.
- **Ausencia de deadlocks bajo una carga concreta:** el conjunto de escenarios y umbral de repetición quedan POR DEFINIR más allá de las pruebas obligatorias documentadas.

### Experiencia de usuario y móvil

- **APROBADO:** mensajes claros, confirmaciones destructivas, estados de carga/error, reconexión, paridad escritorio/tablet/móvil, alternativa táctil y accesibilidad básica.
- **Cumplido:** pantalla del tablero, arrastre en escritorio y táctil, conflictos en la interfaz y prueba en móvil emulado.
- **PENDIENTE (aplazado por el PO):** prueba en tableta y móvil reales.
- **Métricas cuantitativas de usabilidad/accesibilidad:** POR DEFINIR; no se exige certificación formal según la especificación actual.

### Pruebas y calidad

- **APROBADO como proceso:** unitarias, integración PostgreSQL real, concurrencia, frontend, regresión, revisión estática y SonarQube.
- **Cumplido:** pruebas ejecutadas y registradas en la CI sobre cada commit publicado; SonarQube al día.
- **PENDIENTE:** decidir JaCoCo y el *quality gate* según `QUAL-003`.
- **Cobertura mínima numérica:** POR DEFINIR; no se adopta automáticamente el 80 % del Quality Gate como requisito funcional.

### Despliegue, recuperación y mantenimiento

- **APROBADO:** despliegue debe ser mantenible y conservar datos confirmados; las migraciones deben ser reproducibles.
- **PENDIENTE/POR DEFINIR:** entorno productivo, hosting, HTTPS, reverse proxy, secretos, backups, restauración probada, observabilidad, alertas, rollback, RPO/RTO, disponibilidad y procedimiento de soporte.

El producto no debe marcarse **PUBLICADO** hasta que estos criterios pendientes tengan decisión y evidencia o se haya aprobado explícitamente que no aplican.

## 9. Documentos de referencia

### Autoridad funcional y técnica

- [README](../README.md) — entrada al proyecto, entorno, hitos históricos y navegación.
- [Estado del proyecto](PROJECT_STATUS.md) — registro operativo principal y estado real de la unidad actual.
- [Especificación funcional Hito 2a v0.4](hito-2a-especificacion-funcional-v0.4.md) — autoridad funcional aprobada, con los cambios posteriores anotados en ella.
- [Especificación funcional Hito 2b v1.0](hito-2b-especificacion-funcional-v1.0.md) y [diseño técnico del Hito 2b](hito-2b-diseno-tecnico.md) — colaboración y permisos.
- [ADR-001](ADR-001-coordinacion-por-tablero.md), [ADR-002](ADR-002-modelo-de-trabajo.md), [ADR-003](ADR-003-testcontainers-y-ci.md) y [ADR-004](ADR-004-roles-de-plataforma.md) — decisiones de arquitectura y de trabajo vigentes.
- [Diseño técnico Hito 2a Incremento 1 Rev3.4](hito-2a-incremento-1-diseno-tecnico-rev-3.4.md) — referencia técnica aprobada de arquitectura, persistencia, transacciones y sincronización.
- [Diseño técnico Hito 2a Incremento 4 Rev18](hito-2a-incremento-4-diseno-tecnico-rev-18.md) — referencia técnica del ciclo de vida de tareas; su protocolo de locks lo sustituye la ADR-001.
- [Diseño técnico Incremento 4 Bloque 1](hito-2a-incremento-4-bloque-1-diseno-tecnico.md) — diseño de lecturas REST; su regla de locks en lecturas la sustituye la ADR-001.

### Planificación, continuidad y calidad

- [Backlog técnico](TECHNICAL_BACKLOG.md) — decisiones aprobadas aplazadas, deuda técnica y mejoras pendientes.
- [Informe de cierre del Incremento 4 (Hito 2a)](INFORME-CIERRE-INCREMENTO-4.md) e [informe de cierre del Hito 2b](INFORME-CIERRE-HITO-2B.md).
- [Continuidad del proyecto](../.clinerules/project-continuity.md) — reglas para recuperar contexto y registrar estados.
- [Validación de regresión de noviembre de 2026](regression-validation-november-2026.md) — evidencia histórica asociada al estado de código indicado en el informe.
- [README del frontend](../frontend/README.md) — instrucciones y contexto específico del frontend.
- [README de SonarQube](../sonarqube/README.md) — análisis de calidad local.

### Nota de autoridad

Cuando exista una discrepancia, prevalecen la especificación funcional aprobada para comportamiento (con los cambios anotados en ella), las ADR vigentes y Rev18 en lo que estas no cambian para el diseño técnico, y el estado real/evidenciado en `PROJECT_STATUS.md` para implementación y validación. Las revisiones antiguas sustituidas, propuestas y documentos de apoyo no pueden convertir una capacidad en aprobada, validada, consolidada o publicada.

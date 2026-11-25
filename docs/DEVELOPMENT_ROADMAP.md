# Hoja de ruta de desarrollo — Kanban

> Documento maestro de planificación. Describe el recorrido desde el estado documental y técnico actual hasta una primera versión estable y utilizable, sin sustituir las especificaciones funcionales, los diseños técnicos ni el registro operativo del proyecto.

**Última actualización documental:** 24/11/2026  
**Estado del roadmap:** APROBADO como mapa documental de trabajo; no constituye por sí mismo aprobación de nuevas funcionalidades, fechas, estimaciones ni cambios de diseño.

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

- **USER:** usuario operativo. En Hito 2a, el propietario USER es el operador del tablero.
- **ADMIN:** administrador global de mantenimiento y supervisión. Puede consultar tableros en modo de solo lectura, pero no obtiene permisos operativos por su rol global.
- **Escenario inicial:** un equipo pequeño trabaja sobre tableros compartidos progresivamente, con PostgreSQL como fuente de verdad y actualización de las sesiones autorizadas cuando se estabilice el protocolo de eventos.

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

El alcance de permisos granulares, miembros y colaboración operativa entre distintos usuarios corresponde a Hito 2b. La evolución funcional de tareas que no esté decidida no se incluye por anticipado.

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

### 2.2. Situación real por estado

| Área | Implementación | Validación | Consolidación/publicación | Estado que debe usarse en el roadmap |
|---|---|---|---|---|
| Entorno, backend base, PostgreSQL y Flyway | Existe y se ha usado | Hay evidencias históricas, no sustituyen la validación del HEAD actual | Hitos iniciales constan en README; el estado exacto debe seguir `PROJECT_STATUS.md` | IMPLEMENTADO; validación actual del HEAD: PENDIENTE donde el registro lo indique |
| Autenticación backend, sesiones y CSRF | Implementado | La regresión del 21/11/2026 registró 104/104 backend y escenarios CSRF superados en el estado probado; no se ejecutaron pruebas en esta tarea | La publicación debe comprobarse con el registro Git actualizado | VALIDADO solo para el estado documentado en el informe; HEAD actual: PENDIENTE de revalidación |
| Interfaz Angular de autenticación | Implementada | 27/27 pruebas frontend en el informe de regresión | No se afirma publicación adicional aquí | VALIDADO para el estado documentado; frontend Kanban posterior: PENDIENTE |
| Modelo de tableros, columnas, swimlanes, coordinación y tareas | Implementado en la base del dominio y migraciones V5–V9 | Persistencia, integración y concurrencia tienen evidencias históricas; las modificaciones posteriores requieren nueva validación | `PROJECT_STATUS.md` es la referencia operativa del HEAD | IMPLEMENTADO; consolidación/publicación y validación actual según registro |
| Operaciones base de tableros, columnas y swimlanes | Implementadas parcialmente | Hay pruebas previas, pero la conformidad completa con Rev18 sigue pendiente | No se declara consolidación nueva | IMPLEMENTADO / PENDIENTE de validación completa |
| Corrección de coordinación `SHARE`/`UPDATE` y WIP | Implementada en código según el estado operativo | No se han ejecutado pruebas posteriores | Pendiente | IMPLEMENTADO, VALIDACIÓN PENDIENTE |
| Lecturas REST de tareas del Bloque 1 | Implementación indicada como terminada en `PROJECT_STATUS.md` | No validada en el HEAD actual; pruebas específicas y de integración pendientes | Pendiente | IMPLEMENTADO; VALIDACIÓN PENDIENTE |
| Mutaciones completas de tareas | No completadas | No aplicable | Pendiente | PENDIENTE |
| Eventos AFTER_COMMIT y WebSocket/STOMP | No completados | No aplicable | Pendiente | PENDIENTE |
| Frontend de tableros/tareas | No completado | No aplicable | Pendiente | PENDIENTE |
| Permisos granulares y colaboración completa | No implementados; diseño previsto | No aplicable | Pendiente | APROBADO como dirección de Hito 2b; IMPLEMENTACIÓN PENDIENTE |

La última validación de regresión documentada fue satisfactoria para las baterías ejecutadas sobre el estado indicado en `regression-validation-november-2026.md`, pero `PROJECT_STATUS.md` advierte que no se ejecutaron pruebas después de commits posteriores hasta el HEAD actual. Por tanto, no se traslada automáticamente ese resultado a todo el código actual.

### 2.3. Estado operativo inmediato

El objetivo actual es **Hito 2a — Incremento 4 — Bloque 1**, con el incremento todavía **EN DESARROLLO — NO TERMINADO**. El Bloque 1 tiene diseño aprobado, implementación de las cuatro lecturas REST indicada como terminada y análisis estático cerrado, pero permanece **PENDIENTE de pruebas y validación**. También están pendientes la consolidación y publicación.

El siguiente paso registrado es revisar y validar el Bloque 1 con infraestructura de pruebas autorizada; no iniciar el Bloque 2 antes de ello.

## 3. Hoja de ruta por hitos

La secuencia siguiente combina los hitos reconocidos en la documentación histórica con el agrupamiento funcional aprobado. Los nombres antiguos del README (`Hito 1b`, `Hito 2`, `Hito 3`, etc.) se conservan como trazabilidad, pero no se interpretan como una nueva planificación temporal.

### Hito 0 — Base técnica y entorno

- **Objetivo:** disponer de repositorio, entorno de desarrollo, backend, base de datos, migraciones y esqueleto Angular funcionando.
- **Alcance conocido:** Hito 0a entorno; 0b Spring Boot + PostgreSQL + Flyway; 0c repositorio; 0d publicación inicial; 0e esqueleto Angular y conexión end-to-end.
- **Incrementos/unidades:** 0a–0e, según README.
- **Dependencias:** ninguna funcional; constituye la base de los hitos posteriores.
- **Estado actual:** el README los marca completados. La trazabilidad detallada del estado vigente se mantiene en `PROJECT_STATUS.md`.
- **Aprobado:** stack, monolito modular y herramientas base.
- **Finalización conocida:** entorno reproducible, backend y frontend arrancables, conexión con PostgreSQL y migraciones operativas; los detalles de publicación deben comprobarse con evidencias Git.
- **Pendientes:** no se define aquí ningún nuevo requisito; cualquier discrepancia entre README y estado Git se registra, no se resuelve por inferencia.

### Hito 1 — Autenticación, usuarios y gestión inicial de tableros

- **Objetivo:** establecer la identidad, sesiones, seguridad inicial, usuarios administrativos y la entrada al dominio de tableros.
- **Alcance aprobado/conocido:** autenticación login/logout/sesión/CSRF; roles globales USER/ADMIN; gestión inicial de usuarios; creación y gestión inicial de tableros conforme a la especificación cuando sus operaciones se integran con el dominio. El propietario USER es miembro operativo inicial; ADMIN no lo es automáticamente.
- **Unidades identificadas:** Hito 1a autenticación backend; Hito 1b interfaz Angular de login/logout; Hito 1c decisiones de usuarios, roles y permisos por tablero para el hito correspondiente.
- **Dependencias:** Hito 0; Spring Security y persistencia de usuarios.
- **Estado actual:** Hito 1a figura completado en README y existe implementación; la interfaz de login/logout también tiene implementación y pruebas registradas. La gestión completa de usuarios y su estado de consolidación deben seguir el registro operativo y evidencias exactas.
- **Aprobado:** roles globales, separación de roles globales y permisos por tablero, sesión HTTP, CSRF, token de invitación de contraseña inicial. Recuperación por correo tiene diseño aprobado, pero el envío real queda fuera del MVP.
- **Criterios de finalización conocidos:** autenticación y sesión segura; autorización backend; creación administrativa de usuarios y establecimiento de contraseña mediante token según el diseño; pruebas pertinentes ejecutadas; no considerar el código por sí solo como terminado.
- **Decisiones pendientes:** endurecimiento de cookies para producción (`SEC-001`), posible Spring Session para invalidación inmediata en múltiples instancias (`SEC-002`), recuperación de contraseña cuando exista servicio de correo (`ARCH-004`) y validación exacta del estado publicado.

### Hito 2a — Fundamentos funcionales de tableros

- **Objetivo:** entregar la base funcional real del tablero sobre la que se apoyará la colaboración posterior.
- **Alcance aprobado:** tableros, columnas, swimlanes, tareas mínimas, posiciones, archivado/restauración, WIP, búsqueda, reglas de visibilidad, atomicidad, persistencia y sincronización en tiempo real. El propietario USER opera; ADMIN consulta en solo lectura; un tablero archivado es de solo lectura.
- **Incrementos/unidades identificados:**
  - **Incremento 1:** persistencia, modelo de dominio, migraciones, relaciones, restricciones, versionado y coordinación.
  - **Incrementos intermedios:** no se reconstruyen aquí unidades no identificadas explícitamente en las fuentes consultadas.
  - **Incremento 4:** ciclo de vida mínimo de tareas, WIP, archivado/restauración, concurrencia y sincronización.
  - **Incremento 4 — Bloque 1:** lecturas activas/archivadas, contratos REST, DTO, autorización, ordenación y correcciones transversales de locks.
  - Los bloques mutacionales posteriores del Incremento 4 están previstos por Rev18 y `PROJECT_STATUS.md`, pero no se declaran implementados ni se inventa su descomposición.
- **Dependencias:** Hito 1; modelo/migraciones existentes; especificación v0.4; Rev3.4; Rev18; validación progresiva de cada bloque antes de avanzar.
- **Estado actual:** EN CURSO. Fundamentos de dominio y parte de las operaciones base están implementados; Bloque 1 implementado pero no validado; mutaciones completas de tareas, eventos, WebSocket y frontend Kanban pendientes.
- **Aprobado:** la especificación v0.4; Rev18 como referencia técnica definitiva; diseño del Bloque 1. Las revisiones Rev1–Rev17 quedan sustituidas por Rev18 y no son autoridad.
- **Criterios de finalización conocidos:** demostrar los 14 criterios de aceptación de la especificación, incluyendo operaciones de tablero/columnas/swimlanes/tareas, unicidad, WIP, archivado/restauración, búsqueda, WebSocket, autorización ADMIN, atomicidad y persistencia tras reinicio; ejecutar backend, frontend, PostgreSQL real, concurrencia y pruebas manuales responsive; entregar informe de cierre.
- **Decisiones pendientes:** validación de locks y revalidaciones del HEAD; contrato/eventos y WebSocket todavía por implementar conforme a Rev18; criterios operativos de despliegue y recuperación no están cerrados.

### Hito 2b — Colaboración completa y permisos granulares

- **Objetivo:** convertir el tablero base en un espacio colaborativo con miembros y permisos efectivos por tablero.
- **Alcance conocido/aprobado:** gestión de miembros; perfiles iniciales `READER`, `BASIC`, `COLLABORATOR`, `CUSTOM`; grupos de permisos de tareas, configuración, colaboración y administración; permisos efectivos independientes de la plantilla; backend siempre autoritativo; reglas para que quien modifica permisos no se conceda privilegios indebidos ni modifique al propietario.
- **Incrementos/unidades:** el alcance está identificado, pero no existe en las fuentes revisadas una descomposición aprobada de incrementos o bloques. **POR DEFINIR.**
- **Dependencias:** Hito 2a estabilizado, especialmente modelo de tablero, autorización centralizada, contratos de eventos y frontend base.
- **Estado actual:** APROBADO como diseño/alcance futuro; IMPLEMENTACIÓN PENDIENTE.
- **Aprobado:** ARCH-002 y el catálogo de permisos previsto en la especificación v0.4. La colaboración se organiza por tablero; no se introduce Team/Workspace.
- **Criterios de finalización conocidos:** no existe una lista de aceptación específica posterior a la especificación. Como mínimo deberán demostrarse pertenencia, visibilidad, permisos efectivos, enforcement backend y comportamiento de WebSocket/suscripciones autorizado; el conjunto exacto queda **POR DEFINIR**.
- **Decisiones pendientes:** descomposición, contratos definitivos de invitación/miembros, UX funcional y criterios de aceptación detallados.

### Hito 3 — Evolución de las funcionalidades de tareas

- **Objetivo:** ampliar las tareas después de estabilizar el ciclo de vida mínimo de Hito 2a.
- **Alcance conocido:** la especificación pospone a Hito 3 el historial funcional de tareas, filtros avanzados y personalización avanzada del color; el README histórico también enumera búsqueda/filtros e informes/exportación CSV como trabajo posterior. Solo se consideran comprometidos los elementos que la documentación aprobada atribuye expresamente a este hito.
- **Incrementos/unidades:** no hay descomposición aprobada en las fuentes revisadas. **POR DEFINIR.**
- **Dependencias:** Hito 2a validado; permisos de Hito 2b cuando las funciones requieran autorización por miembro; decisiones funcionales específicas de cada ampliación.
- **Estado actual:** PENDIENTE; no se atribuyen características adicionales.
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

- **Hito 1:** login/logout, sesión, errores de autenticación y administración inicial.
- **Hito 2a:** tablero, columnas, swimlanes, tarjetas, detalle, operaciones, WIP, archivo, errores, carga, responsive y reconexión. El frontend Kanban aún está pendiente.
- **Hito 2b:** miembros, perfiles y permisos visibles de forma coherente con la autorización efectiva; el diseño funcional detallado aún no está aprobado.
- **Hito 3:** UX de las ampliaciones solo después de aprobar cada funcionalidad.

### Tiempo real y conflictos

PostgreSQL sigue siendo la fuente de verdad. Los eventos se publican solo `AFTER_COMMIT`; el cliente debe reconectar y descargar el estado completo del tablero, sin replay histórico. En un conflicto, prevalece el primer cambio confirmado, la segunda operación recibe información de conflicto y la interfaz se actualiza con el estado vigente. La implementación del contrato STOMP/WebSocket y sus estados de interfaz continúa pendiente.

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

La referencia normativa es Rev18. El protocolo decide el modo de coordinación antes del primer lock y no promociona `FOR SHARE` a `FOR UPDATE`:

```text
board_coordination (SHARE o UPDATE según operación)
→ autorización y estado
→ Swimlane cuando corresponda
→ BoardColumn FOR UPDATE en UUID ascendente
→ Task en UUID ascendente
→ flush/revalidación
→ Board para timestamp
→ touch SQL con clock_timestamp() y RETURNING
→ commit
→ evento AFTER_COMMIT
```

Las operaciones WIP ordinarias usan coordinación `FOR SHARE` y bloquean la columna mediante `SELECT ... FOR UPDATE`; las operaciones de topología de columnas y la restauración individual de tareas usan coordinación exclusiva según Rev18. La separación entre lock de coordinación y autorización implementada para `configureWip` conserva autorización completa de escritura.

### WebSocket/STOMP

La especificación y Rev18 contemplan STOMP sobre WebSocket, handshake y suscripción autorizados, destinos por tablero, eventos después del commit, reconexión y descarga completa del estado. El contrato exacto y la implementación siguen pendientes en Hito 2a.

### Pruebas y calidad

- unitarias para reglas de servicio y autorización;
- integración con PostgreSQL real para restricciones, transacciones y contratos;
- concurrencia con transacciones independientes, barreras, timeouts finitos y observación de locks efectivos;
- frontend y pruebas manuales responsive;
- regresión posterior a cambios relevantes;
- SonarQube for IDE durante desarrollo y SonarQube local para revisión global/Quality Gate.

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

En esta tarea no se han ejecutado pruebas, builds ni herramientas de validación, por restricción expresa.

## 7. Backlog y decisiones pendientes

### Previsto y aprobado

- ARCH-001: separación entre roles globales y permisos por tablero.
- ARCH-002: modelo de perfiles y permisos por tablero, implementación aplazada a Hito 2b.
- ARCH-003: ausencia de Team/Workspace en el MVP.
- ARCH-004: recuperación de contraseña por correo, con envío real fuera del MVP.
- Hito 2a y su especificación funcional v0.4.
- Rev3.4 como referencia técnica de Hito 2a y Rev18 como referencia definitiva del Incremento 4.
- Bloque 1 como diseño aprobado de lecturas y coordinación.

### Trabajo pendiente o decisiones abiertas

| Elemento | Estado | Fuente/relación |
|---|---|---|
| Validar HEAD actual tras cambios posteriores | PENDIENTE | `PROJECT_STATUS.md` |
| Validar Bloque 1: endpoints, autorización, orden, N+1 y locks | PENDIENTE | Diseño del Bloque 1 |
| Completar mutaciones de tareas, WIP, posiciones, archivado/restauración, eliminación y conflictos | PENDIENTE | Rev18 / `PROJECT_STATUS.md` |
| Pruebas de concurrencia de tareas con PostgreSQL real | PENDIENTE | Rev18 |
| Eventos AFTER_COMMIT y WebSocket/STOMP | PENDIENTE | v0.4 / Rev18 |
| Frontend Kanban y pruebas responsive manuales | PENDIENTE | v0.4 / `PROJECT_STATUS.md` |
| Descomposición interna de Hito 2b | POR DEFINIR | No existe unidad aprobada en las fuentes revisadas |
| Alcance e incrementos de Hito 3 | POR DEFINIR | Solo existen posposiciones y referencias parciales |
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
- **Verificación:** todos los criterios de aceptación de Hito 2a y los criterios específicos aprobados para Hito 2b deben estar demostrados.
- **Umbrales adicionales de uso, volumen o rendimiento:** POR DEFINIR.

### Seguridad y autorización

- **APROBADO:** autorización en backend, separación USER/ADMIN, ADMIN de solo lectura sobre tableros, tablero archivado de solo lectura, CSRF y pertenencia/permisos por tablero.
- **PENDIENTE:** configuración de cookies, HTTPS, SameSite, reverse proxy y eventual multiinstancia según despliegue.
- **Criterios de seguridad de producción adicionales:** POR DEFINIR.

### Integridad de datos y transacciones

- **APROBADO:** PostgreSQL como fuente de verdad, Flyway, constraints/índices necesarios, versionado, atomicidad y rollback de operaciones multi-entidad.
- **Verificación:** migraciones reproducibles desde base vacía y estado actual; ninguna operación deja estados parciales confirmados.

### Concurrencia

- **APROBADO:** protocolo Rev18, orden global de locks, WIP protegido, conflictos traducidos y eventos solo tras commit.
- **PENDIENTE:** pruebas completas sobre el HEAD actual para tareas, locks, WIP, posiciones, archivado/restauración y conflictos.
- **Ausencia de deadlocks bajo una carga concreta:** el conjunto de escenarios y umbral de repetición quedan POR DEFINIR más allá de las pruebas obligatorias documentadas.

### Experiencia de usuario y móvil

- **APROBADO:** mensajes claros, confirmaciones destructivas, estados de carga/error, reconexión, paridad escritorio/tablet/móvil, alternativa táctil y accesibilidad básica.
- **PENDIENTE:** frontend Kanban, validación manual responsive y verificación de conflictos en interfaz.
- **Métricas cuantitativas de usabilidad/accesibilidad:** POR DEFINIR; no se exige certificación formal según la especificación actual.

### Pruebas y calidad

- **APROBADO como proceso:** unitarias, integración PostgreSQL real, concurrencia, frontend, regresión, revisión estática y SonarQube.
- **PENDIENTE:** ejecutar y registrar pruebas sobre el estado actual; resolver incidencias reales; decidir JaCoCo/Quality Gate según `QUAL-003`.
- **Cobertura mínima numérica:** POR DEFINIR; no se adopta automáticamente el 80 % del Quality Gate como requisito funcional.

### Despliegue, recuperación y mantenimiento

- **APROBADO:** despliegue debe ser mantenible y conservar datos confirmados; las migraciones deben ser reproducibles.
- **PENDIENTE/POR DEFINIR:** entorno productivo, hosting, HTTPS, reverse proxy, secretos, backups, restauración probada, observabilidad, alertas, rollback, RPO/RTO, disponibilidad y procedimiento de soporte.

El producto no debe marcarse **PUBLICADO** hasta que estos criterios pendientes tengan decisión y evidencia o se haya aprobado explícitamente que no aplican.

## 9. Documentos de referencia

### Autoridad funcional y técnica

- [README](../README.md) — entrada al proyecto, entorno, hitos históricos y navegación.
- [Estado del proyecto](PROJECT_STATUS.md) — registro operativo principal y estado real de la unidad actual.
- [Especificación funcional Hito 2a v0.4](hito-2a-especificacion-funcional-v0.4.md) — autoridad funcional aprobada.
- [Diseño técnico Hito 2a Incremento 1 Rev3.4](hito-2a-incremento-1-diseno-tecnico-rev-3.4.md) — referencia técnica aprobada de arquitectura, persistencia, transacciones y sincronización.
- [Diseño técnico Hito 2a Incremento 4 Rev18](hito-2a-incremento-4-diseno-tecnico-rev-18.md) — referencia técnica definitiva del ciclo de vida de tareas; sustituye revisiones Rev1–Rev17.
- [Diseño técnico Incremento 4 Bloque 1](hito-2a-incremento-4-bloque-1-diseno-tecnico.md) — diseño aprobado para lecturas REST y coordinación; no declara validada la implementación.

### Planificación, continuidad y calidad

- [Backlog técnico](TECHNICAL_BACKLOG.md) — decisiones aprobadas aplazadas, deuda técnica y mejoras pendientes.
- [Continuidad del proyecto](../.clinerules/project-continuity.md) — reglas para recuperar contexto y registrar estados.
- [Validación de regresión de noviembre de 2026](regression-validation-november-2026.md) — evidencia histórica asociada al estado de código indicado en el informe.
- [README del frontend](../frontend/README.md) — instrucciones y contexto específico del frontend.
- [README de SonarQube](../sonarqube/README.md) — análisis de calidad local.

### Nota de autoridad

Cuando exista una discrepancia, prevalecen la especificación funcional aprobada para comportamiento, Rev18 para el diseño técnico definitivo del Incremento 4 y el estado real/evidenciado en `PROJECT_STATUS.md` para implementación y validación. Las revisiones antiguas sustituidas, propuestas y documentos de apoyo no pueden convertir una capacidad en aprobada, validada, consolidada o publicada.

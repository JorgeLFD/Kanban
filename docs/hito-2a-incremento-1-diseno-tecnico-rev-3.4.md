# Diseño técnico — Hito 2a, Incremento 1
## Revisión 3.4 — Documento técnico consolidado

**Proyecto:** Kanban<br>
**Ruta del proyecto:** `C:\dev\kanban`<br>
**Especificación funcional de referencia:** Hito 2a, versión 0.4<br>
**Estado:** Aprobado como referencia técnica para implementación<br>
**Implementación:** Pendiente

---

## 1. Propósito y autoridad del documento

Este documento consolida las decisiones técnicas aprobadas para el Hito 2a, incluyendo las decisiones de las revisiones anteriores que siguen vigentes y las correcciones incorporadas hasta la Revisión 3.4.

Es la referencia técnica autoritativa para implementar el Hito 2a.

La especificación funcional v0.4 define el comportamiento esperado. Este documento define las restricciones arquitectónicas, persistencia, concurrencia, transacciones y sincronización necesarias para cumplirlo.

No se debe reabrir el diseño por mejoras hipotéticas, preferencias personales o alternativas que no resuelvan un problema real. Si durante la implementación se descubre una contradicción objetiva, incompatibilidad técnica o defecto que impida cumplir un requisito, se documentará con evidencias y se solicitará una decisión antes de cambiar el diseño aprobado.

Los nombres concretos de tablas, columnas, índices y clases que no estén fijados expresamente aquí podrán adaptarse a las convenciones existentes del repositorio, siempre que se mantenga la semántica y las garantías establecidas.

## 2. Entorno técnico de referencia

El proyecto utiliza:

- Java 25.
- Spring Boot 4.1.2.
- Spring Security.
- Spring Data JPA.
- Hibernate ORM 7.4.13.Final, administrado por Spring Boot.
- PostgreSQL 16.
- Flyway.
- Angular 22.
- TypeScript 6.
- Docker Compose para el entorno local.

Antes de implementar, comprobar las versiones y convenciones reales del repositorio. No actualizar dependencias ni alterar versiones como parte de este trabajo sin autorización.

La configuración de Hibernate debe validar el esquema existente y no generar automáticamente cambios de estructura. Las migraciones de base de datos se gestionan mediante Flyway.

## 3. Arquitectura general

Se mantiene una arquitectura de monolito modular.

No se introducirán microservicios, Redis, Kafka, Kubernetes, CQRS ni infraestructura adicional sin una necesidad demostrable.

Principios:

- PostgreSQL es la fuente de verdad.
- Las operaciones de negocio se ejecutan mediante servicios transaccionales.
- La API HTTP utiliza DTOs, no expone entidades JPA directamente.
- Las validaciones críticas se ejecutan en backend.
- Las restricciones de integridad importantes se garantizan también en base de datos.
- Las operaciones concurrentes deben preservar las invariantes funcionales.
- Los eventos en tiempo real se publican después del commit.
- Las entidades versionadas no se modificarán mediante actualizaciones masivas que eludan el control de versión de Hibernate.

La implementación debe respetar la modularidad y convenciones ya existentes en el proyecto.

## 4. Modelo de dominio y persistencia

El modelo del Hito 2a comprende, como mínimo, las siguientes entidades:

### 4.1. Board

Representa un tablero.

Debe almacenar:

- Identificador UUID.
- Nombre.
- Descripción opcional.
- Propietario.
- Fecha de creación.
- Fecha de última modificación (`updated_at`).
- Estado de archivado y fecha de archivado.
- Versión optimista (`version`).

El propietario debe ser un usuario existente.

`Board` dispone de `@Version`.

La versión de Board representa modificaciones directas de sus propios datos y de su ciclo de vida. No se incrementa por cada cambio realizado sobre una entidad hija.

### 4.2. BoardMember

Representa la pertenencia de un usuario a un tablero.

- Relaciona Board y AppUser.
- Utiliza una clave primaria compuesta por tablero y usuario, o una implementación equivalente que preserve esa unicidad.
- Incluye `joined_at`.
- La creación de un tablero registra al propietario como miembro en la misma transacción.

El ADMIN global no se inserta automáticamente como miembro operativo.

No se implementará todavía la gestión funcional de miembros ni de permisos granulares.

### 4.3. BoardCoordination

Entidad técnica destinada a coordinar operaciones concurrentes sobre un tablero.

- Identificador del tablero como clave primaria.
- Clave foránea hacia Board.
- Puede incluir una fecha técnica de creación.

Debe existir una fila por cada tablero.

Su finalidad es serializar correctamente las operaciones de ciclo de vida del tablero frente a las operaciones realizadas sobre sus elementos hijos.

No es una entidad funcional visible para el usuario.

La creación de Board, BoardCoordination y BoardMember del propietario debe realizarse en una única transacción.

### 4.4. BoardColumn

Representa una columna de un tablero.

Debe incluir:

- Identificador UUID.
- Referencia al tablero.
- Nombre.
- Posición horizontal.
- Configuración WIP opcional.
- Modo WIP flexible o estricto.
- Estado de archivado.
- Fecha de archivado.
- Versión optimista.

Dispone de `@Version`.

Las columnas pertenecen a un único tablero. Sus posiciones deben permitir reordenación sin ambigüedades.

### 4.5. Swimlane

Representa un carril horizontal de un tablero.

Debe incluir:

- Identificador UUID.
- Referencia al tablero.
- Nombre.
- Posición vertical.
- Versión optimista.

Dispone de `@Version`.

No se archiva. Su eliminación reasigna las tareas al estado sin swimlane, conservando su columna y posición relativa.

### 4.6. Task

Representa una tarea mínima del Hito 2a.

Debe incluir:

- Identificador UUID.
- Referencia al tablero.
- Referencia a la columna.
- Referencia opcional al swimlane.
- Código.
- Título.
- Posición.
- Fecha de creación y modificación, según convenciones del proyecto.
- Estado de archivado.
- Fecha de archivado.
- Origen del archivado cuando sea necesario distinguir archivado individual de archivado por columna.
- Versión optimista.

Dispone de `@Version`.

El modelo debe permitir distinguir, como mínimo, estos estados:

- Tarea activa.
- Tarea archivada individualmente.
- Tarea archivada como consecuencia del archivado de su columna.

Una representación mediante `archived_at` y `archive_origin` es la solución de referencia. Puede emplearse una representación equivalente si conserva todas las reglas de restauración y consulta.

La tarea archivada individualmente no debe confundirse con una tarea archivada por su columna. Al restaurar una columna, solo se recuperan las tareas que estaban activas antes del archivado de esa columna.

## 5. Restricciones e integridad de base de datos

Las invariantes importantes deben protegerse en PostgreSQL, además de validarse en la capa de aplicación.

### 5.1. Identificadores y relaciones

Se utilizarán UUID.

Las claves foráneas deben impedir relaciones entre entidades de tableros distintos.

Las tareas deben pertenecer a una columna del mismo tablero al que pertenecen.

La relación Task-Swimlane debe garantizar que, cuando exista swimlane, pertenezca al mismo tablero que la tarea.

Se utilizará una clave foránea compuesta o un mecanismo equivalente de integridad referencial para evitar referencias cruzadas entre tableros.

La eliminación de un swimlane debe permitir establecer `swimlane_id` a NULL sin eliminar las tareas. En PostgreSQL puede utilizarse la acción `ON DELETE SET NULL` limitada a la columna de la FK compuesta correspondiente al swimlane, si resulta compatible con el esquema elegido.

Las relaciones JPA pueden combinar campos escalares propietarios y asociaciones de lectura, siempre que no se dupliquen escrituras ni se permita que Hibernate genere actualizaciones contradictorias.

### 5.2. Unicidad del código

El código es único por tablero entre tareas activas, sin distinguir mayúsculas y minúsculas.

La restricción de referencia es un índice único parcial equivalente a:

```sql
CREATE UNIQUE INDEX ...
ON task (board_id, lower(btrim(code)))
WHERE archived_at IS NULL;
```

La expresión debe ser coherente con la normalización aplicada en backend.

Las tareas archivadas quedan excluidas de esta unicidad.

La base de datos constituye la última barrera ante duplicados concurrentes. La aplicación debe traducir la violación de la restricción al error funcional correspondiente.

No se debe resolver un conflicto de restauración cambiando automáticamente el código.

### 5.3. Posiciones

Las posiciones de columnas, swimlanes y tareas deben ser persistentes y deterministas.

Para tareas, la posición se organiza dentro del grupo correspondiente a columna y swimlane. El grupo de tareas sin swimlane debe tratarse correctamente como un grupo distinto.

Se recomienda un índice equivalente a:

```sql
CREATE INDEX ...
ON task (column_id, swimlane_id, position)
NULLS NOT DISTINCT
WHERE archived_at IS NULL;
```

El índice debe respetar la semántica de los grupos con `swimlane_id IS NULL`.

Las posiciones finales serán valores BIGINT consecutivos, normalizados después de las operaciones de reordenación.

Para evitar colisiones durante una reordenación, se utilizarán posiciones temporales negativas para el conjunto afectado, antes de asignar las posiciones finales.

No debe existir una restricción inmediata que prohíba las posiciones temporales negativas durante la transacción. El estado final confirmado debe contener posiciones válidas y normalizadas.

Las operaciones deben mantener el orden relativo de las tareas no afectadas.

### 5.4. Integridad del propietario

El propietario debe ser miembro del tablero.

Esta invarianta debe protegerse en base de datos, no depender únicamente del servicio de creación.

Si se implementa mediante un constraint trigger, debe ser diferido hasta el final de la transacción para permitir crear Board y BoardMember en la misma operación.

El trigger debe comprobar el estado final y contemplar tanto `OLD.board_id` como `NEW.board_id` cuando se actualice una relación que pueda cambiar de tablero.

El diseño no debe permitir que una transacción confirmada deje un tablero sin su propietario como miembro.

### 5.5. Tareas activas en columnas archivadas

No puede existir una tarea activa en una columna archivada.

La integridad debe contemplar cambios en ambos lados de la relación:

- Cambios de estado de Task.
- Cambios de estado de BoardColumn.

Si se utiliza un constraint trigger, debe ser diferido y validar el estado final de la transacción.

No basta con comprobar únicamente las actualizaciones de Task: archivar una columna también debe garantizar que sus tareas activas se archiven de forma coherente.

### 5.6. Eliminaciones y cascadas

La eliminación de una columna con tareas elimina definitivamente las tareas afectadas y sus datos dependientes.

La operación debe ser transaccional.

La eliminación de un swimlane no elimina tareas; las reasigna a NULL.

No se debe utilizar una cascada genérica que elimine accidentalmente tareas al borrar un swimlane.

Las futuras entidades dependientes de tareas deberán respetar la semántica de eliminación definitiva prevista.

## 6. Versionado optimista

Se utilizará `@Version` en:

- Board.
- BoardColumn.
- Swimlane.
- Task.

Las entidades versionadas deben actualizarse mediante Hibernate y sus mecanismos de versionado.

No se permiten bulk updates JPQL o SQL que modifiquen entidades versionadas sin mantener correctamente sus versiones y el contexto de persistencia.

En particular, el archivado de una columna y sus tareas debe cargar las tareas afectadas, bloquearlas conforme al protocolo de concurrencia, modificar las entidades gestionadas y ejecutar flush. No se debe sustituir por una actualización masiva que eluda el versionado individual.

`Board.updated_at` se excluye del incremento automático de versión de Board mediante:

```java
@OptimisticLock(excluded = true)
```

Esta exclusión no proporciona por sí sola atomicidad, sincronización ni protección frente a sobrescrituras. Las garantías se obtienen mediante el protocolo de bloqueos y actualización de timestamp descrito en la sección 9.

## 7. Protocolo de coordinación de operaciones

### 7.1. Problema que resuelve

Las operaciones sobre columnas, swimlanes y tareas deben coordinarse con el archivado y restauración del tablero.

No basta con bloquear la fila Board mediante un bloqueo compartido o pesimista de lectura. Se necesita una fila independiente que permita coordinar las operaciones hijas con el ciclo de vida del tablero sin introducir bloqueos incompatibles o escalados problemáticos.

La tabla `board_coordination` proporciona este punto de coordinación.

### 7.2. Operaciones sobre elementos hijos

Toda operación funcional sobre un elemento hijo debe:

1. Iniciar una transacción.
2. Adquirir `FOR SHARE` sobre la fila de `board_coordination` del tablero.
3. Comprobar la existencia, visibilidad, estado y autorización del tablero.
4. Adquirir los bloqueos específicos que requiera la operación.
5. Validar las invariantes funcionales.
6. Modificar las entidades.
7. Ejecutar flush de las modificaciones de entidades hijas.
8. Adquirir `FOR UPDATE` sobre la fila Board.
9. Actualizar `Board.updated_at` mediante el mecanismo SQL nativo de la sección 9.
10. Sincronizar el contexto de persistencia.
11. Confirmar la transacción.

El bloqueo `FOR SHARE` de coordinación se mantiene hasta commit o rollback.

La comprobación del estado del tablero y las autorizaciones debe realizarse después de adquirir el bloqueo de coordinación. Así se evita que una operación hija continúe utilizando un estado leído antes de que termine una operación de archivado o restauración.

### 7.3. Archivado y restauración del tablero

Las operaciones de archivado y restauración del tablero siguen un protocolo exclusivo:

1. Iniciar transacción.
2. Adquirir `FOR UPDATE` sobre `board_coordination`.
3. Adquirir `PESSIMISTIC_WRITE` sobre Board.
4. Comprobar estado, existencia y autorización.
5. Modificar el estado del tablero.
6. Ejecutar flush.
7. Actualizar el timestamp mediante el mecanismo de la sección 9.
8. Sincronizar el contexto de persistencia.
9. Confirmar la transacción.

El bloqueo exclusivo de coordinación espera a que terminen las operaciones hijas que ya estaban en curso.

Las nuevas operaciones hijas esperan a que termine el ciclo de vida y, al continuar, deben comprobar el estado ya confirmado.

### 7.4. Modificaciones directas de Board

Las modificaciones del nombre y descripción de Board también deben participar en el protocolo de coordinación.

Adquieren primero `FOR SHARE` sobre `board_coordination`, y después `PESSIMISTIC_WRITE` sobre Board.

La entidad se carga y modifica bajo el bloqueo. Hibernate realiza el flush funcional con `@Version`, incrementando la versión de Board. Después se actualiza `updated_at` mediante SQL nativo.

### 7.5. Efecto sobre la concurrencia

Las operaciones hijas pueden realizar trabajo funcional en paralelo cuando no compiten por los mismos recursos.

La actualización final de `Board.updated_at` requiere obtener el bloqueo de la fila Board. Por tanto, puede existir una breve serialización al final de operaciones que, por lo demás, eran independientes.

Esta contención es aceptable para el volumen previsto y es necesaria para mantener un timestamp materializado y coherente.

No se debe eliminar este mecanismo mediante actualizaciones concurrentes sin coordinación.

## 8. Bloqueos de recursos hijos y orden global

Además del bloqueo de coordinación, las operaciones deben adquirir bloqueos específicos para proteger WIP, posiciones, estados y relaciones.

Orden general:

1. `board_coordination`.
2. Board, cuando corresponda según el protocolo.
3. Columnas, ordenadas por UUID ascendente.
4. Swimlanes o grupos afectados.
5. Tareas, ordenadas por UUID ascendente.
6. Actualización del timestamp de Board.

Para operaciones entre dos columnas o más, se bloquearán siempre las columnas en orden determinista por UUID, independientemente de la dirección del movimiento.

El orden debe aplicarse de forma consistente para reducir el riesgo de interbloqueos.

No se utilizará `PESSIMISTIC_READ` sobre Board como sustituto del mecanismo de coordinación.

### 8.1. WIP y bloqueo de columna

Las operaciones que puedan modificar el número de tareas activas de una columna deben bloquear la fila de esa columna mediante `PESSIMISTIC_WRITE` o `SELECT ... FOR UPDATE`.

Esto incluye, como mínimo:

- Crear tarea.
- Mover tarea hacia una columna.
- Restaurar tarea.
- Archivar o restaurar columna cuando afecta al conjunto de tareas.
- Modificar el límite WIP.
- Eliminar columna cuando requiere coordinar sus tareas.

Bajo el bloqueo se calcula el número actual de tareas activas y se valida el resultado de la operación.

La comprobación y la mutación deben producirse dentro de la misma transacción.

Para movimientos entre columnas se bloquean ambas columnas en orden UUID ascendente antes de validar el WIP de destino.

La configuración del WIP y las operaciones que afectan a su recuento deben compartir el mismo mecanismo de bloqueo.

### 8.2. Bloqueo de swimlanes y tareas

Las operaciones que modifiquen posiciones o relaciones deben bloquear los recursos afectados según el orden global.

Cuando una operación afecta a varias tareas, se bloquearán por UUID ascendente.

El archivado de columna debe gestionar las tareas afectadas de forma individual, respetando su versionado y el protocolo de bloqueo.

## 9. Estrategia definitiva de `Board.updated_at` — Revisión 3.4

Esta sección recoge la decisión central de la Revisión 3.4 y prevalece sobre cualquier propuesta anterior sobre timestamps.

### 9.1. Regla general

`Board.updated_at` se actualizará siempre mediante SQL nativo de PostgreSQL, tanto en modificaciones directas de Board como en operaciones sobre entidades hijas.

La sentencia de referencia es:

```sql
UPDATE board
SET updated_at = GREATEST(updated_at, clock_timestamp())
WHERE id = :boardId
RETURNING updated_at;
```

El nombre físico de tabla y columnas debe adaptarse al esquema real.

La operación debe ejecutarse después de obtener `FOR UPDATE` sobre la fila Board.

Se utilizará `clock_timestamp()`, que devuelve la hora real de PostgreSQL en el momento de ejecución.

No se utilizará `CURRENT_TIMESTAMP` ni `transaction_timestamp()` para esta finalidad, ya que representan el inicio de la transacción y no el instante real de la actualización.

`GREATEST(updated_at, clock_timestamp())` evita que el timestamp retroceda si el reloj del servidor se ajusta hacia atrás.

No se exige que cada operación produzca un valor estrictamente mayor que el anterior. Puede conservarse el mismo valor si el reloj no avanza o si `GREATEST` mantiene el anterior. Esta limitación es aceptada.

### 9.2. Operaciones sobre entidades hijas

Para una operación que modifica columnas, swimlanes o tareas:

1. Adquirir `FOR SHARE` sobre `board_coordination`.
2. Validar tablero y autorización.
3. Ejecutar la operación funcional.
4. Ejecutar `entityManager.flush()` para persistir los cambios de las entidades hijas y sus versiones.
5. Adquirir `FOR UPDATE` sobre Board.
6. Ejecutar la sentencia nativa de actualización de timestamp.
7. Recuperar el valor devuelto por `RETURNING`.
8. Sincronizar el valor con la entidad gestionada si se encuentra en el contexto de persistencia.
9. Confirmar la transacción.

Las operaciones hijas no incrementan `Board.version`.

El SQL nativo de timestamp no debe provocar que Hibernate sobrescriba posteriormente el valor nuevo con uno antiguo. Si la entidad Board está gestionada, se actualizará su propiedad `updatedAt` con el valor devuelto, mediante el setter correspondiente o un mecanismo de sincronización equivalente.

No se debe recurrir a un `refresh` indiscriminado que descarte cambios pendientes.

### 9.3. Modificaciones directas de Board

Para modificar nombre o descripción:

1. Adquirir `FOR SHARE` sobre `board_coordination`.
2. Adquirir `PESSIMISTIC_WRITE` sobre Board.
3. Cargar la entidad bajo el bloqueo.
4. Aplicar los cambios funcionales.
5. Ejecutar `entityManager.flush()`.
6. Hibernate incrementa `Board.version` mediante `@Version`.
7. Ejecutar la sentencia nativa de actualización de timestamp.
8. Obtener el timestamp devuelto y sincronizar la entidad gestionada.
9. Confirmar la transacción.

La versión de Board se incrementa porque se ha modificado directamente la entidad.

### 9.4. Archivado y restauración de Board

El archivado y la restauración siguen el protocolo exclusivo:

1. `board_coordination FOR UPDATE`.
2. `Board PESSIMISTIC_WRITE`.
3. Modificación del estado funcional.
4. Flush de Hibernate con incremento de `Board.version`.
5. Actualización de `updated_at` mediante SQL nativo.
6. Sincronización del contexto de persistencia.
7. Commit.

### 9.5. Sincronización del contexto de persistencia

Después de ejecutar SQL nativo, el contexto de persistencia debe reflejar el timestamp devuelto por PostgreSQL.

El valor retornado por `RETURNING` es el valor autoritativo.

No se debe depender de que Hibernate detecte automáticamente los cambios ejecutados fuera de su mecanismo de dirty checking.

### 9.6. Consecuencias deliberadas

- `Board.version` cambia solo ante modificaciones directas de Board y su ciclo de vida.
- Las operaciones hijas no incrementan `Board.version`.
- Cada entidad hija conserva su propio versionado.
- El timestamp se genera en PostgreSQL.
- Las operaciones concurrentes pueden realizar trabajo funcional en paralelo y serializan brevemente al actualizar el timestamp.
- No se requiere un reloj lógico, secuencia adicional ni contador monotónico.
- No se requiere modificar el contrato de eventos para resolver el timestamp.

Esta estrategia sustituye cualquier enfoque anterior que utilizara el reloj JVM para actualizar `Board.updated_at`.

## 10. Transacciones y atomicidad

Las operaciones funcionales deben ser transaccionales.

No se permite dejar estados intermedios confirmados en operaciones que afecten a varias entidades.

Casos especialmente importantes:

- Creación de Board, BoardCoordination y BoardMember del propietario.
- Archivado de columna y archivado de sus tareas activas.
- Restauración de columna y restauración de las tareas que correspondan.
- Eliminación de columna y eliminación de sus tareas.
- Eliminación de swimlane y reasignación de sus tareas.
- Movimiento entre columnas y actualización de posiciones.
- Reordenación de tareas.
- Restauración de tareas con validación de código y WIP.
- Modificación de WIP.
- Archivado y restauración de Board.

Las validaciones de conjunto deben completarse antes de realizar cambios parciales. Cuando no sea posible, la transacción debe garantizar rollback completo ante cualquier fallo.

## 11. Posiciones y reordenación

Las posiciones persistidas serán BIGINT.

Se utilizará una normalización de posiciones consecutivas para el conjunto afectado.

Para evitar conflictos con índices únicos o restricciones de posición durante la reordenación:

1. Determinar el conjunto de elementos afectados.
2. Bloquearlo siguiendo el orden de bloqueo establecido.
3. Asignar temporalmente posiciones negativas que no colisionen.
4. Asignar las posiciones finales consecutivas.
5. Ejecutar flush y confirmar.

Las posiciones temporales solo existen dentro de la transacción. No deben quedar valores temporales confirmados.

No se debe implementar una reordenación que cambie innecesariamente las posiciones de elementos ajenos al conjunto afectado.

En tareas, la reordenación se limita al grupo de columna y swimlane correspondiente, salvo que el movimiento cambie de grupo.

## 12. Archivado y restauración: reglas técnicas

El estado de archivado debe permitir distinguir el origen del archivado.

Una solución de referencia:

- `archived_at`: NULL para activas y fecha para archivadas.
- `archive_origin`: valor equivalente a archivado individual o archivado por columna.

Los nombres concretos pueden variar, pero no la semántica.

### 12.1. Archivado de columna

La operación debe:

1. Bloquear la coordinación del tablero.
2. Bloquear la columna.
3. Localizar las tareas activas de esa columna.
4. Bloquear las tareas afectadas por UUID ascendente.
5. Marcar la columna como archivada.
6. Marcar como archivadas por columna las tareas que estaban activas.
7. No alterar el estado de tareas que ya estaban archivadas individualmente.
8. Ejecutar flush.
9. Actualizar el timestamp del tablero.
10. Publicar eventos después del commit.

No se deben utilizar bulk updates para las tareas versionadas.

### 12.2. Restauración de columna

Antes de restaurar se comprobará el conjunto completo:

- La columna puede restaurarse.
- No hay códigos duplicados entre las tareas que volverían a estar activas y las tareas activas existentes.
- El conjunto cumple la política WIP.

Si hay conflicto de código, se rechaza la operación completa.

Si el WIP es estricto y se supera el límite, se rechaza la operación completa.

Si el WIP es flexible y se supera el límite, se permite con advertencia.

Las tareas archivadas individualmente no se restauran.

La operación es atómica.

### 12.3. Archivado y restauración individual de tarea

El archivado individual elimina la tarea del recuento WIP y del tablero activo.

La restauración valida:

- Que la columna esté activa.
- Que el código no esté ocupado.
- Que el WIP permita la operación.

En modo flexible se puede superar el límite con advertencia. En modo estricto se bloquea.

Si la columna sigue archivada, la tarea no puede restaurarse individualmente.

## 13. API HTTP

Los paths concretos no se consideran congelados en este documento.

La implementación propondrá endpoints REST coherentes con las convenciones existentes.

La API deberá cubrir, como mínimo:

- Listado y creación de tableros.
- Consulta de estado completo del tablero.
- Edición, archivado y restauración de tablero.
- Gestión y consulta de columnas.
- Consulta de columnas archivadas y restauración.
- Gestión de swimlanes.
- Creación, consulta, edición, movimiento, reordenación, archivado, restauración y eliminación de tareas.
- Búsqueda normal y búsqueda del archivo.

La API debe respetar las reglas de visibilidad y autorización.

### 13.1. Códigos HTTP

Se utilizarán, según proceda:

| Código | Uso |
|---|---|
| 200 | Consulta o actualización con respuesta |
| 201 | Creación |
| 204 | Eliminación sin cuerpo de respuesta |
| 400 | Datos inválidos |
| 401 | Usuario no autenticado |
| 403 | Usuario autenticado sin autorización |
| 404 | Recurso inexistente o no visible |
| 409 | Conflicto de estado, versión, código o WIP |

### 13.2. Errores funcionales

Los errores deben incluir códigos estables, independientes del texto mostrado al usuario.

Códigos de referencia:

- `RESOURCE_VERSION_CONFLICT`
- `WIP_LIMIT_EXCEEDED`
- `TASK_CODE_ALREADY_EXISTS`
- `BOARD_ARCHIVED`
- `COLUMN_NOT_EMPTY`
- `NO_ACTIVE_COLUMN_AVAILABLE`

Se podrán añadir códigos específicos cuando sean necesarios para distinguir conflictos funcionales reales.

No se debe exponer al cliente el detalle interno de excepciones SQL o Java.

## 14. Seguridad y sesiones

Se reutiliza el sistema de autenticación y sesiones HTTP existente.

- Sesiones de servidor mediante Spring Security.
- Cookie de sesión `JSESSIONID`.
- Protección CSRF mediante `CookieCsrfTokenRepository`.
- Autorización en backend, no solo en Angular.
- Seguridad por método y comprobación de pertenencia al tablero.

No se introducirá JWT ni almacenamiento de tokens en `localStorage` sin una decisión arquitectónica expresa.

El UUID de un tablero no constituye autorización.

El ADMIN global podrá consultar todos los tableros en modo de solo lectura, pero no adquirirá permisos operativos por su rol global.

La autorización de cada operación debe considerar el rol global, la pertenencia al tablero, los permisos aplicables y el estado archivado del tablero.

## 15. WebSockets y publicación de eventos

### 15.1. Tecnología y destino

Se recomienda STOMP sobre WebSocket con Spring.

La ruta de referencia es:

```text
/ws
```

El destino de tablero de referencia es:

```text
/topic/boards/{boardId}
```

Si se propone una alternativa, debe justificarse técnicamente y mantener las garantías de autorización, consistencia y difusión previstas.

### 15.2. Contrato de evento

El sobre de evento tendrá, como mínimo:

```json
{
  "type": "TASK_MOVED",
  "boardId": "uuid",
  "entityId": "uuid",
  "version": 3,
  "occurredAt": "2026-01-01T12:00:00Z",
  "payload": {}
}
```

Los valores son ilustrativos. El contrato debe mantener:

- Tipo de evento.
- Identificador de tablero.
- Identificador de entidad cuando proceda.
- Versión cuando proceda.
- Instante de generación.
- Payload con los datos necesarios para que el cliente identifique el cambio.

### 15.3. Publicación AFTER_COMMIT

Los eventos se publicarán únicamente después de confirmar la transacción.

Se utilizará un mecanismo equivalente a `@TransactionalEventListener(phase = AFTER_COMMIT)` o una solución coherente con el proyecto.

Nunca se notificará como confirmado un cambio que posteriormente pueda hacer rollback.

### 15.4. Autorización

Debe validarse la autenticación y autorización en el handshake y en la suscripción al destino correspondiente.

No basta con ocultar destinos en frontend.

Un usuario no miembro no debe poder suscribirse a un tablero privado por conocer su UUID.

El ADMIN global podrá recibir los eventos necesarios para su consulta de solo lectura, de acuerdo con su autorización global.

### 15.5. Reconexión y recuperación

El cliente debe intentar reconectar automáticamente.

Al reconectar, descargará el estado completo actualizado del tablero mediante la API HTTP.

No se implementará replay histórico de eventos.

La interfaz debe indicar la pérdida de conexión y la recuperación de manera discreta y comprensible.

### 15.6. Concurrencia y eventos

El evento comunica un cambio ya confirmado; no arbitra la concurrencia.

La base de datos y los servicios transaccionales determinan qué operación prevalece.

La segunda operación incompatible recibe un conflicto y el cliente actualiza su estado con los datos vigentes.

## 16. Migraciones Flyway

Las migraciones nuevas deben añadirse después de las existentes.

No se modificarán las migraciones V1–V4.

Las nuevas migraciones deben:

- Crear las tablas y restricciones necesarias.
- Crear índices normales y parciales.
- Crear las restricciones de integridad adicionales que requiera el modelo.
- Crear los triggers diferidos cuando sean necesarios.
- Mantener compatibilidad con PostgreSQL 16.
- Ser reproducibles desde una base vacía y desde el estado actual del proyecto.

La numeración exacta de las nuevas migraciones debe comprobarse en el repositorio antes de crearlas. No se debe asumir que una numeración propuesta en una revisión anterior llegó a implementarse.

No se debe modificar manualmente la base de datos para sustituir las migraciones.

## 17. Pruebas técnicas obligatorias

Las pruebas que dependan de particularidades de PostgreSQL deben ejecutarse contra PostgreSQL real, no confiar únicamente en H2 o mocks.

### 17.1. Persistencia e integridad

Comprobar:

- Creación de Board, BoardCoordination y BoardMember en una única transacción.
- Propietario registrado como miembro.
- ADMIN global no añadido como miembro operativo.
- Unicidad de código activo case-insensitive por tablero.
- Reutilización de código de tarea archivada.
- Conflicto al restaurar una tarea con código ocupado.
- Integridad de referencias entre tablero, columna, swimlane y tarea.
- Eliminación de swimlane sin eliminar tareas.
- Imposibilidad de dejar tareas activas en columnas archivadas.
- Restricciones diferidas de propietario y estado final.

### 17.2. Versionado

Comprobar:

- Modificación directa de Board incrementa `Board.version`.
- Archivado/restauración de Board incrementa `Board.version`.
- Operación hija no incrementa `Board.version`.
- La entidad hija modificada incrementa su propia versión.
- Las actualizaciones nativas de timestamp no provocan sobrescrituras desde el contexto de persistencia.

### 17.3. Timestamp

Comprobar:

- El timestamp procede del reloj de PostgreSQL.
- Se utiliza `clock_timestamp()`.
- Se obtiene el valor mediante `RETURNING`.
- `GREATEST` evita retrocesos.
- La entidad gestionada refleja el valor devuelto por la base de datos.
- La actualización ocurre después de obtener el bloqueo de Board.
- Las operaciones hijas no incrementan la versión de Board.

### 17.4. Concurrencia y bloqueos

Comprobar, como mínimo:

- Dos operaciones sobre columnas independientes.
- Dos operaciones que compiten por el WIP de una misma columna.
- Movimientos simultáneos entre columnas.
- Reordenaciones concurrentes.
- Restauraciones concurrentes.
- Archivado de columna frente a modificación de una tarea de esa columna.
- Operación hija frente a archivado de Board.
- Operación hija frente a restauración de Board.
- Modificación directa de Board frente a operación hija.
- Orden determinista de bloqueos entre columnas.
- Ausencia de interbloqueos en los escenarios previstos.

Las pruebas deben demostrar que una operación hija que ha adquirido coordinación compartida puede terminar antes del ciclo de vida exclusivo, y que una operación hija que espera al ciclo de vida comprueba el estado ya confirmado antes de modificar datos.

### 17.5. WIP

Comprobar:

- Modo flexible.
- Modo estricto.
- Recuento agregado entre swimlanes.
- Inclusión de tareas sin swimlane.
- Exclusión de tareas archivadas.
- Rechazo de reducción del límite por debajo del uso actual.
- Restauración de tarea.
- Restauración de columna.
- Dos operaciones concurrentes que no pueden superar el límite estricto.

### 17.6. WebSockets

Comprobar:

- Publicación únicamente después del commit.
- Ausencia de evento tras rollback.
- Autorización de handshake y suscripción.
- Difusión de eventos a sesiones autorizadas.
- Actualización completa del estado después de reconexión.

## 18. Decisiones deliberadamente fuera de alcance

No introducir en este incremento:

- Redis, Kafka o brokers externos.
- Microservicios.
- CQRS.
- Event sourcing.
- Reloj lógico o secuencia para timestamps.
- Auditoría funcional completa.
- Sistema de replay de eventos WebSocket.
- Infraestructura de permisos completa del Hito 2b.
- Historial funcional de tareas.
- Optimización prematura mediante paginación o virtualización.
- Cambios de arquitectura que no sean necesarios para cumplir la especificación.

## 19. Criterios de implementación del Incremento 1

El Incremento 1 se centra en persistencia y modelo de dominio.

Debe establecer una base sólida para los servicios funcionales posteriores.

Su alcance incluye:

- Inspección de las entidades y migraciones existentes.
- Migraciones Flyway necesarias para el modelo.
- Entidades JPA.
- Relaciones y restricciones.
- Repositorios.
- Versionado.
- Infraestructura de coordinación de Board.
- Índices y restricciones PostgreSQL.
- Triggers de integridad necesarios.
- Pruebas de persistencia e integridad con PostgreSQL real.

No debe adelantarse a implementar toda la API HTTP, la interfaz Angular ni la lógica funcional completa de todos los casos de uso si no forman parte de este incremento.

La estructura debe permitir implementar posteriormente los servicios de negocio respetando los protocolos definidos en este documento.

Si alguna decisión del modelo requiere una elección de implementación no fijada expresamente, se elegirá la alternativa más sencilla que conserve las garantías funcionales y técnicas. Se documentará esa elección sin convertirla en una nueva revisión arquitectónica.

## 20. Reglas para el agente de implementación

Antes de modificar código:

1. Leer este documento completo.
2. Leer la especificación funcional v0.4 completa.
3. Inspeccionar las migraciones V1–V4.
4. Inspeccionar las entidades y convenciones actuales.
5. Comprobar dependencias y configuración efectiva.
6. Identificar incompatibilidades reales entre el diseño y el código existente.

Durante la implementación:

- No modificar V1–V4.
- No cambiar versiones de dependencias.
- No alterar la configuración corporativa de Java o Node.
- No modificar puertos ni procesos corporativos.
- No hacer push a Git salvo petición expresa.
- No implementar requisitos fuera del incremento.
- No sustituir decisiones aprobadas por preferencias del agente.
- No introducir complejidad innecesaria.

Si existe una contradicción real que impide implementar una regla, detener únicamente la parte afectada y presentar:

- Requisito concreto.
- Evidencia en el código o en PostgreSQL.
- Problema técnico reproducible.
- Alternativa mínima propuesta.
- Consecuencias de la alternativa.

No solicitar aprobación para decisiones internas de nombres, paquetes o métodos que puedan resolverse siguiendo las convenciones existentes.

## 21. Informe al finalizar el Incremento 1

Entregar un informe con:

- Archivos creados y modificados.
- Migraciones incorporadas.
- Tablas, relaciones, índices y restricciones.
- Entidades y repositorios.
- Estrategia de versionado.
- Estrategia de coordinación y bloqueos implementada.
- Triggers y restricciones diferidas.
- Pruebas ejecutadas.
- Resultados de pruebas.
- Resultado de compilación y validación.
- Decisiones menores de implementación adoptadas.
- Problemas reales encontrados y limitaciones pendientes.

No declarar completado un requisito que no se haya implementado y probado.

---

**Fin del documento — Revisión 3.4**
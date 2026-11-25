# Auditoría técnica del proyecto Kanban — 24/11/2026

## Contexto

El Product Owner me pide, como consultor técnico y arquitecto, una primera auditoría independiente del proyecto antes de seguir desarrollando. Revisé el repositorio `C:\dev\kanban` en modo de solo lectura: el estado Git (HEAD `029911f`, con el Bloque 1 del Incremento 4 sin commit sobre `master`), `PROJECT_STATUS`, `TECHNICAL_BACKLOG`, `DEVELOPMENT_ROADMAP`, la especificación v0.4, el diseño Rev18, las migraciones V5–V9, las entidades, los repositorios, los servicios y controladores de boards, la configuración de seguridad, el manejo de errores, la estrategia de pruebas y el frontend.

No ejecuté pruebas ni modifiqué nada. Clasifico cada hallazgo como **Confirmado** (lo leí en el código) o **Muy probable** (se deduce del código y debe confirmarse con una prueba).

---

## 1. Valoración general

- **La arquitectura base es correcta y proporcionada**: un monolito modular con Spring Boot, JPA, Flyway y PostgreSQL, DTOs separados, `open-in-view=false`, `ddl-auto=validate`, `@Version`, restricciones e índices en la base de datos como barrera final, sesiones con fijación de sesión mitigada, CSRF en patrón SPA y BCrypt-12. No hay errores de arquitectura de fondo.
- **El problema principal no es de calidad, es de proporción y de dirección**:
  1. El protocolo de concurrencia de Rev18 (825 líneas, 18 revisiones, orden SL→BC→T, posiciones negativas y doble `flush`) es más complejo de lo que exige un equipo de 5–15 personas. Esa complejidad ya está generando desviaciones entre el diseño y el código.
  2. Tras cuatro incrementos, **no existe todavía ninguna pantalla de tablero**. El producto aún no lo ha validado ningún usuario real.
  3. Validar es caro y manual: no hay CI, las pruebas dependen de una base de datos persistente compartida y la estrategia `@Transactional` de los tests oculta defectos reales (ver H1 y H6).

---

## 2. Hallazgos (ordenados por severidad)

### CRÍTICOS / ALTOS

**H1 — Las lecturas de columnas, swimlanes y tareas fallan en ejecución real** *(Confirmado el 25/11/2026: UC-01, Fase 1, intento 2 — 500 con SQLSTATE 25006 en los cuatro endpoints de lectura)*
- `BoardChildAccessService.lockAndAuthorize(..., false)` ejecuta `SELECT ... FOR SHARE` dentro de servicios anotados con `@Transactional(readOnly = true)`: `ColumnService.list`, `SwimlaneService.list` y `TaskService.list/get`.
- Spring marca la conexión JDBC como de solo lectura y PgJDBC abre la transacción con `BEGIN READ ONLY`. PostgreSQL rechaza entonces la consulta con *"cannot execute SELECT FOR SHARE in a read-only transaction"*.
- Las pruebas no lo detectan porque `ColumnSwimlaneIntegrationTest` (y otras) son `@Transactional`: el servicio se une a una transacción de escritura abierta por el propio test.
- Ninguna pantalla llama todavía a estos endpoints, así que nadie lo ha visto.
- **Afecta al Bloque 1 entero.**
- **Corrección propuesta:** las lecturas no deben bloquear. Basta con una lectura MVCC con comprobación de acceso, sin `FOR SHARE`. Además hace falta al menos una prueba HTTP sin transacción envolvente.

**H2 — La eliminación de swimlane intercala tareas en «Sin asignar»** *(Confirmado)*
- Rev18 §8.4 exige que el resultado sea la concatenación `sinAsignarExistente + procedentesDelSwimlane`.
- `SwimlaneService.delete` ordena por `(position, swimlaneId, id)`, lo que produce U0, S0, U1, S1… intercalados.
- **Es una violación funcional del diseño aprobado.**

**H3 — Archivar una columna no aplica el modelo de archivado aprobado** *(Confirmado)*
- `ColumnService.archive` marca `archivedAt` y `archiveOrigin`, pero no guarda `archived_position`, no pone `position = NULL` y no normaliza nada (Rev18 §8.6).
- La restauración posterior funciona «por casualidad», porque las tareas conservan su posición antigua.
- Una restauración individual posterior (Rev18 §9.2) no tendrá `archived_position`.
- Los datos que se creen ahora quedarán inconsistentes con el modelo y necesitarán una migración correctiva.

**H4 — Los errores de concurrencia y de integridad llegan al cliente como 500 o `INTERNAL_ERROR`** *(Confirmado)*

`GlobalExceptionHandler` no traduce:
- `ObjectOptimisticLockingFailureException` / `OptimisticLockException`, que deberían ser 409 `RESOURCE_VERSION_CONFLICT`;
- la violación de `ux_task_active_code`, que debería ser `TASK_CODE_ALREADY_EXISTS`;
- la violación de `ux_task_active_position`;
- deadlocks y esperas de lock (`CannotAcquireLockException`, `PessimisticLockingFailureException`).

Todo el diseño de concurrencia depende de que el cliente reciba un 409 claro. Hoy recibiría un error genérico.

**H5 — Mover una tarea provocará falsos conflictos de versión en tareas ajenas** *(Confirmado, consecuencia del diseño)*
- La normalización `0..n-1` reescribe la posición de todas las tareas del grupo, y `@Version` se incrementa en cada una de ellas.
- Ejemplo: si A mueve una tarea mientras B edita el título de otra tarea de la misma columna, B recibe un 409 aunque no haya conflicto real.
- Con el tiempo real de 2b el problema se reduce, pero no desaparece.
- **Propuesta:** excluir `position` del bloqueo optimista con `@OptimisticLock(excluded = true)`, como ya se hace con `Board.updatedAt`. Las posiciones ya quedan serializadas por el lock de columna, y `version` pasaría a significar «versión del contenido».
- **Requiere tu decisión**, porque modifica Rev18 §7.2.

### MEDIOS

**H6 — La estrategia de pruebas no reproduce la realidad** *(Confirmado)*
- Los tests `@Transactional` hacen rollback, así que nunca disparan los triggers `DEFERRABLE INITIALLY DEFERRED` de V5 (miembro propietario, tarea activa en columna archivada) ni los futuros listeners `AFTER_COMMIT`.
- La base `kanban_test` es persistente y compartida, como ya se advierte en QUAL-003.
- **Propuesta:** usar Testcontainers (Docker ya está disponible), con una base efímera por ejecución y tests de integración HTTP sin transacción envolvente para los flujos críticos.

**H7 — No hay CI** *(Confirmado: no existe `.github/`)*
- Hoy, «validado» depende de ejecuciones manuales y de los informes de Cline.
- Un workflow de GitHub Actions (backend con un servicio de PostgreSQL y frontend con `npm test`) convierte la validación en una evidencia objetiva ligada a cada commit, que es justo lo que exige el protocolo del proyecto.

**H8 — Restaurar una columna puede duplicar posiciones horizontales** *(Confirmado)*
- Archivar una columna no renumera las activas, reordenar solo renumera las activas y restaurar devuelve la columna con su posición antigua.
- Secuencia de ejemplo: archivar B, mover C a la posición 0, restaurar B. Resultado: B y A comparten la posición 1.
- `ix_board_column_board_position` no es único, así que nada lo impide.

**H9 — Eliminaciones destructivas sin `expectedVersion`** *(Confirmado)*
- `DELETE` de columna y de swimlane no comprueban versión.
- La especificación pide confirmar «se eliminarán N tareas». Si otro usuario añade tareas entre la confirmación y la eliminación, se borran también las nuevas sin aviso.
- **Propuesta:** exigir `expectedVersion` o un recuento esperado.
- Además, Rev18 §6.7 prevé que la respuesta comunique la confirmación y el recuento, y eso no está implementado.

**H10 — Sin `lock_timeout` ni `statement_timeout`** *(Confirmado)*
- Una transacción colgada que retiene `board_coordination FOR UPDATE` bloquea el tablero indefinidamente y puede agotar el pool de Hikari (10 conexiones).
- **Propuesta:** configurar un `lock_timeout` de 5–10 s y traducirlo a 409 o 503.

**H11 — Código de error de tarea no encontrada** *(Confirmado)*
- Rev18 §6.6 establece `INVALID_OPERATION` con 404, pero `TaskService.taskNotFound()` devuelve `BOARD_NOT_FOUND`.
- Ninguna de las dos opciones es buena semánticamente.
- **Recomendación:** añadir `TASK_NOT_FOUND`. Es una **decisión tuya**, porque cambia el catálogo aprobado.

**H12 — Desviaciones menores de modo de lock frente a Rev18** *(Confirmado)*
- La sobrecarga `lockAndAuthorize(..., write=true)` toma `FOR UPDATE` en todas las escrituras de swimlane, donde Rev18 prescribe `SHARE`.
- Es más conservador y no introduce errores, pero el diseño y el código ya no coinciden. Esto enlaza con la recomendación R1.

### BAJOS / HIGIENE

- **H13 — Higiene del repositorio:**
  - El Bloque 1, las correcciones de locks y los documentos nuevos están sin commit directamente en `master`.
  - Hay unos 35 archivos `.log` sueltos en la raíz (ignorados por Git, pero desordenan).
  - La sección «Hitos completados» del README está desactualizada (por ejemplo, marca Hito 1b como pendiente) y usa una numeración distinta a la del roadmap.
  - `PROJECT_STATUS` contiene un hash de HEAD truncado (línea 121) y afirmaciones inconsistentes sobre qué commit se probó.
- **H14 — Lógica duplicada:** `isReadOnly`, `checkVersion` y el bloque «flush + lock de Board + touch» están repetidos en Column, Swimlane y Board. Conviene un helper común antes de que `TaskService` lo copie por cuarta vez.
- **H15 — Endurecimiento antes de producción** (además de SEC-001):
  - limitar los intentos de login (fuerza bruta);
  - `management.endpoint.health.show-details: always`;
  - autenticación y CSRF en el `CONNECT` de STOMP cuando llegue el WebSocket.

---

## 3. Mejoras recomendadas (por impacto)

**R1 — Simplificar el protocolo de concurrencia (decisión de arquitectura; requiere tu aprobación)**

Para 5–15 usuarios propongo:
- todas las mutaciones de un tablero toman `board_coordination FOR UPDATE` al inicio;
- las lecturas no bloquean;
- se mantienen `@Version` (para evitar sobrescrituras silenciosas de cara al usuario) y los índices únicos (como barrera final).

Ventajas:
- desaparecen la matriz SL→BC→T, el análisis de deadlocks, los locks de fila de tareas, el caso especial del WIP y la excepción de la restauración;
- el riesgo de deadlock prácticamente desaparece por construcción;
- el código ya funciona casi así hoy (H12).

Coste: las escrituras en un mismo tablero se serializan. Con milisegundos por operación y este tamaño de equipo, el efecto es inapreciable. Rev18 seguiría siendo válido como referencia del modelo de datos, la API y los algoritmos de posiciones y restauración. Solo se sustituirían §7.1, §7.4–7.6 y §10 (en su parte de locks) por una regla de una línea.

**R2 — Posiciones sin la danza de negativos (opcional, ligado a R1)**
- Sustituir el índice único parcial por una restricción `EXCLUDE ... DEFERRABLE INITIALLY DEFERRED` sobre `(column_id, coalesce(swimlane_id, <uuid nulo>), position) WHERE archived_at IS NULL`.
- La unicidad se comprobaría al hacer commit, así que las renumeraciones se harían con un solo `flush`, sin posiciones temporales.
- Hay que evaluarlo con una prueba de concepto antes de decidir.

**R3 — Primer corte vertical funcional de interfaz lo antes posible**
- Cerrar el Bloque 1 y añadir crear, mover y archivar tareas.
- Construir una pantalla Angular mínima de tablero (columnas, tarjetas, botón `+`, mover sin drag & drop al principio).
- Que el equipo la use. Esto valida el producto, que es tu responsabilidad, antes de invertir en tiempo real y en permisos granulares.

**R4 — Automatizar la validación:** Testcontainers + CI (H6, H7). Con eso, «validado» pasa a ser «CI en verde sobre el commit X», sin informes manuales.

**R5 — Diseños más cortos**
- Los próximos incrementos deberían documentarse con una ficha breve: objetivo, contrato API, reglas, criterios de aceptación y pruebas, más ADRs de una página para las decisiones.
- Rev18 muestra el coste de lo contrario: 18 revisiones y desviaciones difíciles de detectar.

**R6 — Flujo Git:** una rama por bloque y un PR hacia `master`, con CI y revisión mía antes del merge. Nada sin commit en `master`.

---

## 4. Decisiones que necesito de ti (Product Owner)

1. **R1:** ¿simplificamos el protocolo de locks a «exclusivo por tablero en escrituras, sin locks en lecturas»?
2. **H5:** ¿excluimos `position` de `@Version` para evitar falsos conflictos?
3. **H11:** ¿añadimos el código `TASK_NOT_FOUND`?
4. **H9:** ¿la eliminación de columna o swimlane debe exigir `expectedVersion` o un recuento confirmado?
5. **Prioridad (R3):** ¿adelantamos un corte vertical con interfaz antes de completar todas las operaciones del backend de tareas?

---

## 5. Siguiente paso propuesto (tras tu aprobación)

1. Guardar este informe en el repositorio como `docs/AUDITORIA-2026-11-24.md` y enlazarlo desde `docs/PROJECT_STATUS.md` (los únicos cambios de archivos que haría yo).
2. Con tus respuestas a la sección 4, preparar las instrucciones concretas para Cline de una **unidad correctiva previa al Bloque 2**:
   - corregir H1 (lecturas sin `FOR SHARE`, más una prueba HTTP sin transacción);
   - corregir H2 (concatenación en la eliminación de swimlane);
   - corregir H3 (archivado de columna según Rev18 o según el modelo simplificado);
   - corregir H4 (traducción de excepciones);
   - corregir H8 (normalizar posiciones al restaurar una columna);
   - corregir H10 (`lock_timeout`);
   - aplicar R1, H5, H9 y H11 si los apruebas;
   - y después consolidar el Bloque 1 en una rama con su commit.
3. En paralelo, otra unidad para Cline: Testcontainers + GitHub Actions (R4).

## Verificación

- **H1:** que Cline ejecute una prueba `@SpringBootTest` sin `@Transactional` que haga `GET /api/boards/{id}/columns` como propietario. Lo esperado hoy es que falle con SQLSTATE 25006, y que pase tras la corrección.
- **H2, H3, H8:** pruebas de integración con datos que reproduzcan cada secuencia descrita y aserciones sobre las posiciones resultantes.
- **H4:** pruebas MockMvc que provoquen un código duplicado y una versión obsoleta, comprobando el 409 y el código estable.
- Toda corrección se da por validada solo con la suite completa en verde sobre el commit exacto (idealmente en CI), conforme al protocolo del proyecto.

---

## Addendum — 25/11/2026: hallazgos del intento 1 de UC-01

Aparecieron al ejecutar la Fase 1 de UC-01 y al revisar el código para el reintento.

**H16 — La configuración de producción no se aplica en las pruebas** *(Confirmado el 25/11/2026 por las líneas `DIAG` de UC-01, Fase 1)*
- `backend/src/test/resources/application.yml` tiene el mismo nombre que el `application.yml` principal. En el classpath de pruebas Spring carga el primero que encuentra, así que la configuración de producción queda oculta.
- Efecto: las pruebas no usan `open-in-view: false`, ni `ddl-auto: validate` (Rev18 §2.2 pide verificar el esquema con esa opción), ni el `lock_timeout` de la ADR-001.
- Indicio: el informe de condiciones de Spring de la ejecución del 24/11 registra `spring.jpa.open-in-view=true` como «matched».

**H17 — La guarda de pruebas solo comprueba el nombre de la base** *(Confirmado por lectura del código)*
- `TestDatabaseGuard.verifyDatabase` compara únicamente la ruta de la URL (`/kanban_test`) y el perfil. No comprueba host ni puerto.
- Riesgo: una URL con otro servidor y el mismo nombre de base pasa la guarda.
- Mitigación provisional: UC-01, Fase 0 (contenedor y usuario temporales, variables `SPRING_*`). Corrección de fondo: pendiente de decisión.

**H18 — Los errores de parámetros de Spring MVC devuelven 500** *(Confirmado por lectura del código)*
- `GlobalExceptionHandler` no extiende `ResponseEntityExceptionHandler` y no traduce `MissingServletRequestParameterException`, `MethodArgumentTypeMismatchException` ni `HttpMessageNotReadableException`. Caen en el manejador genérico, que responde 500.
- Ejemplo: `POST /api/boards/{id}/columns/{id}/archive` sin `expectedVersion`.

**H19 — El README pide `DB_NAME=kanban` para ejecutar los tests** *(Confirmado)*
- La sección «Ejecutar los tests del backend» define `DB_NAME=kanban`. Los tests no usan esa variable: la URL de prueba está fija en `application.yml` (`kanban_test`). La instrucción es engañosa, aunque por sí sola no provoca daño. Debe corregirse.

**Evidencia para H6 (solo lectura, 25/11/2026):** `kanban_test` contiene 1 usuario ADMIN y 111 usuarios USER. El volumen sugiere datos acumulados de ejecuciones anteriores; no lo he verificado usuario por usuario.

**Cambio respecto a UC-01 v1 y v2:** la violación de `ux_task_active_position` pasa de 409 a 500 `INTERNAL_ERROR`. Con las escrituras serializadas por `board_coordination`, esa violación solo puede deberse a un defecto del servicio. Responder 409 haría que el cliente recargara y reintentara sin que nada cambiara. **Decisión tomada por la consultoría; pendiente de visto bueno del Product Owner.**

**H20 — Decisión pendiente del Product Owner: mensaje del `lock_timeout`** *(Diseño)*
- `lock_timeout` se traduce a 409 `RESOURCE_VERSION_CONFLICT`, cuyo mensaje dice «El recurso ha sido modificado por otro usuario». Ese mensaje no es exacto cuando el tablero está ocupado por otra escritura.
- Opciones: (a) mantener el 409 y su mensaje actual; (b) un código nuevo, con 503 y un mensaje propio.
- UC-01 v3 mantiene la opción (a).

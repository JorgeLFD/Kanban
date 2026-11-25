# UC-01b — Cierre de la unidad correctiva UC-01

Versión 1 (25/11/2026). Complementa a `docs/cline/UC-01-unidad-correctiva-incremento-4.md` (versión 3), que sigue vigente en todo lo que este prompt no cambia.

Vas a terminar la unidad UC-01 en `C:\dev\kanban`, rama `fix/uc-01-coordinacion-tablero`. La revisión de tu PARADA 2 encontró defectos en la implementación y que faltan las pruebas UC1-01 a UC1-13. Este prompt dice exactamente qué corregir y cómo probarlo. El trabajo tiene **puntos de parada obligatorios (⛔)**. No sigas por tu cuenta.

## Reglas

1. Siguen vigentes todas las **Reglas generales** de UC-01 v3 (sin commit, sin migraciones, sin salir del alcance, pruebas solo en el contenedor temporal, sin mostrar secretos), además de la Fase 0 completa: Bloque A, Bloque B y la aclaración sobre el arranque de Docker Desktop.
2. **No declares nada como hecho si no lo has ejecutado.** Si una prueba no existe, di que no existe. Si una suite no se ha ejecutado, di que no se ha ejecutado.
3. **No adaptes una prueba cambiando lo que comprueba.** Si una prueba existente deja de tener sentido con la ADR-001, elimínala o sustitúyela y dilo en el informe, indicando qué la reemplaza.
4. Respeta el orden de las fases. Cada corrección de la Fase A es pequeña y concreta: no la amplíes.

## Estado de partida (comprobado por la consultoría el 25/11/2026)

- Compila todo, incluidas las pruebas (`mvnw -o test-compile`, sin errores). Por tanto, el «fallo de compilación de pruebas» de tu informe ya no se reproduce.
- **No se ha ejecutado ninguna prueba de backend después de la Fase 2.**
- No existe ninguna prueba UC1-01 a UC1-13, ni ninguna prueba de `GlobalExceptionHandler`.

---

## FASE A — Correcciones de código

### A.1 `ColumnService.restore`: no depender del orden de lectura

Hoy funciona: `activeColumns` se lee mientras la columna sigue archivada, así que no la incluye. Pero si alguien mueve esa línea debajo de `column.setArchivedAt(null)`, la columna aparecería dos veces. Haz la regla explícita: justo después de leer `activeColumns`, añade `activeColumns.removeIf(c -> c.getId().equals(columnId));`. No cambies nada más del método en este punto.

UC1-08 lo verifica.

### A.2 `ColumnService.restore`: el aviso WIP se pierde

Se calcula `warning`, pero la respuesta se construye con `null`. Pasa `warning` a `response(column, false, warning)`.

### A.3 `ColumnService.restore`: `archivedPosition` nulo

El prompt v3 (§2.6, paso 5) pide que, si `archivedPosition` es nulo, se use `position` como sustituto y se reporte. Ahora mismo se ordena con `nullsLast`, que no es lo mismo. Implementa la regla: ordena por `coalesce(archivedPosition, position)` y después por `id`. En el informe indica si se dio el caso en alguna prueba.

### A.4 `ColumnService.delete`: el recuento y la renumeración

1. El recuento debe incluir tareas activas **y archivadas**. `findByColumnIdOrderByPositionAscIdAsc(columnId)` las incluye todas: confírmalo con UC1-06.
2. Falta el paso 5 de §2.8: si la columna estaba activa, renumera las columnas activas restantes a `0..n-1`. Añádelo después de `columnRepository.delete(column)`, con un `entityManager.flush()` previo para que la columna eliminada no aparezca en la lista.

### A.5 `ColumnService.archive`: la columna que se archiva puede aparecer en la renumeración

Las columnas activas se leen con una consulta después de `column.setArchivedAt(now)`. Hoy la columna archivada queda fuera porque Hibernate vuelca los cambios pendientes antes de ejecutar la consulta (*auto-flush*). No dependas de ese comportamiento: justo después de leer `active`, añade `active.removeIf(c -> c.getId().equals(columnId));`.

### A.6 `SwimlaneService.delete`: H2 sigue sin corregirse

El código **todavía intercala** las tareas. Ordena por `(position, swimlaneId, id)` en una sola lista, que es exactamente el defecto H2 de la auditoría. Sustituye todo el bloque que va desde «Map<UUID, List<Task>> activeByColumn» hasta el segundo `entityManager.flush()` por este algoritmo, tal como lo pide §2.7 del prompt v3:

1. Para cada columna con tareas activas del swimlane:
   - `prefijo` = tareas activas de esa columna con `swimlaneId == null`, ordenadas por `(position, id)`;
   - `sufijo` = tareas activas de esa columna con `swimlaneId == swimlaneId`, ordenadas por `(position, id)`;
   - `lista = prefijo + sufijo`.
2. Asigna `-1, -2, …` a cada `lista` y haz `entityManager.flush()`.
3. Aplica `clearSwimlane()` a todas las tareas del swimlane (activas y archivadas). Después asigna `0..n-1` a cada `lista`, en su orden.
4. Elimina el swimlane, haz `flush()` y renumera los swimlanes restantes a `0..n-1` por `(position, id)`. Falta el paso 7 de §2.7.
5. `access.finishWrite(board)`.

Elimina el comentario en inglés que acompaña al bloque antiguo: ya no describe el código.

### A.7 Listados con una consulta por elemento (N+1)

`ColumnService.list` hace dos consultas por columna y `SwimlaneService.list` una por swimlane. El prompt v3 pide una única consulta agregada por tablero. Añade a `TaskRepository`:

- una consulta que devuelva, por cada `column_id` del tablero, `count(*)` y `count(*) filter (where archived_at is null)`;
- una consulta que devuelva, por cada `swimlane_id` no nulo del tablero, `count(*)`.

Usa interfaces de proyección con nombres explícitos, igual que `TaskReadProjection`. En `list`, convierte el resultado en un `Map<UUID, …>` y construye las respuestas desde ese mapa. Las columnas o swimlanes sin tareas tienen recuento 0. En las operaciones de escritura que devuelven una sola entidad puedes seguir usando los recuentos por entidad.

### A.8 `TaskService`: comentario obsoleto

`taskNotFound()` conserva un comentario que dice que no existe `TASK_NOT_FOUND`. Elimínalo.

### A.9 `GlobalExceptionHandler`: import duplicado

`org.springframework.web.bind.annotation.ExceptionHandler` aparece importado dos veces. Elimina el duplicado.

### A.10 Pruebas existentes que ya no son válidas

- **`BoardConcurrencyIntegrationTest`:** los tres casos verifican el protocolo antiguo (FOR SHARE frente a FOR UPDATE, locks de `BoardColumn`, orden UUID). Tu adaptación sustituyó los métodos con lock por lecturas sin lock, así que las pruebas ya no pueden ver ningún bloqueo y fallarán por timeout, o pasarán sin probar nada. **Elimina los tres casos**, como pedía el prompt v3 (Fase 3): quedan sustituidos por UC1-01 a UC1-03. Conserva la clase solo si mantiene alguna utilidad que reutilices en UC1-01 a UC1-03; si no, elimínala.
- **`ColumnSwimlaneIntegrationTest`:** las tres llamadas `DELETE …/swimlanes/{id}` (líneas 128, 149 y 172 aproximadamente) no envían `expectedTaskCount`, así que ahora reciben 400. Añade el parámetro con el valor correcto para cada caso, calculado a partir de los datos que crea la prueba. No cambies las aserciones. Haz lo mismo con cualquier `DELETE …/columns/{id}` que encuentres.
- **`SwimlaneRollbackIntegrationTest`:** llama a `delete(..., 0, ...)`, pero su fixture crea dos tareas en el swimlane (una activa y una archivada). Con `0` la operación falla por el recuento antes de hacer nada, y la prueba deja de comprobar el rollback. Usa el recuento real (2) para que la eliminación llegue hasta la excepción deliberada.
- Busca en todo `src/test` cualquier otra llamada a `delete(` de `ColumnService` o `SwimlaneService`, o a los endpoints `DELETE`, y aplica la misma regla.

### ⛔ PARADA A

Ejecuta `.\mvnw.cmd -o -q test-compile` desde `backend/`, con Java 25 activado, y adjunta el resultado. Después, sin esperar autorización, continúa con la Fase B. Esta parada solo exige que el código compile: si no compila, detente y repórtalo.

---

## FASE B — Pruebas nuevas

Crea las pruebas UC1-01 a UC1-13 **exactamente como las define la tabla de la Fase 3 del prompt v3**, en estas clases nuevas de `backend/src/test/java/com/kanban/boards/`:

| Clase | Pruebas |
|---|---|
| `BoardCoordinationIntegrationTest` | UC1-01, UC1-02, UC1-03 |
| `ColumnArchiveRestoreIntegrationTest` | UC1-07, UC1-08, UC1-09 |
| `BoardDeletionIntegrationTest` | UC1-04, UC1-05, UC1-06 |
| `BoardErrorContractIntegrationTest` | UC1-11, UC1-12, UC1-13 |

Y en `backend/src/test/java/com/kanban/shared/exception/GlobalExceptionHandlerTest.java`: UC1-10. Es una prueba unitaria sin Spring: crea el handler con `new GlobalExceptionHandler()`.

Reglas para estas pruebas:

- Una prueba = un escenario de la tabla. Nombra el método con el identificador: por ejemplo, `uc1_04_eliminarSwimlaneConcatena()`.
- Las de integración siguen el patrón de `BoardReadHttpIntegrationTest`: `@SpringBootTest`, `@ActiveProfiles("test")`, sin `@Transactional`, datos con `TransactionTemplate`, nombres únicos con UUID y limpieza en `@AfterEach`.
- Montaje de MockMvc: `MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build()`. Las peticiones de escritura llevan `.with(csrf())`.
- Las aserciones de posiciones y versiones se hacen **leyendo la base después del commit**, en una transacción nueva. No uses las entidades que devuelve el servicio.
- UC1-04 comprueba también que la `version` de U0 y U1 no cambia: lee la versión antes y después.
- UC1-01, UC1-02 y UC1-03: T1 se abre con `TransactionTemplate` en un hilo propio, llama a `access.lockForWrite(...)` y espera en un `CountDownLatch`. Todas las esperas tienen timeout: si una prueba se cuelga, es un fallo.
  - UC1-01: la observación de espera usa `pg_stat_activity` con `wait_event_type = 'Lock'`, siguiendo el patrón de `awaitLockObservation` de la clase antigua, que puedes copiar antes de eliminarla.
  - UC1-03: el `lock_timeout` lo fija la configuración (5 s). No uses `SET LOCAL` para acortarlo. Comprueba que T2 recibe 409 en un tiempo entre 4 y 8 s.
- Cada prueba de esta fase debe fallar si se revierte la corrección que verifica. Para UC1-04 y UC1-08, comprueba manualmente que fallarían con el código anterior a la Fase A: puedes razonarlo en el informe, no hace falta ejecutarlo.

---

## FASE C — Ejecución completa

1. Backend: Bloque A de UC-01 v3, con A.5 sustituido por:
   ```powershell
   .\mvnw.cmd clean test "-Dspring.datasource.url=jdbc:postgresql://127.0.0.1:55432/kanban_test" "-Dspring.flyway.url=jdbc:postgresql://127.0.0.1:55432/kanban_test"
   ```
   Después, Bloque B.
2. Frontend, desde `C:\dev\kanban\frontend`: `npm test -- --no-watch`.
3. Si algo falla, corrige el código si el fallo es tuyo y vuelve a ejecutar la suite completa. No relajes ninguna prueba. Si tras dos intentos sigue fallando, detente y repórtalo con la salida.

---

## FASE D — Documentación

Actualiza `docs/PROJECT_STATUS.md`, en la entrada de UC-01:
- el resultado real de la Fase C: comandos, fecha, pruebas ejecutadas, superadas, fallidas y omitidas;
- las pruebas eliminadas y su sustituta;
- el estado: **implementada y probada, pendiente de revisión, no validada**. La validación la decide la revisión de la consultoría y el Product Owner.

No modifiques la ADR, la auditoría ni los prompts.

### ⛔ PARADA FINAL — Informe

1. Por cada corrección A.1 a A.10: qué cambiaste, en qué archivo y en qué método.
2. Por cada prueba UC1-01 a UC1-13: clase, método y resultado de la última ejecución.
3. Pruebas eliminadas y su sustituta.
4. La salida literal de la Fase C: líneas `Tests run` de cada clase y el resumen final de Maven, y el resumen de Vitest.
5. La salida del Bloque B de la última ejecución.
6. La salida del `Select-String` de locks de la Fase 4 de UC-01 v3.
7. `git status --short` y `git branch --show-current`.
8. Decisiones que tomaste tú y desviaciones respecto a este prompt.

Después detente. No hagas commit.

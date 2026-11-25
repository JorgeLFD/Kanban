# ADR-001 — Coordinación exclusiva por tablero y decisiones derivadas de la auditoría

- **Estado:** APROBADA por el Product Owner el 24/11/2026.
- **Origen:** [`AUDITORIA-2026-11-24.md`](AUDITORIA-2026-11-24.md), recomendación R1 y hallazgos H1, H5, H9 y H11.
- **Sustituye parcialmente a:**
  - [`hito-2a-incremento-4-diseno-tecnico-rev-18.md`](hito-2a-incremento-4-diseno-tecnico-rev-18.md):
    - §5, primer párrafo (modos de coordinación);
    - §7.1;
    - §7.4 (columnas CO y de locks de fila);
    - §7.5;
    - §7.6;
    - el último párrafo de §7.2 (versionado);
    - la fila «Tarea inexistente» de §6.6;
    - los párrafos de locks de §8.x, §9.1 y §10.
  - [`hito-2a-incremento-4-bloque-1-diseno-tecnico.md`](hito-2a-incremento-4-bloque-1-diseno-tecnico.md), §7, y la regla de que las lecturas adquieren `FOR SHARE`.
- **Se mantiene vigente de Rev18:**
  - el modelo de datos;
  - el contrato REST;
  - los algoritmos funcionales de posiciones, archivado, restauración, WIP y eliminación;
  - las reglas de autorización;
  - el contrato de eventos y la publicación `AFTER_COMMIT`.

## Contexto

Rev18 define un protocolo de coordinación de grano fino:
- `board_coordination` en modo SHARE o UPDATE según la operación;
- locks de fila en el orden Swimlane → BoardColumn → Task, por UUID ascendente;
- casos especiales para WIP y restauración;
- una matriz de deadlocks.

Ese protocolo está pensado para maximizar el paralelismo dentro de un tablero. El producto tiene entre 5 y 15 usuarios, y una escritura dura unos pocos milisegundos, así que ese paralelismo no aporta valor apreciable. En cambio, la complejidad del protocolo ya ha producido desviaciones entre el diseño y el código (H2, H3, H12) y un defecto probable en todas las lecturas (H1).

## Decisión

### D1 — Una sola regla de coordinación

1. **Toda operación que modifique datos de un tablero** adquiere, como **primera** sentencia de su transacción, `SELECT … FROM board_coordination WHERE board_id = ? FOR UPDATE`, y lo mantiene hasta el commit o el rollback. Esto incluye:
   - el propio tablero;
   - las columnas, swimlanes y tareas;
   - el WIP;
   - el archivado, la restauración y la eliminación.
2. Después del lock, la operación comprueba la autorización y el estado, lee **en ese momento** todo lo que necesita y valida `expectedVersion`, WIP y unicidad.
3. Tras el lock de coordinación **no se adquieren locks de fila explícitos** (`FOR UPDATE`/`FOR SHARE` sobre `board_column`, `swimlane`, `task` o `board`). El lock de coordinación ya serializa todas las escrituras del tablero.
4. **Las lecturas no adquieren ningún lock.** Se ejecutan en `@Transactional(readOnly = true)`. Cuando una lectura necesita varias consultas coherentes entre sí (por ejemplo, el estado completo del tablero para sincronizar), usa `isolation = REPEATABLE_READ`, que en PostgreSQL ofrece una única instantánea MVCC.
5. Las operaciones de tableros distintos no se bloquean entre sí.
6. Se mantienen como barreras finales:
   - `@Version` con `expectedVersion`, para que un usuario no sobrescriba sin saberlo cambios que no ha visto;
   - los índices únicos (`ux_task_active_code`, `ux_task_active_position`);
   - las restricciones y triggers de la base de datos.
7. Se configura un `lock_timeout` finito (5 s) para que una transacción bloqueada no retenga indefinidamente un tablero ni el pool de conexiones.

Las posiciones temporales negativas y el `flush` intermedio de Rev18 §7.2 **siguen siendo necesarios** cuando una renumeración puede colisionar con `ux_task_active_position`, porque el índice se comprueba fila a fila. El motivo no es la concurrencia, sino que Hibernate no garantiza el orden de los `UPDATE`. Su posible sustitución por una restricción diferida (recomendación R2) queda como evaluación futura.

### D2 — `position` no participa en el bloqueo optimista de `Task` (H5)

- `Task.position` se anota con `@OptimisticLock(excluded = true)`. Renumerar una tarea vecina no incrementa su `version`.
- La tarea que el usuario mueve o reordena **sí** incrementa su versión, de forma explícita (`LockModeType.OPTIMISTIC_FORCE_INCREMENT` o equivalente verificado), aunque solo cambie su posición.
- El significado de `version` pasa a ser «versión de la tarea tal como el usuario la manipula». El orden del grupo queda protegido por D1.

### D3 — Código de error `TASK_NOT_FOUND` (H11)

- Se añade `TASK_NOT_FOUND` con HTTP 404 y el mensaje «La tarea no existe o no está disponible.».
- Se usa para una tarea inexistente, de otro tablero, o archivada cuando se pide como activa (y al revés).
- Sustituye a `INVALID_OPERATION` en Rev18 §6.6 y al `BOARD_NOT_FOUND` provisional de `TaskService`.

### D4 — Eliminación con recuento confirmado (H9)

- `DELETE /api/boards/{boardId}/columns/{columnId}` y `DELETE /api/boards/{boardId}/swimlanes/{swimlaneId}` exigen el parámetro obligatorio `expectedTaskCount` (entero ≥ 0).
- Para columnas, el valor es el total de tareas de la columna, activas y archivadas. Para swimlanes, es el total de tareas que pasarán a «Sin asignar», activas y archivadas.
- Bajo el lock D1, el servicio recuenta. Si el resultado no coincide, rechaza con 409 `RESOURCE_VERSION_CONFLICT` sin modificar nada, y el cliente debe pedir de nuevo la confirmación.
- Para que el cliente pueda mostrar la cifra, `ColumnResponse` y `SwimlaneResponse` exponen el recuento necesario (ver las instrucciones de implementación).

### D5 — Prioridad: corte vertical (R3)

Después de la unidad correctiva y de la automatización de pruebas, el siguiente objetivo es un **corte vertical utilizable**:
- backend para crear, editar, mover/reordenar y archivar tareas individualmente;
- una pantalla Angular mínima de tablero (columnas, swimlanes, tarjetas, botón `+` y movimiento sin drag & drop en una primera versión).

Restaurar y eliminar tareas individualmente, el buscador, el archivo de tareas y WebSocket vienen después.

### D6 — Posición de una columna restaurada

Una columna restaurada vuelve a la **primera** posición del tablero (`position = 0`). Las columnas activas se desplazan una posición y conservan su orden relativo. La especificación v0.4 no fijaba este punto. Decisión del Product Owner del 24/11/2026.

## Consecuencias

**Positivas:**
- Desaparecen la matriz de locks, el orden SL → BC → T, el análisis de deadlocks entre operaciones del mismo tablero y las excepciones de modo.
- Un deadlock entre escrituras del mismo tablero no es posible por construcción.
- El código y el diseño vuelven a ser fáciles de comparar.
- Las lecturas ya no fallan en transacciones de solo lectura (H1) ni compiten con las escrituras.

**Negativas o aceptadas:**
- Dos escrituras simultáneas en el mismo tablero se ejecutan una tras otra. Con el volumen previsto la espera es de milisegundos.
- Si en el futuro hubiera tableros con una carga de escritura muy alta, habría que volver a un esquema más fino. Ese escenario no está previsto.
- Las pruebas de concurrencia de `BoardConcurrencyIntegrationTest` que verifican el protocolo antiguo (FOR SHARE frente a FOR UPDATE, orden UUID de columnas) quedan obsoletas y se sustituyen.

## Reglas de cumplimiento (verificables en revisión)

1. Todo método de servicio `@Transactional` de escritura sobre datos de un tablero empieza llamando a `BoardChildAccessService.lockForWrite(...)`, o al equivalente de `BoardService` para el tablero. No lee estado del tablero antes de esa llamada.
2. No hay consultas `FOR UPDATE`/`FOR SHARE` ni `@Lock(PESSIMISTIC_*)` en los repositorios de boards, salvo las de `BoardCoordinationRepository`.
3. Ningún método `readOnly = true` adquiere locks.
4. Ninguna respuesta REST expone una posición negativa.

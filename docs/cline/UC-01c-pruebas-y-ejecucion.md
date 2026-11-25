# UC-01c — Pruebas restantes y ejecución de UC-01

Versión 1 (25/11/2026). Continúa `docs/cline/UC-01b-cierre-unidad-correctiva.md`. Siguen vigentes las Reglas generales y la Fase 0 de `docs/cline/UC-01-unidad-correctiva-incremento-4.md` (versión 3).

Vas a terminar UC-01 en `C:\dev\kanban`, rama `fix/uc-01-coordinacion-tablero`. Hay puntos de parada obligatorios (⛔). No hagas commit.

## Antes de empezar

1. Confirma que tu workspace es `C:\dev\kanban` y que `git branch --show-current` devuelve `fix/uc-01-coordinacion-tablero`. Si no, detente.
2. Lee este prompt entero antes de escribir código.

## Estado de partida (revisado por la consultoría el 25/11/2026)

**Aceptado, no lo toques:**
- Las correcciones A.1 a A.10 de UC-01b. Revisadas en el código: H2 corregido con prefijo + sufijo, renumeración tras eliminar, aviso WIP, `coalesce` en `restore`, consultas agregadas y pruebas adaptadas.
- `GlobalExceptionHandlerTest` (UC1-10).
- `BoardErrorContractIntegrationTest` (UC1-11 y UC1-13).
- El código compila entero (`mvnw -o test-compile`).

**Pendiente:**
- UC1-01 a UC1-09.
- Completar UC1-12: le falta el caso de tablero archivado (409 `BOARD_ARCHIVED`).
- Decidir qué hacer con el `@Test` que queda en `BoardConcurrencyIntegrationTest` (ver Paso 1).
- Ejecutar la suite completa de backend y de frontend.
- Actualizar `docs/PROJECT_STATUS.md`.

## Por qué falló el intento anterior

Intentaste escribir las nueve pruebas que faltan de una vez, en un solo archivo, y lo tuviste que borrar. Esta vez trabajas **por clase**: escribes una clase, la compilas, la ejecutas sola y no pasas a la siguiente hasta que pase.

---

## PASO 1 — `BoardConcurrencyIntegrationTest`

Queda un único método de prueba. Léelo.
- Si comprueba el protocolo antiguo (FOR SHARE, locks de `BoardColumn` o el orden UUID de las filas), elimina la clase entera. UC1-01 a UC1-03 la sustituyen.
- Si comprueba algo que sigue siendo válido con la ADR-001, consérvalo y explica en el informe qué comprueba.

Antes de eliminarla, copia el método auxiliar `awaitLockObservation` (o el equivalente que consulta `pg_stat_activity`) a la clase de UC1-01. Lo vas a reutilizar.

---

## PASO 2 — Escribir y ejecutar las pruebas, una clase cada vez

Cada clase sigue el patrón de `BoardReadHttpIntegrationTest`:
- `@SpringBootTest` y `@ActiveProfiles("test")`, sin `@Transactional`;
- datos creados con `TransactionTemplate`;
- nombres únicos con UUID;
- limpieza en `@AfterEach`;
- MockMvc con `MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build()`;
- escrituras con `.with(csrf())`;
- las aserciones de estado se hacen leyendo la base en una transacción nueva, después de la petición.

Los escenarios son exactamente los de la tabla de la Fase 3 de UC-01 v3. Nombra cada método con su identificador, por ejemplo `uc1_04_eliminarSwimlaneConcatena`.

**Ciclo para cada clase:**
1. Escribe la clase.
2. Compila: `.\mvnw.cmd -o -q test-compile` desde `backend/`, con Java 25. Si falla, corrígela antes de seguir.
3. Ejecútala sola en el contenedor temporal: Bloque A de UC-01 v3, con el paso A.5 sustituido por
   ```powershell
   .\mvnw.cmd test -Dtest=NombreDeLaClase "-Dspring.datasource.url=jdbc:postgresql://127.0.0.1:55432/kanban_test" "-Dspring.flyway.url=jdbc:postgresql://127.0.0.1:55432/kanban_test"
   ```
   Después, Bloque B.
4. Si una prueba falla, decide si el fallo está en la prueba o en el código de producción. Si está en el código, corrígelo solo si la corrección es pequeña y está dentro de UC-01. Si no, **detente y repórtalo**. No relajes ninguna aserción.
5. Pasa a la siguiente clase.

**Orden:**

| Orden | Clase | Pruebas |
|---|---|---|
| 1 | `BoardDeletionIntegrationTest` | UC1-04, UC1-05, UC1-06 |
| 2 | `ColumnArchiveRestoreIntegrationTest` | UC1-07, UC1-08, UC1-09 |
| 3 | `BoardErrorContractIntegrationTest` (existente) | añade a UC1-12 el caso del tablero archivado |
| 4 | `BoardCoordinationIntegrationTest` | UC1-01, UC1-02, UC1-03 |

Detalles que se deben cumplir:

- **UC1-04:** lee la `version` de U0 y U1 antes y después del `DELETE` y comprueba que no cambia.
- **UC1-08:** usa `PUT /api/boards/{b}/columns/{c}/position` para mover C. Comprueba las posiciones de las columnas activas (B=0, C=1, A=2) y que las tareas de B tengan `archivedPosition = null`.
- **UC1-12, tablero archivado:** archiva el tablero con `POST /api/boards/{id}/archive?expectedVersion=…`. Después intenta archivar una columna como propietario: debe devolver 409 `BOARD_ARCHIVED`.
- **UC1-01 a UC1-03 (hilos):**
  - T1 se ejecuta en un hilo propio con `TransactionTemplate`, llama a `BoardChildAccessService.lockForWrite(...)` y espera en un `CountDownLatch`.
  - T2 es una petición MockMvc lanzada en otro hilo.
  - Todas las esperas (`await`, `Future.get`) tienen timeout. Un `finally` libera T1 siempre, aunque la prueba falle.
  - UC1-01: antes de liberar T1, comprueba en `pg_stat_activity` que hay una sesión con `wait_event_type = 'Lock'`.
  - UC1-02: el `GET` termina con 200 mientras T1 sigue reteniendo el lock.
  - UC1-03: no uses `SET LOCAL`. El `lock_timeout` de 5 s viene de la configuración. T1 retiene el lock al menos 8 s. T2 recibe 409 `RESOURCE_VERSION_CONFLICT` en un tiempo entre 4 y 8 s, y no persiste ningún cambio.

### ⛔ PARADA 2.A (solo si algo falla)

Si alguna clase falla dos veces seguidas después de corregirla, detente. Entrega: la clase, el método, la aserción que falla, la salida literal de Surefire y tu diagnóstico. Si todas pasan, continúa sin esperar.

---

## PASO 3 — Ejecución completa

1. Backend completo: Bloque A con el paso A.5 sustituido por
   ```powershell
   .\mvnw.cmd clean test "-Dspring.datasource.url=jdbc:postgresql://127.0.0.1:55432/kanban_test" "-Dspring.flyway.url=jdbc:postgresql://127.0.0.1:55432/kanban_test"
   ```
   Después, Bloque B.
2. Frontend, desde `C:\dev\kanban\frontend`: `npm test -- --no-watch`.
3. Si falla alguna prueba que ya existía antes de UC-01, no la cambies: repórtala con su salida.

---

## PASO 4 — Documentación

Actualiza la entrada de UC-01 en `docs/PROJECT_STATUS.md` con:
- los comandos, la fecha y el resultado de cada suite (ejecutadas, superadas, fallidas, omitidas);
- las pruebas eliminadas y su sustituta;
- el estado: **implementada y probada, pendiente de revisión, no validada**.

No modifiques la ADR, la auditoría ni los prompts.

---

## ⛔ PARADA FINAL — Informe

1. Qué hiciste en el Paso 1 y por qué.
2. Tabla UC1-01 a UC1-13: clase, método y resultado de la última ejecución.
3. Las líneas `Tests run` de cada clase y el resumen final de Maven, literales.
4. El resumen de Vitest, literal.
5. La salida del Bloque B de la última ejecución.
6. Cualquier cambio en código de producción hecho en esta unidad: archivo, método y motivo.
7. `git status --short` y `git branch --show-current`.
8. Desviaciones respecto a este prompt.

Después detente. No hagas commit.

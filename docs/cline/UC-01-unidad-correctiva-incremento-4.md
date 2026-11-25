# UC-01 — Unidad correctiva previa al Bloque 2 del Incremento 4

Versión 3 (25/11/2026). Sustituye a las versiones 1 y 2.

Vas a implementar la unidad correctiva UC-01 del proyecto Kanban en `C:\dev\kanban`. Sigue estas instrucciones al pie de la letra y en el orden indicado. El trabajo tiene **puntos de parada obligatorios (⛔)**: al llegar a uno, entrega lo que se pide y espera la autorización del Product Owner. No sigas por tu cuenta.

## Estado actual (léelo antes de empezar)

- La rama `fix/uc-01-coordinacion-tablero` existe, creada desde `029911f`, sin commits. No la recrees ni la cambies.
- El intento 1 de la Fase 1 creó `backend/src/test/java/com/kanban/boards/BoardReadHttpIntegrationTest.java`. No reprodujo H1: el contexto de Spring no arrancó porque PostgreSQL rechazó la autenticación del usuario `kanban` en `kanban_test` (SQLSTATE 28P01). El fallo es del entorno de ejecución, no del código.
- En el intento 1 no se modificó `backend/src/main`. Comprobado en solo lectura: `kanban_test` no tiene usuarios `read-*` ni tableros de diagnóstico.
- Por eso la Fase 1 se repite en un PostgreSQL temporal aislado (Fase 0) y añade un diagnóstico de configuración (Fase 1, paso 3).

## Reglas generales

1. Lee estos documentos antes de empezar:
   - `docs/PROJECT_STATUS.md`
   - `docs/ADR-001-coordinacion-por-tablero.md`: está aprobada y es la autoridad de esta unidad.
   - `docs/AUDITORIA-2026-11-24.md`: los identificadores H1, H2… de este prompt remiten a sus hallazgos. Los que este prompt ejecuta son H1 a H4, H8, H9, H12, H14, H16 y H18; H19 queda fuera de esta unidad.
   - `docs/regression-validation-november-2026.md`, §3 y §4: protocolo de entorno de prueba.
   - `.clinerules/project-continuity.md`
2. Autoridad, de mayor a menor: ADR-001 → este prompt → especificación funcional v0.4 → Rev18 (en lo que la ADR-001 no sustituye).
3. Si encuentras una contradicción entre estas fuentes, o una situación que este prompt no resuelve, **detente y repórtala** con tu propuesta. No decidas tú.
4. No implementes nada fuera de este prompt (incluido H19, la corrección del README, que queda para otra unidad):
   - ni operaciones nuevas de tareas (crear, editar, mover, archivar o restaurar tareas individuales);
   - ni WebSocket;
   - ni Testcontainers o CI;
   - ni refactorizaciones no pedidas;
   - ni cambios en el frontend, salvo el de §2.3.
5. No crees migraciones Flyway ni modifiques las existentes (V1–V9). Si crees que hace falta una, detente y repórtalo.
6. **No hagas commit, push, merge ni rebase.** No descartes ni reviertas cambios locales. En particular, conserva `backend/src/main/java/com/kanban/boards/entity/BoardMemberId.java` y `backend/src/test/resources/application-diag-auth.yml`.
7. **Las pruebas de backend se ejecutan solo en el contenedor temporal de la Fase 0.** No uses `kanban-postgres`, ni las bases `kanban`, `kanban_auth_diag` o `kanban_test` del contenedor persistente, ni sus volúmenes. No ejecutes `docker prune`, `docker system prune`, `docker volume prune` ni `docker compose down`.
8. No escribas contraseñas ni valores de variables de entorno en pantalla, en logs ni en el informe.
9. Implementar no es validar. No marques nada como validado ni consolidado.

## Contexto, para que entiendas el porqué

La auditoría del 24/11/2026 detectó estos problemas:

- **H1.** Las lecturas de columnas, swimlanes y tareas ejecutan `SELECT … FOR SHARE` dentro de transacciones `@Transactional(readOnly = true)`. PostgreSQL rechaza esa sentencia en una transacción de solo lectura. Las pruebas actuales no lo detectan porque son `@Transactional`.
- **H2.** Eliminar un swimlane intercala sus tareas con las de «Sin asignar», en vez de añadirlas al final.
- **H3.** Archivar una columna no guarda `archived_position` ni pone `position = NULL`.
- **H4.** Los conflictos de versión, de lock y de integridad acaban en 500 o `INTERNAL_ERROR`.
- **H8.** Restaurar una columna puede dejar posiciones de columna duplicadas.
- **H9.** Las eliminaciones destructivas no están protegidas.

El Product Owner ha aprobado la ADR-001 con estas decisiones:

- **D1.** Toda escritura en un tablero toma `board_coordination FOR UPDATE` como primera sentencia de su transacción, y después no adquiere más locks de fila. Las lecturas no bloquean. Se configura `lock_timeout` de 5 s.
- **D2.** `Task.position` queda fuera del bloqueo optimista.
- **D3.** Nuevo código de error `TASK_NOT_FOUND`.
- **D4.** Eliminar una columna o un swimlane exige `expectedTaskCount`.
- **D6.** Una columna restaurada vuelve al **principio** del tablero.

---

## FASE 0 — Entorno de pruebas aislado

**Por qué:** `kanban_test` es la base persistente y compartida del proyecto, y ya contiene datos de ejecuciones anteriores. La validación de noviembre usó un PostgreSQL 16 temporal en el puerto 55432 y lo eliminó al terminar. Seguimos ese mismo protocolo: así no dependemos de las credenciales de la base persistente y no tocamos `kanban-postgres`.

**Recursos que creas, y solo estos:** contenedor `kanban-uc01-pg`, volumen `kanban-uc01-pgdata`, puerto `127.0.0.1:55432`. Ambos llevan la etiqueta `kanban.uc01=true`, y la limpieza borra solo recursos con esa etiqueta.

**Bloque A — crear el entorno y ejecutar la prueba.** Ejecútalo como **un único bloque de PowerShell**, desde `C:\dev\kanban`. La contraseña temporal solo existe durante esa sesión. Si una comprobación falla, el bloque se detiene y muestra `DETENIDO` con el motivo, y no sigue con las líneas siguientes.

```powershell
try {
    Set-Location C:\dev\kanban

    # A.1 Comprobar que los recursos temporales están libres
    $names = docker ps -a --format "{{.Names}}"
    $volumes = docker volume ls -q
    if ($names -contains 'kanban-uc01-pg' -or $volumes -contains 'kanban-uc01-pgdata') { throw 'ya existen recursos temporales; ejecuta solo el Bloque B' }
    if (Get-NetTCPConnection -LocalPort 55432 -State Listen -ErrorAction SilentlyContinue) { throw 'el puerto 55432 está ocupado' }

    # A.2 Crear el volumen y el contenedor temporales, con etiqueta
    $pw = [guid]::NewGuid().ToString('N')
    docker volume create --label kanban.uc01=true kanban-uc01-pgdata
    if ($LASTEXITCODE -ne 0) { throw 'docker volume create ha fallado' }
    docker run -d --name kanban-uc01-pg --label kanban.uc01=true -e POSTGRES_DB=kanban_test -e POSTGRES_USER=kanban_uc01 -e "POSTGRES_PASSWORD=$pw" -p 127.0.0.1:55432:5432 -v kanban-uc01-pgdata:/var/lib/postgresql/data postgres:16
    if ($LASTEXITCODE -ne 0) { throw 'docker run ha fallado' }

    # A.3 Esperar al servidor definitivo. La imagen arranca antes un servidor temporal,
    # así que el mensaje de listo aparece dos veces: hay que contar las dos.
    $count = 0
    for ($i = 0; $i -lt 45; $i++) {
        $count = @(docker logs kanban-uc01-pg 2>&1 | Select-String -Pattern 'database system is ready to accept connections').Count
        if ($count -ge 2) { break }
        Start-Sleep -Seconds 2
    }
    Write-Output "A.3: líneas 'ready' = $count"
    if ($count -lt 2) { throw 'PostgreSQL no llegó a estar listo' }
    Start-Sleep -Seconds 2

    # A.4 Variables de esta sesión (no uses .env ni el DB_PASSWORD de otras sesiones)
    . .\dev-env.ps1
    $env:DB_HOST = '127.0.0.1'
    $env:DB_PORT = '55432'
    $env:DB_NAME = 'kanban_test'
    $env:DB_USER = 'kanban_uc01'
    $env:DB_PASSWORD = $pw
    $env:SPRING_DATASOURCE_URL = 'jdbc:postgresql://127.0.0.1:55432/kanban_test'
    $env:SPRING_FLYWAY_URL = 'jdbc:postgresql://127.0.0.1:55432/kanban_test'
    $env:ADMIN_USERNAME = 'uc01admin'
    $env:ADMIN_PASSWORD = $pw
    $env:ADMIN_EMAIL = 'uc01admin@test.local'
    java -version

    # A.5 Prueba de diagnóstico (Fase 1). Las propiedades -D también apuntan al puerto temporal.
    Set-Location C:\dev\kanban\backend
    .\mvnw.cmd test -Dtest=BoardReadHttpIntegrationTest "-Dspring.datasource.url=jdbc:postgresql://127.0.0.1:55432/kanban_test" "-Dspring.flyway.url=jdbc:postgresql://127.0.0.1:55432/kanban_test"

    # A.6 Comprobación de aislamiento: deben existir 9 migraciones en el contenedor temporal.
    docker exec kanban-uc01-pg psql -U kanban_uc01 -d kanban_test -tAc "select count(*) from flyway_schema_history where success"
}
catch {
    Write-Output ('DETENIDO: ' + $_.Exception.Message)
}
```

**Bloque B — limpieza.** Ejecútalo como bloque separado, al terminar **siempre**: también si la prueba ha fallado o si el Bloque A se ha detenido. Solo borra recursos con la etiqueta `kanban.uc01=true`.

```powershell
Set-Location C:\dev\kanban
$containers = @(docker ps -aq --filter 'label=kanban.uc01=true')
if ($containers.Count -gt 0) { docker rm -f -v $containers }
$volumes = @(docker volume ls -q --filter 'label=kanban.uc01=true')
if ($volumes.Count -gt 0) { docker volume rm $volumes }
Remove-Item Env:DB_HOST, Env:DB_PORT, Env:DB_NAME, Env:DB_USER, Env:DB_PASSWORD, Env:SPRING_DATASOURCE_URL, Env:SPRING_FLYWAY_URL, Env:ADMIN_USERNAME, Env:ADMIN_PASSWORD, Env:ADMIN_EMAIL -ErrorAction SilentlyContinue
Write-Output '--- verificación ---'
docker ps -a --filter 'label=kanban.uc01=true' --format '{{.Names}}'
docker volume ls -q --filter 'label=kanban.uc01=true'
docker ps --format '{{.Names}} {{.Status}}'
```

Resultado esperado de la verificación: después de `--- verificación ---`, las dos primeras comprobaciones no muestran nada, y la última lista `kanban-postgres` y `kanban-sonarqube` con su estado, sin cambios. Si no es así, repórtalo de inmediato.

Usa este mismo protocolo (Bloque A y Bloque B) en cada ejecución de backend de las fases siguientes.

---

## FASE 1 — Reproducción de H1 (reintento y diagnóstico)

1. Antes de nada, guarda la salida de `git status --short -- backend/src/main` como línea base. Después ejecuta el Bloque A completo. **No recrees la clase de prueba**: ya existe y compila.
2. **No añadas `@AutoConfigureMockMvc`.** En este proyecto (Spring Boot 4.1.2) no está disponible en el paquete `org.springframework.boot.test.autoconfigure.web.servlet`, como mostró el error de compilación del intento 1. Mantén `MockMvcBuilders.webAppContextSetup(...).apply(springSecurity())`, el patrón de `UserControllerAuthTest`.
3. **Diagnóstico de configuración.** Añade a `BoardReadHttpIntegrationTest` este método, que solo imprime líneas `DIAG` y no hace aserciones. Ejecútalo con las demás pruebas:
   ```java
   @Autowired private org.springframework.core.env.Environment environment;

   @Test
   void diagnosticoConfiguracionEfectiva() throws Exception {
       System.out.println("DIAG application.yml=" + new org.springframework.core.io.ClassPathResource("application.yml").getURL());
       System.out.println("DIAG spring.jpa.open-in-view=" + environment.getProperty("spring.jpa.open-in-view"));
       System.out.println("DIAG spring.jpa.hibernate.ddl-auto=" + environment.getProperty("spring.jpa.hibernate.ddl-auto"));
       System.out.println("DIAG spring.datasource.url=" + environment.getProperty("spring.datasource.url"));
       System.out.println("DIAG connection-init-sql=" + environment.getProperty("spring.datasource.hikari.connection-init-sql"));
   }
   ```
   Lo borrarás al empezar la Fase 2.
4. No modifiques el comando de A.5.
5. Ejecuta el Bloque B.

### Cómo interpretar el resultado

- Si la aserción del propietario falla y el log del servidor contiene `cannot execute SELECT FOR SHARE in a read-only transaction` (SQLSTATE 25006), **H1 queda reproducido**. Repórtalo tal cual. Se espera que las tres pruebas de lectura fallen igual, porque `lockAndAuthorize` toma el lock antes de comprobar la pertenencia. Repórtalo también.
- Si una prueba **pasa**, dilo explícitamente. Significaría que H1 no se reproduce con esta configuración. No cambies código y detente.
- Si falla por otra causa (contenedor, Java, configuración), no cambies código. Repórtalo con el error literal.
- El diagnóstico del paso 3 se reporta siempre que el contexto arranque. Si el contexto no arranca, dilo: el diagnóstico no se habrá ejecutado.
- Si `DIAG application.yml` apunta a `test-classes` y `DIAG spring.jpa.open-in-view` sale `null`, H16 queda confirmado: las pruebas no usan la configuración de producción.

### ⛔ PARADA 1 — Informe

Entrega, sin contraseñas ni valores de variables:

1. `git branch --show-current` y la salida de `git status --short -- backend/src/main` tomada al inicio de la Fase 1 (línea base) y al final. Deben ser idénticas: la Fase 1 no toca `backend/src/main`.
2. La primera línea de `java -version`.
3. La línea `A.3: líneas 'ready' = …`.
4. `Tests run`, `Failures` y `Errors` de la ejecución.
5. Para cada método de prueba: si pasó o falló. Si falló, la primera aserción que falló, con el código HTTP recibido y el campo `code` del cuerpo, si lo hay.
6. Las líneas `DIAG`, literales.
7. Las líneas literales, máximo 10, que contengan `25006`, `read-only transaction` o `SQLSTATE`, y el fichero de donde las has sacado. Si no aparece ninguna, dilo.
8. La salida completa del Bloque B.
9. Cualquier desviación respecto a estas instrucciones.

Después detente. No hagas commit. No modifiques `backend/src/main`.

---

## FASE 2 — Implementación

**Solo se inicia cuando el Product Owner autorice tras la PARADA 1.**

### 2.0 Preparación de las pruebas (H16)

Antes de empezar, comprueba en tu informe de la PARADA 1 que `DIAG spring.jpa.open-in-view` salió `null` y que `DIAG application.yml` apunta a `test-classes`. Si no es así, no ejecutes los pasos de esta sección: repórtalo y detente.

Paso 1. Borra el método `diagnosticoConfiguracionEfectiva` y el campo `environment` de `BoardReadHttpIntegrationTest`.

Paso 2. Edita solo `backend/src/test/resources/application.yml`, en su segundo documento (el que tiene `on-profile: test`). Ese archivo sustituye al principal en las pruebas, por eso hoy `open-in-view`, `ddl-auto` y el `lock_timeout` de producción no se aplican. Añade bajo `spring:`, al mismo nivel que `datasource:` y `flyway:`, este bloque:

```yaml
  jpa:
    open-in-view: false
    hibernate:
      ddl-auto: validate
```

Añade dentro de `datasource:`, al final de ese bloque, este otro:

```yaml
    hikari:
      connection-init-sql: "SET lock_timeout = '5s'"
```

No añadas nada más ni cambies las claves existentes. Si el contexto no arranca por `ddl-auto: validate`, **detente y repórtalo** con el error literal; no modifiques entidades, migraciones ni la validación. Si una prueba que ya existía falla solo por `open-in-view: false` (por ejemplo, `LazyInitializationException`), repórtala con el error y no la relajes.

Paso 3. En `backend/src/main/resources/application.yml`, dentro del bloque `hikari:` que ya existe bajo `spring.datasource`, añade esta línea con la misma indentación que `pool-name` (seis espacios), para que el arranque normal tenga el mismo `lock_timeout`:

```yaml
      connection-init-sql: "SET lock_timeout = '5s'"
```

### 2.1 Coordinación por tablero (D1; H1, H12, H14)

En `BoardChildAccessService`:
- Elimina las dos sobrecargas de `lockAndAuthorize` y crea en su lugar:
  - **`Board authorizeRead(UUID boardId, UserDetails principal)`.** No toma ningún lock. Carga el tablero; si no existe, o si el usuario no es miembro ni ADMIN, devuelve 404 `BOARD_NOT_FOUND`. Admite tableros archivados.
  - **`Board lockForWrite(UUID boardId, UserDetails principal)`.** Su **primera** sentencia SQL es `board_coordination FOR UPDATE` (404 `BOARD_NOT_FOUND` si no existe). Después comprueba, por este orden:
    1. si el usuario no es miembro ni ADMIN, 404 `BOARD_NOT_FOUND`;
    2. si no es USER propietario (esto incluye al ADMIN), 403 `INSUFFICIENT_PERMISSIONS`;
    3. si el tablero está archivado, 409 `BOARD_ARCHIVED`.
  - **`void finishWrite(Board board)`.** Ejecuta `entityManager.flush()`, luego `boardRepository.touchUpdatedAt(board.getId())`, y asigna el resultado con `board.setUpdatedAt(...)`.
  - **`boolean isReadOnly(UserDetails principal)`.** Misma lógica que el `isReadOnly` actual de `ColumnService`.
- Elimina `CoordinationLock.java` y `BoardCoordinationRepository.findByBoardIdForShare`.
- Renombra o elimina los métodos de repositorio cuyo nombre contenga `ForUpdate` o `ForShare` (por ejemplo, `findByIdAndBoardIdForUpdate`). Se conserva `BoardCoordinationRepository.findByBoardIdForUpdate`, que es el único lock de coordinación.

**Trampa a evitar:** `ColumnService`, `SwimlaneService` y `TaskService` están anotados con `@Transactional(readOnly = true)` a nivel de clase. Cada método de escritura, también los nuevos, debe llevar su propia anotación `@Transactional` sin `readOnly`. Si no, `lockForWrite` se ejecuta dentro de una transacción de solo lectura y falla.

En `BoardService`:
- `lockForModification` mantiene `coordination FOR UPDATE` y carga el tablero con `boardRepository.findById`.
- Elimina `BoardRepository.findByIdForUpdate`.
- La comprobación de rol sigue antes del lock, como ahora.

En `ColumnService`, `SwimlaneService` y `TaskService`:
- Las lecturas (`list`, `get`) llaman a `authorizeRead`.
- Las escrituras llaman primero a `lockForWrite` y terminan con `finishWrite`.
- Elimina los métodos `finish(...)` privados y los cálculos de `readOnly` duplicados; usa `access.isReadOnly`.

En los repositorios de `com.kanban.boards.repository`:
- Elimina todas las consultas con `for update` o `for share` y todos los `@Lock(PESSIMISTIC_*)`, **excepto** `BoardCoordinationRepository.findByBoardIdForUpdate`.
- Donde los servicios todavía necesiten esos datos, sustitúyelas por consultas normales con el mismo filtro y la misma ordenación.
- Elimina los métodos que queden sin uso.

### 2.2 Traducción de excepciones (H4, H18)

En `GlobalExceptionHandler`:
- `ObjectOptimisticLockingFailureException` y `jakarta.persistence.OptimisticLockException` → 409 `RESOURCE_VERSION_CONFLICT`.
- `PessimisticLockingFailureException`, que incluye `CannotAcquireLockException` (SQLSTATE `55P03` por `lock_timeout` y `40P01` por deadlock) → 409 `RESOURCE_VERSION_CONFLICT`, con log `WARN`.
- `jakarta.persistence.PessimisticLockException` y `jakarta.persistence.LockTimeoutException` → 409 `RESOURCE_VERSION_CONFLICT`, con log `WARN`. Pueden llegar sin traducir a Spring desde `entityManager.flush()`, así que el punto anterior no basta.
- En `DataIntegrityViolationException`, identifica la restricción por su **nombre**: recorre la cadena de causas hasta `org.hibernate.exception.ConstraintViolationException` y usa `getConstraintName()`. No compares el texto del mensaje.
  - `ux_task_active_code` → 409 `TASK_CODE_ALREADY_EXISTS`.
  - `ux_task_active_position` → 500 `INTERNAL_ERROR`, con log `ERROR`. Con todas las escrituras serializadas por `board_coordination`, esta violación solo puede deberse a un defecto del servicio. Responder 409 haría que el cliente recargara y reintentara sin que nada cambiara.
  - Las restricciones de `app_user` (nombre de usuario y email) y cualquier otra restricción mantienen su comportamiento actual. Si cambias la forma de detectarlas, verifica que sus pruebas siguen pasando.
- Errores de entrada de Spring MVC (H18). Según el código actual, caen en el manejador genérico y devuelven 500. Deben devolver 400 `VALIDATION_ERROR`:
  - `MissingServletRequestParameterException`;
  - `MethodArgumentTypeMismatchException`;
  - `HttpMessageNotReadableException`.

  UC1-13 lo verifica.
- Para los errores de lock, el mensaje de 409 es el texto existente de `RESOURCE_VERSION_CONFLICT`. No añadas códigos nuevos. Si crees que un `lock_timeout` necesita otro mensaje para el usuario, repórtalo en el informe.

### 2.3 `TASK_NOT_FOUND` (D3)

- Añade `TASK_NOT_FOUND` a `ErrorCode`, y en `GlobalExceptionHandler.messageFor` el mensaje «La tarea no existe o no está disponible.».
- Añade la misma entrada en `fallbackForCode` de `frontend/src/app/core/services/api-error.service.ts`.
- `TaskService` devuelve 404 `TASK_NOT_FOUND` cuando la tarea no existe, es de otro tablero o está en el estado contrario al pedido (archivada pedida como activa, o al revés).

### 2.4 `position` fuera del bloqueo optimista (D2)

- Anota `Task.position` con `@OptimisticLock(excluded = true)`, igual que `Board.updatedAt`.
- No excluyas `archivedPosition`.

### 2.5 Archivar columna (H3, H8)

En `ColumnService.archive`, después de `lockForWrite`, de comprobar `expectedVersion` y de comprobar que la columna está activa:
1. A cada tarea **activa** de la columna: `archivedPosition = position`, `archivedAt = now`, `archiveOrigin = COLUMN`, `position = null`. No toques las tareas que ya estaban archivadas.
2. `column.archivedAt = now`.
3. Renumera las columnas que siguen activas a `0..n-1`, conservando su orden por `(position, id)`.
4. `finishWrite`.

### 2.6 Restaurar columna (H3, H8, D6)

En `ColumnService.restore`, después de `lockForWrite`, de comprobar `expectedVersion` y de comprobar que la columna está archivada:

**Valida primero el conjunto completo, sin modificar nada:**
1. `toRestore` = las tareas de la columna con `archiveOrigin = COLUMN`.
2. Código: compara `lower(trim(code))` de `toRestore` con las tareas activas de **todo el tablero**. Si hay coincidencias, devuelve 409 `TASK_CODE_ALREADY_EXISTS` con la lista de códigos en conflicto, como hoy.
3. WIP:
   - STRICT, con límite y `activas_en_columna + toRestore.size() > límite` → 409 `WIP_LIMIT_EXCEEDED`.
   - FLEXIBLE → aviso en la respuesta, como hoy.

**Después aplica los cambios:**

4. **La columna restaurada va al principio (D6).** Pon `column.archivedAt = null` y construye la lista `[columna restaurada] + columnas activas actuales ordenadas por (position, id)`. Asigna `position = 0..n-1` según esa lista. Las posiciones de columna no tienen índice único, así que no hacen falta posiciones temporales.
5. Agrupa `toRestore` por `swimlaneId`, tratando `null` como un grupo más. Dentro de cada grupo, ordena por `(archivedPosition, id)` y asigna `position = 0..n-1`. Limpia `archivedAt`, `archiveOrigin` y `archivedPosition`. Si `archivedPosition` es nulo (datos archivados con el código anterior a UC-01), usa `position` como `archivedPosition` y repórtalo.
6. Si la columna tuviera tareas activas (no debería ocurrir: una columna archivada no puede tener tareas activas), coloca las restauradas detrás de ellas en su grupo. Usa posiciones temporales negativas (`-1, -2, …`) y un `flush` intermedio antes de asignar las definitivas, para no chocar con `ux_task_active_position`. Indícalo en el informe si llegas a necesitarlo.
7. `finishWrite`.

### 2.7 Eliminar swimlane (H2, D4)

El endpoint pasa a ser `DELETE /api/boards/{boardId}/swimlanes/{swimlaneId}?expectedTaskCount=N`. El parámetro es obligatorio (`@RequestParam long expectedTaskCount`).

Después de `lockForWrite`:
1. Valida `expectedTaskCount >= 0`. Si no se cumple, `KanbanException.badRequest(ErrorCode.VALIDATION_ERROR)`.
2. Carga el swimlane del tablero. Si no existe, 404 `SWIMLANE_NOT_FOUND`.
3. Cuenta las tareas con ese `swimlaneId`, activas y archivadas. Si el número es distinto de `N`, 409 `RESOURCE_VERSION_CONFLICT`, sin cambios.
4. Por cada columna que tenga tareas activas del swimlane:
   - `prefijo` = las tareas activas con `swimlaneId = null`, ordenadas por `(position, id)`;
   - `sufijo` = las tareas activas del swimlane, ordenadas por `(position, id)`;
   - `lista = prefijo + sufijo`. **Concatena, no intercales.**
5. Por columna, asigna `-1, -2, …` a toda la `lista` y haz `flush`. Luego aplica `clearSwimlane()` a las tareas del sufijo, asigna `0..n-1` en el orden de la `lista` y haz `flush`.
6. A las tareas **archivadas** del swimlane solo les cambias el `swimlaneId` a null. Mantienen `position = null`, `archivedPosition`, `archivedAt` y `archiveOrigin`.
7. Elimina el swimlane y renumera los swimlanes restantes a `0..n-1`, en el orden `(position, id)`.
8. `finishWrite`.

Añade a `SwimlaneResponse` el campo `long taskCount`: tareas activas más archivadas del swimlane. En el listado, calcúlalo con **una única consulta agregada por tablero** (`group by swimlane_id`), no con una consulta por swimlane.

### 2.8 Eliminar columna (D4, H9)

El endpoint pasa a ser `DELETE /api/boards/{boardId}/columns/{columnId}?expectedTaskCount=N`. El parámetro es obligatorio (`@RequestParam long expectedTaskCount`).

Después de `lockForWrite`:
1. Valida `expectedTaskCount >= 0`. Si no se cumple, `KanbanException.badRequest(ErrorCode.VALIDATION_ERROR)`.
2. Carga la columna del tablero. Si no existe, 404 `COLUMN_NOT_FOUND`.
3. Cuenta todas sus tareas, activas y archivadas. Si el número es distinto de `N`, 409 `RESOURCE_VERSION_CONFLICT`, sin cambios.
4. Elimina las tareas y la columna.
5. Si la columna estaba activa, renumera las columnas activas restantes a `0..n-1`.
6. `finishWrite`.

Añade a `ColumnResponse` el campo `long totalTaskCount`: tareas activas más archivadas. En el listado, calcúlalo con **una única consulta agregada por tablero**.

### 2.9 Lo que no puedes cambiar

- Rutas, cuerpos y códigos HTTP existentes. Solo se permiten estos cambios: el parámetro `expectedTaskCount` en los dos `DELETE`; los campos `taskCount` y `totalTaskCount`; el código `TASK_NOT_FOUND`; y los 400 `VALIDATION_ERROR` para entradas malformadas.
- Reglas de autorización: el ADMIN solo lee, el USER no miembro recibe 404 y el USER propietario puede escribir.
- Migraciones.

---

## FASE 3 — Pruebas

Ninguna prueba nueva lleva `@Transactional`, salvo que se indique lo contrario. Todas siguen las reglas de datos de la Fase 1: identificadores únicos, datos confirmados con `TransactionTemplate` y limpieza en `@AfterEach`. Las pruebas de concurrencia usan barreras (`CountDownLatch`) y timeouts finitos. Ninguna prueba puede quedarse colgada.

**Regla de peticiones:** las peticiones que modifican (`POST`, `PUT`, `DELETE`) llevan `.with(csrf())`, como en las pruebas existentes. Sin él, Spring Security responde 403 antes de llegar al controlador.

| Id | Escenario | Comprobación |
|---|---|---|
| UC1-01 | Dos escrituras en el mismo tablero | T1 abre una transacción, llama a `lockForWrite` y espera en una barrera. T2 lanza `PUT /columns/{id}` (renombrar). Verifica en `pg_stat_activity`/`pg_locks` que T2 está esperando un lock. Libera T1: T2 termina con 200. |
| UC1-02 | Lectura con una escritura abierta | Con T1 reteniendo `lockForWrite`, `GET /columns` devuelve 200 **antes** de liberar T1. |
| UC1-03 | `lock_timeout` | T1 retiene el lock más de 5 s (mantén la barrera al menos 6 s). T2 escribe en el mismo tablero y recibe 409 `RESOURCE_VERSION_CONFLICT` cuando expira el `lock_timeout` (unos 5 s). Nada queda persistido. Registra el tiempo de espera. |
| UC1-04 | Eliminar swimlane: concatenación | Una columna con U0 y U1 sin asignar, y S0 y S1 en el swimlane. Resultado esperado: U0=0, U1=1, S0=2, S1=3, todas con `swimlaneId = null`. Las versiones de U0 y U1 **no cambian** (D2). |
| UC1-05 | Eliminar swimlane con tareas archivadas | Las archivadas quedan con `swimlaneId = null`, `position = null` y conservan su `archivedPosition`. |
| UC1-06 | `expectedTaskCount` incorrecto | Para columna y para swimlane: 409 `RESOURCE_VERSION_CONFLICT` y no se borra nada. Con el valor correcto: 204. |
| UC1-07 | Archivar columna | Las tareas activas quedan con `position = null`, `archivedPosition` igual a la posición anterior y `archiveOrigin = COLUMN`. Las archivadas individualmente no cambian. Las columnas activas restantes quedan en `0..n-1`. |
| UC1-08 | Reproducción de H8 | Columnas A, B, C. Archiva B, mueve C a la posición 0 con `PUT /columns/{id}/position` y restaura B. Resultado esperado: B=0, C=1, A=2; las posiciones son únicas y consecutivas. Las tareas de B recuperan su orden dentro de cada grupo y su `archivedPosition` queda a null. |
| UC1-09 | Restaurar columna rechazada | Dos casos: STRICT por encima del límite, y código duplicado. Ambos devuelven 409 con el código correcto, y ni la columna ni sus tareas cambian. |
| UC1-10 | Traducción de excepciones | Prueba unitaria de `GlobalExceptionHandler` con excepciones construidas. Esperado: `ObjectOptimisticLockingFailureException` → 409 `RESOURCE_VERSION_CONFLICT`; `CannotAcquireLockException` → 409 `RESOURCE_VERSION_CONFLICT`; `jakarta.persistence.LockTimeoutException` → 409 `RESOURCE_VERSION_CONFLICT`; `DataIntegrityViolationException` con un `org.hibernate.exception.ConstraintViolationException` cuyo nombre de restricción es `ux_task_active_code` → 409 `TASK_CODE_ALREADY_EXISTS`; la misma con `ux_task_active_position` → 500 `INTERNAL_ERROR`. Comprueba el HTTP y el `code` de cada caso. |
| UC1-11 | `TASK_NOT_FOUND` | Detalle de una tarea inexistente, de otro tablero y archivada pedida como activa: las tres devuelven 404 `TASK_NOT_FOUND`. |
| UC1-12 | Escrituras no permitidas | Escritura del ADMIN: 403 `INSUFFICIENT_PERMISSIONS`. De un USER no miembro: 404 `BOARD_NOT_FOUND`. Sobre un tablero archivado: 409 `BOARD_ARCHIVED`. |
| UC1-13 | Entradas malformadas | `DELETE /columns/{id}` sin `expectedTaskCount` → 400 `VALIDATION_ERROR`. `DELETE /swimlanes/{id}?expectedTaskCount=abc` → 400 `VALIDATION_ERROR`. `POST /columns/{id}/archive` sin `expectedVersion` → 400 `VALIDATION_ERROR`. Ninguna de estas peticiones modifica datos. |

Además:
- `BoardReadHttpIntegrationTest`, de la Fase 1, ahora debe pasar, sin el método de diagnóstico.
- En `BoardConcurrencyIntegrationTest`, elimina los casos que verifican el protocolo antiguo: FOR SHARE frente a FOR UPDATE, orden UUID de `BoardColumn` y dos WIP serializados por columna. Quedan sustituidos por UC1-01 a UC1-03.
- Adapta las pruebas existentes que usen métodos de repositorio eliminados o llamen a `DELETE` sin `expectedTaskCount`. **No debilites ninguna aserción.** Si una deja de tener sentido, elimínala y justifícalo en el informe.

**Ejecución de las suites:**
- Backend: Bloque A, con el paso A.5 sustituido por `.\mvnw.cmd clean test "-Dspring.datasource.url=jdbc:postgresql://127.0.0.1:55432/kanban_test" "-Dspring.flyway.url=jdbc:postgresql://127.0.0.1:55432/kanban_test"`. Después, Bloque B.
- Frontend, desde `C:\dev\kanban\frontend`: `npm test -- --no-watch`. No necesita base de datos.

Si algo falla, no relajes la prueba ni cambies el comportamiento pedido para que pase. Corrige el código si el fallo es tuyo; si no, repórtalo.

---

## FASE 4 — Documentación e informe

1. Actualiza `docs/PROJECT_STATUS.md` según `.clinerules/project-continuity.md`. Incluye:
   - el estado real: UC-01 implementada y pendiente de revisión, no validada;
   - las pruebas ejecutadas, con comando, fecha y resultados;
   - el entorno usado (contenedor temporal) y la salida de la limpieza;
   - el resultado del diagnóstico de la Fase 1 y el tratamiento de H16 (§2.0);
   - las desviaciones encontradas;
   - el estado de Git: rama, sin commit.
2. No modifiques Rev18, la ADR-001, la auditoría ni este prompt.
3. Ejecuta y guarda la salida de esta comprobación. Busca en el árbol de trabajo, para que incluya los archivos nuevos que todavía no están en Git (por eso no sirve `git grep`):
   ```powershell
   Get-ChildItem -Path C:\dev\kanban\backend\src\main\java\com\kanban\boards -Recurse -Filter *.java | Select-String -Pattern 'for update|for share|PESSIMISTIC' -CaseSensitive:$false
   ```
   Solo debe aparecer `BoardCoordinationRepository.java`, en la línea de `findByBoardIdForUpdate`.

### ⛔ PARADA 2 — Informe final

Entrega este informe y detente. No hagas commit.

1. **Archivos:** cada archivo creado, modificado o eliminado, con una línea de explicación.
2. **Resultado de la Fase 1:** el error literal de cada intento, y las líneas `DIAG`.
3. **Decisiones tomadas por ti:** qué decidiste y por qué. Si alguna afecta al comportamiento funcional, márcala como tal.
4. **Desviaciones y contradicciones:** dónde te apartaste del prompt y por qué.
5. **Pruebas eliminadas o sustituidas:** cuál, y qué prueba la sustituye.
6. **Ejecuciones:** comando, fecha, pruebas ejecutadas, superadas, fallidas y omitidas de cada suite, y la salida de cualquier fallo.
7. **Limpieza:** la salida del Bloque B de la última ejecución.
8. **Comprobación de locks:** la salida literal del `Select-String` de la Fase 4.
9. **Estado de Git:** `git status` y `git branch --show-current`.
10. **Riesgos y temas abiertos.**

## Criterios de aceptación (se comprobarán en la revisión)

1. Ningún repositorio de boards contiene `for update`, `for share` ni `@Lock(PESSIMISTIC_*)`, salvo `BoardCoordinationRepository.findByBoardIdForUpdate`.
2. Todo método de escritura de `ColumnService` y `SwimlaneService` empieza por `lockForWrite` y lleva `@Transactional` sin `readOnly`. En `BoardService`, la comprobación de rol va seguida de `lockForModification`. Ningún método `readOnly = true` toma locks.
3. `BoardReadHttpIntegrationTest` y UC1-01 a UC1-13 existen y pasan. El método de diagnóstico ha sido eliminado. Las suites completas de backend y frontend están en verde, con la salida real en el informe.
4. Los contratos REST solo cambian en lo enumerado en §2.9.
5. No hay migraciones nuevas, ni cambios fuera de alcance, ni commits.
6. Cada ejecución de backend se hizo en el contenedor temporal de la Fase 0, y el informe incluye la salida del Bloque B de la última ejecución.

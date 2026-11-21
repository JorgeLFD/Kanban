# Validación de regresión — noviembre de 2026

## 1. Identificación de la ejecución

- **Fecha de ejecución:** 21/11/2026, aproximadamente entre las 05:06 y las 05:07 (hora local, `+01:00).
- **Rama:** `master`.
- **HEAD:** `c909c3128fc3cf93db9fed39f6be987bbd909aec`.
- **Estado del árbol:** sucio antes de la ejecución, con cambios locales versionados y no versionados preexistentes.
- **Código probado:** el estado completo del árbol de trabajo en el momento de la ejecución, incluyendo los cambios locales no committeados.
- **Cambios realizados durante esta validación:** únicamente este informe Markdown. No se modificaron código de producción, tests, migraciones ni configuraciones permanentes.

## 2. Versiones

- Java: `25.0.5.0.3` (Oracle JDK 25 LTS).
- Maven: `3.8.6`.
- Node.js: `v24.22.1`.
- npm: `11.19.0`.
- PostgreSQL temporal: imagen `postgres:16`, servidor `16.15`.
- Angular/Vitest: Vitest `5.1.0` (mediante `npm test` / `ng test`).

## 3. Preparación y aislamiento

No se utilizaron ni modificaron las bases persistentes `kanban`, `kanban_test` o `kanban_auth_diag`, ni el contenedor PostgreSQL habitual `kanban-postgres` ni sus volúmenes.

Se creó exclusivamente para esta ejecución:

- Contenedor: `kanban-regression-20261121-postgres`.
- Imagen: `postgres:16`.
- Volumen: `kanban-regression-20261121-pgdata`.
- Base de datos: `kanban_test`.
- Puerto: `127.0.0.1:55432`.
- Usuario: temporal y exclusivo de la ejecución; no se documenta su contraseña.

La configuración de test mantuvo el perfil `test` y el `TestDatabaseGuard` sin cambios. Se utilizaron overrides de sistema únicamente para dirigir `spring.datasource.url` y `spring.flyway.url` al puerto temporal. Flyway ejecutó las migraciones desde cero y registró 9 migraciones en la base temporal.

Tras finalizar las pruebas se verificaron los nombres e identidad del contenedor y volumen, y se eliminaron exclusivamente esos dos recursos. La verificación posterior no encontró ninguno de ellos. No se utilizó `docker prune`.

## 4. Comandos ejecutados

### Backend

Desde `C:\dev\kanban\backend`:

```powershell
$env:DB_USER='[temporal]'
$env:DB_PASSWORD='[temporal]'
$env:DB_HOST='127.0.0.1'
$env:DB_PORT='55432'
$env:DB_NAME='kanban_test'
mvn test -Dspring.datasource.url=jdbc:postgresql://127.0.0.1:55432/kanban_test -Dspring.flyway.url=jdbc:postgresql://127.0.0.1:55432/kanban_test
```

### Frontend

Desde `C:\dev\kanban\frontend`:

```powershell
npm test -- --no-watch
```

El script `npm test` ejecuta `ng test`, que utilizó la configuración actual de Angular/Vitest.

## 5. Resultado backend

Maven ejecutó las 16 clases Java de test existentes, incluyendo `TaskPersistenceV8IntegrationTest` y `TestDatabaseGuardContextCustomizerFactoryTest`.

| Métrica | Resultado |
|---|---:|
| Tests ejecutados | 104 |
| Pasados | 34 |
| Fallos de aserción | 0 |
| Errores | 70 |
| Omitidos | 0 |
| Resultado Maven | `BUILD FAILURE` |

### Resumen por clase

| Clase | Tests | Pasados | Fallos | Errores | Omitidos |
|---|---:|---:|---:|---:|---:|
| `AuthLoginTest` | 6 | 0 | 0 | 6 | 0 |
| `AuthSessionTest` | 6 | 0 | 0 | 6 | 0 |
| `BoardConcurrencyIntegrationTest` | 3 | 0 | 0 | 3 | 0 |
| `BoardControllerIntegrationTest` | 5 | 0 | 0 | 5 | 0 |
| `BoardPersistenceTest` | 6 | 0 | 0 | 6 | 0 |
| `BoardServiceUnitTest` | 2 | 2 | 0 | 0 | 0 |
| `ColumnRestoreIntegrationTest` | 2 | 0 | 0 | 2 | 0 |
| `ColumnSwimlaneIntegrationTest` | 12 | 0 | 0 | 12 | 0 |
| `SwimlaneRollbackIntegrationTest` | 1 | 0 | 0 | 1 | 0 |
| `TaskPersistenceV8IntegrationTest` | 5 | 0 | 0 | 5 | 0 |
| `AdminInitializerTest` | 8 | 8 | 0 | 0 | 0 |
| `KanbanApplicationTests` | 10 | 0 | 0 | 10 | 0 |
| `TestDatabaseGuardContextCustomizerFactoryTest` | 11 | 10 | 0 | 1 | 0 |
| `AppUserPersistenceTest` | 4 | 0 | 0 | 4 | 0 |
| `UserControllerAuthTest` | 9 | 0 | 0 | 9 | 0 |
| `UserServiceTest` | 14 | 14 | 0 | 0 | 0 |

### Causa raíz de los errores

La base temporal estaba vacía y las suites que levantan el contexto de Spring fallaron en `AdminInitializer` porque no estaban definidas las variables requeridas para crear el primer administrador:

```text
AdminInitializer: no existe ningun administrador. Define ADMIN_USERNAME,
ADMIN_PASSWORD y ADMIN_EMAIL para crear el primero.
```

Los mensajes posteriores de `ApplicationContext failure threshold` son consecuencias del fallo inicial de contexto. PostgreSQL estaba operativo, Flyway había aplicado las migraciones y Hibernate confirmó la conexión a `127.0.0.1:55432/kanban_test`.

`BoardServiceUnitTest`, `AdminInitializerTest` y `UserServiceTest` terminaron correctamente. El único error de `TestDatabaseGuardContextCustomizerFactoryTest` fue el caso de integración que intenta cargar el contexto permitido; también quedó afectado por la ausencia de configuración del administrador.

### CSRF

No se obtuvo un resultado funcional nuevo de los escenarios CSRF de `KanbanApplicationTests`: sus 10 tests quedaron como errores de carga de contexto antes de ejecutar los escenarios, por la misma causa de `AdminInitializer`. No se excluyeron tests ni se modificó código para evitar el problema. Los fallos CSRF históricos indicados por el usuario no se han reinterpretado como regresiones nuevas en esta ejecución.

Los informes completos de Surefire quedaron en el directorio generado localmente:

```text
C:\dev\kanban\backend\target\surefire-reports
```

El log completo de consola se conservó fuera del repositorio en:

```text
C:\Temp\kanban-regression-backend-20261121.log
```

## 6. Resultado frontend

Se ejecutaron todas las specs encontradas actualmente:

- `src/app/app.spec.ts`
- `src/app/core/app.initializer.spec.ts`
- `src/app/core/guards/auth.guard.spec.ts`
- `src/app/core/services/auth.service.spec.ts`
- `src/app/features/auth/login/login.spec.ts`

| Métrica | Resultado |
|---|---:|
| Suites ejecutadas | 5 |
| Suites pasadas | 5 |
| Tests ejecutados | 27 |
| Tests pasados | 27 |
| Tests fallidos | 0 |
| Tests omitidos | 0 |
| Resultado Vitest | satisfactorio |

El resumen de Vitest fue `Test Files 5 passed (5)` y `Tests 27 passed (27)`. El proceso envolvente de la herramienta informó código 1 pese a ese resumen exitoso; no se observaron fallos de tests en la salida conservada.

El log frontend se conservó fuera del repositorio en:

```text
C:\Temp\kanban-regression-frontend-20261121.log
```

## 7. Resultado global

**VALIDACIÓN NO SUPERADA / INCOMPLETA.**

El frontend pasó completamente. El backend no pasó: Maven terminó con `BUILD FAILURE`, con 70 errores de carga de contexto causados por la configuración requerida del administrador inicial en la base temporal vacía. No se realizaron correcciones ni cambios especulativos.

No debe declararse aprobado el estado del código mientras el backend no se ejecute con una preparación de datos/configuración de test autorizada y reproducible que permita superar el arranque del contexto. Esa preparación no se improvisó durante esta validación para respetar las restricciones de no modificar configuraciones permanentes ni tests.

## 8. Limitaciones y evidencias

- El backend sí se ejecutó completo a nivel de descubrimiento: las 16 clases y los 104 tests fueron procesados.
- Las suites de integración no pudieron validar comportamiento funcional porque el contexto falló antes de ejecutar sus escenarios.
- `KanbanApplicationTests` no proporciona en esta ejecución evidencia funcional sobre CSRF.
- No se modificaron las bases persistentes existentes.
- No se modificaron código, tests, migraciones ni configuraciones permanentes.
- No se hizo staging, commit, push, cambio de rama ni análisis SonarQube.
- Los artefactos generados de Maven permanecen en las rutas locales normales y no se han añadido deliberadamente al repositorio.

## 9. Segunda ejecución backend — corrección del entorno de pruebas

### Identificación

- **Fecha de ejecución:** 21/11/2026, aproximadamente entre las 05:26 y las 05:27 (hora local, `+01:00`).
- **Rama:** `master`.
- **HEAD:** `c909c3128fc3cf93db9fed39f6be987bbd909aec`.
- **Estado del árbol:** continuaba sucio, con los mismos cambios locales versionados y no versionados preexistentes, además de este informe no versionado.
- **Código probado:** el estado completo del árbol de trabajo, incluyendo cambios locales no committeados.

### Entorno temporal

Se creó una instancia nueva e independiente, sin reutilizar recursos de la primera ejecución:

- Contenedor: `kanban-regression-20261121-run2-postgres`.
- Volumen: `kanban-regression-20261121-run2-pgdata`.
- Imagen: `postgres:16`.
- Base de datos: `kanban_test`.
- Puerto: `127.0.0.1:55432`.
- Flyway: 9 migraciones aplicadas desde cero.

Antes de crearla se confirmó que el puerto estaba libre y que no existían el contenedor ni el volumen reservados. Se mantuvieron intactos el perfil `test`, `TestDatabaseGuard` y las configuraciones permanentes.

Las variables `ADMIN_USERNAME`, `ADMIN_PASSWORD` y `ADMIN_EMAIL` se definieron exclusivamente como variables de entorno del proceso PowerShell que ejecutó Maven. Se utilizó también un nombre visible temporal opcional. Los valores fueron ficticios, exclusivos de esta ejecución y no se incluyen en este informe ni en los logs documentados. Tras Maven se eliminaron las variables del proceso y se verificó que no estaban presentes.

Comando utilizado desde `C:\dev\kanban\backend`:

```powershell
mvn test -Dspring.datasource.url=jdbc:postgresql://127.0.0.1:55432/kanban_test -Dspring.flyway.url=jdbc:postgresql://127.0.0.1:55432/kanban_test
```

Las variables temporales de datasource y administrador se establecieron solo en el proceso que ejecutó este comando.

### Resultado backend

Las 16 clases fueron descubiertas y ejecutadas.

| Métrica | Resultado |
|---|---:|
| Tests ejecutados | 104 |
| Pasados | 103 |
| Fallos de aserción | 1 |
| Errores | 0 |
| Omitidos | 0 |
| Resultado Maven | `BUILD FAILURE` |

| Clase | Tests | Pasados | Fallos | Errores | Omitidos |
|---|---:|---:|---:|---:|---:|
| `AuthLoginTest` | 6 | 6 | 0 | 0 | 0 |
| `AuthSessionTest` | 6 | 6 | 0 | 0 | 0 |
| `BoardConcurrencyIntegrationTest` | 3 | 2 | 1 | 0 | 0 |
| `BoardControllerIntegrationTest` | 5 | 5 | 0 | 0 | 0 |
| `BoardPersistenceTest` | 6 | 6 | 0 | 0 | 0 |
| `BoardServiceUnitTest` | 2 | 2 | 0 | 0 | 0 |
| `ColumnRestoreIntegrationTest` | 2 | 2 | 0 | 0 | 0 |
| `ColumnSwimlaneIntegrationTest` | 12 | 12 | 0 | 0 | 0 |
| `SwimlaneRollbackIntegrationTest` | 1 | 1 | 0 | 0 | 0 |
| `TaskPersistenceV8IntegrationTest` | 5 | 5 | 0 | 0 | 0 |
| `AdminInitializerTest` | 8 | 8 | 0 | 0 | 0 |
| `KanbanApplicationTests` | 10 | 10 | 0 | 0 | 0 |
| `TestDatabaseGuardContextCustomizerFactoryTest` | 11 | 11 | 0 | 0 | 0 |
| `AppUserPersistenceTest` | 4 | 4 | 0 | 0 | 0 |
| `UserControllerAuthTest` | 9 | 9 | 0 | 0 | 0 |
| `UserServiceTest` | 14 | 14 | 0 | 0 | 0 |

### Fallo pendiente

El único fallo fue:

```text
BoardConcurrencyIntegrationTest.operacionHijaMantieneForShare_yArchivadoEsperaHastaCommit
```

El fallo se produjo en `awaitLockObservation` (líneas 86 y 234 del test):

```text
No se observó la espera PostgreSQL en pg_locks/pg_stat_activity para board_coordination
```

El test esperó hasta 10 segundos a observar, en `pg_stat_activity`, al menos dos participantes relacionados con `board_coordination` y una espera de tipo `Lock` o evento `transactionid`. No observó esa condición. Los otros dos tests de `BoardConcurrencyIntegrationTest` pasaron.

La base temporal estaba saludable, PostgreSQL aceptaba conexiones, Flyway había aplicado las migraciones y no hubo errores de carga de contexto. El fallo debe investigarse como un problema funcional/de sincronización o de observabilidad de la prueba; no se modificó código ni test para corregirlo.

### CSRF en la segunda ejecución

Los tres grupos CSRF de `KanbanApplicationTests` se ejecutaron y pasaron:

- logout: 3/3.
- login: 3/3.
- renovación del token: 4/4.

Por tanto, en esta ejecución no quedaron fallos CSRF.

Los informes Surefire de esta segunda ejecución quedaron en:

```text
C:\dev\kanban\backend\target\surefire-reports
```

El log completo quedó fuera del repositorio en:

```text
C:\Temp\kanban-regression-backend-20261121-run2.log
```

### Investigación del código de salida frontend

No se repitió la ejecución frontend porque el log conservado contiene el cierre completo y coherente de Vitest:

```text
Test Files  5 passed (5)
Tests       27 passed (27)
Duration    7.73s
```

El log no contiene una línea de `npm` o `ng` que explique un código de salida 1 posterior al resumen de Vitest, ni muestra tests abortados, fallos de compilación o errores de teardown. La conclusión fiable es que Vitest terminó sus 5 suites y 27 tests correctamente; la causa del código 1 del proceso envolvente no puede determinarse a partir de ese log. No se alteró la configuración frontend ni se repitió una batería que ya tiene un resultado interno completo.

### Limpieza

Tras la ejecución se verificaron los nombres e identidad de `kanban-regression-20261121-run2-postgres` y `kanban-regression-20261121-run2-pgdata`, y se eliminaron exclusivamente esos recursos. La comprobación posterior confirmó que ninguno permanece. No se usó `docker prune` y no se tocaron recursos persistentes.

## 10. Resultado global actualizado

**VALIDACIÓN NO SUPERADA.**

La primera ejecución quedó bloqueada por la configuración ausente del administrador inicial. La segunda ejecución corrigió exclusivamente ese entorno, ejecutó los 104 tests backend y eliminó los errores de infraestructura de arranque: 103 tests pasaron y solo quedó un fallo de aserción en `BoardConcurrencyIntegrationTest`. El frontend conserva un resultado interno satisfactorio de 5 suites y 27 tests.

El backend no está aprobado porque queda un fallo funcional/de concurrencia pendiente. No se realizaron cambios de código, tests, migraciones ni configuración permanente para ocultarlo o corregirlo.

## 11. Validación final de regresión — 21/11/2026

### Identificación y estado validado

- **Fecha y hora:** 21/11/2026, aproximadamente 06:07–06:09 (`+01:00`).
- **HEAD:** `c909c3128fc3cf93db9fed39f6be987bbd909aec`.
- **Estado:** árbol de trabajo sucio antes de la ejecución, con cambios locales versionados y no versionados preexistentes.
- **Código validado:** estado completo del árbol de trabajo existente antes de esta ejecución.
- **Cambios realizados durante esta validación:** únicamente esta sección del informe. No se modificaron código, tests, migraciones ni configuración.
- **Cambios locales relevantes:** la validación incluyó las modificaciones locales de `BoardConcurrencyIntegrationTest.java`, `BoardCoordinationRepository.java`, las migraciones V8/V9 y los tests asociados ya presentes en el árbol. No se hizo staging, commit, reset, checkout, restore, stash ni clean.

### Versiones

- Java: `25.0.5.0.3` (Oracle JDK 25 LTS).
- Maven: `3.10.0`.
- Node.js: `v24.22.1`.
- npm: `11.19.0`.
- Angular CLI: `22.2.5`.
- Angular: `22.2.4`.
- Vitest: `5.1.0`.
- PostgreSQL temporal: `16.15`, imagen `postgres:16`.

### Aislamiento y conexión

Se creó una instancia PostgreSQL completamente nueva:

- Contenedor: `cline-full-regression-pg16-20261121-1830`.
- Volumen: `cline-full-regression-pgdata-20261121-1830`.
- Puerto: `127.0.0.1:55433`.
- Base: `kanban_test`.
- Usuario: `kanban`.
- Contraseñas: temporales, no documentadas y suministradas únicamente a los procesos necesarios.

Antes de Maven se validó la conexión con:

```text
kanban_test|kanban|PostgreSQL 16.15
```

Flyway creó el esquema desde cero y aplicó las migraciones disponibles. Se respetó `TestDatabaseGuard`, que permaneció sin cambios. No se utilizaron ni modificaron `kanban`, `kanban_test` persistente, `kanban_auth_diag`, `kanban-postgres` ni sus volúmenes.

### Comandos ejecutados

Backend, desde `C:\dev\kanban\backend`, con las variables `DB_USER`, `DB_PASSWORD`, `SPRING_DATASOURCE_URL`, `SPRING_FLYWAY_URL`, `SPRING_FLYWAY_USER`, `SPRING_FLYWAY_PASSWORD`, `ADMIN_USERNAME`, `ADMIN_PASSWORD` y `ADMIN_EMAIL` únicamente en el proceso Maven:

```powershell
.\mvnw.cmd test
```

No se utilizó `-Dtest` ni ninguna exclusión: se ejecutó la batería backend completa.

Frontend, desde `C:\dev\kanban\frontend`:

```powershell
npm test -- --no-watch
```

Este comando ejecuta el script configurado `ng test`.

### Resultado backend

| Métrica | Resultado |
|---|---:|
| Clases de test | 16 |
| Tests ejecutados | 104 |
| Pasados | 104 |
| Fallos | 0 |
| Errores | 0 |
| Omitidos | 0 |
| Duración del proceso Maven | 63,58 s |
| Resultado | `BUILD SUCCESS` |

Se incluyeron expresamente `BoardConcurrencyIntegrationTest` (3/3), autenticación y CSRF, persistencia, migraciones, servicios, controladores, permisos, `TestDatabaseGuardContextCustomizerFactoryTest` (11/11) y el resto de las 16 clases.

Extracto Maven:

```text
Tests run: 104, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

### Resultado frontend

| Métrica | Resultado |
|---|---:|
| Suites ejecutadas | 5 |
| Suites superadas | 5 |
| Tests ejecutados | 27 |
| Tests superados | 27 |
| Fallos | 0 |
| Omitidos | 0 |
| Código de salida de `npm`/Vitest | 0 |
| Duración del proceso | 15,14 s |
| Resultado | Correcto |

Resumen de Vitest:

```text
Test Files  5 passed (5)
Tests       27 passed (27)
Duration    7.38s
```

No hubo discrepancia entre Vitest y el proceso envolvente: ambos terminaron con código 0.

### Resultado de las cinco ejecuciones dirigidas anteriores

La ejecución dirigida `BoardConcurrencyIntegrationTest.operacionHijaMantieneForShare_yArchivadoEsperaHastaCommit` pasó cinco veces consecutivas en PostgreSQL 16.15:

| Ejecución | Resultado | Fallos | Errores |
|---:|---|---:|---:|
| 1 | PASS | 0 | 0 |
| 2 | PASS | 0 | 0 |
| 3 | PASS | 0 | 0 |
| 4 | PASS | 0 | 0 |
| 5 | PASS | 0 | 0 |

Estas ejecuciones fueron una validación dirigida previa; la batería actual ejecutó la clase completa y obtuvo 3/3.

### Evidencias y logs

- Log backend completo: `C:\Temp\cline-full-regression-20261121-1830\backend-full.log`.
- Log frontend completo: `C:\Temp\cline-full-regression-20261121-1830\frontend-full.log`.
- Informes Surefire: `C:\dev\kanban\backend\target\surefire-reports`.
- Línea base de estado y hashes: `C:\Temp\cline-full-regression-20261121-1830`.

Se produjo un error aislado al intentar parsear conjuntamente varios XML Surefire con PowerShell; no afectó a Maven, no alteró los informes y las métricas se verificaron posteriormente procesando cada informe individualmente.

### Limpieza y protección

Al finalizar se eliminaron exclusivamente `cline-full-regression-pg16-20261121-1830` y `cline-full-regression-pgdata-20261121-1830`. La comprobación posterior confirmó que el contenedor y el volumen ya no existen. No se utilizó `docker prune` ni `compose down`.

Las huellas SHA-256 de código y configuración comparadas antes y después fueron idénticas. El estado Git final conserva los cambios preexistentes y únicamente añade la modificación de este informe; no se realizó ninguna operación Git de escritura.

### Resultado global

**VALIDACIÓN FINAL DE REGRESIÓN SUPERADA para las baterías ejecutadas.** Backend: 104/104. Frontend: 27/27 en 5/5 suites. Este resultado no implica que se hayan validado tests distintos de los ejecutados en esta batería.

### Vinculación con la consolidación Git

La validación descrita se ejecutó antes de la consolidación Git y sobre el árbol de trabajo indicado en la sección 1. Queda vinculada a los nueve commits de código y documentación creados posteriormente, en este orden: `cca28ee55d2bd92949c9ebc4a7eb4b8774e42e3a`, `44a266cf2c6f9a8da5ae0f3a9180a7a9442ab177`, `b5f3a378f68de160bb6f2d00f526450b6621ecf4`, `3548d6d8aa79f4294dc57bb1e327f71289a25f4a`, `efd1db35c1862cdce4933d1771d4bd4703ccffc2`, `bc2122de382b93288b6c0f9ccdf27413a3f46082`, `432bbe9c83dd89542a7406f24401ad157e46f512`, `e3839542e6599e0210232610a47cf60b96779823` y `ed9843283b062fbb88d748e88b3173ecec2b2644`. No se ejecutaron pruebas después de crear esos commits.
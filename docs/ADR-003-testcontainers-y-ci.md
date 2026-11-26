# ADR-003 — Pruebas con Testcontainers y CI en GitHub Actions

- **Estado:** APROBADA por el Product Owner el 25/11/2026 (fusión del PR #2). Validada: CI en verde sobre `916f8e3` (PR) y `b65fffa` (`master`).
- **Resuelve:** H6 (parcial), H7, H16, H17 y H19 de la [auditoría](AUDITORIA-2026-11-24.md).

## Contexto

- Las pruebas de integración usaban la base persistente y compartida `kanban_test`, que acumula datos de ejecuciones anteriores (H6). Aislarlas exigía levantar a mano un contenedor temporal y sobrescribir variables `SPRING_*`.
- `src/test/resources/application.yml` ocultaba el `application.yml` principal, así que las pruebas no usaban `open-in-view: false`, `ddl-auto: validate` ni el `lock_timeout` de la ADR-001 (H16).
- `TestDatabaseGuard` solo comprobaba el nombre de la base, no el host ni el puerto (H17).
- No había CI: «validado» dependía de informes manuales (H7).

## Decisión

1. **PostgreSQL efímero por JVM.** `PostgresTestContainer` arranca `postgres:16` (la imagen de `compose.yaml`) con Testcontainers 2.0.5, gestionado por el BOM de Spring Boot 4.1.2. Puerto aleatorio, sin volúmenes, contraseña aleatoria. Ryuk lo elimina al terminar la JVM. Todos los contextos de Spring comparten el mismo contenedor.
2. **Inyección y guarda en un solo punto.** `TestDatabaseGuardContextCustomizerFactory` (registrado en `META-INF/spring.factories`) añade la URL y las credenciales del contenedor por encima de `application.yml`, del entorno y de las propiedades de sistema, pero por debajo de `@TestPropertySource`. Después, la guarda exige que `spring.datasource.url` y `spring.flyway.url` sean **exactamente** la URL del contenedor. Un test que intente redirigirse a otra base falla antes de que Flyway arranque.
3. **Una sola configuración.** Se eliminan `src/test/resources/application.yml` y `application-diag-auth.yml`. Las pruebas usan la configuración de producción. `TestConfigurationIntegrationTest` lo comprueba, incluido `SHOW lock_timeout = 5s`.
4. **Administrador inicial ficticio.** El contenedor arranca vacío; la fábrica define `ADMIN_*` con valores ficticios y contraseña aleatoria para que `AdminInitializer` cree el primer ADMIN.
5. **CI.** `.github/workflows/ci.yml` ejecuta, en cada PR y en cada push a `master`, `./mvnw test` (Java 25 Temurin) y `npm ci && npm test -- --no-watch` (Node 24). No necesita secretos.
6. **«Validado»** pasa a significar «CI en verde sobre el commit X».

## Consecuencias

- Para ejecutar las pruebas del backend basta con Docker en marcha. Ya no hacen falta el protocolo manual del contenedor temporal ni las variables `SPRING_*` y `ADMIN_*`.
- La base `kanban_test` del contenedor `kanban-postgres` deja de usarse. Se puede borrar cuando el PO lo decida.
- Sigue pendiente la otra mitad de H6: los tests `@Transactional` hacen rollback y no disparan los triggers `DEFERRABLE`. Se resolverá con pruebas HTTP sin transacción envolvente en el corte vertical.
- Arrancar el contenedor añade unos 2–5 s a la primera prueba de cada ejecución.

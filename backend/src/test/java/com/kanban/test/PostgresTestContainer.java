package com.kanban.test;

import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * PostgreSQL efimero compartido por todas las pruebas de una misma JVM (UC-02).
 *
 * Se arranca la primera vez que Spring Test prepara un contexto y no se para
 * de forma explicita: Testcontainers (Ryuk) elimina el contenedor al terminar
 * la JVM. No usa volumenes ni puertos fijos, asi que nunca toca la base
 * persistente kanban_test ni la de desarrollo.
 */
public final class PostgresTestContainer {

    /** Misma imagen que compose.yaml. */
    static final String IMAGE = "postgres:16";
    static final String DATABASE = "kanban_it";
    static final String USERNAME = "kanban_it";

    private static PostgreSQLContainer container;

    private PostgresTestContainer() {
    }

    public static synchronized PostgreSQLContainer get() {
        if (container == null) {
            PostgreSQLContainer started = new PostgreSQLContainer(IMAGE)
                    .withDatabaseName(DATABASE)
                    .withUsername(USERNAME)
                    .withPassword(UUID.randomUUID().toString());
            started.start();
            container = started;
        }
        return container;
    }

    /**
     * Propiedades que apuntan el datasource y Flyway al contenedor. Tambien
     * define el administrador inicial ficticio que AdminInitializer exige en
     * una base vacia.
     */
    public static Map<String, Object> properties() {
        PostgreSQLContainer db = get();
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("spring.datasource.url", db.getJdbcUrl());
        properties.put("spring.datasource.username", db.getUsername());
        properties.put("spring.datasource.password", db.getPassword());
        properties.put("spring.flyway.url", db.getJdbcUrl());
        properties.put("spring.flyway.user", db.getUsername());
        properties.put("spring.flyway.password", db.getPassword());
        properties.put("ADMIN_USERNAME", "it_admin");
        properties.put("ADMIN_PASSWORD", UUID.randomUUID().toString());
        properties.put("ADMIN_EMAIL", "it_admin@test.local");
        properties.put("ADMIN_DISPLAY_NAME", "IT Admin");
        return properties;
    }
}

package com.kanban.test;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;

import java.net.URI;

/**
 * Impide que los tests de integracion arranquen contra una base distinta de
 * kanban_test. Se ejecuta antes del refresh del contexto y, por tanto, antes
 * de que Flyway pueda ejecutar migraciones.
 */
public final class TestDatabaseGuard {

    private static final String EXPECTED_DATABASE = "kanban_test";

    private TestDatabaseGuard() {
    }

    public static void verify(ConfigurableEnvironment environment) {
        verifyDatabase("spring.datasource.url", environment.getProperty("spring.datasource.url"));

        String flywayUrl = environment.getProperty("spring.flyway.url");
        if (flywayUrl != null && !flywayUrl.isBlank()) {
            verifyDatabase("spring.flyway.url", flywayUrl);
        }
    }

    private static void verifyDatabase(String property, String url) {
        if (url == null || url.isBlank()) {
            throw new IllegalStateException("Proteccion de tests: falta " + property
                    + "; se esperaba la base PostgreSQL " + EXPECTED_DATABASE);
        }

        String database;
        try {
            database = URI.create(url.substring("jdbc:".length())).getPath();
        } catch (RuntimeException error) {
            throw new IllegalStateException("Proteccion de tests: URL invalida en " + property
                    + "; se esperaba la base " + EXPECTED_DATABASE + " y se detecto: " + url, error);
        }

        if (!("/" + EXPECTED_DATABASE).equals(database)) {
            throw new IllegalStateException("Proteccion de tests: se esperaba la base PostgreSQL '"
                    + EXPECTED_DATABASE + "' pero " + property + " apunta a '" + database
                    + "' (URL detectada: " + url + ")");
        }
    }

    public static final class Initializer
            implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        @Override
        public void initialize(ConfigurableApplicationContext applicationContext) {
            verify(applicationContext.getEnvironment());
        }
    }
}
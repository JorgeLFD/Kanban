package com.kanban.test;

import org.springframework.core.env.ConfigurableEnvironment;

import java.util.Set;

/**
 * Impide que los tests de integracion arranquen contra una base que no sea
 * el PostgreSQL efimero de Testcontainers (H17). Compara la URL JDBC completa
 * (host, puerto y base), no solo el nombre de la base. Se ejecuta antes del
 * refresh del contexto y, por tanto, antes de que Flyway pueda migrar.
 */
public final class TestDatabaseGuard {

    private static final Set<Set<String>> ALLOWED_PROFILES = Set.of(Set.of(), Set.of("test"));

    private TestDatabaseGuard() {
    }

    public static void verify(ConfigurableEnvironment environment, String expectedUrl) {
        Set<String> activeProfiles = Set.of(environment.getActiveProfiles());
        if (!ALLOWED_PROFILES.contains(activeProfiles)) {
            throw new IllegalStateException("Proteccion de tests: combinacion de perfiles no autorizada: "
                    + activeProfiles + ". Solo se admite ninguno o exactamente 'test'.");
        }

        verifyUrl("spring.datasource.url", environment.getProperty("spring.datasource.url"), expectedUrl);
        verifyUrl("spring.flyway.url", environment.getProperty("spring.flyway.url"), expectedUrl);
    }

    private static void verifyUrl(String property, String url, String expectedUrl) {
        if (!expectedUrl.equals(url)) {
            throw new IllegalStateException("Proteccion de tests: " + property + " debe apuntar al "
                    + "PostgreSQL efimero de Testcontainers (" + expectedUrl + ") pero apunta a: " + url);
        }
    }
}

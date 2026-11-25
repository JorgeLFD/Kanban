package com.kanban.test;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextCustomizer;
import org.springframework.test.context.TestContextManager;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

/** Guarda de base de pruebas (H17): solo se admite el PostgreSQL efimero. */
class TestDatabaseGuardContextCustomizerFactoryTest {

    private static final String CONTAINER_URL = PostgresTestContainer.get().getJdbcUrl();

    @Test
    void urlDelContenedorEsAceptada() {
        MockEnvironment environment = environmentWith(CONTAINER_URL, CONTAINER_URL);
        TestDatabaseGuard.verify(environment, CONTAINER_URL);
    }

    @Test
    void mismaBaseEnOtroHostOPuertoEsRechazada() {
        String persistent = "jdbc:postgresql://localhost:5432/kanban_test";
        assertThatThrownBy(() -> TestDatabaseGuard.verify(environmentWith(persistent, persistent), CONTAINER_URL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring.datasource.url")
                .hasMessageContaining("Testcontainers");
    }

    @Test
    void flywayFueraDelContenedorEsRechazadoAunqueDatasourceSeaSeguro() {
        MockEnvironment environment =
                environmentWith(CONTAINER_URL, "jdbc:postgresql://localhost:5432/kanban");
        assertThatThrownBy(() -> TestDatabaseGuard.verify(environment, CONTAINER_URL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring.flyway.url");
    }

    @Test
    void urlAusenteEsRechazada() {
        MockEnvironment environment = new MockEnvironment();
        assertThatThrownBy(() -> TestDatabaseGuard.verify(environment, CONTAINER_URL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring.datasource.url");
    }

    @Test
    void perfilesAdicionalesSonRechazados() {
        MockEnvironment environment = environmentWith(CONTAINER_URL, CONTAINER_URL);
        environment.setActiveProfiles("test", "diag-auth");

        assertThatThrownBy(() -> TestDatabaseGuard.verify(environment, CONTAINER_URL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("perfiles");
    }

    @Test
    void customizerApuntaElContextoAlContenedorAntesDelRefresh() {
        AtomicBoolean refreshed = new AtomicBoolean();
        MockEnvironment environment = environmentWith(
                "jdbc:postgresql://localhost:5432/kanban", "jdbc:postgresql://localhost:5432/kanban");
        try (GenericApplicationContext context = new GenericApplicationContext()) {
            context.setEnvironment(environment);
            context.registerBean(RefreshMarker.class, () -> new RefreshMarker(refreshed));
            customize(context);

            assertThat(environment.getProperty("spring.datasource.url")).isEqualTo(CONTAINER_URL);
            assertThat(environment.getProperty("spring.flyway.url")).isEqualTo(CONTAINER_URL);
            assertThat(refreshed).isFalse();
            context.refresh();
            assertThat(refreshed).isTrue();
        }
    }

    @Test
    void factoryGlobalEstaRegistradoEnSpringFactories() {
        assertThat(getClass().getClassLoader().getResourceAsStream("META-INF/spring.factories"))
                .isNotNull();
    }

    @Test
    void integracionSpringTestPuedeInicializarse() {
        ConfigurableApplicationContext context = loadContext(AllowedSpringTest.class);
        assertThat(context.isActive()).isTrue();
        assertThat(context.getEnvironment().getProperty("spring.datasource.url")).isEqualTo(CONTAINER_URL);
    }

    @Test
    void integracionSpringTestRechazaLaBasePersistenteKanbanTest() {
        assertSpringTestRejected(PersistentDatabaseSpringTest.class);
    }

    @Test
    void integracionSpringTestRechazaFlywayFueraDelContenedor() {
        assertSpringTestRejected(BadFlywaySpringTest.class);
    }

    private MockEnvironment environmentWith(String datasourceUrl, String flywayUrl) {
        return new MockEnvironment()
                .withProperty("spring.datasource.url", datasourceUrl)
                .withProperty("spring.flyway.url", flywayUrl);
    }

    private void customize(ConfigurableApplicationContext context) {
        ContextCustomizer customizer = new TestDatabaseGuardContextCustomizerFactory()
                .createContextCustomizer(getClass(), List.of());
        customizer.customizeContext(context, null);
    }

    private ConfigurableApplicationContext loadContext(Class<?> testClass) {
        TestContextManager manager = new TestContextManager(testClass);
        return (ConfigurableApplicationContext) manager.getTestContext().getApplicationContext();
    }

    private void assertSpringTestRejected(Class<?> testClass) {
        Throwable failure = catchThrowable(() -> loadContext(testClass));
        assertThat(failure).isNotNull();
        Throwable cursor = failure;
        while (cursor.getCause() != null) {
            cursor = cursor.getCause();
        }
        assertThat(cursor).isInstanceOf(IllegalStateException.class);
        assertThat(failure.toString() + cursor).containsAnyOf("Testcontainers", "failure threshold");
    }

    static final class RefreshMarker {
        RefreshMarker(AtomicBoolean refreshed) {
            refreshed.set(true);
        }
    }

    @SpringBootTest
    @ActiveProfiles("test")
    static class AllowedSpringTest {
    }

    @SpringBootTest
    @TestPropertySource(properties =
            "spring.datasource.url=jdbc:postgresql://localhost:5432/kanban_test")
    static class PersistentDatabaseSpringTest {
    }

    @SpringBootTest
    @TestPropertySource(properties =
            "spring.flyway.url=jdbc:postgresql://localhost:5432/kanban")
    static class BadFlywaySpringTest {
    }
}

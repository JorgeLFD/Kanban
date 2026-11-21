package com.kanban.test;

import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.ContextCustomizer;
import org.springframework.test.context.ContextCustomizerFactory;
import org.springframework.test.context.TestContextManager;
import org.springframework.test.context.TestPropertySource;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TestDatabaseGuardContextCustomizerFactoryTest {

    private final ContextCustomizerFactory factory =
            new TestDatabaseGuardContextCustomizerFactory();

    @Test
    void contextoConKanbanTestPuedeInicializarse() {
        AtomicBoolean refreshed = new AtomicBoolean();
        try (GenericApplicationContext context = contextWith(
                "jdbc:postgresql://localhost:5432/kanban_test",
                "jdbc:postgresql://localhost:5432/kanban_test")) {
            context.registerBean(RefreshMarker.class, () -> new RefreshMarker(refreshed));
            customize(context);
            context.refresh();

            assertThat(refreshed).isTrue();
        }
    }

    @Test
    void datasourceKanbanEsRechazadoAntesDelRefresh() {
        assertRejectedBeforeRefresh(
                "jdbc:postgresql://localhost:5432/kanban",
                "jdbc:postgresql://localhost:5432/kanban_test");
    }

    @Test
    void overrideDeDatasourceKanbanEsRechazadoAntesDelRefresh() {
        assertRejectedBeforeRefresh(
                "jdbc:postgresql://localhost:5432/kanban",
                "jdbc:postgresql://localhost:5432/kanban_test");
    }

    @Test
    void flywayKanbanEsRechazadoAunqueDatasourceSeaSeguro() {
        assertRejectedBeforeRefresh(
                "jdbc:postgresql://localhost:5432/kanban_test",
                "jdbc:postgresql://localhost:5432/kanban");
    }

    @Test
    void perfilDiagAuthEsRechazado() {
        MockEnvironment environment = environmentWith(
                "jdbc:postgresql://localhost:5432/kanban_test",
                "jdbc:postgresql://localhost:5432/kanban_test");
        environment.setActiveProfiles("test", "diag-auth");

        assertThatThrownBy(() -> TestDatabaseGuard.verify(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exactamente 'test'");
    }

    @Test
    void ausenciaDelPerfilTestEsRechazada() {
        MockEnvironment environment = environmentWith(
                "jdbc:postgresql://localhost:5432/kanban_test",
                "jdbc:postgresql://localhost:5432/kanban_test");

        assertThatThrownBy(() -> TestDatabaseGuard.verify(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exactamente 'test'");
    }

    @Test
    void factoryGlobalEstaRegistradoEnSpringFactories() {
        assertThat(getClass().getClassLoader()
                .getResourceAsStream("META-INF/spring.factories"))
                .isNotNull();
    }

    @Test
    void integracionSpringTestConKanbanTestPuedeInicializarse() {
        ConfigurableApplicationContext context = loadContext(AllowedSpringTest.class);
        assertThat(context.isActive()).isTrue();
    }

    @Test
    void integracionSpringTestRechazaDatasourceKanbanAntesDelRefresh() {
        assertSpringTestRejected(BadDatasourceSpringTest.class);
    }

    @Test
    void integracionSpringTestRechazaOverrideJvmDeDatasourceKanbanAntesDelRefresh() {
        assertSpringTestRejected(BadOverrideDatasourceSpringTest.class);
    }

    @Test
    void integracionSpringTestRechazaFlywayKanbanAntesDelRefresh() {
        assertSpringTestRejected(BadFlywaySpringTest.class);
    }

    private void assertRejectedBeforeRefresh(String datasourceUrl, String flywayUrl) {
        AtomicBoolean refreshed = new AtomicBoolean();
        try (GenericApplicationContext context = contextWith(datasourceUrl, flywayUrl)) {
            context.registerBean(RefreshMarker.class, () -> new RefreshMarker(refreshed));

            assertThatThrownBy(() -> customize(context))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("kanban_test");
            assertThat(refreshed).isFalse();
            assertThat(context.isActive()).isFalse();
        }
    }

    private GenericApplicationContext contextWith(String datasourceUrl, String flywayUrl) {
        MockEnvironment environment = environmentWith(datasourceUrl, flywayUrl);
        environment.setActiveProfiles("test");
        GenericApplicationContext context = new GenericApplicationContext();
        context.setEnvironment(environment);
        return context;
    }

    private MockEnvironment environmentWith(String datasourceUrl, String flywayUrl) {
        return new MockEnvironment()
                .withProperty("spring.datasource.url", datasourceUrl)
                .withProperty("spring.flyway.url", flywayUrl);
    }

    private void customize(ConfigurableApplicationContext context) {
        ContextCustomizer customizer = factory.createContextCustomizer(getClass(), java.util.List.of());
        customizer.customizeContext(context, null);
    }

    private ConfigurableApplicationContext loadContext(Class<?> testClass) {
        TestContextManager manager = new TestContextManager(testClass);
        return (ConfigurableApplicationContext) manager.getTestContext().getApplicationContext();
    }

    private void assertSpringTestRejected(Class<?> testClass) {
        Throwable failure = org.assertj.core.api.Assertions.catchThrowable(() -> loadContext(testClass));
        assertThat(failure).isNotNull();
        Throwable cursor = failure;
        while (cursor.getCause() != null) {
            cursor = cursor.getCause();
        }
        assertThat(cursor).isInstanceOf(IllegalStateException.class);
        assertThat(failure.toString() + cursor).containsAnyOf("kanban_test", "failure threshold");
    }

    static final class RefreshMarker {
        RefreshMarker(AtomicBoolean refreshed) {
            refreshed.set(true);
        }
    }

    @SpringBootTest
    static class AllowedSpringTest {
    }

    @SpringBootTest
    @TestPropertySource(properties =
            "spring.datasource.url=jdbc:postgresql://localhost:5432/kanban")
    static class BadDatasourceSpringTest {
    }

    @SpringBootTest
    @TestPropertySource(properties =
            "spring.datasource.url=jdbc:postgresql://localhost:5432/kanban")
    static class BadOverrideDatasourceSpringTest {
    }

    @SpringBootTest
    @TestPropertySource(properties =
            "spring.flyway.url=jdbc:postgresql://localhost:5432/kanban")
    static class BadFlywaySpringTest {
    }
}
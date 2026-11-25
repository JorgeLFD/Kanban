package com.kanban.test;

import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.test.context.ContextConfigurationAttributes;
import org.springframework.test.context.ContextCustomizer;
import org.springframework.test.context.ContextCustomizerFactory;
import org.springframework.test.context.MergedContextConfiguration;
import org.springframework.test.context.support.TestPropertySourceUtils;

import java.util.List;

/**
 * Instalado en todos los contextos de Spring Test mediante spring.factories.
 *
 * 1. Arranca (una vez por JVM) el PostgreSQL efimero de Testcontainers.
 * 2. Inyecta su URL y credenciales por encima de application.yml, de las
 *    variables de entorno y de las propiedades de sistema, pero por debajo de
 *    las propiedades explicitas de @TestPropertySource, para que la guarda
 *    detecte cualquier intento de redirigir un test a otra base.
 * 3. Ejecuta la guarda antes del refresh, es decir, antes de Flyway y JPA.
 */
public final class TestDatabaseGuardContextCustomizerFactory
        implements ContextCustomizerFactory {

    static final String PROPERTY_SOURCE_NAME = "kanbanTestcontainersPostgres";

    @Override
    public ContextCustomizer createContextCustomizer(
            Class<?> testClass,
            List<ContextConfigurationAttributes> configAttributes) {
        return new TestDatabaseGuardContextCustomizer();
    }

    private static final class TestDatabaseGuardContextCustomizer
            implements ContextCustomizer {

        @Override
        public void customizeContext(
                ConfigurableApplicationContext context,
                MergedContextConfiguration mergedConfig) {
            MutablePropertySources sources = context.getEnvironment().getPropertySources();
            MapPropertySource containerSource =
                    new MapPropertySource(PROPERTY_SOURCE_NAME, PostgresTestContainer.properties());
            String inlined = TestPropertySourceUtils.INLINED_PROPERTIES_PROPERTY_SOURCE_NAME;
            if (sources.contains(inlined)) {
                sources.addAfter(inlined, containerSource);
            } else {
                sources.addFirst(containerSource);
            }
            TestDatabaseGuard.verify(context.getEnvironment(), PostgresTestContainer.get().getJdbcUrl());
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof TestDatabaseGuardContextCustomizer;
        }

        @Override
        public int hashCode() {
            return TestDatabaseGuardContextCustomizer.class.hashCode();
        }
    }
}

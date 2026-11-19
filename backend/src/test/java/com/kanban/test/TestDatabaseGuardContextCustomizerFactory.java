package com.kanban.test;

import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.ContextCustomizer;
import org.springframework.test.context.ContextCustomizerFactory;
import org.springframework.test.context.MergedContextConfiguration;

import java.util.List;

/**
 * Instala la guardia en todos los contextos gestionados por Spring Test.
 *
 * Spring Test ejecuta el ContextCustomizer durante la preparacion del contexto,
 * despues de resolver el Environment efectivo y antes de refresh(). Por tanto,
 * la comprobacion ocurre antes de que Flyway o JPA puedan inicializarse.
 */
public final class TestDatabaseGuardContextCustomizerFactory
        implements ContextCustomizerFactory {

    @Override
    public ContextCustomizer createContextCustomizer(
            Class<?> testClass,
            List<org.springframework.test.context.ContextConfigurationAttributes> configAttributes) {
        return new TestDatabaseGuardContextCustomizer();
    }

    private static final class TestDatabaseGuardContextCustomizer
            implements ContextCustomizer {

        @Override
        public void customizeContext(
                ConfigurableApplicationContext context,
                MergedContextConfiguration mergedConfig) {
            TestDatabaseGuard.verify(context.getEnvironment());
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
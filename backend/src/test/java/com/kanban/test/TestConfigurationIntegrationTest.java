package com.kanban.test;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * H16: las pruebas usan la configuracion principal (application.yml de
 * src/main) y no una copia de pruebas que la oculte.
 */
@SpringBootTest
@ActiveProfiles("test")
class TestConfigurationIntegrationTest {

    @Autowired Environment environment;
    @Autowired JdbcTemplate jdbc;

    @Test
    void seAplicaLaConfiguracionDeProduccion() {
        assertThat(environment.getProperty("spring.jpa.open-in-view")).isEqualTo("false");
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
        assertThat(environment.getProperty("spring.datasource.hikari.connection-init-sql"))
                .isEqualTo("SET lock_timeout = '5s'");
    }

    @Test
    void lasConexionesTienenElLockTimeoutDeAdr001() {
        assertThat(jdbc.queryForObject("SHOW lock_timeout", String.class)).isEqualTo("5s");
    }

    @Test
    void laBaseEsElContenedorEfimeroConTodasLasMigraciones() {
        assertThat(jdbc.queryForObject("select current_database()", String.class))
                .isEqualTo(PostgresTestContainer.DATABASE);
        assertThat(jdbc.queryForObject(
                "select count(*) from flyway_schema_history where not success", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                "select max(version::int) from flyway_schema_history", Integer.class))
                .isGreaterThanOrEqualTo(9);
    }
}

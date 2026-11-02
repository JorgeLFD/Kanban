package com.kanban;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Test de arranque del contexto de Spring Boot.
 *
 * @SpringBootTest carga el contexto completo de la aplicacion.
 * Si algo falla en la configuracion (DataSource, JPA, Flyway...),
 * este test lo detectara antes de arrancar en produccion.
 *
 * Nota: este test requiere que PostgreSQL este disponible.
 * En el Hito 0b lo ejecutamos con el contenedor Docker levantado.
 * En hitos posteriores configuraremos Testcontainers para que
 * el test levante su propio PostgreSQL automaticamente.
 */
@SpringBootTest
class KanbanApplicationTests {

    @Test
    void contextLoads() {
        // Si el contexto de Spring arranca sin errores, el test pasa.
        // Verifica: configuracion correcta, conexion a BD, migraciones Flyway.
    }
}

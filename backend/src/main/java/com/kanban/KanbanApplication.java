package com.kanban;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Punto de entrada de la aplicacion Kanban.
 *
 * @SpringBootApplication es una anotacion compuesta que activa:
 *   - @Configuration: esta clase puede definir beans de Spring.
 *   - @EnableAutoConfiguration: Spring Boot configura automaticamente
 *     los componentes detectados en el classpath (DataSource, JPA, etc.).
 *   - @ComponentScan: Spring busca componentes (@Service, @Controller...)
 *     en este paquete y sus subpaquetes.
 */
@SpringBootApplication
public class KanbanApplication {

    public static void main(String[] args) {
        SpringApplication.run(KanbanApplication.class, args);
    }
}

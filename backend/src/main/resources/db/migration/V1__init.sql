-- V1__init.sql
-- Migracion inicial: verifica que Flyway puede conectar y aplicar scripts.
-- No crea todavia las tablas funcionales de la aplicacion Kanban.
-- Esas se crearan en migraciones posteriores (V2, V3...) cuando
-- diseniemos el modelo de datos definitivo.

-- Tabla de control interno de migraciones (la gestiona Flyway automaticamente).
-- Este script simplemente confirma que la conexion y el mecanismo funcionan.

CREATE TABLE IF NOT EXISTS flyway_test (
    id   SERIAL PRIMARY KEY,
    info VARCHAR(100) NOT NULL DEFAULT 'Flyway OK'
);

INSERT INTO flyway_test (info) VALUES ('Migracion V1 aplicada correctamente');

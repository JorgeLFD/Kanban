-- V2__create_app_user.sql
-- Crea la tabla de usuarios de la aplicacion Kanban.
--
-- Decisiones de diseno:
--   - UUID como clave primaria. Hibernate genera el UUID en Java antes del INSERT
--     (estrategia GenerationType.UUID), por lo que no usamos DEFAULT en la BD.
--     Esto evita tener dos mecanismos de generacion contradictorios.
--   - username con restriccion UNIQUE en la BD (ademas de la validacion en Java).
--     PostgreSQL crea automaticamente un indice unico para esta restriccion;
--     no es necesario un CREATE INDEX adicional.
--   - password_hash: nunca se almacena la contrasena en texto plano.
--   - role: ADMIN o USER. Restriccion CHECK garantiza integridad en la BD.
--   - active: permite desactivar usuarios sin eliminar su historial ni sus datos.
--   - created_at / updated_at: auditoria basica de ciclo de vida.

CREATE TABLE app_user (
    id            UUID         NOT NULL,
    username      VARCHAR(50)  NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    display_name  VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_app_user          PRIMARY KEY (id),
    CONSTRAINT uq_app_user_username UNIQUE (username),
    CONSTRAINT chk_app_user_role    CHECK (role IN ('ADMIN', 'USER'))
);

COMMENT ON TABLE  app_user               IS 'Usuarios de la aplicacion Kanban';
COMMENT ON COLUMN app_user.id            IS 'Identificador unico UUID generado por la aplicacion';
COMMENT ON COLUMN app_user.username      IS 'Nombre de usuario para el login (unico)';
COMMENT ON COLUMN app_user.password_hash IS 'Hash BCrypt de la contrasena. Nunca texto plano.';
COMMENT ON COLUMN app_user.display_name  IS 'Nombre visible del usuario en la interfaz';
COMMENT ON COLUMN app_user.role          IS 'Rol: ADMIN o USER';
COMMENT ON COLUMN app_user.active        IS 'false = usuario desactivado, no puede autenticarse';
COMMENT ON COLUMN app_user.created_at    IS 'Fecha de creacion del registro';
COMMENT ON COLUMN app_user.updated_at    IS 'Fecha de ultima modificacion';

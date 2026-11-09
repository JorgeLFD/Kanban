-- V3__add_email_and_invitation_token.sql
-- Añade el campo email (obligatorio y único) y los campos del token de invitación
-- para el establecimiento seguro de contraseña inicial por el administrador.
--
-- Decisiones de diseño:
--   - email: se añade como NOT NULL con un valor provisional para filas existentes.
--   - invitation_token_hash: almacena el hash BCrypt del token. Nunca el token
--     en texto plano. NULL cuando no hay invitación pendiente.
--   - invitation_token_expires_at: caducidad del token.
--   - El token se invalida poniendo ambas columnas a NULL tras el uso.

-- Paso 1: añadir email como nullable para no romper filas existentes
ALTER TABLE app_user
    ADD COLUMN email VARCHAR(255);

-- Paso 2: rellenar filas existentes con valor provisional
UPDATE app_user
   SET email = username || '@pendiente.local'
 WHERE email IS NULL;

-- Paso 3: aplicar NOT NULL y UNIQUE
ALTER TABLE app_user
    ALTER COLUMN email SET NOT NULL;

ALTER TABLE app_user
    ADD CONSTRAINT uq_app_user_email UNIQUE (email);

-- Paso 4: columnas del token de invitación
ALTER TABLE app_user
    ADD COLUMN invitation_token_hash       VARCHAR(255),
    ADD COLUMN invitation_token_expires_at TIMESTAMPTZ;

COMMENT ON COLUMN app_user.email                       IS 'Correo electronico unico del usuario';
COMMENT ON COLUMN app_user.invitation_token_hash       IS 'Hash BCrypt del token de invitacion. NULL si no hay invitacion pendiente.';
COMMENT ON COLUMN app_user.invitation_token_expires_at IS 'Caducidad del token de invitacion. NULL si no hay invitacion pendiente.';

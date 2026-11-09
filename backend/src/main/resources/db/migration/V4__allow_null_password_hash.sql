-- V4__allow_null_password_hash.sql
--
-- Permite que password_hash sea NULL en app_user.
--
-- Motivo: cuando un administrador crea un usuario nuevo, no existe contrasena
-- todavia. El usuario la establecera posteriormente mediante el token de
-- invitacion (flujo set-password). Hasta ese momento, password_hash = NULL
-- es el estado correcto y esperado.
--
-- La restriccion NOT NULL original de V2 fue un error de diseno: asumia que
-- todo usuario tiene contrasena desde el momento de su creacion, lo cual no
-- es compatible con el flujo de invitacion implementado en el Hito 1c.

ALTER TABLE app_user
    ALTER COLUMN password_hash DROP NOT NULL;

COMMENT ON COLUMN app_user.password_hash IS
    'Hash BCrypt de la contrasena. NULL hasta que el usuario establece su contrasena mediante token de invitacion.';

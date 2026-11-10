package com.kanban.shared.exception;

/**
 * Codigos de error funcionales de la aplicacion Kanban.
 *
 * Estos codigos son estables: el frontend los usa para mostrar mensajes
 * localizados. No cambies el nombre de un codigo existente sin actualizar
 * tambien el frontend.
 */
public enum ErrorCode {

    // Autenticacion
    INVALID_CREDENTIALS,
    ACCOUNT_DISABLED,
    AUTHENTICATION_REQUIRED,
    INSUFFICIENT_PERMISSIONS,
    CSRF_TOKEN_INVALID,

    // Usuarios
    USERNAME_ALREADY_EXISTS,
    EMAIL_ALREADY_EXISTS,
    USER_NOT_FOUND,
    LAST_ACTIVE_ADMIN,
    SELF_DEACTIVATION,
    WRONG_CURRENT_PASSWORD,

    // Tokens de invitacion
    INVITATION_TOKEN_INVALID,
    INVITATION_TOKEN_EXPIRED,
    INVITATION_TOKEN_USED,

    // Errores tecnicos
    VALIDATION_ERROR,
    INTERNAL_ERROR
}

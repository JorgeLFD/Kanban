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

    // Tableros
    BOARD_NOT_FOUND,
    BOARD_NAME_REQUIRED,
    BOARD_ARCHIVED,
    BOARD_ALREADY_ARCHIVED,
    BOARD_ALREADY_ACTIVE,
    RESOURCE_VERSION_CONFLICT,

    // Columnas, swimlanes y WIP
    COLUMN_NOT_FOUND,
    COLUMN_NAME_REQUIRED,
    COLUMN_ARCHIVED,
    COLUMN_ALREADY_ARCHIVED,
    COLUMN_ALREADY_ACTIVE,
    SWIMLANE_NOT_FOUND,
    SWIMLANE_NAME_REQUIRED,
    WIP_LIMIT_EXCEEDED,
    WIP_LIMIT_BELOW_CURRENT,
    TASK_CODE_ALREADY_EXISTS,
    TASK_NOT_FOUND,
    INVALID_OPERATION,

    // Miembros de un tablero (Hito 2b, diseno tecnico §4)
    MEMBER_NOT_FOUND,
    MEMBER_ALREADY_EXISTS,
    MEMBER_INACTIVE,
    BOARD_OWNER_PROTECTED,
    SELF_MEMBERSHIP_CHANGE,

    // Comentarios de una tarea (Hito 3, diseno tecnico §5)
    COMMENT_NOT_FOUND,

    // Responsables de una tarea (Hito 3, diseno tecnico §4)
    TASK_ASSIGNEE_LIMIT,

    // Errores tecnicos
    VALIDATION_ERROR,
    INTERNAL_ERROR
}

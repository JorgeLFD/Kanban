package com.kanban.shared.exception;

/**
 * Cuerpo JSON unificado para todas las respuestas de error de la API.
 *
 * Ejemplo:
 *   { "code": "EMAIL_ALREADY_EXISTS", "message": "Ya existe un usuario con ese correo electronico." }
 *
 * - code:    identificador estable que el frontend mapea a mensajes localizados.
 * - message: texto legible en español, util para depuracion.
 */
public record ErrorResponse(String code, String message) {

    public static ErrorResponse of(ErrorCode code, String message) {
        return new ErrorResponse(code.name(), message);
    }

    public static ErrorResponse of(String code, String message) {
        return new ErrorResponse(code, message);
    }
}

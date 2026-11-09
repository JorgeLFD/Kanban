package com.kanban.shared.exception;

import org.springframework.http.HttpStatus;

/**
 * Excepcion de dominio de la aplicacion Kanban.
 *
 * Sustituye a ResponseStatusException en los servicios: el codigo de error
 * es estable y el GlobalExceptionHandler lo traduce al formato JSON unificado.
 *
 * Uso:
 *   throw new KanbanException(ErrorCode.EMAIL_ALREADY_EXISTS, HttpStatus.CONFLICT);
 */
public class KanbanException extends RuntimeException {

    private final ErrorCode code;
    private final HttpStatus status;

    public KanbanException(ErrorCode code, HttpStatus status) {
        super(code.name());
        this.code = code;
        this.status = status;
    }

    public ErrorCode getCode() {
        return code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    // Metodos de fabrica para los casos mas frecuentes

    public static KanbanException conflict(ErrorCode code) {
        return new KanbanException(code, HttpStatus.CONFLICT);
    }

    public static KanbanException badRequest(ErrorCode code) {
        return new KanbanException(code, HttpStatus.BAD_REQUEST);
    }

    public static KanbanException notFound(ErrorCode code) {
        return new KanbanException(code, HttpStatus.NOT_FOUND);
    }

    public static KanbanException forbidden(ErrorCode code) {
        return new KanbanException(code, HttpStatus.FORBIDDEN);
    }

    public static KanbanException unauthorized(ErrorCode code) {
        return new KanbanException(code, HttpStatus.UNAUTHORIZED);
    }
}

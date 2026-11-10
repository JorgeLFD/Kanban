package com.kanban.shared.exception;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Manejador global de excepciones.
 * Garantiza que toda respuesta de error tenga el formato:
 *   { "code": "CODIGO_ESTABLE", "message": "Mensaje legible" }
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(KanbanException.class)
    public ResponseEntity<ErrorResponse> handleKanban(KanbanException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(ErrorResponse.of(ex.getCode(), messageFor(ex.getCode())));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        String detail = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .findFirst().orElse("Datos de entrada no validos");
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(ErrorCode.VALIDATION_ERROR, detail));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraint(ConstraintViolationException ex) {
        String detail = ex.getConstraintViolations().stream()
                .map(cv -> cv.getPropertyPath() + ": " + cv.getMessage())
                .findFirst().orElse("Datos de entrada no validos");
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(ErrorCode.VALIDATION_ERROR, detail));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex) {
        String msg = ex.getMessage() != null ? ex.getMessage().toLowerCase() : "";
        log.warn("DataIntegrityViolationException: {}", ex.getMessage());
        if (msg.contains("uq_app_user_username") || msg.contains("app_user_username")) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ErrorResponse.of(ErrorCode.USERNAME_ALREADY_EXISTS,
                            messageFor(ErrorCode.USERNAME_ALREADY_EXISTS)));
        }
        if (msg.contains("uq_app_user_email") || msg.contains("app_user_email")) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ErrorResponse.of(ErrorCode.EMAIL_ALREADY_EXISTS,
                            messageFor(ErrorCode.EMAIL_ALREADY_EXISTS)));
        }
        log.error("Violacion de integridad no identificada", ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ErrorResponse.of(ErrorCode.INTERNAL_ERROR,
                        "Error de integridad de datos."));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ErrorResponse.of(ErrorCode.INSUFFICIENT_PERMISSIONS,
                        messageFor(ErrorCode.INSUFFICIENT_PERMISSIONS)));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ErrorResponse.of(ErrorCode.AUTHENTICATION_REQUIRED,
                        messageFor(ErrorCode.AUTHENTICATION_REQUIRED)));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex) {
        log.error("Error inesperado no controlado", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ErrorResponse.of(ErrorCode.INTERNAL_ERROR,
                        messageFor(ErrorCode.INTERNAL_ERROR)));
    }

    public static String messageFor(ErrorCode code) {
        return switch (code) {
            case INVALID_CREDENTIALS     -> "El usuario o la contrasena no son correctos.";
            case ACCOUNT_DISABLED        -> "Tu cuenta esta desactivada. Contacta con el administrador.";
            case AUTHENTICATION_REQUIRED -> "Es necesario iniciar sesion para acceder a este recurso.";
            case INSUFFICIENT_PERMISSIONS -> "No tienes permisos suficientes para realizar esta operacion.";
            case CSRF_TOKEN_INVALID      -> "La solicitud no contiene un token CSRF valido.";
            case USERNAME_ALREADY_EXISTS -> "Ya existe un usuario con ese nombre de usuario.";
            case EMAIL_ALREADY_EXISTS    -> "Ya existe un usuario con ese correo electronico.";
            case USER_NOT_FOUND          -> "El usuario no existe.";
            case LAST_ACTIVE_ADMIN       -> "No se puede realizar esta operacion: debe existir al menos un administrador activo.";
            case SELF_DEACTIVATION       -> "No puedes desactivar tu propia cuenta.";
            case WRONG_CURRENT_PASSWORD  -> "La contrasena actual no es correcta.";
            case INVITATION_TOKEN_INVALID -> "El enlace de invitacion no es valido.";
            case INVITATION_TOKEN_EXPIRED -> "El enlace de invitacion ha caducado. Solicita uno nuevo al administrador.";
            case INVITATION_TOKEN_USED   -> "Este enlace de invitacion ya ha sido utilizado.";
            case VALIDATION_ERROR        -> "Los datos introducidos no son validos.";
            case INTERNAL_ERROR          -> "Se ha producido un error inesperado. Intentalo de nuevo.";
        };
    }
}

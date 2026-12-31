package com.kanban.shared.exception;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PessimisticLockException;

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
                .body(ErrorResponse.of(ex.getCode(), messageFor(ex.getCode()), ex.getConflictingCodes()));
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
        log.warn("DataIntegrityViolationException: {}", ex.getMessage());
        org.hibernate.exception.ConstraintViolationException constraint = constraint(ex);
        String name = constraint == null ? null : constraint.getConstraintName();
        if ("ux_task_active_code".equals(name)) return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ErrorResponse.of(ErrorCode.TASK_CODE_ALREADY_EXISTS, messageFor(ErrorCode.TASK_CODE_ALREADY_EXISTS)));
        if ("ux_task_active_position".equals(name)) {
            log.error("Violacion interna de posicion activa", ex);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ErrorResponse.of(ErrorCode.INTERNAL_ERROR, messageFor(ErrorCode.INTERNAL_ERROR)));
        }
        String msg = ex.getMessage() != null ? ex.getMessage().toLowerCase() : "";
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

    @ExceptionHandler({ObjectOptimisticLockingFailureException.class, OptimisticLockException.class})
    public ResponseEntity<ErrorResponse> handleOptimistic(Exception ex) { return conflict(); }

    @ExceptionHandler({PessimisticLockingFailureException.class, PessimisticLockException.class, LockTimeoutException.class})
    public ResponseEntity<ErrorResponse> handlePessimistic(Exception ex) { log.warn("Conflicto de lock", ex); return conflict(); }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ErrorResponse> handleMalformed(Exception ex) {
        return ResponseEntity.badRequest().body(ErrorResponse.of(ErrorCode.VALIDATION_ERROR, messageFor(ErrorCode.VALIDATION_ERROR)));
    }

    private ResponseEntity<ErrorResponse> conflict() { return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(ErrorResponse.of(ErrorCode.RESOURCE_VERSION_CONFLICT, messageFor(ErrorCode.RESOURCE_VERSION_CONFLICT))); }

    private org.hibernate.exception.ConstraintViolationException constraint(Throwable ex) {
        while (ex != null) { if (ex instanceof org.hibernate.exception.ConstraintViolationException c) return c; ex = ex.getCause(); }
        return null;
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
            case BOARD_NOT_FOUND         -> "El tablero no existe o no esta disponible.";
            case BOARD_NAME_REQUIRED     -> "El nombre del tablero es obligatorio.";
            case BOARD_ARCHIVED          -> "El tablero esta archivado y es de solo lectura.";
            case BOARD_ALREADY_ARCHIVED  -> "El tablero ya esta archivado.";
            case BOARD_ALREADY_ACTIVE    -> "El tablero ya esta activo.";
            case RESOURCE_VERSION_CONFLICT -> "El recurso ha sido modificado por otro usuario. Recarga los datos e intentalo de nuevo.";
            case COLUMN_NOT_FOUND          -> "La columna no existe o no esta disponible.";
            case COLUMN_NAME_REQUIRED      -> "El nombre de la columna es obligatorio.";
            case COLUMN_ARCHIVED           -> "La columna esta archivada.";
            case COLUMN_ALREADY_ARCHIVED   -> "La columna ya esta archivada.";
            case COLUMN_ALREADY_ACTIVE     -> "La columna ya esta activa.";
            case SWIMLANE_NOT_FOUND        -> "El swimlane no existe o no esta disponible.";
            case SWIMLANE_NAME_REQUIRED    -> "El nombre del swimlane es obligatorio.";
            case WIP_LIMIT_EXCEEDED        -> "El limite WIP de la columna se excederia.";
            case WIP_LIMIT_BELOW_CURRENT   -> "El limite WIP no puede ser inferior al uso actual.";
            case TASK_CODE_ALREADY_EXISTS  -> "Ya existe una tarea activa con ese codigo.";
            case TASK_NOT_FOUND            -> "La tarea no existe o no esta disponible.";
            case INVALID_OPERATION         -> "La operacion no es valida para el estado actual.";
            case MEMBER_NOT_FOUND          -> "El usuario no es miembro de este tablero.";
            case MEMBER_ALREADY_EXISTS     -> "El usuario ya es miembro de este tablero.";
            case MEMBER_INACTIVE           -> "El usuario esta desactivado: no puede recibir la propiedad del tablero ni ser responsable de una tarea.";
            case BOARD_OWNER_PROTECTED     -> "Al propietario del tablero no se le puede retirar ni cambiar los permisos, y no puede salir del tablero.";
            case SELF_MEMBERSHIP_CHANGE    -> "No puedes cambiar tus propios permisos, retirarte ni pasarte la propiedad a ti mismo. Para dejar el tablero, usa Salir.";
            case COMMENT_NOT_FOUND         -> "El comentario no existe o ya se ha borrado.";
            case TASK_ASSIGNEE_LIMIT       -> "Una tarea puede tener como mucho 10 responsables.";
            case VALIDATION_ERROR        -> "Los datos introducidos no son validos.";
            case INTERNAL_ERROR          -> "Se ha producido un error inesperado. Intentalo de nuevo.";
        };
    }
}

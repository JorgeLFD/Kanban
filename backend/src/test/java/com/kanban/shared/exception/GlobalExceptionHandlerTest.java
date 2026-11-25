package com.kanban.shared.exception;

import jakarta.persistence.LockTimeoutException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void uc1_10_traduceExcepcionesDeConflictoEIntegridad() {
        assertThat(handler.handleOptimistic(new ObjectOptimisticLockingFailureException("Task", "id")).getStatusCode().value()).isEqualTo(409);
        assertThat(handler.handlePessimistic(new CannotAcquireLockException("lock")).getStatusCode().value()).isEqualTo(409);
        assertThat(handler.handlePessimistic(new LockTimeoutException("timeout")).getStatusCode().value()).isEqualTo(409);
        ConstraintViolationException code = new ConstraintViolationException("code", null, "ux_task_active_code");
        var codeResponse = handler.handleDataIntegrity(new DataIntegrityViolationException("wrapped", code));
        assertThat(codeResponse.getStatusCode().value()).isEqualTo(409);
        assertThat(codeResponse.getBody().code()).isEqualTo("TASK_CODE_ALREADY_EXISTS");
        ConstraintViolationException position = new ConstraintViolationException("position", null, "ux_task_active_position");
        var positionResponse = handler.handleDataIntegrity(new DataIntegrityViolationException("wrapped", position));
        assertThat(positionResponse.getStatusCode().value()).isEqualTo(500);
        assertThat(positionResponse.getBody().code()).isEqualTo("INTERNAL_ERROR");
    }
}
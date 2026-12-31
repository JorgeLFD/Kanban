package com.kanban.boards.dto;

import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Diseño del Hito 3, §2.2 y §4: la fecha límite se elige sin versión; exactamente uno de los dos campos.
 *
 * @param date día sin hora ({@code "2027-03-15"}): vence al terminar ese día en la hora de quien mira
 * @param at   instante con hora ({@code "2027-03-15T09:30:00Z"}): cada uno lo ve en su hora
 */
public record UpdateTaskDeadlineRequest(LocalDate date, Instant at) {
    /** Años que admite la fecha: los del selector nativo de fecha y lo que cabe sin sorpresas en PostgreSQL. */
    static final int MIN_YEAR = 1;
    static final int MAX_YEAR = 9999;

    /** @throws KanbanException 400 {@code VALIDATION_ERROR} si van los dos, ninguno o una fecha fuera de rango */
    public void validate() {
        if ((date == null) == (at == null)) throw KanbanException.badRequest(ErrorCode.VALIDATION_ERROR);
        int year = date != null ? date.getYear() : at.atOffset(java.time.ZoneOffset.UTC).getYear();
        if (year < MIN_YEAR || year > MAX_YEAR) throw KanbanException.badRequest(ErrorCode.VALIDATION_ERROR);
    }
}

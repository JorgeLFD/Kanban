package com.kanban.boards.dto;

import com.kanban.boards.entity.ArchiveOrigin;
import com.kanban.boards.entity.Task;
import com.kanban.boards.entity.TaskColor;
import com.kanban.boards.entity.TaskPriority;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Tarea en la lista del tablero, el Archivo, el buscador y la respuesta de cada escritura. No lleva la descripción
 * (diseño del Hito 3, §2.5): va en {@link TaskDetailResponse}.
 *
 * @param version            versión del sitio de la tarea (columna, swimlane, orden y archivado)
 * @param titleVersion       versión de código y título
 * @param descriptionVersion versión de la descripción
 * @param color              color de la paleta, o null sin color
 * @param priority           prioridad, nunca null
 * @param dueDate            fecha límite sin hora, o null
 * @param dueAt              fecha límite con hora (un instante), o null; nunca va con {@code dueDate}
 * @param dueNote            nota de la fecha límite, o null
 * @param deadlineVersion    versión de la fecha límite (fecha, hora y nota)
 * @param commentCount       número de comentarios (Hito 3, unidad 3-4)
 * @param assignees          responsables, por orden de asignación (Hito 3, unidad 3-3)
 */
public record TaskResponse(UUID id, UUID boardId, UUID columnId, UUID swimlaneId,
                           String code, String title, Long position, boolean archived,
                           Instant archivedAt, ArchiveOrigin archiveOrigin,
                           Instant createdAt, Instant updatedAt, long version,
                           long titleVersion, long descriptionVersion, TaskColor color,
                           TaskPriority priority, LocalDate dueDate, Instant dueAt, String dueNote,
                           long deadlineVersion, long commentCount, List<AssigneeResponse> assignees) {
    public static TaskResponse from(Task t, long commentCount, List<AssigneeResponse> assignees) {
        return new TaskResponse(t.getId(), t.getBoardId(), t.getColumnId(), t.getSwimlaneId(),
                t.getCode(), t.getTitle(), t.getArchivedAt() == null ? t.getPosition() : null,
                t.getArchivedAt() != null, t.getArchivedAt(), t.getArchiveOrigin(),
                t.getCreatedAt(), t.getUpdatedAt(), t.getVersion(),
                t.getTitleVersion(), t.getDescriptionVersion(), t.getColor(),
                t.getPriority(), t.getDueDate(), t.getDueAt(), t.getDueNote(), t.getDeadlineVersion(),
                commentCount, assignees);
    }
}

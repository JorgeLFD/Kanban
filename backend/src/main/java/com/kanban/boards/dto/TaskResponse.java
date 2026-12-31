package com.kanban.boards.dto;

import com.kanban.boards.entity.ArchiveOrigin;
import com.kanban.boards.entity.Task;
import com.kanban.boards.entity.TaskColor;

import java.time.Instant;
import java.util.UUID;

/**
 * Tarea en la lista del tablero, el Archivo, el buscador y la respuesta de cada escritura. No lleva la descripción
 * (diseño del Hito 3, §2.5): va en {@link TaskDetailResponse}.
 *
 * @param version            versión del sitio de la tarea (columna, swimlane, orden y archivado)
 * @param titleVersion       versión de código y título
 * @param descriptionVersion versión de la descripción
 * @param color              color de la paleta, o null sin color
 */
public record TaskResponse(UUID id, UUID boardId, UUID columnId, UUID swimlaneId,
                           String code, String title, Long position, boolean archived,
                           Instant archivedAt, ArchiveOrigin archiveOrigin,
                           Instant createdAt, Instant updatedAt, long version,
                           long titleVersion, long descriptionVersion, TaskColor color) {
    public static TaskResponse from(Task t) {
        return new TaskResponse(t.getId(), t.getBoardId(), t.getColumnId(), t.getSwimlaneId(),
                t.getCode(), t.getTitle(), t.getArchivedAt() == null ? t.getPosition() : null,
                t.getArchivedAt() != null, t.getArchivedAt(), t.getArchiveOrigin(),
                t.getCreatedAt(), t.getUpdatedAt(), t.getVersion(),
                t.getTitleVersion(), t.getDescriptionVersion(), t.getColor());
    }
}

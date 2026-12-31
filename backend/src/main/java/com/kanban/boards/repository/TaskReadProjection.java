package com.kanban.boards.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public interface TaskReadProjection {
    UUID getId();
    UUID getBoardId();
    UUID getColumnId();
    UUID getSwimlaneId();
    String getCode();
    String getTitle();
    Long getPosition();
    Instant getArchivedAt();
    String getArchiveOrigin();
    Instant getCreatedAt();
    Instant getUpdatedAt();
    long getVersion();
    long getTitleVersion();
    long getDescriptionVersion();
    String getColor();
    String getPriority();
    LocalDate getDueDate();
    Instant getDueAt();
    String getDueNote();
    long getDeadlineVersion();
    /** Solo al leer una tarea concreta; en las listas, null (diseño del Hito 3, §2.5). */
    String getDescription();
}
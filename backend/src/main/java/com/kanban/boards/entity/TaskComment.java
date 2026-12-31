package com.kanban.boards.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Comentario de una tarea (diseño del Hito 3, §2.4 y §5). Vive aparte de la tarea: escribirlo, editarlo o borrarlo no
 * toca la fila de {@code task} ni ninguna de sus versiones (§3.2), así que comentar no choca con nada.
 */
@Entity
@Table(name = "task_comment")
public class TaskComment {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "task_id", nullable = false, updatable = false) private UUID taskId;
    @Column(name = "board_id", nullable = false, updatable = false) private UUID boardId;
    @Column(name = "author_id", nullable = false, updatable = false) private UUID authorId;
    @Column(nullable = false, columnDefinition = "text") private String body;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "edited_at") private Instant editedAt;
    @Version @Column(nullable = false) private long version;

    protected TaskComment() { }

    public TaskComment(UUID taskId, UUID boardId, UUID authorId, String body) {
        this.taskId = taskId;
        this.boardId = boardId;
        this.authorId = authorId;
        this.body = body;
    }

    @PrePersist void onCreate() { createdAt = now(); }

    /** Cambia el texto y pone la fecha de edición. El mismo texto no cuenta como edición. @return si cambió */
    public boolean changeBody(String body) {
        if (Objects.equals(this.body, body)) return false;
        this.body = body;
        this.editedAt = now();
        return true;
    }

    /** La base guarda microsegundos: así la respuesta de la escritura y una lectura posterior dan la misma hora. */
    private static Instant now() { return Instant.now().truncatedTo(ChronoUnit.MICROS); }

    public UUID getId() { return id; }
    public UUID getTaskId() { return taskId; }
    public UUID getBoardId() { return boardId; }
    public UUID getAuthorId() { return authorId; }
    public String getBody() { return body; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getEditedAt() { return editedAt; }
    public long getVersion() { return version; }
}

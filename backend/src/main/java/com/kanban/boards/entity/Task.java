package com.kanban.boards.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.OptimisticLock;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "task")
public class Task {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "board_id", nullable = false, updatable = false) private UUID boardId;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "board_id", insertable = false, updatable = false) private Board board;
    @Column(name = "column_id", nullable = false) private UUID columnId;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "column_id", insertable = false, updatable = false) private BoardColumn column;
    @Column(name = "swimlane_id") private UUID swimlaneId;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumns({
            @JoinColumn(name = "swimlane_id", referencedColumnName = "id", insertable = false, updatable = false),
            @JoinColumn(name = "board_id", referencedColumnName = "board_id", insertable = false, updatable = false)
    }) private Swimlane swimlane;
    // Hito 3 §3.1: los datos de la tarea y sus versiones quedan fuera de @Version, que es solo la del sitio (columna,
    // swimlane, orden y archivado). Cada dato que se escribe tiene su propia versión, que sube el método que lo cambia;
    // es seguro porque toda escritura pasa antes por el lock del tablero (ADR-001 D1).
    @OptimisticLock(excluded = true) @Column(nullable = false, length = 64) private String code;
    @OptimisticLock(excluded = true) @Column(nullable = false, length = 255) private String title;
    @OptimisticLock(excluded = true) @Column(name = "title_version", nullable = false) private long titleVersion;
    /** HTML ya limpio (TaskDescriptionSanitizer), o null sin descripción. */
    @OptimisticLock(excluded = true) @Column(columnDefinition = "text") private String description;
    @OptimisticLock(excluded = true) @Column(name = "description_version", nullable = false) private long descriptionVersion;
    @OptimisticLock(excluded = true) @Enumerated(EnumType.STRING) @Column(length = 16) private TaskColor color;
    @OptimisticLock(excluded = true) @Column private Long position;
    @Column(name = "archived_position") private Long archivedPosition;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    // H21: excluido del bloqueo optimista; solo cambia con el contenido de la tarea, no al renumerar.
    @OptimisticLock(excluded = true) @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    @Column(name = "archived_at") private Instant archivedAt;
    @Enumerated(EnumType.STRING) @Column(name = "archive_origin", length = 30) private ArchiveOrigin archiveOrigin;
    @Version @Column(nullable = false) private long version;
    protected Task() { }
    public Task(UUID boardId, UUID columnId, UUID swimlaneId, String code, String title, long position) {
        this.boardId = boardId; this.columnId = columnId; this.swimlaneId = swimlaneId; this.code = code; this.title = title; this.position = position;
    }
    @PrePersist void onCreate() { Instant now = Instant.now(); createdAt = now; updatedAt = now; }
    private void touch() { updatedAt = Instant.now(); }
    public UUID getId() { return id; } public UUID getBoardId() { return boardId; } public UUID getColumnId() { return columnId; }
    public void setColumnId(UUID columnId) { if (!Objects.equals(this.columnId, columnId)) touch(); this.columnId = columnId; this.column = null; }
    public UUID getSwimlaneId() { return swimlaneId; } public void setSwimlaneId(UUID swimlaneId) { if (!Objects.equals(this.swimlaneId, swimlaneId)) touch(); this.swimlaneId = swimlaneId; }
    public void clearSwimlane() { if (swimlaneId != null) touch(); this.swimlaneId = null; this.swimlane = null; }
    public String getCode() { return code; }
    public String getTitle() { return title; }
    public long getTitleVersion() { return titleVersion; }

    /** Cambia código y título juntos. Si no cambia nada, no sube la versión. @return si cambió algo */
    public boolean changeCodeAndTitle(String code, String title) {
        if (Objects.equals(this.code, code) && Objects.equals(this.title, title)) return false;
        this.code = code;
        this.title = title;
        titleVersion++;
        touch();
        return true;
    }

    public String getDescription() { return description; }
    public long getDescriptionVersion() { return descriptionVersion; }

    /** @param html descripción ya limpia, o null para quitarla. @return si cambió */
    public boolean changeDescription(String html) {
        if (Objects.equals(this.description, html)) return false;
        this.description = html;
        descriptionVersion++;
        touch();
        return true;
    }

    public TaskColor getColor() { return color; }

    /** Sin versión: queda lo último que llega (diseño §3.1). @return si cambió */
    public boolean changeColor(TaskColor color) {
        if (this.color == color) return false;
        this.color = color;
        touch();
        return true;
    }
    public Long getPosition() { return position; } public void setPosition(Long position) { this.position = position; }
    public Long getArchivedPosition() { return archivedPosition; } public void setArchivedPosition(Long archivedPosition) { this.archivedPosition = archivedPosition; }
    public Instant getCreatedAt() { return createdAt; } public Instant getUpdatedAt() { return updatedAt; }
    public Instant getArchivedAt() { return archivedAt; } public void setArchivedAt(Instant archivedAt) { if (!Objects.equals(this.archivedAt, archivedAt)) touch(); this.archivedAt = archivedAt; }
    public ArchiveOrigin getArchiveOrigin() { return archiveOrigin; } public void setArchiveOrigin(ArchiveOrigin archiveOrigin) { this.archiveOrigin = archiveOrigin; }
    public long getVersion() { return version; }
}
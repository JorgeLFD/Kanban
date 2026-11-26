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
    @Column(nullable = false, length = 64) private String code;
    @Column(nullable = false, length = 255) private String title;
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
    public String getCode() { return code; } public void setCode(String code) { if (!Objects.equals(this.code, code)) touch(); this.code = code; }
    public String getTitle() { return title; } public void setTitle(String title) { if (!Objects.equals(this.title, title)) touch(); this.title = title; }
    public Long getPosition() { return position; } public void setPosition(Long position) { this.position = position; }
    public Long getArchivedPosition() { return archivedPosition; } public void setArchivedPosition(Long archivedPosition) { this.archivedPosition = archivedPosition; }
    public Instant getCreatedAt() { return createdAt; } public Instant getUpdatedAt() { return updatedAt; }
    public Instant getArchivedAt() { return archivedAt; } public void setArchivedAt(Instant archivedAt) { if (!Objects.equals(this.archivedAt, archivedAt)) touch(); this.archivedAt = archivedAt; }
    public ArchiveOrigin getArchiveOrigin() { return archiveOrigin; } public void setArchiveOrigin(ArchiveOrigin archiveOrigin) { this.archiveOrigin = archiveOrigin; }
    public long getVersion() { return version; }
}
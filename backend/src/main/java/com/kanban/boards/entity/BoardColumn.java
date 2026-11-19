package com.kanban.boards.entity;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "board_column")
public class BoardColumn {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "board_id", nullable = false, updatable = false) private UUID boardId;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "board_id", insertable = false, updatable = false) private Board board;
    @Column(nullable = false, length = 255) private String name;
    @Column(nullable = false) private long position;
    @Column(name = "wip_limit") private Integer wipLimit;
    @Enumerated(EnumType.STRING) @Column(name = "wip_mode", nullable = false, length = 20) private WipMode wipMode = WipMode.FLEXIBLE;
    @Column(name = "archived_at") private java.time.Instant archivedAt;
    @Version @Column(nullable = false) private long version;
    protected BoardColumn() { }
    public BoardColumn(UUID boardId, String name, long position) { this.boardId = boardId; this.name = name; this.position = position; }
    public UUID getId() { return id; } public UUID getBoardId() { return boardId; } public Board getBoard() { return board; }
    public String getName() { return name; } public void setName(String name) { this.name = name; }
    public long getPosition() { return position; } public void setPosition(long position) { this.position = position; }
    public Integer getWipLimit() { return wipLimit; } public void setWipLimit(Integer wipLimit) { this.wipLimit = wipLimit; }
    public WipMode getWipMode() { return wipMode; } public void setWipMode(WipMode wipMode) { this.wipMode = wipMode; }
    public java.time.Instant getArchivedAt() { return archivedAt; } public void setArchivedAt(java.time.Instant archivedAt) { this.archivedAt = archivedAt; }
    public long getVersion() { return version; }
}
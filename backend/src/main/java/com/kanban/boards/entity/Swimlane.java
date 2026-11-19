package com.kanban.boards.entity;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "swimlane")
public class Swimlane {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "board_id", nullable = false, updatable = false) private UUID boardId;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "board_id", insertable = false, updatable = false) private Board board;
    @Column(nullable = false, length = 255) private String name;
    @Column(nullable = false) private long position;
    @Version @Column(nullable = false) private long version;
    protected Swimlane() { }
    public Swimlane(UUID boardId, String name, long position) { this.boardId = boardId; this.name = name; this.position = position; }
    public UUID getId() { return id; } public UUID getBoardId() { return boardId; } public Board getBoard() { return board; }
    public String getName() { return name; } public void setName(String name) { this.name = name; }
    public long getPosition() { return position; } public void setPosition(long position) { this.position = position; }
    public long getVersion() { return version; }
}
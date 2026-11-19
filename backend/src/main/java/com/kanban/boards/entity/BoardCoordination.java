package com.kanban.boards.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name = "board_coordination")
public class BoardCoordination {
    @Id @Column(name = "board_id") private UUID boardId;
    @OneToOne(fetch = FetchType.LAZY) @MapsId @JoinColumn(name = "board_id") private Board board;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    protected BoardCoordination() { }
    public BoardCoordination(Board board) { this.board = board; }
    @PrePersist void onCreate() { if (createdAt == null) createdAt = Instant.now(); }
    public UUID getBoardId() { return boardId; } public Board getBoard() { return board; } public Instant getCreatedAt() { return createdAt; }
}
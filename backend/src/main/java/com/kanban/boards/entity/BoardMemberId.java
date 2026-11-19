package com.kanban.boards.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.util.UUID;

@Embeddable
public class BoardMemberId implements Serializable {
    @Column(name = "board_id") private UUID boardId;
    @Column(name = "user_id") private UUID userId;
    protected BoardMemberId() { }
    public BoardMemberId(UUID boardId, UUID userId) { this.boardId = boardId; this.userId = userId; }
    public UUID getBoardId() { return boardId; } public UUID getUserId() { return userId; }
    @Override public boolean equals(Object o) { if (this == o) return true; if (!(o instanceof BoardMemberId x)) return false; return java.util.Objects.equals(boardId, x.boardId) && java.util.Objects.equals(userId, x.userId); }
    @Override public int hashCode() { return java.util.Objects.hash(boardId, userId); }
}
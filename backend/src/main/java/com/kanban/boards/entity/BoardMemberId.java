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
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof BoardMemberId that)) {
            return false;
        }
        return java.util.Objects.equals(boardId, that.boardId)
                && java.util.Objects.equals(userId, that.userId);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(boardId, userId);
    }
}
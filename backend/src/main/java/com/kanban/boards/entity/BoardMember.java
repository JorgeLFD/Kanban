package com.kanban.boards.entity;

import com.kanban.users.entity.AppUser;
import jakarta.persistence.*;
import java.time.Instant;

@Entity @Table(name = "board_member")
public class BoardMember {
    @EmbeddedId private BoardMemberId id;
    @MapsId("boardId") @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "board_id") private Board board;
    @MapsId("userId") @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "user_id") private AppUser user;
    @Column(name = "joined_at", nullable = false, updatable = false) private Instant joinedAt;
    protected BoardMember() { }
    public BoardMember(Board board, AppUser user) { this.board = board; this.user = user; }
    @PrePersist void onCreate() { if (joinedAt == null) joinedAt = Instant.now(); }
    public BoardMemberId getId() { return id; } public Board getBoard() { return board; } public AppUser getUser() { return user; } public Instant getJoinedAt() { return joinedAt; }
}
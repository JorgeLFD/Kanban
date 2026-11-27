package com.kanban.boards.entity;

import com.kanban.users.entity.AppUser;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

/**
 * Pertenencia de un usuario a un tablero con sus 12 permisos (diseño 2b §2.1). Sin permisos es un Lector.
 * El propietario tiene siempre los 12; el trigger {@code kanban_validate_board_owner_membership} lo exige (V10).
 */
@Entity @Table(name = "board_member")
public class BoardMember {
    @EmbeddedId private BoardMemberId id;
    @MapsId("boardId") @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "board_id") private Board board;
    @MapsId("userId") @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "user_id") private AppUser user;
    @Column(name = "joined_at", nullable = false, updatable = false) private Instant joinedAt;

    @Column(name = "perm_task_edit", nullable = false) private boolean taskEdit;
    @Column(name = "perm_task_move", nullable = false) private boolean taskMove;
    @Column(name = "perm_task_archive", nullable = false) private boolean taskArchive;
    @Column(name = "perm_task_delete", nullable = false) private boolean taskDelete;
    @Column(name = "perm_column_manage", nullable = false) private boolean columnManage;
    @Column(name = "perm_column_delete", nullable = false) private boolean columnDelete;
    @Column(name = "perm_swimlane_manage", nullable = false) private boolean swimlaneManage;
    @Column(name = "perm_swimlane_delete", nullable = false) private boolean swimlaneDelete;
    @Column(name = "perm_board_edit", nullable = false) private boolean boardEdit;
    @Column(name = "perm_board_archive", nullable = false) private boolean boardArchive;
    @Column(name = "perm_members_manage", nullable = false) private boolean membersManage;
    @Column(name = "perm_permissions_manage", nullable = false) private boolean permissionsManage;

    @Version @Column(nullable = false) private long version;

    protected BoardMember() { }

    /** Miembro sin permisos (Lector). */
    public BoardMember(Board board, AppUser user) { this.board = board; this.user = user; }

    public BoardMember(Board board, AppUser user, Set<BoardPermission> permissions) {
        this(board, user);
        setPermissions(permissions);
    }

    /** Fila del propietario: los 12 permisos activos. */
    public static BoardMember owner(Board board, AppUser user) {
        return new BoardMember(board, user, EnumSet.allOf(BoardPermission.class));
    }

    @PrePersist void onCreate() { if (joinedAt == null) joinedAt = Instant.now(); }

    public EnumSet<BoardPermission> permissions() {
        EnumSet<BoardPermission> granted = EnumSet.noneOf(BoardPermission.class);
        for (BoardPermission p : BoardPermission.values()) {
            if (has(p)) granted.add(p);
        }
        return granted;
    }

    public boolean has(BoardPermission permission) {
        return switch (permission) {
            case TASK_EDIT -> taskEdit;
            case TASK_MOVE -> taskMove;
            case TASK_ARCHIVE -> taskArchive;
            case TASK_DELETE -> taskDelete;
            case COLUMN_MANAGE -> columnManage;
            case COLUMN_DELETE -> columnDelete;
            case SWIMLANE_MANAGE -> swimlaneManage;
            case SWIMLANE_DELETE -> swimlaneDelete;
            case BOARD_EDIT -> boardEdit;
            case BOARD_ARCHIVE -> boardArchive;
            case MEMBERS_MANAGE -> membersManage;
            case PERMISSIONS_MANAGE -> permissionsManage;
        };
    }

    /** Sustituye el conjunto entero de permisos. */
    public void setPermissions(Set<BoardPermission> permissions) {
        taskEdit = permissions.contains(BoardPermission.TASK_EDIT);
        taskMove = permissions.contains(BoardPermission.TASK_MOVE);
        taskArchive = permissions.contains(BoardPermission.TASK_ARCHIVE);
        taskDelete = permissions.contains(BoardPermission.TASK_DELETE);
        columnManage = permissions.contains(BoardPermission.COLUMN_MANAGE);
        columnDelete = permissions.contains(BoardPermission.COLUMN_DELETE);
        swimlaneManage = permissions.contains(BoardPermission.SWIMLANE_MANAGE);
        swimlaneDelete = permissions.contains(BoardPermission.SWIMLANE_DELETE);
        boardEdit = permissions.contains(BoardPermission.BOARD_EDIT);
        boardArchive = permissions.contains(BoardPermission.BOARD_ARCHIVE);
        membersManage = permissions.contains(BoardPermission.MEMBERS_MANAGE);
        permissionsManage = permissions.contains(BoardPermission.PERMISSIONS_MANAGE);
    }

    public BoardMemberId getId() { return id; } public Board getBoard() { return board; } public AppUser getUser() { return user; }
    public Instant getJoinedAt() { return joinedAt; } public long getVersion() { return version; }
}

package com.kanban.test;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

/**
 * Inserta filas de {@code board_member} con JDBC. Desde V10 el propietario debe tener los 12 permisos o el trigger
 * diferido rechaza el commit (diseño 2b §2.3).
 */
public final class BoardMemberSql {
    private BoardMemberSql() {
    }

    public static void insertOwner(JdbcTemplate jdbc, UUID boardId, UUID ownerId) {
        jdbc.update("""
                INSERT INTO board_member(board_id, user_id,
                    perm_task_edit, perm_task_move, perm_task_archive, perm_task_delete,
                    perm_column_manage, perm_column_delete, perm_swimlane_manage, perm_swimlane_delete,
                    perm_board_edit, perm_board_archive, perm_members_manage, perm_permissions_manage)
                VALUES (?, ?, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE)
                """, boardId, ownerId);
    }
}

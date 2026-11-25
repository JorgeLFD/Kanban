package com.kanban.boards;

import com.kanban.boards.entity.*;
import com.kanban.boards.repository.*;
import com.kanban.boards.service.SwimlaneService;
import com.kanban.users.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.security.core.userdetails.User;
import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class SwimlaneRollbackIntegrationTest {
    @Autowired UserRepository users;
    @Autowired BoardRepository boards;
    @Autowired BoardCoordinationRepository coordination;
    @Autowired BoardMemberRepository members;
    @Autowired BoardColumnRepository columns;
    @Autowired SwimlaneRepository swimlanes;
    @Autowired TaskRepository tasks;
    @Autowired SwimlaneService service;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired EntityManager entityManager;
    @Autowired JdbcTemplate jdbc;

    @Test
    void borrarSwimlaneHaceRollbackDespuesDeFlushSinCambiosParciales() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        Object[] fixture = tx.execute(status -> {
            String suffix = Long.toString(System.nanoTime());
            String username = "rollback-" + suffix;
            java.util.UUID ownerId = java.util.UUID.randomUUID();
            java.util.UUID boardId = java.util.UUID.randomUUID();
            java.util.UUID columnId = java.util.UUID.randomUUID();
            java.util.UUID laneId = java.util.UUID.randomUUID();
            java.util.UUID activeId = java.util.UUID.randomUUID();
            java.util.UUID archivedId = java.util.UUID.randomUUID();
            jdbc.update("INSERT INTO app_user(id, username, password_hash, display_name, role, email) VALUES (?, ?, ?, ?, 'USER', ?)",
                    ownerId, username, "hash", "Rollback", username + "@test.local");
            jdbc.update("INSERT INTO board(id, owner_id, name) VALUES (?, ?, ?)", boardId, ownerId, "Rollback");
            jdbc.update("INSERT INTO board_member(board_id, user_id) VALUES (?, ?)", boardId, ownerId);
            jdbc.update("INSERT INTO board_coordination(board_id) VALUES (?)", boardId);
            jdbc.update("INSERT INTO board_column(id, board_id, name, position) VALUES (?, ?, ?, 0)", columnId, boardId, "Todo");
            jdbc.update("INSERT INTO swimlane(id, board_id, name, position) VALUES (?, ?, ?, 0)", laneId, boardId, "Lane");
            jdbc.update("INSERT INTO task(id, board_id, column_id, swimlane_id, code, title, position) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    activeId, boardId, columnId, laneId, "RB-A", "Active", 3);
            jdbc.update("INSERT INTO task(id, board_id, column_id, swimlane_id, code, title, archived_position, archived_at, archive_origin) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'INDIVIDUAL')",
                    archivedId, boardId, columnId, laneId, "RB-X", "Archived", 7, java.sql.Timestamp.from(Instant.now()));
            return new Object[]{username, boardId, laneId, activeId, archivedId};
        });
        String ownerUsername = (String) fixture[0];
        java.util.UUID boardId = (java.util.UUID) fixture[1];
        java.util.UUID laneId = (java.util.UUID) fixture[2];
        java.util.UUID activeId = (java.util.UUID) fixture[3];
        java.util.UUID archivedId = (java.util.UUID) fixture[4];
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
        service.delete(boardId, laneId, 2, User.withUsername(ownerUsername).roles("USER").password("x").build());
            throw new DeliberateRollback();
        })).isInstanceOf(DeliberateRollback.class);

        Swimlane restoredLane = swimlanes.findById(laneId).orElseThrow();
        Task restoredActive = tasks.findById(activeId).orElseThrow();
        Task restoredArchived = tasks.findById(archivedId).orElseThrow();
        assertThat(restoredLane).isNotNull();
        assertThat(restoredActive.getSwimlaneId()).isEqualTo(laneId);
        assertThat(restoredActive.getPosition()).isEqualTo(3);
        assertThat(restoredArchived.getSwimlaneId()).isEqualTo(laneId);
        assertThat(restoredArchived.getPosition()).isNull();
        assertThat(restoredArchived.getArchivedPosition()).isEqualTo(7);
        assertThat(restoredArchived.getArchivedAt()).isNotNull();
        assertThat(restoredArchived.getArchiveOrigin()).isEqualTo(ArchiveOrigin.INDIVIDUAL);
        assertThat(tasks.findAll().stream().filter(t -> boardId.equals(t.getBoardId()))
                .noneMatch(t -> t.getPosition() != null && t.getPosition() < 0)).isTrue();
    }

    static class DeliberateRollback extends RuntimeException { }
}
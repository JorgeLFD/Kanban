package com.kanban.boards;

import com.kanban.boards.entity.*;
import com.kanban.boards.repository.*;
import com.kanban.boards.service.ColumnService;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class ColumnRestoreIntegrationTest {
    @Autowired UserRepository users;
    @Autowired BoardRepository boards;
    @Autowired BoardCoordinationRepository coordination;
    @Autowired BoardMemberRepository members;
    @Autowired BoardColumnRepository columns;
    @Autowired SwimlaneRepository swimlanes;
    @Autowired TaskRepository tasks;
    @Autowired ColumnService service;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired JdbcTemplate jdbc;

    @Test
    void restauraColumnaSinConflictosSoloTareasArchivadasPorColumna_yRespetaWipYRelaciones() {
        Fixture f = fixture();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        UserDetails principal = User.withUsername(f.username()).roles("USER").build();

        tx.executeWithoutResult(status -> service.archive(f.boardId(), f.columnId(), f.initialColumnVersion(), principal));
        long archivedVersion = columns.findById(f.columnId()).orElseThrow().getVersion();
        assertThat(columns.findById(f.columnId()).orElseThrow().getArchivedAt()).isNotNull();
        assertThat(tasks.findById(f.columnTaskId()).orElseThrow().getArchiveOrigin()).isEqualTo(ArchiveOrigin.COLUMN);
        assertThat(tasks.findById(f.individualTaskId()).orElseThrow().getArchiveOrigin()).isEqualTo(ArchiveOrigin.INDIVIDUAL);

        tx.executeWithoutResult(status -> service.restore(f.boardId(), f.columnId(), archivedVersion, principal));

        BoardColumn restored = columns.findById(f.columnId()).orElseThrow();
        Task restoredColumnTask = tasks.findById(f.columnTaskId()).orElseThrow();
        Task individual = tasks.findById(f.individualTaskId()).orElseThrow();
        assertThat(restored.getArchivedAt()).isNull();
        assertThat(restored.getWipMode()).isEqualTo(WipMode.STRICT);
        assertThat(restored.getWipLimit()).isEqualTo(3);
        assertThat(restoredColumnTask.getArchivedAt()).isNull();
        assertThat(restoredColumnTask.getArchiveOrigin()).isNull();
        assertThat(restoredColumnTask.getSwimlaneId()).isEqualTo(f.swimlaneId());
        // El grupo destino estaba vacío: la restauración normaliza a 0..n-1.
        assertThat(restoredColumnTask.getPosition()).isEqualTo(0);
        assertThat(restoredColumnTask.getArchivedPosition()).isNull();
        assertThat(individual.getArchivedAt()).isNotNull();
        assertThat(individual.getArchiveOrigin()).isEqualTo(ArchiveOrigin.INDIVIDUAL);
        assertThat(individual.getSwimlaneId()).isNull();
        assertThat(tasks.countByColumnIdAndArchivedAtIsNull(f.columnId())).isEqualTo(1);
    }

    @Test
    void restauracionCompletaEsAtomicaSiLaTransaccionHaceRollbackDespuesDelFlush() {
        Fixture f = fixture();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        UserDetails principal = User.withUsername(f.username()).roles("USER").build();
        tx.executeWithoutResult(status -> service.archive(f.boardId(), f.columnId(), f.initialColumnVersion(), principal));
        long archivedVersion = columns.findById(f.columnId()).orElseThrow().getVersion();

        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            service.restore(f.boardId(), f.columnId(), archivedVersion, principal);
            throw new DeliberateRollback();
        })).isInstanceOf(DeliberateRollback.class);

        assertThat(columns.findById(f.columnId()).orElseThrow().getArchivedAt()).isNotNull();
        assertThat(tasks.findById(f.columnTaskId()).orElseThrow().getArchivedAt()).isNotNull();
        assertThat(tasks.findById(f.columnTaskId()).orElseThrow().getArchiveOrigin()).isEqualTo(ArchiveOrigin.COLUMN);
        assertThat(tasks.findById(f.individualTaskId()).orElseThrow().getArchiveOrigin()).isEqualTo(ArchiveOrigin.INDIVIDUAL);
    }

    private Fixture fixture() {
        return new TransactionTemplate(transactionManager).execute(status -> {
            String suffix = Long.toString(System.nanoTime());
            AppUser owner = users.saveAndFlush(new AppUser("restore-" + suffix, "hash", "Restore", UserRole.USER,
                    "restore-" + suffix + "@test.local"));
            Board board = boards.saveAndFlush(new Board(owner.getId(), "Restore", null));
            coordination.saveAndFlush(new BoardCoordination(board));
            members.saveAndFlush(BoardMember.owner(board, owner));
            BoardColumn column = columns.saveAndFlush(new BoardColumn(board.getId(), "Doing", 2));
            column.setWipLimit(3);
            column.setWipMode(WipMode.STRICT);
            columns.flush();
            long initialColumnVersion = column.getVersion();
            Swimlane lane = swimlanes.saveAndFlush(new Swimlane(board.getId(), "Lane", 0));
            Task columnTask = tasks.saveAndFlush(new Task(board.getId(), column.getId(), lane.getId(), "COL-1", "Column task", 4));
            Task individual = tasks.saveAndFlush(new Task(board.getId(), column.getId(), null, "IND-1", "Individual", 8));
            individual.setArchivedAt(Instant.now());
            individual.setArchiveOrigin(ArchiveOrigin.INDIVIDUAL);
            tasks.flush();
            return new Fixture(owner.getUsername(), board.getId(), column.getId(), lane.getId(), columnTask.getId(), individual.getId(), initialColumnVersion);
        });
    }

    static class DeliberateRollback extends RuntimeException { }
    private record Fixture(String username, UUID boardId, UUID columnId, UUID swimlaneId, UUID columnTaskId, UUID individualTaskId, long initialColumnVersion) { }
}
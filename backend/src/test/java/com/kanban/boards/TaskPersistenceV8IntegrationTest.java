package com.kanban.boards;

import com.kanban.boards.entity.*;
import com.kanban.boards.repository.*;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class TaskPersistenceV8IntegrationTest {
    @Autowired UserRepository users;
    @Autowired BoardRepository boards;
    @Autowired BoardMemberRepository members;
    @Autowired BoardColumnRepository columns;
    @Autowired TaskRepository tasks;
    @Autowired JdbcTemplate jdbc;

    @Test
    void v8SeAplicaSobreV7_yConservaLosDatosExistentes() {
        String version = jdbc.queryForObject(
                "select version from flyway_schema_history where version = '8'", String.class);
        Integer nullable = jdbc.queryForObject("""
                select count(*) from information_schema.columns
                where table_schema = 'public' and table_name = 'task'
                  and column_name = 'position' and is_nullable = 'YES'
                """, Integer.class);
        Integer archivedPosition = jdbc.queryForObject("""
                select count(*) from information_schema.columns
                where table_schema = 'public' and table_name = 'task'
                  and column_name = 'archived_position'
                """, Integer.class);

        assertThat(version).isEqualTo("8");
        assertThat(nullable).isEqualTo(1);
        assertThat(archivedPosition).isEqualTo(1);
    }

    @Test
    void posicionesActivasSonUnicasPorGrupoIncluyendoSinAsignar() {
        Fixture f = fixture();
        tasks.saveAndFlush(new Task(f.board.getId(), f.column.getId(), null, "V8-1", "First", 0));

        Task conflictingTask = new Task(f.board.getId(), f.column.getId(), null, "V8-2", "Conflict", 0);
        assertThatThrownBy(() -> tasks.saveAndFlush(conflictingTask))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unaTareaActivaNoPuedeTenerPosicionNula() {
        Fixture f = fixture();
        Task task = tasks.saveAndFlush(
                new Task(f.board.getId(), f.column.getId(), null, "V9-1", "Active", 0));
        task.setPosition(null);

        assertThatThrownBy(tasks::flush)
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void posicionesArchivadasNoParticipanEnUnicidadYConservanPosicionLogica() {
        Fixture f = fixture();
        Task archived = tasks.saveAndFlush(
                new Task(f.board.getId(), f.column.getId(), null, "V8-3", "Archived", 0));
        archived.setArchivedPosition(0L);
        archived.setPosition(null);
        archived.setArchivedAt(Instant.now());
        archived.setArchiveOrigin(ArchiveOrigin.INDIVIDUAL);
        tasks.flush();

        Task active = tasks.saveAndFlush(
                new Task(f.board.getId(), f.column.getId(), null, "V8-4", "Active", 0));

        assertThat(tasks.findById(archived.getId()).orElseThrow().getPosition()).isNull();
        assertThat(tasks.findById(archived.getId()).orElseThrow().getArchivedPosition()).isZero();
        assertThat(tasks.findActiveByColumnId(f.column.getId())).extracting(Task::getId).containsExactly(active.getId());
        assertThat(tasks.findArchivedByColumnId(f.column.getId())).extracting(Task::getId).containsExactly(archived.getId());
    }

    @Test
    void versionOptimistaSigueProtegiendoElSitioDeLaTarea() {
        Fixture f = fixture();
        BoardColumn other = columns.saveAndFlush(new BoardColumn(f.board.getId(), "Doing", 1));
        Task task = tasks.saveAndFlush(new Task(f.board.getId(), f.column.getId(), null, "V8-5", "Versioned", 0));
        long version = task.getVersion();
        task.setColumnId(other.getId());
        tasks.flush();
        assertThat(task.getVersion()).isEqualTo(version + 1);
    }

    /** Hito 3 §3.1: los datos tienen su propia versión y no suben la del sitio. */
    @Test
    void cambiarCodigoYTituloSubeSuVersionYNoLaDelSitio() {
        Fixture f = fixture();
        Task task = tasks.saveAndFlush(new Task(f.board.getId(), f.column.getId(), null, "V8-6", "Versioned", 0));
        long version = task.getVersion();
        assertThat(task.changeCodeAndTitle("V8-6", "Changed")).isTrue();
        tasks.flush();
        assertThat(task.getVersion()).isEqualTo(version);
        assertThat(task.getTitleVersion()).isEqualTo(1);
        assertThat(task.changeCodeAndTitle("V8-6", "Changed")).as("lo mismo no cambia nada").isFalse();
        assertThat(task.getTitleVersion()).isEqualTo(1);
    }

    private Fixture fixture() {
        String suffix = Long.toString(System.nanoTime());
        AppUser owner = users.saveAndFlush(new AppUser("v8-" + suffix, "hash", "V8", UserRole.USER,
                "v8-" + suffix + "@test.local"));
        Board board = boards.saveAndFlush(new Board(owner.getId(), "V8", null));
        members.saveAndFlush(BoardMember.owner(board, owner));
        BoardColumn column = columns.saveAndFlush(new BoardColumn(board.getId(), "Todo", 0));
        return new Fixture(board, column);
    }

    private record Fixture(Board board, BoardColumn column) { }
}
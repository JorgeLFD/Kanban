package com.kanban.boards;

import com.kanban.boards.entity.*;
import com.kanban.boards.repository.*;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.transaction.TestTransaction;
import jakarta.persistence.EntityManager;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class BoardPersistenceTest {
    @Autowired UserRepository userRepository;
    @Autowired BoardRepository boardRepository;
    @Autowired BoardCoordinationRepository coordinationRepository;
    @Autowired BoardMemberRepository memberRepository;
    @Autowired BoardColumnRepository columnRepository;
    @Autowired SwimlaneRepository swimlaneRepository;
    @Autowired TaskRepository taskRepository;
    @Autowired EntityManager entityManager;

    @Test
    void persisteModeloCompleto_yOwnerEsMiembro_yPermitePosicionesTemporales() {
        AppUser owner = user("board_owner");
        Board board = boardRepository.saveAndFlush(new Board(owner.getId(), "Board", "Description"));
        coordinationRepository.save(new BoardCoordination(board));
        memberRepository.save(new BoardMember(board, owner));
        BoardColumn column = columnRepository.save(new BoardColumn(board.getId(), "Doing", -1));
        Swimlane swimlane = swimlaneRepository.save(new Swimlane(board.getId(), "Default", -1));
        Task task = taskRepository.saveAndFlush(new Task(board.getId(), column.getId(), swimlane.getId(), "KAN-1", "First task", -1));

        assertThat(coordinationRepository.findById(board.getId())).isPresent();
        assertThat(memberRepository.existsByIdBoardIdAndIdUserId(board.getId(), owner.getId())).isTrue();
        assertThat(taskRepository.findById(task.getId())).get().extracting(Task::getCode).isEqualTo("KAN-1");
        assertThat(board.getVersion()).isZero();
    }

    @Test
    void codigoActivoEsUnicoSinDistinguirMayusculas() {
        AppUser owner = user("duplicate_owner");
        Board board = boardRepository.saveAndFlush(new Board(owner.getId(), "Codes", null));
        memberRepository.saveAndFlush(new BoardMember(board, owner));
        BoardColumn column = columnRepository.saveAndFlush(new BoardColumn(board.getId(), "Todo", 0));
        taskRepository.saveAndFlush(new Task(board.getId(), column.getId(), null, "ABC-1", "First", 0));

        assertThatThrownBy(() -> taskRepository.saveAndFlush(
                new Task(board.getId(), column.getId(), null, " abc-1 ", "Duplicate", 1)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void codigoArchivadoPuedeReutilizarse_yBorrarSwimlaneLoDesasigna() {
        AppUser owner = user("archive_owner");
        Board board = boardRepository.saveAndFlush(new Board(owner.getId(), "Archive", null));
        memberRepository.saveAndFlush(new BoardMember(board, owner));
        BoardColumn column = columnRepository.saveAndFlush(new BoardColumn(board.getId(), "Todo", 0));
        Swimlane swimlane = swimlaneRepository.saveAndFlush(new Swimlane(board.getId(), "Lane", 0));
        Task archived = taskRepository.saveAndFlush(new Task(board.getId(), column.getId(), swimlane.getId(), "ABC-1", "Archived", 0));
        archived.setArchivedAt(Instant.now());
        archived.setArchiveOrigin(ArchiveOrigin.INDIVIDUAL);
        taskRepository.flush();
        Task reused = taskRepository.saveAndFlush(new Task(board.getId(), column.getId(), swimlane.getId(), " abc-1 ", "Reused", 1));
        swimlaneRepository.delete(swimlane);
        swimlaneRepository.flush();
        entityManager.clear();

        assertThat(reused.getId()).isNotNull();
        assertThat(taskRepository.findById(reused.getId())).get().extracting(Task::getSwimlaneId).isNull();
    }

    @Test
    void columnaArchivadaNoAdmiteTareaActiva() {
        AppUser owner = user("archived_column_owner");
        Board board = boardRepository.saveAndFlush(new Board(owner.getId(), "Archived", null));
        memberRepository.saveAndFlush(new BoardMember(board, owner));
        BoardColumn column = columnRepository.saveAndFlush(new BoardColumn(board.getId(), "Todo", 0));
        Task task = taskRepository.saveAndFlush(new Task(board.getId(), column.getId(), null, "OLD-1", "Existing", 0));
        task.setArchivedAt(Instant.now());
        task.setArchiveOrigin(ArchiveOrigin.COLUMN);
        taskRepository.flush();
        column.setArchivedAt(Instant.now());
        columnRepository.flush();
        taskRepository.saveAndFlush(new Task(board.getId(), column.getId(), null, "BAD-1", "Active", 1));
        assertThatThrownBy(() -> entityManager.createNativeQuery("SET CONSTRAINTS ALL IMMEDIATE").executeUpdate())
                .hasRootCauseInstanceOf(org.postgresql.util.PSQLException.class);
    }

    @Test
    void borrarColumnaBorraSusTareas() {
        AppUser owner = user("column_owner");
        Board board = boardRepository.saveAndFlush(new Board(owner.getId(), "Columns", null));
        memberRepository.saveAndFlush(new BoardMember(board, owner));
        BoardColumn column = columnRepository.saveAndFlush(new BoardColumn(board.getId(), "Todo", 0));
        Task task = taskRepository.saveAndFlush(new Task(board.getId(), column.getId(), null, "DEL-1", "Delete", 0));
        columnRepository.delete(column);
        columnRepository.flush();
        entityManager.clear();
        assertThat(taskRepository.findById(task.getId())).isEmpty();
    }

    @Test
    void touchUpdatedAtUsaElRelojDePostgresYDevuelveElValor() {
        AppUser owner = user("touch_owner");
        Board board = boardRepository.saveAndFlush(new Board(owner.getId(), "Touch", null));
        Instant before = board.getUpdatedAt();

        Instant touched = boardRepository.touchUpdatedAt(board.getId());

        assertThat(touched).isNotNull().isAfterOrEqualTo(before);
        entityManager.clear();
        assertThat(boardRepository.findById(board.getId())).get()
                .extracting(Board::getUpdatedAt).isEqualTo(touched);
    }

    private AppUser user(String prefix) {
        String suffix = Long.toString(System.nanoTime());
        return userRepository.saveAndFlush(new AppUser(prefix + suffix, "hash", prefix, UserRole.USER,
                prefix + suffix + "@test.local"));
    }
}
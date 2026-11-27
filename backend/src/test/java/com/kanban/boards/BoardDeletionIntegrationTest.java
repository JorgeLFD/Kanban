package com.kanban.boards;

import com.kanban.boards.entity.*;
import com.kanban.boards.repository.*;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import java.time.Instant;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
class BoardDeletionIntegrationTest {
    @Autowired WebApplicationContext context;
    @Autowired TransactionTemplate tx;
    @Autowired UserRepository users;
    @Autowired BoardRepository boards;
    @Autowired BoardCoordinationRepository coordination;
    @Autowired BoardMemberRepository members;
    @Autowired BoardColumnRepository columns;
    @Autowired SwimlaneRepository swimlanes;
    @Autowired TaskRepository tasks;

    private MockMvc mvc;
    private Fixture fixture;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        fixture = tx.execute(status -> {
            String suffix = UUID.randomUUID().toString();
            AppUser owner = users.saveAndFlush(new AppUser("delete-owner-" + suffix, "hash", "Delete", UserRole.USER,
                    "delete-owner-" + suffix + "@test.local"));
            Board board = boards.saveAndFlush(new Board(owner.getId(), "Delete board", null));
            coordination.saveAndFlush(new BoardCoordination(board));
            members.saveAndFlush(BoardMember.owner(board, owner));
            BoardColumn column = columns.saveAndFlush(new BoardColumn(board.getId(), "Todo", 0));
            Swimlane lane = swimlanes.saveAndFlush(new Swimlane(board.getId(), "Backend", 0));
            Task u0 = tasks.saveAndFlush(new Task(board.getId(), column.getId(), null, "U0", "Unassigned 0", 0));
            Task u1 = tasks.saveAndFlush(new Task(board.getId(), column.getId(), null, "U1", "Unassigned 1", 1));
            Task s0 = tasks.saveAndFlush(new Task(board.getId(), column.getId(), lane.getId(), "S0", "Lane 0", 0));
            Task s1 = tasks.saveAndFlush(new Task(board.getId(), column.getId(), lane.getId(), "S1", "Lane 1", 1));
            return new Fixture(board.getId(), owner.getUsername(), column.getId(), lane.getId(),
                    u0.getId(), u1.getId(), s0.getId(), s1.getId());
        });
    }

    @AfterEach
    void tearDown() {
        tx.executeWithoutResult(status -> {
            tasks.findAll().stream().filter(t -> fixture.boardId.equals(t.getBoardId())).forEach(tasks::delete);
            tasks.flush();
            columns.findAll().stream().filter(c -> fixture.boardId.equals(c.getBoardId())).forEach(columns::delete);
            swimlanes.findAll().stream().filter(s -> fixture.boardId.equals(s.getBoardId())).forEach(swimlanes::delete);
            columns.flush(); swimlanes.flush();
            members.findAll().stream().filter(m -> fixture.boardId.equals(m.getId().getBoardId())).forEach(members::delete);
            coordination.findById(fixture.boardId).ifPresent(coordination::delete);
            members.flush(); coordination.flush();
            boards.findById(fixture.boardId).ifPresent(boards::delete); boards.flush();
            users.findByUsername(fixture.username).ifPresent(users::delete); users.flush();
        });
    }

    @Test
    void uc1_04_eliminarSwimlaneConcatenaYConservaVersionesNoAfectadas() throws Exception {
        Map<UUID, Long> before = tx.execute(status -> Map.of(
                fixture.u0, tasks.findById(fixture.u0).orElseThrow().getVersion(),
                fixture.u1, tasks.findById(fixture.u1).orElseThrow().getVersion()));

        mvc.perform(delete("/api/boards/{boardId}/swimlanes/{swimlaneId}", fixture.boardId, fixture.swimlaneId)
                        .param("expectedTaskCount", "2")
                        .with(user(fixture.username)).with(csrf()))
                .andExpect(status().isNoContent());

        tx.executeWithoutResult(status -> {
            Task u0 = tasks.findById(fixture.u0).orElseThrow();
            Task u1 = tasks.findById(fixture.u1).orElseThrow();
            Task s0 = tasks.findById(fixture.s0).orElseThrow();
            Task s1 = tasks.findById(fixture.s1).orElseThrow();
            assertThat(List.of(u0, u1, s0, s1)).allSatisfy(t -> assertThat(t.getSwimlaneId()).isNull());
            assertThat(u0.getPosition()).isEqualTo(0L);
            assertThat(u1.getPosition()).isEqualTo(1L);
            assertThat(s0.getPosition()).isEqualTo(2L);
            assertThat(s1.getPosition()).isEqualTo(3L);
            assertThat(u0.getVersion()).isEqualTo(before.get(fixture.u0));
            assertThat(u1.getVersion()).isEqualTo(before.get(fixture.u1));
            assertThat(swimlanes.findById(fixture.swimlaneId)).isEmpty();
        });
    }

    @Test
    void uc1_05_eliminarSwimlaneConservaPosicionArchivadaDeLasArchivadas() throws Exception {
        Instant archivedAt = tx.execute(status -> {
            Task task = tasks.findById(fixture.s0).orElseThrow();
            task.setArchivedPosition(task.getPosition());
            task.setPosition(null);
            task.setArchivedAt(Instant.parse("2026-01-01T00:00:00Z"));
            task.setArchiveOrigin(ArchiveOrigin.INDIVIDUAL);
            tasks.saveAndFlush(task);
            return tasks.findById(fixture.s0).orElseThrow().getArchivedAt();
        });

        mvc.perform(delete("/api/boards/{boardId}/swimlanes/{swimlaneId}", fixture.boardId, fixture.swimlaneId)
                        .param("expectedTaskCount", "2")
                        .with(user(fixture.username)).with(csrf()))
                .andExpect(status().isNoContent());

        tx.executeWithoutResult(status -> {
            Task archived = tasks.findById(fixture.s0).orElseThrow();
            assertThat(archived.getSwimlaneId()).isNull();
            assertThat(archived.getPosition()).isNull();
            assertThat(archived.getArchivedPosition()).isEqualTo(0L);
            assertThat(archived.getArchivedAt()).isEqualTo(archivedAt);
            assertThat(archived.getArchiveOrigin()).isEqualTo(ArchiveOrigin.INDIVIDUAL);
            Task s1 = tasks.findById(fixture.s1).orElseThrow();
            assertThat(s1.getSwimlaneId()).isNull();
            assertThat(s1.getPosition()).isEqualTo(2L);
        });
    }

    @Test
    void uc1_06_expectedTaskCountIncorrectoNoModificaDatos() throws Exception {
        mvc.perform(delete("/api/boards/{boardId}/swimlanes/{swimlaneId}", fixture.boardId, fixture.swimlaneId)
                        .param("expectedTaskCount", "1")
                        .with(user(fixture.username)).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_VERSION_CONFLICT"));
        mvc.perform(delete("/api/boards/{boardId}/columns/{columnId}", fixture.boardId, fixture.columnId)
                        .param("expectedTaskCount", "3")
                        .with(user(fixture.username)).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_VERSION_CONFLICT"));
        tx.executeWithoutResult(status -> {
            assertThat(swimlanes.findById(fixture.swimlaneId)).isPresent();
            assertThat(columns.findById(fixture.columnId)).isPresent();
            assertThat(tasks.findById(fixture.s0).orElseThrow().getSwimlaneId()).isEqualTo(fixture.swimlaneId);
            assertThat(tasks.findByColumnIdOrderByPositionAscIdAsc(fixture.columnId)).hasSize(4);
        });

        mvc.perform(delete("/api/boards/{boardId}/columns/{columnId}", fixture.boardId, fixture.columnId)
                        .param("expectedTaskCount", "4")
                        .with(user(fixture.username)).with(csrf()))
                .andExpect(status().isNoContent());
        tx.executeWithoutResult(status -> {
            assertThat(columns.findById(fixture.columnId)).isEmpty();
            assertThat(tasks.findByColumnIdOrderByPositionAscIdAsc(fixture.columnId)).isEmpty();
        });
    }

    private SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor user(String username) {
        return SecurityMockMvcRequestPostProcessors.user(username).roles("USER");
    }

    private record Fixture(UUID boardId, String username, UUID columnId, UUID swimlaneId,
                           UUID u0, UUID u1, UUID s0, UUID s1) { }
}

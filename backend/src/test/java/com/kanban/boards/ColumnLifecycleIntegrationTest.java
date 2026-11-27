package com.kanban.boards;

import com.kanban.boards.entity.*;
import com.kanban.boards.repository.*;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** UC1-07 a UC1-09: archivado y restauración de columnas por HTTP. */
@SpringBootTest
@ActiveProfiles("test")
class ColumnLifecycleIntegrationTest {
    @Autowired WebApplicationContext context;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired BoardRepository boards;
    @Autowired BoardCoordinationRepository coordination;
    @Autowired BoardMemberRepository members;
    @Autowired BoardColumnRepository columns;
    @Autowired SwimlaneRepository swimlanes;
    @Autowired TaskRepository tasks;

    private MockMvc mvc;
    private Fixture f;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        f = tx.execute(status -> {
            String suffix = UUID.randomUUID().toString();
            AppUser owner = users.saveAndFlush(new AppUser("lifecycle-" + suffix, "hash", "Lifecycle", UserRole.USER,
                    "lifecycle-" + suffix + "@test.local"));
            Board board = boards.saveAndFlush(new Board(owner.getId(), "Lifecycle", null));
            coordination.saveAndFlush(new BoardCoordination(board));
            members.saveAndFlush(BoardMember.owner(board, owner));
            UUID b = board.getId();
            BoardColumn colA = columns.saveAndFlush(new BoardColumn(b, "A", 0));
            BoardColumn colB = columns.saveAndFlush(new BoardColumn(b, "B", 1));
            BoardColumn colC = columns.saveAndFlush(new BoardColumn(b, "C", 2));
            Swimlane lane = swimlanes.saveAndFlush(new Swimlane(b, "Lane", 0));
            // Se insertan en orden distinto al de posición para que el orden no dependa de la inserción.
            Task u1 = tasks.saveAndFlush(new Task(b, colB.getId(), null, "B-U1", "u1", 1));
            Task u0 = tasks.saveAndFlush(new Task(b, colB.getId(), null, "B-U0", "u0", 0));
            Task l1 = tasks.saveAndFlush(new Task(b, colB.getId(), lane.getId(), "B-L1", "l1", 1));
            Task l0 = tasks.saveAndFlush(new Task(b, colB.getId(), lane.getId(), "B-L0", "l0", 0));
            Task ind = tasks.saveAndFlush(new Task(b, colB.getId(), null, "B-I", "individual", 2));
            ind.setArchivedPosition(2L);
            ind.setPosition(null);
            ind.setArchivedAt(Instant.parse("2026-01-01T00:00:00Z"));
            ind.setArchiveOrigin(ArchiveOrigin.INDIVIDUAL);
            tasks.flush();
            return new Fixture(b, owner.getUsername(), colA.getId(), colB.getId(), colC.getId(),
                    u0.getId(), u1.getId(), l0.getId(), l1.getId(), ind.getId());
        });
    }

    @AfterEach
    void tearDown() {
        // board_column, swimlane, task, board_member y board_coordination se borran en cascada.
        jdbc.update("delete from board where id = ?", f.boardId);
        jdbc.update("delete from app_user where username = ?", f.username);
    }

    @Test
    void uc1_07_archivarColumna() throws Exception {
        archive(f.colB);

        tx.executeWithoutResult(status -> {
            assertArchivedByColumn(f.u0, 0L);
            assertArchivedByColumn(f.u1, 1L);
            assertArchivedByColumn(f.l0, 0L);
            assertArchivedByColumn(f.l1, 1L);
            Task ind = tasks.findById(f.ind).orElseThrow();
            assertThat(ind.getArchiveOrigin()).isEqualTo(ArchiveOrigin.INDIVIDUAL);
            assertThat(ind.getArchivedPosition()).isEqualTo(2L);
            assertThat(ind.getArchivedAt()).isEqualTo(Instant.parse("2026-01-01T00:00:00Z"));
            assertThat(columns.findById(f.colB).orElseThrow().getArchivedAt()).isNotNull();
            assertThat(columns.findById(f.colA).orElseThrow().getPosition()).isEqualTo(0L);
            assertThat(columns.findById(f.colC).orElseThrow().getPosition()).isEqualTo(1L);
        });
    }

    @Test
    void uc1_08_restaurarColumnaTrasReordenarVuelveAlPrincipio() throws Exception {
        archive(f.colB);
        mvc.perform(put("/api/boards/{b}/columns/{c}/position", f.boardId, f.colC)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"position\":0,\"expectedVersion\":" + version(f.colC) + "}")
                        .with(user()).with(csrf()))
                .andExpect(status().isOk());

        restore(f.colB).andExpect(status().isOk()).andExpect(jsonPath("$.position").value(0));

        tx.executeWithoutResult(status -> {
            assertThat(columns.findById(f.colB).orElseThrow().getPosition()).isEqualTo(0L);
            assertThat(columns.findById(f.colC).orElseThrow().getPosition()).isEqualTo(1L);
            assertThat(columns.findById(f.colA).orElseThrow().getPosition()).isEqualTo(2L);
            assertThat(columns.findById(f.colB).orElseThrow().getArchivedAt()).isNull();
            assertRestored(f.u0, 0L);
            assertRestored(f.u1, 1L);
            assertRestored(f.l0, 0L);
            assertRestored(f.l1, 1L);
            Task ind = tasks.findById(f.ind).orElseThrow();
            assertThat(ind.getArchivedAt()).isNotNull();
            assertThat(ind.getArchiveOrigin()).isEqualTo(ArchiveOrigin.INDIVIDUAL);
            assertThat(ind.getPosition()).isNull();
        });
    }

    @Test
    void uc1_09a_restaurarColumnaStrictPorEncimaDelLimiteSeRechaza() throws Exception {
        archive(f.colB);
        tx.executeWithoutResult(status -> {
            BoardColumn b = columns.findById(f.colB).orElseThrow();
            b.setWipLimit(3);
            b.setWipMode(WipMode.STRICT);
        });
        long versionBefore = version(f.colB);

        restore(f.colB).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WIP_LIMIT_EXCEEDED"));

        assertRestoreHadNoEffect(versionBefore);
    }

    @Test
    void uc1_09b_restaurarColumnaConCodigoDuplicadoSeRechaza() throws Exception {
        archive(f.colB);
        tx.executeWithoutResult(status -> tasks.saveAndFlush(new Task(f.boardId, f.colA, null, " b-u0 ", "dup", 0)));
        long versionBefore = version(f.colB);

        restore(f.colB).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TASK_CODE_ALREADY_EXISTS"))
                .andExpect(jsonPath("$.conflictingCodes[0]").value("b-u0"));

        assertRestoreHadNoEffect(versionBefore);
    }

    private void assertRestoreHadNoEffect(long versionBefore) {
        tx.executeWithoutResult(status -> {
            BoardColumn b = columns.findById(f.colB).orElseThrow();
            assertThat(b.getArchivedAt()).isNotNull();
            assertThat(b.getVersion()).isEqualTo(versionBefore);
            assertArchivedByColumn(f.u0, 0L);
            assertArchivedByColumn(f.u1, 1L);
            assertArchivedByColumn(f.l0, 0L);
            assertArchivedByColumn(f.l1, 1L);
            assertThat(columns.findById(f.colA).orElseThrow().getPosition()).isEqualTo(0L);
            assertThat(columns.findById(f.colC).orElseThrow().getPosition()).isEqualTo(1L);
        });
    }

    private void assertArchivedByColumn(UUID taskId, long archivedPosition) {
        Task t = tasks.findById(taskId).orElseThrow();
        assertThat(t.getPosition()).isNull();
        assertThat(t.getArchivedPosition()).isEqualTo(archivedPosition);
        assertThat(t.getArchivedAt()).isNotNull();
        assertThat(t.getArchiveOrigin()).isEqualTo(ArchiveOrigin.COLUMN);
    }

    private void assertRestored(UUID taskId, long position) {
        Task t = tasks.findById(taskId).orElseThrow();
        assertThat(t.getPosition()).isEqualTo(position);
        assertThat(t.getArchivedPosition()).isNull();
        assertThat(t.getArchivedAt()).isNull();
        assertThat(t.getArchiveOrigin()).isNull();
    }

    private void archive(UUID columnId) throws Exception {
        mvc.perform(post("/api/boards/{b}/columns/{c}/archive", f.boardId, columnId)
                        .param("expectedVersion", Long.toString(version(columnId)))
                        .with(user()).with(csrf()))
                .andExpect(status().isOk());
    }

    private org.springframework.test.web.servlet.ResultActions restore(UUID columnId) throws Exception {
        return mvc.perform(post("/api/boards/{b}/columns/{c}/restore", f.boardId, columnId)
                .param("expectedVersion", Long.toString(version(columnId)))
                .with(user()).with(csrf()));
    }

    private long version(UUID columnId) {
        return tx.execute(status -> columns.findById(columnId).orElseThrow().getVersion());
    }

    private SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor user() {
        return SecurityMockMvcRequestPostProcessors.user(f.username).roles("USER");
    }

    private record Fixture(UUID boardId, String username, UUID colA, UUID colB, UUID colC,
                           UUID u0, UUID u1, UUID l0, UUID l1, UUID ind) { }
}

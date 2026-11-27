package com.kanban.boards;

import com.jayway.jsonpath.JsonPath;
import com.kanban.boards.entity.*;
import com.kanban.boards.repository.*;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Restaurar y eliminar tareas individualmente (Rev18 §8.7 y §9) por HTTP, sin {@code @Transactional}:
 * cada peticion confirma, asi que los indices unicos, CHECK y triggers DEFERRABLE se evaluan de verdad.
 */
@SpringBootTest
@ActiveProfiles("test")
class TaskRestoreDeleteHttpIntegrationTest {
    @Autowired WebApplicationContext context;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired BoardRepository boards;
    @Autowired BoardCoordinationRepository coordination;
    @Autowired BoardMemberRepository members;
    @Autowired BoardColumnRepository columns;
    @Autowired SwimlaneRepository swimlanes;

    private MockMvc mvc;
    private UUID boardId, todo, doing, lane;
    private String owner, admin, outsider;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String s = UUID.randomUUID().toString();
        owner = "rd-owner-" + s; admin = "rd-admin-" + s; outsider = "rd-out-" + s;
        tx.executeWithoutResult(st -> {
            AppUser o = users.saveAndFlush(new AppUser(owner, "hash", owner, UserRole.USER, owner + "@test.local"));
            users.saveAndFlush(new AppUser(admin, "hash", admin, UserRole.ADMIN, admin + "@test.local"));
            users.saveAndFlush(new AppUser(outsider, "hash", outsider, UserRole.USER, outsider + "@test.local"));
            Board b = boards.saveAndFlush(new Board(o.getId(), "Restaurar", null));
            coordination.saveAndFlush(new BoardCoordination(b));
            members.saveAndFlush(BoardMember.owner(b, o));
            boardId = b.getId();
            todo = columns.saveAndFlush(new BoardColumn(boardId, "Todo", 0)).getId();
            doing = columns.saveAndFlush(new BoardColumn(boardId, "Doing", 1)).getId();
            lane = swimlanes.saveAndFlush(new Swimlane(boardId, "Equipo", 0)).getId();
        });
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from board where id = ?", boardId);
        jdbc.update("delete from app_user where username in (?, ?, ?)", owner, admin, outsider);
    }

    // ------------------------------------------------------------------ restaurar

    @Test
    void rd00_archivarSubeLaVersionExactamenteUna() throws Exception {
        UUID a = create(todo, null, "A");
        create(todo, null, "B");
        archive(a, 0);
        assertThat(version(a)).isEqualTo(1L);
    }

    @Test
    void rd01_restaurarVuelveASuPosicionYLimpiaElArchivado() throws Exception {
        UUID a = create(todo, null, "A"), b = create(todo, null, "B"), c = create(todo, null, "C");
        archive(b, 0);
        restore(b, 1).andExpect(status().isOk())
                .andExpect(jsonPath("$.task.archived").value(false))
                .andExpect(jsonPath("$.task.position").value(1))
                .andExpect(jsonPath("$.task.columnId").value(todo.toString()))
                .andExpect(jsonPath("$.operation.locationChanged").value(false))
                .andExpect(jsonPath("$.operation.alternativeColumnId").doesNotExist())
                .andExpect(jsonPath("$.operation.wipWarning").value(false));
        assertThat(order(todo, null)).containsExactly(a, b, c);
        assertThat(row(b)).containsEntry("archived_at", null).containsEntry("archive_origin", null)
                .containsEntry("archived_position", null).containsEntry("version", 2L);
        assertThat(row(c).get("version")).as("renumerar vecinas no las versiona (D2)").isEqualTo(0L);
    }

    @Test
    void rd02_laPosicionArchivadaSeLimitaAlTamanoActualDelGrupo() throws Exception {
        UUID a = create(todo, null, "A"), b = create(todo, null, "B"), c = create(todo, null, "C");
        archive(c, 0);
        archive(b, 0);
        remove(a, 0).andExpect(status().isNoContent());
        restore(c, 1).andExpect(status().isOk()).andExpect(jsonPath("$.task.position").value(0));
        restore(b, 1).andExpect(status().isOk()).andExpect(jsonPath("$.task.position").value(1));
        assertThat(order(todo, null)).containsExactly(c, b);
    }

    @Test
    void rd03_conservaElSwimlaneOLoPasaASinAsignarSiSeElimino() throws Exception {
        UUID x = create(todo, lane, "X"), y = create(todo, lane, "Y");
        UUID u = create(todo, null, "U");
        archive(x, 0);
        restore(x, 1).andExpect(status().isOk()).andExpect(jsonPath("$.task.swimlaneId").value(lane.toString()));
        assertThat(order(todo, lane)).containsExactly(x, y);

        archive(x, 2);
        long laneTasks = jdbc.queryForObject("select count(*) from task where swimlane_id = ?", Long.class, lane);
        mvc.perform(delete("/api/boards/{b}/swimlanes/{s}", boardId, lane)
                        .param("expectedTaskCount", Long.toString(laneTasks)).with(owner()).with(csrf()))
                .andExpect(status().isNoContent());
        restore(x, version(x)).andExpect(status().isOk()).andExpect(jsonPath("$.task.swimlaneId").doesNotExist());
        assertThat(order(todo, null)).as("Sin asignar: U y luego Y del swimlane eliminado; X vuelve al indice 0")
                .containsExactly(x, u, y);
        assertConsecutive(todo, null);
    }

    @Test
    void rd04_columnaArchivadaUsaLaPrimeraColumnaActivaAlFinal() throws Exception {
        UUID a = create(todo, null, "A");
        UUID d = create(doing, null, "D");
        archive(a, 0);
        archiveColumn(todo);

        restore(a, 1).andExpect(status().isOk())
                .andExpect(jsonPath("$.task.columnId").value(doing.toString()))
                .andExpect(jsonPath("$.task.position").value(1))
                .andExpect(jsonPath("$.operation.locationChanged").value(true))
                .andExpect(jsonPath("$.operation.alternativeColumnId").value(doing.toString()));
        assertThat(order(doing, null)).containsExactly(d, a);
    }

    @Test
    void rd05_archivadaPorSuColumnaNoSeRestauraSolaMientrasLaColumnaSigaArchivada() throws Exception {
        UUID a = create(todo, null, "A");
        archiveColumn(todo);
        assertThat(row(a).get("archive_origin")).isEqualTo("COLUMN");
        restore(a, version(a)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COLUMN_ARCHIVED"));
        assertThat(row(a).get("archived_at")).isNotNull();

        long columnVersion = jdbc.queryForObject("select version from board_column where id = ?", Long.class, todo);
        jdbc.update("update board_column set archived_at = now() where id = ?", doing);
        mvc.perform(post("/api/boards/{b}/columns/{c}/restore", boardId, todo)
                .param("expectedVersion", Long.toString(columnVersion)).with(owner()).with(csrf()))
                .andExpect(status().isOk());
        assertThat(row(a).get("archived_at")).as("restaurar la columna devuelve sus tareas").isNull();
    }

    @Test
    void rd06_sinColumnasActivasSeRechazaSinCambios() throws Exception {
        UUID a = create(todo, null, "A");
        archive(a, 0);
        jdbc.update("update board_column set archived_at = now() where board_id = ?", boardId);
        restore(a, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_OPERATION"));
        assertThat(row(a)).containsEntry("version", 1L).containsEntry("column_id", todo);
        assertThat(row(a).get("archived_at")).isNotNull();
    }

    @Test
    void rd07_codigoOcupadoYWipEstrictoRechazanSinCambios() throws Exception {
        UUID a = create(todo, null, "A");
        archive(a, 0);
        UUID dup = create(doing, null, "a");
        restore(a, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TASK_CODE_ALREADY_EXISTS"));
        assertThat(row(a).get("archived_at")).isNotNull();

        remove(dup, 0).andExpect(status().isNoContent());
        create(todo, null, "B");
        jdbc.update("update board_column set wip_limit = 1, wip_mode = 'STRICT' where id = ?", todo);
        restore(a, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WIP_LIMIT_EXCEEDED"));
        assertThat(row(a)).containsEntry("version", 1L);
        assertThat(row(a).get("archived_at")).isNotNull();

        jdbc.update("update board_column set wip_mode = 'FLEXIBLE' where id = ?", todo);
        restore(a, 1).andExpect(status().isOk()).andExpect(jsonPath("$.operation.wipWarning").value(true));
    }

    @Test
    void rd08_restaurarExigeTareaArchivadaYVersionVigente() throws Exception {
        UUID a = create(todo, null, "A");
        restore(a, 0).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        archive(a, 0);
        restore(a, 0).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RESOURCE_VERSION_CONFLICT"));
        restore(UUID.randomUUID(), 0).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        mvc.perform(post("/api/boards/{b}/tasks/{t}/restore", boardId, a).with(owner()).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    // ------------------------------------------------------------------ eliminar

    @Test
    void rd09_eliminarUnaActivaRenumeraSuGrupo() throws Exception {
        UUID a = create(todo, null, "A"), b = create(todo, null, "B"), c = create(todo, null, "C");
        remove(b, 0).andExpect(status().isNoContent());
        assertThat(order(todo, null)).containsExactly(a, c);
        assertConsecutive(todo, null);
        assertThat(row(c).get("version")).isEqualTo(0L);
        create(doing, null, "B");
    }

    @Test
    void rd10_eliminarUnaArchivadaNoTocaLasActivas() throws Exception {
        UUID a = create(todo, null, "A"), b = create(todo, null, "B");
        archive(a, 0);
        remove(a, 1).andExpect(status().isNoContent());
        assertThat(taskExists(a)).isFalse();
        assertThat(order(todo, null)).containsExactly(b);
        mvc.perform(get("/api/boards/{b}/tasks/archived", boardId).with(owner())).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void rd11_eliminarExigeVersionVigenteYTareaDelTablero() throws Exception {
        UUID a = create(todo, null, "A");
        remove(a, 3).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RESOURCE_VERSION_CONFLICT"));
        remove(UUID.randomUUID(), 0).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/boards/{b}/tasks/{t}", boardId, a).with(owner()).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        assertThat(taskExists(a)).isTrue();
    }

    // ------------------------------------------------------------------ permisos

    @Test
    void rd12_soloElPropietarioRestauraYEliminaYNuncaEnTableroArchivado() throws Exception {
        UUID a = create(todo, null, "A"), b = create(todo, null, "B");
        archive(a, 0);
        restoreAs(a, 1, user(admin, "ADMIN")).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("INSUFFICIENT_PERMISSIONS"));
        restoreAs(a, 1, user(outsider, "USER")).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("BOARD_NOT_FOUND"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/boards/{b}/tasks/{t}", boardId, b).param("expectedVersion", "0")
                        .with(user(admin, "ADMIN")).with(csrf()))
                .andExpect(status().isForbidden());

        jdbc.update("update board set archived_at = now() where id = ?", boardId);
        restore(a, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOARD_ARCHIVED"));
        remove(b, 0).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOARD_ARCHIVED"));
        assertThat(taskExists(b)).isTrue();
        assertThat(row(a).get("archived_at")).isNotNull();
    }

    // ------------------------------------------------------------------ concurrencia (PostgreSQL real)

    @Test
    void rd13_restauracionesConcurrentesRespetanWipYCodigo() throws Exception {
        List<UUID> archived = new ArrayList<>();
        for (int i = 0; i < 6; i++) { UUID t = create(todo, null, "R-" + i); archive(t, 0); archived.add(t); }
        jdbc.update("update board_column set wip_limit = 2, wip_mode = 'STRICT' where id = ?", todo);
        List<Integer> statuses = parallel(6, i -> restore(archived.get(i), 1).andReturn());
        assertThat(statuses.stream().filter(s -> s == 200).count()).isEqualTo(2);
        assertThat(statuses.stream().filter(s -> s == 409).count()).isEqualTo(4);
        assertThat(order(todo, null)).hasSize(2);
        assertConsecutive(todo, null);

        jdbc.update("update board_column set wip_limit = null where id = ?", todo);
        UUID p = create(doing, null, "DUP"); archive(p, 0);
        UUID q = create(doing, null, "dup"); archive(q, 0);
        List<UUID> twins = List.of(p, q);
        List<Integer> codes = parallel(2, i -> restore(twins.get(i), 1).andReturn());
        assertThat(codes).containsExactlyInAnyOrder(200, 409);
    }

    @Test
    void rd14_borradosYMovimientosConcurrentesDejanPosicionesConsecutivas() throws Exception {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 8; i++) ids.add(create(todo, null, "C-" + i));
        List<Integer> statuses = parallel(8, i -> i % 2 == 0
                ? remove(ids.get(i), 0).andReturn()
                : mvc.perform(post("/api/boards/{b}/tasks/{t}/move", boardId, ids.get(i)).with(owner()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":0,\"columnId\":\"" + todo + "\",\"swimlaneId\":null,\"position\":0}"))
                        .andReturn());
        assertThat(statuses).allMatch(s -> s == 204 || s == 200);
        assertThat(order(todo, null)).containsExactlyInAnyOrder(ids.get(1), ids.get(3), ids.get(5), ids.get(7));
        assertConsecutive(todo, null);
    }

    // ------------------------------------------------------------------ utilidades

    private interface Call { MvcResult run(int i) throws Exception; }

    private List<Integer> parallel(int n, Call call) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(n);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                int index = i;
                futures.add(pool.submit(() -> { start.await(); return call.run(index).getResponse().getStatus(); }));
            }
            start.countDown();
            List<Integer> result = new ArrayList<>();
            for (Future<Integer> f : futures) result.add(f.get(30, TimeUnit.SECONDS));
            return result;
        } finally {
            pool.shutdownNow();
        }
    }

    private UUID create(UUID column, UUID swimlane, String code) throws Exception {
        MvcResult result = mvc.perform(post("/api/boards/{b}/tasks", boardId).with(owner()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"columnId\":\"" + column + "\",\"swimlaneId\":" + (swimlane == null ? "null" : "\"" + swimlane + "\"")
                                + ",\"code\":\"" + code + "\",\"title\":\"t\"}"))
                .andExpect(status().isCreated()).andReturn();
        return UUID.fromString(JsonPath.read(result.getResponse().getContentAsString(), "$.task.id"));
    }

    private void archive(UUID task, long version) throws Exception {
        mvc.perform(post("/api/boards/{b}/tasks/{t}/archive", boardId, task)
                        .param("expectedVersion", Long.toString(version)).with(owner()).with(csrf()))
                .andExpect(status().isOk());
    }

    private void archiveColumn(UUID column) throws Exception {
        long version = jdbc.queryForObject("select version from board_column where id = ?", Long.class, column);
        mvc.perform(post("/api/boards/{b}/columns/{c}/archive", boardId, column)
                        .param("expectedVersion", Long.toString(version)).with(owner()).with(csrf()))
                .andExpect(status().isOk());
    }

    private ResultActions restore(UUID task, long version) throws Exception {
        return restoreAs(task, version, owner());
    }

    private ResultActions restoreAs(UUID task, long version,
                                    SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor who) throws Exception {
        return mvc.perform(post("/api/boards/{b}/tasks/{t}/restore", boardId, task)
                .param("expectedVersion", Long.toString(version)).with(who).with(csrf()));
    }

    private ResultActions remove(UUID task, long version) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .delete("/api/boards/{b}/tasks/{t}", boardId, task)
                .param("expectedVersion", Long.toString(version)).with(owner()).with(csrf()));
    }

    private List<UUID> order(UUID column, UUID swimlane) {
        return jdbc.queryForList("""
                select id from task where column_id = ? and swimlane_id is not distinct from ?
                  and archived_at is null order by position""", UUID.class, column, swimlane);
    }

    private void assertConsecutive(UUID column, UUID swimlane) {
        List<Long> positions = jdbc.queryForList("""
                select position from task where column_id = ? and swimlane_id is not distinct from ?
                  and archived_at is null order by position""", Long.class, column, swimlane);
        for (int i = 0; i < positions.size(); i++) assertThat(positions.get(i)).isEqualTo((long) i);
    }

    private Map<String, Object> row(UUID task) {
        return jdbc.queryForMap("select * from task where id = ?", task);
    }

    private long version(UUID task) { return (Long) row(task).get("version"); }

    private boolean taskExists(UUID task) {
        return jdbc.queryForObject("select count(*) from task where id = ?", Long.class, task) == 1;
    }

    private SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor owner() { return user(owner, "USER"); }

    private static SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor user(String name, String role) {
        return SecurityMockMvcRequestPostProcessors.user(name).roles(role);
    }
}

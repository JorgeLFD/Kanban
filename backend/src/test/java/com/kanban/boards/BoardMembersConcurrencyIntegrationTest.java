package com.kanban.boards;

import com.jayway.jsonpath.JsonPath;
import com.kanban.boards.entity.*;
import com.kanban.boards.repository.*;
import com.kanban.boards.service.BoardChildAccessService;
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
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Unidad 2b-2 (diseño 2b §7): concurrencia de la gestión de miembros con PostgreSQL real (criterio 8, servidor, y
 * criterio 7: un miembro retirado no escribe después de la retirada). Sin {@code @Transactional}: cada petición
 * confirma de verdad y las esperas son las del lock de coordinación del tablero (ADR-001 D1).
 */
@SpringBootTest
@ActiveProfiles("test")
class BoardMembersConcurrencyIntegrationTest {
    @Autowired WebApplicationContext context;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired BoardRepository boards;
    @Autowired BoardCoordinationRepository coordination;
    @Autowired BoardMemberRepository members;
    @Autowired BoardColumnRepository columns;
    @Autowired BoardChildAccessService access;

    MockMvc mvc;
    ExecutorService pool;
    String s, owner, manager, worker, candidate;
    UUID boardId, columnId, workerId, candidateId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        pool = Executors.newFixedThreadPool(12);
        s = UUID.randomUUID().toString().substring(0, 8);
        owner = "mc-owner-" + s; manager = "mc-manager-" + s; worker = "mc-worker-" + s; candidate = "mc-cand-" + s;
        tx.executeWithoutResult(st -> {
            AppUser o = users.saveAndFlush(new AppUser(owner, "hash", "Owner", UserRole.USER, owner + "@test.local"));
            AppUser m = users.saveAndFlush(new AppUser(manager, "hash", "Manager", UserRole.USER, manager + "@test.local"));
            AppUser w = users.saveAndFlush(new AppUser(worker, "hash", "Worker", UserRole.USER, worker + "@test.local"));
            AppUser c = users.saveAndFlush(new AppUser(candidate, "hash", "Cand", UserRole.USER, candidate + "@test.local"));
            Board b = boards.saveAndFlush(new Board(o.getId(), "Concurrencia de miembros", null));
            coordination.saveAndFlush(new BoardCoordination(b));
            members.saveAndFlush(BoardMember.owner(b, o));
            members.saveAndFlush(new BoardMember(b, m, EnumSet.of(BoardPermission.MEMBERS_MANAGE,
                    BoardPermission.PERMISSIONS_MANAGE)));
            members.saveAndFlush(new BoardMember(b, w, BoardProfile.BASIC.permissions()));
            boardId = b.getId();
            columnId = columns.saveAndFlush(new BoardColumn(boardId, "Todo", 0)).getId();
            workerId = w.getId();
            candidateId = c.getId();
        });
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        pool.shutdownNow();
        pool.awaitTermination(15, TimeUnit.SECONDS);
        jdbc.update("delete from board where id = ?", boardId);
        jdbc.update("delete from app_user where username like ?", "mc-%-" + s);
    }

    @Test
    void dosCambiosDePermisosConLaMismaVersionPrevaleceElPrimero() throws Exception {
        List<MvcResult> results = parallel(List.of(
                () -> permissions(owner, "[\"TASK_EDIT\"]", 0),
                () -> permissions(manager, "[\"TASK_MOVE\",\"TASK_ARCHIVE\"]", 0)));

        List<Integer> statuses = results.stream().map(r -> r.getResponse().getStatus()).sorted().toList();
        assertThat(statuses).containsExactly(200, 409);
        MvcResult loser = results.stream().filter(r -> r.getResponse().getStatus() == 409).findFirst().orElseThrow();
        assertThat(code(loser)).isEqualTo("RESOURCE_VERSION_CONFLICT");
        MvcResult winner = results.stream().filter(r -> r.getResponse().getStatus() == 200).findFirst().orElseThrow();
        List<String> saved = JsonPath.read(winner.getResponse().getContentAsString(), "$.permissions");

        assertThat(memberVersion(workerId)).isEqualTo(1);
        assertThat(savedPermissions(workerId)).as("en la base queda el que ganó").isEqualTo(saved);
    }

    @Test
    void dosAltasDelMismoUsuarioSoloEntraUna() throws Exception {
        String body = "{\"userId\":\"" + candidateId + "\",\"permissions\":[]}";
        List<MvcResult> results = parallel(List.of(
                () -> mvc.perform(json(post("/api/boards/{b}/members", boardId), owner, body)).andReturn(),
                () -> mvc.perform(json(post("/api/boards/{b}/members", boardId), manager, body)).andReturn(),
                () -> mvc.perform(json(post("/api/boards/{b}/members", boardId), owner, body)).andReturn()));

        assertThat(results.stream().map(r -> r.getResponse().getStatus()).sorted().toList()).containsExactly(201, 409, 409);
        assertThat(results.stream().filter(r -> r.getResponse().getStatus() == 409).map(this::code))
                .containsOnly("MEMBER_ALREADY_EXISTS");
        assertThat(jdbc.queryForObject("select count(*) from board_member where board_id = ? and user_id = ?",
                Long.class, boardId, candidateId)).isEqualTo(1);
    }

    @Test
    void lasEscriturasDeUnMiembroQueEsperanTrasSuRetiradaReciben404() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        Future<?> holder = holdLock(release);

        Future<MvcResult> removal = pool.submit(() -> remove(0));
        waitForBlocked(1);
        List<Future<MvcResult>> writes = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            int index = i;
            writes.add(pool.submit(() -> createTask("AFTER-" + index)));
            waitForBlocked(2 + i);
        }

        release.countDown();
        holder.get(10, TimeUnit.SECONDS);
        assertThat(removal.get(10, TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(204);
        for (Future<MvcResult> write : writes) {
            MvcResult result = write.get(10, TimeUnit.SECONDS);
            assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString()).isEqualTo(404);
            assertThat(code(result)).isEqualTo("BOARD_NOT_FOUND");
        }
        assertThat(taskCount()).as("ninguna escritura después de la retirada").isZero();
    }

    @Test
    void lasEscriturasQueEsperanAntesDeLaRetiradaTerminanAntesQueElla() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        Future<?> holder = holdLock(release);

        List<Future<MvcResult>> writes = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            int index = i;
            writes.add(pool.submit(() -> createTask("BEFORE-" + index)));
            waitForBlocked(1 + i);
        }
        Future<MvcResult> removal = pool.submit(() -> remove(0));
        waitForBlocked(4);

        release.countDown();
        holder.get(10, TimeUnit.SECONDS);
        for (Future<MvcResult> write : writes) assertThat(write.get(10, TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(201);
        assertThat(removal.get(10, TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(204);
        assertThat(taskCount()).isEqualTo(3);
        assertThat(members.existsByIdBoardIdAndIdUserId(boardId, workerId)).isFalse();
    }

    @Test
    void enUnaCarreraLibreCadaEscrituraTerminaAntesDeLaRetiradaORecibe404() throws Exception {
        List<Callable<MvcResult>> calls = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            int index = i;
            calls.add(() -> createTask("RACE-" + index));
        }
        calls.add(5, () -> remove(0));
        List<MvcResult> results = parallel(calls);

        assertThat(results.get(5).getResponse().getStatus()).as("la retirada").isEqualTo(204);
        long created = 0;
        for (int i = 0; i < results.size(); i++) {
            if (i == 5) continue;
            MvcResult result = results.get(i);
            int status = result.getResponse().getStatus();
            assertThat(status).as(result.getResponse().getContentAsString()).isIn(201, 404);
            if (status == 201) created++;
            else assertThat(code(result)).isEqualTo("BOARD_NOT_FOUND");
        }
        assertThat(taskCount()).as("solo existen las que respondieron 201").isEqualTo(created);
        assertThat(members.existsByIdBoardIdAndIdUserId(boardId, workerId)).isFalse();
        assertConsecutivePositions();
    }

    // ------------------------------------------------------------------ ayudantes

    /** T1 toma el lock de coordinación del tablero y lo retiene hasta {@code release}. */
    private Future<?> holdLock(CountDownLatch release) throws InterruptedException {
        CountDownLatch acquired = new CountDownLatch(1);
        UserDetails principal = User.withUsername(owner).password("x").roles("USER").build();
        Future<?> holder = pool.submit(() -> tx.executeWithoutResult(st -> {
            access.lockForWrite(boardId, principal);
            acquired.countDown();
            try {
                release.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        assertThat(acquired.await(5, TimeUnit.SECONDS)).as("T1 adquiere el lock").isTrue();
        return holder;
    }

    /** Espera a que haya {@code expected} transacciones esperando el lock de coordinación de este tablero. */
    private void waitForBlocked(int expected) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            Integer waiting = jdbc.queryForObject("""
                    select count(*) from pg_stat_activity
                    where datname = current_database() and wait_event_type = 'Lock'
                      and query ilike '%board_coordination%'
                    """, Integer.class);
            if (waiting != null && waiting >= expected) return;
            Thread.sleep(50);
        }
        throw new AssertionError("no llegan a esperar " + expected + " transacciones");
    }

    private List<MvcResult> parallel(List<Callable<MvcResult>> calls) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> futures = new ArrayList<>();
        for (Callable<MvcResult> call : calls) futures.add(pool.submit(() -> { start.await(); return call.call(); }));
        start.countDown();
        List<MvcResult> results = new ArrayList<>();
        for (Future<MvcResult> f : futures) results.add(f.get(30, TimeUnit.SECONDS));
        return results;
    }

    private MvcResult permissions(String who, String permissions, long version) throws Exception {
        return mvc.perform(json(put("/api/boards/{b}/members/{u}/permissions", boardId, workerId), who,
                "{\"permissions\":" + permissions + ",\"expectedVersion\":" + version + "}")).andReturn();
    }

    private MvcResult remove(long version) throws Exception {
        return mvc.perform(delete("/api/boards/{b}/members/{u}", boardId, workerId)
                .param("expectedVersion", Long.toString(version)).with(as(manager)).with(csrf())).andReturn();
    }

    private MvcResult createTask(String code) throws Exception {
        return mvc.perform(json(post("/api/boards/{b}/tasks", boardId), worker,
                "{\"columnId\":\"" + columnId + "\",\"swimlaneId\":null,\"code\":\"" + code + "\",\"title\":\"t\"}"))
                .andReturn();
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String who, String body) {
        return request.with(as(who)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private String code(MvcResult result) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(), "$.code");
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private long memberVersion(UUID userId) {
        return jdbc.queryForObject("select version from board_member where board_id = ? and user_id = ?", Long.class,
                boardId, userId);
    }

    private List<String> savedPermissions(UUID userId) {
        Map<String, Object> row = jdbc.queryForMap("select * from board_member where board_id = ? and user_id = ?",
                boardId, userId);
        List<String> granted = new ArrayList<>();
        for (BoardPermission p : BoardPermission.values()) {
            if (Boolean.TRUE.equals(row.get("perm_" + p.name().toLowerCase(Locale.ROOT)))) granted.add(p.name());
        }
        return granted;
    }

    private long taskCount() {
        return jdbc.queryForObject("select count(*) from task where board_id = ?", Long.class, boardId);
    }

    private void assertConsecutivePositions() {
        List<Long> positions = jdbc.queryForList("select position from task where board_id = ? and archived_at is null "
                + "order by position", Long.class, boardId);
        for (int i = 0; i < positions.size(); i++) assertThat(positions.get(i)).isEqualTo((long) i);
    }

    private static SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor as(String name) {
        return SecurityMockMvcRequestPostProcessors.user(name).roles("USER");
    }
}

package com.kanban.boards;

import com.kanban.boards.entity.*;
import com.kanban.boards.repository.*;
import com.kanban.boards.service.BoardChildAccessService;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.junit.jupiter.api.*;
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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import java.util.UUID;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** UC1-01 a UC1-03: coordinación exclusiva por tablero (ADR-001, D1) con PostgreSQL real. */
@SpringBootTest
@ActiveProfiles("test")
class BoardCoordinationIntegrationTest {
    @Autowired WebApplicationContext context;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired BoardRepository boards;
    @Autowired BoardCoordinationRepository coordination;
    @Autowired BoardMemberRepository members;
    @Autowired BoardColumnRepository columns;
    @Autowired BoardChildAccessService access;

    private MockMvc mvc;
    private ExecutorService pool;
    private UUID boardId, columnId;
    private String username;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        pool = Executors.newFixedThreadPool(2);
        username = "coord-" + UUID.randomUUID();
        tx.executeWithoutResult(status -> {
            AppUser owner = users.saveAndFlush(new AppUser(username, "hash", "Coord", UserRole.USER, username + "@test.local"));
            Board board = boards.saveAndFlush(new Board(owner.getId(), "Coordination", null));
            coordination.saveAndFlush(new BoardCoordination(board));
            members.saveAndFlush(BoardMember.owner(board, owner));
            boardId = board.getId();
            columnId = columns.saveAndFlush(new BoardColumn(boardId, "Todo", 0)).getId();
        });
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        pool.shutdownNow();
        pool.awaitTermination(15, TimeUnit.SECONDS);
        jdbc.update("delete from board where id = ?", boardId);
        jdbc.update("delete from app_user where username = ?", username);
    }

    @Test
    void uc1_01_dosEscriturasEnElMismoTableroSeSerializan() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        Future<?> holder = holdLock(release, 10_000);

        Future<MvcResult> writer = pool.submit(() -> rename("Renamed"));
        assertThat(waitForBlockedBackend()).as("T2 espera el lock de coordinación").isTrue();
        assertThat(writer.isDone()).isFalse();

        release.countDown();
        holder.get(10, TimeUnit.SECONDS);
        assertThat(writer.get(10, TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(200);
        assertThat(columnName()).isEqualTo("Renamed");
    }

    @Test
    void uc1_02_lecturaNoEsperaAUnaEscrituraAbierta() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        Future<?> holder = holdLock(release, 10_000);
        try {
            Future<MvcResult> reader = pool.submit(() -> mvc.perform(get("/api/boards/{b}/columns", boardId)
                    .with(user())).andReturn());
            assertThat(reader.get(3, TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(200);
            assertThat(holder.isDone()).as("T1 sigue reteniendo el lock").isFalse();
        } finally {
            release.countDown();
        }
        holder.get(10, TimeUnit.SECONDS);
    }

    @Test
    void uc1_03_lockTimeoutDevuelve409YNoPersisteNada() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        Future<?> holder = holdLock(release, 7_000);

        long start = System.nanoTime();
        MvcResult result = pool.submit(() -> rename("Timeout")).get(15, TimeUnit.SECONDS);
        long waitedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        System.out.println("UC1-03 tiempo de espera hasta el lock_timeout: " + waitedMs + " ms");

        assertThat(result.getResponse().getStatus()).isEqualTo(409);
        assertThat(result.getResponse().getContentAsString()).contains("RESOURCE_VERSION_CONFLICT");
        assertThat(waitedMs).isBetween(4_000L, 6_900L);
        release.countDown();
        holder.get(10, TimeUnit.SECONDS);
        assertThat(columnName()).isEqualTo("Todo");
    }

    /** T1: abre una transacción, toma el lock de coordinación y lo retiene hasta que se libere o pase el máximo. */
    private Future<?> holdLock(CountDownLatch release, long maxHoldMs) throws InterruptedException {
        CountDownLatch acquired = new CountDownLatch(1);
        UserDetails principal = User.withUsername(username).password("x").roles("USER").build();
        Future<?> holder = pool.submit(() -> tx.executeWithoutResult(status -> {
            access.lockForWrite(boardId, principal);
            acquired.countDown();
            try {
                release.await(maxHoldMs, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        assertThat(acquired.await(5, TimeUnit.SECONDS)).as("T1 adquiere el lock").isTrue();
        return holder;
    }

    private MvcResult rename(String name) throws Exception {
        long version = tx.execute(status -> columns.findById(columnId).orElseThrow().getVersion());
        return mvc.perform(put("/api/boards/{b}/columns/{c}", boardId, columnId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"expectedVersion\":" + version + "}")
                .with(user()).with(csrf())).andReturn();
    }

    private boolean waitForBlockedBackend() throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            Integer waiting = jdbc.queryForObject("""
                    select count(*) from pg_stat_activity
                    where datname = current_database() and wait_event_type = 'Lock'
                      and query ilike '%board_coordination%'
                    """, Integer.class);
            if (waiting != null && waiting > 0) return true;
            Thread.sleep(100);
        }
        return false;
    }

    private String columnName() {
        return tx.execute(status -> columns.findById(columnId).orElseThrow().getName());
    }

    private SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor user() {
        return SecurityMockMvcRequestPostProcessors.user(username).roles("USER");
    }
}

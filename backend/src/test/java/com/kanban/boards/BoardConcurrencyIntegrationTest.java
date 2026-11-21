package com.kanban.boards;

import com.kanban.boards.entity.*;
import com.kanban.boards.repository.*;
import com.kanban.boards.service.BoardService;
import com.kanban.boards.service.ColumnService;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.security.core.userdetails.User;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "logging.level.org.hibernate.SQL=DEBUG",
        "logging.level.org.hibernate.orm.jdbc.bind=TRACE"
})
class BoardConcurrencyIntegrationTest {
    @Autowired UserRepository users;
    @Autowired BoardRepository boards;
    @Autowired BoardCoordinationRepository coordination;
    @Autowired BoardMemberRepository members;
    @Autowired BoardColumnRepository columns;
    @Autowired BoardService boardService;
    @Autowired ColumnService columnService;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired JdbcTemplate jdbc;

    @Test
    void operacionHijaMantieneForShare_yArchivadoEsperaHastaCommit() throws Exception {
        Fixture fixture = fixture(1);
        User.UserBuilder principal = User.withUsername(fixture.username()).roles("USER");
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch shareAcquired = new CountDownLatch(1);
        CountDownLatch releaseShare = new CountDownLatch(1);
        CountDownLatch lifecycleReady = new CountDownLatch(1);
        AtomicReference<Throwable> childFailure = new AtomicReference<>();
        AtomicReference<Throwable> lifecycleFailure = new AtomicReference<>();
        AtomicReference<Integer> childPid = new AtomicReference<>();
        AtomicReference<Integer> lifecyclePid = new AtomicReference<>();

        Future<?> child = executor.submit(() -> {
            try {
                tx.executeWithoutResult(status -> {
                    coordination.findByBoardIdForShare(fixture.boardId()).orElseThrow();
                    childPid.set(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                    shareAcquired.countDown();
                    await(releaseShare);
                });
            } catch (Throwable error) {
                childFailure.set(error);
            }
        });

        Future<?> lifecycle = executor.submit(() -> {
            try {
                await(shareAcquired);
                tx.executeWithoutResult(status -> {
                    users.findByUsername(fixture.username()).orElseThrow();
                    lifecyclePid.set(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                    lifecycleReady.countDown();
                    boardService.archive(fixture.boardId(), 0, principal.build());
                });
            } catch (Throwable error) {
                lifecycleFailure.set(error);
            }
        });

        await(shareAcquired);
        await(lifecycleReady);
        awaitLockObservation(fixture.boardId(), childPid.get(), lifecyclePid.get(), Duration.ofSeconds(10));
        List<Map<String, Object>> beforeRelease = lockSnapshot(fixture.boardId(), childPid.get(), lifecyclePid.get());
        assertThat(beforeRelease).anyMatch(row -> Objects.equals(row.get("blocked_pid"), lifecyclePid.get())
                && Objects.equals(row.get("blocking_pid"), childPid.get()));
        assertThat(beforeRelease).anyMatch(row -> "transactionid".equals(row.get("locktype"))
                && Boolean.FALSE.equals(row.get("waiting_granted")));
        assertThat(childPid).hasValueSatisfying(pid -> assertThat(pid).isPositive());

        releaseShare.countDown();
        child.get(20, TimeUnit.SECONDS);
        lifecycle.get(20, TimeUnit.SECONDS);
        executor.shutdownNow();

        assertThat(childFailure).hasValue(null);
        assertThat(lifecycleFailure).hasValue(null);
        assertThat(boards.findById(fixture.boardId()).orElseThrow().getArchivedAt()).isNotNull();
    }

    @Test
    void dosConfiguracionesWipConcurrentesSeSerializanPorLaMismaColumna() throws Exception {
        Fixture fixture = fixture(1);
        UUID columnId = fixture.columnIds().getFirst();
        User.UserBuilder principal = User.withUsername(fixture.username()).roles("USER");
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch firstLock = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        AtomicReference<Throwable> firstFailure = new AtomicReference<>();
        AtomicReference<Throwable> secondFailure = new AtomicReference<>();

        Future<?> first = executor.submit(() -> runColumnLock(tx, columnId, firstLock, releaseFirst, firstFailure, () ->
                columnService.configureWip(fixture.boardId(), columnId,
                        new com.kanban.boards.dto.ColumnWipRequest(3, WipMode.STRICT, 0L), principal.build())));
        Future<?> second = executor.submit(() -> {
            try {
                await(firstLock);
                tx.executeWithoutResult(status -> columnService.configureWip(fixture.boardId(), columnId,
                        new com.kanban.boards.dto.ColumnWipRequest(4, WipMode.STRICT, 0L), principal.build()));
            } catch (Throwable error) {
                secondFailure.set(error);
            }
        });

        await(firstLock);
        awaitLockObservation("board_column", 2, Duration.ofSeconds(10));
        releaseFirst.countDown();
        first.get(20, TimeUnit.SECONDS);
        second.get(20, TimeUnit.SECONDS);
        executor.shutdownNow();

        assertThat(firstFailure).hasValue(null);
        assertThat(secondFailure).hasValueSatisfying(error ->
                assertThat(error.getMessage()).contains("RESOURCE_VERSION_CONFLICT"));
        BoardColumn result = columns.findById(columnId).orElseThrow();
        assertThat(result.getWipMode()).isEqualTo(WipMode.STRICT);
        assertThat(result.getWipLimit()).isEqualTo(3);
    }

    @Test
    void bloqueosDeVariasColumnasUsanOrdenUuidAscendenteSinDeadlockEnElEscenarioProbado() throws Exception {
        Fixture fixture = fixture(3);
        List<UUID> ids = new ArrayList<>(fixture.columnIds());
        ids.sort(UUID::compareTo);
        List<UUID> reverse = new ArrayList<>(ids);
        Collections.reverse(reverse);
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);

        Callable<Void> lockAll = () -> {
            await(start);
            tx.executeWithoutResult(status -> columns.findAllForUpdate(fixture.boardId()));
            return null;
        };
        Future<Void> forward = executor.submit(lockAll);
        Future<Void> backward = executor.submit(lockAll);
        start.countDown();
        assertThatCode(() -> {
            forward.get(20, TimeUnit.SECONDS);
            backward.get(20, TimeUnit.SECONDS);
        }).doesNotThrowAnyException();
        executor.shutdownNow();

        String sqlEvidence = "select id, position from board_column where board_id = '" + fixture.boardId() + "' order by id";
        assertThat(jdbc.queryForList(sqlEvidence)).extracting(row -> row.get("id").toString()).isSortedAccordingTo(String::compareTo);
    }

    private void runColumnLock(TransactionTemplate tx, UUID columnId, CountDownLatch acquired,
                               CountDownLatch release, AtomicReference<Throwable> failure, Runnable work) {
        try {
            tx.executeWithoutResult(status -> {
                columns.findByIdAndBoardIdForUpdate(columnId, fixtureBoardId(columnId)).orElseThrow();
                acquired.countDown();
                await(release);
                work.run();
            });
        } catch (Throwable error) {
            failure.set(error);
        }
    }

    private UUID fixtureBoardId(UUID columnId) {
        return columns.findById(columnId).orElseThrow().getBoardId();
    }

    private Fixture fixture(int columnCount) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        return tx.execute(status -> {
            String suffix = Long.toString(System.nanoTime());
            AppUser owner = users.saveAndFlush(new AppUser("concurrency-" + suffix, "hash", "Concurrency", UserRole.USER,
                    "concurrency-" + suffix + "@test.local"));
            Board board = boards.saveAndFlush(new Board(owner.getId(), "Concurrency", null));
            coordination.saveAndFlush(new BoardCoordination(board));
            members.saveAndFlush(new BoardMember(board, owner));
            List<UUID> ids = new ArrayList<>();
            for (int i = 0; i < columnCount; i++) {
                ids.add(columns.saveAndFlush(new BoardColumn(board.getId(), "C" + i, i)).getId());
            }
            return new Fixture(owner.getUsername(), board.getId(), ids);
        });
    }

    private List<Map<String, Object>> lockSnapshot(UUID boardId, int childPid, int lifecyclePid) {
        return jdbc.queryForList("""
                with expected as (
                    select ?::uuid as board_id, ?::integer as child_pid,
                           ?::integer as lifecycle_pid
                )
                select waiting.pid as blocked_pid, holder.pid as blocking_pid,
                       waiting.locktype, waiting.transactionid,
                       waiting.granted as waiting_granted,
                       holder.granted as holder_granted,
                       blocked.wait_event_type, blocked.wait_event,
                       child.state as child_state, lifecycle.state as lifecycle_state
                from expected e
                join pg_locks waiting on waiting.pid = e.lifecycle_pid
                    and waiting.locktype = 'transactionid'
                    and waiting.mode = 'ShareLock'
                    and not waiting.granted
                join pg_locks holder on holder.pid = e.child_pid
                    and holder.locktype = 'transactionid'
                    and holder.mode = 'ExclusiveLock'
                    and holder.transactionid = waiting.transactionid
                    and holder.granted
                join pg_stat_activity blocked on blocked.pid = waiting.pid
                join pg_stat_activity child on child.pid = e.child_pid
                join pg_stat_activity lifecycle on lifecycle.pid = e.lifecycle_pid
                where e.child_pid = any(pg_blocking_pids(waiting.pid))
                  and exists (
                      select 1 from board_coordination bc where bc.board_id = e.board_id
                  )
                  and exists (
                      select 1 from pg_locks l
                      where l.pid = e.child_pid
                        and l.relation = 'board_coordination'::regclass
                        and l.mode = 'RowShareLock'
                        and l.granted
                  )
                  and exists (
                      select 1 from pg_locks l
                      where l.pid = e.lifecycle_pid
                        and l.relation = 'board_coordination'::regclass
                        and l.mode = 'RowShareLock'
                        and l.granted
                  )
                """, boardId, childPid, lifecyclePid);
    }

    private void awaitLockObservation(UUID boardId, int childPid, int lifecyclePid, Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (!lockSnapshot(boardId, childPid, lifecyclePid).isEmpty()) return;
            Thread.yield();
        }
        throw new AssertionError("No se observó la espera PostgreSQL en pg_locks/pg_stat_activity para board_coordination");
    }

    private void awaitLockObservation(String relation, int minimumParticipants, Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    select pid, wait_event_type, wait_event, state, query, xact_start,
                           pg_blocking_pids(pid) as blocking_pids
                    from pg_stat_activity
                    where pid <> pg_backend_pid()
                      and (wait_event_type = 'Lock' or wait_event = 'transactionid'
                           or query ilike '%board_coordination%'
                           or query ilike '%board_column%')
                    """);
            long participants = rows.stream()
                    .filter(row -> String.valueOf(row.get("query"))
                            .toLowerCase(Locale.ROOT)
                            .contains(relation.toLowerCase(Locale.ROOT)))
                    .count();
            if (participants >= minimumParticipants && rows.stream().anyMatch(row ->
                    "Lock".equals(row.get("wait_event_type"))
                            || "transactionid".equals(row.get("wait_event")))) {
                return;
            }
            Thread.yield();
        }
        throw new AssertionError("No se observó la espera PostgreSQL en pg_locks/pg_stat_activity para " + relation);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(20, TimeUnit.SECONDS)) throw new AssertionError("Barrera no alcanzada");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new AssertionError(error);
        }
    }

    private record Fixture(String username, UUID boardId, List<UUID> columnIds) { }
}
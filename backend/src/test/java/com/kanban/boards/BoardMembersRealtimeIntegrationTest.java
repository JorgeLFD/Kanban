package com.kanban.boards;

import com.jayway.jsonpath.JsonPath;
import com.kanban.boards.dto.UpdateMemberPermissionsRequest;
import com.kanban.boards.entity.*;
import com.kanban.boards.realtime.BoardSessionRegistry;
import com.kanban.boards.repository.*;
import com.kanban.boards.service.BoardMemberService;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.scheduling.concurrent.ConcurrentTaskScheduler;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.WebSocketClient;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unidad 2b-2 (diseño 2b §5 y §7): avisos de miembros y corte del tiempo real con servidor HTTP real, sesión real y
 * STOMP sobre WebSocket real (criterios 7 y 8, servidor).
 *
 * <p>El cliente WebSocket de la prueba está envuelto para registrar el {@link CloseStatus} con el que el servidor
 * cierra cada conexión: así se comprueba el código 4403, y de paso que el id de sesión STOMP con el que se apunta la
 * suscripción es el de la conexión que se cierra (diseño §5.2, punto 2).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class BoardMembersRealtimeIntegrationTest {
    private static final String PASSWORD = "Members-Realtime-2026";

    @LocalServerPort int port;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired UserRepository users;
    @Autowired BoardRepository boards;
    @Autowired BoardCoordinationRepository coordination;
    @Autowired BoardMemberRepository members;
    @Autowired BoardColumnRepository columns;
    @Autowired BoardMemberService memberService;
    @Autowired SimpUserRegistry userRegistry;

    private final List<WebSocketStompClient> clients = new ArrayList<>();
    private String s, owner, watcher, worker, candidate;
    private UUID boardId, otherBoardId, columnId, otherColumnId, workerId, candidateId, watcherId;

    @BeforeEach
    void setUp() {
        s = UUID.randomUUID().toString().substring(0, 8);
        owner = "mrt-owner-" + s; watcher = "mrt-watch-" + s; worker = "mrt-work-" + s; candidate = "mrt-cand-" + s;
        String hash = encoder.encode(PASSWORD);
        tx.executeWithoutResult(st -> {
            AppUser o = users.saveAndFlush(new AppUser(owner, hash, "Owner", UserRole.USER, owner + "@test.local"));
            AppUser w = users.saveAndFlush(new AppUser(watcher, hash, "Watcher", UserRole.USER, watcher + "@test.local"));
            AppUser k = users.saveAndFlush(new AppUser(worker, hash, "Worker", UserRole.USER, worker + "@test.local"));
            AppUser c = users.saveAndFlush(new AppUser(candidate, hash, "Cand", UserRole.USER, candidate + "@test.local"));
            Board b = boards.saveAndFlush(new Board(o.getId(), "Miembros en tiempo real", null));
            coordination.saveAndFlush(new BoardCoordination(b));
            members.saveAndFlush(BoardMember.owner(b, o));
            members.saveAndFlush(new BoardMember(b, w));
            members.saveAndFlush(new BoardMember(b, k, BoardProfile.BASIC.permissions()));
            Board other = boards.saveAndFlush(new Board(o.getId(), "Otro tablero", null));
            coordination.saveAndFlush(new BoardCoordination(other));
            members.saveAndFlush(BoardMember.owner(other, o));
            members.saveAndFlush(new BoardMember(other, k));
            boardId = b.getId();
            otherBoardId = other.getId();
            columnId = columns.saveAndFlush(new BoardColumn(boardId, "Todo", 0)).getId();
            otherColumnId = columns.saveAndFlush(new BoardColumn(otherBoardId, "Todo", 0)).getId();
            workerId = k.getId();
            candidateId = c.getId();
            watcherId = w.getId();
        });
    }

    @AfterEach
    void tearDown() {
        clients.forEach(WebSocketStompClient::stop);
        jdbc.update("delete from board where id in (?, ?)", boardId, otherBoardId);
        jdbc.update("delete from app_user where username like ?", "mrt-%-" + s);
    }

    @Test
    void losCincoAvisosDeMiembrosLleganALosSuscritos() throws Exception {
        Browser ownerBrowser = Browser.login(port, owner);
        Connection watching = subscribe(Browser.login(port, watcher), boardId);
        Connection ownerTab = subscribe(Browser.login(port, owner), boardId);

        HttpResponse<String> added = ownerBrowser.postJson("/api/boards/" + boardId + "/members",
                "{\"userId\":\"" + candidateId + "\",\"permissions\":[]}");
        assertThat(added.statusCode()).isEqualTo(201);
        HttpResponse<String> changed = ownerBrowser.putJson("/api/boards/" + boardId + "/members/" + candidateId
                + "/permissions", "{\"permissions\":[\"TASK_EDIT\"],\"expectedVersion\":0}");
        assertThat(changed.statusCode()).isEqualTo(200);
        assertThat(Browser.login(port, candidate).postJson("/api/boards/" + boardId + "/leave", "").statusCode())
                .isEqualTo(204);
        assertThat(ownerBrowser.delete("/api/boards/" + boardId + "/members/" + workerId + "?expectedVersion=0")
                .statusCode()).isEqualTo(204);
        long boardVersion = jdbc.queryForObject("select version from board where id = ?", Long.class, boardId);
        HttpResponse<String> transferred = ownerBrowser.postJson("/api/boards/" + boardId + "/transfer-ownership",
                "{\"newOwnerId\":\"" + watcherId + "\",\"expectedVersion\":" + boardVersion + "}");
        assertThat(transferred.statusCode()).as(transferred.body()).isEqualTo(200);
        assertThat(JsonPath.<String>read(transferred.body(), "$.ownerId")).isEqualTo(watcherId.toString());

        for (Connection connection : List.of(watching, ownerTab)) {
            Map<String, Map<String, Object>> byType = connection.next(5);
            assertThat(byType.keySet()).containsExactlyInAnyOrder("MEMBER_ADDED", "MEMBER_PERMISSIONS_CHANGED",
                    "MEMBER_LEFT", "MEMBER_REMOVED", "OWNERSHIP_TRANSFERRED");
            assertThat(byType.get("MEMBER_ADDED")).containsEntry("entityId", candidateId.toString())
                    .containsEntry("version", 0).containsEntry("actor", owner).containsEntry("boardId", boardId.toString());
            assertThat(byType.get("MEMBER_PERMISSIONS_CHANGED")).containsEntry("entityId", candidateId.toString())
                    .containsEntry("version", 1);
            assertThat(byType.get("MEMBER_LEFT")).containsEntry("entityId", candidateId.toString())
                    .containsEntry("actor", candidate).containsEntry("version", null);
            assertThat(byType.get("MEMBER_REMOVED")).containsEntry("entityId", workerId.toString())
                    .containsEntry("version", null);
            assertThat(byType.get("OWNERSHIP_TRANSFERRED")).containsEntry("entityId", watcherId.toString())
                    .containsEntry("version", 1);
            assertThat(connection.poll(300)).as("ningún aviso de más").isNull();
            assertThat(connection.isOpen()).as("a quien sigue siendo miembro no se le corta").isTrue();
        }
    }

    @Test
    void alRetirarAUnMiembroSuConexionSeCierraCon4403YNoRecibeMas() throws Exception {
        Browser ownerBrowser = Browser.login(port, owner);
        Browser workerBrowser = Browser.login(port, worker);
        Connection workerTab = subscribe(workerBrowser, boardId);
        Connection workerOtherBoard = subscribe(workerBrowser, otherBoardId);
        Connection watching = subscribe(Browser.login(port, watcher), boardId);

        long start = System.nanoTime();
        assertThat(ownerBrowser.delete("/api/boards/" + boardId + "/members/" + workerId + "?expectedVersion=0")
                .statusCode()).isEqualTo(204);
        CloseStatus closed = workerTab.awaitClose(2_000);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        assertThat(closed).as("se cierra en menos de 2 s").isNotNull();
        assertThat(closed.getCode()).isEqualTo(BoardSessionRegistry.ACCESS_REVOKED_CODE);
        assertThat(elapsedMs).isLessThan(2_000);

        // Después del corte no le llega nada; a quien sigue, sí.
        createTask(ownerBrowser, boardId, columnId, "RT-AFTER");
        workerTab.drain();
        assertThat(watching.next(2).keySet()).containsExactlyInAnyOrder("MEMBER_REMOVED", "TASK_CREATED");
        assertThat(workerTab.poll(500)).as("ningún aviso tras el corte").isNull();

        // Su conexión a otro tablero sigue viva y recibe avisos de ese tablero.
        assertThat(workerOtherBoard.isOpen()).isTrue();
        createTask(ownerBrowser, otherBoardId, otherColumnId, "RT-OTHER");
        assertThat(workerOtherBoard.next()).containsEntry("type", "TASK_CREATED")
                .containsEntry("boardId", otherBoardId.toString());

        // Una suscripción nueva al tablero se rechaza: el servidor corta la sesión STOMP.
        Connection again = connect(workerBrowser);
        again.session().subscribe("/topic/boards/" + boardId, again);
        assertThat(again.awaitDisconnected()).as("suscripción rechazada").isTrue();
    }

    @Test
    void alSalirSeCortanSusOtrasPestanasDeEseTablero() throws Exception {
        Browser workerBrowser = Browser.login(port, worker);
        Connection otherTab = subscribe(Browser.login(port, worker), boardId);
        Connection otherBoard = subscribe(workerBrowser, otherBoardId);

        assertThat(workerBrowser.postJson("/api/boards/" + boardId + "/leave", "").statusCode()).isEqualTo(204);
        CloseStatus closed = otherTab.awaitClose(2_000);
        assertThat(closed).isNotNull();
        assertThat(closed.getCode()).isEqualTo(4403);
        assertThat(otherBoard.isOpen()).isTrue();
    }

    @Test
    void unaRetiradaQueHaceRollbackNoAvisaNiCorta() throws Exception {
        Browser ownerBrowser = Browser.login(port, owner);
        Connection workerTab = subscribe(Browser.login(port, worker), boardId);
        Connection watching = subscribe(Browser.login(port, watcher), boardId);

        var principal = User.withUsername(owner).password("x").roles("USER").build();
        tx.executeWithoutResult(st -> {
            memberService.remove(boardId, workerId, 0, principal);
            st.setRollbackOnly();
        });
        assertThat(members.existsByIdBoardIdAndIdUserId(boardId, workerId)).as("sigue siendo miembro").isTrue();

        // Tampoco un cambio de permisos que hace rollback avisa.
        tx.executeWithoutResult(st -> {
            memberService.updatePermissions(boardId, workerId,
                    new UpdateMemberPermissionsRequest(List.of(BoardPermission.TASK_EDIT), 0L), principal);
            st.setRollbackOnly();
        });

        // Si hubiera un aviso o un corte pendiente, llegaría antes que este.
        createTask(ownerBrowser, boardId, columnId, "RT-OK");
        for (Connection connection : List.of(workerTab, watching)) {
            assertThat(connection.next()).containsEntry("type", "TASK_CREATED");
            assertThat(connection.poll(500)).isNull();
        }
        assertThat(workerTab.awaitClose(300)).as("no se cortó").isNull();
        assertThat(workerTab.isOpen()).isTrue();
    }

    /**
     * Criterio 8 con dos personas distintas, ninguna propietaria: cada una ve al momento lo que hace la otra y, si
     * editan la misma tarea a la vez con la misma versión, prevalece la primera y la segunda recibe 409.
     */
    @Test
    void dosMiembrosVenLosCambiosDelOtroYSiChocanPrevaleceElPrimero() throws Exception {
        jdbc.update("update board_member set perm_task_edit = true, perm_task_move = true where board_id = ? and user_id = ?",
                boardId, watcherId);
        Browser workerBrowser = Browser.login(port, worker);
        Browser watcherBrowser = Browser.login(port, watcher);
        Connection workerTab = subscribe(workerBrowser, boardId);
        Connection watcherTab = subscribe(watcherBrowser, boardId);

        HttpResponse<String> created = workerBrowser.postJson("/api/boards/" + boardId + "/tasks",
                "{\"columnId\":\"" + columnId + "\",\"swimlaneId\":null,\"code\":\"DUO-1\",\"title\":\"Inicial\"}");
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        String taskId = JsonPath.read(created.body(), "$.task.id");
        assertThat(watcherTab.next()).as("el otro miembro ve la tarea nueva").containsEntry("type", "TASK_CREATED")
                .containsEntry("actor", worker).containsEntry("entityId", taskId);
        assertThat(workerTab.next()).containsEntry("type", "TASK_CREATED");

        String path = "/api/boards/" + boardId + "/tasks/" + taskId;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService both = Executors.newFixedThreadPool(2);
        try {
            Future<HttpResponse<String>> byWorker = both.submit(() -> {
                start.await();
                return workerBrowser.patchJson(path, "{\"expectedVersion\":0,\"code\":\"DUO-1\",\"title\":\"De Worker\"}");
            });
            Future<HttpResponse<String>> byWatcher = both.submit(() -> {
                start.await();
                return watcherBrowser.patchJson(path, "{\"expectedVersion\":0,\"code\":\"DUO-1\",\"title\":\"De Watcher\"}");
            });
            start.countDown();
            HttpResponse<String> w = byWorker.get(10, TimeUnit.SECONDS);
            HttpResponse<String> v = byWatcher.get(10, TimeUnit.SECONDS);

            assertThat(List.of(w.statusCode(), v.statusCode())).containsExactlyInAnyOrder(200, 409);
            HttpResponse<String> loser = w.statusCode() == 409 ? w : v;
            assertThat(JsonPath.<String>read(loser.body(), "$.code")).isEqualTo("RESOURCE_VERSION_CONFLICT");
            String winner = w.statusCode() == 200 ? worker : watcher;
            String winnerTitle = w.statusCode() == 200 ? "De Worker" : "De Watcher";
            assertThat(jdbc.queryForObject("select title from task where id = ?::uuid", String.class, taskId))
                    .as("en la base queda el primero").isEqualTo(winnerTitle);

            for (Connection connection : List.of(workerTab, watcherTab)) {
                assertThat(connection.next()).as("los dos ven el cambio que prevaleció")
                        .containsEntry("type", "TASK_UPDATED").containsEntry("actor", winner).containsEntry("version", 1);
                assertThat(connection.poll(300)).as("el rechazado no avisa").isNull();
            }
        } finally {
            both.shutdownNow();
        }
    }

    // ------------------------------------------------------------------ utilidades

    private static void createTask(Browser browser, UUID board, UUID column, String code) throws Exception {
        HttpResponse<String> created = browser.postJson("/api/boards/" + board + "/tasks",
                "{\"columnId\":\"" + column + "\",\"swimlaneId\":null,\"code\":\"" + code + "\",\"title\":\"t\"}");
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    }

    /** Conecta y se suscribe; espera a que el servidor tenga la suscripción (el broker simple no envía RECEIPT). */
    private Connection subscribe(Browser browser, UUID board) throws Exception {
        Connection connection = connect(browser);
        int before = subscriptionCount(board);
        connection.session().subscribe("/topic/boards/" + board, connection);
        for (int i = 0; i < 50 && subscriptionCount(board) == before; i++) Thread.sleep(100);
        assertThat(subscriptionCount(board)).as("suscripción registrada").isGreaterThan(before);
        return connection;
    }

    private int subscriptionCount(UUID board) {
        String destination = "/topic/boards/" + board;
        return (int) userRegistry.getUsers().stream().flatMap(u -> u.getSessions().stream())
                .flatMap(sess -> sess.getSubscriptions().stream())
                .filter(sub -> destination.equals(sub.getDestination())).count();
    }

    /** Una conexión STOMP propia, con su cliente WebSocket envuelto para ver el código de cierre. */
    private Connection connect(Browser browser) throws Exception {
        Connection connection = new Connection();
        WebSocketStompClient stomp = new WebSocketStompClient(new ClosingRecorder(connection));
        stomp.setMessageConverter(new JacksonJsonMessageConverter());
        stomp.setTaskScheduler(new ConcurrentTaskScheduler(Executors.newSingleThreadScheduledExecutor()));
        clients.add(stomp);
        WebSocketHttpHeaders handshake = new WebSocketHttpHeaders();
        handshake.add("Cookie", browser.sessionCookie());
        connection.session = stomp.connectAsync(URI.create("ws://localhost:" + port + "/ws"), handshake,
                new StompHeaders(), new StompSessionHandlerAdapter() { }).get(5, TimeUnit.SECONDS);
        return connection;
    }

    /** Cliente WebSocket que anota el {@link CloseStatus} con el que se cierra la conexión. */
    private static final class ClosingRecorder implements WebSocketClient {
        private final StandardWebSocketClient delegate = new StandardWebSocketClient();
        private final Connection connection;

        ClosingRecorder(Connection connection) { this.connection = connection; }

        @Override
        public CompletableFuture<WebSocketSession> execute(WebSocketHandler handler, String uriTemplate, Object... vars) {
            return delegate.execute(record(handler), uriTemplate, vars);
        }

        @Override
        public CompletableFuture<WebSocketSession> execute(WebSocketHandler handler, WebSocketHttpHeaders headers, URI uri) {
            return delegate.execute(record(handler), headers, uri);
        }

        private WebSocketHandler record(WebSocketHandler handler) {
            return new WebSocketHandlerDecorator(handler) {
                @Override
                public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
                    connection.closes.add(status);
                    super.afterConnectionClosed(session, status);
                }
            };
        }
    }

    /** Sesión STOMP, avisos recibidos y cierre de la conexión. */
    private static final class Connection implements StompFrameHandler {
        private final BlockingQueue<Map<String, Object>> received = new LinkedBlockingQueue<>();
        private final BlockingQueue<CloseStatus> closes = new LinkedBlockingQueue<>();
        private StompSession session;

        StompSession session() { return session; }

        boolean isOpen() { return session.isConnected() && closes.isEmpty(); }

        @Override public Type getPayloadType(StompHeaders headers) { return Map.class; }

        @Override
        @SuppressWarnings("unchecked")
        public void handleFrame(StompHeaders headers, Object payload) { received.add((Map<String, Object>) payload); }

        Map<String, Object> next() throws InterruptedException {
            Map<String, Object> event = received.poll(5, TimeUnit.SECONDS);
            assertThat(event).as("llega un aviso").isNotNull();
            return event;
        }

        Map<String, Object> poll(long millis) throws InterruptedException {
            return received.poll(millis, TimeUnit.MILLISECONDS);
        }

        /** Los {@code count} siguientes avisos por tipo: el broker no garantiza el orden entre peticiones distintas. */
        Map<String, Map<String, Object>> next(int count) throws InterruptedException {
            Map<String, Map<String, Object>> byType = new HashMap<>();
            for (int i = 0; i < count; i++) {
                Map<String, Object> event = next();
                byType.put(String.valueOf(event.get("type")), event);
            }
            return byType;
        }

        /** Descarta lo recibido antes del corte (el propio MEMBER_REMOVED puede llegar antes que el cierre). */
        void drain() { received.clear(); }

        CloseStatus awaitClose(long millis) throws InterruptedException {
            return closes.poll(millis, TimeUnit.MILLISECONDS);
        }

        boolean awaitDisconnected() throws InterruptedException {
            for (int i = 0; i < 50; i++) {
                if (!session.isConnected()) return true;
                Thread.sleep(100);
            }
            return false;
        }
    }

    /** Cliente HTTP con cookies, como un navegador: sesión y token CSRF reales. */
    private record Browser(int port, HttpClient http, CookieManager cookies) {
        static Browser login(int port, String username) throws Exception {
            CookieManager cookies = new CookieManager();
            Browser browser = new Browser(port, HttpClient.newBuilder().cookieHandler(cookies).build(), cookies);
            browser.send(HttpRequest.newBuilder(browser.uri("/api/auth/me")).GET());
            HttpResponse<String> login = browser.postJson("/api/auth/login",
                    "{\"username\":\"" + username + "\",\"password\":\"" + PASSWORD + "\"}");
            assertThat(login.statusCode()).as("login de " + username).isEqualTo(200);
            return browser;
        }

        HttpResponse<String> postJson(String path, String body) throws Exception {
            return send(json(path).POST(HttpRequest.BodyPublishers.ofString(body)));
        }

        HttpResponse<String> putJson(String path, String body) throws Exception {
            return send(json(path).PUT(HttpRequest.BodyPublishers.ofString(body)));
        }

        HttpResponse<String> patchJson(String path, String body) throws Exception {
            return send(json(path).method("PATCH", HttpRequest.BodyPublishers.ofString(body)));
        }

        HttpResponse<String> delete(String path) throws Exception {
            return send(json(path).DELETE());
        }

        String sessionCookie() {
            return "JSESSIONID=" + cookie("JSESSIONID");
        }

        private HttpRequest.Builder json(String path) {
            return HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json")
                    .header("X-XSRF-TOKEN", cookie("XSRF-TOKEN"));
        }

        private String cookie(String name) {
            return cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals(name))
                    .map(HttpCookie::getValue).findFirst().orElseThrow(() -> new AssertionError("sin cookie " + name));
        }

        private URI uri(String path) { return URI.create("http://localhost:" + port + path); }

        private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }
}

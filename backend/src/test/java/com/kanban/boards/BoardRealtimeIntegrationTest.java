package com.kanban.boards;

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
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tiempo real (Rev18 §11, Rev3.4 §17.6) con servidor HTTP real, sesión real y STOMP sobre WebSocket real:
 * avisos solo tras el commit, ninguno tras un rollback, y suscripción limitada a quien puede leer el tablero.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class BoardRealtimeIntegrationTest {
    private static final String PASSWORD = "Realtime-Test-2026";

    @LocalServerPort int port;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired UserRepository users;
    @Autowired BoardRepository boards;
    @Autowired BoardCoordinationRepository coordination;
    @Autowired BoardMemberRepository members;
    @Autowired BoardColumnRepository columns;
    @Autowired org.springframework.messaging.simp.user.SimpUserRegistry userRegistry;

    private WebSocketStompClient stomp;
    private UUID boardId, columnId;
    private String owner, admin, outsider;

    @BeforeEach
    void setUp() {
        stomp = new WebSocketStompClient(new StandardWebSocketClient());
        stomp.setMessageConverter(new JacksonJsonMessageConverter());
        String s = UUID.randomUUID().toString().substring(0, 8);
        owner = "rt-owner-" + s; admin = "rt-admin-" + s; outsider = "rt-out-" + s;
        String hash = encoder.encode(PASSWORD);
        tx.executeWithoutResult(st -> {
            AppUser o = users.saveAndFlush(new AppUser(owner, hash, owner, UserRole.USER, owner + "@test.local"));
            users.saveAndFlush(new AppUser(admin, hash, admin, UserRole.ADMIN, admin + "@test.local"));
            users.saveAndFlush(new AppUser(outsider, hash, outsider, UserRole.USER, outsider + "@test.local"));
            Board b = boards.saveAndFlush(new Board(o.getId(), "Tiempo real", null));
            coordination.saveAndFlush(new BoardCoordination(b));
            members.saveAndFlush(BoardMember.owner(b, o));
            boardId = b.getId();
            columnId = columns.saveAndFlush(new BoardColumn(boardId, "Todo", 0)).getId();
        });
    }

    @AfterEach
    void tearDown() {
        stomp.stop();
        jdbc.update("delete from board where id = ?", boardId);
        jdbc.update("delete from app_user where username in (?, ?, ?)", owner, admin, outsider);
    }

    @Test
    void rt01_unaEscrituraConfirmadaLlegaAlPropietarioYAlAdmin() throws Exception {
        Browser ownerBrowser = Browser.login(port, owner);
        Inbox ownerInbox = subscribe(Browser.login(port, owner));
        Inbox adminInbox = subscribe(Browser.login(port, admin));

        HttpResponse<String> created = ownerBrowser.postJson("/api/boards/" + boardId + "/tasks",
                "{\"columnId\":\"" + columnId + "\",\"swimlaneId\":null,\"code\":\"RT-1\",\"title\":\"t\"}");
        assertThat(created.statusCode()).isEqualTo(201);

        for (Inbox inbox : new Inbox[]{ownerInbox, adminInbox}) {
            Map<String, Object> event = inbox.next();
            assertThat(event).containsEntry("type", "TASK_CREATED").containsEntry("boardId", boardId.toString())
                    .containsEntry("actor", owner).containsEntry("version", 0);
            assertThat(event.get("entityId")).isNotNull();
            assertThat(event.get("occurredAt")).isNotNull();
        }
    }

    @Test
    void rt02_unaEscrituraRechazadaNoEmiteNingunAviso() throws Exception {
        Browser ownerBrowser = Browser.login(port, owner);
        Inbox inbox = subscribe(Browser.login(port, owner));
        jdbc.update("update board_column set wip_limit = 0, wip_mode = 'STRICT' where id = ?", columnId);

        HttpResponse<String> rejected = ownerBrowser.postJson("/api/boards/" + boardId + "/tasks",
                "{\"columnId\":\"" + columnId + "\",\"swimlaneId\":null,\"code\":\"RT-1\",\"title\":\"t\"}");
        assertThat(rejected.statusCode()).isEqualTo(409);
        // Una renombración válida después: si hubiera un aviso del rechazo, llegaría antes que este.
        long version = jdbc.queryForObject("select version from board_column where id = ?", Long.class, columnId);
        HttpResponse<String> renamed = ownerBrowser.putJson("/api/boards/" + boardId + "/columns/" + columnId,
                "{\"name\":\"Renombrada\",\"expectedVersion\":" + version + "}");
        assertThat(renamed.statusCode()).isEqualTo(200);

        assertThat(inbox.next()).containsEntry("type", "COLUMN_UPDATED");
        assertThat(inbox.poll(500)).as("ningún aviso pendiente").isNull();
    }

    /** Hito 3 §6: TASK_UPDATED lleva el dato que cambió; un cambio rechazado (rollback) no avisa. */
    @Test
    void rt06_cambiarDescripcionOColorAvisaConSuCampoYUnRechazoNo() throws Exception {
        Browser ownerBrowser = Browser.login(port, owner);
        Inbox inbox = subscribe(Browser.login(port, owner));
        HttpResponse<String> created = ownerBrowser.postJson("/api/boards/" + boardId + "/tasks",
                "{\"columnId\":\"" + columnId + "\",\"swimlaneId\":null,\"code\":\"RT-6\",\"title\":\"t\"}");
        assertThat(created.statusCode()).isEqualTo(201);
        String taskId = com.jayway.jsonpath.JsonPath.read(created.body(), "$.task.id");
        assertThat(inbox.next()).containsEntry("type", "TASK_CREATED");
        String path = "/api/boards/" + boardId + "/tasks/" + taskId;

        assertThat(ownerBrowser.putJson(path + "/description", "{\"expectedVersion\":0,\"description\":\"<p>x</p>\"}")
                .statusCode()).isEqualTo(200);
        assertThat(inbox.next()).containsEntry("type", "TASK_UPDATED").containsEntry("entityId", taskId)
                .containsEntry("version", 1).containsEntry("payload", Map.of("field", "DESCRIPTION"));

        // Versión desfasada: 409 y rollback, sin aviso.
        assertThat(ownerBrowser.putJson(path + "/description", "{\"expectedVersion\":0,\"description\":\"<p>y</p>\"}")
                .statusCode()).isEqualTo(409);
        assertThat(ownerBrowser.putJson(path + "/color", "{\"color\":\"BLUE\"}").statusCode()).isEqualTo(200);
        assertThat(inbox.next()).as("el siguiente es el del color, no el del rechazo")
                .containsEntry("type", "TASK_UPDATED").containsEntry("payload", Map.of("field", "COLOR"));
        assertThat(inbox.poll(500)).isNull();
    }

    /** Hito 3 §6 (3-2): prioridad y fecha límite avisan con su campo; una nota que choca no avisa. */
    @Test
    void rt07_cambiarPrioridadOFechaAvisaConSuCampoYUnRechazoNo() throws Exception {
        Browser ownerBrowser = Browser.login(port, owner);
        Inbox inbox = subscribe(Browser.login(port, owner));
        HttpResponse<String> created = ownerBrowser.postJson("/api/boards/" + boardId + "/tasks",
                "{\"columnId\":\"" + columnId + "\",\"swimlaneId\":null,\"code\":\"RT-7\",\"title\":\"t\"}");
        assertThat(created.statusCode()).isEqualTo(201);
        String taskId = com.jayway.jsonpath.JsonPath.read(created.body(), "$.task.id");
        assertThat(inbox.next()).containsEntry("type", "TASK_CREATED");
        String path = "/api/boards/" + boardId + "/tasks/" + taskId;

        assertThat(ownerBrowser.putJson(path + "/priority", "{\"priority\":\"HIGH\"}").statusCode()).isEqualTo(200);
        assertThat(inbox.next()).containsEntry("type", "TASK_UPDATED").containsEntry("entityId", taskId)
                .containsEntry("payload", Map.of("field", "PRIORITY"));

        assertThat(ownerBrowser.putJson(path + "/deadline", "{\"date\":\"2027-03-15\"}").statusCode()).isEqualTo(200);
        assertThat(inbox.next()).containsEntry("type", "TASK_UPDATED").containsEntry("version", 1)
                .containsEntry("payload", Map.of("field", "DEADLINE"));

        // Nota con la versión de antes de la fecha: 409 y rollback, sin aviso.
        assertThat(ownerBrowser.putJson(path + "/deadline/note", "{\"expectedVersion\":0,\"note\":\"x\"}")
                .statusCode()).isEqualTo(409);
        assertThat(ownerBrowser.putJson(path + "/deadline/note", "{\"expectedVersion\":1,\"note\":\"x\"}")
                .statusCode()).isEqualTo(200);
        assertThat(inbox.next()).as("el siguiente es el de la nota buena, no el del rechazo")
                .containsEntry("type", "TASK_UPDATED").containsEntry("version", 2)
                .containsEntry("payload", Map.of("field", "DEADLINE"));
        assertThat(inbox.poll(500)).isNull();
    }

    /**
     * Hito 3 §6, unidad 3-4: los tres avisos de comentarios llevan el comentario, su versión (null al borrar) y la tarea;
     * un comentario rechazado no avisa.
     */
    @Test
    void rt08_losComentariosAvisanConSuTareaYUnRechazoNo() throws Exception {
        Browser ownerBrowser = Browser.login(port, owner);
        Inbox inbox = subscribe(Browser.login(port, owner));
        HttpResponse<String> created = ownerBrowser.postJson("/api/boards/" + boardId + "/tasks",
                "{\"columnId\":\"" + columnId + "\",\"swimlaneId\":null,\"code\":\"RT-8\",\"title\":\"t\"}");
        String taskId = com.jayway.jsonpath.JsonPath.read(created.body(), "$.task.id");
        assertThat(inbox.next()).containsEntry("type", "TASK_CREATED");
        String path = "/api/boards/" + boardId + "/tasks/" + taskId + "/comments";

        HttpResponse<String> comment = ownerBrowser.postJson(path, "{\"body\":\"Hola\"}");
        assertThat(comment.statusCode()).isEqualTo(201);
        String commentId = com.jayway.jsonpath.JsonPath.read(comment.body(), "$.id");
        assertThat(inbox.next()).containsEntry("type", "COMMENT_CREATED").containsEntry("entityId", commentId)
                .containsEntry("version", 0).containsEntry("payload", Map.of("taskId", taskId));

        assertThat(ownerBrowser.postJson(path, "{\"body\":\"   \"}").statusCode()).as("vacío: rollback").isEqualTo(400);
        assertThat(ownerBrowser.putJson(path + "/" + commentId, "{\"expectedVersion\":0,\"body\":\"Hola, editado\"}")
                .statusCode()).isEqualTo(200);
        assertThat(inbox.next()).as("el siguiente es el de la edición, no el del rechazo")
                .containsEntry("type", "COMMENT_UPDATED").containsEntry("entityId", commentId)
                .containsEntry("version", 1).containsEntry("payload", Map.of("taskId", taskId));

        assertThat(ownerBrowser.delete(path + "/" + commentId + "?expectedVersion=1").statusCode()).isEqualTo(204);
        Map<String, Object> deleted = inbox.next();
        assertThat(deleted).containsEntry("type", "COMMENT_DELETED").containsEntry("entityId", commentId)
                .containsEntry("payload", Map.of("taskId", taskId));
        assertThat(deleted.get("version")).isNull();
        assertThat(inbox.poll(500)).isNull();
    }

    /** Hito 3 §6, unidad 3-3: asignar y quitar avisan con su campo; asignar a quien no es miembro no avisa. */
    @Test
    void rt09_losResponsablesAvisanConSuCampoYUnRechazoNo() throws Exception {
        Browser ownerBrowser = Browser.login(port, owner);
        Inbox inbox = subscribe(Browser.login(port, owner));
        HttpResponse<String> created = ownerBrowser.postJson("/api/boards/" + boardId + "/tasks",
                "{\"columnId\":\"" + columnId + "\",\"swimlaneId\":null,\"code\":\"RT-9\",\"title\":\"t\"}");
        String taskId = com.jayway.jsonpath.JsonPath.read(created.body(), "$.task.id");
        assertThat(inbox.next()).containsEntry("type", "TASK_CREATED");
        String path = "/api/boards/" + boardId + "/tasks/" + taskId + "/assignees/";
        String ownerId = jdbc.queryForObject("select id::text from app_user where username = ?", String.class, owner);
        String outsiderId = jdbc.queryForObject("select id::text from app_user where username = ?", String.class, outsider);

        assertThat(ownerBrowser.putJson(path + ownerId, "").statusCode()).isEqualTo(200);
        assertThat(inbox.next()).containsEntry("type", "TASK_UPDATED").containsEntry("entityId", taskId)
                .containsEntry("version", 0).containsEntry("payload", Map.of("field", "ASSIGNEES"));

        assertThat(ownerBrowser.putJson(path + outsiderId, "").statusCode()).as("no es miembro").isEqualTo(404);
        assertThat(ownerBrowser.delete(path + ownerId).statusCode()).isEqualTo(200);
        assertThat(inbox.next()).as("el siguiente es el de quitar, no el del rechazo")
                .containsEntry("type", "TASK_UPDATED").containsEntry("payload", Map.of("field", "ASSIGNEES"));
        assertThat(inbox.poll(500)).isNull();
    }

    @Test
    void rt03_unUsuarioQueNoEsMiembroNoPuedeSuscribirse() throws Exception {
        Browser outsiderBrowser = Browser.login(port, outsider);
        StompSession session = connect(outsiderBrowser);
        session.subscribe("/topic/boards/" + boardId, new Inbox());
        // El servidor responde con ERROR y cierra la sesión STOMP en lugar de confirmar la suscripción.
        assertThat(waitUntilDisconnected(session)).as("el servidor corta la sesión").isTrue();
    }

    @Test
    void rt04_sinSesionNoSeAbreElWebSocket() {
        assertThatThrownBy(() -> stomp.connectAsync("ws://localhost:" + port + "/ws", new StompSessionHandlerAdapter() { })
                .get(5, TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class);
    }

    @Test
    void rt05_elClienteNoPuedeEnviarMensajes() throws Exception {
        StompSession session = connect(Browser.login(port, owner));
        session.send("/topic/boards/" + boardId, Map.of("type", "TASK_DELETED"));
        assertThat(waitUntilDisconnected(session)).isTrue();
    }

    // ------------------------------------------------------------------ utilidades

    /**
     * Se suscribe y espera a que la suscripción esté activa. El broker simple de Spring no envía RECEIPT, así que se
     * comprueba con el registro de suscripciones del propio servidor.
     */
    private Inbox subscribe(Browser browser) throws Exception {
        StompSession session = connect(browser);
        Inbox inbox = new Inbox();
        int before = subscriptionCount();
        session.subscribe("/topic/boards/" + boardId, inbox);
        for (int i = 0; i < 50 && subscriptionCount() == before; i++) Thread.sleep(100);
        assertThat(subscriptionCount()).as("suscripción registrada").isGreaterThan(before);
        return inbox;
    }

    private int subscriptionCount() {
        return userRegistry.getUsers().stream().flatMap(u -> u.getSessions().stream())
                .mapToInt(s -> s.getSubscriptions().size()).sum();
    }

    private StompSession connect(Browser browser) throws Exception {
        WebSocketHttpHeaders handshake = new WebSocketHttpHeaders();
        handshake.add("Cookie", browser.sessionCookie());
        stomp.setTaskScheduler(new org.springframework.scheduling.concurrent.ConcurrentTaskScheduler(
                Executors.newSingleThreadScheduledExecutor()));
        return stomp.connectAsync(URI.create("ws://localhost:" + port + "/ws"), handshake, new StompHeaders(),
                new StompSessionHandlerAdapter() { }).get(5, TimeUnit.SECONDS);
    }

    private static boolean waitUntilDisconnected(StompSession session) throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            if (!session.isConnected()) return true;
            Thread.sleep(100);
        }
        return false;
    }

    /** Avisos recibidos por una suscripción. */
    private static final class Inbox implements StompFrameHandler {
        private final BlockingQueue<Map<String, Object>> received = new LinkedBlockingQueue<>();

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

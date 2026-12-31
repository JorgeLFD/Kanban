package com.kanban.boards;

import com.jayway.jsonpath.JsonPath;
import com.kanban.boards.entity.*;
import com.kanban.boards.realtime.BoardEvent;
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
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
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
 * Choques solo en el mismo dato (especificación del Hito 3, §3.1; diseño §3; criterio 9). Dos personas con
 * {@code TASK_EDIT}, Ana y Luis, contra el PostgreSQL de Testcontainers y sin {@code @Transactional}.
 */
@SpringBootTest
@ActiveProfiles("test")
@RecordApplicationEvents
class TaskFieldConflictIntegrationTest {
    @Autowired WebApplicationContext context;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired BoardRepository boards;
    @Autowired BoardCoordinationRepository coordination;
    @Autowired BoardMemberRepository members;
    @Autowired BoardColumnRepository columns;
    @Autowired ApplicationEvents events;

    private MockMvc mvc;
    private UUID boardId, todo, doing, task;
    private String ana, luis;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String s = UUID.randomUUID().toString().substring(0, 8);
        ana = "fc-ana-" + s;
        luis = "fc-luis-" + s;
        tx.executeWithoutResult(st -> {
            AppUser a = users.saveAndFlush(new AppUser(ana, "hash", "Ana", UserRole.USER, ana + "@test.local"));
            AppUser l = users.saveAndFlush(new AppUser(luis, "hash", "Luis", UserRole.USER, luis + "@test.local"));
            Board b = boards.saveAndFlush(new Board(a.getId(), "Choques", null));
            coordination.saveAndFlush(new BoardCoordination(b));
            members.saveAndFlush(BoardMember.owner(b, a));
            members.saveAndFlush(new BoardMember(b, l));
            boardId = b.getId();
            jdbc.update("update board_member set perm_task_edit = true, perm_task_move = true where board_id = ? and user_id = ?",
                    boardId, l.getId());
            todo = columns.saveAndFlush(new BoardColumn(boardId, "Todo", 0)).getId();
            doing = columns.saveAndFlush(new BoardColumn(boardId, "Doing", 1)).getId();
        });
        MvcResult created = mvc.perform(post("/api/boards/{b}/tasks", boardId).with(as(ana)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"columnId\":\"" + todo + "\",\"swimlaneId\":null,\"code\":\"C-1\",\"title\":\"Original\"}"))
                .andReturn();
        task = UUID.fromString(JsonPath.read(created.getResponse().getContentAsString(), "$.task.id"));
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from board where id = ?", boardId);
        jdbc.update("delete from app_user where username in (?, ?)", ana, luis);
    }

    @Test
    void tituloYDescripcionDesdeLaMismaTareaNoChocan() throws Exception {
        // Los dos abrieron la ficha con todas las versiones a 0.
        assertThat(status(title(ana, 0, "Título de Ana"))).isEqualTo(200);
        assertThat(status(description(luis, 0, "<p>De Luis</p>"))).as("otro dato: no choca").isEqualTo(200);
        assertThat(row()).containsEntry("title", "Título de Ana").containsEntry("description", "<p>De Luis</p>")
                .containsEntry("title_version", 1L).containsEntry("description_version", 1L).containsEntry("version", 0L);
    }

    @Test
    void dosDescripcionesAlaVezPrevaleceLaPrimeraYLaSegundaRecibe409() throws Exception {
        List<MvcResult> results = parallel(description(ana, 0, "<p>De Ana</p>"), description(luis, 0, "<p>De Luis</p>"));
        List<Integer> statuses = results.stream().map(r -> r.getResponse().getStatus()).toList();
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        MvcResult loser = results.get(statuses.indexOf(409));
        assertThat(JsonPath.<String>read(loser.getResponse().getContentAsString(), "$.code")).isEqualTo("RESOURCE_VERSION_CONFLICT");
        String winner = statuses.get(0) == 200 ? "<p>De Ana</p>" : "<p>De Luis</p>";
        assertThat(row()).containsEntry("description", winner).containsEntry("description_version", 1L);
    }

    @Test
    void dosTitulosAlaVezPrevaleceElPrimero() throws Exception {
        assertThat(status(title(ana, 0, "De Ana"))).isEqualTo(200);
        assertThat(status(title(luis, 0, "De Luis"))).isEqualTo(409);
        assertThat(row()).containsEntry("title", "De Ana").containsEntry("title_version", 1L);
    }

    @Test
    void cambiarElColorOMoverLaTareaNoHaceChocarAQuienGuardaElTituloOLaDescripcion() throws Exception {
        assertThat(status(color(ana, "RED"))).isEqualTo(200);
        assertThat(status(move(ana, 0, doing))).isEqualTo(200);
        assertThat(status(title(luis, 0, "Luis, tras el color y el movimiento"))).isEqualTo(200);
        assertThat(status(description(luis, 0, "<p>Luis</p>"))).isEqualTo(200);
        assertThat(row()).containsEntry("color", "RED").containsEntry("column_id", doing)
                .containsEntry("title", "Luis, tras el color y el movimiento");
    }

    @Test
    void cambiarLosDatosNoSubeLaVersionDelSitioYMoverNoSubeLasDeLosDatos() throws Exception {
        assertThat(status(title(ana, 0, "Nuevo"))).isEqualTo(200);
        assertThat(status(description(ana, 0, "<p>Nueva</p>"))).isEqualTo(200);
        assertThat(status(color(ana, "TEAL"))).isEqualTo(200);
        assertThat(row()).containsEntry("version", 0L);
        // Quien arrastra la tarjeta con la versión que leyó antes de esos cambios no choca.
        assertThat(status(move(luis, 0, doing))).isEqualTo(200);
        assertThat(row()).containsEntry("version", 1L).containsEntry("title_version", 1L)
                .containsEntry("description_version", 1L);
        // Mover sigue comprobando su versión como siempre.
        assertThat(status(move(ana, 0, todo))).isEqualTo(409);
    }

    @Test
    void elColorNoChocaNunca() throws Exception {
        List<MvcResult> results = parallel(color(ana, "RED"), color(luis, "BLUE"));
        assertThat(results).allMatch(r -> r.getResponse().getStatus() == 200);
        assertThat(row().get("color")).isIn("RED", "BLUE");
    }

    @Test
    void repetirElMismoValorNoSubeNadaNiAvisa() throws Exception {
        assertThat(status(title(ana, 0, "Igual"))).isEqualTo(200);
        assertThat(status(description(ana, 0, "<p>Igual</p>"))).isEqualTo(200);
        assertThat(status(color(ana, "GREEN"))).isEqualTo(200);
        events.clear();
        assertThat(status(title(ana, 1, "Igual"))).isEqualTo(200);
        assertThat(status(description(ana, 1, "<p>Igual</p>"))).isEqualTo(200);
        assertThat(status(color(ana, "GREEN"))).isEqualTo(200);
        assertThat(row()).containsEntry("title_version", 1L).containsEntry("description_version", 1L)
                .containsEntry("version", 0L);
        assertThat(events.stream(BoardEvent.class).count()).isZero();
    }

    // ------------------------------------------------------------------ prioridad y fecha límite (3-2)

    @Test
    void laPrioridadYLaFechaElegidasNoChocanNunca() throws Exception {
        List<MvcResult> priorities = parallel(priority(ana, "HIGH"), priority(luis, "URGENT"));
        assertThat(priorities).allMatch(r -> r.getResponse().getStatus() == 200);
        assertThat(row().get("priority")).isIn("HIGH", "URGENT");

        List<MvcResult> deadlines = parallel(deadline(ana, "{\"date\":\"2027-03-15\"}"),
                deadline(luis, "{\"at\":\"2027-03-20T10:00:00Z\"}"));
        assertThat(deadlines).allMatch(r -> r.getResponse().getStatus() == 200);
        assertThat(row()).containsEntry("deadline_version", 2L);
    }

    @Test
    void laNotaChocaSiOtroCambiaLaFechaPeroNoPorOtrosDatos() throws Exception {
        assertThat(status(deadline(ana, "{\"date\":\"2027-03-15\"}"))).isEqualTo(200);
        // Luis abre la ficha con la fecha límite en la versión 1 y empieza a escribir la nota.
        assertThat(status(priority(ana, "URGENT"))).isEqualTo(200);
        assertThat(status(color(ana, "BLUE"))).isEqualTo(200);
        assertThat(status(title(ana, 0, "Otro título"))).isEqualTo(200);
        assertThat(status(move(ana, 0, doing))).isEqualTo(200);
        assertThat(status(note(luis, 1, "De Luis"))).as("otros datos: no choca").isEqualTo(200);

        // Ahora Ana cambia la fecha mientras Luis corrige la nota: a Luis le choca.
        assertThat(status(deadline(ana, "{\"date\":\"2027-03-16\"}"))).isEqualTo(200);
        MvcResult loser = mvc.perform(note(luis, 2, "De Luis, corregida")).andReturn();
        assertThat(loser.getResponse().getStatus()).isEqualTo(409);
        assertThat(JsonPath.<String>read(loser.getResponse().getContentAsString(), "$.code"))
                .isEqualTo("RESOURCE_VERSION_CONFLICT");
        assertThat(row()).containsEntry("due_note", "De Luis").containsEntry("deadline_version", 3L);
    }

    @Test
    void dosNotasALaVezPrevaleceLaPrimera() throws Exception {
        assertThat(status(deadline(ana, "{\"date\":\"2027-03-15\"}"))).isEqualTo(200);
        List<MvcResult> results = parallel(note(ana, 1, "De Ana"), note(luis, 1, "De Luis"));
        List<Integer> statuses = results.stream().map(r -> r.getResponse().getStatus()).toList();
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        String winner = statuses.get(0) == 200 ? "De Ana" : "De Luis";
        assertThat(row()).containsEntry("due_note", winner).containsEntry("deadline_version", 2L);
    }

    @Test
    void laPrioridadYLaFechaNoSubenLaVersionDelSitioNiHacenChocarAlTituloOLaDescripcion() throws Exception {
        assertThat(status(priority(ana, "URGENT"))).isEqualTo(200);
        assertThat(status(deadline(ana, "{\"date\":\"2027-03-15\"}"))).isEqualTo(200);
        assertThat(status(note(ana, 1, "Nota"))).isEqualTo(200);
        assertThat(status(clearDeadline(ana))).isEqualTo(200);
        assertThat(row()).containsEntry("version", 0L).containsEntry("title_version", 0L)
                .containsEntry("description_version", 0L).containsEntry("deadline_version", 3L);
        assertThat(status(title(luis, 0, "Luis"))).isEqualTo(200);
        assertThat(status(description(luis, 0, "<p>Luis</p>"))).isEqualTo(200);
        assertThat(status(move(luis, 0, doing))).isEqualTo(200);
        // Mover no sube la versión de la fecha límite.
        assertThat(row()).containsEntry("deadline_version", 3L).containsEntry("priority", "URGENT");
    }

    // ------------------------------------------------------------------ ayudantes

    private MockHttpServletRequestBuilder title(String who, long version, String title) {
        return patch("/api/boards/{b}/tasks/{t}", boardId, task).with(as(who)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":" + version + ",\"code\":\"C-1\",\"title\":\"" + title + "\"}");
    }

    private MockHttpServletRequestBuilder description(String who, long version, String html) {
        return put("/api/boards/{b}/tasks/{t}/description", boardId, task).with(as(who)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":" + version + ",\"description\":\"" + html + "\"}");
    }

    private MockHttpServletRequestBuilder color(String who, String color) {
        return put("/api/boards/{b}/tasks/{t}/color", boardId, task).with(as(who)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"color\":\"" + color + "\"}");
    }

    private MockHttpServletRequestBuilder priority(String who, String priority) {
        return put("/api/boards/{b}/tasks/{t}/priority", boardId, task).with(as(who)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"priority\":\"" + priority + "\"}");
    }

    private MockHttpServletRequestBuilder deadline(String who, String body) {
        return put("/api/boards/{b}/tasks/{t}/deadline", boardId, task).with(as(who)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private MockHttpServletRequestBuilder clearDeadline(String who) {
        return delete("/api/boards/{b}/tasks/{t}/deadline", boardId, task).with(as(who)).with(csrf());
    }

    private MockHttpServletRequestBuilder note(String who, long version, String note) {
        return put("/api/boards/{b}/tasks/{t}/deadline/note", boardId, task).with(as(who)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":" + version + ",\"note\":\"" + note + "\"}");
    }

    private MockHttpServletRequestBuilder move(String who, long version, UUID column) {
        return post("/api/boards/{b}/tasks/{t}/move", boardId, task).with(as(who)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":" + version + ",\"columnId\":\"" + column + "\",\"swimlaneId\":null,\"position\":0}");
    }

    private int status(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    /** Las dos peticiones salen a la vez; el lock del tablero las pone en fila. */
    private List<MvcResult> parallel(MockHttpServletRequestBuilder first, MockHttpServletRequestBuilder second) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            Future<MvcResult> a = pool.submit(() -> { start.await(); return mvc.perform(first).andReturn(); });
            Future<MvcResult> b = pool.submit(() -> { start.await(); return mvc.perform(second).andReturn(); });
            start.countDown();
            return List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    private Map<String, Object> row() {
        return jdbc.queryForMap("select * from task where id = ?", task);
    }

    private static SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor as(String name) {
        return SecurityMockMvcRequestPostProcessors.user(name).roles("USER");
    }
}

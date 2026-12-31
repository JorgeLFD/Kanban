package com.kanban.boards;

import com.jayway.jsonpath.JsonPath;
import com.kanban.boards.entity.*;
import com.kanban.boards.realtime.BoardEvent;
import com.kanban.boards.realtime.BoardEventType;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unidad 3-1 (diseño técnico del Hito 3, §4, §6 y plan de pruebas): descripción y color por HTTP, sin
 * {@code @Transactional}, contra el PostgreSQL de Testcontainers (los CHECK de V12 se evalúan de verdad).
 */
@SpringBootTest
@ActiveProfiles("test")
@RecordApplicationEvents
class TaskDescriptionColorHttpIntegrationTest {
    private static final String REL = "rel=\"noopener noreferrer nofollow\" target=\"_blank\"";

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
    private UUID boardId, todo, task;
    private String owner;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        owner = "dc-owner-" + UUID.randomUUID();
        tx.executeWithoutResult(st -> {
            AppUser o = users.saveAndFlush(new AppUser(owner, "hash", "Propietaria", UserRole.USER, owner + "@test.local"));
            Board b = boards.saveAndFlush(new Board(o.getId(), "Descripción y color", null));
            coordination.saveAndFlush(new BoardCoordination(b));
            members.saveAndFlush(BoardMember.owner(b, o));
            boardId = b.getId();
            todo = columns.saveAndFlush(new BoardColumn(boardId, "Todo", 0)).getId();
        });
        task = create("D-1");
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from board where id = ?", boardId);
        jdbc.update("delete from app_user where username = ?", owner);
    }

    // ------------------------------------------------------------------ descripción

    @Test
    void unaTareaNuevaNaceSinDescripcionNiColorYConLasVersionesACero() throws Exception {
        mvc.perform(get("/api/boards/{b}/tasks/{t}", boardId, task).with(owner())).andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value((Object) null))
                .andExpect(jsonPath("$.color").value((Object) null))
                .andExpect(jsonPath("$.titleVersion").value(0))
                .andExpect(jsonPath("$.descriptionVersion").value(0))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void guardaLaDescripcionYSeLeeConLaTarea() throws Exception {
        String html = "<p><strong>Hola</strong> <em>mundo</em></p><ul><li>uno</li></ul>";
        events.clear();
        describe(0, html).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(task.toString()))
                .andExpect(jsonPath("$.code").value("D-1"))
                .andExpect(jsonPath("$.description").value(html))
                .andExpect(jsonPath("$.descriptionVersion").value(1))
                .andExpect(jsonPath("$.version").value(0));
        assertThat(row()).containsEntry("description", html).containsEntry("description_version", 1L)
                .containsEntry("version", 0L).containsEntry("title_version", 0L);
        assertThat(onlyEvent().payload()).isEqualTo(Map.of("field", "DESCRIPTION"));
        assertThat(onlyEvent().version()).isEqualTo(1L);

        mvc.perform(get("/api/boards/{b}/tasks/{t}", boardId, task).with(owner())).andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value(html))
                .andExpect(jsonPath("$.descriptionVersion").value(1));
    }

    @Test
    void laDescripcionNoVaEnLaListaNiEnElBuscadorNiEnElArchivo() throws Exception {
        describe(0, "<p>Secreta</p>").andExpect(status().isOk());
        mvc.perform(get("/api/boards/{b}/tasks", boardId).with(owner())).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(task.toString()))
                .andExpect(jsonPath("$[0].descriptionVersion").value(1))
                .andExpect(jsonPath("$[0].description").doesNotExist());
        mvc.perform(get("/api/boards/{b}/tasks", boardId).param("q", "D-1").with(owner())).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].description").doesNotExist());
        // El buscador sigue buscando en código y título, no en la descripción (especificación §3).
        mvc.perform(get("/api/boards/{b}/tasks", boardId).param("q", "Secreta").with(owner()))
                .andExpect(jsonPath("$.length()").value(0));

        archive();
        mvc.perform(get("/api/boards/{b}/tasks/archived", boardId).with(owner())).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].description").doesNotExist());
        mvc.perform(get("/api/boards/{b}/tasks/archived/{t}", boardId, task).with(owner())).andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("<p>Secreta</p>"));
    }

    @Test
    void loQueLlegaAManoSeGuardaLimpio() throws Exception {
        String dirty = "<p onclick=\\\"alert(1)\\\">Hola <script>alert(1)</script>"
                + "<a href=\\\"javascript:alert(1)\\\">mal</a> <a href=\\\"https://ok.example\\\">bien</a>"
                + "<img src=x onerror=alert(1)></p>";
        String clean = "<p>Hola mal <a href=\"https://ok.example\" " + REL + ">bien</a></p>";
        describeRaw("{\"expectedVersion\":0,\"description\":\"" + dirty + "\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value(clean));
        assertThat(row()).containsEntry("description", clean);
    }

    @Test
    void vaciaONullQuitanLaDescripcion() throws Exception {
        describe(0, "<p>Algo</p>").andExpect(status().isOk());
        describe(1, "<p> </p>").andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value((Object) null))
                .andExpect(jsonPath("$.descriptionVersion").value(2));
        assertThat(row().get("description")).isNull();

        describe(2, "<p>Otra</p>").andExpect(status().isOk());
        describeRaw("{\"expectedVersion\":3,\"description\":null}").andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value((Object) null));
        assertThat(row()).containsEntry("description", null).containsEntry("description_version", 4L);
    }

    @Test
    void losLimitesSeRechazanSinCambiarNada() throws Exception {
        describe(0, "<p>" + "a".repeat(10_000) + "</p>").andExpect(status().isOk());
        events.clear();
        describe(1, "<p>" + "a".repeat(10_001) + "</p>").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        describe(1, "<p>a</p>" + "<i></i>".repeat(15_000)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        describeRaw("{\"description\":\"<p>x</p>\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        assertThat(row()).containsEntry("description_version", 1L);
        assertThat(events.stream(BoardEvent.class).count()).isZero();
    }

    @Test
    void guardarLaMismaDescripcionNoSubeNadaNiAvisa() throws Exception {
        describe(0, "<p>Igual</p>").andExpect(status().isOk());
        events.clear();
        describe(1, "<p>Igual</p>").andExpect(status().isOk()).andExpect(jsonPath("$.descriptionVersion").value(1));
        // Lo que ya limpia el servidor también cuenta como igual.
        describe(1, "<p>Igual<script>x</script></p>").andExpect(status().isOk())
                .andExpect(jsonPath("$.descriptionVersion").value(1));
        assertThat(events.stream(BoardEvent.class).count()).isZero();
    }

    // ------------------------------------------------------------------ color

    @Test
    void elColorSeGuardaSinVersionYSeQuitaConNull() throws Exception {
        events.clear();
        color("\"GREEN\"").andExpect(status().isOk())
                .andExpect(jsonPath("$.color").value("GREEN"))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.description").value((Object) null));
        assertThat(row()).containsEntry("color", "GREEN").containsEntry("version", 0L);
        assertThat(onlyEvent().payload()).isEqualTo(Map.of("field", "COLOR"));
        mvc.perform(get("/api/boards/{b}/tasks", boardId).with(owner())).andExpect(jsonPath("$[0].color").value("GREEN"));

        for (TaskColor c : TaskColor.values()) color("\"" + c.name() + "\"").andExpect(status().isOk());
        color("null").andExpect(status().isOk()).andExpect(jsonPath("$.color").value((Object) null));
        assertThat(row().get("color")).isNull();

        events.clear();
        color("null").andExpect(status().isOk());
        assertThat(events.stream(BoardEvent.class).count()).as("el mismo color no avisa").isZero();
    }

    @Test
    void unColorQueNoEsDeLaPaletaDa400() throws Exception {
        color("\"BLACK\"").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        color("\"green\"").andExpect(status().isBadRequest());
        color("3").andExpect(status().isBadRequest());
        assertThat(row().get("color")).isNull();
    }

    // ------------------------------------------------------------------ tarea y tablero archivados (criterio 12)

    @Test
    void unaTareaArchivadaDa404YUnTableroArchivado409() throws Exception {
        UUID other = create("D-2");
        archive();
        describe(0, "<p>x</p>").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        color("\"RED\"").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        mvc.perform(put("/api/boards/{b}/tasks/{t}/color", boardId, UUID.randomUUID()).with(owner()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"color\":\"RED\"}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));

        jdbc.update("update board set archived_at = now() where id = ?", boardId);
        mvc.perform(put("/api/boards/{b}/tasks/{t}/description", boardId, other).with(owner()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0,\"description\":\"<p>x</p>\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOARD_ARCHIVED"));
        mvc.perform(put("/api/boards/{b}/tasks/{t}/color", boardId, other).with(owner()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"color\":\"RED\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOARD_ARCHIVED"));
        assertThat(jdbc.queryForMap("select description, color from task where id = ?", other))
                .containsEntry("description", null).containsEntry("color", null);
    }

    @Test
    void alRestaurarLaTareaConservaDescripcionYColor() throws Exception {
        describe(0, "<p>Conservada</p>").andExpect(status().isOk());
        color("\"PINK\"").andExpect(status().isOk());
        archive();
        mvc.perform(post("/api/boards/{b}/tasks/{t}/restore", boardId, task).param("expectedVersion", version())
                .with(owner()).with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/api/boards/{b}/tasks/{t}", boardId, task).with(owner())).andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("<p>Conservada</p>"))
                .andExpect(jsonPath("$.color").value("PINK"));
    }

    // ------------------------------------------------------------------ ayudantes

    private BoardEvent onlyEvent() {
        List<BoardEvent> list = events.stream(BoardEvent.class).toList();
        assertThat(list).hasSize(1);
        BoardEvent event = list.get(0);
        assertThat(event.type()).isEqualTo(BoardEventType.TASK_UPDATED);
        assertThat(event.entityId()).isEqualTo(task);
        return event;
    }

    private ResultActions describe(long version, String html) throws Exception {
        return describeRaw("{\"expectedVersion\":" + version + ",\"description\":\"" + html.replace("\"", "\\\"") + "\"}");
    }

    private ResultActions describeRaw(String body) throws Exception {
        return mvc.perform(put("/api/boards/{b}/tasks/{t}/description", boardId, task).with(owner()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions color(String json) throws Exception {
        return mvc.perform(put("/api/boards/{b}/tasks/{t}/color", boardId, task).with(owner()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"color\":" + json + "}"));
    }

    private void archive() throws Exception {
        mvc.perform(post("/api/boards/{b}/tasks/{t}/archive", boardId, task).param("expectedVersion", version())
                .with(owner()).with(csrf())).andExpect(status().isOk());
    }

    private String version() {
        return Long.toString(jdbc.queryForObject("select version from task where id = ?", Long.class, task));
    }

    private UUID create(String code) throws Exception {
        MvcResult result = mvc.perform(post("/api/boards/{b}/tasks", boardId).with(owner()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"columnId\":\"" + todo + "\",\"swimlaneId\":null,\"code\":\"" + code + "\",\"title\":\"t\"}"))
                .andExpect(status().isCreated()).andReturn();
        return UUID.fromString(JsonPath.read(result.getResponse().getContentAsString(), "$.task.id"));
    }

    private Map<String, Object> row() {
        return jdbc.queryForMap("select * from task where id = ?", task);
    }

    private SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor owner() {
        return SecurityMockMvcRequestPostProcessors.user(owner).roles("USER");
    }
}

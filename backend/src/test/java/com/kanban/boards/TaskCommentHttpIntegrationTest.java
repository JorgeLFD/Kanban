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

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unidad 3-4 (diseño técnico del Hito 3, §2.4, §3.2, §5 y plan de pruebas; especificación §9; criterios 7, 8, 9 y 12):
 * comentarios por HTTP, sin {@code @Transactional}, contra el PostgreSQL de Testcontainers.
 *
 * <p>Ana es la propietaria, Luis un Colaborador y Bea una Lectora. La matriz de permisos completa (cada escritura sin
 * {@code TASK_EDIT}, ADMIN, no miembro, tablero archivado) está en {@link BoardPermissionMatrixHttpIntegrationTest}.
 */
@SpringBootTest
@ActiveProfiles("test")
@RecordApplicationEvents
class TaskCommentHttpIntegrationTest {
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
    private UUID boardId, todo, task, luisId;
    private String ana, luis, bea, admin;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String s = UUID.randomUUID().toString().substring(0, 8);
        ana = "cm-ana-" + s; luis = "cm-luis-" + s; bea = "cm-bea-" + s; admin = "cm-admin-" + s;
        tx.executeWithoutResult(st -> {
            AppUser a = users.saveAndFlush(new AppUser(ana, "hash", "Ana", UserRole.USER, ana + "@test.local"));
            AppUser l = users.saveAndFlush(new AppUser(luis, "hash", "Luis", UserRole.USER, luis + "@test.local"));
            AppUser b = users.saveAndFlush(new AppUser(bea, "hash", "Bea", UserRole.USER, bea + "@test.local"));
            users.saveAndFlush(new AppUser(admin, "hash", "Admin", UserRole.ADMIN, admin + "@test.local"));
            Board board = boards.saveAndFlush(new Board(a.getId(), "Comentarios", null));
            coordination.saveAndFlush(new BoardCoordination(board));
            members.saveAndFlush(BoardMember.owner(board, a));
            members.saveAndFlush(new BoardMember(board, l, BoardProfile.COLLABORATOR.permissions()));
            members.saveAndFlush(new BoardMember(board, b, EnumSet.noneOf(BoardPermission.class)));
            boardId = board.getId();
            luisId = l.getId();
            todo = columns.saveAndFlush(new BoardColumn(boardId, "Todo", 0)).getId();
        });
        task = createTask("C-1");
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from board where id = ?", boardId);
        jdbc.update("delete from app_user where username in (?, ?, ?, ?)", ana, luis, bea, admin);
    }

    // ------------------------------------------------------------------ escribir y leer (criterio 7)

    @Test
    void comentaQuienTieneEditarTareasYLoLeenTodosConElMasRecienteArriba() throws Exception {
        events.clear();
        MvcResult first = comment(luis, "  Primero\ncon dos líneas  ").andExpect(status().isCreated())
                .andExpect(jsonPath("$.authorId").value(luisId.toString()))
                .andExpect(jsonPath("$.authorName").value("Luis"))
                .andExpect(jsonPath("$.authorActive").value(true))
                .andExpect(jsonPath("$.body").value("Primero\ncon dos líneas"))
                .andExpect(jsonPath("$.editedAt").value((Object) null))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.mine").value(true)).andReturn();
        UUID firstId = id(first);
        assertThat(events.stream(BoardEvent.class).toList()).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo(BoardEventType.COMMENT_CREATED);
            assertThat(e.entityId()).isEqualTo(firstId);
            assertThat(e.version()).isZero();
            assertThat(e.payload()).isEqualTo(Map.of("taskId", task.toString()));
        });
        UUID secondId = id(comment(ana, "Segundo").andExpect(status().isCreated()).andReturn());

        for (var reader : List.of(as(bea, "USER"), as(admin, "ADMIN"), as(ana, "USER"))) {
            mvc.perform(get("/api/boards/{b}/tasks/{t}/comments", boardId, task).with(reader)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(2))
                    .andExpect(jsonPath("$[0].id").value(secondId.toString()))
                    .andExpect(jsonPath("$[1].id").value(firstId.toString()))
                    .andExpect(jsonPath("$[1].body").value("Primero\ncon dos líneas"));
        }
        // «mine» depende de quién pide.
        mvc.perform(get("/api/boards/{b}/tasks/{t}/comments", boardId, task).with(as(ana, "USER")))
                .andExpect(jsonPath("$[0].mine").value(true)).andExpect(jsonPath("$[1].mine").value(false));
        mvc.perform(get("/api/boards/{b}/tasks/{t}/comments", boardId, task).with(as(bea, "USER")))
                .andExpect(jsonPath("$[0].mine").value(false)).andExpect(jsonPath("$[1].mine").value(false));
    }

    @Test
    void laLectoraYElAdminLeenPeroNoEscriben() throws Exception {
        UUID mine = id(comment(luis, "De Luis").andExpect(status().isCreated()).andReturn());
        events.clear();
        comment(bea, "No").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("INSUFFICIENT_PERMISSIONS"));
        mvc.perform(post("/api/boards/{b}/tasks/{t}/comments", boardId, task).with(as(admin, "ADMIN")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"No\"}"))
                .andExpect(status().isForbidden());
        edit(as(admin, "ADMIN"), mine, 0, "No").andExpect(status().isForbidden());
        remove(as(admin, "ADMIN"), mine, 0).andExpect(status().isForbidden());
        assertThat(count()).isEqualTo(1);
        assertThat(events.stream(BoardEvent.class).count()).isZero();
    }

    @Test
    void elTextoVaDe1A5000CaracteresYaRecortado() throws Exception {
        comment(luis, "x".repeat(5000)).andExpect(status().isCreated());
        comment(luis, "  " + "y".repeat(5000) + "\n ").andExpect(status().isCreated())
                .andExpect(jsonPath("$.body").value("y".repeat(5000)));
        events.clear();
        comment(luis, "x".repeat(5001)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        comment(luis, " \n\t ").andExpect(status().isBadRequest());
        mvc.perform(post("/api/boards/{b}/tasks/{t}/comments", boardId, task).with(as(luis, "USER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        assertThat(count()).isEqualTo(2);
        assertThat(events.stream(BoardEvent.class).count()).isZero();
    }

    @Test
    void elTextoSeGuardaTalCualSinInterpretarloComoHtml() throws Exception {
        String raw = "<script>alert(1)</script> <b>negrita</b> & \"comillas\"";
        UUID c = id(commentRaw(luis, "{\"body\":\"<script>alert(1)</script> <b>negrita</b> & \\\"comillas\\\"\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.body").value(raw)).andReturn());
        assertThat(jdbc.queryForObject("select body from task_comment where id = ?", String.class, c)).isEqualTo(raw);
    }

    // ------------------------------------------------------------------ editar y borrar (criterio 8)

    @Test
    void elAutorEditaYSeVeEditadoSoloSiCambiaElTexto() throws Exception {
        UUID c = id(comment(luis, "Antes").andExpect(status().isCreated()).andReturn());
        Instant created = jdbc.queryForObject("select created_at from task_comment where id = ?", java.sql.Timestamp.class, c).toInstant();

        events.clear();
        edit(as(luis, "USER"), c, 0, "  Antes ").andExpect(status().isOk())
                .andExpect(jsonPath("$.editedAt").value((Object) null)).andExpect(jsonPath("$.version").value(0));
        assertThat(events.stream(BoardEvent.class).count()).as("el mismo texto no avisa").isZero();

        MvcResult edited = edit(as(luis, "USER"), c, 0, "Después").andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value("Después"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.mine").value(true)).andReturn();
        String editedAt = JsonPath.read(edited.getResponse().getContentAsString(), "$.editedAt");
        assertThat(Instant.parse(editedAt)).isAfterOrEqualTo(created);
        Map<String, Object> row = jdbc.queryForMap("select * from task_comment where id = ?", c);
        assertThat(row).containsEntry("body", "Después");
        assertThat(((java.sql.Timestamp) row.get("edited_at")).toInstant()).isEqualTo(Instant.parse(editedAt));
        assertThat(((java.sql.Timestamp) row.get("created_at")).toInstant()).as("la fecha de creación no cambia").isEqualTo(created);
        assertThat(events.stream(BoardEvent.class).toList()).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo(BoardEventType.COMMENT_UPDATED);
            assertThat(e.version()).isEqualTo(1L);
            assertThat(e.payload()).isEqualTo(Map.of("taskId", task.toString()));
        });
        mvc.perform(get("/api/boards/{b}/tasks/{t}/comments", boardId, task).with(as(bea, "USER")))
                .andExpect(jsonPath("$[0].editedAt").value(editedAt));

        edit(as(luis, "USER"), c, 0, "Con versión vieja").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_VERSION_CONFLICT"));
        edit(as(luis, "USER"), c, 1, " ").andExpect(status().isBadRequest());
        edit(as(luis, "USER"), c, 1, "x".repeat(5001)).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("select body from task_comment where id = ?", String.class, c)).isEqualTo("Después");
    }

    @Test
    void niElPropietarioNiNadieMasTocaLosDeOtro() throws Exception {
        UUID c = id(comment(luis, "De Luis").andExpect(status().isCreated()).andReturn());
        events.clear();
        edit(as(ana, "USER"), c, 0, "Pisado por la propietaria").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_PERMISSIONS"));
        remove(as(ana, "USER"), c, 0).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_PERMISSIONS"));
        assertThat(jdbc.queryForMap("select body, version, edited_at from task_comment where id = ?", c))
                .containsEntry("body", "De Luis").containsEntry("version", 0L).containsEntry("edited_at", null);
        assertThat(events.stream(BoardEvent.class).count()).isZero();
    }

    @Test
    void elAutorBorraYDesapareceDelTodo() throws Exception {
        UUID c = id(comment(luis, "Para borrar").andExpect(status().isCreated()).andReturn());
        remove(as(luis, "USER"), c, 1).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_VERSION_CONFLICT"));
        events.clear();
        remove(as(luis, "USER"), c, 0).andExpect(status().isNoContent());
        assertThat(count()).isZero();
        assertThat(events.stream(BoardEvent.class).toList()).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo(BoardEventType.COMMENT_DELETED);
            assertThat(e.entityId()).isEqualTo(c);
            assertThat(e.version()).isNull();
            assertThat(e.payload()).isEqualTo(Map.of("taskId", task.toString()));
        });
        mvc.perform(get("/api/boards/{b}/tasks/{t}/comments", boardId, task).with(as(ana, "USER")))
                .andExpect(jsonPath("$.length()").value(0));
        remove(as(luis, "USER"), c, 0).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("COMMENT_NOT_FOUND"));
        edit(as(luis, "USER"), c, 0, "x").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("COMMENT_NOT_FOUND"));
    }

    @Test
    void sinEditarTareasElAutorYaNoTocaLosSuyos() throws Exception {
        UUID c = id(comment(luis, "Mío").andExpect(status().isCreated()).andReturn());
        jdbc.update("update board_member set perm_task_edit = false where board_id = ? and user_id = ?", boardId, luisId);
        edit(as(luis, "USER"), c, 0, "Ya no").andExpect(status().isForbidden());
        remove(as(luis, "USER"), c, 0).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("select body from task_comment where id = ?", String.class, c)).isEqualTo("Mío");
    }

    @Test
    void unComentarioDeOtraTareaNoSeAlcanzaDesdeEsta() throws Exception {
        UUID other = createTask("C-2");
        UUID c = id(comment(luis, "En C-1").andExpect(status().isCreated()).andReturn());
        mvc.perform(put("/api/boards/{b}/tasks/{t}/comments/{c}", boardId, other, c).with(as(luis, "USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0,\"body\":\"x\"}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("COMMENT_NOT_FOUND"));
        mvc.perform(delete("/api/boards/{b}/tasks/{t}/comments/{c}", boardId, other, c).param("expectedVersion", "0")
                        .with(as(luis, "USER")).with(csrf()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("COMMENT_NOT_FOUND"));
        mvc.perform(post("/api/boards/{b}/tasks/{t}/comments", boardId, UUID.randomUUID()).with(as(luis, "USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"x\"}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        mvc.perform(get("/api/boards/{b}/tasks/{t}/comments", boardId, UUID.randomUUID()).with(as(ana, "USER")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        assertThat(count()).isEqualTo(1);
    }

    // ------------------------------------------------------------------ comentar no choca (criterio 9)

    @Test
    void comentarNoCambiaNingunaVersionDeLaTarea() throws Exception {
        Map<String, Object> before = taskRow();
        UUID c = id(comment(luis, "Uno").andExpect(status().isCreated()).andReturn());
        edit(as(luis, "USER"), c, 0, "Dos").andExpect(status().isOk());
        remove(as(luis, "USER"), c, 1).andExpect(status().isNoContent());
        assertThat(taskRow()).as("ni versiones ni updated_at de la tarea").isEqualTo(before);

        // Quien guarda el título con la versión de antes de los comentarios no choca.
        comment(luis, "Otro").andExpect(status().isCreated());
        mvc.perform(patch("/api/boards/{b}/tasks/{t}", boardId, task).with(as(ana, "USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":0,\"code\":\"C-1\",\"title\":\"Título nuevo\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/boards/{b}/tasks/{t}/move", boardId, task).with(as(ana, "USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":0,\"columnId\":\"" + todo + "\",\"swimlaneId\":null,\"position\":0}"))
                .andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ recuento en la tarjeta

    @Test
    void laTareaLlevaSuNumeroDeComentarios() throws Exception {
        UUID other = createTask("C-2");
        comment(luis, "1").andExpect(status().isCreated());
        UUID second = id(comment(ana, "2").andExpect(status().isCreated()).andReturn());
        mvc.perform(get("/api/boards/{b}/tasks", boardId).with(as(bea, "USER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + task + "')].commentCount").value(2))
                .andExpect(jsonPath("$[?(@.id == '" + other + "')].commentCount").value(0));
        mvc.perform(get("/api/boards/{b}/tasks/{t}", boardId, task).with(as(bea, "USER")))
                .andExpect(jsonPath("$.commentCount").value(2));
        // Las escrituras de la tarea también lo traen: la ficha y la tarjeta no lo pierden al guardar.
        mvc.perform(put("/api/boards/{b}/tasks/{t}/color", boardId, task).with(as(ana, "USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"color\":\"BLUE\"}"))
                .andExpect(jsonPath("$.commentCount").value(2));
        mvc.perform(patch("/api/boards/{b}/tasks/{t}", boardId, task).with(as(ana, "USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":0,\"code\":\"C-1\",\"title\":\"Otro\"}"))
                .andExpect(jsonPath("$.task.commentCount").value(2));
        remove(as(ana, "USER"), second, 0).andExpect(status().isNoContent());
        mvc.perform(get("/api/boards/{b}/tasks", boardId).with(as(bea, "USER")))
                .andExpect(jsonPath("$[?(@.id == '" + task + "')].commentCount").value(1));
    }

    // ------------------------------------------------------------------ archivado (criterio 12)

    @Test
    void enUnaTareaArchivadaSeLeenYNoSeEscribenYAlRestaurarSeConservan() throws Exception {
        UUID c = id(comment(luis, "Antes de archivar").andExpect(status().isCreated()).andReturn());
        mvc.perform(post("/api/boards/{b}/tasks/{t}/archive", boardId, task).param("expectedVersion", "0")
                .with(as(ana, "USER")).with(csrf())).andExpect(status().isOk());

        mvc.perform(get("/api/boards/{b}/tasks/{t}/comments", boardId, task).with(as(bea, "USER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].body").value("Antes de archivar"));
        mvc.perform(get("/api/boards/{b}/tasks/archived", boardId).with(as(bea, "USER")))
                .andExpect(jsonPath("$[0].commentCount").value(1));
        mvc.perform(get("/api/boards/{b}/tasks/archived/{t}", boardId, task).with(as(bea, "USER")))
                .andExpect(jsonPath("$.commentCount").value(1));
        events.clear();
        comment(luis, "No").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        edit(as(luis, "USER"), c, 0, "No").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        remove(as(luis, "USER"), c, 0).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        assertThat(events.stream(BoardEvent.class).count()).isZero();

        mvc.perform(post("/api/boards/{b}/tasks/{t}/restore", boardId, task).param("expectedVersion", "1")
                .with(as(ana, "USER")).with(csrf())).andExpect(status().isOk())
                .andExpect(jsonPath("$.task.commentCount").value(1));
        edit(as(luis, "USER"), c, 0, "Después de restaurar").andExpect(status().isOk());
    }

    @Test
    void enUnTableroArchivadoSeLeenYNoSeEscriben() throws Exception {
        UUID c = id(comment(luis, "Antes").andExpect(status().isCreated()).andReturn());
        jdbc.update("update board set archived_at = now() where id = ?", boardId);
        mvc.perform(get("/api/boards/{b}/tasks/{t}/comments", boardId, task).with(as(bea, "USER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        comment(luis, "No").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOARD_ARCHIVED"));
        edit(as(luis, "USER"), c, 0, "No").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOARD_ARCHIVED"));
        remove(as(luis, "USER"), c, 0).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOARD_ARCHIVED"));
        assertThat(jdbc.queryForObject("select body from task_comment where id = ?", String.class, c)).isEqualTo("Antes");
    }

    // ------------------------------------------------------------------ se van con la tarea; se quedan con el autor

    @Test
    void eliminarLaTareaBorraSusComentarios() throws Exception {
        UUID other = createTask("C-2");
        comment(luis, "Uno").andExpect(status().isCreated());
        comment(ana, "Dos").andExpect(status().isCreated());
        commentOn(other, luis, "De la otra").andExpect(status().isCreated());
        mvc.perform(delete("/api/boards/{b}/tasks/{t}", boardId, task).param("expectedVersion", "0")
                .with(as(ana, "USER")).with(csrf())).andExpect(status().isNoContent());
        assertThat(count()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from task_comment where task_id = ?", Long.class, other)).isEqualTo(1);
    }

    @Test
    void quienSaleDelTableroOSeDesactivaConservaSusComentariosConSuNombre() throws Exception {
        comment(luis, "Me voy").andExpect(status().isCreated());
        mvc.perform(post("/api/boards/{b}/leave", boardId).with(as(luis, "USER")).with(csrf()))
                .andExpect(status().isNoContent());
        jdbc.update("update app_user set active = false where id = ?", luisId);
        mvc.perform(get("/api/boards/{b}/tasks/{t}/comments", boardId, task).with(as(ana, "USER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].body").value("Me voy"))
                .andExpect(jsonPath("$[0].authorName").value("Luis"))
                .andExpect(jsonPath("$[0].authorActive").value(false))
                .andExpect(jsonPath("$[0].mine").value(false));
        // Ya no es miembro: no puede escribir ni leer.
        comment(luis, "Otro").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("BOARD_NOT_FOUND"));
    }

    // ------------------------------------------------------------------ ayudantes

    private ResultActions comment(String who, String body) throws Exception {
        return commentOn(task, who, body);
    }

    private ResultActions commentOn(UUID taskId, String who, String body) throws Exception {
        return mvc.perform(post("/api/boards/{b}/tasks/{t}/comments", boardId, taskId).with(as(who, "USER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"" + json(body) + "\"}"));
    }

    private ResultActions commentRaw(String who, String json) throws Exception {
        return mvc.perform(post("/api/boards/{b}/tasks/{t}/comments", boardId, task).with(as(who, "USER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions edit(SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor who, UUID comment,
                               long version, String body) throws Exception {
        return mvc.perform(put("/api/boards/{b}/tasks/{t}/comments/{c}", boardId, task, comment).with(who).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":" + version + ",\"body\":\"" + json(body) + "\"}"));
    }

    private ResultActions remove(SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor who, UUID comment,
                                 long version) throws Exception {
        return mvc.perform(delete("/api/boards/{b}/tasks/{t}/comments/{c}", boardId, task, comment)
                .param("expectedVersion", Long.toString(version)).with(who).with(csrf()));
    }

    private static String json(String text) {
        return text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\t", "\\t");
    }

    private static UUID id(MvcResult result) throws Exception {
        return UUID.fromString(JsonPath.read(result.getResponse().getContentAsString(), "$.id"));
    }

    private long count() {
        return jdbc.queryForObject("select count(*) from task_comment where task_id = ?", Long.class, task);
    }

    private Map<String, Object> taskRow() {
        return jdbc.queryForMap("select version, title_version, description_version, updated_at from task where id = ?", task);
    }

    private UUID createTask(String code) throws Exception {
        MvcResult result = mvc.perform(post("/api/boards/{b}/tasks", boardId).with(as(ana, "USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"columnId\":\"" + todo + "\",\"swimlaneId\":null,\"code\":\"" + code + "\",\"title\":\"t\"}"))
                .andExpect(status().isCreated()).andReturn();
        return UUID.fromString(JsonPath.read(result.getResponse().getContentAsString(), "$.task.id"));
    }

    private static SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor as(String name, String role) {
        return SecurityMockMvcRequestPostProcessors.user(name).roles(role);
    }
}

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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
import java.util.stream.Collectors;

import static com.kanban.boards.entity.BoardPermission.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unidad 2b-1 (diseño técnico del Hito 2b, §3.2 y §7): cada escritura de un tablero pide su permiso concreto.
 *
 * <p>HTTP sin {@code @Transactional}: cada petición confirma contra el PostgreSQL de Testcontainers, así que el trigger
 * diferido del propietario se ejecuta de verdad. El «miembro» es un usuario normal que no es el propietario y cuyos
 * permisos se fijan en cada caso.
 */
@SpringBootTest
@ActiveProfiles("test")
@RecordApplicationEvents
class BoardPermissionMatrixHttpIntegrationTest {
    @Autowired WebApplicationContext context;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired BoardRepository boards;
    @Autowired BoardCoordinationRepository coordination;
    @Autowired BoardMemberRepository members;
    @Autowired BoardColumnRepository columns;
    @Autowired SwimlaneRepository swimlanes;
    @Autowired ApplicationEvents events;

    MockMvc mvc;
    UUID boardId, todo, doing, lane, lane2, taskA, taskB, taskX, memberId;
    /** Comentario del miembro en la tarea A, para editarlo y borrarlo. */
    UUID memberComment;
    String owner, member, admin, outsider;

    /** Las escrituras de la tabla de §3.2 (la 21, crear tablero, no depende de un tablero). */
    enum Op {
        BOARD_UPDATE(Set.of(BOARD_EDIT), null, t -> put("/api/boards/{b}", t.boardId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Nuevo nombre\",\"expectedVersion\":" + t.version("board", t.boardId) + "}")),
        BOARD_ARCHIVE(Set.of(BoardPermission.BOARD_ARCHIVE), null, t -> post("/api/boards/{b}/archive", t.boardId)
                .param("expectedVersion", t.v("board", t.boardId))),
        BOARD_RESTORE(Set.of(BoardPermission.BOARD_ARCHIVE), t -> t.archiveBoard(),
                t -> post("/api/boards/{b}/restore", t.boardId).param("expectedVersion", t.v("board", t.boardId))),
        COLUMN_CREATE(Set.of(COLUMN_MANAGE), null, t -> post("/api/boards/{b}/columns", t.boardId)
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Nueva\"}")),
        COLUMN_RENAME(Set.of(COLUMN_MANAGE), null, t -> put("/api/boards/{b}/columns/{c}", t.boardId, t.todo)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Pendiente\",\"expectedVersion\":" + t.version("board_column", t.todo) + "}")),
        COLUMN_REORDER(Set.of(COLUMN_MANAGE), null, t -> put("/api/boards/{b}/columns/{c}/position", t.boardId, t.todo)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"position\":1,\"expectedVersion\":" + t.version("board_column", t.todo) + "}")),
        COLUMN_WIP(Set.of(COLUMN_MANAGE), null, t -> put("/api/boards/{b}/columns/{c}/wip", t.boardId, t.todo)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"limit\":5,\"mode\":\"FLEXIBLE\",\"expectedVersion\":" + t.version("board_column", t.todo) + "}")),
        /** Columna vacía: pide los dos permisos igualmente («no hay atajos»). */
        COLUMN_ARCHIVE(Set.of(COLUMN_MANAGE, TASK_ARCHIVE), null,
                t -> post("/api/boards/{b}/columns/{c}/archive", t.boardId, t.doing)
                        .param("expectedVersion", t.v("board_column", t.doing))),
        COLUMN_RESTORE(Set.of(COLUMN_MANAGE, TASK_ARCHIVE), t -> t.archiveColumn(t.doing),
                t -> post("/api/boards/{b}/columns/{c}/restore", t.boardId, t.doing)
                        .param("expectedVersion", t.v("board_column", t.doing))),
        /** Con 0 tareas basta {@code COLUMN_DELETE}. */
        COLUMN_DELETE_EMPTY(Set.of(COLUMN_DELETE), null,
                t -> delete("/api/boards/{b}/columns/{c}", t.boardId, t.doing).param("expectedTaskCount", "0")),
        /** Con tareas (activas y archivadas) pide también {@code TASK_DELETE}. */
        COLUMN_DELETE_WITH_TASKS(Set.of(COLUMN_DELETE, TASK_DELETE), null,
                t -> delete("/api/boards/{b}/columns/{c}", t.boardId, t.todo)
                        .param("expectedTaskCount", Long.toString(t.count("select count(*) from task where column_id = ?", t.todo)))),
        SWIMLANE_CREATE(Set.of(SWIMLANE_MANAGE), null, t -> post("/api/boards/{b}/swimlanes", t.boardId)
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Nuevo\"}")),
        SWIMLANE_RENAME(Set.of(SWIMLANE_MANAGE), null, t -> put("/api/boards/{b}/swimlanes/{s}", t.boardId, t.lane)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Equipo B\",\"expectedVersion\":" + t.version("swimlane", t.lane) + "}")),
        SWIMLANE_REORDER(Set.of(SWIMLANE_MANAGE), null, t -> put("/api/boards/{b}/swimlanes/{s}/position", t.boardId, t.lane)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"position\":1,\"expectedVersion\":" + t.version("swimlane", t.lane) + "}")),
        SWIMLANE_DELETE(Set.of(BoardPermission.SWIMLANE_DELETE), null,
                t -> delete("/api/boards/{b}/swimlanes/{s}", t.boardId, t.lane)
                        .param("expectedTaskCount", Long.toString(t.count("select count(*) from task where swimlane_id = ?", t.lane)))),
        TASK_CREATE(Set.of(TASK_EDIT), null, t -> post("/api/boards/{b}/tasks", t.boardId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"columnId\":\"" + t.todo + "\",\"swimlaneId\":null,\"code\":\"NEW-1\",\"title\":\"t\"}")),
        TASK_UPDATE(Set.of(TASK_EDIT), null, t -> patch("/api/boards/{b}/tasks/{t}", t.boardId, t.taskA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":" + t.dataVersion("title_version", t.taskA) + ",\"code\":\"A-2\",\"title\":\"Otro\"}")),
        /** Hito 3, unidad 3-1: descripción y color piden {@code TASK_EDIT} (criterio 1). */
        TASK_DESCRIPTION(Set.of(TASK_EDIT), null, t -> put("/api/boards/{b}/tasks/{t}/description", t.boardId, t.taskA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":" + t.dataVersion("description_version", t.taskA)
                        + ",\"description\":\"<p><strong>Hola</strong></p>\"}")),
        TASK_COLOR(Set.of(TASK_EDIT), null, t -> put("/api/boards/{b}/tasks/{t}/color", t.boardId, t.taskA)
                .contentType(MediaType.APPLICATION_JSON).content("{\"color\":\"GREEN\"}")),
        /** Hito 3, unidad 3-2: prioridad y fecha límite piden {@code TASK_EDIT} (criterio 1). */
        TASK_PRIORITY(Set.of(TASK_EDIT), null, t -> put("/api/boards/{b}/tasks/{t}/priority", t.boardId, t.taskA)
                .contentType(MediaType.APPLICATION_JSON).content("{\"priority\":\"URGENT\"}")),
        TASK_DEADLINE(Set.of(TASK_EDIT), null, t -> put("/api/boards/{b}/tasks/{t}/deadline", t.boardId, t.taskA)
                .contentType(MediaType.APPLICATION_JSON).content("{\"date\":\"2027-03-15\"}")),
        TASK_DEADLINE_CLEAR(Set.of(TASK_EDIT), t -> t.giveDeadline(t.taskA),
                t -> delete("/api/boards/{b}/tasks/{t}/deadline", t.boardId, t.taskA)),
        TASK_DUE_NOTE(Set.of(TASK_EDIT), t -> t.giveDeadline(t.taskA),
                t -> put("/api/boards/{b}/tasks/{t}/deadline/note", t.boardId, t.taskA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":" + t.dataVersion("deadline_version", t.taskA)
                                + ",\"note\":\"Pendiente de entorno\"}")),
        /** Hito 3, unidad 3-3: asignar y quitar responsables piden {@code TASK_EDIT} (criterio 1). */
        TASK_ASSIGN(Set.of(TASK_EDIT), null, t -> put("/api/boards/{b}/tasks/{t}/assignees/{u}", t.boardId, t.taskA, t.memberId)),
        TASK_UNASSIGN(Set.of(TASK_EDIT), t -> t.assign(t.taskA, t.memberId),
                t -> delete("/api/boards/{b}/tasks/{t}/assignees/{u}", t.boardId, t.taskA, t.memberId)),
        TASK_MOVE(Set.of(BoardPermission.TASK_MOVE), null, t -> post("/api/boards/{b}/tasks/{t}/move", t.boardId, t.taskA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":" + t.version("task", t.taskA) + ",\"columnId\":\"" + t.doing
                        + "\",\"swimlaneId\":null,\"position\":0}")),
        TASK_ARCHIVE_OP(Set.of(TASK_ARCHIVE), null, t -> post("/api/boards/{b}/tasks/{t}/archive", t.boardId, t.taskA)
                .param("expectedVersion", t.v("task", t.taskA))),
        TASK_RESTORE(Set.of(TASK_ARCHIVE), null, t -> post("/api/boards/{b}/tasks/{t}/restore", t.boardId, t.taskX)
                .param("expectedVersion", t.v("task", t.taskX))),
        TASK_DELETE_OP(Set.of(TASK_DELETE), null, t -> delete("/api/boards/{b}/tasks/{t}", t.boardId, t.taskA)
                .param("expectedVersion", t.v("task", t.taskA))),
        /**
         * Hito 3, unidad 3-4: comentar pide {@code TASK_EDIT} (criterio 7); editar y borrar, además, ser el autor. El
         * comentario de estas dos es del miembro ({@link #memberComment}).
         */
        COMMENT_CREATE(Set.of(TASK_EDIT), null, t -> post("/api/boards/{b}/tasks/{t}/comments", t.boardId, t.taskA)
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"Nuevo comentario\"}")),
        COMMENT_UPDATE(Set.of(TASK_EDIT), null,
                t -> put("/api/boards/{b}/tasks/{t}/comments/{c}", t.boardId, t.taskA, t.memberComment)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":" + t.version("task_comment", t.memberComment) + ",\"body\":\"Editado\"}")),
        COMMENT_DELETE(Set.of(TASK_EDIT), null,
                t -> delete("/api/boards/{b}/tasks/{t}/comments/{c}", t.boardId, t.taskA, t.memberComment)
                        .param("expectedVersion", t.v("task_comment", t.memberComment)));

        final Set<BoardPermission> required;
        final Step prepare;
        final Request request;

        Op(Set<BoardPermission> required, Step prepare, Request request) {
            this.required = required;
            this.prepare = prepare;
            this.request = request;
        }
    }

    @FunctionalInterface interface Request {
        MockHttpServletRequestBuilder build(BoardPermissionMatrixHttpIntegrationTest t) throws Exception;
    }

    @FunctionalInterface interface Step {
        void run(BoardPermissionMatrixHttpIntegrationTest t) throws Exception;
    }

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String s = UUID.randomUUID().toString().substring(0, 8);
        owner = "pm-owner-" + s; member = "pm-member-" + s; admin = "pm-admin-" + s; outsider = "pm-out-" + s;
        tx.executeWithoutResult(st -> {
            AppUser o = users.saveAndFlush(new AppUser(owner, "hash", "Propietaria", UserRole.USER, owner + "@test.local"));
            AppUser m = users.saveAndFlush(new AppUser(member, "hash", "Miembro", UserRole.USER, member + "@test.local"));
            users.saveAndFlush(new AppUser(admin, "hash", admin, UserRole.ADMIN, admin + "@test.local"));
            users.saveAndFlush(new AppUser(outsider, "hash", outsider, UserRole.USER, outsider + "@test.local"));
            Board b = boards.saveAndFlush(new Board(o.getId(), "Permisos", null));
            coordination.saveAndFlush(new BoardCoordination(b));
            members.saveAndFlush(BoardMember.owner(b, o));
            members.saveAndFlush(new BoardMember(b, m));
            boardId = b.getId();
            memberId = m.getId();
            todo = columns.saveAndFlush(new BoardColumn(boardId, "Todo", 0)).getId();
            doing = columns.saveAndFlush(new BoardColumn(boardId, "Doing", 1)).getId();
            lane = swimlanes.saveAndFlush(new Swimlane(boardId, "Equipo", 0)).getId();
            lane2 = swimlanes.saveAndFlush(new Swimlane(boardId, "Otro equipo", 1)).getId();
        });
        taskA = createTask(todo, null, "A");
        taskB = createTask(todo, lane, "B");
        taskX = createTask(todo, lane, "X");
        mvc.perform(post("/api/boards/{b}/tasks/{t}/archive", boardId, taskX).param("expectedVersion", "0")
                .with(as(owner, "USER")).with(csrf())).andExpect(status().isOk());
        memberComment = UUID.randomUUID();
        jdbc.update("insert into task_comment(id, task_id, board_id, author_id, body, created_at) values (?, ?, ?, ?, 'Mío', now())",
                memberComment, taskA, boardId, memberId);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from board where id = ?", boardId);
        jdbc.update("delete from app_user where username in (?, ?, ?, ?)", owner, member, admin, outsider);
    }

    // ------------------------------------------------------------------ matriz (criterios 2 y 3)

    @ParameterizedTest
    @EnumSource(Op.class)
    void cadaEscrituraPideSusPermisos(Op op) throws Exception {
        if (op.prepare != null) op.prepare.run(this);

        for (BoardPermission missing : op.required) {
            EnumSet<BoardPermission> almostAll = EnumSet.allOf(BoardPermission.class);
            almostAll.remove(missing);
            setMemberPermissions(almostAll);
            expectRejected(op, member, "USER", 403, "INSUFFICIENT_PERMISSIONS", "sin " + missing);
        }

        setMemberPermissions(op.required);
        String before = snapshot();
        events.clear();
        MvcResult result = mvc.perform(op.request.build(this).with(as(member, "USER")).with(csrf())).andReturn();
        assertThat(result.getResponse().getStatus()).as(op + " con exactamente " + op.required + ": "
                + result.getResponse().getContentAsString()).isBetween(200, 299);
        assertThat(snapshot()).as(op + " cambia el tablero").isNotEqualTo(before);
        assertThat(events.stream(BoardEvent.class).count()).as(op + " avisa").isEqualTo(1);
    }

    // ------------------------------------------------------------------ Lector (criterio 4)

    @Test
    void lectorNoEscribeNadaPeroLoLeeTodo() throws Exception {
        setMemberPermissions(EnumSet.noneOf(BoardPermission.class));
        for (Op op : Op.values()) expectRejected(op, member, "USER", 403, "INSUFFICIENT_PERMISSIONS", "Lector");

        var reader = as(member, "USER");
        mvc.perform(get("/api/boards/{b}", boardId).with(reader)).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessType").value("READER"))
                .andExpect(jsonPath("$.permissions.length()").value(0))
                .andExpect(jsonPath("$.readOnly").value(false));
        mvc.perform(get("/api/boards").with(reader)).andExpect(status().isOk())
                .andExpect(jsonPath("$.active[?(@.id == '" + boardId + "')].accessType").value("READER"));
        mvc.perform(get("/api/boards/{b}/columns", boardId).with(reader)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/boards/{b}/columns", boardId).param("archived", "true").with(reader)).andExpect(status().isOk());
        mvc.perform(get("/api/boards/{b}/swimlanes", boardId).with(reader)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/boards/{b}/tasks", boardId).with(reader)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/boards/{b}/tasks", boardId).param("q", "A").with(reader)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(taskA.toString()));
        mvc.perform(get("/api/boards/{b}/tasks/{t}", boardId, taskA).with(reader)).andExpect(status().isOk());
        mvc.perform(get("/api/boards/{b}/tasks/archived", boardId).with(reader)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(taskX.toString()));
        mvc.perform(get("/api/boards/{b}/tasks/archived/{t}", boardId, taskX).with(reader)).andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ ADMIN (criterio 10, parte 1)

    @Test
    void adminDeLaPlataformaSoloLee() throws Exception {
        for (Op op : Op.values()) expectRejected(op, admin, "ADMIN", 403, "INSUFFICIENT_PERMISSIONS", "ADMIN");

        mvc.perform(get("/api/boards/{b}", boardId).with(as(admin, "ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessType").value("ADMIN"))
                .andExpect(jsonPath("$.permissions.length()").value(0))
                .andExpect(jsonPath("$.readOnly").value(true))
                .andExpect(jsonPath("$.memberCount").value(2));
        mvc.perform(get("/api/boards").with(as(admin, "ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.active[?(@.id == '" + boardId + "')].accessType").value("ADMIN"));
    }

    @Test
    void quienNoEsMiembroNoSabeQueElTableroExiste() throws Exception {
        for (Op op : Op.values()) expectRejected(op, outsider, "USER", 404, "BOARD_NOT_FOUND", "no miembro");
    }

    // ------------------------------------------------------------------ tablero archivado (criterio 11)

    @Test
    void tableroArchivadoEsDeSoloLecturaParaTodos() throws Exception {
        for (Op op : Op.values()) if (op != Op.BOARD_RESTORE && op.prepare != null) op.prepare.run(this);
        archiveBoard();
        setMemberPermissions(EnumSet.allOf(BoardPermission.class));
        for (Op op : Op.values()) {
            if (op == Op.BOARD_RESTORE) continue;
            expectRejected(op, member, "USER", 409, "BOARD_ARCHIVED", "archivado, miembro con los 12");
            expectRejected(op, owner, "USER", 409, "BOARD_ARCHIVED", "archivado, propietario");
        }

        EnumSet<BoardPermission> withoutArchive = EnumSet.allOf(BoardPermission.class);
        withoutArchive.remove(BoardPermission.BOARD_ARCHIVE);
        setMemberPermissions(withoutArchive);
        expectRejected(Op.BOARD_RESTORE, member, "USER", 403, "INSUFFICIENT_PERMISSIONS", "restaurar sin BOARD_ARCHIVE");

        setMemberPermissions(EnumSet.of(BoardPermission.BOARD_ARCHIVE));
        mvc.perform(Op.BOARD_RESTORE.request.build(this).with(as(member, "USER")).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.archivedAt").doesNotExist())
                .andExpect(jsonPath("$.accessType").value("CUSTOM"));
    }

    @Test
    void restaurarUnTableroActivoSigueDandoBoardAlreadyActive() throws Exception {
        setMemberPermissions(EnumSet.of(BoardPermission.BOARD_ARCHIVE));
        expectRejected(Op.BOARD_RESTORE, member, "USER", 409, "BOARD_ALREADY_ACTIVE", "tablero activo");
    }

    // ------------------------------------------------------------------ BoardResponse (diseño §6.1)

    @Test
    void elPropietarioRecibeOwnerYLosDocePermisos() throws Exception {
        List<String> all = Arrays.stream(BoardPermission.values()).map(Enum::name).toList();
        MvcResult got = mvc.perform(get("/api/boards/{b}", boardId).with(as(owner, "USER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessType").value("OWNER"))
                .andExpect(jsonPath("$.readOnly").value(false))
                .andExpect(jsonPath("$.memberCount").value(2)).andReturn();
        assertThat(JsonPath.<List<String>>read(got.getResponse().getContentAsString(), "$.permissions"))
                .as("los 12, en el orden del catálogo").containsExactlyElementsOf(all);

        MvcResult created = mvc.perform(post("/api/boards").with(as(owner, "USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Nuevo\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessType").value("OWNER"))
                .andExpect(jsonPath("$.memberCount").value(1)).andReturn();
        String body = created.getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(body, "$.permissions")).containsExactlyElementsOf(all);
        UUID newBoard = UUID.fromString(JsonPath.read(body, "$.id"));
        try {
            Map<String, Object> row = jdbc.queryForMap("select * from board_member where board_id = ?", newBoard);
            for (BoardPermission p : BoardPermission.values()) assertThat(row.get(column(p))).as(p.name()).isEqualTo(true);
            mvc.perform(get("/api/boards").with(as(owner, "USER"))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.active[?(@.id == '" + newBoard + "')].accessType").value("OWNER"))
                    .andExpect(jsonPath("$.active[?(@.id == '" + boardId + "')].memberCount").value(2));
        } finally {
            jdbc.update("delete from board where id = ?", newBoard);
        }
    }

    @Test
    void elTipoDeAccesoDeUnMiembroSeDeduceDeSusPermisos() throws Exception {
        setMemberPermissions(BoardProfile.BASIC.permissions());
        expectAccessType("BASIC");
        setMemberPermissions(BoardProfile.COLLABORATOR.permissions());
        expectAccessType("COLLABORATOR");
        setMemberPermissions(EnumSet.of(TASK_EDIT));
        expectAccessType("CUSTOM");
        setMemberPermissions(EnumSet.allOf(BoardPermission.class));
        expectAccessType("CUSTOM");

        setMemberPermissions(EnumSet.of(BOARD_EDIT));
        mvc.perform(put("/api/boards/{b}", boardId).with(as(member, "USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Renombrado\",\"expectedVersion\":" + version("board", boardId) + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessType").value("CUSTOM"))
                .andExpect(jsonPath("$.permissions[0]").value("BOARD_EDIT"));
    }

    // ------------------------------------------------------------------ ayudantes

    private void expectRejected(Op op, String who, String role, int status, String code, String why) throws Exception {
        String before = snapshot();
        events.clear();
        MvcResult result = mvc.perform(op.request.build(this).with(as(who, role)).with(csrf())).andReturn();
        String body = result.getResponse().getContentAsString();
        assertThat(result.getResponse().getStatus()).as(op + " (" + why + "): " + body).isEqualTo(status);
        assertThat(JsonPath.<String>read(body, "$.code")).as(op + " (" + why + ")").isEqualTo(code);
        assertThat(snapshot()).as(op + " (" + why + ") no cambia nada").isEqualTo(before);
        assertThat(events.stream(BoardEvent.class).count()).as(op + " (" + why + ") no avisa").isZero();
    }

    private void expectAccessType(String expected) throws Exception {
        mvc.perform(get("/api/boards/{b}", boardId).with(as(member, "USER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessType").value(expected));
        mvc.perform(get("/api/boards").with(as(member, "USER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.active[?(@.id == '" + boardId + "')].accessType").value(expected));
    }

    void setMemberPermissions(Set<BoardPermission> granted) {
        String sets = Arrays.stream(BoardPermission.values()).map(p -> column(p) + " = " + granted.contains(p))
                .collect(Collectors.joining(", "));
        int updated = jdbc.update("update board_member set " + sets + " where board_id = ? and user_id = ?", boardId, memberId);
        assertThat(updated).isEqualTo(1);
    }

    /** Estado completo del tablero, para comprobar que un rechazo no cambia nada. */
    private String snapshot() {
        StringBuilder sb = new StringBuilder();
        sb.append(jdbc.queryForObject("select x::text from board x where id = ?", String.class, boardId));
        for (String table : List.of("board_member", "board_column", "swimlane", "task", "task_comment", "task_assignee")) {
            sb.append('\n').append(jdbc.queryForObject("select coalesce(string_agg(x::text, '|' order by x::text), '') from "
                    + table + " x where board_id = ?", String.class, boardId));
        }
        return sb.toString();
    }

    /** La persona ya es responsable de la tarea, para quitarla. */
    void assign(UUID task, UUID user) {
        jdbc.update("insert into task_assignee(task_id, board_id, user_id) values (?, ?, ?)", task, boardId, user);
    }

    /** La tarea ya tiene fecha límite, para quitarla o ponerle nota. */
    void giveDeadline(UUID task) {
        jdbc.update("update task set due_date = date '2027-01-10' where id = ?", task);
    }

    void archiveBoard() {
        jdbc.update("update board set archived_at = now() where id = ?", boardId);
    }

    void archiveColumn(UUID column) throws Exception {
        mvc.perform(post("/api/boards/{b}/columns/{c}/archive", boardId, column)
                        .param("expectedVersion", v("board_column", column)).with(as(owner, "USER")).with(csrf()))
                .andExpect(status().isOk());
    }

    private UUID createTask(UUID column, UUID swimlane, String code) throws Exception {
        MvcResult result = mvc.perform(post("/api/boards/{b}/tasks", boardId).with(as(owner, "USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"columnId\":\"" + column + "\",\"swimlaneId\":"
                                + (swimlane == null ? "null" : "\"" + swimlane + "\"")
                                + ",\"code\":\"" + code + "\",\"title\":\"t\"}"))
                .andExpect(status().isCreated()).andReturn();
        return UUID.fromString(JsonPath.read(result.getResponse().getContentAsString(), "$.task.id"));
    }

    long version(String table, UUID id) {
        return jdbc.queryForObject("select version from " + table + " where id = ?", Long.class, id);
    }

    String v(String table, UUID id) { return Long.toString(version(table, id)); }

    long dataVersion(String column, UUID task) {
        return jdbc.queryForObject("select " + column + " from task where id = ?", Long.class, task);
    }

    long count(String sql, UUID id) { return jdbc.queryForObject(sql, Long.class, id); }

    private static String column(BoardPermission p) { return "perm_" + p.name().toLowerCase(Locale.ROOT); }

    private static SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor as(String name, String role) {
        return SecurityMockMvcRequestPostProcessors.user(name).roles(role);
    }
}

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

import java.sql.Timestamp;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Corte vertical (ADR-001 D5): crear, editar, mover/reordenar y archivar tareas por HTTP.
 * Sin {@code @Transactional}: cada peticion confirma su transaccion, asi que los triggers DEFERRABLE,
 * los indices unicos parciales y las restricciones CHECK se evaluan de verdad (resto de H6).
 */
@SpringBootTest
@ActiveProfiles("test")
class TaskLifecycleHttpIntegrationTest {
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
    private UUID boardId, todo, doing, lane, otherBoardLane;
    private UUID otherBoardId;
    private String owner, admin, outsider;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String s = UUID.randomUUID().toString();
        owner = "cv-owner-" + s; admin = "cv-admin-" + s; outsider = "cv-out-" + s;
        tx.executeWithoutResult(st -> {
            AppUser o = users.saveAndFlush(new AppUser(owner, "hash", owner, UserRole.USER, owner + "@test.local"));
            users.saveAndFlush(new AppUser(admin, "hash", admin, UserRole.ADMIN, admin + "@test.local"));
            users.saveAndFlush(new AppUser(outsider, "hash", outsider, UserRole.USER, outsider + "@test.local"));
            boardId = board(o, "Corte vertical");
            todo = columns.saveAndFlush(new BoardColumn(boardId, "Todo", 0)).getId();
            doing = columns.saveAndFlush(new BoardColumn(boardId, "Doing", 1)).getId();
            lane = swimlanes.saveAndFlush(new Swimlane(boardId, "Equipo A", 0)).getId();
            otherBoardId = board(o, "Otro");
            otherBoardLane = swimlanes.saveAndFlush(new Swimlane(otherBoardId, "Ajeno", 0)).getId();
        });
    }

    private UUID board(AppUser o, String name) {
        Board b = boards.saveAndFlush(new Board(o.getId(), name, null));
        coordination.saveAndFlush(new BoardCoordination(b));
        members.saveAndFlush(BoardMember.owner(b, o));
        return b.getId();
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from board where id in (?, ?)", boardId, otherBoardId);
        jdbc.update("delete from app_user where username in (?, ?, ?)", owner, admin, outsider);
    }

    // ------------------------------------------------------------------ crear

    @Test
    void cv01_crearAnadeAlFinalDeSuGrupoYActualizaElTablero() throws Exception {
        Timestamp before = boardUpdatedAt();
        UUID a = create(todo, null, "K-1", "Primera");
        UUID b = create(todo, null, "K-2", "Segunda");
        UUID c = create(todo, lane, "K-3", "En swimlane");

        assertThat(position(a)).isZero();
        assertThat(position(b)).isEqualTo(1);
        assertThat(position(c)).as("cada swimlane es un grupo distinto").isZero();
        assertThat(row(b).get("version")).isEqualTo(0L);
        assertThat(boardUpdatedAt()).isAfter(before);
        assertThat(jdbc.queryForObject("select version from board where id = ?", Long.class, boardId))
                .as("modificar tareas no cambia la version del tablero").isZero();
    }

    @Test
    void cv02_crearRecortaCodigoYTituloEIgnoraLaPosicionDelCliente() throws Exception {
        create(todo, null, "K-1", "Primera");
        mvc.perform(post("/api/boards/{b}/tasks", boardId).with(owner()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"columnId\":\"" + todo + "\",\"code\":\"  K-2  \",\"title\":\"  Con espacios \",\"position\":0}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.task.code").value("K-2"))
                .andExpect(jsonPath("$.task.title").value("Con espacios"))
                .andExpect(jsonPath("$.task.position").value(1))
                .andExpect(jsonPath("$.task.swimlaneId").doesNotExist())
                .andExpect(jsonPath("$.operation.wipWarning").value(false));
    }

    @Test
    void cv03_crearRechazaDatosInvalidos() throws Exception {
        createRequest(todo, null, "   ", "Titulo").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        createRequest(todo, null, "K-1", "").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        createRequest(todo, null, "X".repeat(65), "Titulo").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        createRequest(todo, null, "K-1", "T".repeat(256)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        createRequest(null, null, "K-1", "Titulo").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        createRequest(UUID.randomUUID(), null, "K-1", "Titulo").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("COLUMN_NOT_FOUND"));
        createRequest(todo, otherBoardLane, "K-1", "Titulo").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SWIMLANE_NOT_FOUND"));
        jdbc.update("update board_column set archived_at = now() where id = ?", doing);
        createRequest(doing, null, "K-1", "Titulo").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COLUMN_ARCHIVED"));
        createRequest(todo, null, "X".repeat(64), "T".repeat(255)).andExpect(status().isCreated());
        assertThat(taskCount()).isEqualTo(1);
    }

    @Test
    void cv04_codigoUnicoEntreActivasSinDistinguirMayusculas() throws Exception {
        UUID first = create(todo, null, "K-1", "Primera");
        createRequest(doing, lane, " k-1 ", "Duplicada").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TASK_CODE_ALREADY_EXISTS"));
        archive(first, 0);
        createRequest(doing, null, "k-1", "Reutiliza el codigo de una archivada").andExpect(status().isCreated());
        createRequest(todo, null, "K-1", "Mismo codigo en otro tablero no cuenta, pero aqui si").andExpect(status().isConflict());
    }

    @Test
    void cv05_wipEstrictoRechazaYFlexibleAvisa() throws Exception {
        create(todo, null, "K-1", "Una");
        create(todo, lane, "K-2", "Dos, en otro swimlane: el WIP cuenta la columna entera");
        jdbc.update("update board_column set wip_limit = 2, wip_mode = 'STRICT' where id = ?", todo);
        createRequest(todo, null, "K-3", "Tres").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WIP_LIMIT_EXCEEDED"));
        assertThat(taskCount()).isEqualTo(2);

        jdbc.update("update board_column set wip_mode = 'FLEXIBLE' where id = ?", todo);
        createRequest(todo, null, "K-3", "Tres").andExpect(status().isCreated()).andExpect(jsonPath("$.operation.wipWarning").value(true));
    }

    // ------------------------------------------------------------------ editar

    @Test
    void cv06_editarCambiaCodigoYTituloYSubeSuVersionPeroNoLaDelSitio() throws Exception {
        UUID task = create(todo, null, "K-1", "Original");
        // Hito 3 §3.1: la version esperada es la de codigo y titulo; la del sitio (version) no cambia al editar.
        edit(task, 0, " K-1b ", " Nuevo ").andExpect(status().isOk())
                .andExpect(jsonPath("$.task.code").value("K-1b"))
                .andExpect(jsonPath("$.task.title").value("Nuevo"))
                .andExpect(jsonPath("$.task.titleVersion").value(1))
                .andExpect(jsonPath("$.task.version").value(0))
                .andExpect(jsonPath("$.task.position").value(0));
        edit(task, 1, "k-1B", "Cambio de mayusculas en su propio codigo").andExpect(status().isOk());
        assertThat(row(task)).containsEntry("title_version", 2L).containsEntry("version", 0L);
    }

    @Test
    void cv07_editarRechazaVersionObsoletaDuplicadoYArchivadaSinTocarNada() throws Exception {
        UUID a = create(todo, null, "K-1", "Uno");
        UUID b = create(todo, null, "K-2", "Dos");
        edit(a, 5, "K-9", "X").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RESOURCE_VERSION_CONFLICT"));
        edit(a, 0, "k-2", "X").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TASK_CODE_ALREADY_EXISTS"));
        edit(a, 0, "", "X").andExpect(status().isBadRequest());
        mvc.perform(patch("/api/boards/{b}/tasks/{t}", boardId, a).with(owner()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"K-9\",\"title\":\"X\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        assertThat(row(a)).containsEntry("code", "K-1").containsEntry("title", "Uno").containsEntry("version", 0L)
                .containsEntry("title_version", 0L);

        archive(b, 0);
        edit(b, 0, "K-2", "Editar archivada").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        edit(UUID.randomUUID(), 0, "K-5", "X").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
    }

    // ------------------------------------------------------------------ mover / reordenar

    @Test
    void cv08_reordenarDentroDelGrupoSoloVersionaLaTareaMovida() throws Exception {
        UUID a = create(todo, null, "A", "a"), b = create(todo, null, "B", "b"), c = create(todo, null, "C", "c");
        move(c, 0, todo, null, 0).andExpect(status().isOk())
                .andExpect(jsonPath("$.task.position").value(0)).andExpect(jsonPath("$.task.version").value(1));
        assertThat(order(todo, null)).containsExactly(c, a, b);
        assertThat(row(a).get("version")).as("D2: renumerar vecinas no las versiona").isEqualTo(0L);
        assertThat(row(b).get("version")).isEqualTo(0L);

        move(c, 1, todo, null, 99).andExpect(status().isOk()).andExpect(jsonPath("$.task.position").value(2));
        assertThat(order(todo, null)).as("una posicion mayor que el grupo se limita al final").containsExactly(a, b, c);

        move(c, 2, todo, null, 2).andExpect(status().isOk()).andExpect(jsonPath("$.task.version").value(2));
        assertThat(row(c).get("version")).as("mover al mismo sitio no cambia nada").isEqualTo(2L);
    }

    @Test
    void cv09_moverAOtraColumnaYSwimlaneNormalizaOrigenYDestino() throws Exception {
        UUID a = create(todo, null, "A", "a"), b = create(todo, null, "B", "b"), c = create(todo, null, "C", "c");
        UUID x = create(doing, lane, "X", "x"), y = create(doing, lane, "Y", "y");
        Timestamp before = boardUpdatedAt();

        move(b, 0, doing, lane, 1).andExpect(status().isOk())
                .andExpect(jsonPath("$.task.columnId").value(doing.toString()))
                .andExpect(jsonPath("$.task.swimlaneId").value(lane.toString()))
                .andExpect(jsonPath("$.task.position").value(1))
                .andExpect(jsonPath("$.task.version").value(1));
        assertThat(order(todo, null)).containsExactly(a, c);
        assertThat(order(doing, lane)).containsExactly(x, b, y);
        assertThat(boardUpdatedAt()).isAfter(before);

        move(b, 1, doing, null, 0).andExpect(status().isOk());
        assertThat(order(doing, lane)).as("cambiar solo de swimlane").containsExactly(x, y);
        assertThat(order(doing, null)).containsExactly(b);
        assertThat(row(a).get("version")).isEqualTo(0L);
    }

    @Test
    void cv10_moverAplicaWipSoloAlCambiarDeColumna() throws Exception {
        UUID a = create(todo, null, "A", "a");
        create(doing, null, "D", "d");
        jdbc.update("update board_column set wip_limit = 1, wip_mode = 'STRICT' where id = ?", doing);
        UUID d2 = taskIdByCode("D");

        move(a, 0, doing, null, 0).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WIP_LIMIT_EXCEEDED"));
        assertThat(row(a)).containsEntry("column_id", todo).containsEntry("position", 0L).containsEntry("version", 0L);

        move(d2, 0, doing, lane, 0).andExpect(status().isOk()).andExpect(jsonPath("$.operation.wipWarning").value(false));

        jdbc.update("update board_column set wip_mode = 'FLEXIBLE' where id = ?", doing);
        move(a, 0, doing, null, 0).andExpect(status().isOk()).andExpect(jsonPath("$.operation.wipWarning").value(true));
    }

    @Test
    void cv11_moverRechazaDestinosYVersionesInvalidos() throws Exception {
        UUID a = create(todo, null, "A", "a");
        move(a, 3, doing, null, 0).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RESOURCE_VERSION_CONFLICT"));
        move(a, 0, UUID.randomUUID(), null, 0).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("COLUMN_NOT_FOUND"));
        move(a, 0, doing, otherBoardLane, 0).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SWIMLANE_NOT_FOUND"));
        move(a, 0, doing, null, -1).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        jdbc.update("update board_column set archived_at = now() where id = ?", doing);
        move(a, 0, doing, null, 0).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COLUMN_ARCHIVED"));
        assertThat(row(a)).containsEntry("column_id", todo).containsEntry("version", 0L);
    }

    // ------------------------------------------------------------------ archivar

    @Test
    void cv12_archivarGuardaLaPosicionYNormalizaElGrupo() throws Exception {
        UUID a = create(todo, null, "A", "a"), b = create(todo, null, "B", "b"), c = create(todo, null, "C", "c");
        archive(b, 0).andExpect(status().isOk())
                .andExpect(jsonPath("$.task.archived").value(true))
                .andExpect(jsonPath("$.task.archiveOrigin").value("INDIVIDUAL"))
                .andExpect(jsonPath("$.task.position").doesNotExist());

        Map<String, Object> archived = row(b);
        assertThat(archived.get("position")).isNull();
        assertThat(archived.get("archived_position")).isEqualTo(1L);
        assertThat(archived.get("archived_at")).isNotNull();
        assertThat(order(todo, null)).containsExactly(a, c);
        assertThat(row(c).get("version")).isEqualTo(0L);

        mvc.perform(get("/api/boards/{b}/tasks", boardId).with(owner())).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/boards/{b}/tasks/archived", boardId).with(owner())).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(b.toString()));
        archive(b, 1).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        archive(a, 7).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RESOURCE_VERSION_CONFLICT"));
        mvc.perform(post("/api/boards/{b}/tasks/{t}/archive", boardId, a).with(owner()).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    // ------------------------------------------------------------------ permisos

    @Test
    void cv13_soloElPropietarioEscribeYNuncaEnTableroArchivado() throws Exception {
        UUID a = create(todo, null, "A", "a");
        mvc.perform(post("/api/boards/{b}/tasks", boardId).with(user(admin, "ADMIN")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body(todo, null, "Z", "z")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("INSUFFICIENT_PERMISSIONS"));
        mvc.perform(post("/api/boards/{b}/tasks", boardId).with(user(outsider, "USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body(todo, null, "Z", "z")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("BOARD_NOT_FOUND"));
        mvc.perform(post("/api/boards/{b}/tasks/{t}/archive", boardId, a).param("expectedVersion", "0")
                        .with(user(outsider, "USER")).with(csrf()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("BOARD_NOT_FOUND"));
        mvc.perform(post("/api/boards/{b}/tasks", boardId).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body(todo, null, "Z", "z")))
                .andExpect(status().isUnauthorized());

        jdbc.update("update board set archived_at = now() where id = ?", boardId);
        createRequest(todo, null, "Z", "z").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOARD_ARCHIVED"));
        edit(a, 0, "A", "b").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOARD_ARCHIVED"));
        move(a, 0, doing, null, 0).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOARD_ARCHIVED"));
        archive(a, 0).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOARD_ARCHIVED"));
        assertThat(taskCount()).isEqualTo(1);
        assertThat(row(a)).containsEntry("version", 0L).containsEntry("column_id", todo);
    }

    // ------------------------------------------------------------------ concurrencia (PostgreSQL real)

    @Test
    void cv14_altasConcurrentesRespetanWipEstrictoYCodigoUnico() throws Exception {
        jdbc.update("update board_column set wip_limit = 3, wip_mode = 'STRICT' where id = ?", todo);
        List<Integer> wip = parallel(8, i -> createRequest(todo, null, "W-" + i, "wip").andReturn());
        assertThat(wip.stream().filter(s -> s == 201).count()).isEqualTo(3);
        assertThat(wip.stream().filter(s -> s == 409).count()).isEqualTo(5);
        assertThat(order(todo, null)).hasSize(3);
        assertConsecutive(todo, null);

        List<Integer> codes = parallel(8, i -> createRequest(doing, null, "DUP", "copia " + i).andReturn());
        assertThat(codes.stream().filter(s -> s == 201).count()).isEqualTo(1);
        assertThat(codes.stream().filter(s -> s == 409).count()).isEqualTo(7);
    }

    @Test
    void cv15_movimientosConcurrentesDejanPosicionesConsecutivas() throws Exception {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 6; i++) ids.add(create(todo, null, "M-" + i, "m"));
        List<Integer> statuses = parallel(6, i -> move(ids.get(i), 0, i % 2 == 0 ? doing : todo, null, 0).andReturn());
        assertThat(statuses).allMatch(s -> s == 200);
        assertThat(order(todo, null).size() + order(doing, null).size()).isEqualTo(6);
        assertConsecutive(todo, null);
        assertConsecutive(doing, null);
        assertThat(order(doing, null)).containsExactlyInAnyOrder(ids.get(0), ids.get(2), ids.get(4));
    }

    // ------------------------------------------------------------------ utilidades

    // ------------------------------------------------------------------ listar y buscar (TSK-011 a TSK-014)

    @Test
    void cv16_listadosFiltrosYBusquedaRespetanSuAmbito() throws Exception {
        UUID a = create(todo, null, "WEB-1", "Pantalla de acceso");
        UUID b = create(todo, lane, "API-1", "Endpoint de acceso");
        UUID c = create(doing, null, "API-2", "Migracion");
        UUID d = create(todo, null, "WEB-2", "Archivada de acceso");
        archive(d, 0).andExpect(status().isOk());

        // TSK-011: solo activas, por columna; dentro de la columna, los swimlanes nombrados y al final «Sin asignar».
        mvc.perform(get("/api/boards/{b}/tasks", boardId).with(owner())).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].id").value(b.toString()))
                .andExpect(jsonPath("$[1].id").value(a.toString()))
                .andExpect(jsonPath("$[2].id").value(c.toString()));
        mvc.perform(get("/api/boards/{b}/tasks", boardId).param("columnId", doing.toString()).with(owner()))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(c.toString()));
        mvc.perform(get("/api/boards/{b}/tasks", boardId).param("swimlaneId", lane.toString()).with(owner()))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(b.toString()));

        // TSK-014: unassigned=true devuelve solo las de swimlane null; combinado con swimlaneId es invalido.
        mvc.perform(get("/api/boards/{b}/tasks", boardId).param("unassigned", "true").with(owner()))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(a.toString()))
                .andExpect(jsonPath("$[1].id").value(c.toString()));
        mvc.perform(get("/api/boards/{b}/tasks", boardId).param("unassigned", "true").param("swimlaneId", lane.toString())
                .with(owner())).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(get("/api/boards/{b}/tasks", boardId).param("swimlaneId", otherBoardLane.toString()).with(owner()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SWIMLANE_NOT_FOUND"));

        // TSK-013: busca en codigo y titulo sin distinguir mayusculas, y solo dentro de su ambito (activas o archivo).
        mvc.perform(get("/api/boards/{b}/tasks", boardId).param("q", "api").with(owner()))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(b.toString()))
                .andExpect(jsonPath("$[1].id").value(c.toString()));
        mvc.perform(get("/api/boards/{b}/tasks", boardId).param("q", "  ACCESO ").with(owner()))
                .andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/boards/{b}/tasks", boardId).param("q", "zzz").with(owner()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        // TSK-012: el archivo solo contiene archivadas, y su busqueda no ve las activas.
        mvc.perform(get("/api/boards/{b}/tasks/archived", boardId).with(owner()))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(d.toString()))
                .andExpect(jsonPath("$[0].archived").value(true));
        mvc.perform(get("/api/boards/{b}/tasks/archived", boardId).param("q", "acceso").with(owner()))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(d.toString()));
        mvc.perform(get("/api/boards/{b}/tasks/archived", boardId).param("q", "api").with(owner()))
                .andExpect(jsonPath("$.length()").value(0));

        // TSK-041/042 en lectura: el ADMIN consulta sin ser miembro; un USER ajeno no ve el tablero.
        mvc.perform(get("/api/boards/{b}/tasks", boardId).param("q", "api").with(user(admin, "ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/boards/{b}/tasks/archived", boardId).with(user(outsider, "USER")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("BOARD_NOT_FOUND"));
    }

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

    private void assertConsecutive(UUID column, UUID swimlane) {
        List<Long> positions = jdbc.queryForList("""
                select position from task where column_id = ? and swimlane_id is not distinct from ?
                  and archived_at is null order by position""", Long.class, column, swimlane);
        for (int i = 0; i < positions.size(); i++) assertThat(positions.get(i)).isEqualTo((long) i);
    }

    private UUID create(UUID column, UUID swimlane, String code, String title) throws Exception {
        MvcResult result = createRequest(column, swimlane, code, title).andExpect(status().isCreated()).andReturn();
        return UUID.fromString(JsonPath.read(result.getResponse().getContentAsString(), "$.task.id"));
    }

    private ResultActions createRequest(UUID column, UUID swimlane, String code, String title) throws Exception {
        return mvc.perform(post("/api/boards/{b}/tasks", boardId).with(owner()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body(column, swimlane, code, title)));
    }

    private static String body(UUID column, UUID swimlane, String code, String title) {
        return "{\"columnId\":" + json(column) + ",\"swimlaneId\":" + json(swimlane)
                + ",\"code\":\"" + code + "\",\"title\":\"" + title + "\"}";
    }

    private static String json(UUID id) { return id == null ? "null" : "\"" + id + "\""; }

    private ResultActions edit(UUID task, long version, String code, String title) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .patch("/api/boards/{b}/tasks/{t}", boardId, task).with(owner()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":" + version + ",\"code\":\"" + code + "\",\"title\":\"" + title + "\"}"));
    }

    private ResultActions move(UUID task, long version, UUID column, UUID swimlane, int position) throws Exception {
        return mvc.perform(post("/api/boards/{b}/tasks/{t}/move", boardId, task).with(owner()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":" + version + ",\"columnId\":" + json(column)
                        + ",\"swimlaneId\":" + json(swimlane) + ",\"position\":" + position + "}"));
    }

    private ResultActions archive(UUID task, long version) throws Exception {
        return mvc.perform(post("/api/boards/{b}/tasks/{t}/archive", boardId, task)
                .param("expectedVersion", Long.toString(version)).with(owner()).with(csrf()));
    }

    private List<UUID> order(UUID column, UUID swimlane) {
        return jdbc.queryForList("""
                select id from task where column_id = ? and swimlane_id is not distinct from ?
                  and archived_at is null order by position""", UUID.class, column, swimlane);
    }

    private Map<String, Object> row(UUID task) {
        return jdbc.queryForMap("select * from task where id = ?", task);
    }

    private long position(UUID task) { return (Long) row(task).get("position"); }

    private UUID taskIdByCode(String code) {
        return jdbc.queryForObject("select id from task where board_id = ? and code = ?", UUID.class, boardId, code);
    }

    private long taskCount() {
        return jdbc.queryForObject("select count(*) from task where board_id = ?", Long.class, boardId);
    }

    private Timestamp boardUpdatedAt() {
        return jdbc.queryForObject("select updated_at from board where id = ?", Timestamp.class, boardId);
    }

    private SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor owner() { return user(owner, "USER"); }

    private static SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor user(String name, String role) {
        return SecurityMockMvcRequestPostProcessors.user(name).roles(role);
    }
}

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Crear una columna o un swimlane en un hueco concreto ({@code position} opcional). Sin posicion va al final; con ella
 * se inserta ahi y los siguientes se desplazan uno; una posicion mayor que el total se limita al final. Sin
 * {@code @Transactional}: cada peticion confirma su transaccion.
 */
@SpringBootTest
@ActiveProfiles("test")
class InsertColumnSwimlaneHttpIntegrationTest {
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
    private UUID boardId, colA, colB, colC, archivedCol, laneA, laneB;
    private String owner, basic;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String s = UUID.randomUUID().toString().substring(0, 8);
        owner = "ins-owner-" + s;
        basic = "ins-basic-" + s;
        tx.executeWithoutResult(st -> {
            AppUser o = users.saveAndFlush(new AppUser(owner, "hash", owner, UserRole.USER, owner + "@test.local"));
            AppUser b = users.saveAndFlush(new AppUser(basic, "hash", basic, UserRole.USER, basic + "@test.local"));
            Board board = boards.saveAndFlush(new Board(o.getId(), "Insertar", null));
            coordination.saveAndFlush(new BoardCoordination(board));
            members.saveAndFlush(BoardMember.owner(board, o));
            members.saveAndFlush(new BoardMember(board, b, EnumSet.of(BoardPermission.TASK_EDIT, BoardPermission.TASK_MOVE)));
            boardId = board.getId();
            colA = columns.saveAndFlush(new BoardColumn(boardId, "A", 0)).getId();
            colB = columns.saveAndFlush(new BoardColumn(boardId, "B", 1)).getId();
            colC = columns.saveAndFlush(new BoardColumn(boardId, "C", 2)).getId();
            // Una columna archivada no cuenta para las posiciones de las activas.
            BoardColumn archived = new BoardColumn(boardId, "Archivada", 99);
            archived.setArchivedAt(Instant.parse("2026-01-01T00:00:00Z"));
            archivedCol = columns.saveAndFlush(archived).getId();
            laneA = swimlanes.saveAndFlush(new Swimlane(boardId, "Equipo A", 0)).getId();
            laneB = swimlanes.saveAndFlush(new Swimlane(boardId, "Equipo B", 1)).getId();
        });
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from board where id = ?", boardId);
        jdbc.update("delete from app_user where username in (?, ?)", owner, basic);
    }

    // ------------------------------------------------------------------ columnas

    @Test
    void sinPosicionLaColumnaVaAlFinalComoAntes() throws Exception {
        UUID created = createColumn("{\"name\":\"Nueva\"}").andExpect(jsonPath("$.position").value(3)).id();
        assertColumnOrder(colA, colB, colC, created);
        assertColumnVersions(0, 0, 0);
    }

    @Test
    void conPosicionCeroLaColumnaVaAlPrincipioYLasDemasSeDesplazan() throws Exception {
        UUID created = createColumn("{\"name\":\"Nueva\",\"position\":0}").andExpect(jsonPath("$.position").value(0)).id();
        assertColumnOrder(created, colA, colB, colC);
        assertColumnVersions(1, 1, 1);
    }

    @Test
    void conPosicionEnMedioLaColumnaSeInsertaEnEseHueco() throws Exception {
        UUID created = createColumn("{\"name\":\"Nueva\",\"position\":2}").andExpect(jsonPath("$.position").value(2)).id();
        assertColumnOrder(colA, colB, created, colC);
        assertColumnVersions(0, 0, 1);
    }

    @Test
    void conPosicionIgualAlTotalLaColumnaVaAlFinal() throws Exception {
        UUID created = createColumn("{\"name\":\"Nueva\",\"position\":3}").andExpect(jsonPath("$.position").value(3)).id();
        assertColumnOrder(colA, colB, colC, created);
        assertColumnVersions(0, 0, 0);
    }

    @Test
    void unaPosicionMayorQueElTotalSeLimitaAlFinal() throws Exception {
        UUID created = createColumn("{\"name\":\"Nueva\",\"position\":50}").andExpect(jsonPath("$.position").value(3)).id();
        assertColumnOrder(colA, colB, colC, created);
        assertColumnVersions(0, 0, 0);
    }

    @Test
    void enUnTableroSinColumnasLaPrimeraQuedaEnLaPosicionCero() throws Exception {
        jdbc.update("delete from board_column where board_id = ? and archived_at is null", boardId);
        UUID created = createColumn("{\"name\":\"Primera\",\"position\":4}").andExpect(jsonPath("$.position").value(0)).id();
        assertColumnOrder(created);
    }

    @Test
    void unaPosicionNegativaSeRechazaSinCrearNada() throws Exception {
        mvc.perform(post("/api/boards/{b}/columns", boardId).with(as(owner)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Nueva\",\"position\":-1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        assertColumnOrder(colA, colB, colC);
    }

    @Test
    void insertarUnaColumnaSigueExigiendoGestionarColumnas() throws Exception {
        mvc.perform(post("/api/boards/{b}/columns", boardId).with(as(basic)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Nueva\",\"position\":0}"))
                .andExpect(status().isForbidden());
        assertColumnOrder(colA, colB, colC);
        assertColumnVersions(0, 0, 0);
    }

    // ------------------------------------------------------------------ swimlanes

    @Test
    void sinPosicionElSwimlaneVaAlFinalComoAntes() throws Exception {
        UUID created = createSwimlane("{\"name\":\"Nuevo\"}").andExpect(jsonPath("$.position").value(2)).id();
        assertLaneOrder(laneA, laneB, created);
        assertLaneVersions(0, 0);
    }

    @Test
    void conPosicionCeroElSwimlaneVaArribaYLosDemasBajan() throws Exception {
        UUID created = createSwimlane("{\"name\":\"Nuevo\",\"position\":0}").andExpect(jsonPath("$.position").value(0)).id();
        assertLaneOrder(created, laneA, laneB);
        assertLaneVersions(1, 1);
    }

    @Test
    void conPosicionEnMedioElSwimlaneSeInsertaEnEseHueco() throws Exception {
        UUID created = createSwimlane("{\"name\":\"Nuevo\",\"position\":1}").andExpect(jsonPath("$.position").value(1)).id();
        assertLaneOrder(laneA, created, laneB);
        assertLaneVersions(0, 1);
    }

    @Test
    void unaPosicionDeSwimlaneMayorQueElTotalSeLimitaAlFinal() throws Exception {
        UUID created = createSwimlane("{\"name\":\"Nuevo\",\"position\":9}").andExpect(jsonPath("$.position").value(2)).id();
        assertLaneOrder(laneA, laneB, created);
        assertLaneVersions(0, 0);
    }

    @Test
    void insertarUnSwimlaneSigueExigiendoGestionarSwimlanes() throws Exception {
        mvc.perform(post("/api/boards/{b}/swimlanes", boardId).with(as(basic)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Nuevo\",\"position\":0}"))
                .andExpect(status().isForbidden());
        assertLaneOrder(laneA, laneB);
        assertLaneVersions(0, 0);
    }

    // ------------------------------------------------------------------ utilidades

    private Created createColumn(String body) throws Exception {
        return new Created(mvc.perform(post("/api/boards/{b}/columns", boardId).with(as(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()));
    }

    private Created createSwimlane(String body) throws Exception {
        return new Created(mvc.perform(post("/api/boards/{b}/swimlanes", boardId).with(as(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()));
    }

    /** Las columnas activas, en este orden y con posiciones 0, 1, 2... sin huecos; la archivada no se toca. */
    private void assertColumnOrder(UUID... expected) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, position from board_column where board_id = ? and archived_at is null order by position", boardId);
        assertThat(rows).extracting(r -> r.get("id")).containsExactly((Object[]) expected);
        assertThat(rows).extracting(r -> ((Number) r.get("position")).longValue())
                .containsExactlyElementsOf(java.util.stream.LongStream.range(0, expected.length).boxed().toList());
        assertThat(jdbc.queryForObject("select position from board_column where id = ?", Long.class, archivedCol))
                .as("la columna archivada conserva su posicion").isEqualTo(99L);
    }

    /** Los swimlanes del tablero, en este orden y con posiciones 0, 1, 2... sin huecos. */
    private void assertLaneOrder(UUID... expected) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, position from swimlane where board_id = ? order by position", boardId);
        assertThat(rows).extracting(r -> r.get("id")).containsExactly((Object[]) expected);
        assertThat(rows).extracting(r -> ((Number) r.get("position")).longValue())
                .containsExactlyElementsOf(java.util.stream.LongStream.range(0, expected.length).boxed().toList());
    }

    /**
     * Versiones de A, B y C tras crear. Igual que al reordenar, la posicion de una columna forma parte de su version:
     * las que se desplazan suben una, y las que no se mueven ni la archivada no cambian.
     */
    private void assertColumnVersions(long a, long b, long c) {
        assertThat(List.of(columnVersion(colA), columnVersion(colB), columnVersion(colC)))
                .containsExactly(a, b, c);
        assertThat(columnVersion(archivedCol)).isZero();
    }

    /** Versiones de los swimlanes A y B tras crear, con la misma regla que las columnas. */
    private void assertLaneVersions(long a, long b) {
        assertThat(List.of(laneVersion(laneA), laneVersion(laneB))).containsExactly(a, b);
    }

    private long columnVersion(UUID id) {
        return jdbc.queryForObject("select version from board_column where id = ?", Long.class, id);
    }

    private long laneVersion(UUID id) {
        return jdbc.queryForObject("select version from swimlane where id = ?", Long.class, id);
    }

    private SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor as(String username) {
        return SecurityMockMvcRequestPostProcessors.user(username).roles("USER");
    }

    /** Respuesta 201 de crear: permite seguir comprobando el JSON y leer el id creado. */
    private record Created(ResultActions result) {
        Created andExpect(org.springframework.test.web.servlet.ResultMatcher matcher) throws Exception {
            result.andExpect(matcher);
            return this;
        }

        UUID id() throws Exception {
            return UUID.fromString(JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id"));
        }
    }
}

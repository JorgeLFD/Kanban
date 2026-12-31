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

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unidad 3-2 (diseño técnico del Hito 3, §2.2, §4, §6 y plan de pruebas): prioridad y fecha límite por HTTP, sin
 * {@code @Transactional}, contra el PostgreSQL de Testcontainers (los CHECK de V13 se evalúan de verdad).
 */
@SpringBootTest
@ActiveProfiles("test")
@RecordApplicationEvents
class TaskPriorityDeadlineHttpIntegrationTest {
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
        owner = "pd-owner-" + UUID.randomUUID();
        tx.executeWithoutResult(st -> {
            AppUser o = users.saveAndFlush(new AppUser(owner, "hash", "Propietaria", UserRole.USER, owner + "@test.local"));
            Board b = boards.saveAndFlush(new Board(o.getId(), "Prioridad y fecha", null));
            coordination.saveAndFlush(new BoardCoordination(b));
            members.saveAndFlush(BoardMember.owner(b, o));
            boardId = b.getId();
            todo = columns.saveAndFlush(new BoardColumn(boardId, "Todo", 0)).getId();
        });
        task = create("P-1");
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from board where id = ?", boardId);
        jdbc.update("delete from app_user where username = ?", owner);
    }

    @Test
    void unaTareaNuevaNaceConPrioridadMediaYSinFecha() throws Exception {
        mvc.perform(get("/api/boards/{b}/tasks/{t}", boardId, task).with(owner())).andExpect(status().isOk())
                .andExpect(jsonPath("$.priority").value("MEDIUM"))
                .andExpect(jsonPath("$.dueDate").value((Object) null))
                .andExpect(jsonPath("$.dueAt").value((Object) null))
                .andExpect(jsonPath("$.dueNote").value((Object) null))
                .andExpect(jsonPath("$.deadlineVersion").value(0));
        mvc.perform(get("/api/boards/{b}/tasks", boardId).with(owner()))
                .andExpect(jsonPath("$[0].priority").value("MEDIUM"))
                .andExpect(jsonPath("$[0].deadlineVersion").value(0));
    }

    // ------------------------------------------------------------------ prioridad

    @Test
    void laPrioridadSeGuardaSinVersionYAvisaConSuCampo() throws Exception {
        events.clear();
        priority("\"URGENT\"").andExpect(status().isOk())
                .andExpect(jsonPath("$.priority").value("URGENT"))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.description").value((Object) null));
        assertThat(row()).containsEntry("priority", "URGENT").containsEntry("version", 0L)
                .containsEntry("deadline_version", 0L);
        assertThat(onlyEvent().payload()).isEqualTo(Map.of("field", "PRIORITY"));
        mvc.perform(get("/api/boards/{b}/tasks", boardId).with(owner())).andExpect(jsonPath("$[0].priority").value("URGENT"));

        for (TaskPriority p : TaskPriority.values()) priority("\"" + p.name() + "\"").andExpect(status().isOk());
        events.clear();
        priority("\"URGENT\"").andExpect(status().isOk());
        assertThat(events.stream(BoardEvent.class).count()).as("la misma prioridad no avisa").isZero();
    }

    @Test
    void laPrioridadEsObligatoriaYDeLaLista() throws Exception {
        priority("\"HIGH\"").andExpect(status().isOk());
        events.clear();
        for (String bad : List.of("null", "\"\"", "\"high\"", "\"NONE\"", "2")) {
            priority(bad).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        mvc.perform(put("/api/boards/{b}/tasks/{t}/priority", boardId, task).with(owner()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        assertThat(row()).containsEntry("priority", "HIGH");
        assertThat(events.stream(BoardEvent.class).count()).isZero();
    }

    // ------------------------------------------------------------------ fecha límite

    @Test
    void laFechaSinHoraSeGuardaComoUnDia() throws Exception {
        events.clear();
        deadline("{\"date\":\"2027-03-15\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.dueDate").value("2027-03-15"))
                .andExpect(jsonPath("$.dueAt").value((Object) null))
                .andExpect(jsonPath("$.deadlineVersion").value(1))
                .andExpect(jsonPath("$.version").value(0));
        assertThat(row()).containsEntry("due_date", Date.valueOf("2027-03-15")).containsEntry("due_at", null)
                .containsEntry("deadline_version", 1L).containsEntry("version", 0L);
        BoardEvent event = onlyEvent();
        assertThat(event.payload()).isEqualTo(Map.of("field", "DEADLINE"));
        assertThat(event.version()).isEqualTo(1L);
        mvc.perform(get("/api/boards/{b}/tasks", boardId).with(owner()))
                .andExpect(jsonPath("$[0].dueDate").value("2027-03-15"))
                .andExpect(jsonPath("$[0].deadlineVersion").value(1));
    }

    @Test
    void laFechaConHoraSeGuardaComoUnInstanteEnUtc() throws Exception {
        deadline("{\"at\":\"2027-03-15T10:30:00+01:00\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.dueAt").value("2027-03-15T09:30:00Z"))
                .andExpect(jsonPath("$.dueDate").value((Object) null));
        assertThat(((Timestamp) row().get("due_at")).toInstant()).isEqualTo(Instant.parse("2027-03-15T09:30:00Z"));

        // Pasar de hora a día (y al revés) deja solo uno de los dos.
        deadline("{\"date\":\"2027-03-16\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.dueAt").value((Object) null)).andExpect(jsonPath("$.deadlineVersion").value(2));
        assertThat(row()).containsEntry("due_at", null).containsEntry("due_date", Date.valueOf("2027-03-16"));
        deadline("{\"at\":\"2027-03-16T08:00:00Z\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.dueDate").value((Object) null)).andExpect(jsonPath("$.deadlineVersion").value(3));
        assertThat(row()).containsEntry("due_date", null);
    }

    @Test
    void hayQueMandarExactamenteUnoDeLosDos() throws Exception {
        events.clear();
        for (String bad : List.of("{}", "{\"date\":null,\"at\":null}",
                "{\"date\":\"2027-03-15\",\"at\":\"2027-03-15T09:30:00Z\"}",
                "{\"date\":\"2027-02-30\"}", "{\"date\":\"15/03/2027\"}", "{\"at\":\"2027-03-15T09:30\"}",
                "{\"date\":\"0000-12-31\"}")) {
            deadline(bad).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        assertThat(row()).containsEntry("due_date", null).containsEntry("due_at", null)
                .containsEntry("deadline_version", 0L);
        assertThat(events.stream(BoardEvent.class).count()).isZero();
    }

    @Test
    void laMismaFechaNoSubeNadaNiAvisa() throws Exception {
        deadline("{\"date\":\"2027-03-15\"}").andExpect(status().isOk());
        deadline("{\"at\":\"2027-03-15T09:30:00Z\"}").andExpect(status().isOk());
        events.clear();
        deadline("{\"at\":\"2027-03-15T10:30:00+01:00\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.deadlineVersion").value(2));
        assertThat(events.stream(BoardEvent.class).count()).isZero();
    }

    @Test
    void cambiarLaFechaConservaLaNota() throws Exception {
        deadline("{\"date\":\"2027-03-15\"}").andExpect(status().isOk());
        note(1, "Pendiente de entorno").andExpect(status().isOk());
        deadline("{\"at\":\"2027-04-01T12:00:00Z\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.dueNote").value("Pendiente de entorno"))
                .andExpect(jsonPath("$.deadlineVersion").value(3));
    }

    // ------------------------------------------------------------------ nota

    @Test
    void laNotaSeRecortaVaciaLaQuitaYAvisa() throws Exception {
        deadline("{\"date\":\"2027-03-15\"}").andExpect(status().isOk());
        events.clear();
        note(1, "  Pendiente de entorno  ").andExpect(status().isOk())
                .andExpect(jsonPath("$.dueNote").value("Pendiente de entorno"))
                .andExpect(jsonPath("$.deadlineVersion").value(2));
        assertThat(row()).containsEntry("due_note", "Pendiente de entorno");
        BoardEvent event = onlyEvent();
        assertThat(event.payload()).isEqualTo(Map.of("field", "DEADLINE"));
        assertThat(event.version()).isEqualTo(2L);

        events.clear();
        note(2, "Pendiente de entorno").andExpect(status().isOk()).andExpect(jsonPath("$.deadlineVersion").value(2));
        assertThat(events.stream(BoardEvent.class).count()).as("la misma nota no avisa").isZero();

        note(2, "   ").andExpect(status().isOk()).andExpect(jsonPath("$.dueNote").value((Object) null))
                .andExpect(jsonPath("$.deadlineVersion").value(3));
        noteRaw("{\"expectedVersion\":3,\"note\":null}").andExpect(status().isOk())
                .andExpect(jsonPath("$.deadlineVersion").value(3));
        assertThat(row()).containsEntry("due_note", null).containsEntry("due_date", Date.valueOf("2027-03-15"));
    }

    @Test
    void laNotaTieneComoMucho100CaracteresYNecesitaFecha() throws Exception {
        note(0, "Sin fecha").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        // Quitar una nota que no existe en una tarea sin fecha no es un error.
        note(0, "").andExpect(status().isOk()).andExpect(jsonPath("$.deadlineVersion").value(0));

        deadline("{\"date\":\"2027-03-15\"}").andExpect(status().isOk());
        events.clear();
        note(1, "ñ".repeat(101)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        noteRaw("{\"note\":\"x\"}").andExpect(status().isBadRequest());
        noteRaw("{\"expectedVersion\":-1,\"note\":\"x\"}").andExpect(status().isBadRequest());
        assertThat(events.stream(BoardEvent.class).count()).isZero();
        note(1, "ñ".repeat(100)).andExpect(status().isOk()).andExpect(jsonPath("$.dueNote").value("ñ".repeat(100)));
    }

    @Test
    void laNotaChocaSiOtroCambioLaFechaDesdeQueEmpezoAEscribir() throws Exception {
        deadline("{\"date\":\"2027-03-15\"}").andExpect(status().isOk());
        // Se empieza a escribir la nota con la versión 1; mientras, otro cambia la fecha.
        deadline("{\"date\":\"2027-03-20\"}").andExpect(status().isOk());
        events.clear();
        note(1, "Llega tarde").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_VERSION_CONFLICT"));
        assertThat(row()).containsEntry("due_note", null).containsEntry("deadline_version", 2L);
        assertThat(events.stream(BoardEvent.class).count()).isZero();
    }

    // ------------------------------------------------------------------ quitar la fecha

    @Test
    void quitarLaFechaQuitaTambienLaHoraYLaNota() throws Exception {
        deadline("{\"at\":\"2027-03-15T09:30:00Z\"}").andExpect(status().isOk());
        note(1, "Nota").andExpect(status().isOk());
        events.clear();
        clear().andExpect(status().isOk())
                .andExpect(jsonPath("$.dueAt").value((Object) null))
                .andExpect(jsonPath("$.dueDate").value((Object) null))
                .andExpect(jsonPath("$.dueNote").value((Object) null))
                .andExpect(jsonPath("$.deadlineVersion").value(3));
        assertThat(row()).containsEntry("due_at", null).containsEntry("due_note", null)
                .containsEntry("deadline_version", 3L);
        assertThat(onlyEvent().payload()).isEqualTo(Map.of("field", "DEADLINE"));

        events.clear();
        clear().andExpect(status().isOk()).andExpect(jsonPath("$.deadlineVersion").value(3));
        assertThat(events.stream(BoardEvent.class).count()).as("sin fecha no hay nada que quitar").isZero();
    }

    // ------------------------------------------------------------------ tarea y tablero archivados (criterio 12)

    @Test
    void unaTareaArchivadaDa404YUnTableroArchivado409() throws Exception {
        UUID other = create("P-2");
        jdbc.update("update task set due_date = date '2027-01-10' where id = ?", other);
        archive();
        priority("\"HIGH\"").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        deadline("{\"date\":\"2027-03-15\"}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        clear().andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        note(0, "x").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));

        jdbc.update("update board set archived_at = now() where id = ?", boardId);
        String base = "/api/boards/" + boardId + "/tasks/" + other;
        for (var request : List.of(
                put(base + "/priority").contentType(MediaType.APPLICATION_JSON).content("{\"priority\":\"HIGH\"}"),
                put(base + "/deadline").contentType(MediaType.APPLICATION_JSON).content("{\"date\":\"2027-03-15\"}"),
                delete(base + "/deadline"),
                put(base + "/deadline/note").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":0,\"note\":\"x\"}"))) {
            mvc.perform(request.with(owner()).with(csrf())).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("BOARD_ARCHIVED"));
        }
        assertThat(jdbc.queryForMap("select priority, due_date, due_note from task where id = ?", other))
                .containsEntry("priority", "MEDIUM").containsEntry("due_date", Date.valueOf("2027-01-10"))
                .containsEntry("due_note", null);
    }

    @Test
    void alRestaurarLaTareaConservaPrioridadYFecha() throws Exception {
        priority("\"URGENT\"").andExpect(status().isOk());
        deadline("{\"at\":\"2027-03-15T09:30:00Z\"}").andExpect(status().isOk());
        note(1, "Guardada").andExpect(status().isOk());
        archive();
        mvc.perform(get("/api/boards/{b}/tasks/archived", boardId).with(owner()))
                .andExpect(jsonPath("$[0].priority").value("URGENT"))
                .andExpect(jsonPath("$[0].dueAt").value("2027-03-15T09:30:00Z"));
        mvc.perform(post("/api/boards/{b}/tasks/{t}/restore", boardId, task).param("expectedVersion", version())
                .with(owner()).with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/api/boards/{b}/tasks/{t}", boardId, task).with(owner())).andExpect(status().isOk())
                .andExpect(jsonPath("$.priority").value("URGENT"))
                .andExpect(jsonPath("$.dueAt").value("2027-03-15T09:30:00Z"))
                .andExpect(jsonPath("$.dueNote").value("Guardada"))
                .andExpect(jsonPath("$.deadlineVersion").value(2));
    }

    @Test
    void laBaseRechazaLasDosFechasALaVezYUnaNotaSinFecha() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
                        "update task set due_date = ?, due_at = now() where id = ?", LocalDate.of(2027, 1, 1), task))
                .hasMessageContaining("chk_task_due_one");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
                        "update task set due_note = 'x' where id = ?", task))
                .hasMessageContaining("chk_task_due_note");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
                        "update task set priority = 'NONE' where id = ?", task))
                .hasMessageContaining("chk_task_priority");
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

    private ResultActions priority(String json) throws Exception {
        return mvc.perform(put("/api/boards/{b}/tasks/{t}/priority", boardId, task).with(owner()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"priority\":" + json + "}"));
    }

    private ResultActions deadline(String body) throws Exception {
        return mvc.perform(put("/api/boards/{b}/tasks/{t}/deadline", boardId, task).with(owner()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions clear() throws Exception {
        return mvc.perform(delete("/api/boards/{b}/tasks/{t}/deadline", boardId, task).with(owner()).with(csrf()));
    }

    private ResultActions note(long version, String note) throws Exception {
        return noteRaw("{\"expectedVersion\":" + version + ",\"note\":\"" + note + "\"}");
    }

    private ResultActions noteRaw(String body) throws Exception {
        return mvc.perform(put("/api/boards/{b}/tasks/{t}/deadline/note", boardId, task).with(owner()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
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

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

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unidad 3-3 (diseño técnico del Hito 3, §2.3, §3.1, §4 y plan de pruebas; especificación §8; criterios 1, 6 y 12):
 * responsables por HTTP, sin {@code @Transactional}, contra el PostgreSQL de Testcontainers.
 *
 * <p>Ana es la propietaria, Luis un Colaborador, Bea una Lectora y Carlos un miembro Básico. Olga existe pero no es
 * miembro. La matriz de permisos completa (sin {@code TASK_EDIT}, ADMIN, no miembro, tablero archivado) está en
 * {@link BoardPermissionMatrixHttpIntegrationTest}.
 */
@SpringBootTest
@ActiveProfiles("test")
@RecordApplicationEvents
class TaskAssigneeHttpIntegrationTest {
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
    private UUID boardId, todo, task, anaId, luisId, beaId, carlosId, olgaId;
    private String ana, luis, bea, carlos, olga, admin;
    private final List<String> extraUsers = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String s = UUID.randomUUID().toString().substring(0, 8);
        ana = "as-ana-" + s; luis = "as-luis-" + s; bea = "as-bea-" + s; carlos = "as-carlos-" + s;
        olga = "as-olga-" + s; admin = "as-admin-" + s;
        tx.executeWithoutResult(st -> {
            AppUser a = users.saveAndFlush(new AppUser(ana, "hash", "Ana Pérez", UserRole.USER, ana + "@test.local"));
            AppUser l = users.saveAndFlush(new AppUser(luis, "hash", "Luis", UserRole.USER, luis + "@test.local"));
            AppUser b = users.saveAndFlush(new AppUser(bea, "hash", "Bea", UserRole.USER, bea + "@test.local"));
            AppUser c = users.saveAndFlush(new AppUser(carlos, "hash", "Carlos", UserRole.USER, carlos + "@test.local"));
            AppUser o = users.saveAndFlush(new AppUser(olga, "hash", "Olga", UserRole.USER, olga + "@test.local"));
            users.saveAndFlush(new AppUser(admin, "hash", "Admin", UserRole.ADMIN, admin + "@test.local"));
            Board board = boards.saveAndFlush(new Board(a.getId(), "Responsables", null));
            coordination.saveAndFlush(new BoardCoordination(board));
            members.saveAndFlush(BoardMember.owner(board, a));
            members.saveAndFlush(new BoardMember(board, l, BoardProfile.COLLABORATOR.permissions()));
            members.saveAndFlush(new BoardMember(board, b, EnumSet.noneOf(BoardPermission.class)));
            members.saveAndFlush(new BoardMember(board, c, BoardProfile.BASIC.permissions()));
            boardId = board.getId();
            anaId = a.getId(); luisId = l.getId(); beaId = b.getId(); carlosId = c.getId(); olgaId = o.getId();
            todo = columns.saveAndFlush(new BoardColumn(boardId, "Todo", 0)).getId();
        });
        task = createTask("R-1");
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from board where id = ?", boardId);
        jdbc.update("delete from app_user where username in (?, ?, ?, ?, ?, ?)", ana, luis, bea, carlos, olga, admin);
        extraUsers.forEach(u -> jdbc.update("delete from app_user where username = ?", u));
    }

    // ------------------------------------------------------------------ asignar y quitar (criterio 1)

    @Test
    void asignarYQuitarUnoAUnoSeVeEnLaTareaYEnElTableroYAvisa() throws Exception {
        events.clear();
        assign(luis, task, carlosId).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(task.toString()))
                .andExpect(jsonPath("$.assignees.length()").value(1))
                .andExpect(jsonPath("$.assignees[0].userId").value(carlosId.toString()))
                .andExpect(jsonPath("$.assignees[0].displayName").value("Carlos"))
                .andExpect(jsonPath("$.assignees[0].active").value(true))
                .andExpect(jsonPath("$.assignees[0].email").doesNotExist());
        expectOneAssigneesEvent();

        // Uno se asigna a sí mismo; el orden es el de asignación.
        assign(luis, task, luisId).andExpect(status().isOk())
                .andExpect(jsonPath("$.assignees[0].userId").value(carlosId.toString()))
                .andExpect(jsonPath("$.assignees[1].userId").value(luisId.toString()));
        mvc.perform(get("/api/boards/{b}/tasks", boardId).with(as(bea, "USER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].assignees.length()").value(2))
                .andExpect(jsonPath("$[0].assignees[1].displayName").value("Luis"));
        mvc.perform(get("/api/boards/{b}/tasks/{t}", boardId, task).with(as(admin, "ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.assignees.length()").value(2));

        events.clear();
        unassign(ana, task, carlosId).andExpect(status().isOk())
                .andExpect(jsonPath("$.assignees.length()").value(1))
                .andExpect(jsonPath("$.assignees[0].userId").value(luisId.toString()));
        expectOneAssigneesEvent();
        assertThat(assigned(task)).containsExactly(luisId);
    }

    @Test
    void repetirAsignarOQuitarNoCambiaNadaNiAvisa() throws Exception {
        assign(luis, task, carlosId).andExpect(status().isOk());
        Map<String, Object> before = row(task);
        events.clear();
        assign(luis, task, carlosId).andExpect(status().isOk()).andExpect(jsonPath("$.assignees.length()").value(1));
        unassign(luis, task, beaId).andExpect(status().isOk()).andExpect(jsonPath("$.assignees.length()").value(1));
        unassign(luis, task, UUID.randomUUID()).andExpect(status().isOk());
        assertThat(events.stream(BoardEvent.class).toList()).isEmpty();
        assertThat(row(task)).isEqualTo(before);
        assertThat(assigned(task)).containsExactly(carlosId);
    }

    @Test
    void asignarNoTocaNingunaVersionDeLaTarea() throws Exception {
        Map<String, Object> before = versions(task);
        assign(luis, task, carlosId).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.titleVersion").value(0));
        unassign(luis, task, carlosId).andExpect(status().isOk());
        assertThat(versions(task)).isEqualTo(before);
    }

    // ------------------------------------------------------------------ a quién (criterio 6)

    @Test
    void soloSeAsignaAMiembrosDelTablero() throws Exception {
        events.clear();
        for (UUID notMember : List.of(olgaId, UUID.randomUUID())) {
            assign(luis, task, notMember).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));
        }
        assertThat(assigned(task)).isEmpty();
        assertThat(events.stream(BoardEvent.class).toList()).isEmpty();
        // La Lectora es miembro: se le puede asignar aunque no edite.
        assign(luis, task, beaId).andExpect(status().isOk());
    }

    @Test
    void unDesactivadoNoSeAsignaPeroSiYaLoEstabaSeQuedaMarcadoYSePuedeQuitar() throws Exception {
        assign(luis, task, carlosId).andExpect(status().isOk());
        jdbc.update("update app_user set active = false where id = ?", carlosId);
        UUID other = createTask("R-2");
        events.clear();
        assign(luis, other, carlosId).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MEMBER_INACTIVE"));
        assertThat(assigned(other)).isEmpty();
        assertThat(events.stream(BoardEvent.class).toList()).isEmpty();

        mvc.perform(get("/api/boards/{b}/tasks", boardId).with(as(luis, "USER")))
                .andExpect(jsonPath("$[?(@.id == '" + task + "')].assignees[0].active").value(false));
        // Repetir la asignación de uno que ya está no es asignarle de nuevo: no falla ni cambia nada.
        assign(luis, task, carlosId).andExpect(status().isOk()).andExpect(jsonPath("$.assignees[0].active").value(false));
        unassign(luis, task, carlosId).andExpect(status().isOk()).andExpect(jsonPath("$.assignees.length()").value(0));
    }

    @Test
    void comoMuchoDiezResponsables() throws Exception {
        List<UUID> people = new ArrayList<>(List.of(anaId, luisId, beaId, carlosId));
        for (int i = people.size(); i < 11; i++) people.add(addMember("as-extra-" + i));
        for (int i = 0; i < 10; i++) assign(luis, task, people.get(i)).andExpect(status().isOk());
        events.clear();
        assign(luis, task, people.get(10)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TASK_ASSIGNEE_LIMIT"))
                .andExpect(jsonPath("$.message").value("Una tarea puede tener como mucho 10 responsables."));
        assertThat(events.stream(BoardEvent.class).toList()).isEmpty();
        // Repetir uno de los diez no es pasarse.
        assign(luis, task, people.get(0)).andExpect(status().isOk()).andExpect(jsonPath("$.assignees.length()").value(10));
        unassign(luis, task, people.get(0)).andExpect(status().isOk());
        assign(luis, task, people.get(10)).andExpect(status().isOk()).andExpect(jsonPath("$.assignees.length()").value(10));
    }

    // ------------------------------------------------------------------ salir del tablero (criterio 6, PO 9 y 16)

    @Test
    void alRetirarAAlguienDesapareceDeSusTareasActivasYArchivadasSinTocarLasDemas() throws Exception {
        UUID archived = createTask("R-2");
        assign(luis, task, carlosId).andExpect(status().isOk());
        assign(luis, task, luisId).andExpect(status().isOk());
        assign(luis, archived, carlosId).andExpect(status().isOk());
        archive(archived);
        Map<String, Object> taskBefore = versions(task), archivedBefore = versions(archived);

        events.clear();
        mvc.perform(delete("/api/boards/{b}/members/{u}", boardId, carlosId).param("expectedVersion", "0")
                .with(as(ana, "USER")).with(csrf())).andExpect(status().isNoContent());

        assertThat(assigned(task)).containsExactly(luisId);
        assertThat(assigned(archived)).isEmpty();
        assertThat(versions(task)).isEqualTo(taskBefore);
        assertThat(versions(archived)).isEqualTo(archivedBefore);
        // Basta el aviso de miembros: con él la pantalla relee el tablero, que ya trae las tareas sin esa persona.
        assertThat(events.stream(BoardEvent.class).map(BoardEvent::type).toList()).containsExactly(BoardEventType.MEMBER_REMOVED);
        mvc.perform(get("/api/boards/{b}/tasks/archived/{t}", boardId, archived).with(as(luis, "USER")))
                .andExpect(jsonPath("$.assignees.length()").value(0));
    }

    @Test
    void alSalirDelTableroDesapareceDeSusTareasYNoEstropeaLoQueOtroEscribe() throws Exception {
        assign(ana, task, luisId).andExpect(status().isOk());
        // Ana empieza a escribir el título, la descripción y la nota con estas versiones.
        jdbc.update("update task set due_date = date '2027-01-10' where id = ?", task);
        long title = dataVersion("title_version"), description = dataVersion("description_version"),
                deadline = dataVersion("deadline_version");

        mvc.perform(post("/api/boards/{b}/leave", boardId).with(as(luis, "USER")).with(csrf())).andExpect(status().isNoContent());
        assertThat(assigned(task)).isEmpty();

        // Y lo guarda después: nada choca.
        mvc.perform(patch("/api/boards/{b}/tasks/{t}", boardId, task).with(as(ana, "USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":" + title + ",\"code\":\"R-1\",\"title\":\"Nuevo título\"}"))
                .andExpect(status().isOk());
        mvc.perform(put("/api/boards/{b}/tasks/{t}/description", boardId, task).with(as(ana, "USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":" + description + ",\"description\":\"<p>Texto</p>\"}"))
                .andExpect(status().isOk());
        mvc.perform(put("/api/boards/{b}/tasks/{t}/deadline/note", boardId, task).with(as(ana, "USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":" + deadline + ",\"note\":\"Nota\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.assignees.length()").value(0));
        // Ya no es miembro: no se le puede volver a asignar.
        assign(ana, task, luisId).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));
    }

    @Test
    void pasarLaPropiedadNoCambiaNingunResponsable() throws Exception {
        assign(luis, task, anaId).andExpect(status().isOk());
        assign(luis, task, luisId).andExpect(status().isOk());
        long version = jdbc.queryForObject("select version from board where id = ?", Long.class, boardId);
        mvc.perform(post("/api/boards/{b}/transfer-ownership", boardId).with(as(ana, "USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newOwnerId\":\"" + luisId + "\",\"expectedVersion\":" + version + "}"))
                .andExpect(status().isOk());
        assertThat(assigned(task)).containsExactly(anaId, luisId);
    }

    // ------------------------------------------------------------------ tarea y tablero archivados (criterio 12)

    @Test
    void enUnaTareaArchivadaSeVenYNoSeCambianYAlRestaurarSeConservan() throws Exception {
        assign(luis, task, carlosId).andExpect(status().isOk());
        archive(task);
        events.clear();
        assign(luis, task, luisId).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        unassign(luis, task, carlosId).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        assertThat(events.stream(BoardEvent.class).toList()).isEmpty();
        mvc.perform(get("/api/boards/{b}/tasks/archived", boardId).with(as(bea, "USER")))
                .andExpect(jsonPath("$[0].assignees[0].userId").value(carlosId.toString()));

        long version = jdbc.queryForObject("select version from task where id = ?", Long.class, task);
        mvc.perform(post("/api/boards/{b}/tasks/{t}/restore", boardId, task).param("expectedVersion", Long.toString(version))
                        .with(as(ana, "USER")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.task.assignees[0].userId").value(carlosId.toString()));
    }

    @Test
    void enUnTableroArchivadoNoSeCambian() throws Exception {
        assign(luis, task, carlosId).andExpect(status().isOk());
        jdbc.update("update board set archived_at = now() where id = ?", boardId);
        assign(luis, task, luisId).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOARD_ARCHIVED"));
        unassign(luis, task, carlosId).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOARD_ARCHIVED"));
        assertThat(assigned(task)).containsExactly(carlosId);
    }

    @Test
    void eliminarLaTareaBorraSusAsignaciones() throws Exception {
        assign(luis, task, carlosId).andExpect(status().isOk());
        mvc.perform(delete("/api/boards/{b}/tasks/{t}", boardId, task).param("expectedVersion", "0")
                .with(as(ana, "USER")).with(csrf())).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select count(*) from task_assignee where task_id = ?", Long.class, task)).isZero();
    }

    // ------------------------------------------------------------------ a la vez (diseño §3.1)

    @Test
    void dosPersonasAsignanALaVezAGenteDistintaYLaTareaQuedaConLasDos() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 5; round++) {
                UUID t = createTask("C-" + round);
                CountDownLatch start = new CountDownLatch(1);
                Future<Integer> first = pool.submit(() -> { start.await(); return assign(luis, t, carlosId).andReturn().getResponse().getStatus(); });
                Future<Integer> second = pool.submit(() -> { start.await(); return assign(ana, t, beaId).andReturn().getResponse().getStatus(); });
                start.countDown();
                assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo(200);
                assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(200);
                assertThat(assigned(t)).containsExactlyInAnyOrder(carlosId, beaId);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    // ------------------------------------------------------------------ ayudantes

    private void expectOneAssigneesEvent() {
        assertThat(events.stream(BoardEvent.class).toList()).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo(BoardEventType.TASK_UPDATED);
            assertThat(e.entityId()).isEqualTo(task);
            assertThat(e.payload()).isEqualTo(Map.of("field", "ASSIGNEES"));
        });
    }

    private ResultActions assign(String who, UUID taskId, UUID userId) throws Exception {
        return mvc.perform(put("/api/boards/{b}/tasks/{t}/assignees/{u}", boardId, taskId, userId)
                .with(as(who, "USER")).with(csrf()));
    }

    private ResultActions unassign(String who, UUID taskId, UUID userId) throws Exception {
        return mvc.perform(delete("/api/boards/{b}/tasks/{t}/assignees/{u}", boardId, taskId, userId)
                .with(as(who, "USER")).with(csrf()));
    }

    private void archive(UUID taskId) throws Exception {
        long version = jdbc.queryForObject("select version from task where id = ?", Long.class, taskId);
        mvc.perform(post("/api/boards/{b}/tasks/{t}/archive", boardId, taskId).param("expectedVersion", Long.toString(version))
                .with(as(ana, "USER")).with(csrf())).andExpect(status().isOk());
    }

    /** Responsables de la tarea en la base, por orden de asignación. */
    private List<UUID> assigned(UUID taskId) {
        return jdbc.queryForList("select user_id from task_assignee where task_id = ? order by assigned_at, user_id",
                UUID.class, taskId);
    }

    private Map<String, Object> versions(UUID taskId) {
        return jdbc.queryForMap("select version, title_version, description_version, deadline_version from task where id = ?",
                taskId);
    }

    private long dataVersion(String column) {
        return jdbc.queryForObject("select " + column + " from task where id = ?", Long.class, task);
    }

    private Map<String, Object> row(UUID taskId) {
        return jdbc.queryForMap("select version, title_version, updated_at from task where id = ?", taskId);
    }

    private UUID addMember(String prefix) {
        String name = prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        extraUsers.add(name);
        return tx.execute(st -> {
            AppUser user = users.saveAndFlush(new AppUser(name, "hash", name, UserRole.USER, name + "@test.local"));
            members.saveAndFlush(new BoardMember(boards.findById(boardId).orElseThrow(), user,
                    EnumSet.noneOf(BoardPermission.class)));
            return user.getId();
        });
    }

    private UUID createTask(String code) throws Exception {
        MvcResult result = mvc.perform(post("/api/boards/{b}/tasks", boardId).with(as(ana, "USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"columnId\":\"" + todo + "\",\"swimlaneId\":null,\"code\":\"" + code + "\",\"title\":\"t\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.task.assignees.length()").value(0)).andReturn();
        return UUID.fromString(JsonPath.read(result.getResponse().getContentAsString(), "$.task.id"));
    }

    private static SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor as(String name, String role) {
        return SecurityMockMvcRequestPostProcessors.user(name).roles(role);
    }
}

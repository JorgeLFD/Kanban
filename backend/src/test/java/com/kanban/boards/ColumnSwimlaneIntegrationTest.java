package com.kanban.boards;

import com.kanban.boards.entity.*;
import com.kanban.boards.repository.*;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ColumnSwimlaneIntegrationTest {
    @Autowired WebApplicationContext context;
    @Autowired UserRepository userRepository;
    @Autowired BoardRepository boardRepository;
    @Autowired BoardCoordinationRepository coordinationRepository;
    @Autowired BoardMemberRepository memberRepository;
    @Autowired BoardColumnRepository columnRepository;
    @Autowired SwimlaneRepository swimlaneRepository;
    @Autowired TaskRepository taskRepository;

    private MockMvc mockMvc;
    private AppUser owner;
    private AppUser other;
    private AppUser admin;
    private Board board;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String suffix = Long.toString(System.nanoTime());
        owner = user("column-owner-" + suffix, UserRole.USER);
        other = user("column-other-" + suffix, UserRole.USER);
        admin = user("column-admin-" + suffix, UserRole.ADMIN);
        board = boardRepository.saveAndFlush(new Board(owner.getId(), "Child operations", null));
        coordinationRepository.saveAndFlush(new BoardCoordination(board));
        memberRepository.saveAndFlush(BoardMember.owner(board, owner));
    }

    @Test
    void columnas_creanRenombranReordenanYConfiguranWip() throws Exception {
        String first = createColumn("Todo");
        String second = createColumn("Doing");

        mockMvc.perform(put(path(first)).with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Backlog\",\"expectedVersion\":0}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Backlog"));
        mockMvc.perform(put(path(second) + "/position").with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"position\":0,\"expectedVersion\":0}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.position").value(0));
        mockMvc.perform(put(path(second) + "/wip").with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"limit\":2,\"mode\":\"STRICT\",\"expectedVersion\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.wipLimit").value(2));
    }

    @Test
    void operacionHijaActualizaTimestampSinIncrementarVersionDeBoard() throws Exception {
        Instant before = board.getUpdatedAt();
        long version = board.getVersion();
        createColumn("Timestamp");
        entityManager().clear();
        Board reloaded = boardRepository.findById(board.getId()).orElseThrow();
        assertThat(reloaded.getVersion()).isEqualTo(version);
        assertThat(reloaded.getUpdatedAt()).isAfterOrEqualTo(before);
    }

    @Test
    void wipRechazaLimiteInferiorAlUsoActual() throws Exception {
        String column = createColumn("Doing");
        BoardColumn entity = columnRepository.findAll().stream().filter(c -> c.getBoardId().equals(board.getId())).findFirst().orElseThrow();
        taskRepository.saveAndFlush(new Task(board.getId(), entity.getId(), null, "WIP-1", "One", 0));

        mockMvc.perform(put(path(column) + "/wip").with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"limit\":0,\"mode\":\"STRICT\",\"expectedVersion\":0}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WIP_LIMIT_BELOW_CURRENT"));
    }

    @Test
    void archivarYRestaurarColumnaRestauraSoloTareasDeColumna() throws Exception {
        String column = createColumn("Doing");
        BoardColumn entity = columnRepository.findAll().stream().filter(c -> c.getBoardId().equals(board.getId())).findFirst().orElseThrow();
        Task active = taskRepository.saveAndFlush(new Task(board.getId(), entity.getId(), null, "COL-1", "Active", 0));
        Task individual = taskRepository.saveAndFlush(new Task(board.getId(), entity.getId(), null, "IND-1", "Individual", 1));
        individual.setArchivedAt(Instant.now());
        individual.setArchiveOrigin(ArchiveOrigin.INDIVIDUAL);
        taskRepository.flush();

        mockMvc.perform(post(path(column) + "/archive?expectedVersion=0").with(user(owner)).with(csrf()))
                .andExpect(status().isOk());
        assertThat(taskRepository.findById(active.getId()).orElseThrow().getArchiveOrigin()).isEqualTo(ArchiveOrigin.COLUMN);
        mockMvc.perform(post(path(column) + "/restore?expectedVersion=1").with(user(owner)).with(csrf()))
                .andExpect(status().isOk());
        assertThat(taskRepository.findById(active.getId()).orElseThrow().getArchivedAt()).isNull();
        assertThat(taskRepository.findById(individual.getId()).orElseThrow().getArchiveOrigin()).isEqualTo(ArchiveOrigin.INDIVIDUAL);
    }

    @Test
    void swimlaneSeCreaReordenaYAlEliminarReasignaTareasAUnassigned() throws Exception {
        createColumn("Todo");
        String lane = mockMvc.perform(post("/api/boards/" + board.getId() + "/swimlanes").with(user(owner)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Backend\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        java.util.UUID laneId = java.util.UUID.fromString(com.jayway.jsonpath.JsonPath.read(lane, "$.id"));
        BoardColumn columnEntity = columnRepository.findAll().stream().filter(c -> c.getBoardId().equals(board.getId())).findFirst().orElseThrow();
        Task task = taskRepository.saveAndFlush(new Task(board.getId(), columnEntity.getId(), laneId, "LANE-1", "Lane task", 0));

        mockMvc.perform(delete("/api/boards/" + board.getId() + "/swimlanes/" + laneId).param("expectedTaskCount", "1").with(user(owner)).with(csrf()))
                .andExpect(status().isNoContent());
        assertThat(taskRepository.findById(task.getId()).orElseThrow().getSwimlaneId()).isNull();
    }

    @Test
    void eliminarSwimlaneNormalizaColisionesConUnassignedYConservaArchivadas() throws Exception {
        createColumn("Todo");
        UUID columnId = UUID.fromString(columnRepository.findAll().stream()
                .filter(c -> c.getBoardId().equals(board.getId())).findFirst().orElseThrow().getId().toString());
        UUID firstLane = createSwimlane("Backend");
        UUID secondLane = createSwimlane("Frontend");

        Task laneOne = taskRepository.saveAndFlush(new Task(board.getId(), columnId, firstLane, "L1", "Lane one", 0));
        Task laneTwo = taskRepository.saveAndFlush(new Task(board.getId(), columnId, secondLane, "L2", "Lane two", 0));
        taskRepository.saveAndFlush(new Task(board.getId(), columnId, null, "U1", "Unassigned", 1));
        Task archived = taskRepository.saveAndFlush(new Task(board.getId(), columnId, firstLane, "A1", "Archived", 2));
        archived.setArchivedAt(Instant.now());
        archived.setArchiveOrigin(ArchiveOrigin.INDIVIDUAL);
        taskRepository.saveAndFlush(archived);

        mockMvc.perform(delete("/api/boards/" + board.getId() + "/swimlanes/" + firstLane)
                        .param("expectedTaskCount", "2").with(user(owner)).with(csrf()))
                .andExpect(status().isNoContent());

        List<Task> result = taskRepository.findByBoardIdOrderByColumnIdAscPositionAscIdAsc(board.getId()).stream()
                .sorted(java.util.Comparator.comparing(Task::getPosition).thenComparing(Task::getId)).toList();
        assertThat(result.stream().filter(t -> t.getArchivedAt() == null && t.getSwimlaneId() == null)
                .map(Task::getPosition).toList()).containsExactly(0L, 1L);
        assertThat(result).filteredOn(t -> t.getId().equals(laneOne.getId())).singleElement()
                .satisfies(t -> assertThat(t.getSwimlaneId()).isNull());
        assertThat(result).filteredOn(t -> t.getId().equals(laneTwo.getId())).singleElement()
                .satisfies(t -> assertThat(t.getSwimlaneId()).isEqualTo(secondLane));
        assertThat(result).filteredOn(t -> t.getId().equals(archived.getId())).singleElement()
                .satisfies(t -> {
                    assertThat(t.getSwimlaneId()).isNull();
                    assertThat(t.getArchivedAt()).isNotNull();
                    assertThat(t.getArchiveOrigin()).isEqualTo(ArchiveOrigin.INDIVIDUAL);
                });
    }

    @Test
    void eliminarSwimlaneVacioNoModificaTareas() throws Exception {
        UUID lane = createSwimlane("Empty");
        mockMvc.perform(delete("/api/boards/" + board.getId() + "/swimlanes/" + lane)
                .param("expectedTaskCount", "0").with(user(owner)).with(csrf()))
                .andExpect(status().isNoContent());
        assertThat(swimlaneRepository.findById(lane)).isEmpty();
        assertThat(taskRepository.findByBoardIdOrderByColumnIdAscPositionAscIdAsc(board.getId())).isEmpty();
    }

    @Test
    void restaurarColumnaStrictSuperandoWipRechazaTodaLaOperacion() throws Exception {
        String columnId = createColumn("Strict");
        BoardColumn column = columnRepository.findById(UUID.fromString(columnId)).orElseThrow();
        taskRepository.saveAndFlush(new Task(board.getId(), column.getId(), null, "WIP-S", "Strict task", 0));
        mockMvc.perform(post(path(columnId) + "/archive").param("expectedVersion", Long.toString(column.getVersion()))
                        .with(user(owner)).with(csrf())).andExpect(status().isOk());
        BoardColumn archived = columnRepository.findById(column.getId()).orElseThrow();
        archived.setWipLimit(0);
        archived.setWipMode(WipMode.STRICT);
        columnRepository.saveAndFlush(archived);
        mockMvc.perform(post(path(columnId) + "/restore").param("expectedVersion", Long.toString(archived.getVersion()))
                        .param("expectedTaskCount", "2").with(user(owner)).with(csrf()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WIP_LIMIT_EXCEEDED"));
        assertThat(columnRepository.findById(column.getId()).orElseThrow().getArchivedAt()).isNotNull();
        assertThat(taskRepository.findById(taskRepository.findAll().stream().filter(t -> t.getCode().equals("WIP-S")).findFirst().orElseThrow().getId()).orElseThrow().getArchivedAt()).isNotNull();
    }

    @Test
    void restaurarColumnaFlexibleSuperandoWipRestauraYAdvierte() throws Exception {
        String columnId = createColumn("Flexible");
        BoardColumn column = columnRepository.findById(UUID.fromString(columnId)).orElseThrow();
        taskRepository.saveAndFlush(new Task(board.getId(), column.getId(), null, "WIP-F", "Flexible task", 0));
        mockMvc.perform(post(path(columnId) + "/archive").param("expectedVersion", Long.toString(column.getVersion()))
                        .with(user(owner)).with(csrf())).andExpect(status().isOk());
        BoardColumn archived = columnRepository.findById(column.getId()).orElseThrow();
        archived.setWipLimit(0);
        archived.setWipMode(WipMode.FLEXIBLE);
        columnRepository.saveAndFlush(archived);
        mockMvc.perform(post(path(columnId) + "/restore").param("expectedVersion", Long.toString(archived.getVersion()))
                        .param("expectedTaskCount", "0").with(user(owner)).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.warning").value("WIP_LIMIT_EXCEEDED"));
        assertThat(columnRepository.findById(column.getId()).orElseThrow().getArchivedAt()).isNull();
        assertThat(taskRepository.findAll().stream().filter(t -> t.getCode().equals("WIP-F")).findFirst().orElseThrow().getArchivedAt()).isNull();
    }

    @Test
    void restaurarColumnaConCodigoDuplicadoRechazaSinCambiosYExponeCodigo() throws Exception {
        String targetId = createColumn("Target");
        String otherId = createColumn("Other");
        BoardColumn target = columnRepository.findById(UUID.fromString(targetId)).orElseThrow();
        BoardColumn otherColumn = columnRepository.findById(UUID.fromString(otherId)).orElseThrow();
        Task archivedTask = new Task(board.getId(), target.getId(), null, "DUP-1", "Archived", 0);
        archivedTask.setArchivedAt(Instant.now());
        archivedTask.setArchiveOrigin(ArchiveOrigin.COLUMN);
        taskRepository.saveAndFlush(archivedTask);
        taskRepository.saveAndFlush(new Task(board.getId(), otherColumn.getId(), null, "DUP-1", "Active", 0));
        mockMvc.perform(post(path(targetId) + "/archive").param("expectedVersion", Long.toString(target.getVersion()))
                        .with(user(owner)).with(csrf())).andExpect(status().isOk());
        BoardColumn archived = columnRepository.findById(target.getId()).orElseThrow();
        mockMvc.perform(post(path(targetId) + "/restore").param("expectedVersion", Long.toString(archived.getVersion()))
                        .with(user(owner)).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TASK_CODE_ALREADY_EXISTS"))
                .andExpect(jsonPath("$.conflictingCodes[0]").value("dup-1"));
        assertThat(columnRepository.findById(target.getId()).orElseThrow().getArchivedAt()).isNotNull();
        assertThat(taskRepository.findAll().stream().filter(t -> t.getCode().equals("DUP-1"))
                .filter(t -> t.getColumnId().equals(target.getId())).allMatch(t -> t.getArchivedAt() != null)).isTrue();
    }

    @Test
    void adminSoloLeeYNoMiembroNoVeElementos() throws Exception {
        createColumn("Todo");
        mockMvc.perform(get("/api/boards/" + board.getId() + "/columns").with(user(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].readOnly").value(true));
        mockMvc.perform(get("/api/boards/" + board.getId() + "/columns").with(user(other)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("BOARD_NOT_FOUND"));
    }

    @Test
    void eliminarColumnaEliminaSusTareasIncluidaLaUltima() throws Exception {
        String column = createColumn("Only");
        BoardColumn entity = columnRepository.findAll().stream().filter(c -> c.getBoardId().equals(board.getId())).findFirst().orElseThrow();
        Task task = taskRepository.saveAndFlush(new Task(board.getId(), entity.getId(), null, "DEL-1", "Delete", 0));
        mockMvc.perform(delete(path(column)).param("expectedTaskCount", "1").with(user(owner)).with(csrf())).andExpect(status().isNoContent());
        assertThat(taskRepository.findById(task.getId())).isEmpty();
        assertThat(columnRepository.findById(entity.getId())).isEmpty();
    }

    private String createColumn(String name) throws Exception {
        return com.jayway.jsonpath.JsonPath.read(mockMvc.perform(post("/api/boards/" + board.getId() + "/columns")
                        .with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }
    private UUID createSwimlane(String name) throws Exception {
        String body = mockMvc.perform(post("/api/boards/" + board.getId() + "/swimlanes")
                        .with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(com.jayway.jsonpath.JsonPath.read(body, "$.id"));
    }
    private String path(String id) { return "/api/boards/" + board.getId() + "/columns/" + id; }
    private SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor user(AppUser u) {
        return SecurityMockMvcRequestPostProcessors.user(u.getUsername()).roles(u.getRole().name());
    }
    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    private jakarta.persistence.EntityManager entityManager() { return entityManager; }
    private AppUser user(String username, UserRole role) {
        return userRepository.saveAndFlush(new AppUser(username, "hash", username, role, username + "@test.local"));
    }
}
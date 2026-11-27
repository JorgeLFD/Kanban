package com.kanban.boards;

import com.jayway.jsonpath.JsonPath;
import com.kanban.boards.entity.*;
import com.kanban.boards.realtime.BoardAccessRevoked;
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
 * Unidad 2b-2 (diseño técnico del Hito 2b, §4 y §7): miembros en el servidor, con las reglas de §6 de la
 * especificación y el orden de comprobaciones de §4.
 *
 * <p>HTTP sin {@code @Transactional}: cada petición confirma contra el PostgreSQL de Testcontainers y el trigger
 * diferido del propietario se ejecuta de verdad. Los permisos de partida de cada miembro se fijan con JDBC.
 */
@SpringBootTest
@ActiveProfiles("test")
@RecordApplicationEvents
class BoardMembersHttpIntegrationTest {
    private static final Set<BoardPermission> ALL = EnumSet.allOf(BoardPermission.class);

    @Autowired WebApplicationContext context;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired BoardRepository boards;
    @Autowired BoardCoordinationRepository coordination;
    @Autowired BoardMemberRepository members;
    @Autowired BoardColumnRepository columns;
    @Autowired ApplicationEvents events;

    MockMvc mvc;
    String s;
    UUID boardId, columnId, ownerId, managerId, targetId, outsiderId, inactiveId, adminId;
    String owner, manager, target, outsider, inactive, admin;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        s = UUID.randomUUID().toString().substring(0, 8);
        owner = "bm-owner-" + s; manager = "bm-manager-" + s; target = "bm-target-" + s;
        outsider = "bm-out-" + s; inactive = "bm-inactive-" + s; admin = "bm-admin-" + s;
        tx.executeWithoutResult(st -> {
            AppUser o = users.saveAndFlush(new AppUser(owner, "hash", "Olga Propietaria", UserRole.USER, owner + "@test.local"));
            AppUser m = users.saveAndFlush(new AppUser(manager, "hash", "Marta Gestora", UserRole.USER, manager + "@test.local"));
            AppUser t = users.saveAndFlush(new AppUser(target, "hash", "Tomas Objetivo", UserRole.USER, target + "@test.local"));
            AppUser out = users.saveAndFlush(new AppUser(outsider, "hash", "Oscar Ajeno " + s, UserRole.USER, outsider + "@test.local"));
            AppUser in = new AppUser(inactive, "hash", "Ines Inactiva", UserRole.USER, inactive + "@test.local");
            in.setActive(false);
            in = users.saveAndFlush(in);
            AppUser a = users.saveAndFlush(new AppUser(admin, "hash", "Ana Admin", UserRole.ADMIN, admin + "@test.local"));
            Board b = boards.saveAndFlush(new Board(o.getId(), "Miembros", null));
            coordination.saveAndFlush(new BoardCoordination(b));
            members.saveAndFlush(BoardMember.owner(b, o));
            members.saveAndFlush(new BoardMember(b, m, EnumSet.of(MEMBERS_MANAGE)));
            members.saveAndFlush(new BoardMember(b, t, BoardProfile.BASIC.permissions()));
            boardId = b.getId();
            columnId = columns.saveAndFlush(new BoardColumn(boardId, "Todo", 0)).getId();
            ownerId = o.getId(); managerId = m.getId(); targetId = t.getId();
            outsiderId = out.getId(); inactiveId = in.getId(); adminId = a.getId();
        });
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from board where id = ?", boardId);
        jdbc.update("delete from app_user where username like ?", "bm-%-" + s + "%");
    }

    // ------------------------------------------------------------------ §4.1 listar, §4.2 perfiles

    @Test
    void listarMiembrosPropietarioPrimeroSinCorreoYConInactivos() throws Exception {
        tx.executeWithoutResult(st -> members.saveAndFlush(new BoardMember(boards.findById(boardId).orElseThrow(),
                users.findById(inactiveId).orElseThrow())));

        for (var who : List.of(as(manager), as(target), as(owner), asAdmin())) {
            MvcResult result = mvc.perform(get("/api/boards/{b}/members", boardId).with(who)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(4))
                    .andExpect(jsonPath("$[0].userId").value(ownerId.toString()))
                    .andExpect(jsonPath("$[0].owner").value(true))
                    .andExpect(jsonPath("$[0].profile").value("OWNER"))
                    .andExpect(jsonPath("$[0].permissions.length()").value(12))
                    .andExpect(jsonPath("$[1].displayName").value("Ines Inactiva"))
                    .andExpect(jsonPath("$[1].active").value(false))
                    .andExpect(jsonPath("$[1].profile").value("READER"))
                    .andExpect(jsonPath("$[2].displayName").value("Marta Gestora"))
                    .andExpect(jsonPath("$[2].profile").value("CUSTOM"))
                    .andExpect(jsonPath("$[2].permissions[0]").value("MEMBERS_MANAGE"))
                    .andExpect(jsonPath("$[3].username").value(target))
                    .andExpect(jsonPath("$[3].profile").value("BASIC"))
                    .andExpect(jsonPath("$[3].owner").value(false))
                    .andExpect(jsonPath("$[3].version").value(0))
                    .andExpect(jsonPath("$[3].joinedAt").exists())
                    .andReturn();
            assertThat(result.getResponse().getContentAsString()).as("nunca el correo").doesNotContain("@test.local")
                    .doesNotContain("email");
        }
        mvc.perform(get("/api/boards/{b}/members", boardId).with(as(outsider)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("BOARD_NOT_FOUND"));
    }

    @Test
    void losPerfilesSonLasTresPlantillasFijas() throws Exception {
        mvc.perform(get("/api/board-profiles").with(as(target))).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].code").value("READER"))
                .andExpect(jsonPath("$[0].permissions.length()").value(0))
                .andExpect(jsonPath("$[1].code").value("BASIC"))
                .andExpect(jsonPath("$[1].permissions[0]").value("TASK_EDIT"))
                .andExpect(jsonPath("$[1].permissions[1]").value("TASK_MOVE"))
                .andExpect(jsonPath("$[2].code").value("COLLABORATOR"))
                .andExpect(jsonPath("$[2].permissions.length()").value(6));
    }

    // ------------------------------------------------------------------ §4.3 buscar (PO-2)

    @Test
    void elBuscadorSoloOfreceUsuariosActivosQueNoSonAdminNiMiembros() throws Exception {
        tx.executeWithoutResult(st -> {
            for (int i = 11; i >= 0; i--) {
                String name = String.format("bm-cand-%s-%02d", s, i);
                users.saveAndFlush(new AppUser(name, "hash", String.format("Candidato %02d", i), UserRole.USER,
                        name + "@test.local"));
            }
        });

        // Coinciden con el sufijo 18 usuarios: 3 miembros, el ADMIN, la inactiva, Oscar y 12 candidatos.
        MvcResult all = mvc.perform(get("/api/boards/{b}/member-candidates", boardId).param("q", s).with(as(manager)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(10)).andReturn();
        String body = all.getResponse().getContentAsString();
        List<String> names = JsonPath.read(body, "$[*].displayName");
        assertThat(names).as("como mucho 10, por nombre")
                .containsExactly(java.util.stream.IntStream.range(0, 10).mapToObj(i -> String.format("Candidato %02d", i))
                        .toArray(String[]::new));
        assertThat(body).doesNotContain("@test.local").doesNotContain("email");

        // Por usuario, sin distinguir mayúsculas, y por nombre; nunca miembros, ADMIN ni desactivados.
        mvc.perform(get("/api/boards/{b}/member-candidates", boardId).param("q", "  BM-CAND-" + s + "-11 ").with(as(manager)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].username").value("bm-cand-" + s + "-11"))
                .andExpect(jsonPath("$[0].userId").exists());
        mvc.perform(get("/api/boards/{b}/member-candidates", boardId).param("q", "oscar ajeno " + s).with(as(manager)))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].userId").value(outsiderId.toString()));
        for (String excluded : List.of(owner, target, manager, admin, inactive)) {
            mvc.perform(get("/api/boards/{b}/member-candidates", boardId).param("q", excluded).with(as(manager)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        }
        // Los comodines de LIKE se buscan como texto.
        mvc.perform(get("/api/boards/{b}/member-candidates", boardId).param("q", "%%").with(as(manager)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        for (String tooShort : List.of("a", " a ", "  ")) {
            mvc.perform(get("/api/boards/{b}/member-candidates", boardId).param("q", tooShort).with(as(manager)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        mvc.perform(get("/api/boards/{b}/member-candidates", boardId).with(as(manager)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void buscarExigeAnadirYRetirarMiembros() throws Exception {
        setPermissions(managerId, EnumSet.complementOf(EnumSet.of(MEMBERS_MANAGE)));
        mvc.perform(get("/api/boards/{b}/member-candidates", boardId).param("q", s).with(as(manager)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("INSUFFICIENT_PERMISSIONS"));
        mvc.perform(get("/api/boards/{b}/member-candidates", boardId).param("q", s).with(asAdmin()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("INSUFFICIENT_PERMISSIONS"));
        mvc.perform(get("/api/boards/{b}/member-candidates", boardId).param("q", s).with(as(outsider)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("BOARD_NOT_FOUND"));
    }

    // ------------------------------------------------------------------ §4.4 añadir (criterio 1, PO-5)

    @Test
    void anadirConUnPerfilYElNuevoMiembroVeElTableroEnSuLista() throws Exception {
        events.clear();
        mvc.perform(add(as(manager), outsiderId, BoardProfile.COLLABORATOR.permissions()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(outsiderId.toString()))
                .andExpect(jsonPath("$.username").value(outsider))
                .andExpect(jsonPath("$.profile").value("COLLABORATOR"))
                .andExpect(jsonPath("$.owner").value(false))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.version").value(0));
        assertThat(permissionsOf(outsiderId)).isEqualTo(BoardProfile.COLLABORATOR.permissions());
        assertEvent(BoardEventType.MEMBER_ADDED, outsiderId, 0L);

        mvc.perform(get("/api/boards").with(as(outsider))).andExpect(status().isOk())
                .andExpect(jsonPath("$.active[?(@.id == '" + boardId + "')].accessType").value("COLLABORATOR"))
                .andExpect(jsonPath("$.active[?(@.id == '" + boardId + "')].memberCount").value(4));
        mvc.perform(get("/api/boards/{b}", boardId).with(as(outsider))).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessType").value("COLLABORATOR"));
        // Entra al momento: ya puede escribir según su perfil.
        mvc.perform(post("/api/boards/{b}/tasks", boardId).with(as(outsider)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"columnId\":\"" + columnId + "\",\"swimlaneId\":null,\"code\":\"N-1\",\"title\":\"t\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void anadirRechazaDuplicadosAdminsDesactivadosYDatosMalFormados() throws Exception {
        expectRejected(add(as(manager), targetId, Set.of()), 409, "MEMBER_ALREADY_EXISTS");
        expectRejected(add(as(manager), ownerId, Set.of()), 409, "MEMBER_ALREADY_EXISTS");
        expectRejected(add(as(manager), adminId, Set.of()), 404, "USER_NOT_FOUND");
        expectRejected(add(as(manager), inactiveId, Set.of()), 404, "USER_NOT_FOUND");
        expectRejected(add(as(manager), UUID.randomUUID(), Set.of()), 404, "USER_NOT_FOUND");

        expectRejected(post("/api/boards/{b}/members", boardId).with(as(manager)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":\"" + outsiderId + "\",\"permissions\":[\"TASK_EDIT\",\"FLY\"]}"), 400, "VALIDATION_ERROR");
        expectRejected(post("/api/boards/{b}/members", boardId).with(as(manager)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":\"" + outsiderId + "\"}"), 400, "VALIDATION_ERROR");
        expectRejected(post("/api/boards/{b}/members", boardId).with(as(manager)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"permissions\":[]}"), 400, "VALIDATION_ERROR");
    }

    @Test
    void anadirAMedidaExigeTambienCambiarPermisos() throws Exception {
        Set<BoardPermission> custom = EnumSet.of(TASK_EDIT, BOARD_EDIT);
        // Solo MEMBERS_MANAGE: Lector, Básico o Colaborador sí; «A medida» no (PO-5).
        expectRejected(add(as(manager), outsiderId, custom), 403, "INSUFFICIENT_PERMISSIONS");
        expectRejected(add(as(manager), outsiderId, ALL), 403, "INSUFFICIENT_PERMISSIONS");

        setPermissions(managerId, EnumSet.of(PERMISSIONS_MANAGE));
        expectRejected(add(as(manager), outsiderId, Set.of()), 403, "INSUFFICIENT_PERMISSIONS");

        setPermissions(managerId, EnumSet.of(MEMBERS_MANAGE, PERMISSIONS_MANAGE));
        mvc.perform(add(as(manager), outsiderId, custom)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.profile").value("CUSTOM"));
        assertThat(permissionsOf(outsiderId)).isEqualTo(custom);
    }

    // ------------------------------------------------------------------ §4.5 cambiar permisos (criterio 5, D3)

    @Test
    void sePuedeDarUnPermisoQueNoSeTieneYSeNotaEnLaSiguienteEscritura() throws Exception {
        setPermissions(managerId, EnumSet.of(PERMISSIONS_MANAGE));
        events.clear();
        mvc.perform(updatePermissions(as(manager), targetId, EnumSet.of(BOARD_EDIT, MEMBERS_MANAGE), 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile").value("CUSTOM"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.permissions[0]").value("BOARD_EDIT"))
                .andExpect(jsonPath("$.permissions[1]").value("MEMBERS_MANAGE"));
        assertThat(permissionsOf(targetId)).isEqualTo(EnumSet.of(BOARD_EDIT, MEMBERS_MANAGE));
        assertEvent(BoardEventType.MEMBER_PERMISSIONS_CHANGED, targetId, 1L);

        // Quien cambia no tenía BOARD_EDIT; el afectado lo usa en su siguiente escritura.
        mvc.perform(renameBoard(as(manager), "No")).andExpect(status().isForbidden());
        mvc.perform(renameBoard(as(target), "Renombrado")).andExpect(status().isOk());
        mvc.perform(createTask(as(target), "T-1")).andExpect(status().isForbidden());

        mvc.perform(updatePermissions(as(manager), targetId, BoardProfile.BASIC.permissions(), 1)).andExpect(status().isOk());
        mvc.perform(createTask(as(target), "T-1")).andExpect(status().isCreated());
        mvc.perform(renameBoard(as(target), "Otra vez")).andExpect(status().isForbidden());

        // El mismo conjunto: ni sube la versión ni hay aviso.
        events.clear();
        mvc.perform(updatePermissions(as(manager), targetId, BoardProfile.BASIC.permissions(), 2))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
        assertThat(memberVersion(targetId)).isEqualTo(2);
        assertThat(events.stream(BoardEvent.class).count()).isZero();
    }

    @Test
    void nadieSeCambiaLosSuyosNiTocaAlPropietario() throws Exception {
        setPermissions(managerId, ALL);
        expectRejected(updatePermissions(as(manager), managerId, Set.of(), 0), 409, "SELF_MEMBERSHIP_CHANGE");
        expectRejected(updatePermissions(as(manager), ownerId, Set.of(), 0), 409, "BOARD_OWNER_PROTECTED");
        expectRejected(updatePermissions(as(owner), ownerId, Set.of(), 0), 409, "SELF_MEMBERSHIP_CHANGE");
        expectRejected(updatePermissions(as(manager), outsiderId, Set.of(), 0), 404, "MEMBER_NOT_FOUND");
        expectRejected(updatePermissions(as(manager), UUID.randomUUID(), Set.of(), 0), 404, "MEMBER_NOT_FOUND");
        expectRejected(updatePermissions(as(manager), targetId, Set.of(), 7), 409, "RESOURCE_VERSION_CONFLICT");

        setPermissions(managerId, EnumSet.complementOf(EnumSet.of(PERMISSIONS_MANAGE)));
        expectRejected(updatePermissions(as(manager), targetId, Set.of(), 0), 403, "INSUFFICIENT_PERMISSIONS");

        expectRejected(put("/api/boards/{b}/members/{u}/permissions", boardId, targetId).with(as(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"permissions\":[]}"), 400, "VALIDATION_ERROR");
    }

    // ------------------------------------------------------------------ §4.6 retirar, §4.7 salir (criterios 6 y 7)

    @Test
    void elRetiradoDejaDeVerElTableroYDeEscribirEnEl() throws Exception {
        setPermissions(targetId, ALL);
        // Regla 3: con «Añadir y retirar» se retira a quien tiene más permisos que uno.
        events.clear();
        mvc.perform(remove(as(manager), targetId, memberVersion(targetId))).andExpect(status().isNoContent());
        assertThat(members.existsByIdBoardIdAndIdUserId(boardId, targetId)).isFalse();
        assertEvent(BoardEventType.MEMBER_REMOVED, targetId, null);
        assertThat(events.stream(BoardAccessRevoked.class).toList())
                .containsExactly(new BoardAccessRevoked(boardId, target));

        expectGone(target);
        mvc.perform(get("/api/boards/{b}/members", boardId).with(as(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.userId == '" + targetId + "')]").isEmpty());
    }

    @Test
    void retirarRespetaLasReglasYLaVersion() throws Exception {
        expectRejected(remove(as(manager), ownerId, 0), 409, "BOARD_OWNER_PROTECTED");
        expectRejected(remove(as(manager), managerId, 0), 409, "SELF_MEMBERSHIP_CHANGE");
        expectRejected(remove(as(owner), ownerId, 0), 409, "SELF_MEMBERSHIP_CHANGE");
        expectRejected(remove(as(manager), outsiderId, 0), 404, "MEMBER_NOT_FOUND");

        // PO-6: alguien cambió sus permisos desde que se cargó la lista.
        mvc.perform(updatePermissions(as(owner), targetId, Set.of(), 0)).andExpect(status().isOk());
        expectRejected(remove(as(manager), targetId, 0), 409, "RESOURCE_VERSION_CONFLICT");

        setPermissions(managerId, EnumSet.complementOf(EnumSet.of(MEMBERS_MANAGE)));
        expectRejected(remove(as(manager), targetId, 1), 403, "INSUFFICIENT_PERMISSIONS");
        expectRejected(delete("/api/boards/{b}/members/{u}", boardId, targetId).with(as(owner)).with(csrf()),
                400, "VALIDATION_ERROR");

        mvc.perform(remove(as(owner), targetId, 1)).andExpect(status().isNoContent());
    }

    @Test
    void unMiembroPuedeSalirYElPropietarioNo() throws Exception {
        expectRejected(leave(as(owner)), 409, "BOARD_OWNER_PROTECTED");
        expectRejected(leave(asAdmin()), 403, "INSUFFICIENT_PERMISSIONS");
        expectRejected(leave(as(outsider)), 404, "BOARD_NOT_FOUND");

        events.clear();
        mvc.perform(leave(as(target))).andExpect(status().isNoContent());
        assertEvent(BoardEventType.MEMBER_LEFT, targetId, null);
        assertThat(events.stream(BoardAccessRevoked.class).toList())
                .containsExactly(new BoardAccessRevoked(boardId, target));
        expectGone(target);
        expectRejected(leave(as(target)), 404, "BOARD_NOT_FOUND");
    }

    // ------------------------------------------------------------------ §4.8 pasar la propiedad (criterio 13)

    @Test
    void alPasarLaPropiedadElNuevoTieneTodoYElAntiguoEsUnMiembroMas() throws Exception {
        long boardVersion = boardVersion();
        events.clear();
        MvcResult result = mvc.perform(transfer(as(owner), managerId, boardVersion)).andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerId").value(managerId.toString()))
                .andExpect(jsonPath("$.ownerDisplayName").value("Marta Gestora"))
                .andExpect(jsonPath("$.accessType").value("CUSTOM"))
                .andExpect(jsonPath("$.version").value(boardVersion + 1))
                .andReturn();
        assertThat(JsonPath.<List<String>>read(result.getResponse().getContentAsString(), "$.permissions")).hasSize(12);
        assertThat(jdbc.queryForObject("select owner_id from board where id = ?", UUID.class, boardId)).isEqualTo(managerId);
        assertThat(permissionsOf(managerId)).isEqualTo(ALL);
        assertThat(permissionsOf(ownerId)).isEqualTo(ALL);
        assertEvent(BoardEventType.OWNERSHIP_TRANSFERRED, managerId, memberVersion(managerId));

        mvc.perform(get("/api/boards/{b}", boardId).with(as(manager))).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessType").value("OWNER"))
                .andExpect(jsonPath("$.permissions.length()").value(12));
        mvc.perform(get("/api/boards/{b}/members", boardId).with(as(target))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].userId").value(managerId.toString()))
                .andExpect(jsonPath("$[0].profile").value("OWNER"))
                .andExpect(jsonPath("$[?(@.userId == '" + ownerId + "')].profile").value("CUSTOM"));

        // El antiguo, aun con los 12 permisos, ya no puede pasarla, y el nuevo puede recortarle y retirarle.
        expectRejected(transfer(as(owner), targetId, boardVersion()), 403, "INSUFFICIENT_PERMISSIONS");
        expectRejected(updatePermissions(as(owner), managerId, Set.of(), memberVersion(managerId)), 409, "BOARD_OWNER_PROTECTED");
        mvc.perform(updatePermissions(as(manager), ownerId, Set.of(), memberVersion(ownerId))).andExpect(status().isOk())
                .andExpect(jsonPath("$.profile").value("READER"));
        mvc.perform(renameBoard(as(owner), "Ya no")).andExpect(status().isForbidden());
        mvc.perform(remove(as(manager), ownerId, memberVersion(ownerId))).andExpect(status().isNoContent());
        expectGone(owner);
    }

    @Test
    void soloElPropietarioPasaLaPropiedadYSoloAUnMiembroActivo() throws Exception {
        setPermissions(managerId, ALL);
        long v = boardVersion();
        expectRejected(transfer(as(manager), targetId, v), 403, "INSUFFICIENT_PERMISSIONS");
        expectRejected(transfer(asAdmin(), targetId, v), 403, "INSUFFICIENT_PERMISSIONS");
        expectRejected(transfer(as(outsider), targetId, v), 404, "BOARD_NOT_FOUND");
        expectRejected(transfer(as(owner), ownerId, v), 409, "SELF_MEMBERSHIP_CHANGE");
        expectRejected(transfer(as(owner), outsiderId, v), 404, "MEMBER_NOT_FOUND");
        expectRejected(transfer(as(owner), targetId, v + 1), 409, "RESOURCE_VERSION_CONFLICT");

        jdbc.update("update app_user set active = false where id = ?", targetId);
        expectRejected(transfer(as(owner), targetId, v), 409, "MEMBER_INACTIVE");
        expectRejected(post("/api/boards/{b}/transfer-ownership", boardId).with(as(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":" + v + "}"), 400, "VALIDATION_ERROR");
    }

    // ------------------------------------------------------------------ §4.9 tablero archivado (PO-3), ADMIN, ajenos

    @Test
    void enUnTableroArchivadoSoloSePuedeSalir() throws Exception {
        jdbc.update("update board set archived_at = now() where id = ?", boardId);
        long v = boardVersion();
        expectRejected(add(as(owner), outsiderId, Set.of()), 409, "BOARD_ARCHIVED");
        expectRejected(updatePermissions(as(owner), targetId, Set.of(), 0), 409, "BOARD_ARCHIVED");
        expectRejected(remove(as(owner), targetId, 0), 409, "BOARD_ARCHIVED");
        expectRejected(transfer(as(owner), targetId, v), 409, "BOARD_ARCHIVED");
        mvc.perform(get("/api/boards/{b}/members", boardId).with(as(target))).andExpect(status().isOk());

        mvc.perform(leave(as(target))).andExpect(status().isNoContent());
        mvc.perform(get("/api/boards").with(as(target))).andExpect(status().isOk())
                .andExpect(jsonPath("$.archived[?(@.id == '" + boardId + "')]").isEmpty());
    }

    @Test
    void elAdminDeLaPlataformaNoGestionaMiembros() throws Exception {
        expectRejected(add(asAdmin(), outsiderId, Set.of()), 403, "INSUFFICIENT_PERMISSIONS");
        expectRejected(updatePermissions(asAdmin(), targetId, Set.of(), 0), 403, "INSUFFICIENT_PERMISSIONS");
        expectRejected(remove(asAdmin(), targetId, 0), 403, "INSUFFICIENT_PERMISSIONS");
        expectRejected(leave(asAdmin()), 403, "INSUFFICIENT_PERMISSIONS");
        expectRejected(transfer(asAdmin(), targetId, boardVersion()), 403, "INSUFFICIENT_PERMISSIONS");
        mvc.perform(get("/api/boards/{b}/members", boardId).with(asAdmin())).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void quienNoEsMiembroNoSabeQueElTableroExiste() throws Exception {
        expectRejected(add(as(outsider), outsiderId, Set.of()), 404, "BOARD_NOT_FOUND");
        expectRejected(updatePermissions(as(outsider), targetId, Set.of(), 0), 404, "BOARD_NOT_FOUND");
        expectRejected(remove(as(outsider), targetId, 0), 404, "BOARD_NOT_FOUND");
        UUID missing = UUID.randomUUID();
        mvc.perform(post("/api/boards/{b}/members", missing).with(as(owner)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + outsiderId + "\",\"permissions\":[]}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("BOARD_NOT_FOUND"));
    }

    // ------------------------------------------------------------------ ayudantes

    private void expectGone(String username) throws Exception {
        var who = as(username);
        mvc.perform(get("/api/boards/{b}", boardId).with(who))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("BOARD_NOT_FOUND"));
        mvc.perform(get("/api/boards/{b}/columns", boardId).with(who)).andExpect(status().isNotFound());
        mvc.perform(get("/api/boards/{b}/tasks", boardId).with(who)).andExpect(status().isNotFound());
        mvc.perform(get("/api/boards/{b}/members", boardId).with(who)).andExpect(status().isNotFound());
        mvc.perform(createTask(who, "GONE-1"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("BOARD_NOT_FOUND"));
        mvc.perform(get("/api/boards").with(who)).andExpect(status().isOk())
                .andExpect(jsonPath("$.active[?(@.id == '" + boardId + "')]").isEmpty())
                .andExpect(jsonPath("$.archived[?(@.id == '" + boardId + "')]").isEmpty());
    }

    private void expectRejected(MockHttpServletRequestBuilder request, int status, String code) throws Exception {
        String before = snapshot();
        events.clear();
        MvcResult result = mvc.perform(request).andReturn();
        String body = result.getResponse().getContentAsString();
        assertThat(result.getResponse().getStatus()).as(body).isEqualTo(status);
        assertThat(JsonPath.<String>read(body, "$.code")).isEqualTo(code);
        assertThat(snapshot()).as("un rechazo no cambia nada").isEqualTo(before);
        assertThat(events.stream(BoardEvent.class).count()).as("un rechazo no avisa").isZero();
        assertThat(events.stream(BoardAccessRevoked.class).count()).as("un rechazo no corta nada").isZero();
    }

    private void assertEvent(BoardEventType type, UUID entityId, Long version) {
        List<BoardEvent> sent = events.stream(BoardEvent.class).toList();
        assertThat(sent).hasSize(1);
        assertThat(sent.getFirst().type()).isEqualTo(type);
        assertThat(sent.getFirst().boardId()).isEqualTo(boardId);
        assertThat(sent.getFirst().entityId()).isEqualTo(entityId);
        assertThat(sent.getFirst().version()).isEqualTo(version);
    }

    private String snapshot() {
        return jdbc.queryForObject("select x::text from board x where id = ?", String.class, boardId) + "\n"
                + jdbc.queryForObject("select coalesce(string_agg(x::text, '|' order by x::text), '') from board_member x "
                + "where board_id = ?", String.class, boardId);
    }

    private MockHttpServletRequestBuilder add(SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor who,
                                              UUID userId, Set<BoardPermission> permissions) {
        return post("/api/boards/{b}/members", boardId).with(who).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":\"" + userId + "\",\"permissions\":" + json(permissions) + "}");
    }

    private MockHttpServletRequestBuilder updatePermissions(SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor who,
                                                            UUID userId, Set<BoardPermission> permissions, long version) {
        return put("/api/boards/{b}/members/{u}/permissions", boardId, userId).with(who).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"permissions\":" + json(permissions) + ",\"expectedVersion\":" + version + "}");
    }

    private MockHttpServletRequestBuilder remove(SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor who,
                                                 UUID userId, long version) {
        return delete("/api/boards/{b}/members/{u}", boardId, userId).param("expectedVersion", Long.toString(version))
                .with(who).with(csrf());
    }

    private MockHttpServletRequestBuilder leave(SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor who) {
        return post("/api/boards/{b}/leave", boardId).with(who).with(csrf());
    }

    private MockHttpServletRequestBuilder transfer(SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor who,
                                                   UUID newOwner, long version) {
        return post("/api/boards/{b}/transfer-ownership", boardId).with(who).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"newOwnerId\":\"" + newOwner + "\",\"expectedVersion\":" + version + "}");
    }

    private MockHttpServletRequestBuilder renameBoard(SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor who,
                                                      String name) {
        return put("/api/boards/{b}", boardId).with(who).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"expectedVersion\":" + boardVersion() + "}");
    }

    private MockHttpServletRequestBuilder createTask(SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor who,
                                                     String code) {
        return post("/api/boards/{b}/tasks", boardId).with(who).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"columnId\":\"" + columnId + "\",\"swimlaneId\":null,\"code\":\"" + code + "\",\"title\":\"t\"}");
    }

    private void setPermissions(UUID userId, Set<BoardPermission> granted) {
        String sets = Arrays.stream(BoardPermission.values()).map(p -> column(p) + " = " + granted.contains(p))
                .collect(Collectors.joining(", "));
        assertThat(jdbc.update("update board_member set " + sets + " where board_id = ? and user_id = ?", boardId, userId))
                .isEqualTo(1);
    }

    private EnumSet<BoardPermission> permissionsOf(UUID userId) {
        Map<String, Object> row = jdbc.queryForMap("select * from board_member where board_id = ? and user_id = ?",
                boardId, userId);
        EnumSet<BoardPermission> granted = EnumSet.noneOf(BoardPermission.class);
        for (BoardPermission p : BoardPermission.values()) if (Boolean.TRUE.equals(row.get(column(p)))) granted.add(p);
        return granted;
    }

    private long memberVersion(UUID userId) {
        return jdbc.queryForObject("select version from board_member where board_id = ? and user_id = ?", Long.class,
                boardId, userId);
    }

    private long boardVersion() {
        return jdbc.queryForObject("select version from board where id = ?", Long.class, boardId);
    }

    private static String json(Set<BoardPermission> permissions) {
        return permissions.stream().sorted().map(p -> "\"" + p + "\"").collect(Collectors.joining(",", "[", "]"));
    }

    private static String column(BoardPermission p) { return "perm_" + p.name().toLowerCase(Locale.ROOT); }

    private static SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor as(String name) {
        return SecurityMockMvcRequestPostProcessors.user(name).roles("USER");
    }

    private SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor asAdmin() {
        return SecurityMockMvcRequestPostProcessors.user(admin).roles("ADMIN");
    }
}

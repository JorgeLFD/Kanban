package com.kanban.boards;

import com.kanban.boards.entity.Board;
import com.kanban.boards.entity.BoardCoordination;
import com.kanban.boards.entity.BoardMember;
import com.kanban.boards.repository.BoardCoordinationRepository;
import com.kanban.boards.repository.BoardMemberRepository;
import com.kanban.boards.repository.BoardRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class BoardControllerIntegrationTest {
    @Autowired WebApplicationContext wac;
    @Autowired UserRepository userRepository;
    @Autowired BoardRepository boardRepository;
    @Autowired BoardCoordinationRepository coordinationRepository;
    @Autowired BoardMemberRepository memberRepository;

    private MockMvc mockMvc;
    private AppUser owner;
    private AppUser other;
    private AppUser admin;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(wac).apply(springSecurity()).build();
        String suffix = Long.toString(System.nanoTime());
        owner = user("board-owner-" + suffix, UserRole.USER);
        other = user("board-other-" + suffix, UserRole.USER);
        admin = user("board-admin-" + suffix, UserRole.ADMIN);
    }

    /** Regresion: sin busqueda, el parametro null llegaba como bytea y PostgreSQL rechazaba lower(bytea) con un 500. */
    @Test
    void listadoSinBusquedaYConBusquedaFuncionaParaUserYAdmin() throws Exception {
        Board board = boardRepository.saveAndFlush(new Board(owner.getId(), "Plan Trimestral", null));
        coordinationRepository.saveAndFlush(new BoardCoordination(board));
        memberRepository.saveAndFlush(BoardMember.owner(board, owner));
        var asOwner = SecurityMockMvcRequestPostProcessors.user(owner.getUsername()).roles("USER");
        var asAdmin = SecurityMockMvcRequestPostProcessors.user(admin.getUsername()).roles("ADMIN");

        mockMvc.perform(get("/api/boards").with(asOwner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.active[?(@.id == '" + board.getId() + "')]").exists());
        mockMvc.perform(get("/api/boards").param("search", " trimes ").with(asOwner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.active.length()").value(1));
        mockMvc.perform(get("/api/boards").param("search", "otro").with(asOwner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.active.length()").value(0));
        mockMvc.perform(get("/api/boards").with(asAdmin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.active[?(@.id == '" + board.getId() + "')]").exists());
    }

    @Test
    void userCreaTableroYRegistraCoordinacionYMiembro() throws Exception {
        mockMvc.perform(post("/api/boards")
                        .with(SecurityMockMvcRequestPostProcessors.user(owner.getUsername()).roles("USER"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  Sprint 1  \",\"description\":\"Descripcion\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Sprint 1"))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.archivedAt").doesNotExist());

        Board board = boardRepository.findAll().stream()
                .filter(b -> b.getOwnerId().equals(owner.getId())).findFirst().orElseThrow();
        assertThat(coordinationRepository.findById(board.getId())).isPresent();
        assertThat(memberRepository.existsByIdBoardIdAndIdUserId(board.getId(), owner.getId())).isTrue();
    }

    @Test
    void adminNoPuedeCrearNiModificarPeroPuedeConsultar() throws Exception {
        Board board = createBoard("Admin read-only");

        mockMvc.perform(post("/api/boards").with(SecurityMockMvcRequestPostProcessors.user(admin.getUsername()).roles("ADMIN"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"No\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/boards/" + board.getId()).with(SecurityMockMvcRequestPostProcessors.user(admin.getUsername()).roles("ADMIN"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"No\",\"expectedVersion\":0}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/boards/" + board.getId()).with(SecurityMockMvcRequestPostProcessors.user(admin.getUsername()).roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.readOnly").value(true));
    }

    @Test
    void usuarioNoMiembroNoVeElTablero() throws Exception {
        Board board = createBoard("Private");
        mockMvc.perform(get("/api/boards/" + board.getId())
                        .with(SecurityMockMvcRequestPostProcessors.user(other.getUsername()).roles("USER")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("BOARD_NOT_FOUND"));
    }

    @Test
    void propietarioPuedeModificarArchivarYRestaurarConVersion() throws Exception {
        Board board = createBoard("Lifecycle");
        mockMvc.perform(put("/api/boards/" + board.getId()).with(SecurityMockMvcRequestPostProcessors.user(owner.getUsername()).roles("USER"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Renamed\",\"description\":\"Updated\",\"expectedVersion\":0}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Renamed"))
                .andExpect(jsonPath("$.version").value(1));
        mockMvc.perform(post("/api/boards/" + board.getId() + "/archive?expectedVersion=1")
                        .with(SecurityMockMvcRequestPostProcessors.user(owner.getUsername()).roles("USER")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.archivedAt").isNotEmpty())
                .andExpect(jsonPath("$.version").value(2));
        mockMvc.perform(put("/api/boards/" + board.getId()).with(SecurityMockMvcRequestPostProcessors.user(owner.getUsername()).roles("USER"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Rejected\",\"expectedVersion\":2}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOARD_ARCHIVED"));
        mockMvc.perform(post("/api/boards/" + board.getId() + "/restore?expectedVersion=2")
                        .with(SecurityMockMvcRequestPostProcessors.user(owner.getUsername()).roles("USER")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.archivedAt").doesNotExist())
                .andExpect(jsonPath("$.version").value(3));
    }

    @Test
    void versionObsoletaDevuelveConflictoEstable() throws Exception {
        Board board = createBoard("Versioned");
        mockMvc.perform(put("/api/boards/" + board.getId()).with(SecurityMockMvcRequestPostProcessors.user(owner.getUsername()).roles("USER"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Current\",\"expectedVersion\":0}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/boards/" + board.getId()).with(SecurityMockMvcRequestPostProcessors.user(owner.getUsername()).roles("USER"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Stale\",\"expectedVersion\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_VERSION_CONFLICT"));
    }

    private Board createBoard(String name) {
        Board board = boardRepository.saveAndFlush(new Board(owner.getId(), name, null));
        coordinationRepository.saveAndFlush(new BoardCoordination(board));
        memberRepository.saveAndFlush(BoardMember.owner(board, owner));
        return board;
    }

    private AppUser user(String username, UserRole role) {
        return userRepository.saveAndFlush(new AppUser(username, "hash", username, role, username + "@test.local"));
    }
}
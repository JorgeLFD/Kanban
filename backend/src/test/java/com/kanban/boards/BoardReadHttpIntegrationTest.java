package com.kanban.boards;

import com.kanban.boards.entity.Board;
import com.kanban.boards.entity.BoardColumn;
import com.kanban.boards.entity.BoardCoordination;
import com.kanban.boards.entity.BoardMember;
import com.kanban.boards.entity.Swimlane;
import com.kanban.boards.entity.Task;
import com.kanban.boards.repository.BoardColumnRepository;
import com.kanban.boards.repository.BoardCoordinationRepository;
import com.kanban.boards.repository.BoardMemberRepository;
import com.kanban.boards.repository.BoardRepository;
import com.kanban.boards.repository.SwimlaneRepository;
import com.kanban.boards.repository.TaskRepository;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class BoardReadHttpIntegrationTest {

    @Autowired private WebApplicationContext webApplicationContext;
    private MockMvc mockMvc;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private UserRepository userRepository;
    @Autowired private BoardRepository boardRepository;
    @Autowired private BoardCoordinationRepository coordinationRepository;
    @Autowired private BoardMemberRepository memberRepository;
    @Autowired private BoardColumnRepository columnRepository;
    @Autowired private SwimlaneRepository swimlaneRepository;
    @Autowired private TaskRepository taskRepository;

    private UUID ownerId;
    private UUID adminId;
    private UUID nonMemberId;
    private UUID boardId;
    private String ownerUsername;
    private String adminUsername;
    private String nonMemberUsername;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();
        String suffix = UUID.randomUUID().toString();
        ownerUsername = "read-owner-" + suffix;
        adminUsername = "read-admin-" + suffix;
        nonMemberUsername = "read-user-" + suffix;

        transactionTemplate.executeWithoutResult(status -> {
            AppUser owner = userRepository.saveAndFlush(user(ownerUsername, UserRole.USER));
            AppUser admin = userRepository.saveAndFlush(user(adminUsername, UserRole.ADMIN));
            AppUser nonMember = userRepository.saveAndFlush(user(nonMemberUsername, UserRole.USER));

            Board board = boardRepository.saveAndFlush(new Board(owner.getId(), "Read diagnostics", null));
            coordinationRepository.saveAndFlush(new BoardCoordination(board));
            memberRepository.saveAndFlush(BoardMember.owner(board, owner));

            BoardColumn column = columnRepository.saveAndFlush(new BoardColumn(board.getId(), "Todo", 0));
            Swimlane swimlane = swimlaneRepository.saveAndFlush(new Swimlane(board.getId(), "Backend", 0));
            taskRepository.saveAndFlush(new Task(board.getId(), column.getId(), swimlane.getId(),
                    "READ-1", "Read diagnostic task", 0));

            ownerId = owner.getId();
            adminId = admin.getId();
            nonMemberId = nonMember.getId();
            boardId = board.getId();
        });
    }

    @AfterEach
    void tearDown() {
        transactionTemplate.executeWithoutResult(status -> {
            taskRepository.findAll().stream()
                    .filter(task -> boardId.equals(task.getBoardId()))
                    .forEach(taskRepository::delete);
            taskRepository.flush();

            columnRepository.findAll().stream()
                    .filter(column -> boardId.equals(column.getBoardId()))
                    .forEach(columnRepository::delete);
            swimlaneRepository.findAll().stream()
                    .filter(swimlane -> boardId.equals(swimlane.getBoardId()))
                    .forEach(swimlaneRepository::delete);
            columnRepository.flush();
            swimlaneRepository.flush();

            memberRepository.findAll().stream()
                    .filter(member -> boardId.equals(member.getId().getBoardId()))
                    .forEach(memberRepository::delete);
            coordinationRepository.findById(boardId).ifPresent(coordinationRepository::delete);
            memberRepository.flush();
            coordinationRepository.flush();

            boardRepository.findById(boardId).ifPresent(boardRepository::delete);
            boardRepository.flush();

            userRepository.findAll().stream()
                    .filter(user -> ownerId.equals(user.getId())
                            || adminId.equals(user.getId())
                            || nonMemberId.equals(user.getId()))
                    .forEach(userRepository::delete);
            userRepository.flush();
        });
    }

    @Test
    void propietarioPuedeLeerTodasLasColecciones() throws Exception {
        assertReadEndpoints(ownerUsername, false);
    }

    @Test
    void adminNoMiembroPuedeLeerTodasLasColeccionesEnModoSoloLectura() throws Exception {
        assertReadEndpoints(adminUsername, true);
    }

    @Test
    void usuarioNoMiembroNoPuedeLeerNingunaColeccion() throws Exception {
        for (String path : readPaths()) {
            mockMvc.perform(get(path).with(asUser(nonMemberUsername, "USER")))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("BOARD_NOT_FOUND"));
        }
    }

    private void assertReadEndpoints(String username, boolean readOnly) throws Exception {
        for (String path : readPaths()) {
            var result = mockMvc.perform(get(path).with(asUser(username, readOnly ? "ADMIN" : "USER")))
                    .andExpect(status().isOk());
            if (readOnly && path.endsWith("/columns")) {
                result.andExpect(jsonPath("$[0].readOnly").value(true));
            } else if (readOnly && path.endsWith("/swimlanes")) {
                result.andExpect(jsonPath("$[0].readOnly").value(true));
            }
        }
    }

    private String[] readPaths() {
        String base = "/api/boards/" + boardId;
        return new String[]{base + "/columns", base + "/swimlanes", base + "/tasks", base + "/tasks/archived"};
    }

    private SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor asUser(String username, String role) {
        return SecurityMockMvcRequestPostProcessors.user(username).roles(role);
    }

    private AppUser user(String username, UserRole role) {
        return new AppUser(username, "hash", username, role, username + "@test.local");
    }
}
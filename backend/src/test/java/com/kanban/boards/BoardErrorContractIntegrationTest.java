package com.kanban.boards;

import com.kanban.boards.entity.*;
import com.kanban.boards.repository.*;
import com.kanban.users.entity.*;
import com.kanban.users.repository.UserRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import java.time.Instant;
import java.util.UUID;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @ActiveProfiles("test")
class BoardErrorContractIntegrationTest {
    @Autowired WebApplicationContext context; @Autowired TransactionTemplate tx; @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired UserRepository users; @Autowired BoardRepository boards; @Autowired BoardCoordinationRepository coordination;
    @Autowired BoardMemberRepository members; @Autowired BoardColumnRepository columns; @Autowired TaskRepository tasks;
    MockMvc mvc; UUID boardId, columnId, taskId; String owner, admin, outsider;

    @BeforeEach void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String s = UUID.randomUUID().toString(); owner="err-owner-"+s; admin="err-admin-"+s; outsider="err-out-"+s;
        tx.executeWithoutResult(st -> { AppUser o=users.saveAndFlush(new AppUser(owner,"hash",owner,UserRole.USER,owner+"@test.local"));
            AppUser a=users.saveAndFlush(new AppUser(admin,"hash",admin,UserRole.ADMIN,admin+"@test.local"));
            users.saveAndFlush(new AppUser(outsider,"hash",outsider,UserRole.USER,outsider+"@test.local"));
            Board b=boards.saveAndFlush(new Board(o.getId(),"errors",null)); boardId=b.getId(); coordination.saveAndFlush(new BoardCoordination(b)); members.saveAndFlush(BoardMember.owner(b, o));
            BoardColumn c=columns.saveAndFlush(new BoardColumn(boardId,"Todo",0)); columnId=c.getId(); Task t=tasks.saveAndFlush(new Task(boardId,columnId,null,"ERR-1","task",0)); taskId=t.getId(); });
    }
    @AfterEach void tearDown() { tx.executeWithoutResult(st -> { tasks.findAll().stream().filter(t->boardId.equals(t.getBoardId())).forEach(tasks::delete); tasks.flush(); columns.findAll().stream().filter(c->boardId.equals(c.getBoardId())).forEach(columns::delete); columns.flush(); members.findAll().stream().filter(m->boardId.equals(m.getId().getBoardId())).forEach(members::delete); coordination.findById(boardId).ifPresent(coordination::delete); members.flush(); coordination.flush(); boards.findById(boardId).ifPresent(boards::delete); boards.flush(); users.findAll().stream().filter(u->u.getUsername().equals(owner)||u.getUsername().equals(admin)||u.getUsername().equals(outsider)).forEach(users::delete); users.flush(); }); }
    private SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor user(String n,String role){return SecurityMockMvcRequestPostProcessors.user(n).roles(role);}

    @Test void uc1_11_taskNotFound() throws Exception {
        mvc.perform(get("/api/boards/{b}/tasks/{t}",boardId,UUID.randomUUID()).with(user(owner,"USER"))).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        UUID otherBoard = tx.execute(st -> { AppUser o = users.findByUsername(owner).orElseThrow(); Board b2 = boards.saveAndFlush(new Board(o.getId(),"other",null)); coordination.saveAndFlush(new BoardCoordination(b2)); members.saveAndFlush(BoardMember.owner(b2, o)); return b2.getId(); });
        try {
        mvc.perform(get("/api/boards/{b}/tasks/{t}",otherBoard,taskId).with(user(owner,"USER"))).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        } finally { jdbc.update("delete from board where id = ?", otherBoard); }
        tx.executeWithoutResult(st->{tasks.findById(taskId).ifPresent(t->{t.setArchivedAt(Instant.now());t.setArchiveOrigin(ArchiveOrigin.INDIVIDUAL);});});
        mvc.perform(get("/api/boards/{b}/tasks/{t}",boardId,taskId).with(user(owner,"USER"))).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
    }
    @Test void uc1_12_escriturasNoPermitidas() throws Exception {
        mvc.perform(post("/api/boards/{b}/columns/{c}/archive",boardId,columnId).param("expectedVersion","0").with(user(admin,"ADMIN")).with(csrf())).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("INSUFFICIENT_PERMISSIONS"));
        mvc.perform(post("/api/boards/{b}/columns/{c}/archive",boardId,columnId).param("expectedVersion","0").with(user(outsider,"USER")).with(csrf())).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("BOARD_NOT_FOUND"));
        tx.executeWithoutResult(st -> boards.findById(boardId).orElseThrow().setArchivedAt(Instant.now()));
        long columnVersion = tx.execute(st -> columns.findById(columnId).orElseThrow().getVersion());
        mvc.perform(post("/api/boards/{b}/columns/{c}/archive",boardId,columnId).param("expectedVersion",Long.toString(columnVersion)).with(user(owner,"USER")).with(csrf())).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOARD_ARCHIVED"));
        mvc.perform(put("/api/boards/{b}/columns/{c}",boardId,columnId).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Renamed\",\"expectedVersion\":"+columnVersion+"}").with(user(owner,"USER")).with(csrf())).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOARD_ARCHIVED"));
        tx.executeWithoutResult(st -> { BoardColumn c = columns.findById(columnId).orElseThrow(); org.assertj.core.api.Assertions.assertThat(c.getArchivedAt()).isNull(); org.assertj.core.api.Assertions.assertThat(c.getName()).isEqualTo("Todo"); org.assertj.core.api.Assertions.assertThat(c.getVersion()).isEqualTo(columnVersion); });
    }
    @Test void uc1_13_entradasMalformed() throws Exception {
        mvc.perform(delete("/api/boards/{b}/columns/{c}",boardId,columnId).with(user(owner,"USER")).with(csrf())).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(delete("/api/boards/{b}/columns/{c}",boardId,columnId).param("expectedTaskCount","abc").with(user(owner,"USER")).with(csrf())).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(post("/api/boards/{b}/columns/{c}/archive",boardId,columnId).with(user(owner,"USER")).with(csrf())).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
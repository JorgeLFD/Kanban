package com.kanban.boards;

import com.kanban.boards.dto.CreateBoardRequest;
import com.kanban.boards.repository.*;
import com.kanban.boards.service.BoardService;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.User;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BoardServiceUnitTest {
    @Mock BoardRepository boardRepository;
    @Mock BoardCoordinationRepository coordinationRepository;
    @Mock BoardMemberRepository memberRepository;
    @Mock UserRepository userRepository;
    @Mock EntityManager entityManager;
    @InjectMocks BoardService service;

    @Test
    void adminNoPuedeCrearTableros() {
        AppUser admin = new AppUser("admin-test", "hash", "Admin", UserRole.ADMIN, "admin-test@test.local");
        when(userRepository.findByUsername("admin-test")).thenReturn(java.util.Optional.of(admin));

        assertThatThrownBy(() -> service.create(
                new CreateBoardRequest("Board", null), User.withUsername("admin-test").password("x").roles("ADMIN").build()))
                .isInstanceOf(KanbanException.class)
                .extracting(e -> ((KanbanException) e).getCode()).isEqualTo(ErrorCode.INSUFFICIENT_PERMISSIONS);
        verifyNoInteractions(boardRepository, coordinationRepository, memberRepository);
    }

    @Test
    void creacionRechazaNombreEnBlancoAntesDePersistir() {
        AppUser user = new AppUser("user-test", "hash", "User", UserRole.USER, "user-test@test.local");
        when(userRepository.findByUsername("user-test")).thenReturn(java.util.Optional.of(user));

        assertThatThrownBy(() -> service.create(
                new CreateBoardRequest("  ", null), User.withUsername("user-test").password("x").roles("USER").build()))
                .isInstanceOf(KanbanException.class)
                .extracting(e -> ((KanbanException) e).getCode()).isEqualTo(ErrorCode.BOARD_NAME_REQUIRED);
        verifyNoInteractions(boardRepository, coordinationRepository, memberRepository);
    }
}
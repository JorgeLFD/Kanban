package com.kanban.boards.service;

import com.kanban.boards.entity.Board;
import com.kanban.boards.realtime.BoardEvent;
import com.kanban.boards.realtime.BoardEventPublisher;
import com.kanban.boards.realtime.BoardEventType;
import com.kanban.boards.repository.BoardCoordinationRepository;
import com.kanban.boards.repository.BoardMemberRepository;
import com.kanban.boards.repository.BoardRepository;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import jakarta.persistence.EntityManager;

import java.util.UUID;
import java.util.function.Supplier;

@Service
public class BoardChildAccessService {
    private final BoardRepository boardRepository;
    private final BoardCoordinationRepository coordinationRepository;
    private final BoardMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final EntityManager entityManager;
    private final BoardEventPublisher events;

    public BoardChildAccessService(BoardRepository boardRepository, BoardCoordinationRepository coordinationRepository,
                                   BoardMemberRepository memberRepository, UserRepository userRepository, EntityManager entityManager,
                                   BoardEventPublisher events) {
        this.boardRepository = boardRepository;
        this.coordinationRepository = coordinationRepository;
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
        this.entityManager = entityManager;
        this.events = events;
    }

    public Board authorizeRead(UUID boardId, UserDetails principal) {
        AppUser user = user(principal);
        Board board = boardRepository.findById(boardId).orElseThrow(this::notFound);
        if (user.getRole() != UserRole.ADMIN && !memberRepository.existsByIdBoardIdAndIdUserId(boardId, user.getId())) {
            throw notFound();
        }
        return board;
    }

    public Board lockForWrite(UUID boardId, UserDetails principal) {
        coordinationRepository.findByBoardIdForUpdate(boardId).orElseThrow(this::notFound);
        AppUser user = user(principal);
        Board board = boardRepository.findById(boardId).orElseThrow(this::notFound);
        if (user.getRole() != UserRole.ADMIN && !memberRepository.existsByIdBoardIdAndIdUserId(boardId, user.getId())) {
            throw notFound();
        }
        if (user.getRole() != UserRole.USER || !board.getOwnerId().equals(user.getId())) {
            throw KanbanException.forbidden(ErrorCode.INSUFFICIENT_PERMISSIONS);
        }
        if (board.getArchivedAt() != null) throw KanbanException.conflict(ErrorCode.BOARD_ARCHIVED);
        return board;
    }

    public void finishWrite(Board board) {
        entityManager.flush();
        board.setUpdatedAt(boardRepository.touchUpdatedAt(board.getId()));
    }

    /**
     * Como {@link #finishWrite(Board)} y además registra el aviso de tiempo real, que se envía tras el commit.
     * La versión se lee después del flush, cuando ya es la definitiva.
     *
     * @param version versión de la entidad tras el cambio; null si se eliminó
     */
    public void finishWrite(Board board, BoardEventType type, UUID entityId, Supplier<Long> version,
                            UserDetails principal) {
        finishWrite(board);
        events.publish(BoardEvent.of(type, board.getId(), entityId, version == null ? null : version.get(),
                principal.getUsername()));
    }

    public boolean isReadOnly(UserDetails principal) {
        return principal != null && principal.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
    }

    private AppUser user(UserDetails principal) {
        if (principal == null) throw KanbanException.unauthorized(ErrorCode.AUTHENTICATION_REQUIRED);
        return userRepository.findByUsername(principal.getUsername()).orElseThrow(
                () -> KanbanException.unauthorized(ErrorCode.AUTHENTICATION_REQUIRED));
    }
    private KanbanException notFound() { return KanbanException.notFound(ErrorCode.BOARD_NOT_FOUND); }
}
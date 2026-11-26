package com.kanban.boards.service;

import com.kanban.boards.dto.*;
import com.kanban.boards.entity.*;
import com.kanban.boards.realtime.BoardEvent;
import com.kanban.boards.realtime.BoardEventPublisher;
import com.kanban.boards.realtime.BoardEventType;
import com.kanban.boards.repository.*;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class BoardService {
    private final BoardRepository boardRepository;
    private final BoardCoordinationRepository coordinationRepository;
    private final BoardMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final EntityManager entityManager;
    private final BoardEventPublisher events;

    public BoardService(BoardRepository boardRepository,
                        BoardCoordinationRepository coordinationRepository,
                        BoardMemberRepository memberRepository,
                        UserRepository userRepository,
                        EntityManager entityManager,
                        BoardEventPublisher events) {
        this.boardRepository = boardRepository;
        this.coordinationRepository = coordinationRepository;
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
        this.entityManager = entityManager;
        this.events = events;
    }

    @Transactional
    public BoardResponse create(CreateBoardRequest request, UserDetails principal) {
        AppUser user = requireAuthenticatedUser(principal);
        if (user.getRole() != UserRole.USER) {
            throw KanbanException.forbidden(ErrorCode.INSUFFICIENT_PERMISSIONS);
        }
        String name = normalizedName(request.name());
        Board board = boardRepository.save(new Board(user.getId(), name, normalizeDescription(request.description())));
        boardRepository.flush();
        coordinationRepository.save(new BoardCoordination(board));
        memberRepository.save(new BoardMember(board, user));
        memberRepository.flush();
        return toResponse(board, false);
    }

    public BoardListResponse list(String search, UserDetails principal) {
        AppUser user = requireAuthenticatedUser(principal);
        // Cadena vacia y no null: PostgreSQL no puede inferir el tipo de un parametro null (lower(bytea)).
        String normalizedSearch = search == null ? "" : search.trim();
        List<Board> active = user.getRole() == UserRole.ADMIN
                ? boardRepository.findAllActive(normalizedSearch)
                : boardRepository.findActiveVisible(user.getId(), normalizedSearch);
        List<Board> archived = user.getRole() == UserRole.ADMIN
                ? boardRepository.findAllArchived(normalizedSearch)
                : boardRepository.findArchivedVisible(user.getId(), normalizedSearch);
        return new BoardListResponse(active.stream().map(b -> toResponse(b, user.getRole() == UserRole.ADMIN)).toList(),
                archived.stream().map(b -> toResponse(b, user.getRole() == UserRole.ADMIN)).toList());
    }

    public BoardResponse get(UUID id, UserDetails principal) {
        AppUser user = requireAuthenticatedUser(principal);
        Board board = requireVisible(id, user);
        return toResponse(board, user.getRole() == UserRole.ADMIN);
    }

    @Transactional
    public BoardResponse update(UUID id, UpdateBoardRequest request, UserDetails principal) {
        AppUser user = requireAuthenticatedUser(principal);
        Board board = lockForModification(id, user);
        checkVersion(board, request.expectedVersion());
        if (board.getArchivedAt() != null) throw KanbanException.conflict(ErrorCode.BOARD_ARCHIVED);
        board.setName(normalizedName(request.name()));
        board.setDescription(normalizeDescription(request.description()));
        return finishModification(board, BoardEventType.BOARD_UPDATED, user);
    }

    @Transactional
    public BoardResponse archive(UUID id, long expectedVersion, UserDetails principal) {
        AppUser user = requireAuthenticatedUser(principal);
        Board board = lockForModification(id, user);
        checkVersion(board, expectedVersion);
        if (board.getArchivedAt() != null) throw KanbanException.conflict(ErrorCode.BOARD_ALREADY_ARCHIVED);
        board.setArchivedAt(Instant.now());
        return finishModification(board, BoardEventType.BOARD_ARCHIVED, user);
    }

    @Transactional
    public BoardResponse restore(UUID id, long expectedVersion, UserDetails principal) {
        AppUser user = requireAuthenticatedUser(principal);
        Board board = lockForModification(id, user);
        checkVersion(board, expectedVersion);
        if (board.getArchivedAt() == null) throw KanbanException.conflict(ErrorCode.BOARD_ALREADY_ACTIVE);
        board.setArchivedAt(null);
        return finishModification(board, BoardEventType.BOARD_RESTORED, user);
    }

    private Board lockForModification(UUID id, AppUser user) {
        if (user.getRole() != UserRole.USER) throw KanbanException.forbidden(ErrorCode.INSUFFICIENT_PERMISSIONS);
        coordinationRepository.findByBoardIdForUpdate(id).orElseThrow(this::notFound);
        Board board = boardRepository.findById(id).orElseThrow(this::notFound);
        if (!board.getOwnerId().equals(user.getId())) throw notFound();
        return board;
    }

    private Board requireVisible(UUID id, AppUser user) {
        Board board = boardRepository.findById(id).orElseThrow(this::notFound);
        if (user.getRole() != UserRole.ADMIN && !memberRepository.existsByIdBoardIdAndIdUserId(id, user.getId())) {
            throw notFound();
        }
        return board;
    }

    private BoardResponse finishModification(Board board, BoardEventType type, AppUser user) {
        entityManager.flush();
        Instant updatedAt = boardRepository.touchUpdatedAt(board.getId());
        board.setUpdatedAt(updatedAt);
        events.publish(BoardEvent.of(type, board.getId(), board.getId(), board.getVersion(), user.getUsername()));
        return toResponse(board, false);
    }

    private BoardResponse toResponse(Board board, boolean readOnly) {
        return BoardResponse.from(board, memberRepository.countByBoardId(board.getId()), readOnly);
    }

    private AppUser requireAuthenticatedUser(UserDetails principal) {
        if (principal == null) throw KanbanException.unauthorized(ErrorCode.AUTHENTICATION_REQUIRED);
        return userRepository.findByUsername(principal.getUsername()).orElseThrow(
                () -> KanbanException.unauthorized(ErrorCode.AUTHENTICATION_REQUIRED));
    }

    private KanbanException notFound() { return KanbanException.notFound(ErrorCode.BOARD_NOT_FOUND); }

    private static void checkVersion(Board board, long expected) {
        if (expected < 0 || board.getVersion() != expected) {
            throw KanbanException.conflict(ErrorCode.RESOURCE_VERSION_CONFLICT);
        }
    }

    private static String normalizedName(String name) {
        if (name == null || name.trim().isEmpty()) throw KanbanException.badRequest(ErrorCode.BOARD_NAME_REQUIRED);
        return name.trim();
    }

    private static String normalizeDescription(String description) {
        return description == null || description.isBlank() ? null : description.trim();
    }
}
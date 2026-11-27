package com.kanban.boards.service;

import com.kanban.boards.dto.*;
import com.kanban.boards.entity.*;
import com.kanban.boards.realtime.BoardEventType;
import com.kanban.boards.repository.*;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class BoardService {
    private static final String ACCESS_OWNER = "OWNER";
    private static final String ACCESS_ADMIN = "ADMIN";

    private final BoardRepository boardRepository;
    private final BoardCoordinationRepository coordinationRepository;
    private final BoardMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final BoardChildAccessService access;

    public BoardService(BoardRepository boardRepository,
                        BoardCoordinationRepository coordinationRepository,
                        BoardMemberRepository memberRepository,
                        UserRepository userRepository,
                        BoardChildAccessService access) {
        this.boardRepository = boardRepository;
        this.coordinationRepository = coordinationRepository;
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
        this.access = access;
    }

    /** Crear tablero: cualquier USER, sin permiso de tablero (diseño 2b §3.2, fila 21). */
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
        BoardMember owner = memberRepository.save(BoardMember.owner(board, user));
        memberRepository.flush();
        return BoardResponse.from(board, 1, ACCESS_OWNER, owner.permissions(), false);
    }

    public BoardListResponse list(String search, UserDetails principal) {
        AppUser user = requireAuthenticatedUser(principal);
        boolean admin = user.getRole() == UserRole.ADMIN;
        // Cadena vacia y no null: PostgreSQL no puede inferir el tipo de un parametro null (lower(bytea)).
        String normalizedSearch = search == null ? "" : search.trim();
        List<Board> active = admin
                ? boardRepository.findAllActive(normalizedSearch)
                : boardRepository.findActiveVisible(user.getId(), normalizedSearch);
        List<Board> archived = admin
                ? boardRepository.findAllArchived(normalizedSearch)
                : boardRepository.findArchivedVisible(user.getId(), normalizedSearch);

        // Diseño 2b §6.1: los permisos propios y los recuentos de todos los tableros listados, una consulta cada uno.
        List<UUID> ids = new ArrayList<>();
        active.forEach(b -> ids.add(b.getId()));
        archived.forEach(b -> ids.add(b.getId()));
        Map<UUID, BoardMember> mine = new HashMap<>();
        Map<UUID, Long> counts = new HashMap<>();
        if (!ids.isEmpty()) {
            if (!admin) {
                memberRepository.findByUserIdAndBoardIds(user.getId(), ids)
                        .forEach(m -> mine.put(m.getId().getBoardId(), m));
            }
            memberRepository.countByBoardIds(ids).forEach(c -> counts.put(c.getBoardId(), c.getMemberCount()));
        }
        return new BoardListResponse(
                active.stream().map(b -> toResponse(b, user, mine.get(b.getId()), counts.getOrDefault(b.getId(), 0L))).toList(),
                archived.stream().map(b -> toResponse(b, user, mine.get(b.getId()), counts.getOrDefault(b.getId(), 0L))).toList());
    }

    public BoardResponse get(UUID id, UserDetails principal) {
        AppUser user = requireAuthenticatedUser(principal);
        Board board = requireVisible(id, user);
        return toResponse(board, user);
    }

    @Transactional
    public BoardResponse update(UUID id, UpdateBoardRequest request, UserDetails principal) {
        Board board = access.lockForWrite(id, principal, BoardPermission.BOARD_EDIT);
        checkVersion(board, request.expectedVersion());
        board.setName(normalizedName(request.name()));
        board.setDescription(normalizeDescription(request.description()));
        return finishModification(board, BoardEventType.BOARD_UPDATED, principal);
    }

    /** Un tablero ya archivado da {@code BOARD_ARCHIVED} en la puerta de escritura (diseño 2b §3.1). */
    @Transactional
    public BoardResponse archive(UUID id, long expectedVersion, UserDetails principal) {
        Board board = access.lockForWrite(id, principal, BoardPermission.BOARD_ARCHIVE);
        checkVersion(board, expectedVersion);
        board.setArchivedAt(Instant.now());
        return finishModification(board, BoardEventType.BOARD_ARCHIVED, principal);
    }

    @Transactional
    public BoardResponse restore(UUID id, long expectedVersion, UserDetails principal) {
        Board board = access.lockForBoardRestore(id, principal);
        checkVersion(board, expectedVersion);
        board.setArchivedAt(null);
        return finishModification(board, BoardEventType.BOARD_RESTORED, principal);
    }

    private Board requireVisible(UUID id, AppUser user) {
        Board board = boardRepository.findById(id).orElseThrow(this::notFound);
        if (user.getRole() != UserRole.ADMIN && !memberRepository.existsByIdBoardIdAndIdUserId(id, user.getId())) {
            throw notFound();
        }
        return board;
    }

    private BoardResponse finishModification(Board board, BoardEventType type, UserDetails principal) {
        access.finishWrite(board, type, board.getId(), board::getVersion, principal);
        return toResponse(board, requireAuthenticatedUser(principal));
    }

    /** Respuesta desde el punto de vista de {@code user} (diseño 2b §6.1). */
    private BoardResponse toResponse(Board board, AppUser user) {
        BoardMember member = user.getRole() == UserRole.ADMIN ? null
                : memberRepository.findById(new BoardMemberId(board.getId(), user.getId())).orElse(null);
        return toResponse(board, user, member, memberRepository.countByBoardId(board.getId()));
    }

    private static BoardResponse toResponse(Board board, AppUser user, BoardMember member, long memberCount) {
        if (user.getRole() == UserRole.ADMIN) {
            return BoardResponse.from(board, memberCount, ACCESS_ADMIN, EnumSet.noneOf(BoardPermission.class), true);
        }
        // requireVisible, la puerta de escritura y las consultas de la lista garantizan que un USER es miembro.
        EnumSet<BoardPermission> permissions = member.permissions();
        String accessType = board.getOwnerId().equals(user.getId()) ? ACCESS_OWNER : BoardProfile.nameFor(permissions);
        return BoardResponse.from(board, memberCount, accessType, permissions, false);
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

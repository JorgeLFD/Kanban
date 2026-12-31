package com.kanban.boards.service;

import com.kanban.boards.entity.Board;
import com.kanban.boards.entity.BoardMember;
import com.kanban.boards.entity.BoardMemberId;
import com.kanban.boards.entity.BoardPermission;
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

import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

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

    /**
     * Única puerta de las escrituras sobre un tablero (diseño 2b §3.1, ADR-001 D1). Orden fijo, en la transacción
     * del llamador: lock de coordinación (404), usuario (401), ADMIN global (403), miembro (404), permisos (403) y
     * tablero archivado (409). Los permisos se leen después del lock, así que una retirada o un recorte del mismo
     * miembro se ponen en fila con la escritura.
     *
     * @param required permisos que exige la operación; falta cualquiera, 403
     */
    public Board lockForWrite(UUID boardId, UserDetails principal, BoardPermission... required) {
        Board board = lockAndAuthorize(boardId, principal, required).board();
        if (board.getArchivedAt() != null) throw KanbanException.conflict(ErrorCode.BOARD_ARCHIVED);
        return board;
    }

    /** Como {@link #lockForWrite} para restaurar el tablero: exige {@code BOARD_ARCHIVE} y que esté archivado. */
    public Board lockForBoardRestore(UUID boardId, UserDetails principal) {
        Board board = lockAndAuthorize(boardId, principal, BoardPermission.BOARD_ARCHIVE).board();
        if (board.getArchivedAt() == null) throw KanbanException.conflict(ErrorCode.BOARD_ALREADY_ACTIVE);
        return board;
    }

    /**
     * Puerta de las escrituras de miembros (diseño 2b §4): el mismo orden que {@link #lockForWrite} y devuelve también
     * quien llama y su fila, que las reglas de §6 necesitan. Con {@link ArchivedBoard#ALLOW} no rechaza un tablero
     * archivado; lo decide el servicio.
     */
    public BoardWriteAccess lockForMembership(UUID boardId, UserDetails principal, ArchivedBoard rule,
                                              BoardPermission... required) {
        BoardWriteAccess access = lockAndAuthorize(boardId, principal, required);
        if (rule == ArchivedBoard.REJECT && access.board().getArchivedAt() != null) {
            throw KanbanException.conflict(ErrorCode.BOARD_ARCHIVED);
        }
        return access;
    }

    /**
     * Lectura que exige permisos, sin lock (ADR-001 D1.4): usuario (401), tablero (404), ADMIN (403), miembro (404)
     * y permisos (403). La usa el buscador de candidatos (diseño 2b §4.3).
     */
    public BoardWriteAccess authorizeReadWith(UUID boardId, UserDetails principal, BoardPermission... required) {
        AppUser user = user(principal);
        Board board = boardRepository.findById(boardId).orElseThrow(this::notFound);
        return authorizeMember(board, user, required);
    }

    private BoardWriteAccess lockAndAuthorize(UUID boardId, UserDetails principal, BoardPermission... required) {
        coordinationRepository.findByBoardIdForUpdate(boardId).orElseThrow(this::notFound);
        AppUser user = user(principal);
        Board board = boardRepository.findById(boardId).orElseThrow(this::notFound);
        return authorizeMember(board, user, required);
    }

    /** ADMIN global (403), miembro (404) y permisos (403), en ese orden. */
    private BoardWriteAccess authorizeMember(Board board, AppUser user, BoardPermission[] required) {
        if (user.getRole() != UserRole.USER) throw KanbanException.forbidden(ErrorCode.INSUFFICIENT_PERMISSIONS);
        BoardMember member = memberRepository.findById(new BoardMemberId(board.getId(), user.getId()))
                .orElseThrow(this::notFound);
        for (BoardPermission permission : required) {
            if (!member.has(permission)) throw KanbanException.forbidden(ErrorCode.INSUFFICIENT_PERMISSIONS);
        }
        return new BoardWriteAccess(board, user, member);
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
    public void finishWrite(Board board, BoardEventType type, UUID entityId, LongSupplier version,
                            UserDetails principal) {
        finishWrite(board);
        events.publish(BoardEvent.of(type, board.getId(), entityId, version == null ? null : version.getAsLong(),
                principal.getUsername()));
    }

    /** Como la anterior, con un {@code payload} en el aviso (p. ej. el dato de la tarea que cambió, Hito 3 §6). */
    public void finishWrite(Board board, BoardEventType type, UUID entityId, LongSupplier version,
                            UserDetails principal, Map<String, Object> payload) {
        finishWrite(board);
        events.publish(BoardEvent.of(type, board.getId(), entityId, version == null ? null : version.getAsLong(),
                principal.getUsername(), payload));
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
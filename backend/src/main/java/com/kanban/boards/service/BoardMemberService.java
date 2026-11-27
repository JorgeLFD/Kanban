package com.kanban.boards.service;

import com.kanban.boards.dto.*;
import com.kanban.boards.entity.Board;
import com.kanban.boards.entity.BoardMember;
import com.kanban.boards.entity.BoardPermission;
import com.kanban.boards.entity.BoardProfile;
import com.kanban.boards.realtime.BoardAccessRevoked;
import com.kanban.boards.realtime.BoardEventPublisher;
import com.kanban.boards.realtime.BoardEventType;
import com.kanban.boards.repository.BoardMemberRepository;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;
import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import com.kanban.users.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Miembros de un tablero (diseño 2b §4, especificación 2b §6). Las escrituras empiezan con
 * {@link BoardChildAccessService#lockForMembership} y, después del orden de §3.1, comprueban: miembro objetivo (404),
 * reglas de §6 (409) y versión (409). Los avisos y el corte del tiempo real se envían solo tras el commit (§5).
 */
@Service
@Transactional(readOnly = true)
public class BoardMemberService {
    static final int CANDIDATE_LIMIT = 10;
    static final int CANDIDATE_MIN_QUERY = 2;

    private final BoardMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final BoardChildAccessService access;
    private final BoardService boardService;
    private final BoardEventPublisher events;

    public BoardMemberService(BoardMemberRepository memberRepository, UserRepository userRepository,
                              BoardChildAccessService access, BoardService boardService, BoardEventPublisher events) {
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
        this.access = access;
        this.boardService = boardService;
        this.events = events;
    }

    /** §4.1: cualquier miembro y el ADMIN (PO-4). El propietario primero y después por nombre. */
    public List<MemberResponse> list(UUID boardId, UserDetails principal) {
        Board board = access.authorizeRead(boardId, principal);
        UUID ownerId = board.getOwnerId();
        return memberRepository.findWithUserByBoardId(boardId).stream()
                .sorted(Comparator.<BoardMember, Boolean>comparing(m -> !m.getUser().getId().equals(ownerId))
                        .thenComparing(m -> m.getUser().getDisplayName(), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(m -> m.getUser().getUsername(), String.CASE_INSENSITIVE_ORDER))
                .map(m -> MemberResponse.from(m, ownerId))
                .toList();
    }

    /** §4.2: las plantillas fijas. */
    public List<BoardProfileResponse> profiles() {
        return Arrays.stream(BoardProfile.values()).map(BoardProfileResponse::from).toList();
    }

    /**
     * §4.3 (PO-2): exige {@code MEMBERS_MANAGE}. Usuarios activos, no ADMIN y no miembros, cuyo usuario o nombre
     * contiene {@code q}; como mucho 10, por nombre.
     */
    public List<MemberCandidateResponse> candidates(UUID boardId, String q, UserDetails principal) {
        access.authorizeReadWith(boardId, principal, BoardPermission.MEMBERS_MANAGE);
        String query = q == null ? "" : q.trim();
        if (query.length() < CANDIDATE_MIN_QUERY) throw KanbanException.badRequest(ErrorCode.VALIDATION_ERROR);
        String pattern = "%" + escapeLike(query.toLowerCase(Locale.ROOT)) + "%";
        return userRepository.findMemberCandidates(boardId, UserRole.USER, pattern, PageRequest.of(0, CANDIDATE_LIMIT))
                .stream().map(MemberCandidateResponse::from).toList();
    }

    /**
     * §4.4: exige {@code MEMBERS_MANAGE}; si los permisos no son un perfil fijo («A medida»), también
     * {@code PERMISSIONS_MANAGE} (PO-5). El duplicado se detecta bajo el lock del tablero.
     */
    @Transactional
    public MemberResponse add(UUID boardId, AddMemberRequest request, UserDetails principal) {
        EnumSet<BoardPermission> permissions = permissionSet(request.permissions());
        BoardPermission[] required = BoardProfile.nameFor(permissions).equals("CUSTOM")
                ? new BoardPermission[]{BoardPermission.MEMBERS_MANAGE, BoardPermission.PERMISSIONS_MANAGE}
                : new BoardPermission[]{BoardPermission.MEMBERS_MANAGE};
        BoardWriteAccess gate = access.lockForMembership(boardId, principal, ArchivedBoard.REJECT, required);

        AppUser user = userRepository.findById(request.userId())
                .filter(u -> u.isActive() && u.getRole() == UserRole.USER)
                .orElseThrow(() -> KanbanException.notFound(ErrorCode.USER_NOT_FOUND));
        if (memberRepository.existsByIdBoardIdAndIdUserId(boardId, user.getId())) {
            throw KanbanException.conflict(ErrorCode.MEMBER_ALREADY_EXISTS);
        }
        BoardMember member = memberRepository.save(new BoardMember(gate.board(), user, permissions));
        access.finishWrite(gate.board(), BoardEventType.MEMBER_ADDED, user.getId(), member::getVersion, principal);
        return MemberResponse.from(member, gate.board().getOwnerId());
    }

    /**
     * §4.5: exige {@code PERMISSIONS_MANAGE} y puede dar cualquier permiso aunque quien cambia no lo tenga (D3).
     * Nadie se cambia los suyos ni toca al propietario. Si el conjunto no cambia, ni sube la versión ni hay aviso.
     */
    @Transactional
    public MemberResponse updatePermissions(UUID boardId, UUID userId, UpdateMemberPermissionsRequest request,
                                            UserDetails principal) {
        EnumSet<BoardPermission> permissions = permissionSet(request.permissions());
        BoardWriteAccess gate = access.lockForMembership(boardId, principal, ArchivedBoard.REJECT,
                BoardPermission.PERMISSIONS_MANAGE);
        BoardMember target = otherMember(gate, userId);
        checkVersion(target.getVersion(), request.expectedVersion());
        if (!target.permissions().equals(permissions)) {
            target.setPermissions(permissions);
            access.finishWrite(gate.board(), BoardEventType.MEMBER_PERMISSIONS_CHANGED, userId, target::getVersion,
                    principal);
        }
        return MemberResponse.from(target, gate.board().getOwnerId());
    }

    /**
     * §4.6: exige {@code MEMBERS_MANAGE} y puede retirar a cualquiera salvo al propietario (§6, regla 3). Si alguien
     * cambió ese miembro desde que se cargó la lista, 409 (PO-6). Corta su tiempo real en el tablero tras el commit.
     */
    @Transactional
    public void remove(UUID boardId, UUID userId, long expectedVersion, UserDetails principal) {
        BoardWriteAccess gate = access.lockForMembership(boardId, principal, ArchivedBoard.REJECT,
                BoardPermission.MEMBERS_MANAGE);
        BoardMember target = otherMember(gate, userId);
        checkVersion(target.getVersion(), expectedVersion);
        String username = target.getUser().getUsername();
        memberRepository.delete(target);
        access.finishWrite(gate.board(), BoardEventType.MEMBER_REMOVED, userId, null, principal);
        events.revokeAccess(new BoardAccessRevoked(boardId, username));
    }

    /** §4.7: cualquier miembro salvo el propietario; también en un tablero archivado (PO-3). Sin versión. */
    @Transactional
    public void leave(UUID boardId, UserDetails principal) {
        BoardWriteAccess gate = access.lockForMembership(boardId, principal, ArchivedBoard.ALLOW);
        if (gate.isOwner()) throw KanbanException.conflict(ErrorCode.BOARD_OWNER_PROTECTED);
        memberRepository.delete(gate.member());
        access.finishWrite(gate.board(), BoardEventType.MEMBER_LEFT, gate.user().getId(), null, principal);
        events.revokeAccess(new BoardAccessRevoked(boardId, gate.user().getUsername()));
    }

    /**
     * §4.8: solo el propietario actual (cualquier otro, 403, aunque tenga los 12 permisos) y a un miembro activo.
     * El nuevo recibe los 12 permisos; el antiguo conserva los suyos y pasa a ser un miembro más (D5). La versión es
     * la del tablero, que guarda al propietario. El trigger diferido lo comprueba todo en el commit.
     */
    @Transactional
    public BoardResponse transferOwnership(UUID boardId, TransferOwnershipRequest request, UserDetails principal) {
        BoardWriteAccess gate = access.lockForMembership(boardId, principal, ArchivedBoard.ALLOW);
        if (!gate.isOwner()) throw KanbanException.forbidden(ErrorCode.INSUFFICIENT_PERMISSIONS);
        Board board = gate.board();
        if (board.getArchivedAt() != null) throw KanbanException.conflict(ErrorCode.BOARD_ARCHIVED);
        if (request.newOwnerId().equals(gate.user().getId())) {
            throw KanbanException.conflict(ErrorCode.SELF_MEMBERSHIP_CHANGE);
        }
        BoardMember target = memberRepository.findWithUser(boardId, request.newOwnerId())
                .orElseThrow(() -> KanbanException.notFound(ErrorCode.MEMBER_NOT_FOUND));
        if (!target.getUser().isActive()) throw KanbanException.conflict(ErrorCode.MEMBER_INACTIVE);
        checkVersion(board.getVersion(), request.expectedVersion());

        target.setPermissions(EnumSet.allOf(BoardPermission.class));
        board.transferOwnershipTo(target.getUser());
        access.finishWrite(board, BoardEventType.OWNERSHIP_TRANSFERRED, target.getUser().getId(), target::getVersion,
                principal);
        return boardService.toResponse(board, gate.user());
    }

    /** Miembro objetivo (404) y reglas 1 y 2 de §6 (409): ni uno mismo ni el propietario. */
    private BoardMember otherMember(BoardWriteAccess gate, UUID userId) {
        BoardMember target = memberRepository.findWithUser(gate.board().getId(), userId)
                .orElseThrow(() -> KanbanException.notFound(ErrorCode.MEMBER_NOT_FOUND));
        if (userId.equals(gate.user().getId())) throw KanbanException.conflict(ErrorCode.SELF_MEMBERSHIP_CHANGE);
        if (userId.equals(gate.board().getOwnerId())) throw KanbanException.conflict(ErrorCode.BOARD_OWNER_PROTECTED);
        return target;
    }

    private static EnumSet<BoardPermission> permissionSet(Collection<BoardPermission> permissions) {
        return permissions.isEmpty() ? EnumSet.noneOf(BoardPermission.class) : EnumSet.copyOf(permissions);
    }

    private static void checkVersion(long current, long expected) {
        if (current != expected) throw KanbanException.conflict(ErrorCode.RESOURCE_VERSION_CONFLICT);
    }

    /** Escapa los comodines de LIKE con {@code !}, el carácter de escape de la consulta. */
    static String escapeLike(String text) {
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}

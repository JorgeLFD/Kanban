package com.kanban.boards.service;

import com.kanban.boards.entity.Board;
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

import java.util.UUID;

@Service
public class BoardChildAccessService {
    private final BoardRepository boardRepository;
    private final BoardCoordinationRepository coordinationRepository;
    private final BoardMemberRepository memberRepository;
    private final UserRepository userRepository;

    public BoardChildAccessService(BoardRepository boardRepository, BoardCoordinationRepository coordinationRepository,
                                   BoardMemberRepository memberRepository, UserRepository userRepository) {
        this.boardRepository = boardRepository;
        this.coordinationRepository = coordinationRepository;
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
    }

    public Board lockAndAuthorize(UUID boardId, UserDetails principal, boolean write) {
        AppUser user = user(principal);
        coordinationRepository.findByBoardIdForShare(boardId).orElseThrow(this::notFound);
        Board board = boardRepository.findById(boardId).orElseThrow(this::notFound);
        if (user.getRole() != UserRole.ADMIN && !memberRepository.existsByIdBoardIdAndIdUserId(boardId, user.getId())) {
            throw notFound();
        }
        if (write && (user.getRole() != UserRole.USER || !board.getOwnerId().equals(user.getId()))) {
            throw KanbanException.forbidden(ErrorCode.INSUFFICIENT_PERMISSIONS);
        }
        if (write && board.getArchivedAt() != null) throw KanbanException.conflict(ErrorCode.BOARD_ARCHIVED);
        return board;
    }

    private AppUser user(UserDetails principal) {
        if (principal == null) throw KanbanException.unauthorized(ErrorCode.AUTHENTICATION_REQUIRED);
        return userRepository.findByUsername(principal.getUsername()).orElseThrow(
                () -> KanbanException.unauthorized(ErrorCode.AUTHENTICATION_REQUIRED));
    }
    private KanbanException notFound() { return KanbanException.notFound(ErrorCode.BOARD_NOT_FOUND); }
}
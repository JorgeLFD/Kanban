package com.kanban.boards.service;

import com.kanban.boards.dto.*;
import com.kanban.boards.entity.*;
import com.kanban.boards.repository.*;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;
import jakarta.persistence.EntityManager;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
@Transactional(readOnly = true)
public class ColumnService {
    private final BoardColumnRepository columnRepository;
    private final TaskRepository taskRepository;
    private final BoardRepository boardRepository;
    private final BoardChildAccessService access;
    private final EntityManager entityManager;

    public ColumnService(BoardColumnRepository columnRepository, TaskRepository taskRepository,
                         BoardRepository boardRepository, BoardChildAccessService access,
                         EntityManager entityManager) {
        this.columnRepository = columnRepository;
        this.taskRepository = taskRepository;
        this.boardRepository = boardRepository;
        this.access = access;
        this.entityManager = entityManager;
    }

    public List<ColumnResponse> list(UUID boardId, UserDetails principal, boolean archived) {
        access.lockAndAuthorize(boardId, principal, false);
        List<BoardColumn> columns = archived
                ? columnRepository.findByBoardIdAndArchivedAtIsNotNullOrderByPosition(boardId)
                : columnRepository.findByBoardIdAndArchivedAtIsNullOrderByPosition(boardId);
        boolean readOnly = isReadOnly(principal);
        return columns.stream().map(c -> response(c, readOnly, null)).toList();
    }

    @Transactional
    public ColumnResponse create(UUID boardId, CreateColumnRequest request, UserDetails principal) {
        Board board = access.lockAndAuthorize(boardId, principal, true);
        String name = name(request.name());
        List<BoardColumn> locked = columnRepository.findActiveForUpdate(boardId);
        BoardColumn column = columnRepository.save(new BoardColumn(boardId, name,
                locked.stream().mapToLong(BoardColumn::getPosition).max().orElse(-1) + 1));
        return finish(board, column, null);
    }

    @Transactional
    public ColumnResponse rename(UUID boardId, UUID columnId, UpdateColumnRequest request, UserDetails principal) {
        Board board = access.lockAndAuthorize(boardId, principal, true);
        BoardColumn column = columnRepository.findByIdAndBoardIdForUpdate(columnId, boardId).orElseThrow(this::columnNotFound);
        checkVersion(column.getVersion(), request.expectedVersion());
        if (column.getArchivedAt() != null) throw KanbanException.conflict(ErrorCode.COLUMN_ARCHIVED);
        column.setName(name(request.name()));
        return finish(board, column, null);
    }

    @Transactional
    public ColumnResponse reorder(UUID boardId, UUID columnId, ColumnPositionRequest request, UserDetails principal) {
        Board board = access.lockAndAuthorize(boardId, principal, true);
        List<BoardColumn> columns = columnRepository.findActiveForUpdate(boardId);
        BoardColumn target = columns.stream().filter(c -> c.getId().equals(columnId)).findFirst().orElseThrow(this::columnNotFound);
        checkVersion(target.getVersion(), request.expectedVersion());
        int position = Math.min(request.position(), columns.size() - 1);
        columns.remove(target);
        columns.add(position, target);
        for (int i = 0; i < columns.size(); i++) columns.get(i).setPosition(-1L - i);
        for (int i = 0; i < columns.size(); i++) columns.get(i).setPosition(i);
        return finish(board, target, null);
    }

    @Transactional
    public ColumnResponse configureWip(UUID boardId, UUID columnId, ColumnWipRequest request, UserDetails principal) {
        Board board = access.lockAndAuthorize(boardId, principal, true);
        BoardColumn column = columnRepository.findByIdAndBoardIdForUpdate(columnId, boardId).orElseThrow(this::columnNotFound);
        checkVersion(column.getVersion(), request.expectedVersion());
        if (column.getArchivedAt() != null) throw KanbanException.conflict(ErrorCode.COLUMN_ARCHIVED);
        long current = taskRepository.countByColumnIdAndArchivedAtIsNull(columnId);
        if (request.limit() != null && request.limit() < current) throw KanbanException.conflict(ErrorCode.WIP_LIMIT_BELOW_CURRENT);
        column.setWipLimit(request.limit());
        column.setWipMode(request.mode());
        String warning = warning(column.getWipLimit(), current);
        return finish(board, column, warning);
    }

    @Transactional
    public ColumnResponse archive(UUID boardId, UUID columnId, long expectedVersion, UserDetails principal) {
        Board board = access.lockAndAuthorize(boardId, principal, true);
        BoardColumn column = columnRepository.findByIdAndBoardIdForUpdate(columnId, boardId).orElseThrow(this::columnNotFound);
        checkVersion(column.getVersion(), expectedVersion);
        if (column.getArchivedAt() != null) throw KanbanException.conflict(ErrorCode.COLUMN_ALREADY_ARCHIVED);
        List<Task> tasks = taskRepository.findByColumnIdForUpdate(columnId);
        Instant now = Instant.now();
        column.setArchivedAt(now);
        tasks.stream().filter(t -> t.getArchivedAt() == null).forEach(t -> {
            t.setArchivedAt(now);
            t.setArchiveOrigin(ArchiveOrigin.COLUMN);
        });
        return finish(board, column, null);
    }

    @Transactional
    public ColumnResponse restore(UUID boardId, UUID columnId, long expectedVersion, UserDetails principal) {
        Board board = access.lockAndAuthorize(boardId, principal, true);
        BoardColumn column = columnRepository.findByIdAndBoardIdForUpdate(columnId, boardId).orElseThrow(this::columnNotFound);
        checkVersion(column.getVersion(), expectedVersion);
        if (column.getArchivedAt() == null) throw KanbanException.conflict(ErrorCode.COLUMN_ALREADY_ACTIVE);
        List<Task> tasks = taskRepository.findByColumnIdForUpdate(columnId);
        List<Task> toRestore = tasks.stream().filter(t -> t.getArchiveOrigin() == ArchiveOrigin.COLUMN).toList();
        Set<String> activeCodes = new HashSet<>();
        taskRepository.findActiveByBoardIdForUpdate(boardId).forEach(t -> activeCodes.add(normalizeCode(t.getCode())));
        List<String> conflicts = toRestore.stream().map(t -> normalizeCode(t.getCode()))
                .filter(activeCodes::contains).distinct().toList();
        if (!conflicts.isEmpty()) throw KanbanException.conflict(ErrorCode.TASK_CODE_ALREADY_EXISTS, conflicts);
        long current = taskRepository.countByColumnIdAndArchivedAtIsNull(columnId);
        long restored = toRestore.size();
        if (column.getWipMode() == WipMode.STRICT && column.getWipLimit() != null
                && current + restored > column.getWipLimit()) {
            throw KanbanException.conflict(ErrorCode.WIP_LIMIT_EXCEEDED);
        }
        column.setArchivedAt(null);
        toRestore.forEach(t -> { t.setArchivedAt(null); t.setArchiveOrigin(null); });
        String warning = warning(column.getWipLimit(), current + restored);
        return finish(board, column, warning);
    }

    @Transactional
    public void delete(UUID boardId, UUID columnId, UserDetails principal) {
        Board board = access.lockAndAuthorize(boardId, principal, true);
        BoardColumn column = columnRepository.findByIdAndBoardIdForUpdate(columnId, boardId).orElseThrow(this::columnNotFound);
        List<Task> tasks = taskRepository.findByColumnIdForUpdate(columnId);
        taskRepository.deleteAll(tasks);
        columnRepository.delete(column);
        finish(board, null, null);
    }

    private ColumnResponse finish(Board board, BoardColumn column, String warning) {
        entityManager.flush();
        boardRepository.findByIdForUpdate(board.getId()).orElseThrow(() -> KanbanException.notFound(ErrorCode.BOARD_NOT_FOUND));
        Instant updated = boardRepository.touchUpdatedAt(board.getId());
        board.setUpdatedAt(updated);
        return column == null ? null : response(column, false, warning);
    }

    private ColumnResponse response(BoardColumn c, boolean readOnly, String warning) {
        return ColumnResponse.from(c, taskRepository.countByColumnIdAndArchivedAtIsNull(c.getId()), readOnly, warning);
    }
    private boolean isReadOnly(UserDetails p) {
        return p != null && p.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
    }

    private static String name(String value) {
        if (value == null || value.trim().isEmpty()) {
            throw KanbanException.badRequest(ErrorCode.COLUMN_NAME_REQUIRED);
        }
        return value.trim();
    }
    private static String normalizeCode(String code) { return code.trim().toLowerCase(Locale.ROOT); }
    private static String warning(Integer limit, long count) { return limit != null && count > limit ? "WIP_LIMIT_EXCEEDED" : null; }
    private static void checkVersion(long actual, long expected) { if (expected < 0 || actual != expected) throw KanbanException.conflict(ErrorCode.RESOURCE_VERSION_CONFLICT); }
    private KanbanException columnNotFound() { return KanbanException.notFound(ErrorCode.COLUMN_NOT_FOUND); }
}
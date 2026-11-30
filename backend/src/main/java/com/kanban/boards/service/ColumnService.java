package com.kanban.boards.service;

import com.kanban.boards.dto.*;
import com.kanban.boards.entity.*;
import com.kanban.boards.realtime.BoardEventType;
import com.kanban.boards.repository.*;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;
import jakarta.persistence.EntityManager;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class ColumnService {
    private final BoardColumnRepository columnRepository;
    private final TaskRepository taskRepository;
    private final BoardChildAccessService access;
    private final EntityManager entityManager;

    public ColumnService(BoardColumnRepository columnRepository, TaskRepository taskRepository,
                         BoardChildAccessService access,
                         EntityManager entityManager) {
        this.columnRepository = columnRepository;
        this.taskRepository = taskRepository;
        this.access = access;
        this.entityManager = entityManager;
    }

    public List<ColumnResponse> list(UUID boardId, UserDetails principal, boolean archived) {
        access.authorizeRead(boardId, principal);
        List<BoardColumn> columns = archived
                ? columnRepository.findByBoardIdAndArchivedAtIsNotNullOrderByPosition(boardId)
                : columnRepository.findByBoardIdAndArchivedAtIsNullOrderByPosition(boardId);
        boolean readOnly = access.isReadOnly(principal);
        Map<UUID, ColumnTaskCountProjection> counts = taskRepository.countByColumnForBoard(boardId).stream()
                .collect(Collectors.toMap(ColumnTaskCountProjection::getColumnId, c -> c));
        return columns.stream().map(c -> {
            ColumnTaskCountProjection count = counts.get(c.getId());
            return ColumnResponse.from(c, count == null ? 0 : count.getActiveCount(), readOnly, null,
                    count == null ? 0 : count.getTotalCount());
        }).toList();
    }

    @Transactional
    public ColumnResponse create(UUID boardId, CreateColumnRequest request, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.COLUMN_MANAGE);
        String name = name(request.name());
        List<BoardColumn> columns = columnRepository.findByBoardIdAndArchivedAtIsNullOrderByPositionAscIdAsc(boardId);
        BoardColumn column = new BoardColumn(boardId, name, columns.size());
        place(columns, column, request.position() == null ? columns.size() : request.position());
        column = columnRepository.save(column);
        access.finishWrite(board, BoardEventType.COLUMN_CREATED, column.getId(), column::getVersion, principal);
        return response(column, false, null);
    }

    @Transactional
    public ColumnResponse rename(UUID boardId, UUID columnId, UpdateColumnRequest request, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.COLUMN_MANAGE);
        BoardColumn column = columnRepository.findByIdAndBoardId(columnId, boardId).orElseThrow(this::columnNotFound);
        checkVersion(column.getVersion(), request.expectedVersion());
        if (column.getArchivedAt() != null) throw KanbanException.conflict(ErrorCode.COLUMN_ARCHIVED);
        column.setName(name(request.name()));
        access.finishWrite(board, BoardEventType.COLUMN_UPDATED, column.getId(), column::getVersion, principal);
        return response(column, false, null);
    }

    @Transactional
    public ColumnResponse reorder(UUID boardId, UUID columnId, ColumnPositionRequest request, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.COLUMN_MANAGE);
        List<BoardColumn> columns = columnRepository.findByBoardIdAndArchivedAtIsNullOrderByPositionAscIdAsc(boardId);
        BoardColumn target = columns.stream().filter(c -> c.getId().equals(columnId)).findFirst().orElseThrow(this::columnNotFound);
        checkVersion(target.getVersion(), request.expectedVersion());
        place(columns, target, request.position());
        access.finishWrite(board, BoardEventType.COLUMN_REORDERED, target.getId(), target::getVersion, principal);
        return response(target, false, null);
    }

    @Transactional
    public ColumnResponse configureWip(UUID boardId, UUID columnId, ColumnWipRequest request, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.COLUMN_MANAGE);
        BoardColumn column = columnRepository.findByIdAndBoardId(columnId, boardId).orElseThrow(this::columnNotFound);
        checkVersion(column.getVersion(), request.expectedVersion());
        if (column.getArchivedAt() != null) throw KanbanException.conflict(ErrorCode.COLUMN_ARCHIVED);
        long current = taskRepository.countByColumnIdAndArchivedAtIsNull(columnId);
        if (request.limit() != null && request.limit() < current) throw KanbanException.conflict(ErrorCode.WIP_LIMIT_BELOW_CURRENT);
        column.setWipLimit(request.limit());
        column.setWipMode(request.mode());
        String warning = warning(column.getWipLimit(), current);
        access.finishWrite(board, BoardEventType.COLUMN_WIP_CHANGED, column.getId(), column::getVersion, principal);
        return response(column, false, warning);
    }

    @Transactional
    public ColumnResponse archive(UUID boardId, UUID columnId, long expectedVersion, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.COLUMN_MANAGE, BoardPermission.TASK_ARCHIVE);
        BoardColumn column = columnRepository.findByIdAndBoardId(columnId, boardId).orElseThrow(this::columnNotFound);
        checkVersion(column.getVersion(), expectedVersion);
        if (column.getArchivedAt() != null) throw KanbanException.conflict(ErrorCode.COLUMN_ALREADY_ARCHIVED);
        List<Task> tasks = taskRepository.findByColumnIdOrderByPositionAscIdAsc(columnId);
        Instant now = Instant.now();
        tasks.stream().filter(t -> t.getArchivedAt() == null).forEach(t -> {
            t.setArchivedPosition(t.getPosition());
            t.setArchivedAt(now);
            t.setArchiveOrigin(ArchiveOrigin.COLUMN);
            t.setPosition(null);
        });
        column.setArchivedAt(now);
        List<BoardColumn> active = columnRepository.findByBoardIdAndArchivedAtIsNullOrderByPositionAscIdAsc(boardId);
        active.removeIf(c -> c.getId().equals(columnId));
        for (int i = 0; i < active.size(); i++) active.get(i).setPosition(i);
        access.finishWrite(board, BoardEventType.COLUMN_ARCHIVED, column.getId(), column::getVersion, principal);
        return response(column, false, null);
    }

    @Transactional
    public ColumnResponse restore(UUID boardId, UUID columnId, long expectedVersion, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.COLUMN_MANAGE, BoardPermission.TASK_ARCHIVE);
        BoardColumn column = columnRepository.findByIdAndBoardId(columnId, boardId).orElseThrow(this::columnNotFound);
        checkVersion(column.getVersion(), expectedVersion);
        if (column.getArchivedAt() == null) throw KanbanException.conflict(ErrorCode.COLUMN_ALREADY_ACTIVE);
        List<Task> tasks = taskRepository.findForColumnRestoreForUpdate(boardId, columnId);
        List<Task> toRestore = tasks.stream().filter(t -> t.getArchiveOrigin() == ArchiveOrigin.COLUMN).toList();
        Set<String> activeCodes = new HashSet<>();
        tasks.stream()
                .filter(t -> t.getArchivedAt() == null)
                .forEach(t -> activeCodes.add(normalizeCode(t.getCode())));
        List<String> conflicts = toRestore.stream().map(t -> normalizeCode(t.getCode()))
                .filter(activeCodes::contains).distinct().toList();
        if (!conflicts.isEmpty()) throw KanbanException.conflict(ErrorCode.TASK_CODE_ALREADY_EXISTS, conflicts);
        long current = tasks.stream()
                .filter(t -> t.getArchivedAt() == null && columnId.equals(t.getColumnId()))
                .count();
        long restored = toRestore.size();
        if (column.getWipMode() == WipMode.STRICT && column.getWipLimit() != null
                && current + restored > column.getWipLimit()) {
            throw KanbanException.conflict(ErrorCode.WIP_LIMIT_EXCEEDED);
        }
        List<BoardColumn> activeColumns = columnRepository.findByBoardIdAndArchivedAtIsNullOrderByPositionAscIdAsc(boardId);
        activeColumns.removeIf(c -> c.getId().equals(columnId));
        column.setArchivedAt(null);
        List<BoardColumn> orderedColumns = new ArrayList<>(); orderedColumns.add(column); orderedColumns.addAll(activeColumns);
        for (int i = 0; i < orderedColumns.size(); i++) orderedColumns.get(i).setPosition(i);
        Map<UUID, List<Task>> byLane = new HashMap<>();
        toRestore.forEach(t -> byLane.computeIfAbsent(t.getSwimlaneId(), ignored -> new ArrayList<>()).add(t));
        byLane.values().forEach(group -> {
            group.sort(Comparator.comparing((Task t) -> t.getArchivedPosition() != null ? t.getArchivedPosition() : t.getPosition())
                    .thenComparing(Task::getId));
            for (int i = 0; i < group.size(); i++) {
                Task t = group.get(i); t.setPosition((long) i); t.setArchivedAt(null); t.setArchiveOrigin(null); t.setArchivedPosition(null);
            }
        });
        String warning = warning(column.getWipLimit(), current + restored);
        access.finishWrite(board, BoardEventType.COLUMN_RESTORED, column.getId(), column::getVersion, principal);
        return response(column, false, warning);
    }

    @Transactional
    public void delete(UUID boardId, UUID columnId, long expectedTaskCount, UserDetails principal) {
        if (expectedTaskCount < 0) throw KanbanException.badRequest(ErrorCode.VALIDATION_ERROR);
        Board board = access.lockForWrite(boardId, principal, expectedTaskCount > 0
                ? new BoardPermission[] {BoardPermission.COLUMN_DELETE, BoardPermission.TASK_DELETE}
                : new BoardPermission[] {BoardPermission.COLUMN_DELETE});
        BoardColumn column = columnRepository.findByIdAndBoardId(columnId, boardId).orElseThrow(this::columnNotFound);
        List<Task> tasks = taskRepository.findByColumnIdOrderByPositionAscIdAsc(columnId);
        if (tasks.size() != expectedTaskCount) throw KanbanException.conflict(ErrorCode.RESOURCE_VERSION_CONFLICT);
        taskRepository.deleteAll(tasks);
        columnRepository.delete(column);
        entityManager.flush();
        if (column.getArchivedAt() == null) {
            List<BoardColumn> active = columnRepository.findByBoardIdAndArchivedAtIsNullOrderByPositionAscIdAsc(boardId);
            for (int i = 0; i < active.size(); i++) active.get(i).setPosition(i);
        }
        access.finishWrite(board, BoardEventType.COLUMN_DELETED, columnId, null, principal);
    }

    /**
     * Coloca {@code target} en el hueco {@code position} de las columnas activas (limitado al final) y las renumera
     * desde 0, sin huecos. Sirve para reordenar una columna existente y para insertar una nueva.
     */
    private static void place(List<BoardColumn> columns, BoardColumn target, int position) {
        columns.remove(target);
        columns.add(Math.min(position, columns.size()), target);
        for (int i = 0; i < columns.size(); i++) columns.get(i).setPosition(-1L - i);
        for (int i = 0; i < columns.size(); i++) columns.get(i).setPosition(i);
    }

    private ColumnResponse response(BoardColumn c, boolean readOnly, String warning) {
        return ColumnResponse.from(c, taskRepository.countByColumnIdAndArchivedAtIsNull(c.getId()), readOnly, warning,
                taskRepository.countByColumnId(c.getId()));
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
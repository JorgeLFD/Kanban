package com.kanban.boards.service;

import com.kanban.boards.dto.*;
import com.kanban.boards.entity.Board;
import com.kanban.boards.entity.Swimlane;
import com.kanban.boards.entity.Task;
import com.kanban.boards.repository.BoardRepository;
import com.kanban.boards.repository.BoardColumnRepository;
import com.kanban.boards.repository.SwimlaneRepository;
import com.kanban.boards.repository.TaskRepository;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;
import jakarta.persistence.EntityManager;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class SwimlaneService {
    private final SwimlaneRepository swimlaneRepository;
    private final BoardColumnRepository columnRepository;
    private final TaskRepository taskRepository;
    private final BoardRepository boardRepository;
    private final BoardChildAccessService access;
    private final EntityManager entityManager;

    public SwimlaneService(SwimlaneRepository swimlaneRepository, BoardColumnRepository columnRepository,
                           TaskRepository taskRepository,
                           BoardRepository boardRepository, BoardChildAccessService access,
                           EntityManager entityManager) {
        this.swimlaneRepository = swimlaneRepository;
        this.columnRepository = columnRepository;
        this.taskRepository = taskRepository;
        this.boardRepository = boardRepository;
        this.access = access;
        this.entityManager = entityManager;
    }

    public List<SwimlaneResponse> list(UUID boardId, UserDetails principal) {
        access.lockAndAuthorize(boardId, principal, false);
        boolean readOnly = principal != null && principal.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        return swimlaneRepository.findByBoardIdOrderByPosition(boardId).stream()
                .map(s -> SwimlaneResponse.from(s, readOnly)).toList();
    }

    @Transactional
    public SwimlaneResponse create(UUID boardId, CreateSwimlaneRequest request, UserDetails principal) {
        Board board = access.lockAndAuthorize(boardId, principal, true);
        List<Swimlane> lanes = swimlaneRepository.findForUpdate(boardId);
        Swimlane lane = swimlaneRepository.save(new Swimlane(boardId, name(request.name()),
                lanes.stream().mapToLong(Swimlane::getPosition).max().orElse(-1) + 1));
        return finish(board, lane);
    }

    @Transactional
    public SwimlaneResponse rename(UUID boardId, UUID swimlaneId, UpdateSwimlaneRequest request, UserDetails principal) {
        Board board = access.lockAndAuthorize(boardId, principal, true);
        Swimlane lane = swimlaneRepository.findByIdAndBoardIdForUpdate(swimlaneId, boardId).orElseThrow(this::notFound);
        checkVersion(lane.getVersion(), request.expectedVersion());
        lane.setName(name(request.name()));
        return finish(board, lane);
    }

    @Transactional
    public SwimlaneResponse reorder(UUID boardId, UUID swimlaneId, SwimlanePositionRequest request, UserDetails principal) {
        Board board = access.lockAndAuthorize(boardId, principal, true);
        List<Swimlane> lanes = swimlaneRepository.findForUpdate(boardId);
        Swimlane target = lanes.stream().filter(s -> s.getId().equals(swimlaneId)).findFirst().orElseThrow(this::notFound);
        checkVersion(target.getVersion(), request.expectedVersion());
        int position = Math.min(request.position(), lanes.size() - 1);
        lanes.remove(target);
        lanes.add(position, target);
        for (int i = 0; i < lanes.size(); i++) lanes.get(i).setPosition(-1L - i);
        for (int i = 0; i < lanes.size(); i++) lanes.get(i).setPosition(i);
        return finish(board, target);
    }

    @Transactional
    public void delete(UUID boardId, UUID swimlaneId, UserDetails principal) {
        Board board = access.lockAndAuthorize(boardId, principal, true);
        columnRepository.findAllForUpdate(boardId);
        Swimlane lane = swimlaneRepository.findByIdAndBoardIdForUpdate(swimlaneId, boardId).orElseThrow(this::notFound);
        List<Task> allTasks = taskRepository.findByBoardIdForUpdate(boardId);
        Set<UUID> affectedColumns = allTasks.stream()
                .filter(t -> swimlaneId.equals(t.getSwimlaneId()))
                .map(Task::getColumnId)
                .collect(java.util.stream.Collectors.toCollection(HashSet::new));
        List<Task> affected = allTasks.stream()
                .filter(t -> affectedColumns.contains(t.getColumnId())
                        && (swimlaneId.equals(t.getSwimlaneId()) || t.getSwimlaneId() == null))
                .toList();

        // The database uniqueness rule applies to the unassigned space of each
        // column. Move the whole space to temporary negative positions before
        // changing the swimlane FK; otherwise two lanes may collide at flush.
        Map<UUID, List<Task>> activeByColumn = new LinkedHashMap<>();
        affected.stream()
                .filter(t -> t.getArchivedAt() == null)
                .sorted(Comparator.comparing(Task::getColumnId).thenComparing(Task::getId))
                .forEach(t -> activeByColumn.computeIfAbsent(t.getColumnId(), ignored -> new java.util.ArrayList<>()).add(t));
        activeByColumn.values().forEach(tasks -> {
            tasks.sort(Comparator.comparingLong(Task::getPosition)
                    .thenComparing(t -> t.getSwimlaneId() == null ? "" : t.getSwimlaneId().toString())
                    .thenComparing(Task::getId));
            for (int i = 0; i < tasks.size(); i++) tasks.get(i).setPosition(-1L - i);
        });
        entityManager.flush();

        affected.stream().filter(t -> swimlaneId.equals(t.getSwimlaneId())).forEach(Task::clearSwimlane);
        activeByColumn.values().forEach(tasks -> {
            for (int i = 0; i < tasks.size(); i++) tasks.get(i).setPosition((long) i);
        });
        swimlaneRepository.delete(lane);
        entityManager.flush();
        boardRepository.findByIdForUpdate(boardId).orElseThrow(() -> KanbanException.notFound(ErrorCode.BOARD_NOT_FOUND));
        Instant updated = boardRepository.touchUpdatedAt(boardId);
        board.setUpdatedAt(updated);
    }

    private SwimlaneResponse finish(Board board, Swimlane lane) {
        entityManager.flush();
        boardRepository.findByIdForUpdate(board.getId()).orElseThrow(() -> KanbanException.notFound(ErrorCode.BOARD_NOT_FOUND));
        Instant updated = boardRepository.touchUpdatedAt(board.getId());
        board.setUpdatedAt(updated);
        return SwimlaneResponse.from(lane, false);
    }
    private static String name(String value) {
        if (value == null || value.trim().isEmpty()) {
            throw KanbanException.badRequest(ErrorCode.SWIMLANE_NAME_REQUIRED);
        }
        return value.trim();
    }

    private static void checkVersion(long actual, long expected) {
        if (expected < 0 || actual != expected) {
            throw KanbanException.conflict(ErrorCode.RESOURCE_VERSION_CONFLICT);
        }
    }
    private KanbanException notFound() { return KanbanException.notFound(ErrorCode.SWIMLANE_NOT_FOUND); }
}
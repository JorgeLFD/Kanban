package com.kanban.boards.service;

import com.kanban.boards.dto.*;
import com.kanban.boards.entity.Board;
import com.kanban.boards.entity.BoardPermission;
import com.kanban.boards.entity.Swimlane;
import com.kanban.boards.entity.Task;
import com.kanban.boards.realtime.BoardEventType;
import com.kanban.boards.repository.SwimlaneRepository;
import com.kanban.boards.repository.TaskRepository;
import com.kanban.boards.repository.SwimlaneTaskCountProjection;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;
import jakarta.persistence.EntityManager;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class SwimlaneService {
    private final SwimlaneRepository swimlaneRepository;
    private final TaskRepository taskRepository;
    private final BoardChildAccessService access;
    private final EntityManager entityManager;

    public SwimlaneService(SwimlaneRepository swimlaneRepository, TaskRepository taskRepository,
                           BoardChildAccessService access,
                           EntityManager entityManager) {
        this.swimlaneRepository = swimlaneRepository;
        this.taskRepository = taskRepository;
        this.access = access;
        this.entityManager = entityManager;
    }

    public List<SwimlaneResponse> list(UUID boardId, UserDetails principal) {
        access.authorizeRead(boardId, principal);
        boolean readOnly = access.isReadOnly(principal);
        Map<UUID, Long> counts = taskRepository.countBySwimlaneForBoard(boardId).stream()
                .collect(Collectors.toMap(SwimlaneTaskCountProjection::getSwimlaneId, SwimlaneTaskCountProjection::getTaskCount));
        return swimlaneRepository.findByBoardIdOrderByPosition(boardId).stream()
                .map(s -> SwimlaneResponse.from(s, readOnly, counts.getOrDefault(s.getId(), 0L))).toList();
    }

    @Transactional
    public SwimlaneResponse create(UUID boardId, CreateSwimlaneRequest request, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.SWIMLANE_MANAGE);
        String name = name(request.name());
        List<Swimlane> lanes = swimlaneRepository.findForBoard(boardId);
        Swimlane lane = new Swimlane(boardId, name, lanes.size());
        place(lanes, lane, request.position() == null ? lanes.size() : request.position());
        lane = swimlaneRepository.save(lane);
        access.finishWrite(board, BoardEventType.SWIMLANE_CREATED, lane.getId(), lane::getVersion, principal);
        return SwimlaneResponse.from(lane, false, taskRepository.countBySwimlaneId(lane.getId()));
    }

    @Transactional
    public SwimlaneResponse rename(UUID boardId, UUID swimlaneId, UpdateSwimlaneRequest request, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.SWIMLANE_MANAGE);
        Swimlane lane = swimlaneRepository.findByIdAndBoardId(swimlaneId, boardId).orElseThrow(this::notFound);
        checkVersion(lane.getVersion(), request.expectedVersion());
        lane.setName(name(request.name()));
        access.finishWrite(board, BoardEventType.SWIMLANE_UPDATED, lane.getId(), lane::getVersion, principal);
        return SwimlaneResponse.from(lane, false, taskRepository.countBySwimlaneId(lane.getId()));
    }

    @Transactional
    public SwimlaneResponse reorder(UUID boardId, UUID swimlaneId, SwimlanePositionRequest request, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.SWIMLANE_MANAGE);
        List<Swimlane> lanes = swimlaneRepository.findForBoard(boardId);
        Swimlane target = lanes.stream().filter(s -> s.getId().equals(swimlaneId)).findFirst().orElseThrow(this::notFound);
        checkVersion(target.getVersion(), request.expectedVersion());
        place(lanes, target, request.position());
        access.finishWrite(board, BoardEventType.SWIMLANE_REORDERED, target.getId(), target::getVersion, principal);
        return SwimlaneResponse.from(target, false, taskRepository.countBySwimlaneId(target.getId()));
    }

    @Transactional
    public void delete(UUID boardId, UUID swimlaneId, long expectedTaskCount, UserDetails principal) {
        if (expectedTaskCount < 0) throw KanbanException.badRequest(ErrorCode.VALIDATION_ERROR);
        Board board = access.lockForWrite(boardId, principal, BoardPermission.SWIMLANE_DELETE);
        Swimlane lane = swimlaneRepository.findByIdAndBoardId(swimlaneId, boardId).orElseThrow(this::notFound);
        List<Task> allTasks = taskRepository.findByBoardIdOrderByColumnIdAscPositionAscIdAsc(boardId);
        long laneCount = allTasks.stream().filter(t -> swimlaneId.equals(t.getSwimlaneId())).count();
        if (laneCount != expectedTaskCount) throw KanbanException.conflict(ErrorCode.RESOURCE_VERSION_CONFLICT);
        Set<UUID> affectedColumns = allTasks.stream()
                .filter(t -> swimlaneId.equals(t.getSwimlaneId()))
                .map(Task::getColumnId)
                .collect(java.util.stream.Collectors.toCollection(HashSet::new));
        List<Task> affected = allTasks.stream()
                .filter(t -> affectedColumns.contains(t.getColumnId())
                        && (swimlaneId.equals(t.getSwimlaneId()) || t.getSwimlaneId() == null))
                .toList();

        Map<UUID, List<Task>> activeByColumn = new LinkedHashMap<>();
        affected.stream().filter(t -> t.getArchivedAt() == null)
                .forEach(t -> activeByColumn.computeIfAbsent(t.getColumnId(), ignored -> new ArrayList<>()).add(t));
        activeByColumn.values().forEach(tasks -> {
            List<Task> prefix = tasks.stream().filter(t -> t.getSwimlaneId() == null)
                    .sorted(Comparator.comparing(Task::getPosition).thenComparing(Task::getId)).toList();
            List<Task> suffix = tasks.stream().filter(t -> swimlaneId.equals(t.getSwimlaneId()))
                    .sorted(Comparator.comparing(Task::getPosition).thenComparing(Task::getId)).toList();
            List<Task> ordered = new ArrayList<>(prefix);
            ordered.addAll(suffix);
            tasks.clear();
            tasks.addAll(ordered);
            for (int i = 0; i < tasks.size(); i++) tasks.get(i).setPosition(-1L - i);
        });
        entityManager.flush();

        affected.stream().filter(t -> swimlaneId.equals(t.getSwimlaneId())).forEach(Task::clearSwimlane);
        activeByColumn.values().forEach(tasks -> {
            for (int i = 0; i < tasks.size(); i++) tasks.get(i).setPosition((long) i);
        });
        swimlaneRepository.delete(lane);
        entityManager.flush();
        List<Swimlane> remaining = swimlaneRepository.findForBoard(boardId).stream()
                .sorted(Comparator.comparing(Swimlane::getPosition).thenComparing(Swimlane::getId)).toList();
        for (int i = 0; i < remaining.size(); i++) remaining.get(i).setPosition(i);
        access.finishWrite(board, BoardEventType.SWIMLANE_DELETED, swimlaneId, null, principal);
    }

    /**
     * Coloca {@code target} en el hueco {@code position} de los swimlanes (limitado al final) y los renumera desde 0,
     * sin huecos. Sirve para reordenar un swimlane existente y para insertar uno nuevo.
     */
    private static void place(List<Swimlane> lanes, Swimlane target, int position) {
        lanes.remove(target);
        lanes.add(Math.min(position, lanes.size()), target);
        for (int i = 0; i < lanes.size(); i++) lanes.get(i).setPosition(-1L - i);
        for (int i = 0; i < lanes.size(); i++) lanes.get(i).setPosition(i);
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
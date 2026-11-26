package com.kanban.boards.service;

import com.kanban.boards.dto.CreateTaskRequest;
import com.kanban.boards.dto.MoveTaskRequest;
import com.kanban.boards.dto.TaskMutationResponse;
import com.kanban.boards.dto.TaskResponse;
import com.kanban.boards.dto.UpdateTaskRequest;
import com.kanban.boards.entity.ArchiveOrigin;
import com.kanban.boards.entity.Board;
import com.kanban.boards.entity.BoardColumn;
import com.kanban.boards.entity.Task;
import com.kanban.boards.entity.WipMode;
import com.kanban.boards.repository.TaskReadProjection;
import com.kanban.boards.repository.TaskRepository;
import com.kanban.boards.repository.BoardColumnRepository;
import com.kanban.boards.repository.SwimlaneRepository;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class TaskService {
    static final int MAX_CODE_LENGTH = 64;
    static final int MAX_TITLE_LENGTH = 255;

    private final TaskRepository taskRepository;
    private final BoardChildAccessService access;
    private final BoardColumnRepository columns;
    private final SwimlaneRepository swimlanes;
    private final EntityManager entityManager;

    public TaskService(TaskRepository taskRepository, BoardChildAccessService access,
                       BoardColumnRepository columns, SwimlaneRepository swimlanes, EntityManager entityManager) {
        this.taskRepository = taskRepository;
        this.access = access;
        this.columns = columns;
        this.swimlanes = swimlanes;
        this.entityManager = entityManager;
    }

    public List<TaskResponse> list(UUID boardId, String q, UUID columnId, UUID swimlaneId,
                                   boolean unassigned, boolean archived, UserDetails principal) {
        access.authorizeRead(boardId, principal);
        validateFilters(boardId, columnId, swimlaneId, unassigned);
        return taskRepository.findForRead(boardId, null, columnId, swimlaneId, unassigned,
                        normalizeQuery(q), archived).stream().map(TaskService::response).toList();
    }

    public TaskResponse get(UUID boardId, UUID taskId, boolean archived, UserDetails principal) {
        access.authorizeRead(boardId, principal);
        return taskRepository.findForRead(boardId, taskId, null, null, false, null, archived).stream()
                .findFirst().map(TaskService::response).orElseThrow(this::taskNotFound);
    }

    // ------------------------------------------------------------------ escrituras
    // ADR-001 D1: cada escritura empieza con lockForWrite (board_coordination FOR UPDATE)
    // y despues no toma locks de fila.

    /** Rev18 §6.2 y §8.1: alta al final del grupo (columna, swimlane). */
    @Transactional
    public TaskMutationResponse create(UUID boardId, CreateTaskRequest request, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal);
        String code = code(request.code());
        String title = title(request.title());
        BoardColumn column = activeColumn(boardId, request.columnId());
        requireSwimlane(boardId, request.swimlaneId());
        if (taskRepository.existsActiveCode(boardId, code)) {
            throw KanbanException.conflict(ErrorCode.TASK_CODE_ALREADY_EXISTS);
        }
        boolean wipWarning = checkWip(column, taskRepository.countByColumnIdAndArchivedAtIsNull(column.getId()) + 1);
        long position = activeGroup(column.getId(), request.swimlaneId()).size();
        Task task = taskRepository.save(new Task(boardId, column.getId(), request.swimlaneId(), code, title, position));
        access.finishWrite(board);
        return TaskMutationResponse.of(TaskResponse.from(task), wipWarning);
    }

    /** Rev18 §6.3 y §8.2: solo codigo y titulo; no cambia ubicacion ni posicion. */
    @Transactional
    public TaskMutationResponse update(UUID boardId, UUID taskId, UpdateTaskRequest request, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal);
        Task task = activeTask(boardId, taskId, request.expectedVersion());
        String code = code(request.code());
        String title = title(request.title());
        if (taskRepository.existsActiveCodeExcluding(boardId, code, taskId)) {
            throw KanbanException.conflict(ErrorCode.TASK_CODE_ALREADY_EXISTS);
        }
        task.setCode(code);
        task.setTitle(title);
        access.finishWrite(board);
        return TaskMutationResponse.of(TaskResponse.from(task), false);
    }

    /**
     * Rev18 §6.4 y §8.3: mueve a otro grupo o reordena dentro del mismo. El WIP solo se aplica si cambia la columna.
     * ADR-001 D2: las vecinas renumeradas no cambian de version; la tarea movida sube exactamente una.
     */
    @Transactional
    public TaskMutationResponse move(UUID boardId, UUID taskId, MoveTaskRequest request, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal);
        Task task = activeTask(boardId, taskId, request.expectedVersion());
        BoardColumn target = activeColumn(boardId, request.columnId());
        requireSwimlane(boardId, request.swimlaneId());
        boolean columnChanges = !task.getColumnId().equals(target.getId());
        boolean sameGroup = !columnChanges && Objects.equals(task.getSwimlaneId(), request.swimlaneId());
        boolean wipWarning = columnChanges
                && checkWip(target, taskRepository.countByColumnIdAndArchivedAtIsNull(target.getId()) + 1);

        List<Task> source = activeGroup(task.getColumnId(), task.getSwimlaneId());
        int originalIndex = source.indexOf(task);
        source.remove(task);
        List<Task> destination = sameGroup ? source : activeGroup(target.getId(), request.swimlaneId());
        int index = Math.min(request.position(), destination.size());
        if (sameGroup && index == originalIndex) {
            // Sin cambios: no se toca la version para no provocar conflictos falsos en otros clientes.
            return TaskMutationResponse.of(TaskResponse.from(task), false);
        }
        destination.add(index, task);

        if (sameGroup) {
            // ADR-001 D2: solo cambia position, que esta excluida del bloqueo optimista, asi que se fuerza el
            // incremento. Tiene que ir antes del primer flush: si la entidad ya se escribio en esta transaccion,
            // Hibernate considera que su lock es suficiente y no incrementa nada (comprobado en cv08).
            entityManager.lock(task, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        }
        Set<Task> affected = new LinkedHashSet<>(source);
        affected.addAll(destination);
        releasePositions(affected);
        if (!sameGroup) {
            task.setColumnId(target.getId());
            task.setSwimlaneId(request.swimlaneId());
        }
        normalize(source);
        if (!sameGroup) normalize(destination);
        access.finishWrite(board);
        return TaskMutationResponse.of(TaskResponse.from(task), wipWarning);
    }

    /** Rev18 §8.5: guarda la posicion logica, retira la tarea y normaliza el grupo restante. */
    @Transactional
    public TaskMutationResponse archive(UUID boardId, UUID taskId, long expectedVersion, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal);
        Task task = activeTask(boardId, taskId, expectedVersion);
        List<Task> group = activeGroup(task.getColumnId(), task.getSwimlaneId());
        task.setArchivedPosition(task.getPosition());
        releasePositions(group);
        group.remove(task);
        task.setArchivedAt(Instant.now());
        task.setArchiveOrigin(ArchiveOrigin.INDIVIDUAL);
        task.setPosition(null);
        normalize(group);
        access.finishWrite(board);
        return TaskMutationResponse.of(TaskResponse.from(task), false);
    }

    /**
     * Rev18 §7.2: ux_task_active_position se comprueba fila a fila y Hibernate no garantiza el orden de los UPDATE,
     * asi que antes de renumerar se liberan las posiciones con valores negativos unicos y se hace flush.
     */
    private void releasePositions(Iterable<Task> tasks) {
        List<Task> ordered = new ArrayList<>();
        tasks.forEach(ordered::add);
        ordered.sort(Comparator.comparing(Task::getId));
        for (int i = 0; i < ordered.size(); i++) ordered.get(i).setPosition(-1L - i);
        entityManager.flush();
    }

    private static void normalize(List<Task> group) {
        for (int i = 0; i < group.size(); i++) group.get(i).setPosition((long) i);
    }

    private List<Task> activeGroup(UUID columnId, UUID swimlaneId) {
        return new ArrayList<>(swimlaneId == null
                ? taskRepository.findActiveUnassignedGroup(columnId)
                : taskRepository.findActiveGroup(columnId, swimlaneId));
    }

    /** ADR-001 D3: inexistente, de otro tablero o archivada responde TASK_NOT_FOUND; despues se compara la version. */
    private Task activeTask(UUID boardId, UUID taskId, long expectedVersion) {
        Task task = taskRepository.findByIdAndBoardId(taskId, boardId)
                .filter(t -> t.getArchivedAt() == null)
                .orElseThrow(this::taskNotFound);
        if (expectedVersion < 0 || task.getVersion() != expectedVersion) {
            throw KanbanException.conflict(ErrorCode.RESOURCE_VERSION_CONFLICT);
        }
        return task;
    }

    private BoardColumn activeColumn(UUID boardId, UUID columnId) {
        BoardColumn column = columns.findByIdAndBoardId(columnId, boardId)
                .orElseThrow(() -> KanbanException.notFound(ErrorCode.COLUMN_NOT_FOUND));
        if (column.getArchivedAt() != null) throw KanbanException.conflict(ErrorCode.COLUMN_ARCHIVED);
        return column;
    }

    private void requireSwimlane(UUID boardId, UUID swimlaneId) {
        if (swimlaneId != null && !swimlanes.existsByIdAndBoardId(swimlaneId, boardId)) {
            throw KanbanException.notFound(ErrorCode.SWIMLANE_NOT_FOUND);
        }
    }

    /** Rev18 §10: STRICT rechaza si se supera el limite; FLEXIBLE lo permite y avisa. */
    private static boolean checkWip(BoardColumn column, long resultingCount) {
        if (column.getWipLimit() == null || resultingCount <= column.getWipLimit()) return false;
        if (column.getWipMode() == WipMode.STRICT) throw KanbanException.conflict(ErrorCode.WIP_LIMIT_EXCEEDED);
        return true;
    }

    /** Especificacion §7.2: texto libre recortado, maximo 64 caracteres. */
    private static String code(String value) {
        return trimmed(value, MAX_CODE_LENGTH);
    }

    /** Especificacion §7.3: obligatorio, recortado, maximo 255 caracteres. */
    private static String title(String value) {
        return trimmed(value, MAX_TITLE_LENGTH);
    }

    private static String trimmed(String value, int maxLength) {
        String result = value == null ? "" : value.trim();
        if (result.isEmpty() || result.length() > maxLength) throw KanbanException.badRequest(ErrorCode.VALIDATION_ERROR);
        return result;
    }

    // ------------------------------------------------------------------ comunes

    private void validateFilters(UUID boardId, UUID columnId, UUID swimlaneId, boolean unassigned) {
        if (unassigned && swimlaneId != null) {
            throw KanbanException.badRequest(ErrorCode.VALIDATION_ERROR);
        }
        if (columnId != null && !columns.existsByIdAndBoardId(columnId, boardId)) {
            throw KanbanException.notFound(ErrorCode.COLUMN_NOT_FOUND);
        }
        if (swimlaneId != null && !swimlanes.existsByIdAndBoardId(swimlaneId, boardId)) {
            throw KanbanException.notFound(ErrorCode.SWIMLANE_NOT_FOUND);
        }
    }

    private static String normalizeQuery(String q) {
        return q == null || q.isBlank() ? null : q.trim();
    }

    private KanbanException taskNotFound() {
        return KanbanException.notFound(ErrorCode.TASK_NOT_FOUND);
    }

    private static TaskResponse response(TaskReadProjection task) {
        return new TaskResponse(task.getId(), task.getBoardId(), task.getColumnId(), task.getSwimlaneId(),
                task.getCode(), task.getTitle(), task.getPosition(), task.getArchivedAt() != null,
                task.getArchivedAt(), task.getArchiveOrigin() == null ? null : ArchiveOrigin.valueOf(task.getArchiveOrigin()),
                task.getCreatedAt(), task.getUpdatedAt(),
                task.getVersion());
    }
}

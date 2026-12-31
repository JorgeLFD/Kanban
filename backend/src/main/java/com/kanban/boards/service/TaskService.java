package com.kanban.boards.service;

import com.kanban.boards.dto.AssigneeResponse;
import com.kanban.boards.dto.CreateTaskRequest;
import com.kanban.boards.dto.MoveTaskRequest;
import com.kanban.boards.dto.TaskDetailResponse;
import com.kanban.boards.dto.TaskMutationResponse;
import com.kanban.boards.dto.TaskResponse;
import com.kanban.boards.dto.UpdateTaskColorRequest;
import com.kanban.boards.dto.UpdateTaskDeadlineRequest;
import com.kanban.boards.dto.UpdateTaskDueNoteRequest;
import com.kanban.boards.dto.UpdateTaskPriorityRequest;
import com.kanban.boards.dto.UpdateTaskRequest;
import com.kanban.boards.entity.ArchiveOrigin;
import com.kanban.boards.entity.Board;
import com.kanban.boards.entity.BoardPermission;
import com.kanban.boards.entity.BoardColumn;
import com.kanban.boards.entity.BoardMember;
import com.kanban.boards.entity.Task;
import com.kanban.boards.entity.TaskColor;
import com.kanban.boards.entity.TaskPriority;
import com.kanban.boards.entity.WipMode;
import com.kanban.boards.realtime.BoardEventType;
import com.kanban.boards.repository.BoardMemberRepository;
import com.kanban.boards.repository.TaskAssigneeRepository;
import com.kanban.boards.repository.TaskCommentRepository;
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
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

@Service
@Transactional(readOnly = true)
public class TaskService {
    static final int MAX_CODE_LENGTH = 64;
    static final int MAX_TITLE_LENGTH = 255;
    /** Especificación del Hito 3, §7: nota de la fecha límite, como mucho 100 caracteres. */
    static final int MAX_DUE_NOTE_LENGTH = 100;
    /** Especificación del Hito 3, §8: hasta 10 responsables por tarea. */
    static final int MAX_ASSIGNEES = 10;

    private final TaskRepository taskRepository;
    private final BoardChildAccessService access;
    private final BoardColumnRepository columns;
    private final SwimlaneRepository swimlanes;
    private final EntityManager entityManager;
    private final TaskDescriptionSanitizer sanitizer;
    private final TaskCommentRepository comments;
    private final TaskAssigneeRepository assignees;
    private final BoardMemberRepository members;

    public TaskService(TaskRepository taskRepository, BoardChildAccessService access,
                       BoardColumnRepository columns, SwimlaneRepository swimlanes, EntityManager entityManager,
                       TaskDescriptionSanitizer sanitizer, TaskCommentRepository comments,
                       TaskAssigneeRepository assignees, BoardMemberRepository members) {
        this.taskRepository = taskRepository;
        this.access = access;
        this.columns = columns;
        this.swimlanes = swimlanes;
        this.entityManager = entityManager;
        this.sanitizer = sanitizer;
        this.comments = comments;
        this.assignees = assignees;
        this.members = members;
    }

    /** Dato de la tarea que cambia un {@code TASK_UPDATED} ({@code payload.field}, diseño del Hito 3, §6). */
    public enum TaskField { TITLE, DESCRIPTION, COLOR, PRIORITY, DEADLINE, ASSIGNEES }

    public List<TaskResponse> list(UUID boardId, String q, UUID columnId, UUID swimlaneId,
                                   boolean unassigned, boolean archived, UserDetails principal) {
        access.authorizeRead(boardId, principal);
        validateFilters(boardId, columnId, swimlaneId, unassigned);
        Map<UUID, Long> commentCounts = commentCounts(boardId);
        Map<UUID, List<AssigneeResponse>> assigned = assignees.findForBoard(boardId);
        return taskRepository.findForRead(boardId, null, columnId, swimlaneId, unassigned,
                        normalizeQuery(q), archived).stream()
                .map(t -> response(t, commentCounts.getOrDefault(t.getId(), 0L), assigned.getOrDefault(t.getId(), List.of())))
                .toList();
    }

    /** Una tarea con su descripcion (diseño del Hito 3, §2.5). */
    public TaskDetailResponse get(UUID boardId, UUID taskId, boolean archived, UserDetails principal) {
        access.authorizeRead(boardId, principal);
        return taskRepository.findForRead(boardId, taskId, null, null, false, null, archived).stream()
                .findFirst().map(t -> new TaskDetailResponse(
                        response(t, comments.countByTaskId(t.getId()), assignees.findForTask(t.getId())), t.getDescription()))
                .orElseThrow(this::taskNotFound);
    }

    // ------------------------------------------------------------------ escrituras
    // ADR-001 D1: cada escritura empieza con lockForWrite (board_coordination FOR UPDATE)
    // y despues no toma locks de fila.

    /** Rev18 §6.2 y §8.1: alta al final del grupo (columna, swimlane). */
    @Transactional
    public TaskMutationResponse create(UUID boardId, CreateTaskRequest request, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.TASK_EDIT);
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
        access.finishWrite(board, BoardEventType.TASK_CREATED, task.getId(), task::getVersion, principal);
        return TaskMutationResponse.of(response(task), wipWarning);
    }

    /**
     * Rev18 §6.3 y §8.2: solo codigo y titulo; no cambia ubicacion ni posicion. Hito 3 §3.1: la version esperada es la
     * de codigo y titulo, asi que mover la tarea o cambiar otro dato no hace chocar a quien guarda el titulo. Guardar lo
     * mismo que ya habia no sube nada ni avisa.
     */
    @Transactional
    public TaskMutationResponse update(UUID boardId, UUID taskId, UpdateTaskRequest request, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.TASK_EDIT);
        Task task = activeTask(boardId, taskId);
        checkDataVersion(task.getTitleVersion(), request.expectedVersion());
        String code = code(request.code());
        String title = title(request.title());
        if (taskRepository.existsActiveCodeExcluding(boardId, code, taskId)) {
            throw KanbanException.conflict(ErrorCode.TASK_CODE_ALREADY_EXISTS);
        }
        if (task.changeCodeAndTitle(code, title)) {
            finishDataWrite(board, task, TaskField.TITLE, task::getTitleVersion, principal);
        }
        return TaskMutationResponse.of(response(task), false);
    }

    /**
     * Hito 3 §4 y §8.1: la descripcion entera, limpia en el servidor. Choca (409) si otro la cambio desde que se empezo
     * a editar; cambiar otro dato de la tarea no.
     */
    @Transactional
    public TaskDetailResponse updateDescription(UUID boardId, UUID taskId, long expectedVersion, String html,
                                                UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.TASK_EDIT);
        Task task = activeTask(boardId, taskId);
        String clean = sanitizer.sanitize(html);
        checkDataVersion(task.getDescriptionVersion(), expectedVersion);
        if (task.changeDescription(clean)) {
            finishDataWrite(board, task, TaskField.DESCRIPTION, task::getDescriptionVersion, principal);
        }
        return detail(task);
    }

    /** Hito 3 §5: se guarda al elegir y sin version; queda lo ultimo que llega. */
    @Transactional
    public TaskDetailResponse updateColor(UUID boardId, UUID taskId, UpdateTaskColorRequest request, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.TASK_EDIT);
        Task task = activeTask(boardId, taskId);
        if (task.changeColor(request.parsed())) {
            // El color no tiene version propia: el aviso lleva la del sitio, que no cambia.
            finishDataWrite(board, task, TaskField.COLOR, task::getVersion, principal);
        }
        return detail(task);
    }

    /** Hito 3 §6: se guarda al elegir y sin version; queda lo ultimo que llega. */
    @Transactional
    public TaskDetailResponse updatePriority(UUID boardId, UUID taskId, UpdateTaskPriorityRequest request,
                                             UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.TASK_EDIT);
        Task task = activeTask(boardId, taskId);
        if (task.changePriority(request.parsed())) {
            // Como el color, la prioridad no tiene version propia: el aviso lleva la del sitio, que no cambia.
            finishDataWrite(board, task, TaskField.PRIORITY, task::getVersion, principal);
        }
        return detail(task);
    }

    /**
     * Hito 3 §7 y diseño §3.1: la fecha (con o sin hora) se guarda al elegirla y sin version, asi que no choca nunca,
     * pero sube la de la fecha limite: quien estaba escribiendo la nota choca al guardarla. Conserva la nota.
     */
    @Transactional
    public TaskDetailResponse updateDeadline(UUID boardId, UUID taskId, UpdateTaskDeadlineRequest request,
                                             UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.TASK_EDIT);
        Task task = activeTask(boardId, taskId);
        request.validate();
        if (task.changeDeadline(request.date(), request.at())) {
            finishDataWrite(board, task, TaskField.DEADLINE, task::getDeadlineVersion, principal);
        }
        return detail(task);
    }

    /** Hito 3 §7: quitar la fecha quita tambien la hora y la nota. Sin version, como elegirla. */
    @Transactional
    public TaskDetailResponse clearDeadline(UUID boardId, UUID taskId, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.TASK_EDIT);
        Task task = activeTask(boardId, taskId);
        if (task.clearDeadline()) {
            finishDataWrite(board, task, TaskField.DEADLINE, task::getDeadlineVersion, principal);
        }
        return detail(task);
    }

    /**
     * Hito 3 §7 y diseño §3.1: la nota se escribe y tiene su «Guardar», asi que comprueba la version de la fecha limite:
     * choca (409) si otro cambio la fecha, la hora o la nota desde que se empezo a escribir. Sin fecha, 400.
     */
    @Transactional
    public TaskDetailResponse updateDueNote(UUID boardId, UUID taskId, UpdateTaskDueNoteRequest request,
                                            UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.TASK_EDIT);
        Task task = activeTask(boardId, taskId);
        String note = dueNote(request.note());
        checkDataVersion(task.getDeadlineVersion(), request.expectedVersion());
        if (note != null && !task.hasDeadline()) throw KanbanException.badRequest(ErrorCode.VALIDATION_ERROR);
        if (task.changeDueNote(note)) {
            finishDataWrite(board, task, TaskField.DEADLINE, task::getDeadlineVersion, principal);
        }
        return detail(task);
    }

    /**
     * Hito 3 §8 y diseño §4: asigna a un miembro del tablero; repetirlo no cambia nada ni avisa. Sin version: dos
     * personas que asignan a la vez a gente distinta no se pisan (diseño §3.1). Orden, tras la puerta y la tarea
     * activa: miembro (404), ya asignado (nada), desactivado (409) y limite de 10 (409).
     */
    @Transactional
    public TaskDetailResponse assign(UUID boardId, UUID taskId, UUID userId, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.TASK_EDIT);
        Task task = activeTask(boardId, taskId);
        BoardMember member = members.findWithUser(boardId, userId)
                .orElseThrow(() -> KanbanException.notFound(ErrorCode.MEMBER_NOT_FOUND));
        if (!assignees.isAssigned(taskId, userId)) {
            // Uno ya asignado que despues se desactiva se queda (§8); asignar de nuevo a un desactivado, no.
            if (!member.getUser().isActive()) throw KanbanException.conflict(ErrorCode.MEMBER_INACTIVE);
            if (assignees.countForTask(taskId) >= MAX_ASSIGNEES) {
                throw KanbanException.conflict(ErrorCode.TASK_ASSIGNEE_LIMIT);
            }
            assignees.assign(taskId, boardId, userId);
            // Los responsables no tienen version propia: el aviso lleva la del sitio, que no cambia.
            finishDataWrite(board, task, TaskField.ASSIGNEES, task::getVersion, principal);
        }
        return detail(task);
    }

    /** Hito 3 §8: quita a un responsable. Quitar a quien no esta no es un error, ni cambia nada ni avisa. */
    @Transactional
    public TaskDetailResponse unassign(UUID boardId, UUID taskId, UUID userId, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.TASK_EDIT);
        Task task = activeTask(boardId, taskId);
        if (assignees.unassign(taskId, userId)) {
            finishDataWrite(board, task, TaskField.ASSIGNEES, task::getVersion, principal);
        }
        return detail(task);
    }

    /** Aviso {@code TASK_UPDATED} con el dato que cambio (diseño del Hito 3, §6). */
    private void finishDataWrite(Board board, Task task, TaskField field, LongSupplier version, UserDetails principal) {
        access.finishWrite(board, BoardEventType.TASK_UPDATED, task.getId(), version, principal,
                Map.of("field", field.name()));
    }

    /**
     * Rev18 §6.4 y §8.3: mueve a otro grupo o reordena dentro del mismo. El WIP solo se aplica si cambia la columna.
     * ADR-001 D2: las vecinas renumeradas no cambian de version; la tarea movida sube exactamente una.
     */
    @Transactional
    public TaskMutationResponse move(UUID boardId, UUID taskId, MoveTaskRequest request, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.TASK_MOVE);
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
            return TaskMutationResponse.of(response(task), false);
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
        access.finishWrite(board, sameGroup ? BoardEventType.TASK_REORDERED : BoardEventType.TASK_MOVED,
                task.getId(), task::getVersion, principal);
        return TaskMutationResponse.of(response(task), wipWarning);
    }

    /** Rev18 §8.5: guarda la posicion logica, retira la tarea y normaliza el grupo restante. */
    @Transactional
    public TaskMutationResponse archive(UUID boardId, UUID taskId, long expectedVersion, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.TASK_ARCHIVE);
        Task task = activeTask(boardId, taskId, expectedVersion);
        List<Task> group = activeGroup(task.getColumnId(), task.getSwimlaneId());
        // archived_position cuenta para @Version: se asigna despues del flush de releasePositions, junto al resto
        // de cambios, para que archivar suba la version una sola vez (comprobado en rd00).
        Long archivedPosition = task.getPosition();
        releasePositions(group);
        group.remove(task);
        task.setArchivedPosition(archivedPosition);
        task.setArchivedAt(Instant.now());
        task.setArchiveOrigin(ArchiveOrigin.INDIVIDUAL);
        task.setPosition(null);
        normalize(group);
        access.finishWrite(board, BoardEventType.TASK_ARCHIVED, task.getId(), task::getVersion, principal);
        return TaskMutationResponse.of(response(task), false);
    }

    /**
     * Rev18 §9: vuelve a su columna si esta activa; si no, a la primera columna activa del tablero, al final del grupo.
     * Una tarea archivada por su columna no se restaura sola mientras la columna siga archivada (especificacion §4.2).
     */
    @Transactional
    public TaskMutationResponse restore(UUID boardId, UUID taskId, long expectedVersion, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.TASK_ARCHIVE);
        Task task = archivedTask(boardId, taskId, expectedVersion);
        BoardColumn original = columns.findByIdAndBoardId(task.getColumnId(), boardId)
                .orElseThrow(() -> KanbanException.notFound(ErrorCode.COLUMN_NOT_FOUND));
        BoardColumn target = original;
        if (original.getArchivedAt() != null) {
            if (task.getArchiveOrigin() == ArchiveOrigin.COLUMN) {
                throw KanbanException.conflict(ErrorCode.COLUMN_ARCHIVED);
            }
            target = columns.findByBoardIdAndArchivedAtIsNullOrderByPositionAscIdAsc(boardId).stream().findFirst()
                    .orElseThrow(() -> KanbanException.conflict(ErrorCode.INVALID_OPERATION));
        }
        boolean alternative = target != original;
        // Un swimlane eliminado ya deja sus tareas archivadas en null (SwimlaneService.delete); esto es defensivo.
        UUID swimlaneId = task.getSwimlaneId() != null && swimlanes.existsByIdAndBoardId(task.getSwimlaneId(), boardId)
                ? task.getSwimlaneId() : null;
        if (taskRepository.existsActiveCode(boardId, task.getCode())) {
            throw KanbanException.conflict(ErrorCode.TASK_CODE_ALREADY_EXISTS);
        }
        boolean wipWarning = checkWip(target, taskRepository.countByColumnIdAndArchivedAtIsNull(target.getId()) + 1);

        List<Task> group = activeGroup(target.getId(), swimlaneId);
        // §9.2: en su grupo original vuelve a su indice (limitado al tamano actual); en una alternativa, al final.
        // Tras eliminar su swimlane, el grupo es «Sin asignar» y se aplica el mismo limite: es la aproximacion mas
        // cercana, porque ya no se distingue de una tarea que siempre estuvo sin asignar.
        int index = alternative || task.getArchivedPosition() == null
                ? group.size() : (int) Math.min(task.getArchivedPosition(), group.size());
        releasePositions(group);
        group.add(index, task);
        task.setColumnId(target.getId());
        task.setSwimlaneId(swimlaneId);
        task.setArchivedAt(null);
        task.setArchiveOrigin(null);
        task.setArchivedPosition(null);
        normalize(group);
        access.finishWrite(board, BoardEventType.TASK_RESTORED, task.getId(), task::getVersion, principal);
        return TaskMutationResponse.restored(response(task), wipWarning, alternative ? target.getId() : null);
    }

    /** Rev18 §8.7: borrado definitivo de una tarea activa o archivada. Si estaba activa, se renumera su grupo. */
    @Transactional
    public void delete(UUID boardId, UUID taskId, long expectedVersion, UserDetails principal) {
        Board board = access.lockForWrite(boardId, principal, BoardPermission.TASK_DELETE);
        Task task = taskRepository.findByIdAndBoardId(taskId, boardId).orElseThrow(this::taskNotFound);
        checkVersion(task, expectedVersion);
        if (task.getArchivedAt() == null) {
            List<Task> group = activeGroup(task.getColumnId(), task.getSwimlaneId());
            releasePositions(group);
            group.remove(task);
            normalize(group);
        }
        // Hibernate ejecuta los UPDATE antes que los DELETE; la tarea borrada conserva hasta entonces una posicion
        // negativa unica, asi que no choca con la renumeracion.
        taskRepository.delete(task);
        access.finishWrite(board, BoardEventType.TASK_DELETED, taskId, null, principal);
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
        Task task = activeTask(boardId, taskId);
        checkVersion(task, expectedVersion);
        return task;
    }

    /** Como {@link #activeTask(UUID, UUID, long)}, sin mirar la version del sitio: para cambiar los datos (Hito 3 §3). */
    private Task activeTask(UUID boardId, UUID taskId) {
        return taskRepository.findByIdAndBoardId(taskId, boardId)
                .filter(t -> t.getArchivedAt() == null)
                .orElseThrow(this::taskNotFound);
    }

    /** Version de un dato de la tarea (codigo y titulo, descripcion): si no coincide, otro lo cambio antes. */
    private static void checkDataVersion(long current, long expectedVersion) {
        if (expectedVersion < 0 || current != expectedVersion) {
            throw KanbanException.conflict(ErrorCode.RESOURCE_VERSION_CONFLICT);
        }
    }

    /** Como {@link #activeTask}, pero para tareas archivadas (una activa responde TASK_NOT_FOUND). */
    private Task archivedTask(UUID boardId, UUID taskId, long expectedVersion) {
        Task task = taskRepository.findByIdAndBoardId(taskId, boardId)
                .filter(t -> t.getArchivedAt() != null)
                .orElseThrow(this::taskNotFound);
        checkVersion(task, expectedVersion);
        return task;
    }

    private static void checkVersion(Task task, long expectedVersion) {
        if (expectedVersion < 0 || task.getVersion() != expectedVersion) {
            throw KanbanException.conflict(ErrorCode.RESOURCE_VERSION_CONFLICT);
        }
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

    /** Especificacion del Hito 3, §7: opcional, recortada, maximo 100 caracteres; vacia = sin nota. */
    private static String dueNote(String value) {
        String result = value == null ? "" : value.trim();
        if (result.length() > MAX_DUE_NOTE_LENGTH) throw KanbanException.badRequest(ErrorCode.VALIDATION_ERROR);
        return result.isEmpty() ? null : result;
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

    /** Hito 3, unidad 3-4: recuento de comentarios de cada tarea del tablero, en una consulta (diseño §2.5). */
    private Map<UUID, Long> commentCounts(UUID boardId) {
        Map<UUID, Long> counts = new HashMap<>();
        comments.countByTaskForBoard(boardId).forEach(c -> counts.put(c.getTaskId(), c.getCount()));
        return counts;
    }

    /** La tarea tal como la recibe la pantalla, con su número de comentarios y sus responsables. */
    private TaskResponse response(Task task) {
        return TaskResponse.from(task, comments.countByTaskId(task.getId()), assignees.findForTask(task.getId()));
    }

    private TaskDetailResponse detail(Task task) {
        return TaskDetailResponse.from(task, comments.countByTaskId(task.getId()), assignees.findForTask(task.getId()));
    }

    private KanbanException taskNotFound() {
        return KanbanException.notFound(ErrorCode.TASK_NOT_FOUND);
    }

    private static TaskResponse response(TaskReadProjection task, long commentCount, List<AssigneeResponse> assigned) {
        return new TaskResponse(task.getId(), task.getBoardId(), task.getColumnId(), task.getSwimlaneId(),
                task.getCode(), task.getTitle(), task.getPosition(), task.getArchivedAt() != null,
                task.getArchivedAt(), task.getArchiveOrigin() == null ? null : ArchiveOrigin.valueOf(task.getArchiveOrigin()),
                task.getCreatedAt(), task.getUpdatedAt(),
                task.getVersion(), task.getTitleVersion(), task.getDescriptionVersion(),
                task.getColor() == null ? null : TaskColor.valueOf(task.getColor()),
                TaskPriority.valueOf(task.getPriority()), task.getDueDate(), task.getDueAt(), task.getDueNote(),
                task.getDeadlineVersion(), commentCount, assigned);
    }
}

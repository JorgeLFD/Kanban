package com.kanban.boards.service;

import com.kanban.boards.dto.CommentResponse;
import com.kanban.boards.entity.BoardPermission;
import com.kanban.boards.entity.Task;
import com.kanban.boards.entity.TaskComment;
import com.kanban.boards.realtime.BoardEventType;
import com.kanban.boards.repository.TaskCommentRepository;
import com.kanban.boards.repository.TaskRepository;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;
import com.kanban.users.entity.AppUser;
import com.kanban.users.repository.UserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Comentarios de una tarea (diseño del Hito 3, §5; especificación §9).
 *
 * <p>Comenta quien tiene «editar tareas»; cada autor edita y borra solo los suyos, y nadie más puede, tampoco el
 * propietario del tablero. Las escrituras pasan por la puerta de siempre, con el orden de {@code lockForWrite} y un
 * tablero archivado rechazado ({@code lockForMembership} con {@link ArchivedBoard#REJECT}, que además devuelve quién
 * llama), y no tocan la fila de la tarea ni sus versiones (§3.2): comentar no hace chocar a nadie que la esté editando.
 */
@Service
@Transactional(readOnly = true)
public class TaskCommentService {
    /** Especificación §9: de 1 a 5 000 caracteres, ya recortado. */
    static final int MAX_BODY_LENGTH = 5000;

    private final TaskCommentRepository comments;
    private final TaskRepository tasks;
    private final UserRepository users;
    private final BoardChildAccessService access;

    public TaskCommentService(TaskCommentRepository comments, TaskRepository tasks, UserRepository users,
                              BoardChildAccessService access) {
        this.comments = comments;
        this.tasks = tasks;
        this.users = users;
        this.access = access;
    }

    /** Cualquier miembro y el ADMIN, con la tarea activa o archivada. El más reciente primero. Sin lock. */
    public List<CommentResponse> list(UUID boardId, UUID taskId, UserDetails principal) {
        access.authorizeRead(boardId, principal);
        tasks.findByIdAndBoardId(taskId, boardId).orElseThrow(() -> KanbanException.notFound(ErrorCode.TASK_NOT_FOUND));
        UUID me = users.findByUsername(principal.getUsername()).map(AppUser::getId).orElse(null);
        return comments.findForTask(taskId, boardId).stream()
                .map(c -> new CommentResponse(c.getId(), c.getAuthorId(), c.getAuthorName(), c.getAuthorActive(),
                        c.getBody(), c.getCreatedAt(), c.getEditedAt(), c.getVersion(), c.getAuthorId().equals(me)))
                .toList();
    }

    @Transactional
    public CommentResponse create(UUID boardId, UUID taskId, String body, UserDetails principal) {
        BoardWriteAccess write = access.lockForMembership(boardId, principal, ArchivedBoard.REJECT, BoardPermission.TASK_EDIT);
        Task task = activeTask(boardId, taskId);
        TaskComment comment = comments.save(new TaskComment(task.getId(), boardId, write.user().getId(), body(body)));
        finish(write, BoardEventType.COMMENT_CREATED, comment, principal);
        return response(comment, write.user());
    }

    /** Solo el autor. El mismo texto no cuenta como edición: ni «Editado», ni versión, ni aviso. */
    @Transactional
    public CommentResponse update(UUID boardId, UUID taskId, UUID commentId, long expectedVersion, String body,
                                  UserDetails principal) {
        BoardWriteAccess write = access.lockForMembership(boardId, principal, ArchivedBoard.REJECT, BoardPermission.TASK_EDIT);
        TaskComment comment = ownComment(write, taskId, commentId, expectedVersion);
        if (comment.changeBody(body(body))) {
            finish(write, BoardEventType.COMMENT_UPDATED, comment, principal);
        }
        return response(comment, write.user());
    }

    /** Solo el autor. Se borra por completo, sin dejar rastro (especificación §9, PO 15). */
    @Transactional
    public void delete(UUID boardId, UUID taskId, UUID commentId, long expectedVersion, UserDetails principal) {
        BoardWriteAccess write = access.lockForMembership(boardId, principal, ArchivedBoard.REJECT, BoardPermission.TASK_EDIT);
        TaskComment comment = ownComment(write, taskId, commentId, expectedVersion);
        comments.delete(comment);
        access.finishWrite(write.board(), BoardEventType.COMMENT_DELETED, commentId, null, principal,
                Map.of("taskId", taskId.toString()));
    }

    /**
     * Orden de comprobaciones de §5, tras la puerta: tarea activa (404), comentario de esa tarea (404), autor (403;
     * tampoco el propietario, PO 8) y versión (409).
     */
    private TaskComment ownComment(BoardWriteAccess write, UUID taskId, UUID commentId, long expectedVersion) {
        UUID boardId = write.board().getId();
        activeTask(boardId, taskId);
        TaskComment comment = comments.findInTask(commentId, taskId, boardId)
                .orElseThrow(() -> KanbanException.notFound(ErrorCode.COMMENT_NOT_FOUND));
        if (!comment.getAuthorId().equals(write.user().getId())) {
            throw KanbanException.forbidden(ErrorCode.INSUFFICIENT_PERMISSIONS);
        }
        if (expectedVersion < 0 || comment.getVersion() != expectedVersion) {
            throw KanbanException.conflict(ErrorCode.RESOURCE_VERSION_CONFLICT);
        }
        return comment;
    }

    /** Una tarea archivada se lee pero no se comenta (ADR-001 D3: archivada o inexistente, 404). */
    private Task activeTask(UUID boardId, UUID taskId) {
        return tasks.findByIdAndBoardId(taskId, boardId).filter(t -> t.getArchivedAt() == null)
                .orElseThrow(() -> KanbanException.notFound(ErrorCode.TASK_NOT_FOUND));
    }

    /** Aviso tras el commit con la versión del comentario y su tarea (diseño §6). */
    private void finish(BoardWriteAccess write, BoardEventType type, TaskComment comment, UserDetails principal) {
        access.finishWrite(write.board(), type, comment.getId(), comment::getVersion, principal,
                Map.of("taskId", comment.getTaskId().toString()));
    }

    /** Texto sencillo, recortado, de 1 a 5 000 caracteres. */
    private static String body(String value) {
        String result = value == null ? "" : value.trim();
        if (result.isEmpty() || result.length() > MAX_BODY_LENGTH) {
            throw KanbanException.badRequest(ErrorCode.VALIDATION_ERROR);
        }
        return result;
    }

    private static CommentResponse response(TaskComment c, AppUser author) {
        return new CommentResponse(c.getId(), author.getId(), author.getDisplayName(), author.isActive(), c.getBody(),
                c.getCreatedAt(), c.getEditedAt(), c.getVersion(), true);
    }
}

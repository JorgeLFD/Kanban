package com.kanban.boards.service;

import com.kanban.boards.dto.TaskResponse;
import com.kanban.boards.entity.ArchiveOrigin;
import com.kanban.boards.repository.TaskReadProjection;
import com.kanban.boards.repository.TaskRepository;
import com.kanban.boards.repository.BoardColumnRepository;
import com.kanban.boards.repository.SwimlaneRepository;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class TaskService {
    private final TaskRepository taskRepository;
    private final BoardChildAccessService access;
    private final BoardColumnRepository columns;
    private final SwimlaneRepository swimlanes;

    public TaskService(TaskRepository taskRepository, BoardChildAccessService access,
                       BoardColumnRepository columns, SwimlaneRepository swimlanes) {
        this.taskRepository = taskRepository;
        this.access = access;
        this.columns = columns;
        this.swimlanes = swimlanes;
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
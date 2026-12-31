package com.kanban.boards.controller;

import com.kanban.boards.dto.CommentResponse;
import com.kanban.boards.dto.CreateCommentRequest;
import com.kanban.boards.dto.UpdateCommentRequest;
import com.kanban.boards.service.TaskCommentService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Comentarios de una tarea (diseño del Hito 3, §5). */
@RestController
@RequestMapping("/api/boards/{boardId}/tasks/{taskId}/comments")
public class TaskCommentController {
    private final TaskCommentService service;

    public TaskCommentController(TaskCommentService service) {
        this.service = service;
    }

    /** Cualquier miembro y el ADMIN, también de una tarea archivada. */
    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public List<CommentResponse> list(@PathVariable UUID boardId, @PathVariable UUID taskId,
                                      @AuthenticationPrincipal UserDetails principal) {
        return service.list(boardId, taskId, principal);
    }

    @PostMapping
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentResponse create(@PathVariable UUID boardId, @PathVariable UUID taskId,
                                  @RequestBody CreateCommentRequest request,
                                  @AuthenticationPrincipal UserDetails principal) {
        return service.create(boardId, taskId, request.body(), principal);
    }

    @PutMapping("/{commentId}")
    @PreAuthorize("hasRole('USER')")
    public CommentResponse update(@PathVariable UUID boardId, @PathVariable UUID taskId, @PathVariable UUID commentId,
                                  @Valid @RequestBody UpdateCommentRequest request,
                                  @AuthenticationPrincipal UserDetails principal) {
        return service.update(boardId, taskId, commentId, request.expectedVersion(), request.body(), principal);
    }

    @DeleteMapping("/{commentId}")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID boardId, @PathVariable UUID taskId, @PathVariable UUID commentId,
                       @RequestParam long expectedVersion, @AuthenticationPrincipal UserDetails principal) {
        service.delete(boardId, taskId, commentId, expectedVersion, principal);
    }
}

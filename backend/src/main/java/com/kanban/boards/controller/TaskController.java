package com.kanban.boards.controller;

import com.kanban.boards.dto.CreateTaskRequest;
import com.kanban.boards.dto.MoveTaskRequest;
import com.kanban.boards.dto.TaskDetailResponse;
import com.kanban.boards.dto.UpdateTaskColorRequest;
import com.kanban.boards.dto.UpdateTaskDescriptionRequest;
import com.kanban.boards.dto.TaskMutationResponse;
import com.kanban.boards.dto.TaskResponse;
import com.kanban.boards.dto.UpdateTaskRequest;
import com.kanban.boards.service.TaskService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/boards/{boardId}/tasks")
public class TaskController {
    private final TaskService service;

    public TaskController(TaskService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public List<TaskResponse> list(@PathVariable UUID boardId,
                                   @RequestParam(required = false) String q,
                                   @RequestParam(required = false) UUID columnId,
                                   @RequestParam(required = false) UUID swimlaneId,
                                   @RequestParam(defaultValue = "false") boolean unassigned,
                                   @AuthenticationPrincipal UserDetails principal) {
        return service.list(boardId, q, columnId, swimlaneId, unassigned, false, principal);
    }

    @GetMapping("/{taskId}")
    @PreAuthorize("isAuthenticated()")
    public TaskDetailResponse get(@PathVariable UUID boardId, @PathVariable UUID taskId,
                            @AuthenticationPrincipal UserDetails principal) {
        return service.get(boardId, taskId, false, principal);
    }

    @GetMapping("/archived")
    @PreAuthorize("isAuthenticated()")
    public List<TaskResponse> archived(@PathVariable UUID boardId,
                                       @RequestParam(required = false) String q,
                                       @AuthenticationPrincipal UserDetails principal) {
        return service.list(boardId, q, null, null, false, true, principal);
    }

    @GetMapping("/archived/{taskId}")
    @PreAuthorize("isAuthenticated()")
    public TaskDetailResponse archivedGet(@PathVariable UUID boardId, @PathVariable UUID taskId,
                                    @AuthenticationPrincipal UserDetails principal) {
        return service.get(boardId, taskId, true, principal);
    }

    @PostMapping
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public TaskMutationResponse create(@PathVariable UUID boardId, @Valid @RequestBody CreateTaskRequest request,
                                       @AuthenticationPrincipal UserDetails principal) {
        return service.create(boardId, request, principal);
    }

    @PatchMapping("/{taskId}")
    @PreAuthorize("hasRole('USER')")
    public TaskMutationResponse update(@PathVariable UUID boardId, @PathVariable UUID taskId,
                                       @Valid @RequestBody UpdateTaskRequest request,
                                       @AuthenticationPrincipal UserDetails principal) {
        return service.update(boardId, taskId, request, principal);
    }

    /** Hito 3 §4: la descripcion entera, con la version de la descripcion. */
    @PutMapping("/{taskId}/description")
    @PreAuthorize("hasRole('USER')")
    public TaskDetailResponse updateDescription(@PathVariable UUID boardId, @PathVariable UUID taskId,
                                                @Valid @RequestBody UpdateTaskDescriptionRequest request,
                                                @AuthenticationPrincipal UserDetails principal) {
        return service.updateDescription(boardId, taskId, request.expectedVersion(), request.description(), principal);
    }

    /** Hito 3 §5: sin version; null = sin color. */
    @PutMapping("/{taskId}/color")
    @PreAuthorize("hasRole('USER')")
    public TaskDetailResponse updateColor(@PathVariable UUID boardId, @PathVariable UUID taskId,
                                          @RequestBody UpdateTaskColorRequest request,
                                          @AuthenticationPrincipal UserDetails principal) {
        return service.updateColor(boardId, taskId, request, principal);
    }

    @PostMapping("/{taskId}/move")
    @PreAuthorize("hasRole('USER')")
    public TaskMutationResponse move(@PathVariable UUID boardId, @PathVariable UUID taskId,
                                     @Valid @RequestBody MoveTaskRequest request,
                                     @AuthenticationPrincipal UserDetails principal) {
        return service.move(boardId, taskId, request, principal);
    }

    @PostMapping("/{taskId}/archive")
    @PreAuthorize("hasRole('USER')")
    public TaskMutationResponse archive(@PathVariable UUID boardId, @PathVariable UUID taskId,
                                        @RequestParam long expectedVersion,
                                        @AuthenticationPrincipal UserDetails principal) {
        return service.archive(boardId, taskId, expectedVersion, principal);
    }

    @PostMapping("/{taskId}/restore")
    @PreAuthorize("hasRole('USER')")
    public TaskMutationResponse restore(@PathVariable UUID boardId, @PathVariable UUID taskId,
                                        @RequestParam long expectedVersion,
                                        @AuthenticationPrincipal UserDetails principal) {
        return service.restore(boardId, taskId, expectedVersion, principal);
    }

    @DeleteMapping("/{taskId}")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID boardId, @PathVariable UUID taskId,
                       @RequestParam long expectedVersion,
                       @AuthenticationPrincipal UserDetails principal) {
        service.delete(boardId, taskId, expectedVersion, principal);
    }
}

package com.kanban.boards.controller;

import com.kanban.boards.dto.TaskResponse;
import com.kanban.boards.service.TaskService;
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
    public TaskResponse get(@PathVariable UUID boardId, @PathVariable UUID taskId,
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
    public TaskResponse archivedGet(@PathVariable UUID boardId, @PathVariable UUID taskId,
                                    @AuthenticationPrincipal UserDetails principal) {
        return service.get(boardId, taskId, true, principal);
    }
}
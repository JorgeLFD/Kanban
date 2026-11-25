package com.kanban.boards.controller;

import com.kanban.boards.dto.*;
import com.kanban.boards.service.ColumnService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/boards/{boardId}/columns")
public class ColumnController {
    private final ColumnService service;
    public ColumnController(ColumnService service) { this.service = service; }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public List<ColumnResponse> list(@PathVariable UUID boardId, @RequestParam(defaultValue = "false") boolean archived,
                                     @AuthenticationPrincipal UserDetails principal) { return service.list(boardId, principal, archived); }
    @PostMapping
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ColumnResponse create(@PathVariable UUID boardId, @Valid @RequestBody CreateColumnRequest request,
                                 @AuthenticationPrincipal UserDetails principal) { return service.create(boardId, request, principal); }
    @PutMapping("/{columnId}")
    @PreAuthorize("hasRole('USER')")
    public ColumnResponse rename(@PathVariable UUID boardId, @PathVariable UUID columnId, @Valid @RequestBody UpdateColumnRequest request,
                                 @AuthenticationPrincipal UserDetails principal) { return service.rename(boardId, columnId, request, principal); }
    @PutMapping("/{columnId}/position")
    @PreAuthorize("hasRole('USER')")
    public ColumnResponse reorder(@PathVariable UUID boardId, @PathVariable UUID columnId, @Valid @RequestBody ColumnPositionRequest request,
                                  @AuthenticationPrincipal UserDetails principal) { return service.reorder(boardId, columnId, request, principal); }
    @PutMapping("/{columnId}/wip")
    @PreAuthorize("hasRole('USER')")
    public ColumnResponse wip(@PathVariable UUID boardId, @PathVariable UUID columnId, @Valid @RequestBody ColumnWipRequest request,
                              @AuthenticationPrincipal UserDetails principal) { return service.configureWip(boardId, columnId, request, principal); }
    @PostMapping("/{columnId}/archive")
    @PreAuthorize("hasRole('USER')")
    public ColumnResponse archive(@PathVariable UUID boardId, @PathVariable UUID columnId, @RequestParam long expectedVersion,
                                  @AuthenticationPrincipal UserDetails principal) { return service.archive(boardId, columnId, expectedVersion, principal); }
    @PostMapping("/{columnId}/restore")
    @PreAuthorize("hasRole('USER')")
    public ColumnResponse restore(@PathVariable UUID boardId, @PathVariable UUID columnId, @RequestParam long expectedVersion,
                                  @AuthenticationPrincipal UserDetails principal) { return service.restore(boardId, columnId, expectedVersion, principal); }
    @DeleteMapping("/{columnId}")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID boardId, @PathVariable UUID columnId, @RequestParam long expectedTaskCount,
                       @AuthenticationPrincipal UserDetails principal) {
        service.delete(boardId, columnId, expectedTaskCount, principal);
    }
}
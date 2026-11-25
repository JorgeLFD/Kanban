package com.kanban.boards.controller;

import com.kanban.boards.dto.*;
import com.kanban.boards.service.SwimlaneService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/boards/{boardId}/swimlanes")
public class SwimlaneController {
    private final SwimlaneService service;
    public SwimlaneController(SwimlaneService service) { this.service = service; }
    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public List<SwimlaneResponse> list(@PathVariable UUID boardId, @AuthenticationPrincipal UserDetails principal) { return service.list(boardId, principal); }
    @PostMapping
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public SwimlaneResponse create(@PathVariable UUID boardId, @Valid @RequestBody CreateSwimlaneRequest request,
                                   @AuthenticationPrincipal UserDetails principal) { return service.create(boardId, request, principal); }
    @PutMapping("/{swimlaneId}")
    @PreAuthorize("hasRole('USER')")
    public SwimlaneResponse rename(@PathVariable UUID boardId, @PathVariable UUID swimlaneId, @Valid @RequestBody UpdateSwimlaneRequest request,
                                   @AuthenticationPrincipal UserDetails principal) { return service.rename(boardId, swimlaneId, request, principal); }
    @PutMapping("/{swimlaneId}/position")
    @PreAuthorize("hasRole('USER')")
    public SwimlaneResponse reorder(@PathVariable UUID boardId, @PathVariable UUID swimlaneId, @Valid @RequestBody SwimlanePositionRequest request,
                                    @AuthenticationPrincipal UserDetails principal) { return service.reorder(boardId, swimlaneId, request, principal); }
    @DeleteMapping("/{swimlaneId}")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID boardId, @PathVariable UUID swimlaneId, @RequestParam long expectedTaskCount,
                       @AuthenticationPrincipal UserDetails principal) {
        service.delete(boardId, swimlaneId, expectedTaskCount, principal);
    }
}
package com.kanban.boards.controller;

import com.kanban.boards.dto.*;
import com.kanban.boards.service.BoardService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/boards")
public class BoardController {
    private final BoardService boardService;

    public BoardController(BoardService boardService) { this.boardService = boardService; }

    @PostMapping
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public BoardResponse create(@Valid @RequestBody CreateBoardRequest request,
                                 @AuthenticationPrincipal UserDetails principal) {
        return boardService.create(request, principal);
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public BoardListResponse list(@RequestParam(required = false) String search,
                                  @AuthenticationPrincipal UserDetails principal) {
        return boardService.list(search, principal);
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public BoardResponse get(@PathVariable UUID id,
                             @AuthenticationPrincipal UserDetails principal) {
        return boardService.get(id, principal);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('USER')")
    public BoardResponse update(@PathVariable UUID id,
                                @Valid @RequestBody UpdateBoardRequest request,
                                @AuthenticationPrincipal UserDetails principal) {
        return boardService.update(id, request, principal);
    }

    @PostMapping("/{id}/archive")
    @PreAuthorize("hasRole('USER')")
    public BoardResponse archive(@PathVariable UUID id,
                                 @RequestParam long expectedVersion,
                                 @AuthenticationPrincipal UserDetails principal) {
        return boardService.archive(id, expectedVersion, principal);
    }

    @PostMapping("/{id}/restore")
    @PreAuthorize("hasRole('USER')")
    public BoardResponse restore(@PathVariable UUID id,
                                 @RequestParam long expectedVersion,
                                 @AuthenticationPrincipal UserDetails principal) {
        return boardService.restore(id, expectedVersion, principal);
    }
}
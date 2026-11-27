package com.kanban.boards.controller;

import com.kanban.boards.dto.*;
import com.kanban.boards.service.BoardMemberService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Miembros de un tablero (diseño 2b §4). Las reglas están en {@link BoardMemberService}. */
@RestController
@RequestMapping("/api")
public class BoardMemberController {
    private final BoardMemberService service;

    public BoardMemberController(BoardMemberService service) { this.service = service; }

    @GetMapping("/boards/{boardId}/members")
    @PreAuthorize("isAuthenticated()")
    public List<MemberResponse> list(@PathVariable UUID boardId, @AuthenticationPrincipal UserDetails principal) {
        return service.list(boardId, principal);
    }

    @GetMapping("/board-profiles")
    @PreAuthorize("isAuthenticated()")
    public List<BoardProfileResponse> profiles() {
        return service.profiles();
    }

    @GetMapping("/boards/{boardId}/member-candidates")
    @PreAuthorize("isAuthenticated()")
    public List<MemberCandidateResponse> candidates(@PathVariable UUID boardId,
                                                    @RequestParam(required = false) String q,
                                                    @AuthenticationPrincipal UserDetails principal) {
        return service.candidates(boardId, q, principal);
    }

    @PostMapping("/boards/{boardId}/members")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public MemberResponse add(@PathVariable UUID boardId, @Valid @RequestBody AddMemberRequest request,
                              @AuthenticationPrincipal UserDetails principal) {
        return service.add(boardId, request, principal);
    }

    @PutMapping("/boards/{boardId}/members/{userId}/permissions")
    @PreAuthorize("hasRole('USER')")
    public MemberResponse updatePermissions(@PathVariable UUID boardId, @PathVariable UUID userId,
                                            @Valid @RequestBody UpdateMemberPermissionsRequest request,
                                            @AuthenticationPrincipal UserDetails principal) {
        return service.updatePermissions(boardId, userId, request, principal);
    }

    @DeleteMapping("/boards/{boardId}/members/{userId}")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID boardId, @PathVariable UUID userId, @RequestParam long expectedVersion,
                       @AuthenticationPrincipal UserDetails principal) {
        service.remove(boardId, userId, expectedVersion, principal);
    }

    @PostMapping("/boards/{boardId}/leave")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@PathVariable UUID boardId, @AuthenticationPrincipal UserDetails principal) {
        service.leave(boardId, principal);
    }

    @PostMapping("/boards/{boardId}/transfer-ownership")
    @PreAuthorize("hasRole('USER')")
    public BoardResponse transferOwnership(@PathVariable UUID boardId,
                                           @Valid @RequestBody TransferOwnershipRequest request,
                                           @AuthenticationPrincipal UserDetails principal) {
        return service.transferOwnership(boardId, request, principal);
    }
}

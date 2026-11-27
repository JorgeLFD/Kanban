package com.kanban.boards.dto;

import com.kanban.users.entity.AppUser;

import java.util.UUID;

/** Usuario que se puede añadir a un tablero (diseño 2b §4.3). Sin correo. */
public record MemberCandidateResponse(UUID userId, String username, String displayName) {
    public static MemberCandidateResponse from(AppUser user) {
        return new MemberCandidateResponse(user.getId(), user.getUsername(), user.getDisplayName());
    }
}

package com.kanban.boards.dto;

import com.kanban.boards.entity.BoardPermission;
import com.kanban.boards.entity.BoardProfile;

import java.util.List;

/** Plantilla fija de permisos (diseño 2b §4.2). El servidor es la única fuente de las plantillas. */
public record BoardProfileResponse(String code, List<BoardPermission> permissions) {
    public static BoardProfileResponse from(BoardProfile profile) {
        return new BoardProfileResponse(profile.name(), profile.permissions().stream().sorted().toList());
    }
}

package com.kanban.boards.dto;

import com.kanban.boards.entity.BoardPermission;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

/** Diseño 2b §4.4. La pantalla envía los permisos del perfil elegido. */
public record AddMemberRequest(
        @NotNull(message = "El usuario es obligatorio") UUID userId,
        @NotNull(message = "Los permisos son obligatorios") List<@NotNull BoardPermission> permissions
) { }

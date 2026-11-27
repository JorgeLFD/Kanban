package com.kanban.boards.dto;

import com.kanban.boards.entity.BoardPermission;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.util.List;

/** Diseño 2b §4.5: sustituye el conjunto entero de permisos. */
public record UpdateMemberPermissionsRequest(
        @NotNull(message = "Los permisos son obligatorios") List<@NotNull BoardPermission> permissions,
        @NotNull(message = "La version esperada es obligatoria")
        @PositiveOrZero(message = "La version esperada no puede ser negativa")
        Long expectedVersion
) { }

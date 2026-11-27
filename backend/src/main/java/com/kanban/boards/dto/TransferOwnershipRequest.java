package com.kanban.boards.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.util.UUID;

/** Diseño 2b §4.8. {@code expectedVersion} es la versión del tablero, que guarda al propietario. */
public record TransferOwnershipRequest(
        @NotNull(message = "El nuevo propietario es obligatorio") UUID newOwnerId,
        @NotNull(message = "La version esperada es obligatoria")
        @PositiveOrZero(message = "La version esperada no puede ser negativa")
        Long expectedVersion
) { }

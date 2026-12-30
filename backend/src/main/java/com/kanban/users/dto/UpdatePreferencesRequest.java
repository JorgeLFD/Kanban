package com.kanban.users.dto;

import jakarta.validation.constraints.NotNull;

/**
 * DTO para guardar las opciones de la interfaz del propio usuario (PUT /api/users/me/preferences).
 *
 * Se envian todas las opciones a la vez; hoy solo hay una.
 */
public record UpdatePreferencesRequest(

        @NotNull(message = "Falta la opcion «Mostrar flechas para mover tareas»")
        Boolean showMoveArrows
) {}

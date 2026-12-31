package com.kanban.boards.dto;

import java.util.UUID;

/**
 * Responsable de una tarea (diseño del Hito 3, §2.5; especificación §8). Nunca lleva el correo.
 *
 * @param active la cuenta sigue activa; si no, sigue en sus tareas y la pantalla lo marca como «desactivado»
 */
public record AssigneeResponse(UUID userId, String displayName, boolean active) { }

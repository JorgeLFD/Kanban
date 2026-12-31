package com.kanban.boards.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Comentario de una tarea (diseño del Hito 3, §5).
 *
 * @param authorActive el autor sigue con la cuenta activa (si no, la pantalla lo marca como «desactivado»)
 * @param editedAt     última edición, o null si no se ha editado nunca
 * @param mine         lo escribió quien pide: la pantalla enseña «Editar» y «Borrar» (el servidor lo vuelve a comprobar)
 */
public record CommentResponse(UUID id, UUID authorId, String authorName, boolean authorActive, String body,
                              Instant createdAt, Instant editedAt, long version, boolean mine) { }

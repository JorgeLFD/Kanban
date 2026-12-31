package com.kanban.boards.dto;

/** Diseño del Hito 3, §5: texto sencillo; el servicio lo recorta y exige de 1 a 5 000 caracteres. */
public record CreateCommentRequest(String body) { }

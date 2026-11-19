package com.kanban.boards.dto;

import java.util.List;

public record BoardListResponse(List<BoardResponse> active, List<BoardResponse> archived) { }
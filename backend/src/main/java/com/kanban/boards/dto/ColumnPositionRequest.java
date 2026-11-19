package com.kanban.boards.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ColumnPositionRequest(
        @NotNull @Min(0) Integer position,
        @NotNull Long expectedVersion
) { }
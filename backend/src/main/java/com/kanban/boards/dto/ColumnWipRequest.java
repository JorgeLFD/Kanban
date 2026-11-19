package com.kanban.boards.dto;

import com.kanban.boards.entity.WipMode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record ColumnWipRequest(
        @PositiveOrZero Integer limit,
        @NotNull WipMode mode,
        @NotNull Long expectedVersion
) { }
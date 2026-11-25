package com.kanban.boards.repository;

import java.util.UUID;

public interface ColumnTaskCountProjection {
    UUID getColumnId();
    long getTotalCount();
    long getActiveCount();
}
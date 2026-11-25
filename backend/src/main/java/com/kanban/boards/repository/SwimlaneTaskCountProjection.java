package com.kanban.boards.repository;

import java.util.UUID;

public interface SwimlaneTaskCountProjection {
    UUID getSwimlaneId();
    long getTaskCount();
}
package com.kanban.boards.repository;

import com.kanban.boards.entity.BoardCoordination;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.*;

public interface BoardCoordinationRepository extends JpaRepository<BoardCoordination, UUID> {
    @Query(value = "select * from board_coordination where board_id = :boardId for share", nativeQuery = true)
    Optional<BoardCoordination> findByBoardIdForShare(@Param("boardId") UUID boardId);

    @Query(value = "select * from board_coordination where board_id = :boardId for update", nativeQuery = true)
    Optional<BoardCoordination> findByBoardIdForUpdate(@Param("boardId") UUID boardId);
}
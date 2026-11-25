package com.kanban.boards.repository;

import com.kanban.boards.entity.BoardColumn;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BoardColumnRepository extends JpaRepository<BoardColumn, UUID> {
    boolean existsByIdAndBoardId(UUID id, UUID boardId);
    List<BoardColumn> findByBoardIdAndArchivedAtIsNullOrderByPosition(UUID boardId);
    List<BoardColumn> findByBoardIdAndArchivedAtIsNotNullOrderByPosition(UUID boardId);
    Optional<BoardColumn> findByIdAndBoardId(UUID id, UUID boardId);
    List<BoardColumn> findByBoardIdAndArchivedAtIsNullOrderByPositionAscIdAsc(UUID boardId);
    List<BoardColumn> findByBoardIdOrderByPositionAscIdAsc(UUID boardId);
    @Query("select coalesce(max(c.position), -1) from BoardColumn c where c.boardId = :boardId and c.archivedAt is null")
    long maxActivePosition(@Param("boardId") UUID boardId);
}
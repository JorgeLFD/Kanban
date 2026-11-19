package com.kanban.boards.repository;

import com.kanban.boards.entity.BoardColumn;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BoardColumnRepository extends JpaRepository<BoardColumn, UUID> {
    List<BoardColumn> findByBoardIdAndArchivedAtIsNullOrderByPosition(UUID boardId);
    List<BoardColumn> findByBoardIdAndArchivedAtIsNotNullOrderByPosition(UUID boardId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from BoardColumn c where c.id = :id and c.boardId = :boardId")
    Optional<BoardColumn> findByIdAndBoardIdForUpdate(@Param("id") UUID id, @Param("boardId") UUID boardId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from BoardColumn c where c.boardId = :boardId and c.archivedAt is null order by c.id")
    List<BoardColumn> findActiveForUpdate(@Param("boardId") UUID boardId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from BoardColumn c where c.boardId = :boardId order by c.id")
    List<BoardColumn> findAllForUpdate(@Param("boardId") UUID boardId);
    @Query("select coalesce(max(c.position), -1) from BoardColumn c where c.boardId = :boardId and c.archivedAt is null")
    long maxActivePosition(@Param("boardId") UUID boardId);
}
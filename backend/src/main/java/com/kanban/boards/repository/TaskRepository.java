package com.kanban.boards.repository;

import com.kanban.boards.entity.Task;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.UUID;

public interface TaskRepository extends JpaRepository<Task, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Task t where t.columnId = :columnId order by t.id")
    List<Task> findByColumnIdForUpdate(@Param("columnId") UUID columnId);
    long countByColumnIdAndArchivedAtIsNull(UUID columnId);
    @Query("select t from Task t where t.columnId = :columnId and t.archivedAt is null order by t.position, t.id")
    List<Task> findActiveByColumnId(@Param("columnId") UUID columnId);
    @Query("select t from Task t where t.columnId = :columnId and t.archivedAt is not null order by t.archivedPosition, t.id")
    List<Task> findArchivedByColumnId(@Param("columnId") UUID columnId);
    @Query("select t from Task t where t.boardId = :boardId and t.archivedAt is null order by t.columnId, t.position, t.id")
    List<Task> findActiveByBoardId(@Param("boardId") UUID boardId);
    @Query("select t.code from Task t where t.columnId = :columnId and t.archivedAt is null")
    List<String> findActiveCodesByColumnId(@Param("columnId") UUID columnId);
    @Query("select t.code from Task t where t.boardId = :boardId and t.archivedAt is null")
    List<String> findActiveCodesByBoardId(@Param("boardId") UUID boardId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Task t where t.boardId = :boardId and t.archivedAt is null order by t.id")
    List<Task> findActiveByBoardIdForUpdate(@Param("boardId") UUID boardId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Task t where t.boardId = :boardId order by t.columnId, t.id")
    List<Task> findByBoardIdForUpdate(@Param("boardId") UUID boardId);
}
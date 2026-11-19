package com.kanban.boards.repository;

import com.kanban.boards.entity.Swimlane;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SwimlaneRepository extends JpaRepository<Swimlane, UUID> {
    List<Swimlane> findByBoardIdOrderByPosition(UUID boardId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Swimlane s where s.id = :id and s.boardId = :boardId")
    Optional<Swimlane> findByIdAndBoardIdForUpdate(@Param("id") UUID id, @Param("boardId") UUID boardId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Swimlane s where s.boardId = :boardId order by s.id")
    List<Swimlane> findForUpdate(@Param("boardId") UUID boardId);
    @Query("select coalesce(max(s.position), -1) from Swimlane s where s.boardId = :boardId")
    long maxPosition(@Param("boardId") UUID boardId);
}
package com.kanban.boards.repository;

import com.kanban.boards.entity.Swimlane;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SwimlaneRepository extends JpaRepository<Swimlane, UUID> {
    boolean existsByIdAndBoardId(UUID id, UUID boardId);
    List<Swimlane> findByBoardIdOrderByPosition(UUID boardId);
    @Query("select s from Swimlane s where s.id = :id and s.boardId = :boardId")
    Optional<Swimlane> findByIdAndBoardId(@Param("id") UUID id, @Param("boardId") UUID boardId);
    @Query("select s from Swimlane s where s.boardId = :boardId order by s.position, s.id")
    List<Swimlane> findForBoard(@Param("boardId") UUID boardId);
    @Query("select coalesce(max(s.position), -1) from Swimlane s where s.boardId = :boardId")
    long maxPosition(@Param("boardId") UUID boardId);
}
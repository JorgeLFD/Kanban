package com.kanban.boards.repository;

import com.kanban.boards.entity.*;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BoardMemberRepository extends JpaRepository<BoardMember, BoardMemberId> {
    boolean existsByIdBoardIdAndIdUserId(UUID boardId, UUID userId);

    @Query("select count(m) from BoardMember m where m.id.boardId = :boardId")
    long countByBoardId(@Param("boardId") UUID boardId);
}
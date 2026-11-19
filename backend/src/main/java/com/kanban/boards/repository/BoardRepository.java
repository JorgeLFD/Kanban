package com.kanban.boards.repository;

import com.kanban.boards.entity.Board;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.*;
import java.time.Instant;

public interface BoardRepository extends JpaRepository<Board, UUID> {

    @Query("select b from Board b where b.archivedAt is null "
            + "and exists (select m from BoardMember m where m.id.boardId = b.id and m.id.userId = :userId) "
            + "and (:search is null or lower(b.name) like lower(concat('%', :search, '%'))) "
            + "order by b.updatedAt desc")
    List<Board> findActiveVisible(@Param("userId") UUID userId, @Param("search") String search);

    @Query("select b from Board b where b.archivedAt is not null "
            + "and exists (select m from BoardMember m where m.id.boardId = b.id and m.id.userId = :userId) "
            + "and (:search is null or lower(b.name) like lower(concat('%', :search, '%'))) "
            + "order by b.updatedAt desc")
    List<Board> findArchivedVisible(@Param("userId") UUID userId, @Param("search") String search);

    @Query("select b from Board b where b.archivedAt is null "
            + "and (:search is null or lower(b.name) like lower(concat('%', :search, '%'))) "
            + "order by b.updatedAt desc")
    List<Board> findAllActive(@Param("search") String search);

    @Query("select b from Board b where b.archivedAt is not null "
            + "and (:search is null or lower(b.name) like lower(concat('%', :search, '%'))) "
            + "order by b.updatedAt desc")
    List<Board> findAllArchived(@Param("search") String search);
    @Query(value = "UPDATE board SET updated_at = GREATEST(updated_at, clock_timestamp()) WHERE id = :id RETURNING updated_at", nativeQuery = true)
    Instant touchUpdatedAt(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Board b where b.id = :id")
    Optional<Board> findByIdForUpdate(@Param("id") UUID id);
}
package com.kanban.boards.repository;

import com.kanban.boards.entity.*;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BoardMemberRepository extends JpaRepository<BoardMember, BoardMemberId> {
    boolean existsByIdBoardIdAndIdUserId(UUID boardId, UUID userId);

    /** Miembros de un tablero con su usuario, en una consulta (diseño 2b §4.1). */
    @Query("select m from BoardMember m join fetch m.user where m.id.boardId = :boardId")
    List<BoardMember> findWithUserByBoardId(@Param("boardId") UUID boardId);

    @Query("select m from BoardMember m join fetch m.user where m.id.boardId = :boardId and m.id.userId = :userId")
    java.util.Optional<BoardMember> findWithUser(@Param("boardId") UUID boardId, @Param("userId") UUID userId);

    @Query("select count(m) from BoardMember m where m.id.boardId = :boardId")
    long countByBoardId(@Param("boardId") UUID boardId);

    /** Filas del usuario en los tableros indicados, en una consulta (lista de tableros, diseño 2b §6.1). */
    @Query("select m from BoardMember m where m.id.userId = :userId and m.id.boardId in :boardIds")
    List<BoardMember> findByUserIdAndBoardIds(@Param("userId") UUID userId,
                                              @Param("boardIds") Collection<UUID> boardIds);

    @Query("select m.id.boardId as boardId, count(m) as memberCount from BoardMember m "
            + "where m.id.boardId in :boardIds group by m.id.boardId")
    List<BoardMemberCountProjection> countByBoardIds(@Param("boardIds") Collection<UUID> boardIds);
}

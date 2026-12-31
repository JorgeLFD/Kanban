package com.kanban.boards.repository;

import com.kanban.boards.entity.TaskComment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TaskCommentRepository extends JpaRepository<TaskComment, UUID> {

    /** Comentario de esa tarea de ese tablero; uno de otra tarea cuenta como inexistente. */
    @Query("select c from TaskComment c where c.id = :id and c.taskId = :taskId and c.boardId = :boardId")
    Optional<TaskComment> findInTask(@Param("id") UUID id, @Param("taskId") UUID taskId, @Param("boardId") UUID boardId);

    /** Los comentarios de una tarea con el nombre de su autor, el más reciente primero (especificación §9). */
    @Query(value = """
            select c.id as "id", c.author_id as "authorId", u.display_name as "authorName",
                   u.active as "authorActive", c.body as "body", c.created_at as "createdAt",
                   c.edited_at as "editedAt", c.version as "version"
            from task_comment c
            join app_user u on u.id = c.author_id
            where c.task_id = :taskId and c.board_id = :boardId
            order by c.created_at desc, c.id desc
            """, nativeQuery = true)
    List<CommentRow> findForTask(@Param("taskId") UUID taskId, @Param("boardId") UUID boardId);

    long countByTaskId(UUID taskId);

    /** Recuento de comentarios de cada tarea del tablero, en una sola consulta (diseño §2.5). */
    @Query(value = "select c.task_id as \"taskId\", count(*) as \"count\" from task_comment c "
            + "where c.board_id = :boardId group by c.task_id", nativeQuery = true)
    List<TaskCommentCount> countByTaskForBoard(@Param("boardId") UUID boardId);

    interface CommentRow {
        UUID getId();
        UUID getAuthorId();
        String getAuthorName();
        boolean getAuthorActive();
        String getBody();
        Instant getCreatedAt();
        Instant getEditedAt();
        long getVersion();
    }

    interface TaskCommentCount {
        UUID getTaskId();
        long getCount();
    }
}

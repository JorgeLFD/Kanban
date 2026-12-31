package com.kanban.boards.repository;

import com.kanban.boards.entity.Task;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TaskRepository extends JpaRepository<Task, UUID> {
    List<Task> findByColumnIdOrderByPositionAscIdAsc(UUID columnId);
    @Query(value = """
            select t.*
            from task t
            where t.board_id = :boardId
              and (t.archived_at is null
                   or (t.column_id = :columnId and t.archive_origin = 'COLUMN'))
            order by t.id
            """, nativeQuery = true)
    List<Task> findForColumnRestoreForUpdate(@Param("boardId") UUID boardId,
                                             @Param("columnId") UUID columnId);
    long countByColumnIdAndArchivedAtIsNull(UUID columnId);
    long countByColumnId(UUID columnId);
    long countBySwimlaneId(UUID swimlaneId);
    @Query(value = "select t.column_id as \"columnId\", count(*) as \"totalCount\", count(*) filter (where t.archived_at is null) as \"activeCount\" from task t where t.board_id = :boardId group by t.column_id", nativeQuery = true)
    List<ColumnTaskCountProjection> countByColumnForBoard(@Param("boardId") UUID boardId);
    @Query(value = "select t.swimlane_id as \"swimlaneId\", count(*) as \"taskCount\" from task t where t.board_id = :boardId and t.swimlane_id is not null group by t.swimlane_id", nativeQuery = true)
    List<SwimlaneTaskCountProjection> countBySwimlaneForBoard(@Param("boardId") UUID boardId);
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
    List<Task> findByBoardIdOrderByColumnIdAscPositionAscIdAsc(UUID boardId);

    @Query("select t from Task t where t.id = :id and t.boardId = :boardId")
    Optional<Task> findByIdAndBoardId(@Param("id") UUID id, @Param("boardId") UUID boardId);
    @Query("select t from Task t where t.columnId = :columnId and t.swimlaneId = :swimlaneId and t.archivedAt is null order by t.position, t.id")
    List<Task> findActiveGroup(@Param("columnId") UUID columnId, @Param("swimlaneId") UUID swimlaneId);
    @Query("select t from Task t where t.columnId = :columnId and t.swimlaneId is null and t.archivedAt is null order by t.position, t.id")
    List<Task> findActiveUnassignedGroup(@Param("columnId") UUID columnId);
    @Query("select count(t) > 0 from Task t where t.boardId = :boardId and t.archivedAt is null and lower(trim(t.code)) = lower(trim(:code))")
    boolean existsActiveCode(@Param("boardId") UUID boardId, @Param("code") String code);
    @Query("select count(t) > 0 from Task t where t.boardId = :boardId and t.archivedAt is null and lower(trim(t.code)) = lower(trim(:code)) and t.id <> :excludedId")
    boolean existsActiveCodeExcluding(@Param("boardId") UUID boardId, @Param("code") String code,
                                      @Param("excludedId") UUID excludedId);

    @Query(value = """
            select t.id as "id", t.board_id as "boardId", t.column_id as "columnId",
                   t.swimlane_id as "swimlaneId", t.code as "code", t.title as "title",
                   t.position as "position", t.archived_at as "archivedAt",
                   t.archive_origin as "archiveOrigin", t.created_at as "createdAt",
                   t.updated_at as "updatedAt", t.version as "version",
                   t.title_version as "titleVersion", t.description_version as "descriptionVersion",
                   t.color as "color", t.priority as "priority", t.due_date as "dueDate",
                   t.due_at as "dueAt", t.due_note as "dueNote", t.deadline_version as "deadlineVersion",
                   case when :taskId is not null then t.description end as "description"
            from task t
            join board_column c on c.id = t.column_id and c.board_id = t.board_id
            left join swimlane s on s.id = t.swimlane_id and s.board_id = t.board_id
            where t.board_id = :boardId
              and ((:archived = false and t.archived_at is null)
                   or (:archived = true and t.archived_at is not null))
              and (:archived = true or c.archived_at is null)
              and (:taskId is null or t.id = :taskId)
              and (:columnId is null or t.column_id = :columnId)
              and (:swimlaneId is null or t.swimlane_id = :swimlaneId)
              and (:unassigned = false or t.swimlane_id is null)
              and (:query is null or lower(t.code) like lower(concat('%', :query, '%'))
                   or lower(t.title) like lower(concat('%', :query, '%')))
            order by c.position asc, c.id asc,
                     case when s.id is null then 1 else 0 end asc,
                     s.position asc nulls last, s.id asc nulls last,
                     case when :archived = true then t.archived_position else t.position end asc,
                     t.id asc
            """, nativeQuery = true)
    List<TaskReadProjection> findForRead(@Param("boardId") UUID boardId,
                                         @Param("taskId") UUID taskId,
                                         @Param("columnId") UUID columnId,
                                         @Param("swimlaneId") UUID swimlaneId,
                                         @Param("unassigned") boolean unassigned,
                                         @Param("query") String query,
                                         @Param("archived") boolean archived);
}
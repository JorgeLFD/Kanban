package com.kanban.boards.repository;

import com.kanban.boards.dto.AssigneeResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Responsables de las tareas (diseño del Hito 3, §2.3), con SQL propio y sin entidad: {@code Task} no los mapea como
 * colección, para que Hibernate no guarde una lista desfasada cuando la base los borra en cascada al retirar a alguien
 * del tablero. Va en la transacción del llamador (la del servicio, ya con el lock del tablero).
 */
@Repository
public class TaskAssigneeRepository {
    private static final String SELECT = """
            select a.task_id, a.user_id, u.display_name, u.active
            from task_assignee a
            join app_user u on u.id = a.user_id
            """;
    /** Por orden de asignación; dos en la misma transacción, por usuario, para que el orden sea siempre el mismo. */
    private static final String ORDER = " order by a.task_id, a.assigned_at, a.user_id";

    private final JdbcTemplate jdbc;

    public TaskAssigneeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Asigna; si ya lo estaba, no cambia nada. Devuelve si se asignó ahora. */
    public boolean assign(UUID taskId, UUID boardId, UUID userId) {
        return jdbc.update("insert into task_assignee(task_id, board_id, user_id) values (?, ?, ?) on conflict do nothing",
                taskId, boardId, userId) > 0;
    }

    /** Quita; si no lo estaba, no cambia nada. Devuelve si se quitó ahora. */
    public boolean unassign(UUID taskId, UUID userId) {
        return jdbc.update("delete from task_assignee where task_id = ? and user_id = ?", taskId, userId) > 0;
    }

    public boolean isAssigned(UUID taskId, UUID userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from task_assignee where task_id = ? and user_id = ?)", Boolean.class, taskId, userId));
    }

    public long countForTask(UUID taskId) {
        Long count = jdbc.queryForObject("select count(*) from task_assignee where task_id = ?", Long.class, taskId);
        return count == null ? 0 : count;
    }

    /** Responsables de una tarea, por orden de asignación. */
    public List<AssigneeResponse> findForTask(UUID taskId) {
        return jdbc.query(SELECT + "where a.task_id = ?" + ORDER, ROW, taskId).stream().map(Row::assignee).toList();
    }

    /** Responsables de cada tarea del tablero (activas y archivadas), en una sola consulta (diseño §2.5). */
    public Map<UUID, List<AssigneeResponse>> findForBoard(UUID boardId) {
        Map<UUID, List<AssigneeResponse>> result = new HashMap<>();
        for (Row row : jdbc.query(SELECT + "where a.board_id = ?" + ORDER, ROW, boardId)) {
            result.computeIfAbsent(row.taskId(), id -> new ArrayList<>()).add(row.assignee());
        }
        return result;
    }

    private record Row(UUID taskId, AssigneeResponse assignee) { }

    private static final RowMapper<Row> ROW = (rs, i) -> new Row(rs.getObject("task_id", UUID.class),
            new AssigneeResponse(rs.getObject("user_id", UUID.class), rs.getString("display_name"), rs.getBoolean("active")));
}

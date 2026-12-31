package com.kanban.boards;

import com.kanban.test.PostgresTestContainer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.*;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Migración V15 (diseño del Hito 3, §2.3) sobre una base propia del contenedor de Testcontainers: Flyway hasta V14, una
 * tarea como las de hoy, migrar y comprobar que queda sin responsables y que la base hace cumplir sus reglas por sí
 * sola: solo miembros del tablero, tarea del mismo tablero, nadie dos veces, y al salir del tablero o eliminar la tarea
 * las asignaciones se van solas (especificación §8).
 */
class V15MigrationIntegrationTest {
    private static final String DATABASE = "kanban_v15_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    private static PostgreSQLContainer container;
    private static String url;
    private static long assigneesAfterMigration;
    private static final UUID OWNER = UUID.randomUUID(), MEMBER = UUID.randomUUID(), OUTSIDER = UUID.randomUUID();
    private static final UUID BOARD = UUID.randomUUID(), OTHER_BOARD = UUID.randomUUID();
    private static final UUID COLUMN = UUID.randomUUID(), TASK = UUID.randomUUID();

    @BeforeAll
    static void migrateAndSeed() throws SQLException {
        container = PostgresTestContainer.get();
        try (Connection admin = DriverManager.getConnection(container.getJdbcUrl(), container.getUsername(), container.getPassword());
             Statement st = admin.createStatement()) {
            st.execute("CREATE DATABASE " + DATABASE);
        }
        url = container.getJdbcUrl().replace("/" + container.getDatabaseName(), "/" + DATABASE);
        flyway("14").migrate();
        try (Connection c = connect()) {
            c.setAutoCommit(false);
            for (UUID user : new UUID[] {OWNER, MEMBER, OUTSIDER}) {
                exec(c, "INSERT INTO app_user(id, username, password_hash, display_name, role, email) VALUES (?, ?, 'h', 'U', 'USER', ?)",
                        user, "v15-" + user, "v15-" + user + "@test.local");
            }
            for (UUID board : new UUID[] {BOARD, OTHER_BOARD}) {
                exec(c, "INSERT INTO board(id, owner_id, name) VALUES (?, ?, 'Existente')", board, OWNER);
                exec(c, "INSERT INTO board_member(board_id, user_id, " + String.join(", ", permissionColumns()) + ") VALUES (?, ?, "
                        + String.join(", ", java.util.Collections.nCopies(permissionColumns().size(), "TRUE")) + ")", board, OWNER);
                exec(c, "INSERT INTO board_coordination(board_id) VALUES (?)", board);
            }
            exec(c, "INSERT INTO board_member(board_id, user_id) VALUES (?, ?)", BOARD, MEMBER);
            exec(c, "INSERT INTO board_column(id, board_id, name, position) VALUES (?, ?, 'Todo', 0)", COLUMN, BOARD);
            exec(c, "INSERT INTO task(id, board_id, column_id, code, title, position, version, created_at, updated_at) "
                    + "VALUES (?, ?, ?, 'OLD-1', 'Activa', 0, 7, now(), now())", TASK, BOARD, COLUMN);
            c.commit();
        }
        flyway(null).migrate();
        assigneesAfterMigration = count("select count(*) from task_assignee");
    }

    @AfterAll
    static void dropDatabase() throws SQLException {
        try (Connection admin = DriverManager.getConnection(container.getJdbcUrl(), container.getUsername(), container.getPassword());
             Statement st = admin.createStatement()) {
            st.execute("DROP DATABASE IF EXISTS " + DATABASE + " WITH (FORCE)");
        }
    }

    @Test
    void lasTareasExistentesQuedanSinResponsablesYSinCambios() throws SQLException {
        assertThat(count("select count(*) from flyway_schema_history where version = '15' and success")).isEqualTo(1);
        assertThat(assigneesAfterMigration).isZero();
        assertThat(count("select count(*) from task where id = '" + TASK + "' and version = 7")).isEqualTo(1);
    }

    @Test
    void soloSeAsignaAMiembrosDeEseTableroYNadieDosVeces() throws SQLException {
        try (Connection c = connect()) {
            UUID task = newTask(c, "M-1");
            assign(c, task, BOARD, MEMBER);
            assertThat(count("select count(*) from task_assignee where task_id = '" + task + "' and assigned_at is not null"))
                    .isEqualTo(1);
            assertThatThrownBy(() -> assign(c, task, BOARD, MEMBER)).hasMessageContaining("pk_task_assignee");
            assertThatThrownBy(() -> assign(c, task, BOARD, OUTSIDER)).hasMessageContaining("fk_task_assignee_member");
            // El propietario es miembro del otro tablero, pero la tarea no es de ese tablero.
            assertThatThrownBy(() -> assign(c, task, OTHER_BOARD, OWNER)).hasMessageContaining("fk_task_assignee_task");
        }
    }

    @Test
    void alSalirDelTableroSeQuitaDeTodasSusTareasTambienLasArchivadas() throws SQLException {
        try (Connection c = connect()) {
            UUID leaver = UUID.randomUUID();
            exec(c, "INSERT INTO app_user(id, username, password_hash, display_name, role, email) VALUES (?, ?, 'h', 'U', 'USER', ?)",
                    leaver, "v15-leaver", "v15-leaver@test.local");
            exec(c, "INSERT INTO board_member(board_id, user_id) VALUES (?, ?)", BOARD, leaver);
            UUID active = newTask(c, "S-1"), archived = newTask(c, "S-2");
            exec(c, "UPDATE task SET archived_at = now(), archive_origin = 'INDIVIDUAL', archived_position = position, position = NULL "
                    + "WHERE id = ?", archived);
            for (UUID task : new UUID[] {active, archived}) assign(c, task, BOARD, leaver);
            assign(c, active, BOARD, OWNER);

            exec(c, "DELETE FROM board_member WHERE board_id = ? AND user_id = ?", BOARD, leaver);
            assertThat(count("select count(*) from task_assignee where user_id = '" + leaver + "'")).isZero();
            assertThat(count("select count(*) from task_assignee where task_id = '" + active + "' and user_id = '" + OWNER + "'"))
                    .isEqualTo(1);
        }
    }

    @Test
    void eliminarLaTareaBorraSusAsignaciones() throws SQLException {
        try (Connection c = connect()) {
            UUID task = newTask(c, "D-1");
            assign(c, task, BOARD, MEMBER);
            exec(c, "DELETE FROM task WHERE id = ?", task);
            assertThat(count("select count(*) from task_assignee where task_id = '" + task + "'")).isZero();
        }
    }

    private static int position = 1;

    private static UUID newTask(Connection c, String code) throws SQLException {
        UUID id = UUID.randomUUID();
        exec(c, "INSERT INTO task(id, board_id, column_id, code, title, position, version, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, 't', ?, 0, now(), now())", id, BOARD, COLUMN, code, (long) position++);
        return id;
    }

    private static void assign(Connection c, UUID task, UUID board, UUID user) throws SQLException {
        exec(c, "INSERT INTO task_assignee(task_id, board_id, user_id) VALUES (?, ?, ?)", task, board, user);
    }

    private static java.util.List<String> permissionColumns() {
        return java.util.Arrays.stream(com.kanban.boards.entity.BoardPermission.values())
                .map(p -> "perm_" + p.name().toLowerCase(java.util.Locale.ROOT)).toList();
    }

    private static Flyway flyway(String target) {
        var config = Flyway.configure().dataSource(url, container.getUsername(), container.getPassword())
                .locations("classpath:db/migration");
        if (target != null) config.target(target);
        return config.load();
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(url, container.getUsername(), container.getPassword());
    }

    private static long count(String sql) throws SQLException {
        try (Connection c = connect(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private static void exec(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            ps.executeUpdate();
        }
    }
}

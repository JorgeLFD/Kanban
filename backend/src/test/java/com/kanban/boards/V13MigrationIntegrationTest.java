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
 * Migración V13 (diseño del Hito 3, §2.2; criterio 4) sobre una base propia del contenedor de Testcontainers: Flyway
 * hasta V12, tareas como las de hoy, migrar y comprobar que quedan en «media», sin fecha límite y con su versión a 0.
 */
class V13MigrationIntegrationTest {
    private static final String DATABASE = "kanban_v13_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    private static PostgreSQLContainer container;
    private static String url;
    private static final UUID OWNER = UUID.randomUUID(), BOARD = UUID.randomUUID(), COLUMN = UUID.randomUUID();
    private static final UUID ACTIVE = UUID.randomUUID(), ARCHIVED = UUID.randomUUID();

    @BeforeAll
    static void migrateToV12AndSeed() throws SQLException {
        container = PostgresTestContainer.get();
        try (Connection admin = DriverManager.getConnection(container.getJdbcUrl(), container.getUsername(), container.getPassword());
             Statement st = admin.createStatement()) {
            st.execute("CREATE DATABASE " + DATABASE);
        }
        url = container.getJdbcUrl().replace("/" + container.getDatabaseName(), "/" + DATABASE);
        flyway("12").migrate();
        try (Connection c = connect()) {
            c.setAutoCommit(false);
            exec(c, "INSERT INTO app_user(id, username, password_hash, display_name, role, email) VALUES (?, 'v13', 'h', 'U', 'USER', 'v13@test.local')", OWNER);
            exec(c, "INSERT INTO board(id, owner_id, name) VALUES (?, ?, 'Existente')", BOARD, OWNER);
            exec(c, "INSERT INTO board_member(board_id, user_id, " + String.join(", ", permissionColumns()) + ") VALUES (?, ?, "
                    + String.join(", ", java.util.Collections.nCopies(permissionColumns().size(), "TRUE")) + ")", BOARD, OWNER);
            exec(c, "INSERT INTO board_coordination(board_id) VALUES (?)", BOARD);
            exec(c, "INSERT INTO board_column(id, board_id, name, position) VALUES (?, ?, 'Todo', 0)", COLUMN, BOARD);
            exec(c, "INSERT INTO task(id, board_id, column_id, code, title, position, version, created_at, updated_at) "
                    + "VALUES (?, ?, ?, 'OLD-1', 'Activa', 0, 7, now(), now())", ACTIVE, BOARD, COLUMN);
            exec(c, "INSERT INTO task(id, board_id, column_id, code, title, position, archived_at, archived_position, "
                    + "archive_origin, version, created_at, updated_at) "
                    + "VALUES (?, ?, ?, 'OLD-2', 'Archivada', NULL, now(), 1, 'INDIVIDUAL', 3, now(), now())", ARCHIVED, BOARD, COLUMN);
            c.commit();
        }
        flyway(null).migrate();
    }

    @AfterAll
    static void dropDatabase() throws SQLException {
        try (Connection admin = DriverManager.getConnection(container.getJdbcUrl(), container.getUsername(), container.getPassword());
             Statement st = admin.createStatement()) {
            st.execute("DROP DATABASE IF EXISTS " + DATABASE + " WITH (FORCE)");
        }
    }

    @Test
    void lasTareasExistentesQuedanEnMediaYSinFechaLimite() throws SQLException {
        assertThat(count("select count(*) from flyway_schema_history where version = '13' and success")).isEqualTo(1);
        assertThat(count("select count(*) from task where priority = 'MEDIUM' and due_date is null and due_at is null "
                + "and due_note is null and deadline_version = 0")).isEqualTo(2);
        assertThat(count("select count(*) from task where id = '" + ACTIVE + "' and version = 7 and title = 'Activa'"))
                .as("su sitio y sus datos no cambian").isEqualTo(1);
        assertThat(count("select count(*) from task where id = '" + ARCHIVED + "' and archived_at is not null"))
                .as("la archivada sigue archivada").isEqualTo(1);
    }

    @Test
    void laBaseRechazaPrioridadesFueraDeLaListaDosFechasYNotasSinFecha() throws SQLException {
        try (Connection c = connect()) {
            exec(c, "UPDATE task SET priority = 'URGENT', due_date = date '2027-01-01', due_note = 'x' WHERE id = ?", ACTIVE);
            exec(c, "UPDATE task SET due_date = NULL, due_at = now() WHERE id = ?", ACTIVE);
            assertThatThrownBy(() -> exec(c, "UPDATE task SET priority = NULL WHERE id = ?", ACTIVE))
                    .hasMessageContaining("priority");
            assertThatThrownBy(() -> exec(c, "UPDATE task SET priority = 'NONE' WHERE id = ?", ACTIVE))
                    .hasMessageContaining("chk_task_priority");
            assertThatThrownBy(() -> exec(c, "UPDATE task SET due_date = date '2027-01-01' WHERE id = ?", ACTIVE))
                    .hasMessageContaining("chk_task_due_one");
            assertThatThrownBy(() -> exec(c, "UPDATE task SET due_at = NULL WHERE id = ?", ACTIVE))
                    .hasMessageContaining("chk_task_due_note");
            assertThatThrownBy(() -> exec(c, "UPDATE task SET due_note = repeat('a', 101) WHERE id = ?", ACTIVE))
                    .hasMessageContaining("character varying(100)");
            assertThatThrownBy(() -> exec(c, "UPDATE task SET deadline_version = -1 WHERE id = ?", ACTIVE))
                    .hasMessageContaining("chk_task_deadline_version");
        }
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

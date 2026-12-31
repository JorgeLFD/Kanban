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
 * Migración V12 (diseño del Hito 3, §2.1; criterio 4) sobre una base propia del contenedor de Testcontainers: Flyway
 * hasta V11, tareas como las de hoy, migrar y comprobar que quedan sin descripción, sin color y con las versiones a 0.
 */
class V12MigrationIntegrationTest {
    private static final String DATABASE = "kanban_v12_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    private static PostgreSQLContainer container;
    private static String url;
    private static final UUID OWNER = UUID.randomUUID(), BOARD = UUID.randomUUID(), COLUMN = UUID.randomUUID();
    private static final UUID ACTIVE = UUID.randomUUID(), ARCHIVED = UUID.randomUUID();

    @BeforeAll
    static void migrateToV11AndSeed() throws SQLException {
        container = PostgresTestContainer.get();
        try (Connection admin = DriverManager.getConnection(container.getJdbcUrl(), container.getUsername(), container.getPassword());
             Statement st = admin.createStatement()) {
            st.execute("CREATE DATABASE " + DATABASE);
        }
        url = container.getJdbcUrl().replace("/" + container.getDatabaseName(), "/" + DATABASE);
        flyway("11").migrate();
        try (Connection c = connect()) {
            c.setAutoCommit(false);
            exec(c, "INSERT INTO app_user(id, username, password_hash, display_name, role, email) VALUES (?, 'v12', 'h', 'U', 'USER', 'v12@test.local')", OWNER);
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
    void lasTareasExistentesQuedanSinDescripcionSinColorYConLasVersionesACero() throws SQLException {
        assertThat(count("select count(*) from flyway_schema_history where version = '12' and success")).isEqualTo(1);
        assertThat(count("select count(*) from task where description is null and color is null "
                + "and description_version = 0 and title_version = 0")).isEqualTo(2);
        assertThat(count("select count(*) from task where id = '" + ACTIVE + "' and version = 7")).as("su sitio no cambia")
                .isEqualTo(1);
    }

    @Test
    void laBaseRechazaColoresFueraDeLaPaletaYVersionesNegativas() throws SQLException {
        try (Connection c = connect()) {
            exec(c, "UPDATE task SET color = 'PURPLE' WHERE id = ?", ACTIVE);
            exec(c, "UPDATE task SET color = NULL WHERE id = ?", ACTIVE);
            assertThatThrownBy(() -> exec(c, "UPDATE task SET color = 'BLACK' WHERE id = ?", ACTIVE))
                    .hasMessageContaining("chk_task_color");
            assertThatThrownBy(() -> exec(c, "UPDATE task SET description_version = -1 WHERE id = ?", ACTIVE))
                    .hasMessageContaining("chk_task_description_version");
            assertThatThrownBy(() -> exec(c, "UPDATE task SET title_version = -1 WHERE id = ?", ACTIVE))
                    .hasMessageContaining("chk_task_title_version");
            assertThatThrownBy(() -> exec(c, "UPDATE task SET description = repeat('a', 100001) WHERE id = ?", ACTIVE))
                    .hasMessageContaining("chk_task_description_size");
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

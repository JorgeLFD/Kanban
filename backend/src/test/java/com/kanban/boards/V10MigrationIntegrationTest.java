package com.kanban.boards;

import com.kanban.boards.entity.BoardPermission;
import com.kanban.test.PostgresTestContainer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Migración V10 (diseño 2b §2.3, criterio 12) sobre una base propia creada en el contenedor de Testcontainers, nunca
 * sobre la de las demás pruebas: Flyway hasta V9, datos como los de hoy, migrar a V10 y comprobar.
 */
class V10MigrationIntegrationTest {
    private static final String DATABASE = "kanban_v10_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    private static PostgreSQLContainer container;
    private static String url;

    private static final UUID OWNER_1 = UUID.randomUUID(), OWNER_2 = UUID.randomUUID(), OTHER = UUID.randomUUID();
    private static final UUID BOARD_1 = UUID.randomUUID(), BOARD_2 = UUID.randomUUID();

    @BeforeAll
    static void migrateToV9AndSeed() throws SQLException {
        container = PostgresTestContainer.get();
        try (Connection admin = DriverManager.getConnection(container.getJdbcUrl(), container.getUsername(), container.getPassword());
             Statement st = admin.createStatement()) {
            st.execute("CREATE DATABASE " + DATABASE);
        }
        url = container.getJdbcUrl().replace("/" + container.getDatabaseName(), "/" + DATABASE);
        flyway("9").migrate();

        try (Connection c = connect()) {
            for (UUID user : List.of(OWNER_1, OWNER_2, OTHER)) {
                exec(c, "INSERT INTO app_user(id, username, password_hash, display_name, role, email) VALUES (?, ?, 'h', 'U', 'USER', ?)",
                        user, "u-" + user, user + "@test.local");
            }
            seedBoard(c, BOARD_1, OWNER_1);
            seedBoard(c, BOARD_2, OWNER_2);
        }
        assertThat(count("select count(*) from board_member")).isEqualTo(2);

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
    void losPropietariosConservanTodoYNoAparecenMiembrosNuevos() throws SQLException {
        assertThat(count("select count(*) from flyway_schema_history where version = '10' and success")).isEqualTo(1);
        assertThat(count("select count(*) from board_member")).as("ninguna fila nueva").isEqualTo(2);
        String allPermissions = String.join(" AND ", permissionColumns());
        assertThat(count("select count(*) from board_member bm join board b on b.id = bm.board_id "
                + "where bm.user_id = b.owner_id and bm.version = 0 and " + allPermissions)).isEqualTo(2);
    }

    @Test
    void unaFilaNuevaSinPermisosEsUnLector() throws SQLException {
        try (Connection c = connect()) {
            exec(c, "INSERT INTO board_member(board_id, user_id) VALUES (?, ?)", BOARD_1, OTHER);
            String anyPermission = String.join(" OR ", permissionColumns());
            assertThat(count(c, "select count(*) from board_member where board_id = '" + BOARD_1 + "' and user_id = '"
                    + OTHER + "' and version = 0 and not (" + anyPermission + ")")).isEqualTo(1);
            exec(c, "DELETE FROM board_member WHERE board_id = ? AND user_id = ?", BOARD_1, OTHER);
        }
    }

    @Test
    void quitarUnPermisoAlPropietarioFallaAlConfirmar() throws SQLException {
        for (String column : permissionColumns()) {
            assertCommitFails(c -> exec(c, "UPDATE board_member SET " + column + " = FALSE WHERE board_id = ? AND user_id = ?",
                    BOARD_1, OWNER_1));
        }
        assertOwnerIntact(BOARD_1, OWNER_1);
    }

    @Test
    void borrarLaFilaDelPropietarioFallaAlConfirmar() throws SQLException {
        assertCommitFails(c -> exec(c, "DELETE FROM board_member WHERE board_id = ? AND user_id = ?", BOARD_1, OWNER_1));
        assertOwnerIntact(BOARD_1, OWNER_1);
    }

    @Test
    void pasarLaPropiedadAUnMiembroSinTodoFallaYConTodoFunciona() throws SQLException {
        try (Connection c = connect()) {
            exec(c, "INSERT INTO board_member(board_id, user_id, perm_task_edit) VALUES (?, ?, TRUE)", BOARD_2, OTHER);
        }
        assertCommitFails(c -> exec(c, "UPDATE board SET owner_id = ? WHERE id = ?", OTHER, BOARD_2));
        assertThat(count("select count(*) from board where id = '" + BOARD_2 + "' and owner_id = '" + OWNER_2 + "'")).isEqualTo(1);

        // Como en el traspaso de 2b-2: el nuevo recibe los 12 y cambia owner_id en la misma transacción.
        try (Connection c = connect()) {
            c.setAutoCommit(false);
            exec(c, "UPDATE board_member SET " + String.join(" = TRUE, ", permissionColumns())
                    + " = TRUE WHERE board_id = ? AND user_id = ?", BOARD_2, OTHER);
            exec(c, "UPDATE board SET owner_id = ? WHERE id = ?", OTHER, BOARD_2);
            c.commit();
            exec(c, "UPDATE board SET owner_id = ? WHERE id = ?", OWNER_2, BOARD_2);
            exec(c, "DELETE FROM board_member WHERE board_id = ? AND user_id = ?", BOARD_2, OTHER);
            c.commit();
        }
        assertOwnerIntact(BOARD_2, OWNER_2);
        assertThat(count("select count(*) from board_member where board_id = '" + BOARD_2 + "'")).isEqualTo(1);
    }

    @Test
    void borrarElTableroSigueFuncionando() throws SQLException {
        UUID board = UUID.randomUUID();
        try (Connection c = connect()) {
            c.setAutoCommit(false);
            exec(c, "INSERT INTO board(id, owner_id, name) VALUES (?, ?, 'Borrar')", board, OWNER_1);
            exec(c, "INSERT INTO board_coordination(board_id) VALUES (?)", board);
            exec(c, "INSERT INTO board_member(board_id, user_id, " + String.join(", ", permissionColumns()) + ") VALUES (?, ?, "
                    + String.join(", ", Collections.nCopies(12, "TRUE")) + ")", board, OWNER_1);
            c.commit();
            c.setAutoCommit(true);
            exec(c, "DELETE FROM board WHERE id = ?", board);
        }
        assertThat(count("select count(*) from board_member where board_id = '" + board + "'")).isZero();
    }

    // ------------------------------------------------------------------ ayudantes

    private static void seedBoard(Connection c, UUID board, UUID owner) throws SQLException {
        c.setAutoCommit(false);
        exec(c, "INSERT INTO board(id, owner_id, name) VALUES (?, ?, 'Existente')", board, owner);
        exec(c, "INSERT INTO board_member(board_id, user_id) VALUES (?, ?)", board, owner);
        exec(c, "INSERT INTO board_coordination(board_id) VALUES (?)", board);
        c.commit();
        c.setAutoCommit(true);
    }

    private static void assertOwnerIntact(UUID board, UUID owner) throws SQLException {
        assertThat(count("select count(*) from board_member where board_id = '" + board + "' and user_id = '" + owner
                + "' and " + String.join(" AND ", permissionColumns()))).isEqualTo(1);
    }

    @FunctionalInterface interface Sql { void run(Connection c) throws SQLException; }

    /** La comprobación es diferida: la sentencia pasa y el commit falla. */
    private static void assertCommitFails(Sql change) throws SQLException {
        try (Connection c = connect()) {
            c.setAutoCommit(false);
            change.run(c);
            assertThatThrownBy(c::commit).isInstanceOf(SQLException.class)
                    .hasMessageContaining("Board owner must be a board member with every permission");
        }
    }

    private static List<String> permissionColumns() {
        return Arrays.stream(BoardPermission.values()).map(p -> "perm_" + p.name().toLowerCase(Locale.ROOT)).toList();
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
        try (Connection c = connect()) {
            return count(c, sql);
        }
    }

    private static long count(Connection c, String sql) throws SQLException {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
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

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
 * Migración V14 (diseño del Hito 3, §2.4) sobre una base propia del contenedor de Testcontainers: Flyway hasta la
 * anterior, una tarea como las de hoy, migrar y comprobar que queda sin comentarios y que la base hace cumplir sus
 * reglas por sí sola: texto de 1 a 5 000 caracteres, tarea del mismo tablero, autor existente y borrado con la tarea.
 */
class V14MigrationIntegrationTest {
    private static final String DATABASE = "kanban_v14_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    private static PostgreSQLContainer container;
    private static String url;
    /** Comentarios justo después de migrar, antes de que las pruebas inserten los suyos. */
    private static long commentsAfterMigration;
    private static final UUID OWNER = UUID.randomUUID(), BOARD = UUID.randomUUID(), OTHER_BOARD = UUID.randomUUID();
    private static final UUID COLUMN = UUID.randomUUID(), TASK = UUID.randomUUID();

    @BeforeAll
    static void migrateAndSeed() throws SQLException {
        container = PostgresTestContainer.get();
        try (Connection admin = DriverManager.getConnection(container.getJdbcUrl(), container.getUsername(), container.getPassword());
             Statement st = admin.createStatement()) {
            st.execute("CREATE DATABASE " + DATABASE);
        }
        url = container.getJdbcUrl().replace("/" + container.getDatabaseName(), "/" + DATABASE);
        // Hasta V12: la última que hay seguro en esta rama y en la de la 3-2 (V13). V14 es la siguiente que se aplica.
        flyway("12").migrate();
        try (Connection c = connect()) {
            c.setAutoCommit(false);
            exec(c, "INSERT INTO app_user(id, username, password_hash, display_name, role, email) VALUES (?, 'v14', 'h', 'U', 'USER', 'v14@test.local')", OWNER);
            for (UUID board : new UUID[] {BOARD, OTHER_BOARD}) {
                exec(c, "INSERT INTO board(id, owner_id, name) VALUES (?, ?, 'Existente')", board, OWNER);
                exec(c, "INSERT INTO board_member(board_id, user_id, " + String.join(", ", permissionColumns()) + ") VALUES (?, ?, "
                        + String.join(", ", java.util.Collections.nCopies(permissionColumns().size(), "TRUE")) + ")", board, OWNER);
                exec(c, "INSERT INTO board_coordination(board_id) VALUES (?)", board);
            }
            exec(c, "INSERT INTO board_column(id, board_id, name, position) VALUES (?, ?, 'Todo', 0)", COLUMN, BOARD);
            exec(c, "INSERT INTO task(id, board_id, column_id, code, title, position, version, created_at, updated_at) "
                    + "VALUES (?, ?, ?, 'OLD-1', 'Activa', 0, 7, now(), now())", TASK, BOARD, COLUMN);
            c.commit();
        }
        flyway(null).migrate();
        commentsAfterMigration = count("select count(*) from task_comment");
    }

    @AfterAll
    static void dropDatabase() throws SQLException {
        try (Connection admin = DriverManager.getConnection(container.getJdbcUrl(), container.getUsername(), container.getPassword());
             Statement st = admin.createStatement()) {
            st.execute("DROP DATABASE IF EXISTS " + DATABASE + " WITH (FORCE)");
        }
    }

    @Test
    void lasTareasExistentesQuedanSinComentariosYSinCambios() throws SQLException {
        assertThat(count("select count(*) from flyway_schema_history where version = '14' and success")).isEqualTo(1);
        assertThat(commentsAfterMigration).isZero();
        assertThat(count("select count(*) from task where id = '" + TASK + "' and version = 7")).isEqualTo(1);
    }

    @Test
    void laBaseHaceCumplirSusReglas() throws SQLException {
        try (Connection c = connect()) {
            UUID ok = insert(c, BOARD, "Hola");
            assertThat(count("select count(*) from task_comment where id = '" + ok + "' and version = 0 and edited_at is null"))
                    .isEqualTo(1);
            insert(c, BOARD, "x".repeat(5000));
            assertThatThrownBy(() -> insert(c, BOARD, "x".repeat(5001))).hasMessageContaining("chk_task_comment_body");
            // La base solo frena textos de espacios (btrim); los saltos de línea y tabuladores ya los recorta el servidor.
            assertThatThrownBy(() -> insert(c, BOARD, "   ")).hasMessageContaining("chk_task_comment_body");
            assertThatThrownBy(() -> insert(c, OTHER_BOARD, "De otro tablero")).hasMessageContaining("fk_task_comment_task");
            assertThatThrownBy(() -> exec(c, "INSERT INTO task_comment(id, task_id, board_id, author_id, body, created_at) "
                    + "VALUES (?, ?, ?, ?, 'x', now())", UUID.randomUUID(), TASK, BOARD, UUID.randomUUID()))
                    .hasMessageContaining("fk_task_comment_author");
            assertThatThrownBy(() -> exec(c, "UPDATE task_comment SET version = -1 WHERE id = ?", ok))
                    .hasMessageContaining("chk_task_comment_version");
            // Un autor que no es propietario de nada: solo lo retiene su comentario.
            UUID author = UUID.randomUUID();
            exec(c, "INSERT INTO app_user(id, username, password_hash, display_name, role, email) "
                    + "VALUES (?, 'v14-autor', 'h', 'A', 'USER', 'v14-autor@test.local')", author);
            exec(c, "INSERT INTO task_comment(id, task_id, board_id, author_id, body, created_at) VALUES (?, ?, ?, ?, 'x', now())",
                    UUID.randomUUID(), TASK, BOARD, author);
            assertThatThrownBy(() -> exec(c, "DELETE FROM app_user WHERE id = ?", author))
                    .hasMessageContaining("fk_task_comment_author");
        }
    }

    @Test
    void eliminarLaTareaBorraSusComentarios() throws SQLException {
        try (Connection c = connect()) {
            UUID task = UUID.randomUUID();
            exec(c, "INSERT INTO task(id, board_id, column_id, code, title, position, version, created_at, updated_at) "
                    + "VALUES (?, ?, ?, 'DEL-1', 'Para borrar', 1, 0, now(), now())", task, BOARD, COLUMN);
            exec(c, "INSERT INTO task_comment(id, task_id, board_id, author_id, body, created_at) VALUES (?, ?, ?, ?, 'x', now())",
                    UUID.randomUUID(), task, BOARD, OWNER);
            exec(c, "DELETE FROM task WHERE id = ?", task);
            assertThat(count("select count(*) from task_comment where task_id = '" + task + "'")).isZero();
        }
    }

    private static UUID insert(Connection c, UUID board, String body) throws SQLException {
        UUID id = UUID.randomUUID();
        exec(c, "INSERT INTO task_comment(id, task_id, board_id, author_id, body, created_at) VALUES (?, ?, ?, ?, ?, now())",
                id, TASK, board, OWNER, body);
        return id;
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

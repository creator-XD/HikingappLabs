package org.example.repository;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

final class JdbcSchema {
    private JdbcSchema() {
    }

    static void initialize(Connection connection) throws SQLException {
        runScript(connection, "/database-schema.sql");
        try (Statement statement = connection.createStatement()) {
            if (!hasColumn(statement, "expeditions", "approved_by_email")) {
                statement.executeUpdate("ALTER TABLE expeditions ADD COLUMN approved_by_email TEXT REFERENCES users(email)");
            }
            if (!hasColumn(statement, "expedition_members", "account_email")) {
                statement.executeUpdate("ALTER TABLE expedition_members ADD COLUMN account_email TEXT REFERENCES users(email)");
                statement.executeUpdate("""
                        INSERT INTO users (email, display_name)
                        SELECT email, MIN(display_name) FROM expedition_members
                        WHERE email IS NOT NULL AND trim(email) <> ''
                        GROUP BY email
                        ON CONFLICT (email) DO NOTHING
                        """);
                statement.executeUpdate("""
                        UPDATE expedition_members AS m SET account_email = email
                        WHERE email IS NOT NULL AND trim(email) <> ''
                          AND member_order = (
                            SELECT MIN(other.member_order) FROM expedition_members other
                            WHERE other.expedition_id = m.expedition_id AND other.email = m.email
                          )
                        """);
            }
        }
        runScript(connection, "/planning-schema.sql");
    }

    private static boolean hasColumn(Statement statement, String table, String column) throws SQLException {
        try (var rows = statement.executeQuery("SELECT * FROM " + table + " WHERE 1 = 0")) {
            var metadata = rows.getMetaData();
            for (int i = 1; i <= metadata.getColumnCount(); i++) {
                if (column.equalsIgnoreCase(metadata.getColumnName(i))) {
                    return true;
                }
            }
            return false;
        }
    }

    private static void runScript(Connection connection, String resource) throws SQLException {
        try (InputStream input = JdbcSchema.class.getResourceAsStream(resource)) {
            if (input == null) {
                throw new SQLException("SQL схема не найдена: " + resource);
            }
            String script = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            try (Statement statement = connection.createStatement()) {
                for (String sql : script.split(";")) {
                    if (!sql.isBlank()) {
                        statement.execute(sql);
                    }
                }
            }
        } catch (IOException ex) {
            throw new SQLException("Ошибка чтения SQL схемы " + resource, ex);
        }
    }
}


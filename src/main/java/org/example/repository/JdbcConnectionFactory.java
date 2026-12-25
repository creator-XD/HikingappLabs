package org.example.repository;

import org.example.config.DatabaseSettings;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Properties;

/**
 * Соединение с нужной СУБД
 */
public final class JdbcConnectionFactory {
    private final DatabaseSettings settings;

    public JdbcConnectionFactory(DatabaseSettings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    //открываем JDBC соединение с выбранной СУБД
    public Connection openConnection() throws SQLException {
        return switch (settings.platform()) {
            case POSTGRESQL -> DriverManager.getConnection(
                    settings.url(), settings.username(), settings.password());

            case SQLITE -> {
                Properties properties = new Properties();
                //включаем проверку внешних ключей для SQLite
                properties.setProperty("foreign_keys", "true");
                yield DriverManager.getConnection(settings.url(), properties);
            }
        };
    }
}
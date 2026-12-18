package org.example.config;

import org.example.Constants;

import java.io.IOException;
import java.io.Reader;
import java.util.Locale;
import java.util.Properties;

public final class DatabaseConfig {
    private DatabaseConfig() {
    }

    //читаем конфигурацию и выбираем настройки нужной СУБД
    public static DatabaseSettings load() throws IOException {
        Properties properties = new Properties();

        try (Reader reader = ConfigFiles.open(
                Constants.DATABASE_CONFIG_PATH_PROPERTY,
                Constants.DEFAULT_DATABASE_CONFIG_RESOURCE)) {
            properties.load(reader);
        }

        String platformName = required(properties, "db.platform").toLowerCase(Locale.ROOT);
        DatabasePlatform platform;

        try {
            platform = DatabasePlatform.valueOf(platformName.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IOException("Неизвестная платформа БД: " + platformName, ex);
        }

        String prefix = "db." + platformName + ".";
        String url = required(properties, prefix + "url");

        if (!url.startsWith("jdbc:" + platformName + ":")) {
            throw new IOException("JDBC URL не соответствует выбранной платформе");
        }

        return switch (platform) {
            case POSTGRESQL -> new DatabaseSettings(
                    platform,
                    url,
                    required(properties, prefix + "user"),
                    properties.getProperty(prefix + "password", "")
            );
            case SQLITE -> new DatabaseSettings(platform, url, "", "");
        };
    }

    //проверяем обязательную настройку
    private static String required(Properties properties, String key) throws IOException {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IOException("Не указана настройка БД: " + key);
        }
        return value.strip();
    }
}
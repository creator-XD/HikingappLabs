package org.example.config;

//настройки подключения к выбранной СУБД
public record DatabaseSettings(
        DatabasePlatform platform,
        String url,
        String username,
        String password
) {
}
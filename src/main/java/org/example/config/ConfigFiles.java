package org.example.config;

import org.example.Constants;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Выбор внешнего или встроенного файла
 */
final class ConfigFiles {
    private ConfigFiles() {
    }

    static Reader open(String defaultResource) throws IOException {
        return open(Constants.CONFIG_PATH_PROPERTY, defaultResource);
    }

    //открываем внешний или встроенный файл настроек
    static Reader open(String configPathProperty, String defaultResource) throws IOException {
        String externalPath = System.getProperty(configPathProperty);

        if (externalPath != null && !externalPath.isBlank()) {
            try {
                return Files.newBufferedReader(Path.of(externalPath), StandardCharsets.UTF_8);
            } catch (InvalidPathException ex) {
                throw new IOException("Некорректный путь в настройке " + configPathProperty, ex);
            }
        }

        InputStream resource = ConfigFiles.class.getResourceAsStream("/" + defaultResource);
        if (resource == null) {
            throw new IOException("Файл настроек не найден в ресурсах: " + defaultResource);
        }

        return new InputStreamReader(resource, StandardCharsets.UTF_8);
    }

    static Properties loadProperties(String configPathProperty, String defaultResource) throws IOException {
        var properties = new Properties();
        try (Reader reader = open(configPathProperty, defaultResource)) {
            properties.load(reader);
            return properties;
        } catch (IllegalArgumentException ex) {
            throw new IOException("Некорректный формат настроек " + defaultResource, ex);
        }
    }
}

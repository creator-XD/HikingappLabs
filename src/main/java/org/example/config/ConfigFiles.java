package org.example.config;

import org.example.Constants;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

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
            return Files.newBufferedReader(Path.of(externalPath), StandardCharsets.UTF_8);
        }

        InputStream resource = ConfigFiles.class.getResourceAsStream("/" + defaultResource);
        if (resource == null) {
            throw new IOException("Файл настроек не найден в ресурсах: " + defaultResource);
        }

        return new InputStreamReader(resource, StandardCharsets.UTF_8);
    }
}
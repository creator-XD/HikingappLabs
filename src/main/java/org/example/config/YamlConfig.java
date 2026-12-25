package org.example.config;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import org.example.Constants;

import java.io.IOException;
import java.io.Reader;

/**
 * Чтение YAML
 */
public final class YamlConfig {
    private static final YAMLMapper MAPPER = new YAMLMapper();

    private YamlConfig() {
    }
    /*
    используем общий метод чтобы открыть файл настроек
    разбираем YAML сохраняя вложенные разделы списки и словари
     */
    public static EnvironmentSettings load() throws IOException {
        try (Reader reader = ConfigFiles.open(Constants.DEFAULT_YAML_RESOURCE)) {
            EnvironmentSettings settings = MAPPER.readValue(reader, EnvironmentSettings.class);
            if (settings == null) {
                throw new IOException("Файл настроек YAML не содержит данных");
            }
            return settings;
        } catch (JsonProcessingException ex) {
            throw new IOException("Некорректные настройки YAML", ex);
        }
    }
}

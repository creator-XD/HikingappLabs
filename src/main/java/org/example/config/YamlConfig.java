package org.example.config;

import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import org.example.Constants;

import java.io.IOException;
import java.io.Reader;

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
            return MAPPER.readValue(reader, EnvironmentSettings.class);
        }
    }
}
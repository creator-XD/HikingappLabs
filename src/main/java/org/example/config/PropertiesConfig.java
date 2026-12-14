package org.example.config;

import org.example.Constants;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public final class PropertiesConfig {
    private PropertiesConfig() {
    }
    //настройки из внешнего или из внутреннего файла
    public static Properties load() throws IOException {
        Properties properties = new Properties();

        try (Reader reader = ConfigFiles.open(Constants.DEFAULT_CONFIG_RESOURCE)) {
            properties.load(reader);
        }

        return properties;
    }

    //превращаем строку с элементами через запятую в список
    public static List<String> getList(Properties settings, String key) {
        String value = settings.getProperty(key, "");
        return Arrays.stream(value.split(","))
                .map(String::strip)
                .filter(item -> !item.isEmpty())
                .toList();
    }
    //собираем настройки с общим префиксом в словарь
    public static Map<Integer, String> getIntegerMap(Properties settings, String prefix) {
        String keyPrefix = prefix + ".";
        return settings.stringPropertyNames().stream()
                .filter(key -> key.startsWith(keyPrefix))
                .collect(Collectors.toUnmodifiableMap(
                        key -> Integer.parseInt(key.substring(keyPrefix.length())),
                        settings::getProperty
                ));
    }
}
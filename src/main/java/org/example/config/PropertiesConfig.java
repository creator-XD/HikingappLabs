package org.example.config;

import org.example.Constants;

import java.io.IOException;
import java.util.Properties;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Чтение Properties
 */
public final class PropertiesConfig {
    private PropertiesConfig() {
    }
    //настройки из внешнего или из внутреннего файла
    public static Properties load() throws IOException {
        return ConfigFiles.loadProperties(Constants.CONFIG_PATH_PROPERTY, Constants.DEFAULT_CONFIG_RESOURCE);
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

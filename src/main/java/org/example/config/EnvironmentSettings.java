package org.example.config;

import java.util.List;
import java.util.Map;

/**
 *Результат чтения YAML и XML
 */
public record EnvironmentSettings(
        String dataDirectory,
        List<String> equipmentCategories,
        Map<Integer, String> routeDifficulty
) {
}
package org.example.config;

import org.example.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class YamlConfigTest {
    private String previousConfigPath;

    @BeforeEach
    void clearConfigPath() {
        previousConfigPath = System.clearProperty(Constants.CONFIG_PATH_PROPERTY);
    }

    @AfterEach
    void restoreConfigPath() {
        if (previousConfigPath == null) {
            System.clearProperty(Constants.CONFIG_PATH_PROPERTY);
        } else {
            System.setProperty(Constants.CONFIG_PATH_PROPERTY, previousConfigPath);
        }
    }
    /*
    без пути к внешнему файлу читаем встроенный YAML
    проверяем каталог данных порядок категорий и названия уровней сложности
     */
    @Test
    void loadsDefaultYaml() throws IOException {
        EnvironmentSettings settings = YamlConfig.load();

        assertEquals("data", settings.dataDirectory());
        assertEquals(List.of("Палатки", "Горелки", "Аптечки"), settings.equipmentCategories());
        assertEquals(Map.of(1, "Лёгкий", 2, "Средний", 3, "Сложный"), settings.routeDifficulty());
    }
    /*
     создаём временный YAML и задаём его путь через свойство JVM
     проверяем что каталог категории и уровни сложности взяты из этого файла
     */
    @Test
    void loadsExternalYaml(@TempDir Path tempDir) throws IOException {
        Path configFile = tempDir.resolve("custom.yml");
        Files.writeString(configFile, """
                dataDirectory: custom-data
                equipmentCategories:
                  - Горелки
                routeDifficulty:
                  3: Сложный
                """);
        System.setProperty(Constants.CONFIG_PATH_PROPERTY, configFile.toString());

        EnvironmentSettings settings = YamlConfig.load();

        assertEquals("custom-data", settings.dataDirectory());
        assertEquals(List.of("Горелки"), settings.equipmentCategories());
        assertEquals(Map.of(3, "Сложный"), settings.routeDifficulty());
    }

    @Test
    void reportsNullYamlAsIoError(@TempDir Path tempDir) throws IOException {
        Path configFile = tempDir.resolve("empty.yml");
        Files.writeString(configFile, "null\n");
        System.setProperty(Constants.CONFIG_PATH_PROPERTY, configFile.toString());

        IOException error = assertThrows(IOException.class, YamlConfig::load);
        assertTrue(error.getMessage().contains("не содержит данных"));
    }
}

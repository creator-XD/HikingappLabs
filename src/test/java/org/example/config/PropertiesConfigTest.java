package org.example.config;
import org.example.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class PropertiesConfigTest {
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
     проверяем что без пути к внешнему файлу загрузчик читает
     встроенный environment.properties и получает data.dir=data
     */

    @Test
    void loadsDefaultResource() throws IOException {
        Properties settings = PropertiesConfig.load();

        assertEquals("data", settings.getProperty(Constants.DATA_DIRECTORY_KEY));
    }
    /*
     создаю временный файл с data.dir=external-data и задаём его путь через свойство JVM
     проверяем что загрузчик вернул значение из этого файла
     */
    @Test
    void loadsExternalFile(@TempDir Path tempDir) throws IOException {
        Path configFile = tempDir.resolve("custom.properties");
        Files.writeString(configFile, "data.dir=external-data\n");
        System.setProperty(Constants.CONFIG_PATH_PROPERTY, configFile.toString());

        Properties settings = PropertiesConfig.load();

        assertEquals("external-data", settings.getProperty(Constants.DATA_DIRECTORY_KEY));
    }

    @Test
    void reportsInvalidConfigPathAsIoError() {
        System.setProperty(Constants.CONFIG_PATH_PROPERTY, "invalid\0path");
        IOException error = assertThrows(IOException.class, PropertiesConfig::load);
        assertTrue(error.getMessage().contains(Constants.CONFIG_PATH_PROPERTY));
        assertInstanceOf(InvalidPathException.class, error.getCause());
    }

    @Test
    void reportsMalformedPropertiesAsIoError(@TempDir Path tempDir) throws IOException {
        Path configFile = tempDir.resolve("invalid.properties");
        Files.writeString(configFile, "data.dir=\\uXYZ0\n");
        System.setProperty(Constants.CONFIG_PATH_PROPERTY, configFile.toString());

        IOException error = assertThrows(IOException.class, PropertiesConfig::load);
        assertTrue(error.getMessage().contains("Некорректный формат настроек"));
        assertInstanceOf(IllegalArgumentException.class, error.getCause());
    }

    //проверяем что категории разделились по запятым
    @Test
    void readsEquipmentCategories() throws IOException {
        Properties settings = PropertiesConfig.load();

        assertEquals(
                List.of("Палатки", "Горелки", "Аптечки"),
                PropertiesConfig.getList(settings, Constants.EQUIPMENT_CATEGORIES_KEY)
        );
    }
    //проверяем что номера уровней стали целочисленными ключами
    @Test
    void readsRouteDifficultyLabels() throws IOException {
        Properties settings = PropertiesConfig.load();

        assertEquals(
                Map.of(1, "Лёгкий", 2, "Средний", 3, "Сложный"),
                PropertiesConfig.getIntegerMap(settings, Constants.ROUTE_DIFFICULTY_PREFIX)
        );
    }
}

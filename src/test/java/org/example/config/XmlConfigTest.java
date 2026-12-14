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

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class XmlConfigTest {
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

    // встроенные XML и YAML должны давать одинаковые каталог список и словарь
    @Test
    void loadsSameSettingsFromDefaultXmlAndYaml() throws IOException {
        assertEquals(YamlConfig.load(), XmlConfig.load());
    }

    //временный XML содержит другие значения, чтобы проверить выбор внешнего файла
    @Test
    void loadsExternalXml(@TempDir Path tempDir) throws IOException {
        Path configFile = tempDir.resolve("custom.xml");
        Files.writeString(configFile, """
                <environment>
                    <dataDirectory>custom-data</dataDirectory>
                    <equipmentCategory>Горелки</equipmentCategory>
                    <difficultyLevel>
                        <number>3</number>
                        <label>Сложный</label>
                    </difficultyLevel>
                </environment>
                """);
        System.setProperty(Constants.CONFIG_PATH_PROPERTY, configFile.toString());

        EnvironmentSettings expected = new EnvironmentSettings(
                "custom-data",
                List.of("Горелки"),
                Map.of(3, "Сложный")
        );

        assertEquals(expected, XmlConfig.load());
    }
}
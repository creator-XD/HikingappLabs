package org.example;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.example.config.YamlConfig;
import java.io.IOException;
import java.util.Properties;

import org.example.config.PropertiesConfig;



public class HikingAppClient {
    private static final Logger LOGGER = LogManager.getLogger(HikingAppClient.class);

    public HikingAppClient() {
        LOGGER.debug("HikingApp client created");
    }

    private void logBasicSystemInfo() {
        LOGGER.info("HikingApp started");
        LOGGER.info("Java version: {}", System.getProperty("java.version"));
    }


    public static void main(String[] args) {
        HikingAppClient client = new HikingAppClient();
        client.logBasicSystemInfo();

        try {
            var settings = YamlConfig.load();
            LOGGER.info("Data directory: {}", settings.dataDirectory());
            LOGGER.info("Equipment categories: {}", settings.equipmentCategories());
            LOGGER.info("Route difficulty: {}", settings.routeDifficulty());
        } catch (IOException e) {
            LOGGER.error("Cannot load application settings", e);
        }
    }
}
package org.example;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.example.config.YamlConfig;
import java.io.IOException;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import org.example.model.HistoryContent;
import org.example.model.User;
import org.example.repository.MongoHistoryRepository;
import org.example.service.ExpeditionService;

import java.time.LocalDate;




public class HikingAppClient {
    private static final Logger LOGGER = LogManager.getLogger(HikingAppClient.class);

    public HikingAppClient() {
        LOGGER.debug("HikingApp client created");
    }

    private void logBasicSystemInfo() {
        LOGGER.info("HikingApp started");
        LOGGER.info("Java version: {}", System.getProperty("java.version"));
    }

    //создаем демонстрационный поход с записью истории в MongoDB
    private void runHistoryDemo() {
        try (MongoClient mongoClient = MongoClients.create(
                "mongodb://127.0.0.1:27017/?serverSelectionTimeoutMS=3000"
        )) {
            var repository = new MongoHistoryRepository(mongoClient.getDatabase("hikingapp"));
            var service = new ExpeditionService(repository);
            LocalDate start = LocalDate.now().plusDays(1);

            HistoryContent history = service.createDraft(
                    new User("Маша", "masha@example.com"),
                    "Таганай", start, start.plusDays(2)
            );
            LOGGER.info("History saved to MongoDB: {}", history.getId());
        }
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
        // запускаем демонстрацию по аргументу из IntelliJ
        if (args.length == 1 && "--demo-history".equals(args[0])) {
            client.runHistoryDemo();
        }
    }
}
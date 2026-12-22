package org.example;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.example.config.YamlConfig;
import java.io.IOException;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import org.example.model.HistoryContent;
import org.example.model.User;
import org.example.repository.InMemoryUserRepository;
import org.example.repository.MongoHistoryRepository;
import org.example.repository.UserRepository;
import org.example.service.ExpeditionService;
import org.example.model.Expedition;
import org.example.model.ExpeditionRole;
import org.example.repository.ExpeditionFileRepository;
import org.example.repository.CsvExpeditionRepository;
import org.example.repository.XmlExpeditionRepository;

import java.nio.file.Files;
import java.nio.file.Path;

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
            //регистрируем автора похода
            User author = new User("Маша", "masha@example.com");
            UserRepository users = new InMemoryUserRepository();
            users.save(author);

            var service = new ExpeditionService(users, repository);
            LocalDate start = LocalDate.now().plusDays(1);

            HistoryContent history = service.createDraft(
                    author.getEmail(), "Таганай", start, start.plusDays(2)
            );
            LOGGER.info("History saved to MongoDB: {}", history.getId());
        }
    }
    //демонстрируем работу CSV и XML репозиториев
    private void runFileDemo() {
        try {
            Path demoDir = Files.createTempDirectory("hikingapp-lab5-");
            LOGGER.info("Demo directory: {}", demoDir);

            LocalDate start = LocalDate.now().plusDays(1);

            Expedition first = new Expedition(
                    "Таганай", start, start.plusDays(2), 12000L, 800L, 16000L);
            first.addMember(new User("Маша", "masha@example.com"), ExpeditionRole.LEADER);

            Expedition second = new Expedition("Алтай", start, start.plusDays(3));

            demoRepository("CSV",
                    new CsvExpeditionRepository(demoDir.resolve("expeditions.csv")), first, second);

            demoRepository("XML",
                    new XmlExpeditionRepository(demoDir.resolve("expeditions.xml")), first, second);

        } catch (IOException e) {
            LOGGER.error("Cannot run file repository demo", e);
        }
    }

    //выполняем CRUD операции через общий интерфейс
    private void demoRepository(String format, ExpeditionFileRepository repository,
                                Expedition first, Expedition second) throws IOException {
        repository.initDataSource();

        repository.create(first);
        repository.create(second);
        LOGGER.info("{} CREATE: {} expeditions", format, repository.findAll().size());

        Expedition restored = repository.findById(first.getId()).orElseThrow();
        LOGGER.info("{} READ: {} ({})", format, restored.getTitle(), restored.getId());

        restored.addMember(new User("Иван", "ivan@example.com"), ExpeditionRole.MEMBER);
        boolean updated = repository.update(restored);
        Expedition actual = repository.findById(first.getId()).orElseThrow();
        LOGGER.info("{} UPDATE: {}, members: {}", format, updated, actual.getMembers().size());

        boolean deleted = repository.deleteById(second.getId());
        LOGGER.info("{} DELETE: {}, removed: {}, remaining: {}", format, deleted,
                repository.findById(second.getId()).isEmpty(), repository.findAll().size());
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
        } else if (args.length == 1 && "--demo-files".equals(args[0])) {
            client.runFileDemo();
        }
    }
}

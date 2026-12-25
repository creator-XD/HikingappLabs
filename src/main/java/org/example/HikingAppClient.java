package org.example;

import com.mongodb.MongoException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.example.config.DatabaseConfig;
import org.example.config.DatabasePlatform;
import org.example.config.DatabaseSettings;
import org.example.config.YamlConfig;
import java.io.IOException;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import org.bson.codecs.configuration.CodecConfigurationException;
import org.example.model.ApprovalStatus;
import org.example.model.ExpeditionState;
import org.example.model.ExpeditionStatus;
import org.example.model.HistoryContent;
import org.example.model.User;
import org.example.repository.InMemoryUserRepository;
import org.example.repository.JdbcConnectionFactory;
import org.example.repository.JdbcExpeditionRepository;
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
import java.sql.SQLException;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;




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
                System.getenv().getOrDefault(Constants.MONGO_URI_ENV, Constants.DEFAULT_MONGO_URI)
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
        } catch (MongoException | CodecConfigurationException ex) {
            LOGGER.error("Cannot run MongoDB history demo", ex);
        } catch (IllegalArgumentException ex) {
            LOGGER.error("Invalid settings or data for MongoDB history demo");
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
        logAddedMembers(format, first, 0);
        logAddedMembers(format, second, 0);

        Expedition restored = readDemoExpedition(repository, first.getId());
        LOGGER.info("{} READ: {} ({})", format, restored.getTitle(), restored.getId());

        int previousMemberCount = restored.getMembers().size();
        restored.addMember(new User("Иван", "ivan@example.com"), ExpeditionRole.MEMBER);
        restored.addMember(new User("Иваsн", "ivdan@example.com"), ExpeditionRole.MEMBER);
        restored.addMember(new User("Иваaн", "ivgan@example.com"), ExpeditionRole.MEMBER);
        boolean updated = repository.update(restored);

        Expedition actual = readDemoExpedition(repository, first.getId());
        LOGGER.info("{} UPDATE: {}, members: {}", format, updated, actual.getMembers().size());
        if (updated) {
            logAddedMembers(format, actual, previousMemberCount);
        }

        if (actual.removeMemberByEmail("ivan@example.com")) {
            boolean saved = repository.update(actual);
            LOGGER.info("{} REMOVE MEMBER: {}, members: {}",
                    format, saved, readDemoExpedition(repository, actual.getId()).getMembers().size());
        }

        restored.addMember(new User("Паша", "pasha@example.com"), ExpeditionRole.MEMBER);

        boolean deleted = repository.deleteById(second.getId());
        LOGGER.info("{} DELETE: {}, removed: {}, remaining: {}", format, deleted,
                repository.findById(second.getId()).isEmpty(), repository.findAll().size());

        LocalDate start = first.getStartDate();
        Expedition newExpedition = new Expedition("Тестовый", start, start.plusDays(2));

        repository.create(newExpedition);
        LOGGER.info("{} CREATE TEST: {}, expeditions: {}",
                format, newExpedition.getTitle(), repository.findAll().size());
    }

    private Expedition readDemoExpedition(ExpeditionFileRepository repository, UUID id) throws IOException {
        return repository.findById(id)
                .orElseThrow(() -> new IOException("Поход не найден в демонстрационном хранилище: " + id));
    }

    //выводим в лог участников, сохранённых при создании или обновлении похода
    private void logAddedMembers(String format, Expedition expedition, int previousMemberCount) {
        var members = expedition.getMembers();
        for (int i = previousMemberCount; i < members.size(); i++) {
            var member = members.get(i);
            LOGGER.info("{} ADD MEMBER: {} ({}), expedition: {}",
                    format, member.getUser().getDisplayName(), member.getRole(), expedition.getTitle());
        }
    }

    //сохраняем поход с участниками для демонстрации ЛР7 в DBeaver
    private void runDatabaseDemo() {
        try {
            DatabaseSettings settings = DatabaseConfig.load();
            if (settings.platform() != DatabasePlatform.POSTGRESQL) {
                LOGGER.warn("--demo-db requires db.platform=postgresql");
                return;
            }

            String schema = "hikingapp_demo";
            var connectionFactory = new JdbcConnectionFactory(settings);
            try (var connection = connectionFactory.openConnection();
                 var statement = connection.createStatement()) {
                statement.execute("CREATE SCHEMA IF NOT EXISTS " + schema);
            }

            //направляем SQL-запросы репозитория в демонстрационную схему
            String url = settings.url();
            String separator = url.contains("?") ? "&" : "?";
            var demoSettings = new DatabaseSettings(settings.platform(),
                    url + separator + "currentSchema=" + schema,
                    settings.username(), settings.password());
            var repository = new JdbcExpeditionRepository(new JdbcConnectionFactory(demoSettings));
            repository.initDataSource();

            //повторный запуск находит поход по тому же UUID
            UUID id = UUID.fromString("0c5d0f40-8dfd-4ed1-8bee-9dfeebc68437");
            var existing = repository.findById(id);
            if (existing.isPresent()) {
                LOGGER.info("PostgreSQL demo already has {} ({}) in {}", existing.get().getTitle(), id, schema);
                return;
            }

            LocalDate start = LocalDate.of(2027, 2, 6);
            Expedition expedition = new Expedition(new ExpeditionState(
                    id, "Зюраткуль", ExpeditionStatus.DRAFT, start, start.plusDays(2),
                    ApprovalStatus.NOT_APPROVED, null, null, null, null, null, null, null, List.of()));
            expedition.addMember(new User("Анна", "anna@example.com"), ExpeditionRole.LEADER);
            expedition.addMember(new User("Олег", "oleg@example.com"), ExpeditionRole.MEMBER);
            repository.create(expedition);

            LOGGER.info("PostgreSQL CREATE: {} ({}) in {}", expedition.getTitle(), id, schema);
            logAddedMembers("PostgreSQL", expedition, 0);
        } catch (IOException | SQLException e) {
            LOGGER.error("Cannot run PostgreSQL repository demo", e);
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
        } else if (args.length == 1 && "--demo-files".equals(args[0])) {
            client.runFileDemo();
        } else if (args.length == 1 && "--demo-db".equals(args[0])) {
            client.runDatabaseDemo();
        }
    }
}

package org.example.repository;

import com.mongodb.MongoException;
import com.mongodb.MongoWriteException;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoDatabase;
import org.bson.Document;
import org.example.TestBase;
import org.example.history.ExpeditionSnapshot;
import org.example.model.HistoryContent;
import org.example.model.HistoryStatus;
import org.example.model.User;
import org.example.service.ExpeditionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.format.DateTimeParseException;
import java.util.UUID;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MongoHistoryRepositoryTest extends TestBase {

    private MongoClient client;
    private MongoDatabase database;
    private HistoryRepository repository;
    private User author;
    private UserRepository users;

    //подготавливаем отдельную базу и автора перед каждым тестом
    @BeforeEach
    void setUp() {
        String databaseName = "hikingapp_test_" + UUID.randomUUID().toString().replace("-", "");
        client = MongoClients.create("mongodb://127.0.0.1:27017/?serverSelectionTimeoutMS=3000");
        database = client.getDatabase(databaseName);
        repository = new MongoHistoryRepository(database);

        author = newAuthor();
        users = new InMemoryUserRepository();
        users.save(author);
    }

    //удаляем тестовую базу и закрываем соединение после каждого теста
    @AfterEach
    void cleanUp() {
        try {
            if (database != null) {
                database.drop();
            }
        } finally {
            if (client != null) {
                client.close();
            }
        }
    }

    //проверяем что запись истории можно сохранить и прочитать по её UUID
    @Test
    void savesAndReadsDraftHistory() {
        ExpeditionService service = new ExpeditionService(users, repository);
        HistoryContent expected = service.createDraft(
                author.getEmail(), "Таганай", START_DATE, END_DATE
        );

        HistoryContent actual = repository.findById(expected.getId())
                .orElseThrow(() -> new AssertionError("Запись не найдена в MongoDB"));

        //сверяем метаданные операции и весь снимок похода
        assertEquals(expected.getId(), actual.getId());
        assertEquals(expected.getCreatedDate(), actual.getCreatedDate());
        assertEquals("Expedition", actual.getClassName());
        assertEquals(author.getDisplayName(), actual.getActor());
        assertEquals("createDraft", actual.getMethodName());
        assertEquals(HistoryStatus.SUCCESS, actual.getStatus());
        assertEquals(expected.getObject(), actual.getObject());
    }

    //проверяем что запрос учитывает и название и тип объекта
    @Test
    void findsExpeditionHistoryByTitle() {
        ExpeditionService service = new ExpeditionService(users);
        HistoryContent expected = service.createDraft(author.getEmail(), "Таганай", START_DATE, END_DATE);
        repository.save(expected);
        repository.save(service.createDraft(author.getEmail(), "Алтай", START_DATE, END_DATE));

        //запись другого типа с тем же названием проверяет фильтр по className
        repository.save(new HistoryContent(
                "Route", author.getDisplayName(), "createRoute",
                Map.of("title", "Таганай"), HistoryStatus.SUCCESS
        ));

        List<UUID> foundIds = repository.findExpeditionHistoryByTitle("Таганай")
                .stream()
                .map(HistoryContent::getId)
                .toList();

        assertEquals(List.of(expected.getId()), foundIds);
    }

    //проверяем что запись с повторяющимся UUID отклоняется без замены исходной
    @Test
    void rejectsDuplicateHistoryId() {
        HistoryContent original = newHistory("Таганай");
        repository.save(original);
        HistoryContent another = newHistory("Алтай");
        HistoryContent duplicate = new HistoryContent(
                original.getId(), another.getClassName(), another.getCreatedDate(),
                another.getActor(), another.getMethodName(), another.getObject(), another.getStatus()
        );

        assertThrows(MongoWriteException.class, () -> repository.save(duplicate));

        HistoryContent restored = repository.findById(original.getId()).orElseThrow();
        assertEquals(original.getObject(), restored.getObject());
        assertEquals(original.getCreatedDate(), restored.getCreatedDate());
        assertTrue(repository.findExpeditionHistoryByTitle("Алтай").isEmpty());
    }

    @Test
    void republishesPlanningSnapshotByIdWithoutCreatingDuplicates() {
        var target = new MongoHistoryRepository(database);
        var change = new HistoryContent("RouteVersion", author.getDisplayName(), "create",
                Map.of("path", List.of(Map.of("longitude", new java.math.BigDecimal("60.6"), "latitude", 56.8)),
                        "versionNumber", 1), HistoryStatus.SUCCESS);

        target.publish(change);
        target.publish(change);

        assertEquals(1, database.getCollection("history").countDocuments());
        var restored = target.findById(change.getId()).orElseThrow();
        assertEquals("RouteVersion", restored.getClassName());
        assertEquals(1, restored.getObject().get("versionNumber"));
        assertTrue(restored.getObject().containsKey("path"));
    }

    @Test
    void reportsInvalidMongoHistoryDataWithItsCause() {
        UUID id = UUID.randomUUID();
        database.getCollection("history").insertOne(new Document("_id", id.toString())
                .append("className", "Expedition")
                .append("createdDate", "invalid-date"));

        var error = assertThrows(MongoException.class, () -> repository.findById(id));
        assertTrue(error.getMessage().contains("Некорректная запись истории MongoDB"));
        assertInstanceOf(DateTimeParseException.class, error.getCause());
    }

    //проверяем что история с неизвестным UUID отсутствует
    @Test
    void returnsEmptyForUnknownId() {
        HistoryContent existing = newHistory("Таганай");
        repository.save(existing);

        assertTrue(repository.findById(UUID.randomUUID()).isEmpty());
    }

    //проверяем что поиск истории по отсутствующему названию возвращает пустой список
    @Test
    void returnsEmptyForUnknownTitle() {
        repository.save(newHistory("Таганай"));

        assertTrue(repository.findExpeditionHistoryByTitle("Алтай").isEmpty());
    }

    //проверяем обязательность аргументов методов репозитория
    @Test
    void rejectsNullArguments() {
        assertThrows(NullPointerException.class, () -> repository.save(null));
        assertThrows(NullPointerException.class, () -> repository.findById(null));
        assertThrows(NullPointerException.class, () -> repository.findExpeditionHistoryByTitle(null));
    }

    //создаём запись истории с помощью общих тестовых данных
    private HistoryContent newHistory(String title) {
        return new HistoryContent(
                "Expedition", author.getDisplayName(), "createDraft",
                ExpeditionSnapshot.toMap(newExpeditionWithLeader(title, author)), HistoryStatus.SUCCESS
        );
    }
}

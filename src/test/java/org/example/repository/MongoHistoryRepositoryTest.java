package org.example.repository;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoDatabase;
import org.example.model.HistoryContent;
import org.example.model.HistoryStatus;
import org.example.model.User;
import org.example.service.ExpeditionService;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.UUID;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MongoHistoryRepositoryTest {
    // проверяем что запись истории можно сохранить и прочитать по её UUID
    @Test
    void savesAndReadsDraftHistory() {
        // каждый запуск получает отдельную тестовую базу.
        String databaseName = "hikingapp_test_" + UUID.randomUUID().toString().replace("-", "");

        try (MongoClient client = MongoClients.create("mongodb://127.0.0.1:27017/?serverSelectionTimeoutMS=3000")) {
            MongoDatabase database = client.getDatabase(databaseName);
            try {
                HistoryRepository repository = new MongoHistoryRepository(database);
                ExpeditionService service = new ExpeditionService(repository);
                User author = new User("Маша", "masha@example.com");
                LocalDate startDate = LocalDate.of(2026, 6, 1);

                // создаём обычный черновик чтобы получить его запись истории
                HistoryContent expected = service.createDraft(
                        author, "Таганай", startDate, startDate.plusDays(2)
                );

                HistoryContent actual = repository.findById(expected.getId())
                        .orElseThrow(() -> new AssertionError("Запись не найдена в MongoDB"));

                // сверяем метаданные операции и весь снимок похода
                assertEquals(expected.getId(), actual.getId());
                assertEquals(expected.getCreatedDate(), actual.getCreatedDate());
                assertEquals("Expedition", actual.getClassName());
                assertEquals("Маша", actual.getActor());
                assertEquals("createDraft", actual.getMethodName());
                assertEquals(HistoryStatus.SUCCESS, actual.getStatus());
                assertEquals(expected.getObject(), actual.getObject());
            } finally {
                // удаляем тестовую базу даже при падении проверки
                database.drop();
            }
        }
    }
    //проверяем что запрос учитывает и название и тип объекта
    @Test
    void findsExpeditionHistoryByTitle() {
        String databaseName = "hikingapp_test_" + UUID.randomUUID().toString().replace("-", "");

        try (MongoClient client = MongoClients.create("mongodb://127.0.0.1:27017/?serverSelectionTimeoutMS=3000")) {
            MongoDatabase database = client.getDatabase(databaseName);
            try {
                HistoryRepository repository = new MongoHistoryRepository(database);
                ExpeditionService service = new ExpeditionService();
                User author = new User("Маша", "masha@example.com");
                LocalDate start = LocalDate.of(2026, 6, 1);

                HistoryContent expected = service.createDraft(author, "Таганай", start, start.plusDays(2));
                repository.save(expected);
                repository.save(service.createDraft(author, "Алтай", start, start.plusDays(2)));

                //запись другого типа с тем же названием проверяет фильтр по className
                repository.save(new HistoryContent(
                        "Route", "Маша", "createRoute",
                        Map.of("title", "Таганай"), HistoryStatus.SUCCESS
                ));

                List<UUID> foundIds = repository.findExpeditionHistoryByTitle("Таганай")
                        .stream()
                        .map(HistoryContent::getId)
                        .toList();

                assertEquals(List.of(expected.getId()), foundIds);
            } finally {
                database.drop();
            }
        }
    }
}
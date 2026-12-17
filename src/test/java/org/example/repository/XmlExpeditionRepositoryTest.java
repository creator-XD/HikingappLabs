package org.example.repository;

import org.example.history.ExpeditionSnapshot;
import org.example.model.ApprovalStatus;
import org.example.model.Expedition;
import org.example.model.ExpeditionRole;
import org.example.model.ExpeditionState;
import org.example.model.ExpeditionStatus;
import org.example.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class XmlExpeditionRepositoryTest {

    private static final LocalDate START_DATE = LocalDate.of(2026, 6, 1);

    @TempDir
    Path tempDir;

    private Path file;
    private ExpeditionFileRepository repository;

    //перед каждым тестом создаём новый XML файл
    @BeforeEach
    void setUp() throws IOException {
        file = tempDir.resolve("data").resolve("expeditions.xml");
        repository = new XmlExpeditionRepository(file);
        repository.initDataSource();
    }

    //проверяем создание XML файла с корневым элементом без походов
    @Test
    void initializesEmptyXmlFile() throws IOException {
        assertTrue(Files.isRegularFile(file));

        String xml = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(xml.contains("<expeditions"));
        assertTrue(repository.findAll().isEmpty());
    }

    //сохраняем поход с участниками и проверяем структуру XML и восстановленные данные
    @Test
    void savesAndRestoresExpeditionWithMembers() throws IOException {
        Expedition original = new Expedition(
                "Таганай <Урал> & Маршрут", START_DATE, START_DATE.plusDays(2),
                12000L, 800L, 16000L
        );
        original.addMember(new User("Маша", "masha@example.com"), ExpeditionRole.LEADER);
        original.addMember(new User("Иван \"Ваня\"", "ivan@example.com"), ExpeditionRole.MEMBER);

        repository.create(original);

        //проверяем что поход и участники записаны в виде XML элементов
        String xml = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(xml.contains("<expedition id=\"" + original.getId() + "\">"));
        assertTrue(xml.contains("<members>"));
        assertTrue(xml.contains("<member>"));
        assertTrue(xml.contains("<user>"));
        assertTrue(xml.contains("&lt;Урал&gt; &amp;"));

        ExpeditionFileRepository reopened = new XmlExpeditionRepository(file);
        reopened.initDataSource();

        Expedition restored = reopened.findById(original.getId()).orElseThrow();

        assertNotSame(original, restored);
        assertEquals(ExpeditionSnapshot.toMap(original), ExpeditionSnapshot.toMap(restored));

        for (var member : restored.getMembers()) {
            assertSame(restored, member.getExpedition());
        }
    }

    //проверяем что походы с одинаковым названием сохраняются отдельно
    @Test
    void findsAllExpeditionsWithSameTitle() throws IOException {
        Expedition first = newExpedition("Таганай");
        Expedition second = newExpedition("Таганай");

        repository.create(first);
        repository.create(second);

        List<UUID> ids = repository.findAll().stream()
                .map(Expedition::getId)
                .toList();

        assertEquals(List.of(first.getId(), second.getId()), ids);
    }

    //добавляем участника и обновляем только выбранный поход
    @Test
    void updatesSelectedExpedition() throws IOException {
        Expedition first = newExpedition("Таганай");
        Expedition second = newExpedition("Алтай");
        repository.create(first);
        repository.create(second);

        Expedition updated = repository.findById(first.getId()).orElseThrow();
        updated.addMember(new User("Иван", "ivan@example.com"), ExpeditionRole.MEMBER);

        assertTrue(repository.update(updated));

        Expedition actual = repository.findById(first.getId()).orElseThrow();
        assertEquals(ExpeditionSnapshot.toMap(updated), ExpeditionSnapshot.toMap(actual));
        assertEquals(1, actual.getMembers().size());
        assertEquals(ExpeditionSnapshot.toMap(second),
                ExpeditionSnapshot.toMap(repository.findById(second.getId()).orElseThrow()));
        assertEquals(2, repository.findAll().size());
    }

    //удаляем один поход и проверяем что второй сохранился
    @Test
    void deletesSelectedExpedition() throws IOException {
        Expedition first = newExpedition("Таганай");
        Expedition second = newExpedition("Таганай");
        repository.create(first);
        repository.create(second);

        assertTrue(repository.deleteById(first.getId()));

        assertTrue(repository.findById(first.getId()).isEmpty());

        List<UUID> ids = repository.findAll().stream()
                .map(Expedition::getId)
                .toList();

        assertEquals(List.of(second.getId()), ids);
    }

    //проверяем операции с отсутствующим UUID
    @Test
    void handlesMissingExpedition() throws IOException {
        Expedition existing = newExpedition("Таганай");
        Expedition missing = newExpedition("Алтай");
        repository.create(existing);

        assertTrue(repository.findById(missing.getId()).isEmpty());
        assertFalse(repository.update(missing));
        assertFalse(repository.deleteById(missing.getId()));

        assertEquals(1, repository.findAll().size());
        assertEquals(ExpeditionSnapshot.toMap(existing),
                ExpeditionSnapshot.toMap(repository.findById(existing.getId()).orElseThrow()));
    }

    //неправильный корневой элемент XML вызывает исключение
    @Test
    void rejectsInvalidRoot() throws IOException {
        Files.writeString(file, "<wrong/>", StandardCharsets.UTF_8);

        assertThrows(IOException.class, repository::findAll);
    }

    //проверяем обработку незакрытых XML элементов
    @Test
    void rejectsMalformedXml() throws IOException {
        Files.writeString(file, "<expeditions><expedition>", StandardCharsets.UTF_8);

        assertThrows(IOException.class, repository::findAll);
    }

    //проверяем что null и пустая строка сохраняются как разные значения
    @Test
    void preservesNullAndEmptyValues() throws IOException {
        Expedition original = new Expedition(new ExpeditionState(
                UUID.randomUUID(), "Таганай", ExpeditionStatus.DRAFT,
                START_DATE, START_DATE.plusDays(2), ApprovalStatus.NOT_APPROVED,
                null, "", null, null, null, null, null, List.of()
        ));

        repository.create(original);

        Expedition restored = repository.findById(original.getId()).orElseThrow();
        assertEquals(ExpeditionSnapshot.toMap(original), ExpeditionSnapshot.toMap(restored));
    }

    //повторное создание похода с тем же UUID вызывает исключение
    @Test
    void rejectsDuplicateId() throws IOException {
        Expedition expedition = newExpedition("Таганай");
        repository.create(expedition);

        assertThrows(IllegalStateException.class, () -> repository.create(expedition));
        assertEquals(1, repository.findAll().size());
    }

    //создаём поход для тестов
    private Expedition newExpedition(String title) {
        return new Expedition(title, START_DATE, START_DATE.plusDays(2));
    }
}
package org.example.repository;

import org.example.TestBase;
import org.example.model.Expedition;
import org.example.model.ExpeditionRole;
import org.example.model.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExpeditionFileRepositoryErrorTest extends TestBase {

    @TempDir
    Path tempDir;

    //проверяем что каталог нельзя использовать вместо файла хранилища
    @ParameterizedTest
    @ValueSource(strings = {"csv", "xml"})
    void rejectsDirectoryAsDataSource(String format) throws IOException {
        Path file = Files.createDirectory(tempDir.resolve("expeditions." + format));
        ExpeditionFileRepository repository = newRepository(format, file);

        ExpeditionFileException exception = assertThrows(
                ExpeditionFileException.class, repository::initDataSource);

        assertEquals(file, exception.getFilePath());
        assertTrue(exception.getMessage().contains("Путь к хранилищу не является обычным файлом"));
        assertTrue(Files.isDirectory(file));
    }

    //проверяем ошибку создания файла если родительский путь занят обычным файлом
    @ParameterizedTest
    @ValueSource(strings = {"csv", "xml"})
    void rejectsFileAsParentDirectory(String format) throws IOException {
        Path parent = Files.writeString(tempDir.resolve("parent"), "original", StandardCharsets.UTF_8);
        Path file = parent.resolve("expeditions." + format);
        ExpeditionFileRepository repository = newRepository(format, file);

        ExpeditionFileException exception = assertThrows(
                ExpeditionFileException.class, repository::initDataSource);

        assertEquals(file, exception.getFilePath());
        assertInstanceOf(IOException.class, exception.getCause());
        assertFalse(Files.exists(file));
        assertEquals("original", Files.readString(parent, StandardCharsets.UTF_8));
    }

    //положительный сценарий: загрузка существующего файла
    @ParameterizedTest
    @ValueSource(strings = {"csv", "xml"})
    void loadsExistingFile(String format) throws IOException {
        Path file = tempDir.resolve("expeditions." + format);
        ExpeditionFileRepository repository = newRepository(format, file);
        repository.initDataSource();

        Expedition original = newExpedition("Таганай");
        repository.create(original);

        assertTrue(Files.isRegularFile(file));

        ExpeditionFileRepository reopened = newRepository(format, file);
        Expedition restored = reopened.loadFile(1).getFirst();

        assertEquals(original.getId(), restored.getId());
    }

    //отрицательный сценарий: файл не существует
    @ParameterizedTest
    @ValueSource(strings = {"csv", "xml"})
    void rejectsMissingFile(String format) {
        Path file = tempDir.resolve("missing." + format);
        ExpeditionFileRepository repository = newRepository(format, file);

        assertFalse(Files.exists(file));

        ExpeditionFileException exception = assertThrows(
                ExpeditionFileException.class, () -> repository.loadFile(0));

        assertEquals(file, exception.getFilePath());
        assertTrue(exception.getMessage().contains("Файл походов не найден"));
        assertInstanceOf(NoSuchFileException.class, exception.getCause());
    }

    //положительный сценарий: значения похода корректно восстанавливаются
    @ParameterizedTest
    @ValueSource(strings = {"csv", "xml"})
    void loadsCorrectValues(String format) throws IOException {
        Path file = tempDir.resolve("expeditions." + format);
        ExpeditionFileRepository repository = newRepository(format, file);
        repository.initDataSource();

        Expedition original = new Expedition(
                "Таганай", START_DATE, START_DATE.plusDays(2),
                12000L, 800L, 16000L
        );
        original.addMember(new User("Маша", "masha@example.com"), ExpeditionRole.LEADER);
        repository.create(original);

        Expedition actual = repository.loadFile(1).getFirst();

        assertEquals("Таганай", actual.getTitle());
        assertEquals(START_DATE, actual.getStartDate());
        assertEquals(START_DATE.plusDays(2), actual.getEndDate());
        assertEquals(12000L, actual.getMaxDailyDistanceM());
        assertEquals(1, actual.getMembers().size());
        assertEquals("Маша", actual.getMembers().getFirst().getUser().getDisplayName());
    }

    //отрицательный сценарий: заменяем дату начала на некорректное значение
    @ParameterizedTest
    @ValueSource(strings = {"csv", "xml"})
    void rejectsInvalidValue(String format) throws IOException {
        Path file = tempDir.resolve("expeditions." + format);
        ExpeditionFileRepository repository = newRepository(format, file);
        repository.initDataSource();
        repository.create(newExpedition("Таганай"));

        String content = Files.readString(file, StandardCharsets.UTF_8);
        String damaged = content.replace(START_DATE.toString(), "invalid-date");

        assertNotEquals(content, damaged);
        Files.writeString(file, damaged, StandardCharsets.UTF_8);

        ExpeditionFileException exception = assertThrows(
                ExpeditionFileException.class, () -> repository.loadFile(1));

        assertEquals(file, exception.getFilePath());
        assertTrue(exception.getMessage().contains("Ошибка чтения файла походов"));
        assertInstanceOf(IOException.class, exception.getCause());
    }

    //положительный сценарий: количество записей соответствует ожидаемому
    @ParameterizedTest
    @ValueSource(strings = {"csv", "xml"})
    void loadsExpectedCount(String format) throws IOException {
        Path file = tempDir.resolve("expeditions." + format);
        ExpeditionFileRepository repository = newRepository(format, file);
        repository.initDataSource();

        repository.create(newExpedition("Таганай"));
        repository.create(newExpedition("Алтай"));

        List<Expedition> expeditions = repository.loadFile(2);

        assertEquals(2, expeditions.size());
    }

    //отрицательный сценарий: фактическое количество записей меньше ожидаемого
    @ParameterizedTest
    @ValueSource(strings = {"csv", "xml"})
    void rejectsWrongCount(String format) throws IOException {
        Path file = tempDir.resolve("expeditions." + format);
        ExpeditionFileRepository repository = newRepository(format, file);
        repository.initDataSource();
        repository.create(newExpedition("Таганай"));

        ExpeditionFileException exception = assertThrows(
                ExpeditionFileException.class, () -> repository.loadFile(2));

        assertEquals(file, exception.getFilePath());
        assertTrue(exception.getMessage().contains("ожидалось 2, получено 1"));
        assertNull(exception.getCause());
        assertEquals(1, repository.findAll().size());
    }

    //проверяем нулевое количество и отклоняем отрицательное
    @ParameterizedTest
    @ValueSource(strings = {"csv", "xml"})
    void validatesCountBoundaries(String format) throws IOException {
        Path file = tempDir.resolve("expeditions." + format);
        ExpeditionFileRepository repository = newRepository(format, file);
        repository.initDataSource();

        assertTrue(repository.loadFile(0).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> repository.loadFile(-1));
    }

    //имитируем ошибку записи и проверяем выполнение блока finally
    @Test
    void cleansUpAfterWriteFailure() throws IOException {
        Path file = tempDir.resolve("expeditions.csv");
        Files.writeString(file, "original", StandardCharsets.UTF_8);

        ExpeditionFileRepository repository = new AbstractExpeditionFileRepository(file) {
            @Override
            protected List<Expedition> readFile(Path source) {
                return List.of();
            }

            @Override
            protected void writeFile(Path target, Collection<Expedition> expeditions)
                    throws IOException {
                Files.writeString(target, "partial", StandardCharsets.UTF_8);
                throw new IOException("Ошибка записи");
            }
        };

        ExpeditionFileException exception = assertThrows(
                ExpeditionFileException.class,
                () -> repository.create(newExpedition("Таганай")));

        assertEquals(file, exception.getFilePath());
        assertEquals("Ошибка записи", exception.getCause().getMessage());
        assertEquals("original", Files.readString(file, StandardCharsets.UTF_8));

        try (var files = Files.list(tempDir)) {
            assertEquals(List.of(file), files.toList());
        }
    }

    //создаём репозиторий в зависимости от формата файла
    private ExpeditionFileRepository newRepository(String format, Path file) {
        return switch (format) {
            case "csv" -> new CsvExpeditionRepository(file);
            case "xml" -> new XmlExpeditionRepository(file);
            default -> throw new IllegalArgumentException("Неизвестный формат: " + format);
        };
    }

}

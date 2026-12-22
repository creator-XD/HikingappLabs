package org.example.repository;

import org.example.TestBase;
import org.example.model.Expedition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryRepositoryTest extends TestBase {

    private InMemoryRepository<Expedition> repository;

    //создаём пустой репозиторий перед каждым тестом
    @BeforeEach
    void setUp() {
        repository = new InMemoryRepository<>();
    }

    //проверяем добавление и получение всех объектов
    @Test
    void addsAndFindsAllExpeditions() {
        Expedition first = newExpedition("Таганай");
        Expedition second = newExpedition("Алтай");
        repository.add(first);
        repository.add(second);

        assertEquals(List.of(first, second), repository.findAll());
    }

    //проверяем что вместо объекта нельзя добавить null
    @Test
    void rejectsNullExpedition() {
        Expedition expedition = newExpedition("Таганай");
        repository.add(expedition);

        assertThrows(NullPointerException.class, () -> repository.add(null));
        assertEquals(List.of(expedition), repository.findAll());
    }

    //проверяем получение пустого списка
    @Test
    void returnsEmptyListBeforeAdding() {
        assertTrue(repository.findAll().isEmpty());
    }

    //проверяем что изменение полученного списка не изменяет репозиторий
    @Test
    void returnsImmutableCopy() {
        Expedition first = newExpedition("Таганай");
        repository.add(first);
        List<Expedition> copy = repository.findAll();

        assertThrows(UnsupportedOperationException.class, copy::clear);
        repository.add(newExpedition("Алтай"));

        assertEquals(List.of(first), copy);
        assertEquals(2, repository.findAll().size());
    }

    //проверяем поиск всех объектов по переданному условию
    @Test
    void findsMatchingExpeditions() {
        Expedition first = newExpedition("Таганай");
        Expedition second = newExpedition("Таганай");
        repository.add(first);
        repository.add(newExpedition("Алтай"));
        repository.add(second);

        assertEquals(List.of(first, second), repository.findMatching(
                expedition -> expedition.getTitle().equals("Таганай")));
    }

    //проверяем результат поиска когда условие не выполняется
    @Test
    void returnsEmptyWhenNothingMatches() {
        repository.add(newExpedition("Таганай"));

        assertTrue(repository.findMatching(
                expedition -> expedition.getTitle().equals("Алтай")).isEmpty());
    }

    //проверяем что условие поиска обязательно
    @Test
    void rejectsNullCondition() {
        assertThrows(NullPointerException.class, () -> repository.findMatching(null));
    }
}

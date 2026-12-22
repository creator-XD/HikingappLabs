package org.example.repository;

import org.example.TestBase;
import org.example.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryUserRepositoryTest extends TestBase {

    private UserRepository repository;

    //создаём пустой репозиторий перед каждым тестом
    @BeforeEach
    void setUp() {
        repository = new InMemoryUserRepository();
    }

    //сохраняем пользователей и находим каждого по его email
    @Test
    void savesAndFindsUsers() {
        User author = newAuthor();
        User other = new User("Иван", "ivan@example.org");
        repository.save(author);
        repository.save(other);

        assertSame(author, repository.findByEmail(author.getEmail()).orElseThrow());
        assertSame(other, repository.findByEmail(other.getEmail()).orElseThrow());
    }

    //проверяем что повторная регистрация не заменяет пользователя
    @Test
    void rejectsDuplicateEmail() {
        User author = newAuthor();
        repository.save(author);

        User duplicate = new User("Другой пользователь", author.getEmail());
        assertThrows(IllegalStateException.class, () -> repository.save(duplicate));

        assertSame(author, repository.findByEmail(author.getEmail()).orElseThrow());
    }

    //ищем пользователя с отсутствующим email
    @Test
    void returnsEmptyForUnknownEmail() {
        repository.save(newAuthor());

        assertTrue(repository.findByEmail("unknown@example.org").isEmpty());
    }

    //проверяем что email обязателен при сохранении пользователя
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void rejectsSavingUserWithoutEmail(String email) {
        User author = newAuthor();
        repository.save(author);

        assertThrows(IllegalArgumentException.class,
                () -> repository.save(new User("Иван", email)));

        assertSame(author, repository.findByEmail(author.getEmail()).orElseThrow());
    }

    //проверяем что email обязателен при поиске пользователя
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void rejectsSearchingWithoutEmail(String email) {
        assertThrows(IllegalArgumentException.class, () -> repository.findByEmail(email));
    }

    //проверяем что нельзя сохранить null вместо пользователя
    @Test
    void rejectsNullUser() {
        assertThrows(NullPointerException.class, () -> repository.save(null));
    }
}

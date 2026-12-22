package org.example.service;

import org.example.TestBase;
import org.example.model.Expedition;
import org.example.model.ExpeditionMember;
import org.example.model.ExpeditionRole;
import org.example.model.ExpeditionStatus;
import org.example.model.HistoryContent;
import org.example.model.HistoryStatus;
import org.example.model.MemberStatus;
import org.example.model.User;
import org.example.repository.HistoryRepository;
import org.example.repository.InMemoryUserRepository;
import org.example.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExpeditionServiceTest extends TestBase {

    private User author;
    private ExpeditionService service;
    private UserRepository users;

    //подготавливаем пользователя и сервис перед каждым тестом
    @BeforeEach
    void setUp() {
        author = newAuthor();
        users = new InMemoryUserRepository();
        users.save(author);
        service = new ExpeditionService(users);
    }

    /*
    cоздаем поход с корректными датами и проверяем что в списке появился один черновик с переданными данными
    у него ровно один участник автор с ролью LEADER
    assertSame проверяет ссылки на те же объекты автора и похода
     */
    @Test
    void createsDraftWithValidDates() {
        LocalDate startDate = START_DATE;
        LocalDate endDate = END_DATE;

        service.createDraft(author.getEmail(), "Таганай", startDate, endDate);

        List<Expedition> expeditions = service.getExpeditions();
        assertEquals(1, expeditions.size());

        Expedition draft = expeditions.getFirst();
        assertEquals("Таганай", draft.getTitle());
        assertEquals(startDate, draft.getStartDate());
        assertEquals(endDate, draft.getEndDate());
        assertEquals(ExpeditionStatus.DRAFT, draft.getStatus());

        assertEquals(1, draft.getMembers().size());
        ExpeditionMember leader = draft.getMembers().getFirst();
        assertSame(author, leader.getUser());
        assertSame(draft, leader.getExpedition());
        assertEquals(ExpeditionRole.LEADER, leader.getRole());
        assertEquals(MemberStatus.ACTIVE, leader.getStatus());
    }
    /*
    сначала сохраняем корректный поход
    затем через assertThrows проверяем что второй вызов с обратным порядком дат выбрасывает исключение
    сравнение списков подтверждает что первый поход сохранился и второй не добавился
     */
    @Test
    void leavesListUnchangedWhenEndDateIsBeforeStartDate() {
        LocalDate startDate = START_DATE;
        service.createDraft(author.getEmail(), "Таганай", startDate, END_DATE);
        List<Expedition> expeditionsBefore = service.getExpeditions();

        assertThrows(IllegalArgumentException.class,
                () -> service.createDraft(author.getEmail(), "Алтай", startDate, startDate.minusDays(1)));

        assertEquals(expeditionsBefore, service.getExpeditions());
    }
    /*
    создаём два "Таганая" и один "Алтай"
    при поиске "Таганая" ожидаем оба совпадения
    проверяем что поиск возвращает все подходящие походы
     */
    @Test
    void findsAllExpeditionsWithMatchingTitle() {
        LocalDate day = START_DATE;
        service.createDraft(author.getEmail(), "Таганай", day, day.plusDays(2));
        service.createDraft(author.getEmail(), "Алтай", day, day.plusDays(3));
        service.createDraft(author.getEmail(), "Таганай", day, day.plusDays(4));

        List<Expedition> expeditions = service.getExpeditions();

        assertEquals(
                List.of(expeditions.get(0), expeditions.get(2)),
                service.findByTitle("Таганай")
        );
    }
    /*
    в списке уже есть "Таганай"
    ищем "Алтай" и проверяем что результат пустой
     */
    @Test
    void returnsEmptyListWhenTitleIsMissing() {
        service.createDraft(author.getEmail(), "Таганай", START_DATE, END_DATE);

        assertTrue(service.findByTitle("Алтай").isEmpty());
    }

    //проверяем что однодневный поход создаётся
    @Test
    void createsOneDayDraft() {
        service.createDraft(author.getEmail(), "Таганай", START_DATE, START_DATE);

        Expedition draft = service.getExpeditions().getFirst();
        assertEquals(START_DATE, draft.getStartDate());
        assertEquals(START_DATE, draft.getEndDate());
    }

    //проверяем что неизвестный автор не может создать поход
    @Test
    void rejectsUnknownAuthor() {
        assertThrows(IllegalArgumentException.class,
                () -> service.createDraft(
                        "unknown@example.org", "Таганай", START_DATE, END_DATE));

        assertTrue(service.getExpeditions().isEmpty());
    }

    //проверяем что email автора обязателен
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void rejectsMissingAuthorEmail(String email) {
        assertThrows(IllegalArgumentException.class,
                () -> service.createDraft(email, "Таганай", START_DATE, END_DATE));

        assertTrue(service.getExpeditions().isEmpty());
    }

    //проверяем что название похода обязательно
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void rejectsMissingTitle(String title) {
        assertThrows(IllegalArgumentException.class,
                () -> service.createDraft(author.getEmail(), title, START_DATE, END_DATE));

        assertTrue(service.getExpeditions().isEmpty());
    }

    //проверяем что обе даты обязательны
    @Test
    void rejectsMissingDates() {
        assertThrows(IllegalArgumentException.class,
                () -> service.createDraft(author.getEmail(), "Таганай", null, END_DATE));
        assertTrue(service.getExpeditions().isEmpty());

        assertThrows(IllegalArgumentException.class,
                () -> service.createDraft(author.getEmail(), "Таганай", START_DATE, null));
        assertTrue(service.getExpeditions().isEmpty());
    }

    //проверяем что поиск различает походы с одинаковыми названиями
    @Test
    void findsExpeditionById() {
        service.createDraft(author.getEmail(), "Таганай", START_DATE, END_DATE);
        service.createDraft(author.getEmail(), "Таганай", START_DATE, END_DATE);

        Expedition expected = service.getExpeditions().get(1);

        Expedition actual = service.findById(expected.getId()).orElseThrow();

        assertSame(expected, actual);
    }

    //проверяем что поиск неизвестного UUID возвращает пустой результат
    @Test
    void returnsEmptyWhenIdIsMissing() {
        service.createDraft(author.getEmail(), "Таганай", START_DATE, END_DATE);

        assertTrue(service.findById(UUID.randomUUID()).isEmpty());
    }

    //проверяем что идентификатор похода обязателен
    @Test
    void rejectsNullId() {
        assertThrows(NullPointerException.class, () -> service.findById(null));
    }

    //проверяем что новый сервис возвращает пустой список
    @Test
    void returnsEmptyListBeforeCreation() {
        assertTrue(service.getExpeditions().isEmpty());
    }

    //проверяем что сервис возвращает все созданные походы
    @Test
    void returnsAllExpeditions() {
        HistoryContent first = service.createDraft(
                author.getEmail(), "Таганай", START_DATE, END_DATE);
        HistoryContent second = service.createDraft(
                author.getEmail(), "Алтай", START_DATE, END_DATE);

        List<Expedition> expeditions = service.getExpeditions();

        assertEquals(2, expeditions.size());
        assertEquals(first.getObject().get("id"), expeditions.get(0).getId().toString());
        assertEquals(second.getObject().get("id"), expeditions.get(1).getId().toString());
    }

    //проверяем создание и сохранение записи истории
    @Test
    void savesSuccessfulHistory() {
        TestHistoryRepository historyRepository = new TestHistoryRepository();
        ExpeditionService service = new ExpeditionService(users, historyRepository);

        HistoryContent history = service.createDraft(
                author.getEmail(), "Таганай", START_DATE, END_DATE);

        Expedition draft = service.getExpeditions().getFirst();

        assertEquals("Expedition", history.getClassName());
        assertEquals(author.getDisplayName(), history.getActor());
        assertEquals("createDraft", history.getMethodName());
        assertEquals(HistoryStatus.SUCCESS, history.getStatus());
        assertEquals(draft.getId().toString(), history.getObject().get("id"));
        assertEquals("Таганай", history.getObject().get("title"));
        assertEquals(List.of(history), historyRepository.saved);
    }

    //проверяем что при ошибке записи истории новый поход не создаётся
    @Test
    void leavesListUnchangedWhenHistorySaveFails() {
        TestHistoryRepository historyRepository = new TestHistoryRepository();
        ExpeditionService service = new ExpeditionService(users, historyRepository);

        service.createDraft(author.getEmail(), "Таганай", START_DATE, END_DATE);
        List<Expedition> before = service.getExpeditions();

        historyRepository.failOnSave = true;

        assertThrows(IllegalStateException.class,
                () -> service.createDraft(author.getEmail(), "Алтай", START_DATE, END_DATE));

        assertEquals(before, service.getExpeditions());
        assertEquals(1, historyRepository.saved.size());
    }

    //тестовый репозиторий истории с возможностью имитации ошибки
    private static class TestHistoryRepository implements HistoryRepository {
        private final List<HistoryContent> saved = new ArrayList<>();
        private boolean failOnSave;

        @Override
        public void save(HistoryContent history) {
            if (failOnSave) {
                throw new IllegalStateException("Ошибка сохранения истории");
            }
            saved.add(history);
        }

        @Override
        public Optional<HistoryContent> findById(UUID id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<HistoryContent> findExpeditionHistoryByTitle(String title) {
            throw new UnsupportedOperationException();
        }
    }
}

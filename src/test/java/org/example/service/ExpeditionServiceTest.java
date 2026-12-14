package org.example.service;

import org.example.model.Expedition;
import org.example.model.ExpeditionMember;
import org.example.model.ExpeditionRole;
import org.example.model.ExpeditionStatus;
import org.example.model.User;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExpeditionServiceTest {

    /*
    cоздаем поход с корректными датами и проверяем что в списке появился один черновик с переданными данными
    у него ровно один участник автор с ролью LEADER
    assertSame проверяет ссылки на те же объекты автора и похода
     */
    @Test
    void createsDraftWithValidDates() {
        ExpeditionService service = new ExpeditionService();
        User author = new User("Дмитрий", "dmitry@example.org");
        LocalDate startDate = LocalDate.of(2027, 1, 10);
        LocalDate endDate = LocalDate.of(2027, 1, 12);

        service.createDraft(author, "Таганай", startDate, endDate);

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
    }
    /*
    сначала сохраняем корректный поход
    затем через assertThrows проверяем что второй вызов с обратным порядком дат выбрасывает исключение
    сравнение списков подтверждает что первый поход сохранился и второй не добавился
     */
    @Test
    void leavesListUnchangedWhenEndDateIsBeforeStartDate() {
        ExpeditionService service = new ExpeditionService();
        User author = new User("Дмитрий", "dmitry@example.org");
        LocalDate startDate = LocalDate.of(2027, 1, 10);
        service.createDraft(author, "Таганай", startDate, startDate.plusDays(2));
        List<Expedition> expeditionsBefore = service.getExpeditions();

        assertThrows(IllegalArgumentException.class,
                () -> service.createDraft(author, "Алтай", startDate, startDate.minusDays(1)));

        assertEquals(expeditionsBefore, service.getExpeditions());
    }
    /*
    создаём два "Таганая" и один "Алтай"
    при поиске "Таганая" ожидаем оба совпадения
    проверяем что поиск возвращает все подходящие походы
     */
    @Test
    void findsAllExpeditionsWithMatchingTitle() {
        ExpeditionService service = new ExpeditionService();
        User author = new User("Дмитрий", "dmitry@example.org");
        LocalDate day = LocalDate.of(2027, 1, 10);
        service.createDraft(author, "Таганай", day, day.plusDays(2));
        service.createDraft(author, "Алтай", day, day.plusDays(3));
        service.createDraft(author, "Таганай", day, day.plusDays(4));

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
        ExpeditionService service = new ExpeditionService();
        User author = new User("Дмитрий", "dmitry@example.org");
        LocalDate day = LocalDate.of(2027, 1, 10);
        service.createDraft(author, "Таганай", day, day.plusDays(2));

        assertTrue(service.findByTitle("Алтай").isEmpty());
    }
}

package org.example;

import org.example.model.Expedition;
import org.example.model.ExpeditionRole;
import org.example.model.User;

import java.time.LocalDate;

//общие тестовые данные для походов и пользователей
public abstract class TestBase {

    protected static final LocalDate START_DATE = LocalDate.of(2027, 1, 10);
    protected static final LocalDate END_DATE = START_DATE.plusDays(2);

    //создаём автора похода для тестов
    protected User newAuthor() {
        return new User("Дмитрий", "dmitry@example.org");
    }

    //создаём поход с корректными датами
    protected Expedition newExpedition(String title) {
        return new Expedition(title, START_DATE, END_DATE);
    }

    //создаём поход с руководителем
    protected Expedition newExpeditionWithLeader(String title, User author) {
        Expedition expedition = newExpedition(title);
        expedition.addMember(author, ExpeditionRole.LEADER);
        return expedition;
    }
}
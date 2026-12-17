package org.example.history;

import com.fasterxml.jackson.core.JsonProcessingException;
import org.example.model.Expedition;
import org.example.model.ExpeditionRole;
import org.example.model.User;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ExpeditionSnapshotTest {
    //проверяем состояние и связи после преобразования в JSON и обратно
    @Test
    void restoresExpeditionFromJson() throws JsonProcessingException {
        LocalDate startDate = LocalDate.of(2026, 6, 1);
        Expedition original = new Expedition(
                "Таганай", startDate, startDate.plusDays(2), 12000L, 800L, 16000L
        );
        original.addMember(new User("Маша", "masha@example.com"), ExpeditionRole.LEADER);
        original.addMember(new User("Иван", "ivan@example.com"), ExpeditionRole.MEMBER);

        String json = ExpeditionSnapshot.toJson(original);
        Expedition restored = ExpeditionSnapshot.fromJson(json);

        assertNotSame(original, restored);
        assertEquals(original.getId(), restored.getId());
        assertEquals(original.getId().toString(),
                ExpeditionSnapshot.toMap(original).get("id"));
        assertEquals(ExpeditionSnapshot.toMap(original), ExpeditionSnapshot.toMap(restored));

        for (var member : restored.getMembers()) {
            assertSame(restored, member.getExpedition());
        }
    }
    //2 самостоятельных похода получают разные идентификаторы
    @Test
    void createsDistinctExpeditionIds() {
        LocalDate start = LocalDate.of(2026, 6, 1);
        Expedition first = new Expedition("Таганай", start, start.plusDays(2));
        Expedition second = new Expedition("Таганай", start, start.plusDays(2));

        assertNotEquals(first.getId(), second.getId());
    }

    //проверяем совместимость со снимками созданными до ЛР5
    @Test
    void restoresLegacySnapshotWithoutId() throws JsonProcessingException {
        String json = """
            {
                "title": "Таганай",
                "status": "DRAFT",
                "startDate": "2026-06-01",
                "endDate": "2026-06-03",
                "approvalStatus": "NOT_APPROVED",
                "members": []
            }
            """;

        Expedition restored = ExpeditionSnapshot.fromJson(json);

        assertNotNull(restored.getId());
        assertEquals("Таганай", restored.getTitle());
    }
}
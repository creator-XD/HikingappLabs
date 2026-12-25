package org.example.repository;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.history.ExpeditionSnapshot;
import org.example.model.Expedition;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Поход как CSV
 */
final class CsvExpeditionMapper {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    //названия и порядок столбцов в CSV
    static final List<String> COLUMNS = List.of(
            "id", "title", "status", "startDate", "endDate",
            "approvalStatus", "approvedAt", "approvalComment",
            "maxDailyDistanceM", "maxDailyAscentM", "maxLoadPerMemberGrams",
            "inviteTokenHash", "inviteExpiresAt", "members"
    );
    static final List<String> EXTENDED_COLUMNS = java.util.stream.Stream.concat(
            COLUMNS.stream(), java.util.stream.Stream.of("approvedByEmail")).toList();

    private CsvExpeditionMapper() {
    }

    //преобразуем поход в массив значений для записи в CSV
    static String[] toRow(Expedition expedition, List<String> columns) throws IOException {
        Map<String, Object> snapshot = ExpeditionSnapshot.toMap(expedition);
        String[] row = new String[columns.size()];
        int membersIndex = COLUMNS.size() - 1;

        for (int i = 0; i < membersIndex; i++) {
            row[i] = Objects.toString(snapshot.get(COLUMNS.get(i)), null);
        }

        //последний столбец содержит список участников в JSON
        row[membersIndex] = MAPPER.writeValueAsString(snapshot.get("members"));
        if (row.length > COLUMNS.size()) {
            row[membersIndex + 1] = expedition.getApprovedByEmail();
        }
        return row;
    }

    //восстанавливаем поход вместе с участниками из строки CSV
    static Expedition fromRow(String[] row, int columnCount) throws IOException {
        if (row.length != columnCount) {
            throw new IOException("Некорректное количество столбцов CSV");
        }
        if (row[0] == null || row[0].isBlank()) {
            throw new IOException("Не указан UUID похода");
        }

        Map<String, Object> snapshot = new LinkedHashMap<>();
        int membersIndex = COLUMNS.size() - 1;

        for (int i = 0; i < membersIndex; i++) {
            snapshot.put(COLUMNS.get(i), row[i]);
        }

        if (row[membersIndex] == null) {
            throw new IOException("Не указан список участников");
        }

        List<Map<String, Object>> members = MAPPER.readValue(
                row[membersIndex], new TypeReference<>() {}
        );
        if (members == null) {
            throw new IOException("Некорректный список участников");
        }
        snapshot.put("members", members);
        if (row.length > COLUMNS.size()) {
            snapshot.put("approvedByEmail", row[membersIndex + 1]);
        }

        try {
            return ExpeditionSnapshot.fromMap(snapshot);
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new IOException("Некорректные данные похода", ex);
        }
    }
}

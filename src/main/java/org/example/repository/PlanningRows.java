package org.example.repository;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class PlanningRows implements PlanningStore.Session {
    private record Key(EntityType<?> type, String id) {
    }

    record Row(String type, String payload) {
    }

    private final Map<Key, String> rows;

    PlanningRows() {
        rows = new LinkedHashMap<>();
    }

    PlanningRows(PlanningRows other) {
        rows = new LinkedHashMap<>(other.rows);
    }

    void load(Row row) throws IOException {
        try {
            load(EntityType.named(row.type()), row.payload());
        } catch (IllegalArgumentException | IllegalStateException | NullPointerException ex) {
            throw new IOException("Некорректная запись " + row.type(), ex);
        }
    }

    private <T> void load(EntityType<T> type, String payload) throws IOException {
        T value = type.decode(payload);
        if (value == null) {
            throw new IOException("Пустая запись " + type.name());
        }
        Key key = new Key(type, type.checkedKey(type.key().apply(value)));
        if (rows.putIfAbsent(key, payload) != null) {
            throw new IOException("Дубликат " + type.name() + " " + key.id());
        }
    }

    List<Row> rows() {
        return rows.entrySet().stream()
                .map(entry -> new Row(entry.getKey().type().name(), entry.getValue()))
                .toList();
    }

    @Override
    public <T> Optional<T> find(EntityType<T> type, String key) throws IOException {
        String payload = rows.get(new Key(type, key));
        return payload == null ? Optional.empty() : Optional.of(type.decode(payload));
    }

    @Override
    public <T> List<T> list(EntityType<T> type) throws IOException {
        var result = new ArrayList<T>();
        for (var entry : rows.entrySet()) {
            if (entry.getKey().type().equals(type)) {
                result.add(type.decode(entry.getValue()));
            }
        }
        return List.copyOf(result);
    }

    @Override
    public <T> void create(EntityType<T> type, T value) throws IOException {
        Key key = new Key(type, type.key().apply(value));
        if (rows.putIfAbsent(key, PlanningJson.write(value)) != null) {
            throw new IllegalStateException("Запись уже существует: " + key.id());
        }
    }

    @Override
    public <T> void update(EntityType<T> type, T value) throws IOException {
        Key key = new Key(type, type.key().apply(value));
        if (rows.replace(key, PlanningJson.write(value)) == null) {
            throw new IllegalStateException("Запись не найдена: " + key.id());
        }
    }

    @Override
    public <T> void delete(EntityType<T> type, String key) {
        if (rows.remove(new Key(type, key)) == null) {
            throw new IllegalStateException("Запись не найдена: " + key);
        }
    }
}


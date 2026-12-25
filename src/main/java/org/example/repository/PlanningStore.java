package org.example.repository;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

public interface PlanningStore {
    interface Session {
        <T> Optional<T> find(EntityType<T> type, String key) throws IOException;
        <T> List<T> list(EntityType<T> type) throws IOException;
        <T> void create(EntityType<T> type, T value) throws IOException;
        <T> void update(EntityType<T> type, T value) throws IOException;
        <T> void delete(EntityType<T> type, String key) throws IOException;
    }

    @FunctionalInterface
    interface Work<T> {
        T run(Session session) throws IOException;
    }

    <T> T read(Work<T> work) throws IOException;
    <T> T write(Work<T> work) throws IOException;
}


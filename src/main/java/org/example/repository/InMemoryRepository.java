package org.example.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 *Базовое хранение в памяти
 */

public class InMemoryRepository<T> {
    private final List<T> items = new ArrayList<>();

    /**
     * @param item объект, который нужно сохранить
     */
    public void add(T item) {
        items.add(Objects.requireNonNull(item, "item"));
    }

    /**
     * @return неизменяемая копия списка всех объектов
     */
    public List<T> findAll() {
        return List.copyOf(items);
    }

    /**
     * @param condition условие отбора
     * @return список объектов, для которых условие вернуло true
     */
    public List<T> findMatching(Predicate<? super T> condition) {
        return items.stream()
                .filter(condition)
                .toList();
    }
}
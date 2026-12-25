package org.example.repository;

import org.example.model.HistoryContent;

import java.util.Optional;
import java.util.UUID;
import java.util.List;

/**
 * Контракт для истории
 */
public interface HistoryRepository {
    //сохраняет новую запись истории.
    void save(HistoryContent history);

    //возвращает запись по UUID или Optional.empty(), если её нет
    Optional<HistoryContent> findById(UUID id);

    //возвращает записи истории походов с указанным названием
    List<HistoryContent> findExpeditionHistoryByTitle(String title);
}
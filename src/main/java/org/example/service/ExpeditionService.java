package org.example.service;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.example.model.Expedition;
import org.example.model.User;
import org.example.model.ExpeditionRole;
import org.example.repository.InMemoryRepository;
import org.example.history.ExpeditionSnapshot;
import org.example.model.HistoryContent;
import org.example.model.HistoryStatus;
import org.example.repository.HistoryRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class ExpeditionService {
    private static final Logger LOGGER = LogManager.getLogger(ExpeditionService.class);

    private final InMemoryRepository<Expedition> expeditions = new InMemoryRepository<>();
    private final HistoryRepository historyRepository;

    //конструктор для работы с походами в памяти
    public ExpeditionService() {
        this.historyRepository = null;
    }

    //принимаем репозиторий в который сервис будет записывать историю
    public ExpeditionService(HistoryRepository historyRepository) {
        this.historyRepository = Objects.requireNonNull(historyRepository, "historyRepository");
    }
    // создает черновик с руководителем и возвращает запись истории операции
    public HistoryContent createDraft(User author, String title, LocalDate startDate, LocalDate endDate) {
        Expedition draft = new Expedition(title, startDate, endDate);
        draft.addMember(author, ExpeditionRole.LEADER);

        // делаем снимок после добавления руководителя
        HistoryContent history = new HistoryContent(
                draft.getClass().getSimpleName(),
                author.getDisplayName(),
                "createDraft",
                ExpeditionSnapshot.toMap(draft),
                HistoryStatus.SUCCESS
        );

        //сохраняем историю перед добавлением черновика в список
        if (historyRepository != null) {
            historyRepository.save(history);
        }

        expeditions.add(draft);
        LOGGER.debug("Created expedition draft: {}", draft.getTitle());
        return history;
    }

    public List<Expedition> getExpeditions() {
        return expeditions.findAll();
    }

    public List<Expedition> findByTitle(String title) {
        return expeditions.findMatching(expedition -> expedition.getTitle().equals(title));
    }
}
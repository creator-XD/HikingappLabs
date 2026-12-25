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
import org.example.repository.UserRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Действия с экспедицией
 */

public class ExpeditionService {
    private static final Logger LOGGER = LogManager.getLogger(ExpeditionService.class);

    private final InMemoryRepository<Expedition> expeditions = new InMemoryRepository<>();
    private final UserRepository userRepository;
    private final HistoryRepository historyRepository;

    //конструктор для работы с пользователями и походами в памяти
    public ExpeditionService(UserRepository userRepository) {
        this.userRepository = Objects.requireNonNull(
                userRepository, "userRepository"
        );
        this.historyRepository = null;
    }

    //подключаем репозиторий истории
    public ExpeditionService(UserRepository userRepository,
                             HistoryRepository historyRepository) {
        this.userRepository = Objects.requireNonNull(
                userRepository, "userRepository"
        );
        this.historyRepository = Objects.requireNonNull(historyRepository, "historyRepository");
    }

    //создаём черновик по email автора и возвращаем запись истории
    public HistoryContent createDraft(String authorEmail, String title,
                                      LocalDate startDate, LocalDate endDate) {

        //получаем автора похода из репозитория
        User author = userRepository.findByEmail(authorEmail)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Автор похода не найден: " + authorEmail
                ));

        Expedition draft = new Expedition(title, startDate, endDate);
        draft.addMember(author, ExpeditionRole.LEADER);

        //делаем снимок после добавления руководителя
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
    //ищем поход по его UUID
    public Optional<Expedition> findById(UUID id) {
        Objects.requireNonNull(id, "id");

        return expeditions.findMatching(
                expedition -> expedition.getId().equals(id)
        ).stream().findFirst();
    }

    public List<Expedition> getExpeditions() {
        return expeditions.findAll();
    }

    public List<Expedition> findByTitle(String title) {
        return expeditions.findMatching(expedition -> expedition.getTitle().equals(title));
    }
}

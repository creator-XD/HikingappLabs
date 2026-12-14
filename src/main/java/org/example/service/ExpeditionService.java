package org.example.service;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.example.model.Expedition;
import org.example.model.User;
import org.example.model.ExpeditionRole;
import org.example.repository.InMemoryRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class ExpeditionService {
    private static final Logger LOGGER = LogManager.getLogger(ExpeditionService.class);

    private final InMemoryRepository<Expedition> expeditions = new InMemoryRepository<>();
    // создания черновика похода и добавление его в список
    public void createDraft(User author, String title, LocalDate startDate, LocalDate endDate) {
        Expedition draft = new Expedition(title, startDate, endDate);
        draft.addMember(author, ExpeditionRole.LEADER);
        expeditions.add(draft);
        LOGGER.debug("Created expedition draft: {}", draft.getTitle());
    }

    public List<Expedition> getExpeditions() {
        return expeditions.findAll();
    }

    public List<Expedition> findByTitle(String title) {
        return expeditions.findMatching(expedition -> expedition.getTitle().equals(title));
    }
}
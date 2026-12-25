package org.example.model;

import java.util.UUID;

public record PreparationTask(UUID id, UUID expeditionId, String title, ReadinessStatus status,
                              String comment, String responsibleEmail) {
    public PreparationTask {
        Validation.required(id, "id");
        Validation.required(expeditionId, "expeditionId");
        Validation.text(title, "title");
        Validation.optionalEmail(responsibleEmail);
        status = status == null ? ReadinessStatus.PENDING : status;
    }
}


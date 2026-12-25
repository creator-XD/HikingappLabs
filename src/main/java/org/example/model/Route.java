package org.example.model;

import java.util.UUID;

public record Route(UUID id, UUID expeditionId, String name, UUID currentVersionId) {
    public Route {
        Validation.required(id, "id");
        Validation.required(expeditionId, "expeditionId");
        Validation.text(name, "name");
    }
}


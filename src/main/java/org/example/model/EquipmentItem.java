package org.example.model;

import java.util.UUID;

public record EquipmentItem(UUID id, String name, EquipmentCategory category, Long weightGrams,
                            Integer capacityPeople, Long volumeMl, String ownerEmail) {
    public EquipmentItem {
        Validation.required(id, "id");
        Validation.text(name, "name");
        Validation.required(category, "category");
        Validation.nonNegative(Validation.required(weightGrams, "weightGrams"), "weightGrams");
        Validation.positive(capacityPeople, "capacityPeople");
        Validation.nonNegative(volumeMl, "volumeMl");
        Validation.optionalEmail(ownerEmail);
    }
}


package org.example.model;

import java.time.Instant;
import java.util.UUID;

public record ExpeditionEquipment(UUID id, UUID expeditionId, UUID equipmentItemId,
                                  EquipmentScope scope, AvailabilityStatus availability,
                                  String personalMemberEmail, String carrierEmail, Instant assignedAt,
                                  ReadinessStatus readiness, String readinessComment, Instant readyAt) {
    public ExpeditionEquipment {
        Validation.required(id, "id");
        Validation.required(expeditionId, "expeditionId");
        Validation.required(equipmentItemId, "equipmentItemId");
        Validation.required(scope, "scope");
        Validation.optionalEmail(personalMemberEmail);
        Validation.optionalEmail(carrierEmail);
        if (scope == EquipmentScope.GROUP && personalMemberEmail != null) {
            throw new IllegalArgumentException("Для группового снаряжения не указывается личный пользователь");
        }
        if (assignedAt != null && carrierEmail == null) {
            throw new IllegalArgumentException("Дата назначения требует указать переносчика");
        }
        availability = availability == null ? AvailabilityStatus.UNKNOWN : availability;
        readiness = readiness == null ? ReadinessStatus.PENDING : readiness;
        if (readyAt != null && readiness != ReadinessStatus.READY) {
            throw new IllegalArgumentException("Дата готовности допустима для состояния READY");
        }
    }
}


package org.example.model;

import java.math.BigDecimal;
import java.util.UUID;

public record DailyStage(UUID id, UUID routeVersionId, Integer dayNumber,
                         BigDecimal startOffsetM, BigDecimal endOffsetM, StageStatus status,
                         Point campsiteLocation, String campsiteName) {
    public DailyStage {
        Validation.required(id, "id");
        Validation.required(routeVersionId, "routeVersionId");
        Validation.positive(Validation.required(dayNumber, "dayNumber"), "dayNumber");
        startOffsetM = Validation.metres(startOffsetM, "startOffsetM");
        endOffsetM = Validation.metres(endOffsetM, "endOffsetM");
        if (endOffsetM.compareTo(startOffsetM) <= 0) {
            throw new IllegalArgumentException("Конец перехода должен быть дальше начала");
        }
        status = status == null ? StageStatus.PLANNED : status;
    }
}


package org.example.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record RouteVersion(UUID id, UUID routeId, Integer versionNumber, Instant createdAt,
                           List<Point> path, List<Point> controlPoints,
                           BigDecimal distanceM, BigDecimal ascentM) {
    public RouteVersion {
        Validation.required(id, "id");
        Validation.required(routeId, "routeId");
        Validation.positive(Validation.required(versionNumber, "versionNumber"), "versionNumber");
        Validation.required(createdAt, "createdAt");
        if (path == null || path.size() < 2) {
            throw new IllegalArgumentException("Маршрут должен содержать не менее двух точек");
        }
        path.forEach(point -> Validation.required(point, "point"));
        path = List.copyOf(path);
        controlPoints = controlPoints == null ? List.of() : controlPoints;
        controlPoints.forEach(point -> Validation.required(point, "controlPoint"));
        controlPoints = List.copyOf(controlPoints);

        if (distanceM == null || ascentM == null) {
            double length = 0;
            double ascent = 0;
            for (int i = 1; i < path.size(); i++) {
                Point previous = path.get(i - 1);
                Point next = path.get(i);
                length += previous.distanceTo(next);
                if (previous.elevationM() != null && next.elevationM() != null) {
                    ascent += Math.max(0, next.elevationM() - previous.elevationM());
                }
            }
            if (!Double.isFinite(ascent)) {
                throw new IllegalArgumentException("Некорректный набор высоты");
            }
            distanceM = distanceM == null ? rounded(length) : distanceM;
            ascentM = ascentM == null ? rounded(ascent) : ascentM;
        }
        distanceM = Validation.metres(distanceM, "distanceM");
        ascentM = Validation.metres(ascentM, "ascentM");
    }

    private static BigDecimal rounded(double value) {
        return BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP);
    }
}


package org.example.model;

import com.fasterxml.jackson.annotation.JsonProperty;

public record Point(@JsonProperty(required = true) double longitude,
                    @JsonProperty(required = true) double latitude, Double elevationM) {
    public Point {
        if (!Double.isFinite(longitude) || longitude < -180 || longitude > 180) {
            throw new IllegalArgumentException("Долгота должна быть в диапазоне от -180 до 180");
        }
        if (!Double.isFinite(latitude) || latitude < -90 || latitude > 90) {
            throw new IllegalArgumentException("Широта должна быть в диапазоне от -90 до 90");
        }
        if (elevationM != null && !Double.isFinite(elevationM)) {
            throw new IllegalArgumentException("Высота должна быть конечным числом");
        }
    }

    public double distanceTo(Point end) {
        double latitudeDelta = Math.toRadians(end.latitude - latitude);
        double longitudeDelta = Math.toRadians(end.longitude - longitude);
        double latitudeTerm = Math.sin(latitudeDelta / 2);
        double longitudeTerm = Math.sin(longitudeDelta / 2);
        double a = latitudeTerm * latitudeTerm + longitudeTerm * longitudeTerm
                * Math.cos(Math.toRadians(latitude)) * Math.cos(Math.toRadians(end.latitude));
        return 2 * 6_371_000 * Math.asin(Math.sqrt(Math.min(1, a)));
    }
}


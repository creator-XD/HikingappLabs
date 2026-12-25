package org.example.model;

import java.math.BigDecimal;

public final class Validation {
    private Validation() {
    }

    public static <T> T required(T value, String field) {
        if (value == null) {
            throw new IllegalArgumentException("Обязательное поле: " + field);
        }
        return value;
    }

    public static String text(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Обязательное поле: " + field);
        }
        return value;
    }

    public static String email(String value) {
        text(value, "email");
        if (!value.matches("[^\\s@]+@[^\\s@]+")) {
            throw new IllegalArgumentException("Некорректный email: " + value);
        }
        return value;
    }

    public static void optionalEmail(String value) {
        if (value != null) {
            email(value);
        }
    }

    public static void positive(Integer value, String field) {
        if (value != null && value <= 0) {
            throw new IllegalArgumentException(field + " должно быть больше нуля");
        }
    }

    public static void nonNegative(Long value, String field) {
        if (value != null && value < 0) {
            throw new IllegalArgumentException(field + " не может быть отрицательным");
        }
    }

    public static BigDecimal metres(BigDecimal value, String field) {
        required(value, field);
        if (value.signum() < 0) {
            throw new IllegalArgumentException(field + " не может быть отрицательным");
        }
        return value.stripTrailingZeros();
    }
}


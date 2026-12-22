package org.example.repository;

import org.example.model.User;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

//репозиторий для хранения пользователей в памяти
public final class InMemoryUserRepository implements UserRepository {

    private final Map<String, User> users = new HashMap<>();

    //сохраняем пользователя с уникальным email
    @Override
    public synchronized void save(User user) {
        Objects.requireNonNull(user, "user");
        String email = requireEmail(user.getEmail());

        if (users.putIfAbsent(email, user) != null) {
            throw new IllegalStateException(
                    "Пользователь с таким email уже существует"
            );
        }
    }

    //ищем пользователя по email
    @Override
    public synchronized Optional<User> findByEmail(String email) {
        return Optional.ofNullable(users.get(requireEmail(email)));
    }

    //проверяем что email указан
    private String requireEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException(
                    "Email пользователя обязателен"
            );
        }

        return email;
    }
}
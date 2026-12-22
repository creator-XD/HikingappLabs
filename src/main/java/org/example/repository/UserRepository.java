package org.example.repository;

import org.example.model.User;

import java.util.Optional;

//интерфейс репозитория пользователей
public interface UserRepository {

    //сохраняем пользователя
    void save(User user);

    //ищем пользователя по email
    Optional<User> findByEmail(String email);
}
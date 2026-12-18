package org.example.repository;

import org.example.model.Expedition;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

//общий интерфейс для хранения походов в БД
public interface ExpeditionDatabaseRepository {

    //инициализирует таблицы в БД
    void initDataSource() throws SQLException;

    //сохраняет новый поход
    void create(Expedition expedition) throws SQLException;

    //возвращает поход по UUID
    Optional<Expedition> findById(UUID id) throws SQLException;

    //возвращает список всех походов
    List<Expedition> findAll() throws SQLException;

    //обновляет существующий поход
    boolean update(Expedition expedition) throws SQLException;

    //удаляет поход по UUID
    boolean deleteById(UUID id) throws SQLException;
}
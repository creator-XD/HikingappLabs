package org.example.repository;

import org.example.model.Expedition;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

//общий интерфейс для файловых хранилищ походов
public interface ExpeditionFileRepository {

    //источник данных
    void initDataSource() throws IOException;

    //сохраняет новый поход
    void create(Expedition expedition) throws IOException;

    //загружает походы и проверяет их количество
    List<Expedition> loadFile(int expectedCount) throws IOException;

    //возвращает поход по идентификатору если он существует
    Optional<Expedition> findById(UUID id) throws IOException;

    //список всех сохранённых походов
    List<Expedition> findAll() throws IOException;

    //обновляет существующий поход по его UUID.
    boolean update(Expedition expedition) throws IOException;

    //удаляет поход по UUID
    boolean deleteById(UUID id) throws IOException;
}
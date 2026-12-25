package org.example.repository;

import org.example.model.Expedition;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

/**
 * Открытие XML файла
 */
public final class XmlExpeditionRepository extends AbstractExpeditionFileRepository {

    //передаём путь к XML файлу в базовый класс
    public XmlExpeditionRepository(Path file) {
        super(file);
    }

    //читаем все походы из XML
    @Override
    protected List<Expedition> readFile(Path source) throws IOException {
        try (Reader reader = Files.newBufferedReader(source, StandardCharsets.UTF_8)) {
            return XmlExpeditionMapper.read(reader);
        }
    }

    //записываем все походы в XML
    @Override
    protected void writeFile(Path target, Collection<Expedition> expeditions) throws IOException {
        try (Writer writer = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            XmlExpeditionMapper.write(expeditions, writer);
        }
    }
}
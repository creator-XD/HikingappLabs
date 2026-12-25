package org.example.repository;

import com.opencsv.CSVReader;
import com.opencsv.CSVReaderBuilder;
import com.opencsv.CSVWriter;
import com.opencsv.RFC4180ParserBuilder;
import com.opencsv.enums.CSVReaderNullFieldIndicator;
import com.opencsv.exceptions.CsvValidationException;
import org.example.model.Expedition;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * Чтение и запись CSV
 */
public final class CsvExpeditionRepository extends AbstractExpeditionFileRepository {

    //передаём путь к CSV файлу в базовый класс
    public CsvExpeditionRepository(Path file) {
        super(file);
    }

    //читаем заголовок и все записи из CSV
    @Override
    protected List<Expedition> readFile(Path source) throws IOException {
        List<Expedition> expeditions = new ArrayList<>();

        try (CSVReader reader = new CSVReaderBuilder(
                Files.newBufferedReader(source, StandardCharsets.UTF_8))
                .withCSVParser(new RFC4180ParserBuilder()
                        .withFieldAsNull(CSVReaderNullFieldIndicator.EMPTY_SEPARATORS)
                        .build())
                .withKeepCarriageReturn(true)
                .build()) {

            String[] header = reader.readNext();

            if (!Arrays.equals(header,
                    CsvExpeditionMapper.COLUMNS.toArray(String[]::new))
                    && !Arrays.equals(header, CsvExpeditionMapper.EXTENDED_COLUMNS.toArray(String[]::new))) {
                throw new IOException("Некорректный заголовок CSV");
            }

            String[] row;
            while ((row = reader.readNext()) != null) {
                expeditions.add(CsvExpeditionMapper.fromRow(row, header.length));
            }
        } catch (CsvValidationException ex) {
            throw new IOException("Ошибка чтения CSV", ex);
        }

        return expeditions;
    }

    //записываем заголовок и все походы в CSV
    @Override
    protected void writeFile(Path target, Collection<Expedition> expeditions) throws IOException {
        try (CSVWriter writer = new CSVWriter(
                Files.newBufferedWriter(target, StandardCharsets.UTF_8))) {

            List<String> columns = expeditions.stream().anyMatch(expedition -> expedition.getApprovedByEmail() != null)
                    ? CsvExpeditionMapper.EXTENDED_COLUMNS : CsvExpeditionMapper.COLUMNS;
            writer.writeNext(columns.toArray(String[]::new), true);

            for (Expedition expedition : expeditions) {
                writer.writeNext(CsvExpeditionMapper.toRow(expedition, columns), true);
            }

            if (writer.checkError()) {
                throw new IOException("Ошибка записи CSV", writer.getException());
            }
        }
    }
}

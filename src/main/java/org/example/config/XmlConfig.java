package org.example.config;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import org.example.Constants;

import java.io.IOException;
import java.io.Reader;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Чтение XML
 */
public final class XmlConfig {
    // читаем повторяющиеся XML элементы напрямую в список без обертки
    private static final XmlMapper MAPPER = XmlMapper.builder()
            .defaultUseWrapper(false)
            .build();

    private XmlConfig() {
    }

    /*
      загружает внешний XML по пути из hikingapp.config или встроенный XML по умолчанию

       возвращает каталог данных категории снаряжения и уровни сложности маршрута
     */
    public static EnvironmentSettings load() throws IOException {
        try (Reader reader = ConfigFiles.open(Constants.DEFAULT_XML_RESOURCE)) {
            XmlSettings settings = MAPPER.readValue(reader, XmlSettings.class);
            if (settings == null || settings.difficultyLevel() == null
                    || settings.difficultyLevel().stream().anyMatch(level -> level == null || level.label() == null)) {
                throw new IOException("В настройках XML отсутствуют данные об уровнях сложности");
            }

            //в XML уровни идут списком ,ищем их по номеру
            Map<Integer, String> difficulty = settings.difficultyLevel().stream()
                    .collect(Collectors.toUnmodifiableMap(
                            DifficultyLevel::number,
                            DifficultyLevel::label
                    ));

            return new EnvironmentSettings(
                    settings.dataDirectory(),
                    settings.equipmentCategory(),
                    difficulty
            );
        } catch (JsonProcessingException ex) {
            throw new IOException("Некорректные настройки XML", ex);
        } catch (IllegalStateException ex) {
            throw new IOException("Повторяющийся номер уровня сложности в настройках XML", ex);
        }
    }

    private record XmlSettings(
            String dataDirectory,
            List<String> equipmentCategory,
            List<DifficultyLevel> difficultyLevel
    ) {
    }

    private record DifficultyLevel(int number, String label) {
    }
}

package org.example.config;

import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import org.example.Constants;

import java.io.IOException;
import java.io.Reader;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;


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